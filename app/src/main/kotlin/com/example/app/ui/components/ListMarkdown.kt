package com.example.app.ui.components

/**
 * Markdown-style lists for chat messages: `1.` decimal,
 * `a.` alphabetic, `i.` roman, `*` bullets and `[]`
 * checklists (`[x]` ticks an item).
 *
 * The composer uses [continuationEdit] so pressing Enter
 * inside a list item writes the next marker by itself —
 * and Enter on an empty item ends the list. The bubble
 * renderer uses [parseForRender] to draw markers with a
 * hanging indent. Both share one parser so what the
 * composer writes is exactly what the bubble draws.
 */
object ListMarkdown {

    enum class Kind { DECIMAL, ALPHA, ROMAN, BULLET, CHECKLIST }

    /** One parsed list line. [marker] is what the renderer
     * draws ("1.", "a.", "•"); [value] is the item's number
     * in its sequence (1-based; 0 for bullets and checklist
     * items). [checked] is the checklist tick state. */
    data class Item(
        val indent: String,
        val marker: String,
        val kind: Kind,
        val value: Int,
        val content: String,
        val uppercase: Boolean = false,
        val bulletChar: Char = '•',
        val checked: Boolean = false,
    )

    /** A text replacement the composer applies after Enter. */
    data class Edit(val start: Int, val end: Int, val text: String, val cursor: Int)

    private val romanPattern = Regex("(?i)^(xl|l?x{0,3})(ix|iv|v?i{0,3})$")

    /**
     * Strict single-line parse: decimal (`12.`), roman
     * (`i.`/`iv.`/`X.`), single-letter alpha (`a.`) and
     * bullets (`* `, `• `, `- `). A space (or end of line
     * right after the marker's space) is required after the
     * marker, so "3.5" and "Mr. Smith" stay plain text.
     * Multi-letter alpha (`aa.`) is only accepted through
     * [itemAt], where the surrounding block proves it.
     */
    fun parseStrict(line: String): Item? {
        val indent = line.takeWhile { it == ' ' }
        val rest = line.drop(indent.length)
        // Checklist: `[] ` (or `[ ] `) opens an unticked
        // item, `[x] ` a ticked one. The space after the
        // brackets is required, like every other marker.
        if (rest.startsWith("[] ") || rest == "[] ") {
            return Item(indent, "[]", Kind.CHECKLIST, 0, rest.drop(3))
        }
        if (rest.length >= 4 && rest[0] == '[' && rest[2] == ']' && rest[3] == ' ') {
            when (rest[1]) {
                ' ' -> return Item(indent, "[]", Kind.CHECKLIST, 0, rest.drop(4))
                'x', 'X' -> return Item(indent, "[x]", Kind.CHECKLIST, 0, rest.drop(4), checked = true)
            }
        }
        if (rest.length >= 2 && rest[1] == ' ' && (rest[0] == '*' || rest[0] == '•' || rest[0] == '-')) {
            return Item(indent, "•", Kind.BULLET, 0, rest.drop(2), bulletChar = rest[0])
        }
        val dot = rest.indexOf('.')
        if (dot <= 0) return null
        if (dot + 1 >= rest.length || rest[dot + 1] != ' ') return null
        val token = rest.take(dot)
        val content = rest.drop(dot + 2)
        if (token.all { it.isDigit() }) {
            if (token.length > 9) return null
            return Item(indent, "$token.", Kind.DECIMAL, token.toInt(), content)
        }
        if (!token.all { it.isLetter() }) return null
        val upper = token.first().isUpperCase()
        if (romanPattern.matches(token)) {
            return Item(indent, "$token.", Kind.ROMAN, romanToInt(token), content, uppercase = upper)
        }
        if (token.length == 1) {
            return Item(indent, "$token.", Kind.ALPHA, alphaToInt(token), content, uppercase = upper)
        }
        return null
    }

    /**
     * The list item at [index] in [lines], block-aware: a
     * multi-letter alpha token (`aa.`) counts when the item
     * above belongs to an alpha block. Null when the line
     * is not a list item.
     */
    fun itemAt(lines: List<String>, index: Int): Item? {
        parseStrict(lines[index])?.let { return it }
        // Multi-letter alpha continuation (…z. → aa. → ab.).
        val above = if (index > 0) blockKind(lines, index - 1) else null
        if (above != Kind.ALPHA) return null
        val line = lines[index]
        val indent = line.takeWhile { it == ' ' }
        val rest = line.drop(indent.length)
        val dot = rest.indexOf('.')
        if (dot <= 1 || dot + 1 >= rest.length || rest[dot + 1] != ' ') return null
        val token = rest.take(dot)
        if (token.length > 3 || !token.all { it.isLetter() }) return null
        return Item(
            indent, "$token.", Kind.ALPHA, alphaToInt(token),
            rest.drop(dot + 2), uppercase = token.first().isUpperCase(),
        )
    }

    /** The kind of the list block [index] belongs to: the
     * topmost item of the contiguous block decides, so an
     * alpha list passing through `i.` stays alpha instead
     * of turning roman. Null when [index] is no item. */
    fun blockKind(lines: List<String>, index: Int): Kind? {
        var top: Item? = null
        var i = index
        while (i >= 0) {
            val item = parseStrict(lines[i]) ?: break
            top = item
            i--
        }
        return top?.kind
    }

