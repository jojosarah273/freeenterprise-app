package com.freeenterprise.app

import com.freeenterprise.ff4.Ff4FlagEditor
import org.json.JSONArray
import org.json.JSONObject

/** One control from the site's compiled ui_spec.json. */
class UiControl(
    val flag: String,
    val title: String,
    val type: String,          // "toggle", "select", "separator"
    val hard: Boolean,
    val compact: Boolean,
    val nullFlag: Boolean,
    val important: Boolean,
    val description: String?,  // HTML, rendered as text
    val subcontrols: List<UiControl>,
) {
    val isContainer: Boolean get() = flag.startsWith("@")
    val isSelect: Boolean get() = type == "select"
    val isSeparator: Boolean get() = type == "separator"
}

class UiSection(val title: String, val controls: List<UiControl>)

/**
 * Parses assets/spec/ui_spec.json (extracted from the site's compiled uispec.js).
 *
 * Which flags exist is the engine's business; this only decides what the menu shows. The one
 * exception is the doors/entrances switch in `:core` ([Ff4FlagEditor.DOORS_ENABLED]), kept there
 * so the editor and the preset loader cannot disagree about it.
 */
object UiSpec {
    val DOORS_ENABLED: Boolean get() = Ff4FlagEditor.DOORS_ENABLED

    fun isHidden(flag: String): Boolean = !DOORS_ENABLED && Ff4FlagEditor.isDoorsFamily(flag)

    fun parse(raw: String): List<UiSection> {
        val sections = mutableListOf<UiSection>()
        val arr = JSONArray(raw)
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val title = o.getString("title")
            // The DOORS section is entirely doors/entrances randomization.
            if (!DOORS_ENABLED && title.equals("DOORS", ignoreCase = true)) continue
            val controls = parseControls(o.optJSONArray("controls") ?: JSONArray())
            if (controls.isEmpty()) continue
            sections.add(UiSection(title = title, controls = controls))
        }
        return sections
    }

    private fun parseControls(arr: JSONArray): List<UiControl> {
        val out = mutableListOf<UiControl>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (isHidden(o.optString("flag", ""))) continue
            out.add(parseControl(o))
        }
        return out
    }

    private fun parseControl(o: JSONObject): UiControl {
        val subs = o.optJSONArray("subcontrols")
        return UiControl(
            flag = o.optString("flag", ""),
            title = o.optString("title", ""),
            type = o.optString("type", "toggle"),
            hard = o.optBoolean("hard", false),
            compact = o.optBoolean("compact", false),
            nullFlag = o.optBoolean("null", false),
            important = o.optBoolean("important", false),
            description = if (o.has("description") && !o.isNull("description")) o.getString("description") else null,
            subcontrols = if (subs != null) parseControls(subs) else emptyList(),
        )
    }
}