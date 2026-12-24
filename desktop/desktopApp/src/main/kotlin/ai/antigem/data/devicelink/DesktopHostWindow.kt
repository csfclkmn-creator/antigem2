package ai.antigem.data.devicelink

import androidx.compose.runtime.*
import java.awt.Desktop
import java.awt.desktop.*

@Composable
internal fun hostWindowActive(): Boolean {
    var awake by remember { mutableStateOf(true) }
    var active by remember { mutableStateOf(true) }
    DisposableEffect(Unit) {
        val desktop = if (Desktop.isDesktopSupported()) Desktop.getDesktop() else null
        val sleep = object : SystemSleepListener {
            override fun systemAboutToSleep(e: SystemSleepEvent) { awake = false }
            override fun systemAwoke(e: SystemSleepEvent) { awake = true }
        }
        val user = object : UserSessionListener {
            override fun userSessionActivated(e: UserSessionEvent) { active = true }
            override fun userSessionDeactivated(e: UserSessionEvent) { active = false }
        }
        val events = listOfNotNull(
            sleep.takeIf { desktop?.isSupported(Desktop.Action.APP_EVENT_SYSTEM_SLEEP) == true },
            user.takeIf { desktop?.isSupported(Desktop.Action.APP_EVENT_USER_SESSION) == true },
        )
        events.forEach { desktop?.addAppEventListener(it) }
        onDispose { events.forEach { desktop?.removeAppEventListener(it) } }
    }
    return awake && active
}
