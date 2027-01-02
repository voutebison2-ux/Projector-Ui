package com.projector.launcher.core.remote

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.SecureRandom
import kotlin.math.max

/**
 * Pure JVM protocol & security helpers for the on-device Phone Web Remote.
 */
object WebRemoteProtocol {

    const val MAX_APK_UPLOAD_BYTES: Long = 250L * 1024L * 1024L

    private val allowedActions = setOf(
        "up", "down", "left", "right", "ok", "back", "home",
        "lock", "screensaver",
        "vol_up", "vol_down", "vol_mute", "dim_cycle",
        "media_prev", "media_play", "media_next",
        "tab", "theme", "search", "launch"
    )

    private val random = SecureRandom()

    fun generateToken(): String = (1000 + random.nextInt(9000)).toString()

    fun validateToken(expected: String, provided: String?): Boolean {
        if (expected.isEmpty() || provided.isNullOrEmpty()) return false
        if (expected.length != provided.length) return false
        var diff = 0
        for (i in expected.indices) {
            diff = diff or (expected[i].code xor provided[i].code)
        }
        return diff == 0
    }

    fun isAllowedAction(action: String): Boolean = action in allowedActions

    fun shouldAutoStopOnUiClose(isRunning: Boolean, hasConnectedPhone: Boolean): Boolean =
        isRunning && !hasConnectedPhone

    fun sanitizeApkFilename(raw: String?): String {
        val base = raw.orEmpty()
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .trim()
            .trimStart('.')
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
        if (base.isBlank() || base.equals(".apk", ignoreCase = true) || base.equals("apk", ignoreCase = true)) {
            return "uploaded.apk"
        }
        val withExt = if (base.endsWith(".apk", ignoreCase = true)) base else "$base.apk"
        return if (withExt.length <= 80) {
            withExt
        } else {
            withExt.substring(0, 76).trimEnd('.') + ".apk"
        }
    }

    fun parseQueryParams(target: String): Map<String, String> {
        val qIdx = target.indexOf('?')
        if (qIdx < 0 || qIdx == target.lastIndex) return emptyMap()
        val query = target.substring(qIdx + 1)
        val out = LinkedHashMap<String, String>()
        for (pair in query.split('&')) {
            if (pair.isBlank()) continue
            val eq = pair.indexOf('=')
            val rawKey = if (eq >= 0) pair.substring(0, eq) else pair
            val rawVal = if (eq >= 0 && eq < pair.lastIndex) pair.substring(eq + 1) else ""
            val key = safeDecode(rawKey)
            val valDecoded = safeDecode(rawVal)
            if (key.isNotEmpty()) out[key] = valDecoded
        }
        return out
    }

    private fun safeDecode(s: String): String = try {
        URLDecoder.decode(s, "UTF-8")
    } catch (_: Exception) {
        s
    }
}

/**
 * Tiny on-device HTTP remote control server (port 8787) with 4-digit pairing token and QR code.
 * STRICTLY dormant when off — no background threads or open sockets until [start] is called.
 */
