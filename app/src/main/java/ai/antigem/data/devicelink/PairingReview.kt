package ai.antigem.data.devicelink

import ai.antigem.i18n.L
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

@Composable
private fun windowOpen(until: Long): Boolean {
    val live by produceState(System.currentTimeMillis() < until * 1000, until) {
        value = System.currentTimeMillis() < until * 1000
        delay((until * 1000 - System.currentTimeMillis()).coerceIn(0, 120000))
        value = false
    }
    return live
}

/** Render only in an explicit local pairing window. No saved-state or clipboard copies. */
@Composable
internal fun PairingCodeView(code: PairCode) {
    if (!windowOpen(code.until)) {
        BasicText(L.deviceLink.expired)
        return
    }
    val bits by produceState<com.google.zxing.common.BitMatrix?>(null, code) {
        value = withContext(Dispatchers.Default) { code.matrix() }
    }
    val matrix = bits ?: return
    val label = L.deviceLink.privateCode
    Canvas(Modifier.size(300.dp).background(Color.White).semantics { contentDescription = label }) {
        val unit = (size.minDimension / matrix.width).toInt().toFloat()
        val origin = (size.minDimension - unit * matrix.width) / 2
        for (y in 0 until matrix.height) for (x in 0 until matrix.width) {
            if (matrix[x,y]) drawRect(Color.Black, Offset(origin + x * unit, origin + y * unit), Size(unit, unit))
        }
    }
}

@Composable
internal fun PairingReview(
    review: PairReview, confirm: (PairReview) -> Unit, cancel: () -> Unit,
) {
    val live = windowOpen(review.until)
    var decided by remember(review) { mutableStateOf(false) }
    val ink = TextStyle(color = Color(0xff182334), fontSize = 16.sp)
    val key = ink.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr, fontSize = 14.sp)
    Column(Modifier.background(Color.White).verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BasicText(L.deviceLink.verify, style = ink)
        BasicText(if (review.host) L.deviceLink.host else L.deviceLink.requester, style = ink)
        BasicText(review.localName, style = ink)
        BasicText(review.local.chunked(8).joinToString(" "), style = key)
        BasicText(if (review.host) L.deviceLink.otherRequester else L.deviceLink.otherHost, style = ink)
        BasicText(review.remoteName, style = ink)
        BasicText(review.remote.chunked(8).joinToString(" "), style = key)
        BasicText(if (review.guest == 0L) L.deviceLink.permanent else
            L.deviceLink.guest + " " + DateFormat.getDateTimeInstance().format(Date(review.guest * 1000)), style = ink)
        BasicText(L.deviceLink.mismatch, style = ink)
        BasicText(L.deviceLink.deny, Modifier.fillMaxWidth().clickable(role = Role.Button) {
            decided = true
            cancel()
        }.padding(14.dp), style = ink)
        if (!live) BasicText(L.deviceLink.expired, style = ink)
        else BasicText(if (review.host) L.deviceLink.approve else L.deviceLink.accept,
            Modifier.fillMaxWidth().background(Color(0xff164994)).clickable(enabled = !decided, role = Role.Button) {
                decided = true
                confirm(review)
            }.padding(14.dp), style = ink.copy(color = Color.White))
    }
}
