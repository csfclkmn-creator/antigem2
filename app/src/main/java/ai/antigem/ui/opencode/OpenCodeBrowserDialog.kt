package ai.antigem.ui.opencode

import ai.antigem.data.agent.opencode.OpenCodeChatBackend
import ai.antigem.data.clipboard.SafeClipboard
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.i18n.L
import ai.antigem.ui.browser.BrowserSessionManager
import ai.antigem.ui.chat.ChatViewModelHolder
import ai.antigem.ui.components.AppToastHelper
import ai.antigem.ui.components.ChatToastType
import ai.antigem.ui.components.OpenCodeAccent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

private enum class BrowserAction { APP, EXTERNAL, COPY }

@Composable
internal fun OpenCodeBrowserDialog(backend: OpenCodeChatBackend, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val remote = AuthPreferences.isRemoteEndpoint()
    val sessionId = backend.webSessionId()
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun open(action: BrowserAction) {
        if (loading) return
        loading = true
        error = null
        scope.launch {
            try {
                val link = backend.client.webLink()
                ensureActive()
                // A remote server's loopback port belongs to another machine. Never send its code to a phone app.
                if (action != BrowserAction.COPY && AuthPreferences.isRemoteEndpoint()) {
                    error = L.chat.agyBrowser.theServerRunsOnAnotherMachine
                    return@launch
                }
                when (action) {
                    BrowserAction.APP -> {
                        val manager = BrowserSessionManager.instance
                        manager.ensureInitialized(context.applicationContext)
                        val tab = manager.openUrl(link.url, newTab = true)
                        link.chatUrl(sessionId)?.let { tab.afterSignIn = "${link.origin}/" to it }
                        ChatViewModelHolder.peek()?.requestViewMode("BROWSER")
                    }
                    BrowserAction.EXTERNAL -> if (!openBrowser(context, link.url)) {
                        error = L.opencode.chatUi.browserOpenFailed
                        return@launch
                    }
                    BrowserAction.COPY -> {
                        if (!SafeClipboard.copy(context, "OpenCode", link.url, sensitive = true)) return@launch
                        AppToastHelper.showToast(L.chat.agyBrowser.linkCopied, ChatToastType.SUCCESS)
                    }
                }
                onDismiss()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // A failed response or intent may include the sign-in link. Keep it out of logs and messages.
                error = L.opencode.chatUi.browserLinkFailed
            } finally {
                loading = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.Language, null, tint = OpenCodeAccent) },
        title = { Text(L.chat.agyBrowser.openInABrowser, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(L.opencode.chatUi.browserAccess, fontSize = 13.sp, lineHeight = 18.sp)
                if (remote) {
                    Text(L.chat.agyBrowser.theServerRunsOnAnotherMachine, fontSize = 13.sp, lineHeight = 18.sp)
                } else if (sessionId != null) {
                    Text(L.opencode.chatUi.browserCurrentChat, fontSize = 13.sp, lineHeight = 18.sp)
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp) }
            }
        },
        confirmButton = {
            if (loading) {
                Button(onClick = {}, enabled = false) {
                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(L.chat.agyBrowser.gettingTheLink)
                }
            } else Column(horizontalAlignment = Alignment.End) {
                if (!remote) {
                    Button(
                        onClick = { open(BrowserAction.APP) },
                        colors = ButtonDefaults.buttonColors(containerColor = OpenCodeAccent, contentColor = Color.White)
                    ) {
                        Icon(Icons.Outlined.OpenInBrowser, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(L.chat.agyBrowser.inTheAppsBrowser)
                    }
                    TextButton(onClick = { open(BrowserAction.EXTERNAL) }) { Text(L.chat.agyBrowser.inYourBrowser) }
                }
                TextButton(onClick = { open(BrowserAction.COPY) }) {
                    Icon(Icons.Outlined.ContentCopy, null, Modifier.size(15.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(L.chat.agyBrowser.copyTheLink)
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(L.common.close) } }
    )
}

/** Resolve ordinary web browsers before attaching the credential. Ignore handlers registered for local links. */
private fun openBrowser(context: Context, url: String): Boolean = runCatching {
    val pm = context.packageManager
    val web = Intent(Intent.ACTION_VIEW, Uri.parse("http://example.invalid/")).addCategory(Intent.CATEGORY_BROWSABLE)
    val browsers = pm.queryIntentActivities(web, PackageManager.MATCH_DEFAULT_ONLY or PackageManager.GET_RESOLVED_FILTER)
        .filter { it.filter?.countDataAuthorities() == 0 }
        .map { it.activityInfo.packageName }.distinct()
    val preferred = web.resolveActivity(pm)?.packageName?.takeIf { it in browsers }
    fun explicit(pkg: String) = Intent(web).setPackage(pkg).setData(Uri.parse(url))
    val intent = when {
        preferred != null -> explicit(preferred)
        browsers.size == 1 -> explicit(browsers.single())
        browsers.isEmpty() -> return@runCatching false
        else -> Intent.createChooser(explicit(browsers.first()), L.chat.agyBrowser.inYourBrowser)
            .putExtra(Intent.EXTRA_INITIAL_INTENTS, browsers.drop(1).map(::explicit).toTypedArray())
    }
    context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
}.getOrDefault(false)
