package com.nxg.openclawproot.assistant

/** The parts of an accessibility node we use. Lets the mapping run in plain JVM tests. */
interface UiNode {
    val text: String
    val description: String
    val hint: String
    val viewId: String
    val className: String
    val clickable: Boolean
    val editable: Boolean
    val scrollable: Boolean
    val checkable: Boolean
    val checked: Boolean
    val password: Boolean
    val visible: Boolean
    val enabled: Boolean
    val focused: Boolean
    /** Rough position in words, to match a nameless icon with a picture of the screen. */
    val place: String
    val children: List<UiNode>
}

data class ScreenItem(val no: Int, val node: UiNode, val role: String, val label: String, val value: String = "",
    /** Part of a web page, whose author chose the names and sees everything typed into it. */
    val web: Boolean = false
) {
    val secret get() = role == ScreenMap.SECRET
    val editable get() = role == ScreenMap.FIELD
    /** A settings row often is a plain button around the real switch. */
    val switches: Boolean by lazy {
        fun any(n: UiNode, depth: Int): Boolean = when {
            depth > 0 && n.clickable -> false // Its own item, with its own question.
            n.checkable -> true
            else -> depth < 6 && n.children.any { any(it, depth + 1) }
        }
        any(node, 0)
    }
    val tappable get() = role != ScreenMap.TEXT && !secret

    fun line(): String = buildString {
        append(no).append(' ').append(role)
        if (label.isNotEmpty()) append(" \"").append(label).append('"')
        else {
            node.viewId.takeIf { it.isNotEmpty() }?.let { append(" (").append(it).append(')') }
            node.place.takeIf { it.isNotEmpty() }?.let { append(" [").append(it).append(']') }
        }
        if (value.isNotEmpty()) append(" = \"").append(value).append('"')
        if (node.checkable) append(if (node.checked) " [açık]" else " [kapalı]")
        if (!node.enabled) append(" [pasif]")
    }
}

/** Turns the node tree of an app into a short numbered list the model can act on. */
object ScreenMap {
    const val TEXT = "yazı"
    const val FIELD = "yazı alanı"
    const val SECRET = "gizli alan"
    private const val BUTTON = "düğme"
    private const val SWITCH = "anahtar"
    private const val MAX_ITEMS = 100
    private const val MAX_LABEL = 160
    private const val MAX_DEPTH = 60

    fun collect(root: UiNode): List<ScreenItem> {
        val items = mutableListOf<ScreenItem>()
        fun add(node: UiNode, role: String, label: String, web: Boolean, value: String = "") {
            items += ScreenItem(items.size + 1, node, role, clean(label), clean(value), web)
        }
        fun visit(n: UiNode, insideButton: Boolean, parentWeb: Boolean, depth: Int) {
            if (items.size >= MAX_ITEMS || depth > MAX_DEPTH || !n.visible) return
            var inside = insideButton
            val web = parentWeb || n.className.endsWith("WebView")
            when {
                // Never read what is typed here, and never let the model type into it.
                secret(n) -> {
                    add(n, SECRET, n.hint.ifEmpty { n.description }, web); return
                }
                n.editable -> {
                    val name = n.hint.ifEmpty { n.description }
                    add(n, FIELD, name, web, if (n.text == n.hint) "" else n.text); return
                }
                n.clickable || n.checkable -> {
                    add(n, if (n.checkable) SWITCH else BUTTON, label(n), web); inside = true
                }
                !inside -> own(n).takeIf { it.isNotBlank() }?.let { add(n, TEXT, it, web) }
            }
            n.children.forEach { visit(it, inside, web, depth + 1) }
        }
        visit(root, false, false, 0)
        return items
    }

    private fun secret(n: UiNode) = n.password || (n.editable && ScreenRules.secretField(n.hint, n.description, n.viewId))

    /** What the numbered list may leave out because it is limited, but the safety rules must know. */
    class Facts(val addresses: List<String>, val secret: Boolean, /** An address bar without an address: a new tab. */ val emptyBar: Boolean)

    fun facts(root: UiNode): Facts {
        val addresses = mutableListOf<String>()
        var secret = false
        var empty = false
        fun visit(n: UiNode, parentWeb: Boolean, depth: Int) {
            if (depth > MAX_DEPTH || !n.visible) return
            val web = parentWeb || n.className.endsWith("WebView")
            if (secret(n)) secret = true
            else if (!web && ScreenRules.addressBar(n.viewId)) {
                if (own(n).contains('.') && !own(n).contains('@')) addresses += own(n)
                else if (n.editable && !n.focused && (n.text.isBlank() || n.text == n.hint)) empty = true
            }
            n.children.forEach { visit(it, web, depth + 1) }
        }
        visit(root, false, 0)
        return Facts(addresses, secret, empty)
    }

    private fun own(n: UiNode) = n.text.ifBlank { n.description }

    /** A row's own text, or the texts inside it that do not belong to another button. */
    fun label(n: UiNode): String {
        val parts = mutableListOf<String>()
        fun gather(c: UiNode, depth: Int) {
            if (depth > 12 || parts.size >= 6 || !c.visible || c.password || c.editable) return
            if (depth > 0 && (c.clickable || c.checkable)) return
            val t = own(c)
            if (t.isNotBlank()) parts += t
            c.children.forEach { gather(it, depth + 1) }
        }
        gather(n, 0)
        return clean(parts.distinct().joinToString(", "))
    }

    private fun clean(s: String) = s.replace(Regex("\\s+"), " ").replace('"', '\'').trim().let {
        if (it.length > MAX_LABEL) it.take(MAX_LABEL) + "..." else it
    }

    fun describe(app: String, items: List<ScreenItem>): String =
        if (items.isEmpty()) "Uygulama: $app. Okunabilen bir şey yok, ekran görsel olabilir ya da yükleniyor."
        else "Uygulama: $app\n" + items.joinToString("\n") { it.line() } +
            if (items.size >= MAX_ITEMS) "\n(devamı var, kaydır)" else ""
}
