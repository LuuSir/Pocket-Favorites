package com.example.resouretree.ui.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.resouretree.data.repository.NodeRepository
import com.example.resouretree.data.share.ShareFailure
import com.example.resouretree.data.share.ShareInput
import com.example.resouretree.data.share.ShareLog
import com.example.resouretree.domain.model.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import java.util.UUID

class ShareCaptureViewModel(
    private val repository: NodeRepository, private val log: ShareLog, val input: ShareInput
) : ViewModel() {
    var saving by mutableStateOf(false)
        private set
    var saved by mutableStateOf(false)
        private set
    var failure by mutableStateOf<ShareFailure?>(null)
        private set
    var folders by mutableStateOf<List<ResourceNode>?>(null)
        private set

    init {
        if (input is ShareInput.Rejected) fail(input.reason)
        else viewModelScope.launch {
            repository.folders.catch { fail(ShareFailure.LOAD_FOLDERS_FAILED) }
                .collect { folders = it }
        }
    }

    private fun fail(reason: ShareFailure) {
        failure = reason
        log.record(reason)
    }

    fun save(name: String, folderId: String?) {
        val draft = input as? ShareInput.Draft ?: return
        if (name.isBlank() || saving || saved) return
        saving = true
        failure = null
        viewModelScope.launch {
            try {
                val node = ResourceNode(
                    UUID.randomUUID().toString(), folderId, NodeType.ITEM, name.trim(),
                    content = ResourceContent(text = draft.text),
                    action = ResourceAction(draft.action)
                )
                repository.save(node, isNew = true)
                saved = true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                fail(if (folderId != null && folders?.none { it.id == folderId } == true)
                    ShareFailure.SAVE_FOLDER_MISSING else ShareFailure.SAVE_FAILED)
            } finally {
                saving = false
            }
        }
    }
}
