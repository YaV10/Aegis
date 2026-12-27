package com.thor.silkoverlay.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.thor.silkoverlay.SilkOverlayApp
import com.thor.silkoverlay.service.SilkMonitorService

class TccAndBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val app = context.applicationContext as? SilkOverlayApp ?: return
        when (intent?.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                SilkMonitorService.start(context)
            }
            ACTION_TCC_BUTTON -> {
                val isDown = intent.getBooleanExtra("key_action_down", false)
                val isLong = intent.getBooleanExtra("key_isLongPress", false) ||
                    intent.getBooleanExtra("isLongPress", false)
                app.homeCoordinator.onTccButtonEvent(isDown, isLong)
            }
            ACTION_TOGGLE_OVERLAY,
            LEGACY_ACTION_TOGGLE_OVERLAY -> {
                app.homeCoordinator.toggleOverlay()
            }
        }
    }

    companion object {
        const val ACTION_TCC_BUTTON = "action.tcc.button.key.event"
        const val ACTION_TOGGLE_OVERLAY = "com.aegis.overlay.ACTION_TOGGLE_OVERLAY"
        const val LEGACY_ACTION_TOGGLE_OVERLAY = "com.thor.silkoverlay.ACTION_TOGGLE_OVERLAY"
    }
}
