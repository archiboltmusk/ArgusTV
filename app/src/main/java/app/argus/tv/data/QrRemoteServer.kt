package app.argus.tv.data

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Tiny, zero-dependency HTTP server embedded inside ArgusTV so any family member
 * can scan a QR code on their phone to type searches, bulk-filter 100+ addons,
 * or link a Stremio account — zero projector remote typing and zero Mac required.
 */
class QrRemoteServer(
    private val port: Int = 8765,
    private val getAddons: () -> List<InstalledAddon>,
    private val onSearch: (String) -> Unit,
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
            s.soTimeout = 5000
            val reader = BufferedReader(InputStreamReader(s.getInputStream()))
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0]
            val path = parts[1].substringBefore("?")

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
                val capped = minOf(contentLength, 16384)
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

        private val MOBILE_HTML = """
            <!doctype html>
            <html lang="en">
            <head>
            <meta charset="utf-8"/>
            <meta name="viewport" content="width=device-width,initial-scale=1"/>
            <title>ArgusTV Phone Remote</title>
            <style>
              body{margin:0;padding:18px;background:#0a0b0d;color:#f3f3f3;font-family:-apple-system,system-ui,sans-serif;}
              h1{font-size:20px;margin:0 0 6px;font-family:Georgia,serif;}
              p{color:#9ca3af;font-size:13px;margin:0 0 14px;}
              .card{background:#16181c;border:1px solid rgba(255,255,255,.12);border-radius:14px;padding:14px;margin-bottom:14px;}
              label{display:block;font-size:11px;font-weight:700;letter-spacing:.08em;color:#e8a95c;margin-bottom:8px;}
              input{width:100%;box-sizing:border-box;padding:11px;border-radius:10px;border:1px solid rgba(255,255,255,.16);background:#0d0e11;color:#fff;font-size:14px;margin-bottom:8px;}
              button{width:100%;padding:11px;border-radius:10px;border:none;background:#f3f3f3;color:#0a0b0d;font-weight:700;font-size:13.5px;cursor:pointer;}
              button.sec{background:#2b2f38;color:#fff;}
              .row{display:flex;gap:8px;margin-bottom:8px;}
              .item{display:flex;justify-content:space-between;align-items:center;padding:8px 0;border-top:1px solid rgba(255,255,255,.08);}
              .item small{color:#8b93a1;display:block;font-size:11px;}
              .pill{padding:6px 12px;border-radius:8px;font-size:12px;font-weight:700;width:auto;min-width:56px;}
              .on{background:#34d399;color:#06281c;}
              .off{background:#2b2f38;color:#cbd5e1;}
              #toast{position:fixed;bottom:18px;left:18px;right:18px;background:#10b981;color:#06281c;padding:11px;border-radius:10px;font-weight:700;text-align:center;display:none;}
            </style>
            </head>
            <body>
              <h1>👁 ArgusTV Remote</h1>
              <p>Fast search, Stremio sync &amp; bulk addon filter for 100+ addons.</p>
              <div class="card">
                <label>SEARCH MOVIES &amp; SERIES</label>
                <input id="q" placeholder="e.g. Interstellar, Dune, Feluda..."/>
                <button onclick="send('/search',{query:v('q')},'Sent to ArgusTV Search!')">Search on TV</button>
              </div>
              <div class="card">
                <label>ADDON BULK FILTER (<span id="count">0</span>)</label>
                <div class="row">
                  <button class="sec" onclick="bulk('top6','Top 6 Fast enabled!')">Top 6 Fast</button>
                  <button class="sec" onclick="bulk('disableAll','All disabled')">All Off</button>
                  <button class="sec" onclick="bulk('resetCooldowns','Cooldowns reset')">Reset</button>
                </div>
                <input id="af" placeholder="Filter addons by name..." oninput="renderAddons()"/>
                <div id="list" style="max-height:280px;overflow:auto;"></div>
              </div>
              <div class="card">
                <label>ADD ADDON (MANIFEST.JSON)</label>
                <input id="addon" placeholder="https://.../manifest.json"/>
                <button onclick="send('/addon',{url:v('addon')},'Adding addon...')">Add Addon</button>
              </div>
              <div class="card">
                <label>SYNC STREMIO ACCOUNT</label>
                <input id="email" type="email" placeholder="Stremio email"/>
                <input id="pw" type="password" placeholder="Stremio password"/>
                <button onclick="send('/stremio',{email:v('email'),password:v('pw')},'Syncing Stremio addons...')">Sync Email &amp; Password</button>
                <input id="ak" placeholder="Or paste Stremio authKey" style="margin-top:10px"/>
                <button class="sec" onclick="send('/stremio',{authKey:v('ak')},'Syncing with authKey...')">Sync authKey</button>
              </div>
              <div id="toast"></div>
              <script>
                let allAddons=[];
                function v(id){return document.getElementById(id).value.trim();}
                function toast(m){const t=document.getElementById('toast');t.textContent=m;t.style.display='block';setTimeout(()=>t.style.display='none',2200);}
                async function send(p,d,m){await fetch(p,{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(d)});toast(m);}
                async function bulk(a,m){await send('/addons/bulk',{action:a},m);setTimeout(loadAddons,450);}
                async function tog(u,en){await fetch('/addon/toggle',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({url:u,enabled:en})});setTimeout(loadAddons,300);}
                async function loadAddons(){const r=await fetch('/addons');allAddons=await r.json();document.getElementById('count').textContent=allAddons.filter(x=>x.enabled).length+'/'+allAddons.length;renderAddons();}
                function esc(s){return String(s||'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));}
                function renderAddons(){
                  const q=v('af').toLowerCase();
                  const el=document.getElementById('list');
                  const rows=allAddons.filter(a=>!q||a.name.toLowerCase().includes(q));
                  el.innerHTML=rows.map(a=>'<div class="item"><div><strong>'+esc(a.name)+'</strong><small>'+(a.latency?a.latency+' ms · ':'')+(a.cooldown?'COOLDOWN · ':'')+(a.direct?a.direct+' direct':'ready')+'</small></div><button class="pill '+(a.enabled?'on':'off')+'" onclick="tog('+JSON.stringify(a.url).replace(/"/g,'&quot;')+','+(!a.enabled)+')">'+(a.enabled?'ON':'OFF')+'</button></div>').join('');
                }
                loadAddons();
              </script>
            </body>
            </html>
        """.trimIndent()
    }
}
