package io.github.hazymorning.ginko.ha

import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

class HaSocket private constructor(
    private val socket: WebSocket,
    incoming: ReceiveChannel<JsonObject>,
    scope: CoroutineScope,
) {
    private val nextId = AtomicInteger(1)
    private val pending = ConcurrentHashMap<Int, CompletableDeferred<JsonObject>>()
    private val subscriptions = ConcurrentHashMap<Int, (JsonObject) -> Unit>()

    val closed = CompletableDeferred<Unit>()

    init {
        scope.launch {
            try {
                while (true) dispatch(incoming.receiveCatching().getOrNull() ?: break)
            } finally {
                socket.cancel()
                pending.values.forEach { it.completeExceptionally(HaSocketException("connection closed")) }
                closed.complete(Unit)
            }
        }
    }

    suspend fun request(type: String, fields: Map<String, JsonElement> = emptyMap()): JsonObject =
        send(type, fields, onEvent = null)

    suspend fun subscribe(type: String, fields: Map<String, JsonElement>, onEvent: (JsonObject) -> Unit): JsonObject =
        send(type, fields, onEvent)

    suspend fun requestOrNull(type: String, fields: Map<String, JsonElement> = emptyMap()): JsonObject? = try {
        request(type, fields)
    } catch (_: HaSocketException) {
        null
    }

    suspend fun ping(): Boolean = try {
        request("ping")
        true
    } catch (_: HaSocketException) {
        false
    }

    /** Callers have their answers; a graceful close would wait up to a minute for a server that may be gone. */
    fun close() = socket.cancel()

    private suspend fun send(
        type: String,
        fields: Map<String, JsonElement>,
        onEvent: ((JsonObject) -> Unit)?,
    ): JsonObject {
        val id = nextId.getAndIncrement()
        val answer = CompletableDeferred<JsonObject>()
        pending[id] = answer
        onEvent?.let { subscriptions[id] = it }
        val message = JsonObject(fields + mapOf("id" to JsonPrimitive(id), "type" to JsonPrimitive(type)))
        if (!socket.send(message.toString())) throw HaSocketException("connection closed")
        val result =
            try {
                withTimeout(REQUEST_TIMEOUT) { answer.await() }
            } catch (_: TimeoutCancellationException) {
                throw HaSocketException("no answer to $type")
            } finally {
                pending.remove(id)
            }
        if (result.text("success") == "false") {
            subscriptions.remove(id)
            throw HaCommandException(result.obj("error")?.text("message") ?: type)
        }
        return result
    }

    private fun dispatch(message: JsonObject) {
        val id = message.int("id") ?: return
        when (message.text("type")) {
            "result", "pong" -> pending[id]?.complete(message)
            "event" -> message.obj("event")?.let { event -> subscriptions[id]?.invoke(event) }
        }
    }

    open class HaSocketException(message: String) : IOException(message)

    class HaCommandException(message: String) : HaSocketException(message)

    companion object {
        private const val NORMAL_CLOSURE = 1000
        private val HANDSHAKE_TIMEOUT = 15.seconds
        private val REQUEST_TIMEOUT = 15.seconds
        private val JSON = Json { ignoreUnknownKeys = true }

        suspend fun open(
            http: HaHttp,
            localNetwork: LocalNetwork,
            connection: HaConnection,
            scope: CoroutineScope,
        ): HaResult<HaSocket> {
            val blocked = withContext(Dispatchers.IO) { localNetwork.isBlocked(connection.baseUrl.host) }
            if (blocked) return HaResult.Failed(HaError.LocalNetworkDenied)
            val incoming = Channel<JsonObject>(Channel.UNLIMITED)
            val request =
                Request
                    .Builder()
                    .url(
                        connection.baseUrl
                            .newBuilder()
                            .addPathSegments("api/websocket")
                            .build(),
                    ).build()
            val socket = http.forUrl(request.url).newWebSocket(request, Listener(incoming))
            var handedOver = false
            return try {
                withTimeout(HANDSHAKE_TIMEOUT) {
                    if (incoming.next().type() != "auth_required") throw HaSocketException("unexpected greeting")
                    val auth =
                        JsonObject(
                            mapOf(
                                "type" to JsonPrimitive("auth"),
                                "access_token" to JsonPrimitive(connection.token),
                            ),
                        )
                    socket.send(auth.toString())
                    when (incoming.next().type()) {
                        "auth_ok" -> HaResult.Ok(HaSocket(socket, incoming, scope)).also { handedOver = true }
                        "auth_invalid" -> HaResult.Failed(HaError.Unauthorized)
                        else -> throw HaSocketException("unexpected authentication answer")
                    }
                }
            } catch (refused: PlainHttpRefusedException) {
                HaResult.Failed(HaError.PlainHttpRefused(connection.baseUrl.host, refused.address))
            } catch (error: HaSocketException) {
                HaResult.Failed(HaError.Unreachable(error.message.orEmpty()))
            } catch (_: TimeoutCancellationException) {
                HaResult.Failed(HaError.Unreachable("timeout"))
            } finally {
                if (!handedOver) socket.cancel()
            }
        }

        private suspend fun ReceiveChannel<JsonObject>.next(): JsonObject {
            val result = receiveCatching()
            val failure = result.exceptionOrNull()
            return result.getOrNull()
                ?: throw failure?.plainHttpRefusal() ?: HaSocketException(failure?.message ?: "connection closed")
        }

        private fun JsonObject.type() = text("type")

        private class Listener(private val incoming: Channel<JsonObject>) : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                val message =
                    try {
                        JSON.parseToJsonElement(text) as? JsonObject
                    } catch (_: SerializationException) {
                        null
                    }
                message?.let { incoming.trySend(it) }
            }

            // OkHttp does not answer a server's close on its own.
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(NORMAL_CLOSURE, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                incoming.close()
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                incoming.close(t.plainHttpRefusal() ?: HaSocketException(t.message ?: t.javaClass.simpleName))
            }
        }
    }
}
