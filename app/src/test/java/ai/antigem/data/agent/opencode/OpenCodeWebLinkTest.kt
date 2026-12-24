package ai.antigem.data.agent.opencode

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class OpenCodeWebLinkTest {
    private val local = "http://127.0.0.1:4096"
    private val code = "abcdefghijklmnopqrstuv"

    private fun link(origin: String = local, credential: String = code, ttl: Int = 300) =
        OpenCodeWebLink.fromPair(buildJsonObject {
            put("origin", origin)
            put("code", credential)
            put("expires_in", ttl)
        })

    @Test
    fun loginAndChatHaveSeparatePaths() {
        val login = requireNotNull(link())
        assertEquals("$local/auth/connect/$code", login.url)
        assertFalse(login.toString().contains(code))
        assertEquals("$local/server/aHR0cDovLzEyNy4wLjAuMTo0MDk2/session/ses_one", login.chatUrl("ses_one"))
        assertNull(login.chatUrl(null))
        assertNull(login.chatUrl("ses_one/../../other"))
        val isolated = "http://127.42.2.234:38000"
        assertEquals("$isolated/auth/connect/$code", link(origin = isolated)?.url)
    }

    @Test
    fun onlyExplicitLoopbackOriginsAndShortLivedCodes() {
        for (origin in listOf(
            "http://192.168.0.1:4096", "http://127.0.0.1.example.org:4096", "http://127.0.0.1:4096@example.org",
            "http://127.0.0.256:4096", "http://127.0.0.1:65536", "$local?x=", "$local/path", "$local#fragment"
        )) assertNull(origin, link(origin))
        assertNull(link(credential = ""))
        assertNull(link(credential = "$code/redirect"))
        assertNull(link(ttl = 0))
        assertNull(link(ttl = 301))
    }
}
