package ai.antigem.data.devicelink

import ai.antigem.i18n.L
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.IOException
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.*

private val ink = TextStyle(color = Color(0xff182334), fontSize = 16.sp, textDirection = TextDirection.Ltr)
private fun displayTime(seconds: Long) = DateFormat.getDateTimeInstance().format(Date(seconds * 1000))

@Composable
private fun Action(label: String, stop: Boolean = false, act: () -> Unit) {
    BasicText(label, Modifier.fillMaxWidth().background(if (stop) Color(0xff922930) else Color(0xff164994))
        .clickable(role = Role.Button, onClick = act).padding(14.dp), style = ink.copy(color = Color.White))
}

@Composable
private fun ScopeDetails(grant: HostGrant) {
    BasicText(L.deviceLink.otherRequester, style = ink)
    BasicText(grant.peer.chunked(8).joinToString(" "), style = ink)
    BasicText(L.deviceLink.grantScope, style = ink)
    BasicText(listOf(grant.actor, grant.actorId, grant.operation, grant.resource).joinToString(" · "), style = ink)
}

@Composable
private fun serviceReason(operation: String) = when (operation) {
    "device.metadata" -> L.deviceLink.metadataReason
    "agent.status" -> L.deviceLink.agentReason
    "project.list" -> L.deviceLink.projectReason
    "project.watch" -> L.deviceLink.watchReason
    else -> L.deviceLink.permissionFailed
}

@Composable
private fun PermissionReview(review: HostReview, option: ServiceOption?, decide: (AccessChoice) -> Unit) {
    val grant = review.request
    var sent by remember(grant.id) { mutableStateOf(false) }
    val expired by produceState(false, grant.id) {
        value = false
        delay((grant.until * 1000 - System.currentTimeMillis()).coerceIn(0, 60_000))
        value = true
    }
    ScopeDetails(grant)
    if (grant.actor == "tool") BasicText(L.deviceLink.toolWarning, style = ink)
    if (grant.actor == "rule") BasicText(L.deviceLink.ruleWarning, style = ink)
    if (grant.service) {
        if (option == null) {
            BasicText(L.deviceLink.permissionFailed, style = ink)
            Action(L.deviceLink.denyAccess) { decide(AccessChoice.DENY) }
            return
        }
        BasicText(option.label, style = ink)
        BasicText(serviceReason(grant.operation), style = ink)
    } else BasicText(if (grant.diagnostics) L.deviceLink.statusReason else review.reason, style = ink)
    if (review.guest > 0) BasicText(L.deviceLink.guest + " " + displayTime(review.guest), style = ink)
    if (expired) BasicText(L.deviceLink.accessExpired, style = ink)
    else if (!sent) for (choice in review.choices) {
        val label = when (choice) {
            AccessChoice.DENY -> L.deviceLink.denyAccess
            AccessChoice.ONCE -> L.deviceLink.allowOnce
            AccessChoice.SESSION -> L.deviceLink.allowSession
            AccessChoice.TIMED -> L.deviceLink.allowTimed
            AccessChoice.PERSISTENT -> L.deviceLink.allowPersistent
        }
        Action(label) {
            if (!sent) {
                sent = true
                decide(choice)
            }
        }
    }
}

/** Open only for the local owner. Stop stays outside the scrolling history.
 * Dispose with the pairing owner. Visibility changes cancel the review scope. */
@Composable
internal fun HostPermissionsPage(broker: HostPermissions, peer: PeerPin, session: PeerConnection) {
    val focused = hostWindowActive() && LocalWindowInfo.current.isWindowFocused
    val scope = rememberCoroutineScope()
    var state by remember(broker, session, focused) { mutableStateOf<PermissionSnapshot?>(null) }
    var failed by remember(broker) { mutableStateOf(false) }
    fun update(action: suspend () -> Unit) {
        scope.launch {
            try {
                action()
                state = broker.snapshot()
                failed = false
            } catch (_: IOException) {
                state = null
                failed = true
            }
        }
    }
    LaunchedEffect(broker, session, focused) {
        if (focused) try {
            broker.whileVisible {
                state = broker.snapshot()
                awaitCancellation()
            }
        } catch (_: IOException) { failed = true }
    }
    Column(Modifier.fillMaxSize().background(Color.White).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        BasicText(L.deviceLink.hostPermissions, style = ink.copy(fontSize = 20.sp))
        Action(L.deviceLink.stopAll, stop = true) { update { broker.stop() } }
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) body@{
            BasicText(L.deviceLink.stopDetail, style = ink)
            if (failed) BasicText(L.deviceLink.permissionFailed, style = ink)
            if (!focused) {
                BasicText(L.deviceLink.hostHidden, style = ink)
                return@body
            }
            Action(L.deviceLink.refreshAccess) { update {} }
            val snapshot = state ?: return@body
            BasicText(L.deviceLink.host, style = ink)
            BasicText(snapshot.local.chunked(8).joinToString(" ") + "\n" + snapshot.profile, style = ink)
            if (snapshot.review != null) {
                val request = snapshot.review.request
                val option = snapshot.services.singleOrNull { it.resource == request.resource && it.operation == request.operation }
                PermissionReview(snapshot.review, option) { update { broker.decide(snapshot.review, it) } }
            } else {
                BasicText(peer.id.chunked(8).joinToString(" "), style = ink)
                if (snapshot.grants.none { it.peer == peer.id && it.diagnostics })
                    Action(L.deviceLink.shareStatus) { update { broker.reviewStatus(peer, session) } }
                for (option in snapshot.services) {
                    if (snapshot.grants.any { it.peer == peer.id && it.operation == option.operation &&
                            it.resource == option.resource }) continue
                    Action(serviceReason(option.operation) + "\n" + option.label) {
                        update { broker.reviewService(peer, session, option) }
                    }
                }
            }
            BasicText(L.deviceLink.activeAccess, style = ink.copy(fontSize = 18.sp))
            if (snapshot.grants.isEmpty()) BasicText(L.deviceLink.noAccess, style = ink)
            for (grant in snapshot.grants) {
                ScopeDetails(grant)
                snapshot.services.firstOrNull { it.resource == grant.resource }?.let { BasicText(it.label, style = ink) }
                BasicText(if (grant.until == 0L) L.deviceLink.permanent else
                    L.deviceLink.accessEnd + " " + displayTime(grant.until), style = ink)
                Action(L.deviceLink.revokeAccess) { update { broker.revoke(grant) } }
            }
            BasicText(L.deviceLink.accessAudit, style = ink.copy(fontSize = 18.sp))
            for (event in snapshot.events.asReversed()) {
                BasicText(displayTime(event.at) + " · " + event.operation + " · " + event.outcome, style = ink)
            }
        }
    }
}
