package com.example.resouretree.data.transfer

import com.example.resouretree.R
import com.example.resouretree.localization.AppText
import com.example.resouretree.domain.model.*
import kotlinx.serialization.json.*
import java.util.UUID

data class ExportFileDto(val schemaVersion: Int = 2, val roots: List<ExportNodeDto>)
data class ExportActionDto(val type: String, val target: String)
data class ExportNodeDto(
    val id: String?, val type: String, val name: String, val sortOrder: Int,
    val createdAt: Long, val updatedAt: Long, val content: ResourceContent = ResourceContent(),
    val tags: List<String> = emptyList(), val action: ExportActionDto? = null,
    val children: List<ExportNodeDto> = emptyList(), val isPinned: Boolean = false
)

/** Public schema is deliberately independent of Room's storage representation. */
class TreeJson {
    companion object { const val MAX_BYTES = 10 * 1024 * 1024; const val MAX_NODES = 10000; const val MAX_DEPTH = 100 }
    private val json = Json { prettyPrint = true; isLenient = false }

    fun toDto(nodes: List<ResourceNode>): ExportFileDto {
        Tree.validate(nodes)
        val groups = nodes.groupBy { it.parentId }
        fun branch(node: ResourceNode): ExportNodeDto = ExportNodeDto(
            node.id, node.type.name.lowercase(), node.name, node.sortOrder, node.createdAt, node.updatedAt,
            node.content, node.tags, if (node.type == NodeType.ITEM) ExportActionDto(
                node.action.type.name, node.action.target) else null,
            groups[node.id].orEmpty().sortedWith(Tree.order).map { branch(it) }, node.isPinned
        )
        return ExportFileDto(roots = groups[null].orEmpty().sortedWith(Tree.order).map { branch(it) })
    }

    fun encode(file: ExportFileDto): String {
        fun branch(node: ExportNodeDto): JsonObject = buildJsonObject {
            node.id?.let { put("id", it) }
            put("type", node.type); put("name", node.name); put("sortOrder", node.sortOrder)
            put("createdAt", node.createdAt); put("updatedAt", node.updatedAt)
            put("isPinned", node.isPinned)
            if (node.type == "folder") put("children", JsonArray(node.children.map { branch(it) }))
            else {
                put("content", buildJsonObject {
                    put("type", node.content.type.name)
                    if (node.content.type == ContentType.TEXT) put("text", node.content.text)
                    else { put("path", node.content.path); put("mimeType", node.content.mimeType) }
                })
                put("tags", JsonArray(node.tags.map(::JsonPrimitive)))
                node.action?.let { a -> put("action", buildJsonObject {
                    put("type", a.type); put("target", a.target)
                }) }
            }
        }
        val root = buildJsonObject {
            put("schemaVersion", file.schemaVersion); put("roots", JsonArray(file.roots.map { branch(it) }))
        }
        return json.encodeToString(JsonElement.serializer(), root)
    }

