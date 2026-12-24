package ai.antigem.ui.settings

import androidx.compose.runtime.*
import kotlinx.coroutines.flow.StateFlow

// A prepared page has no input or Back ownership. A presented page can show
// cached values and read local status while sliding. Expensive work waits for Ready.
internal val LocalSettingsPresented = compositionLocalOf { true }
internal val LocalSettingsReady = compositionLocalOf { true }

/** Use the in-memory value during preparation and slide, then subscribe on the active page. */
@Composable
internal fun <T> StateFlow<T>.homeValue(): T =
    if (LocalSettingsReady.current) collectAsState().value else value
