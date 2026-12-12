package com.example.resouretree.data.share

import android.content.Context
import android.os.Build
import androidx.core.content.edit
import java.time.Instant

// Only these codes can enter the log. Never pass intent data, exception messages or file paths.
enum class ShareFailure {
    RECEIVE_UNSUPPORTED, RECEIVE_EMPTY, RECEIVE_TOO_LARGE, RECEIVE_UNREADABLE,
    LOAD_FOLDERS_FAILED, SAVE_FOLDER_MISSING, SAVE_FAILED,
    SEND_NO_HANDLER, SEND_PERMISSION_DENIED, SEND_FAILED
}

class ShareLog(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("share-failures", Context.MODE_PRIVATE)

    @Synchronized
    fun record(failure: ShareFailure) {
        val entries = entries().takeLast(19) + "${Instant.now()} ${failure.name}"
        prefs.edit { putString("events", entries.joinToString("\n")) }
    }

    private fun entries() = prefs.getString("events", null)?.lines().orEmpty()

    @Synchronized
    fun report(): String = buildString {
        val version = app.packageManager.getPackageInfo(app.packageName, 0).versionName
        appendLine("Pocket Favorites $version / Android API ${Build.VERSION.SDK_INT}")
        appendLine("UTC / share failure (last 20)")
        val events = entries()
        if (events.isEmpty()) appendLine("No recorded share failures")
        events.forEach { appendLine(it) }
    }
}