    fun decode(text: String): ExportFileDto {
        require(text.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) { AppText.get(R.string.import_too_large) }
        // Bound nesting before parsing, so malicious input cannot exhaust the parser stack.
        var depth = 0; var quoted = false; var escaped = false
        text.forEach { c ->
            if (quoted) {
                if (escaped) escaped = false else if (c == '\\') escaped = true else if (c == '"') quoted = false
            } else when (c) {
                '"' -> quoted = true
                '[', '{' -> { depth++; require(depth <= MAX_DEPTH * 2 + 10) { AppText.get(R.string.json_depth) } }
                ']', '}' -> depth--
            }
        }
        val root = try { json.parseToJsonElement(text.removePrefix("\uFEFF")) as? JsonObject }
        catch (e: IllegalArgumentException) { throw IllegalArgumentException(AppText.get(R.string.invalid_json, e.message?.take(180).orEmpty()), e) }
        requireNotNull(root) { AppText.get(R.string.json_root) }
        val version = (root["schemaVersion"] as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull
            ?: throw IllegalArgumentException(AppText.get(R.string.json_schema_missing))
        require(version <= 2) { AppText.get(R.string.json_newer) }
        require(version in 1..2) { AppText.get(R.string.schema_version, version) }
        var count = 0
        val now = System.currentTimeMillis()
        fun branch(element: JsonElement, level: Int, position: Int): ExportNodeDto {
            require(level <= MAX_DEPTH) { AppText.get(R.string.tree_too_deep) }
            require(++count <= MAX_NODES) { AppText.get(R.string.import_node_limit) }
            val obj = element as? JsonObject ?: throw IllegalArgumentException(AppText.get(R.string.json_node))
            val type = obj.string("type", required = true)
            require(type == "folder" || type == "item") { AppText.get(R.string.node_type_invalid, type) }
            val name = obj.string("name", required = true).trim()
            require(name.isNotBlank()) { AppText.get(R.string.json_node_name) }
            val children = obj.array("children", required = false)
            require(type == "folder" || children.isEmpty()) { AppText.get(R.string.item_children, name) }
            val tags = obj.array("tags", required = false).map {
                require(it is JsonPrimitive && it.isString) { AppText.get(R.string.tags_invalid, name) }
                it.content
            }
            val actionObject = obj["action"]?.takeUnless { it == JsonNull }?.let {
                require(it is JsonObject) { AppText.get(R.string.action_invalid, name) }; it
            }
            // All legacy fields are consumed here; the returned DTO always has v2 semantics.
            val content = if (version == 1) {
                val legacy = obj.string("content")
                ResourceContent(text = legacy.ifEmpty { actionObject?.string("text").orEmpty() })
            } else if (type == "folder") ResourceContent() else {
                val c = obj["content"] as? JsonObject ?: throw IllegalArgumentException(AppText.get(R.string.content_invalid, name))
                val kind = c.string("type", required = true)
                val contentType = ContentType.entries.firstOrNull { it.name == kind }
                    ?: throw IllegalArgumentException(AppText.get(R.string.content_type_invalid, kind))
                if (contentType == ContentType.TEXT) ResourceContent(text = c.string("text"))
                else {
                    val path = c.string("path", required = true)
                    val mime = c.string("mimeType", required = true)
                    require(path.isNotBlank()) { AppText.get(R.string.media_path_missing, name) }
                    require(validMime(contentType, mime)) { AppText.get(R.string.media_mime_named, name) }
                    ResourceContent(contentType, path = path, mimeType = mime)
                }
            }
            val action = actionObject?.let {
                val actionType = it.string("type", required = true)
                val kind = requireNotNull(ActionType.entries.find { a -> a.name == actionType }) {
                    AppText.get(R.string.action_type_invalid, actionType)
                }
                val target = it.string(if (version == 1) "packageName" else "target")
                if (actionType == "LAUNCH_APP" || actionType == "COPY_AND_LAUNCH")
                    require(target.isNotBlank()) { AppText.get(R.string.target_missing, name) }
                if (kind.needsUrl) {
                    require(content.type == ContentType.TEXT && kind.checkedUrl(content.text) != null) { AppText.get(R.string.web_url_named, name) }
                }
                ExportActionDto(actionType, if (kind.needsUrl) "" else target)
            }
            val created = obj.number("createdAt", now)
            val pinned = obj["isPinned"]?.let {
                require(it is JsonPrimitive && !it.isString && it.booleanOrNull != null) { AppText.get(R.string.json_pinned) }
                it.boolean
            } ?: false
            return ExportNodeDto(obj.string("id").takeIf(String::isNotBlank), type, name,
                obj.number("sortOrder", position.toLong()).also { require(it in 0..Int.MAX_VALUE.toLong()) { AppText.get(R.string.json_sort) } }.toInt(),
                created, obj.number("updatedAt", created), content, tags, action,
                children.mapIndexed { index, child -> branch(child, level + 1, index) }, pinned)
        }
        return ExportFileDto(roots = root.array("roots", required = true).mapIndexed { i, e -> branch(e, 1, i) })
    }

    fun toNodes(file: ExportFileDto, existingIds: Set<String> = emptySet()): List<ResourceNode> {
        require(file.schemaVersion == 2) { AppText.get(R.string.json_schema_unsupported) }
        val used = existingIds.toMutableSet()
        val result = mutableListOf<ResourceNode>()
        fun branch(dto: ExportNodeDto, parentId: String?) {
            val original = dto.id?.takeIf { candidate ->
                runCatching { UUID.fromString(candidate).toString().equals(candidate, ignoreCase = true) }.getOrDefault(false)
            }?.lowercase()
            var id = original ?: UUID.randomUUID().toString()
            while (!used.add(id)) id = UUID.randomUUID().toString()
            result += ResourceNode(id, parentId, NodeType.valueOf(dto.type.uppercase()), dto.name,
                dto.sortOrder, dto.createdAt, dto.updatedAt, dto.content, dto.tags,
                dto.action?.let { ResourceAction(ActionType.valueOf(it.type), it.target) } ?: ResourceAction(), dto.isPinned)
            dto.children.forEach { branch(it, id) }
        }
        file.roots.forEach { branch(it, null) }
        Tree.validate(result)
        return result
    }

    private fun JsonObject.string(key: String, required: Boolean = false): String {
        val value = this[key]
        if (value == null || value == JsonNull) {
            require(!required) { AppText.get(R.string.field_missing, key) }; return ""
        }
        require(value is JsonPrimitive && value.isString) { AppText.get(R.string.field_string, key) }
        return value.content
    }
    private fun JsonObject.array(key: String, required: Boolean): JsonArray {
        val value = this[key]
        if (value == null) { require(!required) { AppText.get(R.string.field_missing, key) }; return JsonArray(emptyList()) }
        require(value is JsonArray) { AppText.get(R.string.field_array, key) }
        return value
    }
    private fun JsonObject.number(key: String, default: Long): Long {
        val value = this[key] ?: return default
        require(value is JsonPrimitive && !value.isString && value.longOrNull != null) { AppText.get(R.string.field_integer, key) }
        return requireNotNull(value.longOrNull).also { require(it >= 0) { AppText.get(R.string.field_negative, key) } }
    }
}
