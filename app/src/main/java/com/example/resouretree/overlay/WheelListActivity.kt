package com.example.resouretree.overlay

import android.app.KeyguardManager
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.resouretree.R
import com.example.resouretree.ResourceTreeApplication
import com.example.resouretree.domain.action.ActionResult
import com.example.resouretree.domain.model.WheelEntry
import com.example.resouretree.localization.AppText
import com.example.resouretree.localization.LocalizedActivity
import com.example.resouretree.ui.screens.label
import com.example.resouretree.ui.theme.ResoureTreeTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Re-read the selected ID, never execute by name or mutable list position. */
internal suspend fun ResourceTreeApplication.executeFavorite(entry: WheelEntry): Boolean = withContext(Dispatchers.Main.immediate) {
    val result = try {
        val node = repository.node(entry.id)
        if (node == null || !entry.matches(node) || entry.folder) {
            ActionResult.Error(AppText.get(R.string.wheel_changed))
        } else if (getSystemService(KeyguardManager::class.java).isKeyguardLocked) return@withContext false
        else executor.execute(node.content, node.action)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        ActionResult.Error(AppText.get(R.string.database_read_failed))
    }
    if (result is ActionResult.Error) Toast.makeText(this@executeFavorite, result.message, Toast.LENGTH_SHORT).show()
    result is ActionResult.Success
}

/** A separate, non-exported task keeps the user's main editor and clipboard inbox untouched. */
class WheelListActivity : LocalizedActivity() {
    companion object {
        const val FOLDER = "wheelFolder"
        const val FOCUS = "wheelFocus"
    }

    private var request by mutableStateOf<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        request = intent
        setContent {
            ResoureTreeTheme {
                key(request) {
                    FavoriteList(application as ResourceTreeApplication,
                        request?.getStringExtra(FOLDER), request?.getStringExtra(FOCUS), ::finishAndRemoveTask)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        request = intent
    }

    override fun onStart() {
        super.onStart()
        val m = resources.displayMetrics
        window.setLayout(minOf(m.widthPixels * .94f, 540 * m.density).toInt(), (m.heightPixels * .8f).toInt())
    }
}

@Composable
private fun FavoriteList(app: ResourceTreeApplication, initial: String?, focus: String?, close: () -> Unit) {
    var folder by rememberSaveable { mutableStateOf(initial) }
    var query by rememberSaveable { mutableStateOf("") }
    var entries by remember { mutableStateOf<List<WheelEntry>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        try { entries = app.repository.wheelEntries() }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true }
    }
    val parent = remember(entries, folder) { entries?.find { it.id == folder && it.folder } }
    val siblings = remember(entries, folder) { entries.orEmpty().filter { it.parentId == folder } }
    val matches = remember(siblings, query) {
        val term = query.trim()
        siblings.withIndex().filter { it.value.name.contains(term, ignoreCase = true) }
    }
    fun open(id: String?) { folder = id; query = "" }
    fun goBack() {
        when {
            query.isNotEmpty() -> query = ""
            folder != null -> open(parent?.parentId)
            else -> close()
        }
    }
    BackHandler { if (!busy) goBack() }
    Surface(shape = MaterialTheme.shapes.extraLarge) {
        Column(Modifier.fillMaxSize().padding(12.dp)) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                if (folder != null) TextButton(enabled = !busy, onClick = { open(parent?.parentId) }) {
                    Text(AppText.get(R.string.back))
                }
                Text(parent?.name ?: AppText.get(R.string.home), Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                TextButton(onClick = close) { Text(AppText.get(R.string.close)) }
            }
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().testTag("wheel-search"),
                label = { Text(AppText.get(R.string.wheel_search)) }, singleLine = true)
            val status = when {
                failed -> R.string.database_read_failed
                entries == null -> R.string.wheel_busy
                folder != null && parent == null -> R.string.folder_missing
                siblings.isEmpty() -> R.string.wheel_empty
                matches.isEmpty() -> R.string.wheel_no_match
                else -> null
            }
            if (status != null) Text(AppText.get(status), Modifier.padding(16.dp))
            else key(folder, query) {
                val start = if (folder == initial && query.isBlank()) matches.indexOfFirst { it.value.id == focus } else -1
                val scroll = rememberLazyListState(start.coerceAtLeast(0))
                LazyColumn(Modifier.weight(1f).testTag("wheel-list"), state = scroll) {
                    itemsIndexed(matches, key = { _, match -> match.value.id }) { _, (index, entry) ->
                        val label = if (entry.folder) AppText.get(R.string.folder) else entry.actionType.label()
                        val color = if (entry.id == focus) MaterialTheme.colorScheme.secondaryContainer
                            else MaterialTheme.colorScheme.surface
                        Surface(color = color, modifier = Modifier.fillMaxWidth().clickable(enabled = !busy) {
                            if (entry.folder) open(entry.id) else {
                                busy = true
                                scope.launch {
                                    if (app.executeFavorite(entry)) close()
                                    busy = false
                                }
                            }
                        }) {
                            Column(Modifier.padding(12.dp)) {
                                Text(AppText.get(R.string.wheel_action, index + 1, label),
                                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                Text(entry.name, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}
