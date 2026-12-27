package com.thor.silkoverlay.system

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Binder
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.util.Log
import android.view.KeyEvent

/**
 * Binds to the AYN Thor vendor input mapping service ("com.odin.mapping") to intercept
 * and cleanly consume hardware HOME key presses and (when supported) Odin controller buttons
 * before Android or the active game receives them.
 */
class AynMappingHomeClient(
    private val context: Context,
    private val onHomeEvent: (isDown: Boolean) -> Boolean,
    private val onControllerKeyEvent: ((keyCode: Int, isDown: Boolean, isRepeat: Boolean) -> Boolean)? = null
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var mappingBinder: IBinder? = null
    private var isBound = false
    private var shouldBeBound = false

    @Volatile
    var isConnected: Boolean = false
        private set

    @Volatile
    var extraListenerRegistered: Boolean = false
        private set

    @Volatile
    var hasReceivedExtraInput: Boolean = false
        private set

    private val reconnectRunnable = Runnable {
        if (shouldBeBound && !isConnected) {
            bindInternal()
        }
    }

    private val keyListenerBinder = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code == INTERFACE_TRANSACTION) {
                reply?.writeString(LISTENER_DESCRIPTOR)
                return true
            }
            if (code == FIRST_CALL_TRANSACTION) {
                data.enforceInterface(LISTENER_DESCRIPTOR)
                val hasEvent = data.readInt() != 0
                var consumed = false
                if (hasEvent) {
                    val inputId = data.readString()
                    val value1 = data.readInt().toShort()
                    data.readInt() // value2
                    data.readInt() // fd
                    data.readInt() // type
                    data.readInt() // code
                    data.readInt() // value
                    if (inputId == INPUT_ID_HOME) {
                        val isDown = value1.toInt() != 0
                        consumed = onHomeEvent(isDown)
                    }
                }
                reply?.writeNoException()
                reply?.writeInt(if (consumed) 1 else 0)
                return true
            }
            return super.onTransact(code, data, reply, flags)
        }
    }

    private val extraKeyListenerBinder = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code == INTERFACE_TRANSACTION) {
                reply?.writeString(LISTENER_DESCRIPTOR)
                return true
            }
            if (code == FIRST_CALL_TRANSACTION) {
                data.enforceInterface(LISTENER_DESCRIPTOR)
                val hasEvent = data.readInt() != 0
                var consumed = false
                if (hasEvent) {
                    val inputId = data.readString()
                    val value1 = data.readInt().toShort()
                    data.readInt() // value2
                    data.readInt() // fd
                    val evType = data.readInt()
                    val evCode = data.readInt()
                    val evValue = data.readInt()
                    val keyCode = mapToAndroidKeyCode(inputId, evCode)
                    if (keyCode != null) {
                        val isDown = if (evType == EV_KEY) evValue != 0 else value1.toInt() != 0
                        val isRepeat = evType == EV_KEY && evValue == 2
                        if (!hasReceivedExtraInput) {
                            hasReceivedExtraInput = true
                            Log.i(
                                TAG,
                                "First extra mapping input: id=$inputId evType=$evType evCode=0x${evCode.toString(16)} " +
                                    "evValue=$evValue v1=$value1 -> keyCode=$keyCode isDown=$isDown"
                            )
                        }
                        consumed = onControllerKeyEvent?.invoke(keyCode, isDown, isRepeat) == true
                    }
                }
                reply?.writeNoException()
                reply?.writeInt(if (consumed) 1 else 0)
                return true
            }
            return super.onTransact(code, data, reply, flags)
        }
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            mappingBinder = service
            if (service != null) {
                isConnected = registerKeyListener(service)
                extraListenerRegistered = if (onControllerKeyEvent != null) {
                    registerExtraKeyListener(service)
                } else {
                    false
                }
                Log.i(
                    TAG,
                    "Connected to mapping service, homeListener=$isConnected, extraListener=$extraListenerRegistered"
                )
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            mappingBinder = null
            isConnected = false
            extraListenerRegistered = false
            isBound = false
            Log.w(TAG, "Disconnected from mapping service")
            if (shouldBeBound) {
                mainHandler.removeCallbacks(reconnectRunnable)
                mainHandler.postDelayed(reconnectRunnable, 2000L)
            }
        }
    }

    fun bind() {
        shouldBeBound = true
        bindInternal()
    }

    private fun bindInternal() {
        if (mappingBinder != null && mappingBinder?.isBinderAlive == true) return
        if (isBound) return
        try {
            val queryIntent = Intent(ACTION_MAPPING_SERVICE)
            @Suppress("DEPRECATION")
            val resolved = appContext.packageManager
                .queryIntentServices(queryIntent, 0)
                .firstOrNull()
                ?.serviceInfo
            val bindIntent = if (resolved != null) {
                Intent(ACTION_MAPPING_SERVICE).setComponent(
                    ComponentName(resolved.packageName, resolved.name)
                )
            } else {
                Intent(ACTION_MAPPING_SERVICE).setPackage(resolveFallbackPackage())
            }
            val bound = appContext.bindService(bindIntent, connection, Context.BIND_AUTO_CREATE)
            isBound = bound
            if (!bound) {
                try {
                    appContext.unbindService(connection)
                } catch (_: Throwable) {
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to bind $ACTION_MAPPING_SERVICE", t)
            isBound = false
        }
    }

    fun unbind() {
        shouldBeBound = false
        mainHandler.removeCallbacks(reconnectRunnable)
        val service = mappingBinder
        if (service != null && service.isBinderAlive) {
            unregisterListener(service, keyListenerBinder)
            unregisterListener(service, extraKeyListenerBinder)
        }
        if (isBound) {
            try {
                appContext.unbindService(connection)
            } catch (_: Throwable) {
            }
        }
        isBound = false
        isConnected = false
        extraListenerRegistered = false
        mappingBinder = null
    }

    private fun unregisterListener(service: IBinder, listener: IBinder) {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(MAPPING_DESCRIPTOR)
            data.writeStrongBinder(listener)
            service.transact(TX_UNREGISTER_INPUT_LISTENER, data, reply, 0)
            reply.readException()
        } catch (_: Throwable) {
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private fun resolveFallbackPackage(): String {
        for (pkg in FALLBACK_PACKAGES) {
            try {
                appContext.packageManager.getPackageInfo(pkg, 0)
                return pkg
            } catch (_: Throwable) {
            }
        }
        return FALLBACK_PACKAGES.first()
    }

    private fun registerKeyListener(service: IBinder): Boolean {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(MAPPING_DESCRIPTOR)
            data.writeStrongBinder(keyListenerBinder)
            data.writeStringArray(arrayOf(INPUT_ID_HOME))
            service.transact(TX_REGISTER_INPUT_LISTENER, data, reply, 0)
            reply.readException()
            true
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to register HOME input listener", t)
            false
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private fun registerExtraKeyListener(service: IBinder): Boolean {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(MAPPING_DESCRIPTOR)
            data.writeStrongBinder(extraKeyListenerBinder)
            data.writeStringArray(EXTRA_INPUT_IDS)
            service.transact(TX_REGISTER_INPUT_LISTENER, data, reply, 0)
            reply.readException()
            true
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to register extra Odin controller listener", t)
            false
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private fun mapToAndroidKeyCode(inputId: String?, evCode: Int): Int? {
        when (inputId?.uppercase()) {
            "BACK" -> return KeyEvent.KEYCODE_BACK
            "A", "BUTTON_A" -> return KeyEvent.KEYCODE_BUTTON_A
            "B", "BUTTON_B" -> return KeyEvent.KEYCODE_BUTTON_B
            "X", "BUTTON_X" -> return KeyEvent.KEYCODE_BUTTON_X
            "Y", "BUTTON_Y" -> return KeyEvent.KEYCODE_BUTTON_Y
            "L1", "BUTTON_L1" -> return KeyEvent.KEYCODE_BUTTON_L1
            "R1", "BUTTON_R1" -> return KeyEvent.KEYCODE_BUTTON_R1
            "L2", "BUTTON_L2" -> return KeyEvent.KEYCODE_BUTTON_L2
            "R2", "BUTTON_R2" -> return KeyEvent.KEYCODE_BUTTON_R2
            "L3", "THUMBL", "BUTTON_THUMBL" -> return KeyEvent.KEYCODE_BUTTON_THUMBL
            "R3", "THUMBR", "BUTTON_THUMBR" -> return KeyEvent.KEYCODE_BUTTON_THUMBR
            "SELECT", "BUTTON_SELECT" -> return KeyEvent.KEYCODE_BUTTON_SELECT
            "START", "BUTTON_START" -> return KeyEvent.KEYCODE_BUTTON_START
            "UP", "DPAD_UP" -> return KeyEvent.KEYCODE_DPAD_UP
            "DOWN", "DPAD_DOWN" -> return KeyEvent.KEYCODE_DPAD_DOWN
            "LEFT", "DPAD_LEFT" -> return KeyEvent.KEYCODE_DPAD_LEFT
            "RIGHT", "DPAD_RIGHT" -> return KeyEvent.KEYCODE_DPAD_RIGHT
        }
        return when (evCode) {
            0x9e -> KeyEvent.KEYCODE_BACK
            0x130 -> KeyEvent.KEYCODE_BUTTON_A
            0x131 -> KeyEvent.KEYCODE_BUTTON_B
            0x133 -> KeyEvent.KEYCODE_BUTTON_X
            0x134 -> KeyEvent.KEYCODE_BUTTON_Y
            0x136 -> KeyEvent.KEYCODE_BUTTON_L1
            0x137 -> KeyEvent.KEYCODE_BUTTON_R1
            0x138 -> KeyEvent.KEYCODE_BUTTON_L2
            0x139 -> KeyEvent.KEYCODE_BUTTON_R2
            0x13a -> KeyEvent.KEYCODE_BUTTON_SELECT
            0x13b -> KeyEvent.KEYCODE_BUTTON_START
            0x13d -> KeyEvent.KEYCODE_BUTTON_THUMBL
            0x13e -> KeyEvent.KEYCODE_BUTTON_THUMBR
            0x220 -> KeyEvent.KEYCODE_DPAD_UP
            0x221 -> KeyEvent.KEYCODE_DPAD_DOWN
            0x222 -> KeyEvent.KEYCODE_DPAD_LEFT
            0x223 -> KeyEvent.KEYCODE_DPAD_RIGHT
            else -> null
        }
    }

    companion object {
        private const val TAG = "AynMappingHomeClient"
        private const val ACTION_MAPPING_SERVICE = "com.ro.mapping.action.MAPPING_SERVICE"
        private val FALLBACK_PACKAGES = listOf("com.odin.mapping", "com.rp.mapping")
        private const val MAPPING_DESCRIPTOR = "com.ro.mapping.sdk.IServerApi"
        private const val LISTENER_DESCRIPTOR = "com.ro.mapping.sdk.listener.OnInputEventListener"
        private const val TX_REGISTER_INPUT_LISTENER = 2
        private const val TX_UNREGISTER_INPUT_LISTENER = 3
        private const val INPUT_ID_HOME = "HOME"
        private const val EV_KEY = 1

        private val EXTRA_INPUT_IDS = arrayOf(
            "BACK", "A", "B", "X", "Y",
            "L1", "R1", "L2", "R2",
            "L3", "R3", "SELECT", "START",
            "UP", "DOWN", "LEFT", "RIGHT",
            "DPAD_UP", "DPAD_DOWN", "DPAD_LEFT", "DPAD_RIGHT"
        )

        fun isServiceInstalled(context: Context): Boolean {
            return try {
                @Suppress("DEPRECATION")
                val services = context.packageManager.queryIntentServices(Intent(ACTION_MAPPING_SERVICE), 0)
                services.isNotEmpty()
            } catch (_: Throwable) {
                false
            }
        }
    }
}
