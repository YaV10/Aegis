package com.thor.silkoverlay.privileged

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Process
import android.util.Log
import com.thor.silkoverlay.BuildConfig

/**
 * Receives the Binder handle pushed by [SilkPrivilegedHelperMain] (running under UID 0 via
 * AYN Thor's PServerBinder) so Silk Overlay can perform direct Binder calls for task removal,
 * force-stop, runtime inspection, and shortcut dumping without shell pipe SELinux denials.
 */
class SilkBinderProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val callingUid = Binder.getCallingUid()
        if (callingUid != 0 && callingUid != Process.myUid()) {
            Log.w(TAG, "Rejected call($method) from unauthorized uid=$callingUid")
            return null
        }

        if (method == METHOD_REGISTER_BINDER) {
            val binder = extras?.getBinder(EXTRA_BINDER)
            if (binder != null) {
                SilkPrivilegedClient.onBinderRegistered(binder)
                return Bundle().apply { putBoolean(EXTRA_OK, true) }
            }
            Log.w(TAG, "METHOD_REGISTER_BINDER missing EXTRA_BINDER")
        }
        return null
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0

    companion object {
        private const val TAG = "SilkBinderProvider"
        const val AUTHORITY = "${BuildConfig.APPLICATION_ID}.privileged"
        const val METHOD_REGISTER_BINDER = "register_binder"
        const val EXTRA_BINDER = "binder"
        const val EXTRA_OK = "ok"
    }
}
