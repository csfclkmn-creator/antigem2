package ai.antigem.data.remote.core.hubws

import com.squareup.wire.GrpcCall
import com.squareup.wire.GrpcClient
import com.squareup.wire.GrpcStreamingCall
import com.squareup.wire.ProtoAdapter
import exa.language_server_pb.AskQuestionEntry
import exa.language_server_pb.BugData
import exa.language_server_pb.GetCascadeTrajectoryStepsRequest
import exa.language_server_pb.GrpcLanguageServerServiceClient
import exa.language_server_pb.HeartbeatRequest
import exa.language_server_pb.HeartbeatResponse
import exa.language_server_pb.LanguageServerServiceClient
import exa.language_server_pb.StreamTerminalOutputRequest
import exa.language_server_pb.StreamTerminalOutputResponse
import exa.remote_agent_proxy_pb.VoiceClientMessage
import okhttp3.OkHttpClient
import okio.ByteString.Companion.decodeHex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Shared by the Android app and desktop app tests. Neither reads the other's generated output. */
class WireProtocolTest {
    private fun <T : Any> roundTrip(adapter: ProtoAdapter<T>, expected: T, hex: String, json: String) {
        val bytes = hex.decodeHex()
        assertEquals(expected, adapter.decode(bytes))
        assertEquals(bytes, adapter.encodeByteString(expected))
        assertEquals(expected, HubProtoJson.decode(adapter, json))
        assertEquals(json, HubProtoJson.encode(adapter, expected))
    }

    @Test
    fun omittedDefaultsLargeIdsRepeatedFieldsAndBytes() {
        roundTrip(BugData.ADAPTER, BugData(), "", "{}")
        roundTrip(
            BugData.ADAPTER, BugData(bug_id = Long.MAX_VALUE),
            "08ffffffffffffffff7f", """{"bugId":"9223372036854775807"}""",
        )
        roundTrip(
            AskQuestionEntry.ADAPTER, AskQuestionEntry(selected_option_ids = listOf("b", "a", "b")),
            "220162220161220162", """{"selectedOptionIds":["b","a","b"]}""",
        )
        val bytes = "00ff80".decodeHex()
        roundTrip(
            StreamTerminalOutputResponse.ADAPTER, StreamTerminalOutputResponse(output = bytes),
            "0a0300ff80", """{"output":"AP+A"}""",
        )
        // Voice has its own binary WebSocket protocol and imports the language server schema.
        val voice = VoiceClientMessage(mic_audio = bytes)
        assertEquals(voice, VoiceClientMessage.ADAPTER.decode("120300ff80".decodeHex()))
        assertEquals("120300ff80", VoiceClientMessage.ADAPTER.encodeByteString(voice).hex())
    }

    @Test
    fun unknownNumbersSurviveAndUnrecognizedJsonNamesAreSkipped() {
        val binary = "0801980607".decodeHex() // bug_id 1, future field 99 with value 7
        val message = BugData.ADAPTER.decode(binary)
        assertEquals(1L, message.bug_id)
        assertEquals("980607", message.unknownFields.hex())
        assertEquals(binary, BugData.ADAPTER.encodeByteString(message))
        assertEquals(BugData(bug_id = 1L), HubProtoJson.decode(BugData.ADAPTER, """{"future":[{}],"bugId":1}"""))

        val adapter = GetCascadeTrajectoryStepsRequest.ADAPTER
        val known = adapter.decode("1802".decodeHex())
        assertEquals(2, known.verbosity.value)
        assertEquals(known, HubProtoJson.decode(adapter, """{"verbosity":"CLIENT_TRAJECTORY_VERBOSITY_PROD_UI"}"""))
        val future = HubProtoJson.decode(adapter, """{"verbosity":99}""")
        assertEquals(adapter.decode("1863".decodeHex()), future)
        assertEquals("1863", future.unknownFields.hex())
        assertEquals("1863", adapter.encodeByteString(future).hex())
    }

    @Test
    fun generatedClientExposesUnaryAndStreamingCallsWithoutDialing() {
        val grpc = GrpcClient.Builder().client(OkHttpClient()).baseUrl("https://example.invalid/").build()
        val client: LanguageServerServiceClient = GrpcLanguageServerServiceClient(grpc)
        val unary: GrpcCall<HeartbeatRequest, HeartbeatResponse> = client.Heartbeat()
        val stream: GrpcStreamingCall<StreamTerminalOutputRequest, StreamTerminalOutputResponse> =
            client.StreamTerminalOutput()
        assertEquals("/exa.language_server_pb.LanguageServerService/Heartbeat", unary.method.path)
        assertSame(HeartbeatResponse.ADAPTER, unary.method.responseAdapter)
        assertEquals("/exa.language_server_pb.LanguageServerService/StreamTerminalOutput", stream.method.path)
        assertSame(StreamTerminalOutputRequest.ADAPTER, stream.method.requestAdapter)
        stream.cancel()
        assertTrue(stream.isCanceled())
    }
}
