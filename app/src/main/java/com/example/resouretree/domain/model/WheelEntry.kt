package com.example.resouretree.domain.model

/** Minimal Room projection. Browsing the wheel never loads text bodies, tags, or media paths. */
data class WheelEntry(
    val id: String,
    val parentId: String?,
    val type: NodeType,
    val name: String,
    val actionType: ActionType,
    val updatedAt: Long
) {
    val folder get() = type == NodeType.FOLDER

    fun matches(node: ResourceNode): Boolean =
        node.id == id && node.parentId == parentId && node.type == type && node.name == name &&
            node.action.type == actionType && node.updatedAt == updatedAt
}
