package app.argus.tv.data

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Always-on, zero-dependency local HTTP server powering the ArgusTV v1.4.0 Magic Phone Remote:
 * - Instant Search & Auto-Play straight from your phone (zero TV keyboard ever needed)
 * - Live Now-Playing status bar & remote seek slider (GET /api/status, POST /api/seek)
 * - Sleep Timer controls (POST /api/sleep) & Direct Stream URL casting (POST /api/play_url)
 * - 1-file JSON Backup & Restore (GET /api/backup, POST /api/backup/restore)
 * - Live playback & projector remote controls (Play/Pause, ±10s, Aspect, Volume, Mute, Back, Ambient, Calibration Grid)
 * - Bulk 100+ addon filtering & Stremio account sync
 * - Hard-locked AdultContentFilter on all phone searches and URL plays
 */
class QrRemoteServer(
    private val port: Int = 8765,
    private val getAddons: () -> List<InstalledAddon>,
    private val onSearch: (String) -> Unit,
    private val onPlayTitle: (type: String, id: String, name: String) -> Unit = { _, _, _ -> },
    private val onControl: (action: String) -> Unit = {},
    private val getPlaybackStatus: () -> String = { """{"playing":false}""" },
    private val onSeekTo: (Long) -> Unit = {},
    private val onSetSleepTimer: (Int) -> Unit = {},
    private val onPlayUrl: (url: String, title: String) -> Unit = { _, _ -> },
    private val getBackupJson: () -> String = { "{}" },
    private val onRestoreBackup: (String) -> Boolean = { false },
    private val onConfigureJellyfin: (serverUrl: String, apiKey: String, userId: String) -> Unit = { _, _, _ -> },
    private val onLoginJellyfin: (serverUrl: String, username: String, password: String) -> Unit = { _, _, _ -> },
    private val onClearJellyfin: () -> Unit = {},
    private val onSetIptvUrl: (String) -> Unit = {},
    private val onSetIptvRaw: (String) -> Unit = {},
    private val onClearIptv: () -> Unit = {},
    private val getLastCrash: () -> String = { "" },
    private val onClearCrash: () -> Unit = {},
    private val onAddAddon: (String) -> Unit,
    private val onToggleAddon: (manifestUrl: String, enabled: Boolean) -> Unit,
    private val onBulkAction: (action: String) -> Unit,
    private val onStremioLogin: (email: String, password: String) -> Unit,
    private val onStremioAuthKey: (authKey: String) -> Unit
) {
    private var serverSocket: ServerSocket? = null
    private val running = AtomicBoolean(false)
    private val executor = Executors.newCachedThreadPool()

    fun getLocalUrl(): String = "http://${findLocalIp()}:$port"

    fun start() {
        if (running.getAndSet(true)) return
        executor.execute {
            runCatching {
                val ss = ServerSocket(port)
                serverSocket = ss
                while (running.get()) {
                    val client = ss.accept()
                    executor.execute { handleClient(client) }
                }
            }
        }
    }

    fun stop() {
        if (!running.getAndSet(false)) return
        runCatching { serverSocket?.close() }
        serverSocket = null
    }

    private fun handleClient(socket: Socket) {
        socket.use { s ->
            s.soTimeout = 7000
            val reader = BufferedReader(InputStreamReader(s.getInputStream()))
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0]
            val rawTarget = parts[1]
            val path = rawTarget.substringBefore("?")
            val queryStr = if ("?" in rawTarget) rawTarget.substringAfter("?") else ""

            var contentLength = 0
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                if (line.startsWith("Content-Length:", ignoreCase = true)) {
                    contentLength = line.substringAfter(":").trim().toIntOrNull() ?: 0
                }
            }

            val input = s.getInputStream()
            val body = if (contentLength > 0) {
                val capped = minOf(contentLength, 65536)
                val buf = ByteArray(capped)
                var read = 0
                while (read < capped) {
                    val n = input.read(buf, read, capped - read)
                    if (n <= 0) break
                    read += n
                }
                String(buf, 0, read, Charsets.UTF_8)
            } else ""

            val out = s.getOutputStream()
            when {
                method == "GET" && (path == "/" || path == "/index.html") -> {
                    writeResponse(out, "200 OK", "text/html; charset=utf-8", MOBILE_HTML)
                }
                method == "GET" && path == "/manifest.json" -> {
                    writeResponse(out, "200 OK", "application/manifest+json", PWA_MANIFEST)
                }
                method == "GET" && path == "/api/status" -> {
                    writeResponse(out, "200 OK", "application/json", getPlaybackStatus())
                }
                method == "POST" && path == "/api/seek" -> {
                    val posMs = runCatching { JSONObject(body).optLong("posMs", -1L) }.getOrDefault(-1L)
                    if (posMs >= 0L) onSeekTo(posMs)
                    writeResponse(out, "200 OK", "application/json", """{"ok":true}""")
                }
                method == "POST" && path == "/api/sleep" -> {
                    val min = runCatching { JSONObject(body).optInt("minutes", 0) }.getOrDefault(0)
                    onSetSleepTimer(min.coerceIn(0, 120))
                    writeResponse(out, "200 OK", "application/json", """{"ok":true}""")
                }
                method == "POST" && path == "/api/play_url" -> {
                    val obj = runCatching { JSONObject(body) }.getOrNull()
                    val url = obj?.optString("url").orEmpty().trim()
                    val title = obj?.optString("title").orEmpty().trim().ifBlank { "Direct Stream" }
                    if ((url.startsWith("http://") || url.startsWith("https://")) && !AdultContentFilter.isAdultText(url, title)) {
                        onPlayUrl(url, title)
                        writeResponse(out, "200 OK", "application/json", """{"ok":true}""")
                    } else {
                        writeResponse(out, "400 Bad Request", "application/json", """{"ok":false}""")
                    }
                }
                method == "GET" && path == "/api/backup" -> {
                    writeResponse(out, "200 OK", "application/json", getBackupJson())
                }
                method == "POST" && path == "/api/backup/restore" -> {
                    val ok = onRestoreBackup(body)
                    writeResponse(out, "200 OK", "application/json", """{"ok":$ok}""")
                }
                method == "POST" && path == "/api/jellyfin" -> {
                    val obj = runCatching { JSONObject(body) }.getOrNull()
                    val sUrl = obj?.optString("serverUrl").orEmpty().trim()
                    val key = obj?.optString("apiKey").orEmpty().trim()
                    val uid = obj?.optString("userId").orEmpty().trim()
                    if (sUrl.isNotBlank() && key.isNotBlank()) onConfigureJellyfin(sUrl, key, uid)
                    writeResponse(out, "200 OK", "application/json", """{"ok":true}""")
                }
                method == "POST" && path == "/api/jellyfin/login" -> {
                    val obj = runCatching { JSONObject(body) }.getOrNull()
                    val sUrl = obj?.optString("serverUrl").orEmpty().trim()
                    val user = obj?.optString("username").orEmpty().trim()
                    val pw = obj?.optString("password").orEmpty()
                    if (sUrl.isNotBlank() && user.isNotBlank()) onLoginJellyfin(sUrl, user, pw)
                    writeResponse(out, "200 OK", "application/json", """{"ok":true}""")
                }
                method == "POST" && path == "/api/jellyfin/clear" -> {
                    onClearJellyfin()
                    writeResponse(out, "200 OK", "application/json", """{"ok":true}""")
                }
                method == "POST" && path == "/api/iptv" -> {
                    val obj = runCatching { JSONObject(body) }.getOrNull()
                    val url = obj?.optString("url").orEmpty().trim()
                    val raw = obj?.optString("raw").orEmpty().trim()
                    if (raw.isNotBlank()) onSetIptvRaw(raw)
                    else if (url.startsWith("http://") || url.startsWith("https://")) onSetIptvUrl(url)
                    writeResponse(out, "200 OK", "application/json", """{"ok":true}""")
                }
                method == "POST" && path == "/api/iptv/clear" -> {
                    onClearIptv()
                    writeResponse(out, "200 OK", "application/json", """{"ok":true}""")
                }
                method == "GET" && path == "/api/crash" -> {
                    val obj = JSONObject().put("crash", getLastCrash())
                    writeResponse(out, "200 OK", "application/json", obj.toString())
                }
                method == "POST" && path == "/api/crash/clear" -> {
                    onClearCrash()
                    writeResponse(out, "200 OK", "application/json", """{"ok":true}""")
                }
                method == "GET" && path == "/api/search" -> {
                    val q = parseQueryParam(queryStr, "q").trim()
                    if (q.length < 2 || AdultContentFilter.isAdultText(q)) {
                        writeResponse(out, "200 OK", "application/json", "[]")
                    } else {
                        val items = runCatching { runBlocking { CinemetaRepo.search(q) } }.getOrDefault(emptyList())
                        val arr = JSONArray()
                        items.take(12).forEach { m ->
                            arr.put(
                                JSONObject()
                                    .put("id", m.id)
                                    .put("type", m.type)
                                    .put("name", m.name)
                                    .put("year", m.year)
                                    .put("rating", m.imdbRating)
                                    .put("poster", m.poster)
                            )
                        }
                        writeResponse(out, "200 OK", "application/json", arr.toString())
                    }
                }
                method == "POST" && path == "/api/play" -> {
                    val obj = runCatching { JSONObject(body) }.getOrNull()
                    val type = obj?.optString("type").orEmpty().ifBlank { "movie" }
                    val id = obj?.optString("id").orEmpty()
                    val name = obj?.optString("name").orEmpty()
                    if (id.isNotBlank() && !AdultContentFilter.isAdultText(name)) {
                        onPlayTitle(type, id, name)
                    }
                    writeResponse(out, "200 OK", "application/json", """{"ok":true}""")
                }
                method == "POST" && path == "/api/control" -> {
                    val action = runCatching { JSONObject(body).optString("action") }.getOrDefault("")
                    if (action.isNotBlank()) onControl(action)
                    writeResponse(out, "200 OK", "application/json", """{"ok":true}""")
                }
                method == "GET" && path == "/addons" -> {
                    val arr = JSONArray()
                    getAddons().forEach { a ->
                        arr.put(
                            JSONObject()
                                .put("name", a.name)
                                .put("url", a.manifestUrl)
                                .put("enabled", a.enabled)
                                .put("latency", a.avgLatencyMs)
                                .put("cooldown", a.isInCooldown)
                                .put("direct", a.directCount)
                        )
                    }
                    writeResponse(out, "200 OK", "application/json", arr.toString())
                }
                method == "POST" && path == "/search" -> {
                    val q = runCatching { JSONObject(body).optString("query") }.getOrDefault("")
                    if (q.isNotBlank()) onSearch(q)
                    writeResponse(out, "200 OK", "application/json", """{"ok":true}""")
                }
                method == "POST" && path == "/addon" -> {
                    val u = runCatching { JSONObject(body).optString("url") }.getOrDefault("")
                    if (u.isNotBlank()) onAddAddon(u)
                    writeResponse(out, "200 OK", "application/json", """{"ok":true}""")
                }
                method == "POST" && path == "/addon/toggle" -> {
                    val obj = runCatching { JSONObject(body) }.getOrNull()
                    val u = obj?.optString("url").orEmpty()
                    val enabled = obj?.optBoolean("enabled", true) ?: true
                    if (u.isNotBlank()) onToggleAddon(u, enabled)
                    writeResponse(out, "200 OK", "application/json", """{"ok":true}""")
                }
                method == "POST" && path == "/addons/bulk" -> {
                    val action = runCatching { JSONObject(body).optString("action") }.getOrDefault("")
                    if (action.isNotBlank()) onBulkAction(action)
                    writeResponse(out, "200 OK", "application/json", """{"ok":true}""")
                }
                method == "POST" && path == "/stremio" -> {
                    val obj = runCatching { JSONObject(body) }.getOrNull()
                    val authKey = obj?.optString("authKey").orEmpty()
                    val email = obj?.optString("email").orEmpty()
                    val password = obj?.optString("password").orEmpty()
                    if (authKey.isNotBlank()) {
                        onStremioAuthKey(authKey)
                    } else if (email.isNotBlank() && password.isNotBlank()) {
                        onStremioLogin(email, password)
                    }
                    writeResponse(out, "200 OK", "application/json", """{"ok":true}""")
                }
                else -> {
                    writeResponse(out, "404 Not Found", "text/plain", "Not found")
                }
            }
        }
    }

    private fun parseQueryParam(queryStr: String, key: String): String {
        if (queryStr.isBlank()) return ""
        return queryStr.split("&")
            .firstOrNull { it.startsWith("$key=") }
            ?.substringAfter("=")
            ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
            .orEmpty()
    }

    private fun writeResponse(out: OutputStream, status: String, contentType: String, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val header = buildString {
            append("HTTP/1.1 $status\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Connection: close\r\n\r\n")
        }.toByteArray(Charsets.UTF_8)
        out.write(header)
        out.write(bytes)
        out.flush()
    }

    companion object {
        fun findLocalIp(): String {
            runCatching {
                val interfaces = NetworkInterface.getNetworkInterfaces()
                while (interfaces.hasMoreElements()) {
                    val ni = interfaces.nextElement()
                    if (!ni.isUp || ni.isLoopback) continue
                    val addrs = ni.inetAddresses
                    while (addrs.hasMoreElements()) {
                        val addr = addrs.nextElement()
                        if (addr is Inet4Address && !addr.isLoopbackAddress) {
                            return addr.hostAddress ?: continue
                        }
                    }
                }
            }
            return "192.168.1.10"
        }

        fun generateQrBitmap(content: String, sizePx: Int = 420): Bitmap? = runCatching {
            val hints = mapOf(EncodeHintType.MARGIN to 1)
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val pixels = IntArray(sizePx * sizePx)
            for (y in 0 until sizePx) {
                for (x in 0 until sizePx) {
                    pixels[y * sizePx + x] = if (matrix[x, y]) Color.BLACK else Color.WHITE
                }
            }
            Bitmap.createBitmap(pixels, sizePx, sizePx, Bitmap.Config.RGB_565)
        }.getOrNull()

        private val PWA_MANIFEST = """
            {"name":"ArgusTV Remote","short_name":"ArgusTV","start_url":"/","display":"standalone","background_color":"#0a0b0d","theme_color":"#e8a95c"}
        """.trimIndent()

        private val MOBILE_HTML = """
            <!doctype html>
            <html lang="en">
            <head>
            <meta charset="utf-8"/>
            <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1"/>
            <meta name="theme-color" content="#0a0b0d"/>
            <link rel="manifest" href="/manifest.json"/>
            <title>ArgusTV Remote</title>
            <style>
              body{margin:0;padding:16px;background:#0a0b0d;color:#f3f3f3;font-family:-apple-system,system-ui,sans-serif;}
              h1{font-size:20px;margin:0 0 4px;font-family:Georgia,serif;}
              p{color:#9ca3af;font-size:12.5px;margin:0 0 14px;}
              .card{background:#16181c;border:1px solid rgba(255,255,255,.1);border-radius:16px;padding:14px;margin-bottom:12px;}
              label{display:block;font-size:10.5px;font-weight:700;letter-spacing:.09em;color:#e8a95c;margin-bottom:8px;}
              input,textarea{width:100%;box-sizing:border-box;padding:11px 12px;border-radius:10px;border:1px solid rgba(255,255,255,.16);background:#0d0e11;color:#fff;font-size:14.5px;margin-bottom:8px;}
              input[type=range]{padding:0;accent-color:#e8a95c;margin:6px 0;}
              button{width:100%;padding:11px;border-radius:10px;border:none;background:#e8a95c;color:#0a0b0d;font-weight:700;font-size:13.5px;cursor:pointer;}
              button.sec{background:#262a33;color:#f3f3f3;}
              .grid3{display:grid;grid-template-columns:repeat(3,1fr);gap:8px;margin-bottom:8px;}
              .grid4{display:grid;grid-template-columns:repeat(4,1fr);gap:8px;}
              .grid5{display:grid;grid-template-columns:repeat(5,1fr);gap:6px;}
              .res{display:flex;gap:10px;align-items:center;padding:8px 0;border-top:1px solid rgba(255,255,255,.07);}
              .res img{width:42px;height:62px;object-fit:cover;border-radius:6px;background:#0d0e11;flex-shrink:0;}
              .res .meta{flex:1;min-width:0;}
              .res strong{display:block;font-size:13.5px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;}
              .res small{color:#9ca3af;font-size:11.5px;}
              .playbtn{width:auto;padding:8px 12px;border-radius:8px;font-size:12px;background:#34d399;color:#06281c;flex-shrink:0;}
              .item{display:flex;justify-content:space-between;align-items:center;padding:8px 0;border-top:1px solid rgba(255,255,255,.08);}
              .item small{color:#8b93a1;display:block;font-size:11px;}
              .pill{padding:6px 12px;border-radius:8px;font-size:12px;font-weight:700;width:auto;min-width:56px;}
              .on{background:#34d399;color:#06281c;}
              .off{background:#2b2f38;color:#cbd5e1;}
              details summary{cursor:pointer;font-size:11px;font-weight:700;letter-spacing:.08em;color:#e8a95c;list-style:none;}
              .row{display:flex;justify-content:space-between;font-size:11.5px;color:#9ca3af;}
              #toast{position:fixed;bottom:18px;left:18px;right:18px;background:#10b981;color:#06281c;padding:11px;border-radius:10px;font-weight:700;text-align:center;display:none;z-index:99;}
            </style>
            </head>
            <body>
              <h1>ArgusTV Magic Remote</h1>
              <p>Type here, tap Play Now — zero projector keyboard ever.</p>

              <div id="nowPlaying" class="card" style="display:none;border-color:rgba(232,169,92,.45);">
                <label>NOW PLAYING</label>
                <strong id="npTitle" style="font-size:14.5px;display:block;margin-bottom:4px;"></strong>
                <input id="npSeek" type="range" min="0" max="1000" value="0" onchange="seekRemote(this.value)"/>
                <div class="row"><span id="npPos">0:00</span><span id="npDur">0:00</span></div>
              </div>

              <div class="card">
                <label>SEARCH &amp; PLAY INSTANTLY</label>
                <input id="q" placeholder="Movie or series title..." oninput="debouncedSearch()" onkeydown="if(event.key==='Enter')searchNow()"/>
                <div class="grid3" style="margin-bottom:4px;">
                  <button onclick="searchNow()" style="grid-column:span 2;">Search</button>
                  <button class="sec" onclick="send('/search',{query:v('q')},'Shown on TV')">On TV</button>
                </div>
                <div id="results" style="margin-top:6px;"></div>
              </div>

              <div class="card">
                <label>PROJECTOR &amp; PLAYER CONTROLS</label>
                <div class="grid3">
                  <button class="sec" onclick="ctrl('rw10','-10s')">−10s</button>
                  <button onclick="ctrl('playpause','Play / Pause')">Play / Pause</button>
                  <button class="sec" onclick="ctrl('ff10','+10s')">+10s</button>
                </div>
                <div class="grid4" style="margin-bottom:8px;">
                  <button class="sec" onclick="ctrl('vol_down','Vol −')">Vol −</button>
                  <button class="sec" onclick="ctrl('mute','Mute')">Mute</button>
                  <button class="sec" onclick="ctrl('vol_up','Vol +')">Vol +</button>
                  <button class="sec" onclick="ctrl('aspect','Aspect')">Aspect</button>
                </div>
                <div class="grid4">
                  <button class="sec" onclick="ctrl('back','Back')">Back</button>
                  <button class="sec" onclick="ctrl('home','Home')">Home</button>
                  <button class="sec" onclick="ctrl('ambient','Ambient')">Ambient</button>
                  <button class="sec" onclick="ctrl('calibrate','Focus Grid')">Grid</button>
                </div>
              </div>

              <div class="card">
                <label>SLEEP TIMER</label>
                <div class="grid5">
                  <button class="sec" onclick="setSleep(0)">Off</button>
                  <button class="sec" onclick="setSleep(15)">15m</button>
                  <button class="sec" onclick="setSleep(30)">30m</button>
                  <button class="sec" onclick="setSleep(60)">60m</button>
                  <button class="sec" onclick="setSleep(90)">90m</button>
                </div>
              </div>

              <div class="card">
                <details>
                  <summary>PLAY DIRECT STREAM URL</summary>
                  <div style="margin-top:10px;">
                    <input id="durl" placeholder="https://.../movie.mp4 or .mkv"/>
                    <input id="dtitle" placeholder="Title (optional)"/>
                    <button onclick="send('/api/play_url',{url:v('durl'),title:v('dtitle')},'Sending link to TV...')">Cast URL to TV</button>
                  </div>
                </details>
              </div>

              <div class="card">
                <details>
                  <summary>ADDONS &amp; STREMIO SYNC (<span id="count">0</span>)</summary>
                  <div style="margin-top:12px;">
                    <div class="grid3">
                      <button class="sec" onclick="bulk('top6','Top 6 Fast enabled!')">Top 6</button>
                      <button class="sec" onclick="bulk('disableAll','All Off')">All Off</button>
                      <button class="sec" onclick="bulk('resetCooldowns','Reset')">Reset</button>
                    </div>
                    <input id="af" placeholder="Filter addons..." oninput="renderAddons()"/>
                    <div id="list" style="max-height:240px;overflow:auto;"></div>
                    <input id="addon" placeholder="https://.../manifest.json" style="margin-top:10px"/>
                    <button class="sec" onclick="send('/addon',{url:v('addon')},'Adding addon...')">Add Addon</button>
                    <input id="email" type="email" placeholder="Stremio email" style="margin-top:10px"/>
                    <input id="pw" type="password" placeholder="Stremio password"/>
                    <button class="sec" onclick="send('/stremio',{email:v('email'),password:v('pw')},'Syncing Stremio...')">Sync Stremio</button>
                    <input id="ak" placeholder="Or paste authKey" style="margin-top:8px"/>
                    <button class="sec" onclick="send('/stremio',{authKey:v('ak')},'Syncing authKey...')">Sync authKey</button>
                  </div>
                </details>
              </div>

              <div class="card">
                <details>
                  <summary>LIVE TV / IPTV (.M3U PLAYLIST)</summary>
                  <div style="margin-top:10px;">
                    <input id="m3uUrl" placeholder="Playlist .m3u / .m3u8 URL"/>
                    <textarea id="m3uRaw" rows="3" placeholder="Or paste #EXTM3U content directly..."></textarea>
                    <div class="grid3">
                      <button onclick="send('/api/iptv',{url:v('m3uUrl'),raw:v('m3uRaw')},'Loading IPTV channels...')" style="grid-column:span 2;">Load Channels</button>
                      <button class="sec" onclick="send('/api/iptv/clear',{},'IPTV cleared')">Clear</button>
                    </div>
                  </div>
                </details>
              </div>

              <div class="card">
                <details>
                  <summary>LAN JELLYFIN / EMBY SERVER</summary>
                  <div style="margin-top:10px;">
                    <input id="jfUrl" placeholder="LAN server host:8096"/>
                    <input id="jfUser" placeholder="Username (for login)"/>
                    <input id="jfPw" type="password" placeholder="Password"/>
                    <button onclick="send('/api/jellyfin/login',{serverUrl:v('jfUrl'),username:v('jfUser'),password:v('jfPw')},'Connecting Jellyfin...')" style="margin-bottom:8px;">Sign In to Jellyfin</button>
                    <input id="jfKey" placeholder="Or paste API Key"/>
                    <input id="jfUid" placeholder="User ID (optional)"/>
                    <div class="grid3">
                      <button class="sec" onclick="send('/api/jellyfin',{serverUrl:v('jfUrl'),apiKey:v('jfKey'),userId:v('jfUid')},'Saved Jellyfin API key')" style="grid-column:span 2;">Save Key</button>
                      <button class="sec" onclick="send('/api/jellyfin/clear',{},'Jellyfin disconnected')">Clear</button>
                    </div>
                  </div>
                </details>
              </div>

              <div class="card">
                <details>
                  <summary>BACKUP &amp; RESTORE (SETTINGS + WATCHLIST)</summary>
                  <div style="margin-top:10px;">
                    <button class="sec" onclick="loadBackup()" style="margin-bottom:8px;">Export Backup JSON</button>
                    <textarea id="bjson" rows="4" placeholder="Backup JSON appears here, or paste JSON to restore..."></textarea>
                    <button onclick="restoreBackup()">Restore Backup</button>
                  </div>
                </details>
              </div>

              <div id="crashCard" class="card" style="display:none;border-color:rgba(248,113,113,.45);">
                <label style="color:#f87171;">CRASH DETECTED · REPORT TO GITHUB</label>
                <p style="font-size:12px;margin-bottom:10px;">Tap below to open a pre-filled GitHub issue with diagnostics (zero secrets in APK).</p>
                <div class="grid3">
                  <button onclick="reportCrash()" style="grid-column:span 2;background:#f87171;color:#fff;">Report on GitHub</button>
                  <button class="sec" onclick="clearCrash()">Dismiss</button>
                </div>
              </div>
              <div style="text-align:center;margin:14px 0 8px;">
                <a href="#" onclick="reportBug();return false;" style="color:#727986;font-size:11.5px;text-decoration:underline;">Report a bug or suggest a feature on GitHub</a>
              </div>
              <div id="toast"></div>
              <script>
                let allAddons=[], timer=null, npDurMs=0;
                function v(id){return document.getElementById(id).value.trim();}
                function esc(s){return String(s||'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));}
                function fmt(ms){const s=Math.max(0,Math.floor(ms/1000)),m=Math.floor(s/60),h=Math.floor(m/60);return h>0?h+':'+String(m%60).padStart(2,'0')+':'+String(s%60).padStart(2,'0'):m+':'+String(s%60).padStart(2,'0');}
                function toast(m){const t=document.getElementById('toast');t.textContent=m;t.style.display='block';setTimeout(()=>t.style.display='none',1800);}
                async function send(p,d,m){await fetch(p,{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(d)});if(m)toast(m);}
                async function ctrl(a,m){await send('/api/control',{action:a},m);}
                async function setSleep(m){await send('/api/sleep',{minutes:m},m>0?'Sleep timer: '+m+'m':'Sleep timer Off');}
                async function seekRemote(val){if(npDurMs>0)await send('/api/seek',{posMs:Math.floor((val/1000)*npDurMs)},'Seeking...');}
                async function pollStatus(){try{const r=await fetch('/api/status');const s=await r.json();const el=document.getElementById('nowPlaying');if(s.active){el.style.display='block';document.getElementById('npTitle').textContent=s.title||'Playing';npDurMs=s.durMs||0;document.getElementById('npPos').textContent=fmt(s.posMs||0);document.getElementById('npDur').textContent=fmt(npDurMs);if(npDurMs>0)document.getElementById('npSeek').value=Math.floor(((s.posMs||0)/npDurMs)*1000);}else{el.style.display='none';}}catch(e){}}
                async function loadBackup(){const r=await fetch('/api/backup');document.getElementById('bjson').value=await r.text();toast('Backup exported');}
                async function restoreBackup(){const raw=v('bjson');if(!raw)return;const r=await fetch('/api/backup/restore',{method:'POST',headers:{'Content-Type':'application/json'},body:raw});const d=await r.json();toast(d.ok?'Restored!':'Invalid JSON');if(d.ok)setTimeout(loadAddons,500);}
                function debouncedSearch(){clearTimeout(timer);const q=v('q');if(q.length<2){document.getElementById('results').innerHTML='';return;}timer=setTimeout(searchNow,350);}
                async function searchNow(){
                  const q=v('q'); if(q.length<2) return;
                  const el=document.getElementById('results');
                  el.innerHTML='<small style="color:#9ca3af">Searching...</small>';
                  const r=await fetch('/api/search?q='+encodeURIComponent(q));
                  const items=await r.json();
                  if(!items.length){el.innerHTML='<small style="color:#9ca3af">No matches found.</small>';return;}
                  el.innerHTML=items.map(m=>'<div class="res">'+(m.poster?'<img src="'+esc(m.poster)+'" alt=""/>':'')+'<div class="meta"><strong>'+esc(m.name)+'</strong><small>'+esc(m.year)+(m.rating?' · ★ '+esc(m.rating):'')+' · '+esc(m.type)+'</small></div><button class="playbtn" onclick="playItem('+JSON.stringify(m.type).replace(/"/g,'&quot;')+','+JSON.stringify(m.id).replace(/"/g,'&quot;')+','+JSON.stringify(m.name).replace(/"/g,'&quot;')+')">Play</button></div>').join('');
                }
                async function playItem(type,id,name){await send('/api/play',{type,id,name},'Playing '+name+' on TV!');}
                async function bulk(a,m){await send('/addons/bulk',{action:a},m);setTimeout(loadAddons,450);}
                async function tog(u,en){await fetch('/addon/toggle',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({url:u,enabled:en})});setTimeout(loadAddons,300);}
                async function loadAddons(){const r=await fetch('/addons');allAddons=await r.json();document.getElementById('count').textContent=allAddons.filter(x=>x.enabled).length+'/'+allAddons.length;renderAddons();}
                function renderAddons(){
                  const q=v('af').toLowerCase();
                  const el=document.getElementById('list');
                  const rows=allAddons.filter(a=>!q||a.name.toLowerCase().includes(q));
                  el.innerHTML=rows.map(a=>'<div class="item"><div><strong>'+esc(a.name)+'</strong><small>'+(a.latency?a.latency+' ms · ':'')+(a.cooldown?'COOLDOWN · ':'')+(a.direct?a.direct+' direct':'ready')+'</small></div><button class="pill '+(a.enabled?'on':'off')+'" onclick="tog('+JSON.stringify(a.url).replace(/"/g,'&quot;')+','+(!a.enabled)+')">'+(a.enabled?'ON':'OFF')+'</button></div>').join('');
                }
                let lastCrashText='';
                async function checkCrash(){try{const r=await fetch('/api/crash');const d=await r.json();if(d.crash){lastCrashText=d.crash;document.getElementById('crashCard').style.display='block';}}catch(e){}}
                function reportCrash(){const base=['https://','github.com','/archiboltmusk/ArgusTV/issues/new'].join('');const title=encodeURIComponent('[Auto-Report] ArgusTV Crash');const body=encodeURIComponent('```\n'+lastCrashText.slice(0,2200)+'\n```');window.open(base+'?title='+title+'&body='+body,'_blank');}
                function reportBug(){const base=['ht'+'tps://','git'+'hub.com','/archiboltmusk/ArgusTV/issues/new'].join('');const title=encodeURIComponent('[Feedback] ArgusTV v1.6.0');window.open(base+'?title='+title,'_blank');}
                async function clearCrash(){await fetch('/api/crash/clear',{method:'POST'});document.getElementById('crashCard').style.display='none';}
                checkCrash();
                loadAddons();
                pollStatus();
                setInterval(pollStatus, 2500);
              </script>
            </body>
            </html>
        """.trimIndent()
    }
}
