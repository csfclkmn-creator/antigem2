package ai.antigem.theme

import org.json.JSONArray
import org.json.JSONObject

/** The same appearance choices as Settings. Old clients get an explicit retirement message. */
object ThemeMcp {
    const val INSTRUCTIONS = "Use theme_set_mode for System, Light or Dark. Use theme_apply for Eta colors. " +
        "theme_list shows the saved variants and theme_get returns resolved colors. Custom themes and wallpaper are retired."

    private fun prop(type: String, description: String, enum: List<String>? = null) = JSONObject().apply {
        put("type", type); put("description", description)
        enum?.let { put("enum", JSONArray(it)) }
    }

    private fun tool(name: String, description: String, required: List<String> = emptyList(), vararg props: Pair<String, JSONObject>) = JSONObject().apply {
        put("name", name)
        put("description", description)
        put("inputSchema", JSONObject().apply {
            put("type", "object")
            put("properties", JSONObject().apply { props.forEach { (k, v) -> put(k, v) } })
            if (required.isNotEmpty()) put("required", JSONArray(required))
        })
    }

    private val idProp = "id" to prop("string", "Theme id or name (default: the theme on screen)")
    fun tools(): JSONArray = JSONArray().apply {
        put(tool("theme_list", "List the current mode, colors and Eta themes."))
        put(tool("theme_get", "Read resolved colors by theme id.", emptyList(), idProp))
        put(tool("theme_tokens", "List the available read-only color roles."))
        put(tool("theme_apply", "Change only the supplied Eta options. Use eta_light or eta_dark to force a mode.",
            emptyList(), idProp,
            "monet" to prop("boolean", "Use Monet colors"),
            "palette" to prop("string", "Monet palette style", Palette.entries.map { it.name.lowercase() }),
            "accent" to prop("string", "Monet seed", Accent.entries.map { it.name.lowercase() }),
            "pure_black" to prop("boolean", "Black canvas in dark Monet")))
        put(tool("theme_set_mode", "Light, dark, or follow the system.", listOf("mode"),
            "mode" to prop("string", "The mode", listOf("system", "light", "dark"))))
    }

    private fun text(message: String) = JSONObject().put("content", JSONArray().put(JSONObject().put("type", "text").put("text", message)))
    private fun json(o: JSONObject) = text(o.toString(2))
    private fun error(message: String) = text(message).put("isError", true)

    private fun target(args: JSONObject): AppTheme? =
        if (args.has("id")) ThemeManager.find(args.optString("id")) else ThemeManager.current

    private fun themeJson(t: AppTheme) = JSONObject().apply {
        put("id", t.id); put("name", t.name); put("dark", t.dark); put("built_in", true)
    }

    private fun selection() = JSONObject().apply {
        val value = ThemeManager.appearance
        put("monet", value.monet)
        put("palette", value.palette.name.lowercase())
        put("accent", value.accent.name.lowercase())
        put("pure_black", value.pureBlack)
    }

    private fun applyAppearance(args: JSONObject): JSONObject {
        val t = target(args) ?: return error("Unknown theme. Use eta_light or eta_dark.")
        val old = ThemeManager.appearance
        val palette = if (!args.has("palette")) old.palette else
            Palette.entries.firstOrNull { it.name.equals(args.optString("palette"), true) } ?: return error("Unknown palette.")
        val accent = if (!args.has("accent")) old.accent else
            Accent.entries.firstOrNull { it.name.equals(args.optString("accent"), true) } ?: return error("Unknown accent.")
        ThemeManager.update(EtaAppearance(args.optBoolean("monet", old.monet), palette, accent,
            args.optBoolean("pure_black", old.pureBlack)))
        val result = selection()
        if (args.has("id")) result.put("mode", ThemeManager.select(t).lowercase())
        return json(result)
    }

    suspend fun call(name: String, args: JSONObject): JSONObject {
        return try {
            when (name) {
                "theme_list" -> json(selection().apply {
                    put("mode", ThemeManager.mode().lowercase())
                    put("light_side", ThemeManager.lightId); put("dark_side", ThemeManager.darkId); put("on_screen", ThemeManager.current.id)
                    put("themes", JSONArray().apply { ThemeManager.all().forEach { put(themeJson(it)) } })
                })
                "theme_get" -> {
                    val t = target(args) ?: return error("No theme \"${args.optString("id")}\". Use theme_list.")
                    val colors = ThemeManager.resolvedColors(t)
                    json(themeJson(t).apply {
                        put("colors", JSONObject().apply { colors.forEach { (k, v) -> put(k, ThemeTokens.hex(v)) } })
                        put("readability", JSONArray(ThemeTokens.check(colors).ifEmpty { listOf("ok") }))
                    })
                }
                "theme_tokens" -> json(JSONObject().apply {
                    put("seeds", JSONArray(ThemeTokens.seeds))
                    put("tokens", JSONArray().apply {
                        ThemeTokens.all.forEach { put(JSONObject().put("key", it.key).put("group", it.group).put("used_for", it.about)) }
                    })
                })
                "theme_apply" -> applyAppearance(args)
                "theme_set_mode" -> {
                    val m = when (args.optString("mode").lowercase()) { "light" -> "LIGHT"; "dark" -> "DARK"; "system", "auto" -> "SYSTEM"; else -> return error("Use system, light or dark.") }
                    ThemeManager.setMode(m)
                    text("Theme mode is now ${m.lowercase()}.")
                }
                "theme_wallpapers", "theme_create", "theme_update", "theme_duplicate", "theme_delete",
                "theme_import", "theme_export" -> error("Custom themes and wallpaper are retired. Use theme_apply for Eta colors.")
                else -> error("Unknown theme tool.")
            }
        } catch (e: Exception) {
            error(e.message ?: "Theme operation failed.")
        }
    }
}
