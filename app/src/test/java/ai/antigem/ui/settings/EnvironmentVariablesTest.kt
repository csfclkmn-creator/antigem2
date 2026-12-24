package ai.antigem.ui.settings

import ai.antigem.data.local.LaunchEnvironment
import ai.antigem.data.local.LaunchEnvironment.Entry
import ai.antigem.data.local.LaunchEnvironment.GLOBAL
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.*
import org.junit.Test

class EnvironmentVariablesTest {
    @Test fun privateRecordsNeverEnterMcpText() {
        // Deliberately invalid ciphertext. The picker must not even try to decrypt this.
        val record = Entry("CLAUDE", "TOKEN", true, "unreadable")
        assertNull(record.publicValue)
        assertNull(appendMcpVariable("", record))
        assertNull(McpVariableDraft.parse("", "https://example.org")!!.insert(record, "X-API-Key"))
        assertNull(McpVariableDraft.parse("""{"command":"tool"}""", raw = true)!!.insert(record))
        assertNull(McpVariableDraft.parse("""{"serverUrl":"https://example.org"}""", raw = true)!!
            .insert(record, "Authorization", bearer = true))
    }

    @Test fun headerCopyRequiresConfirmationToReplaceAndPreservesOtherLines() {
        val value = Entry(GLOBAL, "TOKEN", false, "a:b=c")
        val draft = McpVariableDraft.parse("authorization: old\nX-Other: keep", "https://example.org")!!
        assertNull(draft.insert(value, "Authorization", bearer = true))
        assertEquals("Authorization: Bearer a:b=c\nX-Other: keep",
            draft.insert(value, "Authorization", bearer = true, replace = true))
        assertEquals("authorization: old\nX-Other: keep\nX-API-Key: a:b=c", draft.insert(value, "X-API-Key"))
        assertNull(draft.insert(value, "X-Device-ID"))
        assertNull(draft.insert(value, "X-Name\r\nInjected"))
        assertNull(draft.insert(Entry(GLOBAL, "TOKEN", false, "value\r\nInjected"), "X-API-Key"))
        assertEquals("Authorization: Bearer token", McpVariableDraft.parse("", "")!!
            .insert(Entry(GLOBAL, "TOKEN", false, "Bearer token"), "Authorization", bearer = true))
    }

    @Test fun rawCopyUsesTheTransportAndEscapesValues() {
        val value = Entry(GLOBAL, "TOKEN", false, "a\"b\\c")
        val raw = """{"serverUrl":"https://example.org","headers":{"X-Other":"keep"},"disabled":true}"""
        val draft = McpVariableDraft.parse(raw, raw = true)!!
        assertTrue(draft.headers)
        val server = Json.parseToJsonElement(draft.insert(value, "X-Custom")!!).jsonObject
        val headers = server.getValue("headers").jsonObject
        assertEquals(value.publicValue, headers.getValue("X-Custom").jsonPrimitive.content)
        assertEquals("keep", headers.getValue("X-Other").jsonPrimitive.content)
        assertEquals("true", server.getValue("disabled").jsonPrimitive.content)
        assertFalse("env" in server)

        val local = McpVariableDraft.parse("""{"command":"tool","env":{"TOKEN":"old"}}""", raw = true)!!
        assertNull(local.insert(value))
        val updated = Json.parseToJsonElement(local.insert(value, replace = true)!!).jsonObject
        assertEquals(value.publicValue, updated.getValue("env").jsonObject.getValue("TOKEN").jsonPrimitive.content)
        assertNull(McpVariableDraft.parse("{", raw = true))
        assertNull(McpVariableDraft.parse("""{"serverUrl":"https://example.org","headers":[]}""", raw = true))
        assertNull(McpVariableDraft.parse("""{"env":"wrong type"}""", raw = true))
    }

    @Test fun mcpCopyPreservesTheDraftAndEqualsSigns() {
        val record = Entry(GLOBAL, "FLAG", false, "a=b=c")
        assertEquals("FLAG=a=b=c", appendMcpVariable("", record))
        assertEquals("A=1\nFLAG=a=b=c", appendMcpVariable("A=1\n", record))
        assertEquals("A=1\nFLAG=a=b=c", appendMcpVariable("A=1", record))
        assertNull(appendMcpVariable(" FLAG =previous", record))
        assertNull(appendMcpVariable("", Entry(GLOBAL, "FLAG", false, "a\nOTHER=b")))
        assertNull(appendMcpVariable("", Entry(GLOBAL, "FLAG", false, " a ")))
    }

    @Test fun scopesSelectBeforeReadingSecrets() {
        val fallback = Entry(GLOBAL, "MODE", false, "global")
        val local = Entry("CODEX", "MODE", true, "unreadable")
        val other = Entry("CLAUDE", "OTHER", false, "other")
        for (rows in listOf(listOf(local, fallback, other), listOf(other, fallback, local))) {
            assertEquals(mapOf("MODE" to fallback), LaunchEnvironment.select(rows, GLOBAL))
            assertEquals(mapOf("MODE" to local), LaunchEnvironment.select(rows, "CODEX"))
            assertEquals(mapOf("MODE" to fallback, "OTHER" to other), LaunchEnvironment.select(rows, "CLAUDE"))
        }
    }

    @Test fun systemNamesAndInvalidLinesAreRejected() {
        for (name in listOf("PATH", "LD_PRELOAD", "ANTIGEM_SERVER_RUN", "1KEY", "BAD-NAME", "A=B", "")) {
            assertFalse(LaunchEnvironment.validName(name))
        }
        assertTrue(LaunchEnvironment.validName("_OK2"))
        assertFalse(LaunchEnvironment.validValue("text\u0000more"))
        assertFalse(LaunchEnvironment.validValue("a\rb"))
    }
}
