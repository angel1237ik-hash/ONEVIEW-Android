package com.oneview.app.engines.structured

import com.oneview.app.core.io.SafeXmlParser
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.w3c.dom.Element
import org.w3c.dom.Node

/**
 * Reading appearance themes for reflowable document viewers (EPUB, Markdown, RTF).
 * Never applied silently to fixed-layout fidelity viewers like PDF.
 */
enum class ReaderTheme(val label: String) {
    LIGHT("Light"),
    SEPIA("Sepia"),
    DARK("Dark")
}

/**
 * Cell-level visual and formula metadata for XLSX/ODS spreadsheets.
 */
data class SpreadsheetCellMeta(
    val formula: String? = null,
    val isBold: Boolean = false,
    val textColorHex: String? = null,
    val bgColorHex: String? = null,
    val horizontalAlign: String? = null, // "left" | "center" | "right"
    val colSpan: Int = 1,
    val rowSpan: Int = 1
)

/**
 * Structured JSON tree node for collapsible, syntax-colored inspection.
 */
enum class JsonValueKind {
    OBJECT,
    ARRAY,
    STRING,
    NUMBER,
    BOOLEAN,
    NULL
}

data class JsonTreeRow(
    val id: String,
    val path: String,
    val keyLabel: String?,
    val kind: JsonValueKind,
    val depth: Int,
    val valuePreview: String,
    val isExpandable: Boolean,
    val isExpanded: Boolean,
    val childCount: Int = 0
)

object StructuredTreeParsers {

    private val jsonParser = Json {
        isLenient = false
        ignoreUnknownKeys = true
    }

    /**
     * Parses raw JSON into a JsonElement tree, returning a descriptive error on malformed syntax.
     */
    fun parseJsonElement(raw: String): Result<JsonElement> = runCatching {
        jsonParser.parseToJsonElement(raw)
    }

    private val simpleKey = Regex("[^.\\[\\]\"']+")

    /** Quotes keys containing path punctuation so {"a.b":1} and {"a":{"b":1}} get different row ids. */
    private fun childPath(parent: String, key: String): String =
        if (simpleKey.matches(key)) "$parent.$key" else "$parent[${JsonPrimitive(key)}]"

    /**
     * Flattens a JsonElement tree into visible rows based on currently expanded paths
     * and optional search query. Bounded to maxRows to keep Compose LazyColumn responsive.
     */
    fun flattenJson(
        root: JsonElement,
        expandedPaths: Set<String>,
        searchQuery: String = "",
        maxRows: Int = 4_000
    ): List<JsonTreeRow> {
        val out = ArrayList<JsonTreeRow>(minOf(256, maxRows))
        val query = searchQuery.trim()
        val hasQuery = query.isNotEmpty()

        fun matchesSubtree(key: String?, el: JsonElement): Boolean {
            if (!hasQuery) return true
            if (key != null && key.contains(query, ignoreCase = true)) return true
            return when (el) {
                is JsonPrimitive -> el.content.contains(query, ignoreCase = true)
                is JsonObject -> el.entries.any { (k, v) -> matchesSubtree(k, v) }
                is JsonArray -> el.any { matchesSubtree(null, it) }
            }
        }

        fun visit(key: String?, path: String, el: JsonElement, depth: Int) {
            if (out.size >= maxRows) return
            if (hasQuery && !matchesSubtree(key, el)) return

            when (el) {
                is JsonObject -> {
                    val count = el.size
                    val expanded = hasQuery || path in expandedPaths
                    out.add(
                        JsonTreeRow(
                            id = path,
                            path = path,
                            keyLabel = key,
                            kind = JsonValueKind.OBJECT,
                            depth = depth,
                            valuePreview = "{ $count ${if (count == 1) "key" else "keys"} }",
                            isExpandable = count > 0,
                            isExpanded = expanded,
                            childCount = count
                        )
                    )
                    if (expanded) {
                        for ((childKey, childVal) in el.entries) {
                            val childPath = childPath(path, childKey)
                            visit(childKey, childPath, childVal, depth + 1)
                            if (out.size >= maxRows) return
                        }
                    }
                }
                is JsonArray -> {
                    val count = el.size
                    val expanded = hasQuery || path in expandedPaths
                    out.add(
                        JsonTreeRow(
                            id = path,
                            path = path,
                            keyLabel = key,
                            kind = JsonValueKind.ARRAY,
                            depth = depth,
                            valuePreview = "[ $count ${if (count == 1) "item" else "items"} ]",
                            isExpandable = count > 0,
                            isExpanded = expanded,
                            childCount = count
                        )
                    )
                    if (expanded) {
                        el.forEachIndexed { idx, childVal ->
                            val childPath = "$path[$idx]"
                            visit("[$idx]", childPath, childVal, depth + 1)
                            if (out.size >= maxRows) return
                        }
                    }
                }
                is JsonNull -> {
                    out.add(
                        JsonTreeRow(
                            id = path,
                            path = path,
                            keyLabel = key,
                            kind = JsonValueKind.NULL,
                            depth = depth,
                            valuePreview = "null",
                            isExpandable = false,
                            isExpanded = false
                        )
                    )
                }
                is JsonPrimitive -> {
                    val (kind, preview) = when {
                        el.isString -> JsonValueKind.STRING to "\"${el.content}\""
                        el.content == "true" || el.content == "false" -> JsonValueKind.BOOLEAN to el.content
                        el.content.toDoubleOrNull() != null -> JsonValueKind.NUMBER to el.content
                        else -> JsonValueKind.STRING to el.content
                    }
                    out.add(
                        JsonTreeRow(
                            id = path,
                            path = path,
                            keyLabel = key,
                            kind = kind,
                            depth = depth,
                            valuePreview = preview,
                            isExpandable = false,
                            isExpanded = false
                        )
                    )
                }
            }
        }

        visit(null, "$", root, 0)
        return out
    }

