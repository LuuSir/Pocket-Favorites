package com.example.resouretree.domain.action

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.net.toUri
import com.example.resouretree.domain.model.BiliLink
import com.example.resouretree.domain.model.biliLink

/** Use only the original HTTPS destination and known clients. Never forward a sender-supplied intent. */
internal fun openInBilibili(url: String, launch: (Intent) -> Unit): Boolean {
    if (biliLink(url) == null) return false
    for (target in listOf("tv.danmaku.bili", "com.bilibili.app.in")) {
        val intent = Intent(Intent.ACTION_VIEW, url.toUri()).setPackage(target)
            .addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            launch(intent)
            return true
        } catch (_: ActivityNotFoundException) {
            continue
        } catch (_: SecurityException) {
            continue
        }
    }
    return false
}

class AndroidWebPageOpener(context: Context, private val preferBilibili: Boolean = false) : WebPageOpener {
    private val app = context.applicationContext
    override fun open(url: String) {
        if (preferBilibili && openInBilibili(url, app::startActivity)) return
        app.startActivity(Intent(app, com.example.resouretree.WebPageActivity::class.java)
            .putExtra("biliRedirect", preferBilibili && biliLink(url) == BiliLink.SHORT)
            .putExtra("url", url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

class AndroidClipboardWriter(context: Context) : ClipboardWriter {
    private val clipboard = context.applicationContext.getSystemService(ClipboardManager::class.java)
    override fun write(text: String) { clipboard.setPrimaryClip(ClipData.newPlainText("ResourceTree", text)) }
}

class AndroidPackageLauncher(context: Context) : PackageLauncher {
    private val app = context.applicationContext
    override fun launch(packageName: String): Boolean {
        val intent = app.packageManager.getLaunchIntentForPackage(packageName)
        if (intent != null) {
            app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return true
        }
        // Android 13+ can resolve the user's package without package visibility access.
        if (Build.VERSION.SDK_INT >= 33) {
            return try {
                app.packageManager.getLaunchIntentSenderForPackage(packageName)
                    .sendIntent(app, 0, null, null, null)
                true
            } catch (_: Exception) { false }
        }
        return false
    }
}
