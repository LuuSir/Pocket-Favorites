package com.example.resouretree.ui.components

import android.content.ContentResolver
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import com.example.resouretree.R
import com.example.resouretree.ResourceTreeApplication
import com.example.resouretree.localization.AppText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable
fun rememberShareLogExport(): () -> Unit {
    val app = LocalContext.current.applicationContext as ResourceTreeApplication
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    fun notify(message: Int) {
        view.post { Toast.makeText(app, AppText.get(message), Toast.LENGTH_SHORT).show() }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) scope.launch {
            try {
                require(uri.scheme == ContentResolver.SCHEME_CONTENT)
                app.documents.write(uri, app.shareLog.report())
                notify(R.string.share_log_saved)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                notify(R.string.share_log_failed)
            }
        }
    }
    return {
        try {
            picker.launch("PocketFavorites-share-${LocalDate.now()}.txt")
        } catch (_: Exception) {
            notify(R.string.document_picker_missing)
        }
    }
}