    /**
     * Collects expandable container paths up to maxDepth (for "Expand all" or default initial expansion).
     */
    fun collectJsonExpandablePaths(
        root: JsonElement,
        maxDepth: Int = 8,
        maxPaths: Int = 1_500
    ): Set<String> {
        val paths = LinkedHashSet<String>()
        fun walk(path: String, el: JsonElement, depth: Int) {
            if (depth > maxDepth || paths.size >= maxPaths) return
            when (el) {
                is JsonObject -> {
                    if (el.isNotEmpty()) {
                        paths.add(path)
                        for ((k, v) in el.entries) walk(childPath(path, k), v, depth + 1)
                    }
                }
                is JsonArray -> {
                    if (el.isNotEmpty()) {
                        paths.add(path)
                        el.forEachIndexed { idx, v -> walk("$path[$idx]", v, depth + 1) }
                    }
                }
                else -> Unit
            }
        }
        walk("$", root, 0)
        return paths
    }

    /**
     * Structured XML tree node (parsed strictly with XXE-disabled SafeXmlParser).
     */
    data class XmlTreeNode(
        val path: String,
        val tagName: String,
        val namespaceUri: String?,
        val attributes: List<Pair<String, String>>,
        val textValue: String?,
        val children: List<XmlTreeNode>
    )

    data class XmlTreeRow(
        val id: String,
        val node: XmlTreeNode,
        val depth: Int,
        val isExpandable: Boolean,
        val isExpanded: Boolean
    )

    fun parseXmlTree(raw: String): Result<XmlTreeNode> = runCatching {
        val doc = SafeXmlParser.parse(raw.toByteArray(Charsets.UTF_8), namespaceAware = true)
        fun convert(el: Element, path: String): XmlTreeNode {
            val attrs = ArrayList<Pair<String, String>>()
            val attrMap = el.attributes
            if (attrMap != null) {
                for (i in 0 until attrMap.length) {
                    val attr = attrMap.item(i)
                    attrs.add(attr.nodeName to (attr.nodeValue ?: ""))
                }
            }
            val childElements = ArrayList<XmlTreeNode>()
            val directText = StringBuilder()
            val nodes = el.childNodes
            val tagCounters = HashMap<String, Int>()
            for (i in 0 until nodes.length) {
                val n = nodes.item(i)
                when (n.nodeType) {
                    Node.ELEMENT_NODE -> {
                        val childEl = n as Element
                        val name = childEl.tagName
                        val idx = tagCounters.getOrDefault(name, 0)
                        tagCounters[name] = idx + 1
                        val childPath = "$path/$name[$idx]"
                        childElements.add(convert(childEl, childPath))
                    }
                    Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> {
                        val trimmed = n.nodeValue?.trim().orEmpty()
                        if (trimmed.isNotEmpty()) {
                            if (directText.isNotEmpty()) directText.append(' ')
                            directText.append(trimmed)
                        }
                    }
                }
            }
            return XmlTreeNode(
                path = path,
                tagName = el.tagName,
                namespaceUri = el.namespaceURI,
                attributes = attrs,
                textValue = directText.toString().takeIf { it.isNotEmpty() },
                children = childElements
            )
        }
        val rootEl = doc.documentElement
        convert(rootEl, "/${rootEl.tagName}")
    }

    fun flattenXml(
        root: XmlTreeNode,
        expandedPaths: Set<String>,
        searchQuery: String = "",
        maxRows: Int = 4_000
    ): List<XmlTreeRow> {
        val out = ArrayList<XmlTreeRow>(minOf(256, maxRows))
        val query = searchQuery.trim()
        val hasQuery = query.isNotEmpty()

        fun matches(node: XmlTreeNode): Boolean {
            if (!hasQuery) return true
            if (node.tagName.contains(query, ignoreCase = true)) return true
            if (node.textValue?.contains(query, ignoreCase = true) == true) return true
            if (node.attributes.any { (k, v) -> k.contains(query, ignoreCase = true) || v.contains(query, ignoreCase = true) }) {
                return true
            }
            return node.children.any { matches(it) }
        }

        fun visit(node: XmlTreeNode, depth: Int) {
            if (out.size >= maxRows) return
            if (hasQuery && !matches(node)) return
            val expandable = node.children.isNotEmpty()
            val expanded = hasQuery || node.path in expandedPaths
            out.add(
                XmlTreeRow(
                    id = node.path,
                    node = node,
                    depth = depth,
                    isExpandable = expandable,
                    isExpanded = expanded
                )
            )
            if (expanded) {
                for (child in node.children) {
                    visit(child, depth + 1)
                    if (out.size >= maxRows) return
                }
            }
        }

        visit(root, 0)
        return out
    }

    fun collectXmlExpandablePaths(
        root: XmlTreeNode,
        maxDepth: Int = 8,
        maxPaths: Int = 1_500
    ): Set<String> {
        val paths = LinkedHashSet<String>()
        fun walk(node: XmlTreeNode, depth: Int) {
            if (depth > maxDepth || paths.size >= maxPaths) return
            if (node.children.isNotEmpty()) {
                paths.add(node.path)
                node.children.forEach { walk(it, depth + 1) }
            }
        }
        walk(root, 0)
        return paths
    }
}
