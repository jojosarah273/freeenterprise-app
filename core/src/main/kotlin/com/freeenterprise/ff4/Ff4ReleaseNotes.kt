package com.freeenterprise.ff4

/**
 * Turns a release body (GitHub-flavoured markdown) into lines a menu can show.
 *
 * The FF4 menu is a list, and the status box holds two lines, so notes are rendered as rows:
 * the cursor becomes the scroll position and nothing opens a browser. That needs the text
 * flattened first - headings, emphasis, links and code fences are noise in a fixed-advance
 * font, and a long line would run off the panel.
 */
object Ff4ReleaseNotes {

    /** Roughly what fits a row at the small size without wrapping. */
    const val WIDTH = 34

    private val LINK = Regex("\\[([^\\]]+)]\\([^)]*\\)")
    private val INLINE_CODE = Regex("`([^`]*)`")
    private val BOLD = Regex("(\\*\\*|__)(.*?)\\1")
    private val ITALIC = Regex("(\\*|_)([^*_]+)\\1")

    /**
     * Flatten [markdown] into display lines of at most [width] characters.
     *
     * Blank lines are dropped (the menu spaces rows already), bullets keep their dash, and
     * the result is capped at [maxLines] so a huge release cannot build a thousand rows.
     */
    fun lines(markdown: String, width: Int = WIDTH, maxLines: Int = 200): List<String> {
        val out = ArrayList<String>()
        var inFence = false
        for (raw in markdown.replace("\r\n", "\n").split('\n')) {
            val trimmed = raw.trim()
            if (trimmed.startsWith("```")) {
                inFence = !inFence
                continue
            }
            if (inFence) continue
            if (trimmed.isEmpty()) continue
            if (out.size >= maxLines) break

            var text = trimmed
                .replace(Regex("^#{1,6}\\s*"), "")          // headings
                .replace(Regex("^[-*+]\\s+"), "- ")        // bullets
                .replace(Regex("^>\\s*"), "")              // quotes
                .replace(Regex("^---$"), "")               // rules
            text = LINK.replace(text, "$1")
            text = INLINE_CODE.replace(text, "$1")
            text = BOLD.replace(text, "$2")
            text = ITALIC.replace(text, "$2")
            text = text.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
            if (text.isBlank()) continue

            out.addAll(wrap(text, width))
            if (out.size >= maxLines) break
        }
        return out.take(maxLines)
    }

    /** Word wrap, breaking a single over-long word rather than letting it run off. */
    private fun wrap(text: String, width: Int): List<String> {
        if (text.length <= width) return listOf(text)
        val lines = ArrayList<String>()
        var rest = text
        while (rest.length > width) {
            val cut = rest.lastIndexOf(' ', width)
            val at = if (cut <= 0) width else cut
            lines.add(rest.substring(0, at).trimEnd())
            rest = rest.substring(at).trimStart()
        }
        if (rest.isNotEmpty()) lines.add(rest)
        return lines
    }
}
