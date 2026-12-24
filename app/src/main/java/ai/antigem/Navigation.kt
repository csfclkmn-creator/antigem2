package ai.antigem

import ai.antigem.ui.chat.ChatScreen
import ai.antigem.ui.chat.ChatViewModel
import ai.antigem.ui.navigation.*
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable

@Composable
fun MainNavigation(viewModel: ChatViewModel? = null) {
    val vm = viewModel ?: androidx.lifecycle.viewmodel.compose.viewModel<ChatViewModel>()
    val history = rememberWindowHistory(AppViewMode.CHAT)
    val nav = rememberWindowNavigation(history, vm, onRoot = {})
    WindowContent(nav, vm, covered = false) {
        Box {
            ChatScreen(viewModel = vm, windowVisible = !history.top.isSettings)
            WindowSettingsLayer(vm, covered = false)
        }
    }
}
