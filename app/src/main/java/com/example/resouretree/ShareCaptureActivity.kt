package com.example.resouretree

import android.os.Bundle
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.resouretree.data.share.ShareFailure
import com.example.resouretree.data.share.ShareInput
import com.example.resouretree.data.share.sharedText
import com.example.resouretree.domain.model.ActionType
import com.example.resouretree.localization.AppText
import com.example.resouretree.localization.LocalizedActivity
import com.example.resouretree.ui.components.FolderPicker
import com.example.resouretree.ui.components.rememberShareLogExport
import com.example.resouretree.ui.theme.ResoureTreeTheme
import com.example.resouretree.ui.viewmodel.ShareCaptureViewModel

/** A separate confirmation window leaves both the sender and any in-app editor intact. */
class ShareCaptureActivity : LocalizedActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as ResourceTreeApplication
        val input = intent.sharedText()
        setContent {
            val vm: ShareCaptureViewModel = viewModel { ShareCaptureViewModel(app.repository, app.shareLog, input) }
            LaunchedEffect(vm.saved) {
                if (vm.saved) {
                    Toast.makeText(this@ShareCaptureActivity, AppText.get(R.string.share_saved), Toast.LENGTH_SHORT).show()
                    finish()
                }
            }
            ResoureTreeTheme { ShareConfirmation(vm, ::finish) }
        }
    }

    override fun onStart() {
        super.onStart()
        val metrics = resources.displayMetrics
        val width = minOf(metrics.widthPixels * .94f, 520 * metrics.density)
        window.setLayout(width.toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
    }
}

@Composable
private fun ShareConfirmation(vm: ShareCaptureViewModel, close: () -> Unit) {
    val draft = vm.input as? ShareInput.Draft
    var name by rememberSaveable { mutableStateOf(draft?.name.orEmpty()) }
    var folderId by rememberSaveable { mutableStateOf<String?>(null) }
    var picking by rememberSaveable { mutableStateOf(false) }
    val folders = vm.folders
    val busy = vm.saving || vm.saved
    val exportLog = rememberShareLogExport()
    BackHandler(enabled = busy) {}
    Surface(shape = MaterialTheme.shapes.extraLarge) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(AppText.get(R.string.share_title), style = MaterialTheme.typography.titleLarge)
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (draft != null) {
                    OutlinedTextField(name, { if (it.length <= 500) name = it }, Modifier.fillMaxWidth(),
                        singleLine = true, enabled = !busy, label = { Text(AppText.get(R.string.name_required)) })
                    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
                        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            val hint = when (draft.action) {
                                ActionType.OPEN_BILIBILI -> R.string.share_bilibili
                                ActionType.OPEN_WEBVIEW -> R.string.share_web
                                else -> R.string.share_copy
                            }
                            Text(AppText.get(hint),
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            Text(draft.url ?: draft.text, maxLines = 4, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    val location = if (folderId == null) AppText.get(R.string.home) else
                        folders?.find { it.id == folderId }?.name ?: AppText.get(R.string.folder_missing)
                    OutlinedButton(onClick = { picking = true }, enabled = !busy && folders != null,
                        modifier = Modifier.fillMaxWidth()) {
                        Text(AppText.get(R.string.share_destination, location), Modifier.weight(1f),
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("›")
                    }
                }
                vm.failure?.let { reason ->
                    val message = when (reason) {
                        ShareFailure.RECEIVE_TOO_LARGE -> R.string.share_too_large
                        ShareFailure.RECEIVE_UNSUPPORTED, ShareFailure.RECEIVE_EMPTY,
                        ShareFailure.RECEIVE_UNREADABLE -> R.string.share_invalid
                        ShareFailure.LOAD_FOLDERS_FAILED -> R.string.database_read_failed
                        ShareFailure.SAVE_FOLDER_MISSING -> R.string.parent_deleted
                        else -> R.string.save_failed
                    }
                    Text(AppText.get(message), color = MaterialTheme.colorScheme.error)
                    Text(AppText.get(R.string.share_log_privacy), style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = exportLog) { Text(AppText.get(R.string.export_share_log)) }
                }
            }
            Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(onClick = close, enabled = !busy) {
                    Text(AppText.get(if (draft != null) R.string.cancel else R.string.close))
                }
                if (draft != null) Button(onClick = { vm.save(name, folderId) }, enabled = !busy && name.isNotBlank()) {
                    Text(AppText.get(R.string.save))
                }
            }
        }
    }
    if (picking && folders != null) {
        FolderPicker(folders, folderId, emptySet(), AppText.get(R.string.share_folder),
            AppText.get(R.string.share_here), busy, onSelect = { folderId = it; picking = false },
            onDismiss = { picking = false })
    }
}
