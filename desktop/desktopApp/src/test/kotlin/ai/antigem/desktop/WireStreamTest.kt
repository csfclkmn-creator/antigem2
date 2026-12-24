package ai.antigem.desktop

import ai.antigem.data.remote.core.hubws.HubProtoJson
import com.squareup.wire.GrpcClient
import com.squareup.wire.GrpcException
import com.squareup.wire.GrpcStatus
import exa.language_server_pb.GrpcLanguageServerServiceClient
import exa.language_server_pb.StreamTerminalOutputRequest
import exa.language_server_pb.StreamTerminalOutputResponse
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Headers.Companion.headersOf
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.Proxy

/** A local HTTP/2 fixture. Closing the request half must still allow all replies and the final status. */
class WireStreamTest {
    @Test
    fun terminalStatusAfterLastFrame() {
        val protocols = listOf(Protocol.H2_PRIOR_KNOWLEDGE)
        MockWebServer().use { server ->
            server.protocols = protocols
            server.start()
            val http = OkHttpClient.Builder().proxy(Proxy.NO_PROXY).protocols(protocols).build()
            val grpc = GrpcClient.Builder().client(http).baseUrl(server.url("/").toString()).build()
            val service = GrpcLanguageServerServiceClient(grpc)
            val adapter = StreamTerminalOutputResponse.ADAPTER
            val replies = listOf(
                HubProtoJson.decode(adapter, """{"output":"AP+A"}"""),
                HubProtoJson.decode(adapter, """{"exitCode":7}"""),
            )
            try {
                for (status in listOf("0", "14")) {
                    val body = Buffer()
                    for (reply in replies) {
                        val bytes = adapter.encodeByteString(reply)
                        body.writeByte(0).writeInt(bytes.size).write(bytes)
                    }
                    server.enqueue(
                        MockResponse.Builder()
                            .addHeader("Content-Type", "application/grpc")
                            .body(body)
                            .trailers(headersOf("grpc-status", status))
                            .build()
                    )
                    runBlocking {
                        withTimeout(10_000) {
                            val call = service.StreamTerminalOutput()
                            val (requests, responses) = call.executeIn(this)
                            try {
                                requests.send(StreamTerminalOutputRequest(terminal_id = "fixture"))
                                requests.close()
                                for (reply in replies) assertEquals(reply, responses.receive())
                                val end = responses.receiveCatching()
                                assertTrue(end.isClosed)
                                if (status == "0") {
                                    assertNull(end.exceptionOrNull())
                                } else {
                                    val failure = end.exceptionOrNull() as GrpcException
                                    assertEquals(GrpcStatus.UNAVAILABLE, failure.grpcStatus)
                                }
                            } finally {
                                call.cancel()
                                responses.cancel()
                                requests.close()
                            }
                        }
                    }
                }
            } finally {
                http.connectionPool.evictAll()
                http.dispatcher.executorService.shutdown()
            }
        }
    }
}