    /** The marker that follows [item] inside its block. A
     * checklist item always continues as a checklist, even
     * under another list kind. */
    fun nextMarker(lines: List<String>, index: Int, item: Item): String {
        val kind = if (item.kind == Kind.CHECKLIST) Kind.CHECKLIST else blockKind(lines, index) ?: item.kind
        val marker = when (kind) {
            Kind.BULLET -> "${item.bulletChar} "
            Kind.CHECKLIST -> "[] "
            Kind.DECIMAL -> "${item.value + 1}. "
            Kind.ALPHA -> "${intToAlpha(alphaValueOf(lines, index, item) + 1, item.uppercase)}. "
            Kind.ROMAN -> "${intToRoman(romanValueOf(lines, index, item) + 1, item.uppercase)}. "
        }
        return item.indent + marker
    }

    /**
     * [text] with the checklist tick on line [lineIndex]
     * flipped (`[]` ↔ `[x]`), indent and content kept.
     * Null when that line is no checklist item. The bubble
     * uses it to tick items on the sender's own messages
     * through the normal edit path.
     */
    fun toggleChecklistLine(text: String, lineIndex: Int): String? {
        val lines = text.split('\n').toMutableList()
        val line = lines.getOrNull(lineIndex) ?: return null
        val item = parseStrict(line) ?: return null
        if (item.kind != Kind.CHECKLIST) return null
        val marker = if (item.checked) "[] " else "[x] "
        lines[lineIndex] = item.indent + marker + item.content
        return lines.joinToString("\n")
    }

    private fun alphaValueOf(lines: List<String>, index: Int, item: Item): Int {
        val token = lines[index].trimStart().substringBefore('.')
        return if (token.all { it.isLetter() }) alphaToInt(token) else item.value
    }

    private fun romanValueOf(lines: List<String>, index: Int, item: Item): Int {
        val token = lines[index].trimStart().substringBefore('.')
        return if (romanPattern.matches(token)) romanToInt(token) else item.value
    }

    /**
     * When [newText] is [oldText] plus exactly one inserted
     * newline (an Enter press, not a paste), returns the
     * edit that continues or ends the list. Enter on a
     * filled item inserts the next marker; Enter on an
     * empty item removes the marker and the newline, which
     * ends the list. Null when no list is involved.
     */
    fun continuationEdit(oldText: String, newText: String, cursor: Int): Edit? {
        if (newText.length != oldText.length + 1) return null
        var i = 0
        while (i < oldText.length && oldText[i] == newText[i]) i++
        if (newText[i] != '\n') return null
        if (newText.substring(i + 1) != oldText.substring(i)) return null
        if (cursor != i + 1) return null
        val lineStart = newText.lastIndexOf('\n', i - 1) + 1
        val lines = newText.substring(0, i).split('\n')
        val index = lines.lastIndex
        val item = itemAt(lines, index) ?: return null
        return if (item.content.isBlank()) {
            // Empty item + Enter: the list ends here.
            Edit(start = lineStart, end = i + 1, text = "", cursor = lineStart)
        } else {
            val marker = nextMarker(lines, index, item)
            Edit(start = i + 1, end = i + 1, text = marker, cursor = i + 1 + marker.length)
        }
    }

    /** Per-line parse for rendering, block-aware like the
     * composer so `aa.` items draw as list items too. */
    fun parseForRender(lines: List<String>): List<Item?> =
        lines.indices.map { itemAt(lines, it) }

    fun romanToInt(token: String): Int {
        val values = mapOf('i' to 1, 'v' to 5, 'x' to 10, 'l' to 50, 'c' to 100, 'd' to 500, 'm' to 1000)
        var total = 0
        var previous = 0
        for (ch in token.lowercase().reversed()) {
            val value = values[ch] ?: return 0
            if (value < previous) total -= value else total += value
            previous = maxOf(previous, value)
        }
        return total
    }

    fun intToRoman(value: Int, uppercase: Boolean): String {
        if (value <= 0) return if (uppercase) "I" else "i"
        val table = listOf(
            1000 to "m", 900 to "cm", 500 to "d", 400 to "cd",
            100 to "c", 90 to "xc", 50 to "l", 40 to "xl",
            10 to "x", 9 to "ix", 5 to "v", 4 to "iv", 1 to "i",
        )
        var remaining = value
        val out = StringBuilder()
        for ((amount, glyph) in table) {
            while (remaining >= amount) {
                out.append(glyph)
                remaining -= amount
            }
        }
        return if (uppercase) out.toString().uppercase() else out.toString()
    }

    fun alphaToInt(token: String): Int {
        var value = 0
        for (ch in token.lowercase()) {
            if (ch !in 'a'..'z') return 0
            value = value * 26 + (ch - 'a' + 1)
        }
        return value
    }

    fun intToAlpha(value: Int, uppercase: Boolean): String {
        var remaining = maxOf(value, 1)
        val out = StringBuilder()
        while (remaining > 0) {
            remaining--
            out.append('a' + (remaining % 26))
            remaining /= 26
        }
        val letters = out.reverse().toString()
        return if (uppercase) letters.uppercase() else letters
    }
}
