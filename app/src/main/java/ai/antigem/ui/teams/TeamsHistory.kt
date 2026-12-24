package ai.antigem.ui.teams

import android.os.Bundle
import androidx.compose.runtime.*

internal data class TeamsStep(val id: Long, val route: TeamsRoute)

/** The external detail itself is the root. Needs is a modal over a fresh Home. */
internal class TeamsHistory(entry: TeamsEntry?, hasCaller: Boolean) {
    private val steps = mutableStateListOf<TeamsStep>()
    private var next = 1L
    var needs by mutableStateOf(entry?.kind == TeamsEntry.Kind.NEEDS)
    val top get() = steps.last()
    val canPop get() = steps.size > 1

    init {
        val id = entry?.id
        val detail = if (id == null) null else when (entry?.kind) {
            TeamsEntry.Kind.MEMBER -> TeamsRoute.MemberPage(id)
            TeamsEntry.Kind.EDIT -> TeamsRoute.Edit(id)
            TeamsEntry.Kind.TASK -> TeamsRoute.TaskRoute(id)
            TeamsEntry.Kind.CHAT -> TeamsRoute.ChatRoute(id)
            else -> null
        }
        if (detail == null || !hasCaller) steps.add(TeamsStep(next++, TeamsRoute.Home))
        if (detail != null) steps.add(TeamsStep(next++, detail))
    }

    fun push(owner: Long, route: TeamsRoute) {
        if (top.id == owner && top.route != route) steps.add(TeamsStep(next++, route))
    }

    fun pop(owner: Long, close: () -> Unit) {
        if (top.id != owner) return
        if (canPop) steps.removeAt(steps.lastIndex) else close()
    }

    fun contains(id: Long) = steps.any { it.id == id }

    // Import previews are deliberately omitted. Keep only the route IDs preceding one.
    fun save() = Bundle().apply {
        putBoolean("needs", needs)
        putLong("next", next)
        val safe = steps.takeWhile { it.route !is TeamsRoute.Plan }
        putLongArray("steps", safe.map { it.id }.toLongArray())
        for ((id, route) in safe) putString(id.toString(), when (route) {
            TeamsRoute.Home -> "home"
            TeamsRoute.Routines -> "routines"
            is TeamsRoute.ChatRoute -> "chat:" + route.id
            is TeamsRoute.MemberPage -> "member:" + route.id
            is TeamsRoute.Edit -> "edit:" + route.id.orEmpty()
            is TeamsRoute.TaskRoute -> "task:" + route.id
            is TeamsRoute.TeamRoute -> "team:" + route.id
            is TeamsRoute.Plan -> null
        })
    }

    fun restore(saved: Bundle) {
        val stepsToRestore = saved.getLongArray("steps") ?: return
        val restored = stepsToRestore.asList().mapNotNull { id ->
            val text = saved.getString(id.toString()) ?: return@mapNotNull null
            val arg = text.substringAfter(':', "")
            val route = when (text.substringBefore(':')) {
                "home" -> TeamsRoute.Home
                "routines" -> TeamsRoute.Routines
                "chat" -> TeamsRoute.ChatRoute(arg)
                "member" -> TeamsRoute.MemberPage(arg)
                "edit" -> TeamsRoute.Edit(arg.ifBlank { null })
                "task" -> TeamsRoute.TaskRoute(arg)
                "team" -> TeamsRoute.TeamRoute(arg)
                else -> return@mapNotNull null
            }
            TeamsStep(id, route)
        }
        if (restored.isEmpty()) return
        steps.clear()
        steps.addAll(restored)
        next = saved.getLong("next")
        needs = saved.getBoolean("needs")
    }
}
