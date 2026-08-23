package com.bayshier.androidmcp.adb

import javax.xml.parsers.DocumentBuilderFactory

/**
 * Parses `uiautomator dump` XML into a compact, token-efficient element list.
 * Agents burn tokens on giant XML — we emit one line per interactive node:
 *   [idx] class  text=".."  id=".."  bounds=[x1,y1][x2,y2]  clickable
 * plus a coordinate index so the agent can tap without re-reading the tree.
 */
object UiTreeParser {

    data class Node(
        val className: String,
        val text: String,
        val contentDesc: String,
        val resourceId: String,
        val bounds: Bounds,
        val clickable: Boolean,
        val scrollable: Boolean,
    ) {
        data class Bounds(val x1: Int, val y1: Int, val x2: Int, val y2: Int) {
            val centerX get() = (x1 + x2) / 2
            val centerY get() = (y1 + y2) / 2
        }
    }

    fun parse(xml: String): List<Node> {
        val doc = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
        }.newDocumentBuilder().parse(xml.byteInputStream())
        val out = mutableListOf<Node>()
        walk(doc.documentElement, out)
        return out
    }

    private fun walk(el: org.w3c.dom.Element, out: MutableList<Node>) {
        if (el.tagName == "node") {
            val node = Node(
                className = el.getAttribute("class"),
                text = el.getAttribute("text"),
                contentDesc = el.getAttribute("content-desc"),
                resourceId = el.getAttribute("resource-id"),
                bounds = parseBounds(el.getAttribute("bounds")),
                clickable = el.getAttribute("clickable") == "true",
                scrollable = el.getAttribute("scrollable") == "true",
            )
            if (node.text.isNotBlank() || node.contentDesc.isNotBlank() ||
                node.resourceId.isNotBlank() || node.clickable || node.scrollable
            ) {
                out += node
            }
        }
        var i = 0
        while (i < el.childNodes.length) {
            val child = el.childNodes.item(i)
            if (child is org.w3c.dom.Element) walk(child, out)
            i++
        }
    }

    private fun parseBounds(s: String): Node.Bounds {
        val m = Regex("\\[(\\d+),(\\d+)\\]\\[(\\d+),(\\d+)\\]").find(s) ?: return Node.Bounds(0, 0, 0, 0)
        val (x1, y1, x2, y2) = m.destructured
        return Node.Bounds(x1.toInt(), y1.toInt(), x2.toInt(), y2.toInt())
    }

    /** Compact one-line-per-node rendering with a tap-ready index. */
    fun render(nodes: List<Node>): String =
        nodes.mapIndexed { i, n ->
            buildString {
                append("[${i}] ")
                append(n.className.substringAfterLast('.'))
                if (n.text.isNotBlank()) append(" text=\"${n.text.take(40)}\"")
                if (n.contentDesc.isNotBlank()) append(" desc=\"${n.contentDesc.take(40)}\"")
                if (n.resourceId.isNotBlank()) append(" id=${n.resourceId.substringAfterLast('/')}")
                append(" @(${n.bounds.centerX},${n.bounds.centerY})")
                if (n.clickable) append(" clickable")
                if (n.scrollable) append(" scrollable")
            }
        }.joinToString("\n")

    /** Resolve a text/desc/id substring query to tap coordinates. */
    fun resolve(nodes: List<Node>, query: String): Node.Bounds? =
        nodes.firstOrNull { n ->
            n.text.contains(query, ignoreCase = true) ||
                n.contentDesc.contains(query, ignoreCase = true) ||
                n.resourceId.substringAfterLast('/').contains(query, ignoreCase = true)
        }?.bounds
}
