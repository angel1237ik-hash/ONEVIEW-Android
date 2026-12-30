package com.oneview.app.core.io

import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.EntityResolver
import org.xml.sax.InputSource
import java.io.StringReader
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

/**
 * XXE-safe and entity-expansion-safe XML DOM helper designed to work identically
 * on both standard JVM unit tests and Android ART (where Apache-specific features
 * may throw ParserConfigurationException).
 */
object SafeXmlParser {

    private val ENTITY_DECL_REGEX = Regex("""<!ENTITY\b""", RegexOption.IGNORE_CASE)
    private val DOCTYPE_DECL_REGEX = Regex(
        """<!DOCTYPE\b(?:\[[^\]]*\]|[^>])*>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )

    private fun decodeXmlBytes(bytes: ByteArray): String {
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()
        ) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }
        return bytes.toString(Charsets.UTF_8)
    }

    fun parse(bytes: ByteArray, namespaceAware: Boolean = true): Document {
        val text = stripBom(decodeXmlBytes(bytes))
        if (ENTITY_DECL_REGEX.containsMatchIn(text)) {
            throw SecurityException("XML rejected: custom ENTITY declarations are disallowed for offline safety.")
        }
        // Remove DOCTYPE declarations (common in EPUB 2 NCX/XHTML) to avoid external DTD fetches
        val cleaned = DOCTYPE_DECL_REGEX.replace(text, "")
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = namespaceAware
            isValidating = false
            isExpandEntityReferences = false
            runCatching { isXIncludeAware = false }
            runCatching { setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true) }
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
            runCatching { setAttribute("http://javax.xml.XMLConstants/property/accessExternalDTD", "") }
            runCatching { setAttribute("http://javax.xml.XMLConstants/property/accessExternalSchema", "") }
        }
        val builder = factory.newDocumentBuilder()
        builder.setEntityResolver(EntityResolver { _, _ -> InputSource(StringReader("")) })
        return builder.parse(InputSource(StringReader(cleaned)))
    }

    private fun stripBom(s: String): String = if (s.startsWith('\uFEFF')) s.substring(1) else s

    fun Element.childElements(localName: String? = null): List<Element> {
        val result = mutableListOf<Element>()
        val list = childNodes
        for (i in 0 until list.length) {
            val node = list.item(i)
            if (node.nodeType == Node.ELEMENT_NODE) {
                val el = node as Element
                val name = el.localName ?: el.tagName.substringAfter(':')
                if (localName == null || name == localName) {
                    result.add(el)
                }
            }
        }
        return result
    }

    fun Element.descendantsByLocalName(localName: String): List<Element> {
        val result = mutableListOf<Element>()
        fun walk(node: Node) {
            val list = node.childNodes
            for (i in 0 until list.length) {
                val child = list.item(i)
                if (child.nodeType == Node.ELEMENT_NODE) {
                    val el = child as Element
                    val name = el.localName ?: el.tagName.substringAfter(':')
                    if (name == localName) {
                        result.add(el)
                    }
                    walk(el)
                }
            }
        }
        walk(this)
        return result
    }

    fun Element.firstChildLocal(localName: String): Element? =
        childElements(localName).firstOrNull()

    fun Element.attrLocal(localName: String): String? {
        if (hasAttribute(localName)) return getAttribute(localName)
        val attrs = attributes
        for (i in 0 until attrs.length) {
            val a = attrs.item(i)
            val name = a.localName ?: a.nodeName.substringAfter(':')
            if (name == localName) return a.nodeValue
        }
        return null
    }

    /**
     * Reads an OOXML relationship attribute (e.g., r:id or r:embed) without colliding
     * with unqualified attributes such as `<p:sldId id="256" r:id="rId1"/>`.
     */
    fun Element.attrRel(localName: String): String? {
        val attrs = attributes
        for (i in 0 until attrs.length) {
            val a = attrs.item(i)
            val name = a.localName ?: a.nodeName.substringAfter(':')
            val ns = a.namespaceURI.orEmpty()
            if (name == localName && (ns.contains("relationships") || a.nodeName.startsWith("r:"))) {
                return a.nodeValue
            }
        }
        return attrLocal(localName)
    }
}
