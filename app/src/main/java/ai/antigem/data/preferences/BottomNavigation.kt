package ai.antigem.data.preferences

import ai.antigem.domain.model.AgentKind
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal enum class NavigationStyle { PILLS, BOTTOM, BOTH }
internal enum class NavigationSize { COMPACT, DEFAULT, LARGE }

@Serializable
internal data class NavigationChat(
    val id: String,
    val title: String,
    val agent: AgentKind,
    val icon: String = "bookmark",
    val image: String? = null
) : java.io.Serializable {
    // Page order is comma separated. Keep provider IDs opaque and case sensitive.
    val key get() = keyFor(id)

    companion object {
        fun keyFor(id: String) = "conversation:" + id.replace("%", "%25").replace(",", "%2C")
    }
}

internal data class BottomNavigation(
    val style: NavigationStyle = NavigationStyle.PILLS,
    val pins: List<String> = defaultPins,
    val overview: List<String> = pages,
    val size: NavigationSize = NavigationSize.DEFAULT,
    val hideWithKeyboard: Boolean = true,
    val haptics: Boolean = true,
    val chats: Map<String, NavigationChat> = emptyMap()
) {
    val enabled get() = style != NavigationStyle.PILLS
    val showPills get() = style != NavigationStyle.BOTTOM

    // Keep the saved Network slot while the interceptor is off. Fill a short bar
    // temporarily so a feature change never leaves fewer than three pages.
    fun visiblePins(network: Boolean): List<String> {
        if (network || "network" !in pins) return pins
        val available = pins - "network"
        return (available + defaultPins).distinct().take(maxOf(minPins + chats.size, available.size))
    }

    fun withVisiblePins(order: List<String>, network: Boolean): BottomNavigation {
        val next = order.filter { it in pages || it in chats }.distinct().toMutableList()
        if (next.count { it in pages } < minPins) return this
        if (!network && "network" in pins && "network" !in next) {
            next.add(pins.indexOf("network").coerceAtMost(next.size), "network")
        }
        return copy(pins = next, chats = chats.filterKeys { it in next })
    }

    fun shortcutKey(id: String, agent: AgentKind): String? {
        if (chats.isEmpty()) return null
        val key = NavigationChat.keyFor(id)
        return key.takeIf { chats[it]?.agent == agent }
    }

    fun withChat(chat: NavigationChat): BottomNavigation {
        if (chat.id.isBlank()) return this
        return copy(pins = if (chat.key in chats) pins else pins + chat.key,
            chats = chats + (chat.key to chat))
    }

    fun withoutChat(id: String): BottomNavigation {
        val key = NavigationChat.keyFor(id)
        return if (key in chats) copy(pins = pins - key, chats = chats - key) else this
    }

    fun savedChats() = Json.encodeToString(chats.values.toList())

    fun withOverviewOrder(order: List<String>): BottomNavigation {
        val next = order.toMutableList()
        if ("network" !in next) next.add(overview.indexOf("network").coerceIn(0, next.size), "network")
        return copy(overview = next)
    }

    companion object {
        const val minPins = 3
        val pages = listOf("chat", "ide", "terminal", "browser", "notes", "files", "run", "private", "teams", "network")
        val defaultPins = listOf("chat", "ide", "terminal", "files")

        fun restore(style: String?, pins: String?, size: String?,
                    hideWithKeyboard: Boolean?, haptics: Boolean?, order: String? = null,
                    savedChats: String? = null): BottomNavigation {
            val chats = savedChats?.let { runCatching { Json.decodeFromString<List<NavigationChat>>(it) }.getOrNull() }
                .orEmpty().filter { it.id.isNotBlank() }.associateBy { it.key }
            val valid = pins.orEmpty().split(',').filter { it in pages || it in chats }.distinct()
            val restored = if (valid.count { it in pages } >= minPins) valid else defaultPins + valid.filter { it in chats }
            return BottomNavigation(
                style = NavigationStyle.entries.firstOrNull { it.name == style } ?: NavigationStyle.PILLS,
                overview = (order?.split(',').orEmpty().filter { it in pages } + pages).distinct(),
                pins = restored,
                chats = chats.filterKeys { it in restored },
                size = NavigationSize.entries.firstOrNull { it.name == size } ?: NavigationSize.DEFAULT,
                hideWithKeyboard = hideWithKeyboard ?: true,
                haptics = haptics ?: true
            )
        }
    }
}