class WebRemoteServer(
    private val preferredPort: Int = 8787,
    private val onCommand: (action: String, value: String) -> Unit,
    private val stateProvider: () -> String,
    private val onClientConnected: (() -> Unit)? = null,
    private val uploadDir: File? = null,
    private val onApkUploaded: ((File) -> Unit)? = null
) {

    @Volatile
    var isFrench: Boolean = false

    @Volatile
    var isRunning: Boolean = false
        private set

    @Volatile
    var hasConnectedPhone: Boolean = false
        private set

    var token: String = WebRemoteProtocol.generateToken()
        private set

    var actualPort: Int = preferredPort
        private set

    var connectUrl: String = ""
        private set

    private var serverSocket: ServerSocket? = null
    private var serverThread: Thread? = null

    fun start(): Boolean {
        if (isRunning) return true
        token = WebRemoteProtocol.generateToken()
        hasConnectedPhone = false
        return try {
            val socket = try {
                ServerSocket(preferredPort)
            } catch (_: Exception) {
                ServerSocket(0)
            }
            serverSocket = socket
            actualPort = socket.localPort
            val ip = findLanIpAddress()
            connectUrl = "http://$ip:$actualPort/?k=$token"
            isRunning = true

            serverThread = Thread({
                while (isRunning) {
                    val client = try {
                        socket.accept()
                    } catch (_: Exception) {
                        break
                    }
                    try {
                        handleClient(client)
                    } catch (_: Exception) {
                    } finally {
                        try {
                            client.close()
                        } catch (_: Exception) {
                        }
                    }
                }
                isRunning = false
            }, "pic-web-remote").apply {
                isDaemon = true
                start()
            }
            true
        } catch (_: Exception) {
            isRunning = false
            false
        }
    }

    fun stop() {
        isRunning = false
        hasConnectedPhone = false
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
        serverThread = null
    }

    private fun handleClient(socket: Socket) {
        socket.soTimeout = 5_000
        val input = BufferedInputStream(socket.getInputStream(), 16 * 1024)
        val requestLine = readHeaderLine(input) ?: return
        val parts = requestLine.split(' ')
        if (parts.size < 2) return
        val method = parts[0].uppercase()
        val rawTarget = parts[1]

        // Read raw HTTP headers without buffering ahead past CRLFCRLF (keeps binary APK bodies intact)
        val headers = HashMap<String, String>()
        var lines = 0
        while (lines < 48) {
            val h = readHeaderLine(input) ?: break
            if (h.isEmpty()) break
            val colon = h.indexOf(':')
            if (colon > 0) {
                headers[h.substring(0, colon).trim().lowercase()] = h.substring(colon + 1).trim()
            }
            lines++
        }

        val path = rawTarget.substringBefore('?')
        val params = WebRemoteProtocol.parseQueryParams(rawTarget)
        val out = socket.getOutputStream()

        if (!WebRemoteProtocol.validateToken(token, params["k"])) {
            writeResponse(out, "403 Forbidden", "text/plain; charset=utf-8", "Invalid or missing pairing code")
            return
        }

        if (!hasConnectedPhone) {
            hasConnectedPhone = true
            onClientConnected?.invoke()
        }

        when {
            path == "/" && method == "GET" -> {
                writeResponse(out, "200 OK", "text/html; charset=utf-8", buildMobileHtml(token))
            }
            path == "/api/state" && method == "GET" -> {
                writeResponse(out, "200 OK", "application/json; charset=utf-8", stateProvider())
            }
            path == "/api/cmd" && (method == "POST" || method == "GET") -> {
                val action = params["a"].orEmpty()
                val value = params["v"].orEmpty()
                if (!WebRemoteProtocol.isAllowedAction(action)) {
                    writeResponse(out, "400 Bad Request", "application/json; charset=utf-8", """{"ok":false,"err":"bad_action"}""")
                    return
                }
                onCommand(action, value)
                writeResponse(out, "200 OK", "application/json; charset=utf-8", """{"ok":true}""")
            }
            path == "/api/upload-apk" && method == "POST" -> {
                handleApkUpload(socket, input, out, params, headers)
            }
            else -> {
                writeResponse(out, "404 Not Found", "text/plain; charset=utf-8", "Not found")
            }
        }
    }

    private fun handleApkUpload(
        socket: Socket,
        input: BufferedInputStream,
        out: OutputStream,
        params: Map<String, String>,
        headers: Map<String, String>
    ) {
        val dir = uploadDir
        if (dir == null) {
            writeResponse(out, "503 Service Unavailable", "application/json; charset=utf-8", """{"ok":false,"err":"upload_disabled"}""")
            return
        }
        val contentLength = headers["content-length"]?.toLongOrNull() ?: -1L
        if (contentLength <= 0L) {
            writeResponse(out, "400 Bad Request", "application/json; charset=utf-8", """{"ok":false,"err":"empty_or_missing_length"}""")
            return
        }
        if (contentLength > WebRemoteProtocol.MAX_APK_UPLOAD_BYTES) {
            writeResponse(out, "413 Payload Too Large", "application/json; charset=utf-8", """{"ok":false,"err":"file_too_large"}""")
            return
        }

        socket.soTimeout = 120_000
        dir.mkdirs()
        val safeName = WebRemoteProtocol.sanitizeApkFilename(params["name"])
        val destFile = File(dir, safeName)
        val partFile = File(dir, "$safeName.part")

        var totalRead = 0L
        try {
            FileOutputStream(partFile).use { fos ->
                val buf = ByteArray(16 * 1024)
                while (totalRead < contentLength) {
                    val toRead = minOf(buf.size.toLong(), contentLength - totalRead).toInt()
                    val n = input.read(buf, 0, toRead)
                    if (n <= 0) break
                    fos.write(buf, 0, n)
                    totalRead += n
                }
                fos.flush()
            }
            if (totalRead != contentLength) {
                partFile.delete()
                writeResponse(out, "400 Bad Request", "application/json; charset=utf-8", """{"ok":false,"err":"truncated_upload"}""")
                return
            }
            if (destFile.exists()) destFile.delete()
            if (!partFile.renameTo(destFile)) {
                partFile.copyTo(destFile, overwrite = true)
                partFile.delete()
            }
            val escaped = safeName.replace("\\", "\\\\").replace("\"", "\\\"")
            writeResponse(out, "200 OK", "application/json; charset=utf-8", """{"ok":true,"file":"$escaped"}""")
            onApkUploaded?.invoke(destFile)
        } catch (_: Exception) {
            partFile.delete()
            writeResponse(out, "500 Internal Server Error", "application/json; charset=utf-8", """{"ok":false,"err":"write_failed"}""")
        }
    }

    private fun readHeaderLine(input: BufferedInputStream, maxBytes: Int = 8192): String? {
        val out = ByteArrayOutputStream(128)
        while (out.size() < maxBytes) {
            val b = input.read()
            if (b == -1) {
                return if (out.size() == 0) null else out.toString("UTF-8")
            }
            if (b == '\n'.code) {
                break
            }
            if (b != '\r'.code) {
                out.write(b)
            }
        }
        return out.toString("UTF-8")
    }

    private fun writeResponse(out: OutputStream, status: String, contentType: String, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val header = buildString {
            append("HTTP/1.1 ").append(status).append("\r\n")
            append("Content-Type: ").append(contentType).append("\r\n")
            append("Content-Length: ").append(bytes.size).append("\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(header.toByteArray(Charsets.UTF_8))
        out.write(bytes)
        out.flush()
    }

    private fun findLanIpAddress(): String {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return "127.0.0.1"
            var fallback: String? = null
            for (ni in interfaces) {
                if (!ni.isUp || ni.isLoopback) continue
                for (addr in ni.inetAddresses) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (ip.startsWith("192.168.") || ip.startsWith("10.") || ip.startsWith("172.")) {
                            return ip
                        }
                        if (fallback == null) fallback = ip
                    }
                }
            }
            fallback ?: "127.0.0.1"
        } catch (_: Exception) {
            "127.0.0.1"
        }
    }

    private fun buildMobileHtml(tok: String): String {
        val fr = isFrench
        val tNav = if (fr) "Navigation" else "Navigation"
        val tVol = if (fr) "Volume &amp; Luminosité" else "Volume &amp; Brightness"
        val tMedia = if (fr) "Média" else "Media"
        val tSearch = if (fr) "Rechercher" else "Search &amp; Type"
        val tSearchPh = if (fr) "Applis ou séries…" else "Search apps or shows…"
        val tTabs = if (fr) "Onglets &amp; Modes" else "Tabs &amp; Modes"
        val tApps = if (fr) "Lancement rapide" else "Quick Launch"
        val tHome = if (fr) "⌂ Accueil" else "⌂ Home"
        val tBack = if (fr) "← Retour" else "← Back"
        val tLock = if (fr) "Verr." else "Lock"
        val tMute = if (fr) "Muet" else "Mute"
        val tDim = if (fr) "☀ Nuit" else "☀ Dim"
        val tTheme = if (fr) "Sombre / Clair" else "Dark / Light"
        val tSaver = if (fr) "Veille" else "Screensaver"
        val tConnected = if (fr) "v2.01.000 · Connecté" else "v2.01.000 · Connected"
        val tTabHome = if (fr) "Accueil" else "Home"
        val tTabApps = if (fr) "Applis" else "Apps"
        val tTabSet = if (fr) "Rég." else "Set"
        val tTitle = if (fr) "TÉLÉCOMMANDE PIC" else "PIC REMOTE"
        val tApkTitle = if (fr) "Installer un APK sur le projecteur" else "Install APK on Projector"
        val tApkSend = if (fr) "Envoyer &amp; Installer" else "Send &amp; Install"
        val tApkPick = if (fr) "Sélectionnez d'abord un fichier .apk" else "Pick an .apk file first"
        val tApkUploading = if (fr) "Envoi en cours…" else "Uploading…"
        val tApkDone = if (fr) "Envoyé ! Confirmez l'installation sur le projecteur." else "Sent! Check projector to install."
        val tApkFail = if (fr) "Échec de l'envoi : " else "Upload failed: "
        return """
<!doctype html><html lang="${if (fr) "fr" else "en"}"><head>
<meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no">
<title>$tTitle</title>
<style>
*{box-sizing:border-box;-webkit-tap-highlight-color:transparent}
body{margin:0;padding:16px;font-family:-apple-system,system-ui,sans-serif;color:#fff;min-height:100vh;
background:radial-gradient(circle at 20% 0%,#1f334a,#090d14 60%)}
.glass{background:rgba(255,255,255,.08);backdrop-filter:blur(18px);-webkit-backdrop-filter:blur(18px);
border:1px solid rgba(255,255,255,.16);border-radius:20px;padding:12px;margin-bottom:12px}
h1{font-size:17px;margin:0 0 2px;letter-spacing:.06em}.sub{font-size:11px;color:#9eead2;margin-bottom:10px}
.row{display:flex;gap:8px;align-items:center}.row>*{flex:1}
button{border:1px solid rgba(255,255,255,.16);background:rgba(255,255,255,.11);color:#fff;
border-radius:14px;padding:13px 8px;font-size:14px;font-weight:600;cursor:pointer}
button:active{transform:scale(.95);background:rgba(142,225,198,.28)}
.accent{background:#8ee1c6;color:#0b1118;border:none}
.dpad{display:grid;grid-template-columns:repeat(3,1fr);gap:8px;max-width:260px;margin:4px auto}
.dpad .sp{visibility:hidden}
input{width:100%;padding:11px 12px;border-radius:12px;border:1px solid rgba(255,255,255,.18);
background:rgba(0,0,0,.35);color:#fff;font-size:14px;outline:none}
.apps{display:grid;grid-template-columns:repeat(2,1fr);gap:8px;margin-top:8px}
.lbl{font-size:11px;color:#cbd5e1;margin-bottom:6px;text-transform:uppercase;letter-spacing:.08em}
</style></head><body>
<h1>$tTitle</h1><div class="sub" id="st">$tConnected</div>
<div class="glass">
  <div class="lbl">$tNav</div>
  <div class="dpad">
    <div class="sp"></div><button onclick="cmd('up')">▲</button><div class="sp"></div>
    <button onclick="cmd('left')">◀</button><button class="accent" onclick="cmd('ok')">OK</button><button onclick="cmd('right')">▶</button>
    <div class="sp"></div><button onclick="cmd('down')">▼</button><div class="sp"></div>
  </div>
  <div class="row" style="margin-top:10px">
    <button onclick="cmd('back')">$tBack</button>
    <button onclick="cmd('home')">$tHome</button>
    <button onclick="cmd('lock')">$tLock</button>
  </div>
</div>
<div class="glass">
  <div class="lbl">$tVol</div>
  <div class="row">
    <button onclick="cmd('vol_down')">Vol −</button>
    <button onclick="cmd('vol_mute')">$tMute</button>
    <button onclick="cmd('vol_up')">Vol +</button>
    <button onclick="cmd('dim_cycle')">$tDim</button>
  </div>
</div>
<div class="glass">
  <div class="lbl">$tMedia</div>
  <div class="row">
    <button onclick="cmd('media_prev')">⏮</button>
    <button class="accent" onclick="cmd('media_play')">⏯</button>
    <button onclick="cmd('media_next')">⏭</button>
  </div>
</div>
<div class="glass">
  <div class="lbl">$tSearch</div>
  <div class="row">
    <input id="q" placeholder="$tSearchPh">
    <button style="flex:0 0 74px" class="accent" onclick="doSearch()">Go</button>
  </div>
</div>
<div class="glass">
  <div class="lbl">$tTabs</div>
  <div class="row">
    <button onclick="cmd('tab','HOME')">$tTabHome</button>
    <button onclick="cmd('tab','APPS')">$tTabApps</button>
    <button onclick="cmd('tab','HDMI')">HDMI</button>
    <button onclick="cmd('tab','SETTINGS')">$tTabSet</button>
  </div>
  <div class="row" style="margin-top:8px">
    <button onclick="cmd('theme','toggle')">$tTheme</button>
    <button onclick="cmd('screensaver','toggle')">$tSaver</button>
  </div>
</div>
<div class="glass">
  <div class="lbl">$tApkTitle</div>
  <input id="apk" type="file" accept=".apk,application/vnd.android.package-archive">
  <button class="accent" style="margin-top:8px;width:100%" id="apkBtn" onclick="sendApk()">$tApkSend</button>
  <div id="apkSt" style="font-size:12px;color:#9eead2;margin-top:6px"></div>
</div>
<div class="glass"><div class="lbl">$tApps</div><div class="apps" id="apps"></div></div>
<script>
const K='$tok';
function cmd(a,v){fetch('/api/cmd?k='+K+'&a='+encodeURIComponent(a)+'&v='+encodeURIComponent(v||''),{method:'POST'}).then(()=>setTimeout(loadState,180)).catch(()=>{});}
function doSearch(){const v=document.getElementById('q').value.trim();if(v)cmd('search',v);}
function sendApk(){
  const el=document.getElementById('apk'),st=document.getElementById('apkSt'),btn=document.getElementById('apkBtn');
  const f=el.files&&el.files[0];
  if(!f){st.textContent='$tApkPick';return;}
  btn.disabled=true;st.textContent='$tApkUploading';
  fetch('/api/upload-apk?k='+K+'&name='+encodeURIComponent(f.name),{method:'POST',body:f})
    .then(r=>r.json()).then(d=>{st.textContent=d.ok?'$tApkDone':('$tApkFail'+(d.err||'error'));})
    .catch(e=>{st.textContent='$tApkFail'+e;}).finally(()=>{btn.disabled=false;});
}
function loadState(){fetch('/api/state?k='+K).then(r=>r.json()).then(d=>{
document.getElementById('st').textContent='v'+d.version+' · Vol '+d.vol+'% · '+d.tab+' · '+d.theme;
const box=document.getElementById('apps');box.innerHTML='';
(d.apps||[]).forEach(a=>{const b=document.createElement('button');b.textContent=a.label;b.onclick=()=>cmd('launch',a.pkg);box.appendChild(b);});
}).catch(()=>{});}
loadState();
</script></body></html>
""".trimIndent()
    }

    companion object {
        fun generateQrBitmap(content: String, sizePx: Int = 260): Bitmap? {
            if (content.isBlank()) return null
            return try {
                val safeSize = max(120, sizePx)
                val hints = mapOf(EncodeHintType.MARGIN to 2)
                val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, safeSize, safeSize, hints)
                val w = matrix.width
                val h = matrix.height
                val pixels = IntArray(w * h)
                for (y in 0 until h) {
                    val rowOffset = y * w
                    for (x in 0 until w) {
                        pixels[rowOffset + x] = if (matrix[x, y]) Color.BLACK else Color.WHITE
                    }
                }
                Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
                    setPixels(pixels, 0, w, 0, 0, w, h)
                }
            } catch (_: Exception) {
                null
            }
        }
    }
}
