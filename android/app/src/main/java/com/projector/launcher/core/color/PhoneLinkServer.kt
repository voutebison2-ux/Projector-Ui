package com.projector.launcher.core.color

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.security.SecureRandom
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException

/**
 * Small web server that turns a phone on the same Wi-Fi into the white reference, light meter and
 * remote. Runs only during calibration, and every address needs the random key from the screen.
 * Photos are measured on the phone; only two brightness numbers are sent.
 */
class PhoneLinkServer(
    context: Context,
    private val onAction: (CalibrationAction) -> Unit,
    private val onPattern: (RoomPattern) -> Unit,
    private val onPhotos: (black: Float, white: Float) -> Unit
) {
    private val page: ByteArray = context.assets.open("calibrate.html").use { it.readBytes() }
    private val main = Handler(Looper.getMainLooper())
    private val workers = Executors.newFixedThreadPool(4)
    private val key = SecureRandom().let { r -> String(CharArray(8) { KEY_CHARS[r.nextInt(KEY_CHARS.length)] }) }
    private var socket: ServerSocket? = null

    @Volatile
    private var stateJson = "{}"

    /** Address to open on the phone, or null without a local network. */
    var url: String? = null
        private set

    fun start() {
        val server = try {
            ServerSocket(PORT)
        } catch (_: IOException) {
            try {
                ServerSocket(0)
            } catch (_: IOException) {
                return
            }
        }
        socket = server
        url = localAddress()?.let { "http://$it:${server.localPort}/$key" }
        Thread({ acceptLoop(server) }, "phone-link").start()
    }

    fun publish(state: CalibrationState) {
        stateJson = JSONObject()
            .put("step", state.step.name)
            .put("pattern", state.roomPattern.name)
            .put("preset", state.preset.label)
            .put("measured", state.measuredRoom?.toDouble() ?: JSONObject.NULL)
            .put("photoError", state.photoError)
            .put("round", state.colorRound + 1)
            .put("rounds", CalibrationSession.COLOR_ROUNDS)
            .put("pickedRight", state.pickedRight)
            .put("before", state.showBefore)
            .put("done", state.finished || state.cancelled)
            .toString()
    }

    fun stop() {
        try {
            socket?.close()
        } catch (_: IOException) {
            // Already closed.
        }
        workers.shutdown()
    }

    private fun acceptLoop(server: ServerSocket) {
        while (true) {
            val client = try {
                server.accept()
            } catch (_: SocketException) {
                return
            } catch (_: IOException) {
                continue
            }
            try {
                workers.execute { client.use { serve(it) } }
            } catch (_: RejectedExecutionException) {
                client.close()
                return
            }
        }
    }

    private fun serve(client: Socket) {
        try {
            client.soTimeout = 5_000
            val input = BufferedInputStream(client.getInputStream())
            val request = readLine(input)?.split(' ') ?: return
            var headers = 0
            while (true) {
                val header = readLine(input) ?: return
                if (header.isEmpty()) break
                if (++headers > MAX_HEADERS) return
            }
            if (request.size < 2) return
            val post = request[0] == "POST"
            val parts = request[1].trim('/').split('/')
            if (parts[0] != key) {
                respond(client, "404 Not Found", "text/plain", "Not found".toByteArray())
                return
            }
            val command = parts.getOrNull(1)
            val handled = when {
                command == null -> {
                    respond(client, "200 OK", "text/html; charset=utf-8", page)
                    return
                }
                command == "state" -> true
                !post -> false
                command == "act" -> CalibrationAction.entries.firstOrNull { it.name == parts.getOrNull(2) }
                    ?.let { action -> main.post { onAction(action) } } ?: false
                command == "pattern" -> RoomPattern.entries.firstOrNull { it.name == parts.getOrNull(2) }
                    ?.let { pattern -> main.post { onPattern(pattern) } } ?: false
                command == "photos" -> {
                    val black = parts.getOrNull(2)?.toFloatOrNull()
                    val white = parts.getOrNull(3)?.toFloatOrNull()
                    if (black != null && white != null) main.post { onPhotos(black, white) } else false
                }
                else -> false
            }
            if (handled) {
                respond(client, "200 OK", "application/json", stateJson.toByteArray())
            } else {
                respond(client, "400 Bad Request", "text/plain", "Bad request".toByteArray())
            }
        } catch (_: IOException) {
            // The phone went away; it polls again.
        }
    }

    private fun readLine(input: InputStream): String? {
        val line = StringBuilder()
        while (true) {
            val c = input.read()
            if (c < 0 || line.length > MAX_LINE) return null
            if (c == '\n'.code) return line.toString().trimEnd('\r')
            line.append(c.toChar())
        }
    }

    private fun respond(client: Socket, status: String, type: String, body: ByteArray) {
        val head = "HTTP/1.1 $status\r\nContent-Type: $type\r\nContent-Length: ${body.size}\r\n" +
            "Cache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nConnection: close\r\n\r\n"
        client.getOutputStream().apply {
            write(head.toByteArray())
            write(body)
            flush()
        }
    }

    private fun localAddress(): String? = try {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .sortedBy { if (it.name.startsWith("wlan") || it.name.startsWith("eth")) 0 else 1 }
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }
            ?.hostAddress
    } catch (_: SocketException) {
        null
    }

    companion object {
        private const val PORT = 8765
        private const val MAX_LINE = 4_096
        private const val MAX_HEADERS = 60
        private const val KEY_CHARS = "abcdefghjkmnpqrstuvwxyz23456789"
    }
}
