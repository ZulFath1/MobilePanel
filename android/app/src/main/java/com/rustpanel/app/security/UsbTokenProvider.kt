package com.rustpanel.app.security

import android.annotation.SuppressLint
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.util.Base64
import java.security.SecureRandom

/**
 * Generates and stores a per-installation 32-byte URL-safe token used to authenticate
 * WebSocket connections over the USB `adb reverse` loopback tunnel (`127.0.0.1:18765`).
 */
object UsbTokenStore {
    private const val PREFS_NAME = "rustpanel_usb"
    private const val KEY_TOKEN = "token"
    @Volatile
    private var cached: String? = null

    @SuppressLint("ApplySharedPref")
    fun getOrCreate(context: Context): String {
        cached?.let { return it }
        synchronized(this) {
            cached?.let { return it }
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val existing = prefs.getString(KEY_TOKEN, null)?.takeIf { it.length >= 32 }
            val token = existing ?: run {
                val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
                val generated = Base64.encodeToString(
                    bytes,
                    Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
                )
                // commit() synchronously so `adb shell content query` always reads the persisted token.
                prefs.edit().putString(KEY_TOKEN, generated).commit()
                generated
            }
            cached = token
            return token
        }
    }
}

/**
 * Serves the USB session token to the desktop agent via:
 * `adb shell content query --uri content://com.rustpanel.app.usb/token`
 *
 * Protected in AndroidManifest.xml by `android.permission.DUMP`, which is held by `adb shell`
 * and cannot be granted to installed third-party apps.
 */
class UsbTokenProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? {
        if (uri.path != "/token") return null
        val ctx = context ?: return null
        return MatrixCursor(arrayOf("token")).apply {
            addRow(arrayOf<Any>(UsbTokenStore.getOrCreate(ctx)))
        }
    }

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
