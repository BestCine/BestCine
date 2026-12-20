package com.nuvio.app.bestcine.cast

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nuvio.app.bestcine.BestCineAndroidContext
import com.nuvio.app.bestcine.dns.BestCineDohDns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

@Composable
internal actual fun BestCineCastModalContainer(
    onDismissRequest: () -> Unit,
    content: @Composable () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp)
                .padding(horizontal = 16.dp, vertical = 20.dp),
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    }
}

internal actual object BestCineCastPlatform {
    actual val supportsSystemScreenCastShortcut: Boolean = true

    actual val isBatteryOptimizationRestricting: Boolean
        get() {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return false
            val ctx = BestCineAndroidContext.appContext ?: return false
            val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
            return !pm.isIgnoringBatteryOptimizations(ctx.packageName)
        }

    actual fun openBatteryOptimizationSettings(): Boolean {
        val context = BestCineAndroidContext.appContext ?: return false
        val pkgUri = Uri.parse("package:${context.packageName}")
        val intents = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                add(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkgUri))
                add(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
            add(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri))
        }
        for (intent in intents) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val opened = runCatching {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (opened) return true
        }
        return false
    }

    actual fun openSystemScreenCastSettings(): Boolean {
        val context = BestCineAndroidContext.appContext ?: return false
        val intents = listOf(
            Intent(Settings.ACTION_CAST_SETTINGS),
            Intent("android.settings.WIFI_DISPLAY_SETTINGS"),
            Intent(Settings.ACTION_SETTINGS),
        )
        for (intent in intents) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val opened = runCatching {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (opened) return true
        }
        return false
    }

    actual suspend fun discoverSsdpLocations(timeoutMs: Long): List<String> = withContext(Dispatchers.IO) {
        val found = linkedSetOf<String>()
        val multicastLock = runCatching {
            val wifi = BestCineAndroidContext.appContext
                ?.applicationContext
                ?.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            wifi?.createMulticastLock("bestcine_dlna_ssdp")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }.getOrNull()

        val searchTargets = listOf(
            "urn:schemas-upnp-org:service:AVTransport:1",
            "urn:schemas-upnp-org:device:MediaRenderer:1",
        )
        val group = InetAddress.getByName("239.255.255.250")
        val deadline = System.currentTimeMillis() + timeoutMs.coerceIn(1000L, 6000L)

        var socket: DatagramSocket? = null
        try {
            socket = DatagramSocket().apply {
                soTimeout = 300
                broadcast = true
            }
            searchTargets.forEach { st ->
                val payload = buildString {
                    append("M-SEARCH * HTTP/1.1\r\n")
                    append("HOST: 239.255.255.250:1900\r\n")
                    append("MAN: \"ssdp:discover\"\r\n")
                    append("MX: 2\r\n")
                    append("ST: $st\r\n")
                    append("\r\n")
                }.toByteArray(StandardCharsets.UTF_8)
                val packet = DatagramPacket(payload, payload.size, group, 1900)
                runCatching { socket.send(packet) }
            }

            val buf = ByteArray(4096)
            while (System.currentTimeMillis() < deadline) {
                val remaining = (deadline - System.currentTimeMillis()).coerceAtLeast(50L)
                socket.soTimeout = remaining.coerceAtMost(250L).toInt()
                val pkt = DatagramPacket(buf, buf.size)
                try {
                    socket.receive(pkt)
                    val text = String(pkt.data, 0, pkt.length, StandardCharsets.UTF_8)
                    parseAndroidSsdpLocation(text)?.let { found.add(it) }
                } catch (_: SocketTimeoutException) {
                    // continua aguardando respostas até o deadline
                } catch (_: Throwable) {
                    break
                }
            }
        } finally {
            runCatching { socket?.close() }
            runCatching {
                if (multicastLock?.isHeld == true) multicastLock.release()
            }
        }

        found.toList()
    }

    actual suspend fun probeHostLocations(hostIp: String, timeoutMs: Long): List<String> = withContext(Dispatchers.IO) {
        val cleanIp = hostIp.trim()
        if (!BestCineCastDiscoveryHelpers.isValidIpv4Address(cleanIp)) return@withContext emptyList()
        val found = linkedSetOf<String>()
        val targetAddr = runCatching { InetAddress.getByName(cleanIp) }.getOrNull()
        if (targetAddr != null) {
            var socket: DatagramSocket? = null
            try {
                socket = DatagramSocket().apply { soTimeout = 250 }
                val payloads = BestCineCastDiscoveryHelpers.buildSsdpMSearchPayloads(
                    targets = BestCineCastDiscoveryHelpers.SSDP_SEARCH_TARGETS,
                    hostHeader = "239.255.255.250:1900",
                    mxSeconds = 1,
                ) + BestCineCastDiscoveryHelpers.buildSsdpMSearchPayloads(
                    targets = listOf("urn:schemas-upnp-org:service:AVTransport:1", "upnp:rootdevice"),
                    hostHeader = "$cleanIp:1900",
                    mxSeconds = 1,
                )
                payloads.forEach { msg ->
                    val bytes = msg.toByteArray(StandardCharsets.UTF_8)
                    runCatching { socket.send(DatagramPacket(bytes, bytes.size, targetAddr, 1900)) }
                }
                val deadline = System.currentTimeMillis() + timeoutMs.coerceIn(600L, 2500L)
                val buf = ByteArray(4096)
                while (System.currentTimeMillis() < deadline) {
                    val remaining = (deadline - System.currentTimeMillis()).coerceAtLeast(50L)
                    socket.soTimeout = remaining.coerceAtMost(200L).toInt()
                    val pkt = DatagramPacket(buf, buf.size)
                    try {
                        socket.receive(pkt)
                        val text = String(pkt.data, 0, pkt.length, StandardCharsets.UTF_8)
                        BestCineCastDiscoveryHelpers.parseSsdpLocation(text)?.let { found.add(it) }
                    } catch (_: SocketTimeoutException) {
                        // continua aguardando respostas
                    } catch (_: Throwable) {
                        break
                    }
                }
            } finally {
                runCatching { socket?.close() }
            }
        }
        found.addAll(BestCineCastDiscoveryHelpers.buildDlnaCandidateUrlsForHost(cleanIp, includeExtraPorts = true))
        found.toList()
    }

    @Volatile
    private var proxyServer: AndroidDlnaHttpProxy? = null

    actual fun startLocalStreamProxy(
        sourceUrl: String,
        headers: Map<String, String>,
        contentType: String,
        isLive: Boolean,
        targetHostIp: String?,
    ): String? {
        stopLocalStreamProxy()
        val lanIp = pickBestAndroidLanIp(targetHostIp) ?: return null
        val server = runCatching {
            AndroidDlnaHttpProxy(
                defaultUrl = sourceUrl,
                defaultHeaders = headers,
                defaultContentType = contentType,
                isLiveStream = isLive,
            )
        }.getOrNull() ?: return null
        proxyServer = server
        server.start()

        BestCineAndroidContext.appContext?.let { ctx ->
            val currentState = BestCineCastController.state.value
            val mediaTitle = currentState.activeMedia?.title?.takeIf { it.isNotBlank() }
                ?: BestCineCastController.pendingCastTitle?.takeIf { it.isNotBlank() }
                ?: "Transmitindo para TV"
            val devName = currentState.activeDevice?.friendlyName?.takeIf { it.isNotBlank() }
                ?: BestCineCastController.pendingCastDeviceName?.takeIf { it.isNotBlank() }
            val subtitle = devName ?: "Smart TV (DLNA)"
            BestCineCastForegroundService.start(ctx, title = mediaTitle, subtitle = subtitle, isPlaying = true)
        }

        // Sempre entrega `/live.ts` (`video/mp2t`) para TV Ao Vivo e HLS (100% compatível inclusive
        // com TVs Samsung antigas como UN43J5200 que rejeitam `.m3u8` com "Arquivo não suportado"),
        // muxando áudio separado da Pluto TV e suavizando PTS/PCR através de comerciais e reconexões!
        val ext = when {
            isLive || contentType.contains("mp2t", ignoreCase = true) -> "live.ts"
            contentType.contains("mkv", ignoreCase = true) || contentType.contains("matroska", ignoreCase = true) -> "stream.mkv"
            else -> "stream.mp4"
        }
        return "http://$lanIp:${server.port}/$ext"
    }

    actual fun hasLocalProxyReceivedRequest(): Boolean =
        proxyServer?.hasReceivedRequest == true

    actual fun lastLocalProxyActivityAtMs(): Long =
        proxyServer?.lastActivityAtMs ?: 0L

    actual fun lastLocalProxyDiagnostic(): String? =
        proxyServer?.lastDiagnostic

    actual fun stopLocalStreamProxy() {
        proxyServer?.stop()
        proxyServer = null
        BestCineAndroidContext.appContext?.let { ctx ->
            BestCineCastForegroundService.stop(ctx)
        }
    }
}

private fun parseAndroidSsdpLocation(raw: String): String? =
    raw.lineSequence()
        .map { it.trim() }
        .firstOrNull { it.startsWith("LOCATION:", ignoreCase = true) }
        ?.substringAfter(':')
        ?.trim()
        ?.takeIf { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }

private fun pickBestAndroidLanIp(targetHostIp: String?): String? {
    val candidates = runCatching {
        val list = mutableListOf<String>()
        val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching emptyList()
        while (interfaces.hasMoreElements()) {
            val ni = interfaces.nextElement()
            if (!ni.isUp || ni.isLoopback || ni.isVirtual) continue
            val addrs = ni.inetAddresses
            while (addrs.hasMoreElements()) {
                val addr = addrs.nextElement()
                if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                    addr.hostAddress?.let { list.add(it) }
                }
            }
        }
        list
    }.getOrDefault(emptyList())

    if (candidates.isEmpty()) return null
    val targetPrefix3 = targetHostIp?.split('.')?.take(3)?.joinToString(".")
    if (!targetPrefix3.isNullOrBlank()) {
        candidates.firstOrNull { it.startsWith("$targetPrefix3.") }?.let { return it }
    }
    return candidates.firstOrNull { it.startsWith("192.168.") }
        ?: candidates.firstOrNull { it.startsWith("10.") }
        ?: candidates.first()
}

private class AndroidDlnaHttpProxy(
    private val defaultUrl: String,
    private val defaultHeaders: Map<String, String>,
    private val defaultContentType: String,
    private val isLiveStream: Boolean,
) {
    private val httpClient = OkHttpClient.Builder()
        .dns(BestCineDohDns)
        .connectionPool(
            if (isLiveStream) {
                ConnectionPool(1, 5, TimeUnit.SECONDS)
            } else {
                ConnectionPool(4, 15, TimeUnit.SECONDS)
            },
        )
        .connectTimeout(if (isLiveStream) 8 else 10, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .build()

    private val serverSocket = ServerSocket(0, 16, InetAddress.getByName("0.0.0.0"))
    val port: Int get() = serverSocket.localPort
    private val executor = Executors.newCachedThreadPool()
    private val receivedAnyRequest = AtomicBoolean(false)
    private val activeLiveClientGen = AtomicInteger(0)
    val hasReceivedRequest: Boolean get() = receivedAnyRequest.get()

    @Volatile
    var lastActivityAtMs: Long = 0L
        private set

    private fun markActivity() {
        lastActivityAtMs = System.currentTimeMillis()
    }

    @Volatile
    var lastDiagnostic: String? = null
        private set

    @Volatile
    private var running = true

    fun start() {
        executor.execute {
            try {
                while (running && !serverSocket.isClosed) {
                    try {
                        val client = serverSocket.accept()
                        executor.execute {
                            try {
                                handleClient(client)
                            } catch (_: Throwable) {
                                // Nunca deixar exceção não tratada derrubar o processo Android
                            }
                        }
                    } catch (_: Throwable) {
                        if (!running) break
                    }
                }
            } catch (_: Throwable) {
                // Encerramento limpo do loop accept
            }
        }
    }

    fun stop() {
        running = false
        runCatching { serverSocket.close() }
        runCatching { httpClient.connectionPool.evictAll() }
        runCatching { executor.shutdownNow() }
    }

    private fun evictIdleUpstreamConnections() {
        runCatching { httpClient.connectionPool.evictAll() }
    }

    private class SynchronizedLiveOutputStream(
        private val delegate: OutputStream,
    ) : OutputStream() {
        private val writeLock = Any()

        @Volatile
        var headersReady: Boolean = false
            private set

        @Volatile
        var clientFailed: Boolean = false
            private set

        @Volatile
        var lastWriteAtMs: Long = System.currentTimeMillis()
            private set

        fun markHeadersSent() {
            synchronized(writeLock) {
                headersReady = true
                lastWriteAtMs = System.currentTimeMillis()
            }
        }

        fun writeKeepaliveIfIdle(idleThresholdMs: Long): Boolean {
            if (!headersReady || clientFailed) return !clientFailed
            if (System.currentTimeMillis() - lastWriteAtMs < idleThresholdMs) return true
            return synchronized(writeLock) {
                if (!headersReady || clientFailed) return@synchronized !clientFailed
                if (System.currentTimeMillis() - lastWriteAtMs < idleThresholdMs) return@synchronized true
                try {
                    delegate.write(BestCineMpegTsTools.NULL_PACKET)
                    delegate.flush()
                    lastWriteAtMs = System.currentTimeMillis()
                    true
                } catch (_: Throwable) {
                    clientFailed = true
                    false
                }
            }
        }

        override fun write(b: Int) {
            synchronized(writeLock) {
                try {
                    delegate.write(b)
                    lastWriteAtMs = System.currentTimeMillis()
                } catch (e: Throwable) {
                    clientFailed = true
                    throw e
                }
            }
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            synchronized(writeLock) {
                try {
                    delegate.write(b, off, len)
                    if (len > 0) lastWriteAtMs = System.currentTimeMillis()
                } catch (e: Throwable) {
                    clientFailed = true
                    throw e
                }
            }
        }

        override fun flush() {
            synchronized(writeLock) {
                try {
                    delegate.flush()
                } catch (e: Throwable) {
                    clientFailed = true
                    throw e
                }
            }
        }

        override fun close() {
            synchronized(writeLock) {
                delegate.close()
            }
        }
    }

    private fun handleClient(client: Socket) {
        receivedAnyRequest.set(true)
        markActivity()
        client.use { socket ->
            runCatching {
                socket.tcpNoDelay = true
                socket.keepAlive = true
            }
            socket.soTimeout = 15_000
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.ISO_8859_1))
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(' ')
            if (parts.size < 2) return
            val method = parts[0].uppercase()

            val reqHeaders = linkedMapOf<String, String>()
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                val idx = line.indexOf(':')
                if (idx > 0) {
                    reqHeaders[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
                }
            }
            // Após ler headers HTTP da TV, desativa soTimeout para suportar pausas longas
            runCatching { socket.soTimeout = 0 }

            val rawOut = socket.getOutputStream()
            val trackingOut = object : OutputStream() {
                override fun write(b: Int) {
                    rawOut.write(b)
                    markActivity()
                }
                override fun write(b: ByteArray, off: Int, len: Int) {
                    rawOut.write(b, off, len)
                    if (len > 0) markActivity()
                }
                override fun flush() { rawOut.flush() }
                override fun close() { rawOut.close() }
            }
            val out = BufferedOutputStream(trackingOut, 32 * 1024)
            val dlnaOp = if (isLiveStream) "00" else "01"
            val dlnaFeatures = "DLNA.ORG_OP=$dlnaOp;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000"

            if (isLiveStream && method == "HEAD") {
                lastDiagnostic = "HEAD live -> 200 video/mp2t"
                writeLiveTsHeaders(out, dlnaFeatures)
                return
            }

            if (isLiveStream) {
                handleLiveOrHlsAsTsStream(out, dlnaFeatures)
                return
            }

            if (method == "HEAD") {
                handleVodHead(out, dlnaFeatures)
                return
            }

            handleVodGet(out, reqHeaders["range"], dlnaFeatures)
        }
    }

    private fun handleVodHead(out: OutputStream, dlnaFeatures: String) {
        val probe = runCatching {
            openUpstream(defaultUrl, rangeHeader = "bytes=0-0")
        }.getOrElse { ex ->
            lastDiagnostic = "HEAD falha na origem: ${ex.message}"
            val fallback = buildString {
                append("HTTP/1.1 200 OK\r\n")
                append("Content-Type: $defaultContentType\r\n")
                append("Accept-Ranges: bytes\r\n")
                append("Access-Control-Allow-Origin: *\r\n")
                append("transferMode.dlna.org: Streaming\r\n")
                append("contentFeatures.dlna.org: $dlnaFeatures\r\n")
                append("Connection: close\r\n\r\n")
            }
            out.write(fallback.toByteArray(StandardCharsets.ISO_8859_1))
            out.flush()
            return
        }

        probe.use { resp ->
            val code = resp.code
            val totalLength = parseTotalSizeFromRange(resp.header("Content-Range"))
                ?: resp.body?.contentLength()?.takeIf { it > 0L && code == 200 }
            val safeMime = normalizeVideoMime(resp.header("Content-Type"), defaultContentType)
            lastDiagnostic = "HEAD probe -> origem HTTP $code ($safeMime)"

            val headerBlock = buildString {
                append("HTTP/1.1 200 OK\r\n")
                append("Content-Type: $safeMime\r\n")
                if (totalLength != null && totalLength > 0L) {
                    append("Content-Length: $totalLength\r\n")
                }
                append("Accept-Ranges: bytes\r\n")
                append("Access-Control-Allow-Origin: *\r\n")
                append("transferMode.dlna.org: Streaming\r\n")
                append("contentFeatures.dlna.org: $dlnaFeatures\r\n")
                append("Connection: close\r\n\r\n")
            }
            out.write(headerBlock.toByteArray(StandardCharsets.ISO_8859_1))
            out.flush()
        }
    }

    private fun handleVodGet(out: OutputStream, rangeHeader: String?, dlnaFeatures: String) {
        val activeCall = AtomicReference<Call?>(null)
        val resp = openUpstreamWithRetry(
            url = defaultUrl,
            rangeHeader = rangeHeader,
            maxAttempts = 3,
            onCallCreated = { activeCall.set(it) },
        )
        if (resp == null) {
            runCatching {
                out.write("HTTP/1.1 502 Bad Gateway\r\nConnection: close\r\n\r\n".toByteArray(StandardCharsets.ISO_8859_1))
                out.flush()
            }
            return
        }

        var respOwnedByProducer = false
        var resumeUrl = defaultUrl
        var startOffset = 0L
        var endOffset = -1L
        var expectedLength = -1L
        var initialHlsData: Pair<String, String>? = null

        try {
            val statusCode = resp.code
            val rawMime = resp.header("Content-Type")
            val finalUrl = resp.request.url.toString()
            resumeUrl = finalUrl
            val body = resp.body
            if (body == null || statusCode !in 200..299) {
                lastDiagnostic = "GET origem retornou HTTP $statusCode"
                runCatching {
                    out.write("HTTP/1.1 $statusCode Error\r\nConnection: close\r\n\r\n".toByteArray(StandardCharsets.ISO_8859_1))
                    out.flush()
                }
                return
            }

            val input = BufferedInputStream(body.byteStream(), 64 * 1024)
            input.mark(8192)
            val probeBuf = ByteArray(256)
            val probeRead = input.read(probeBuf).coerceAtLeast(0)
            input.reset()
            val probeText = if (probeRead > 0) String(probeBuf, 0, probeRead, StandardCharsets.UTF_8).trimStart() else ""
            val isHls = probeText.startsWith("#EXTM3U") ||
                rawMime.orEmpty().contains("mpegurl", ignoreCase = true) ||
                finalUrl.substringBefore('?').lowercase().endsWith(".m3u8")

            if (isHls) {
                lastDiagnostic = "GET VOD HLS -> video/mp2t (keepalive)"
                val initialPlaylist = input.bufferedReader(StandardCharsets.UTF_8).readText()
                // Captura a playlist e fecha `resp` imediatamente antes do loop HLS (evita socket CloseWait preso)
                initialHlsData = finalUrl to initialPlaylist
                runCatching { resp.close() }
                respOwnedByProducer = true
            } else {
                val safeMime = normalizeVideoMime(rawMime, defaultContentType)
                val contentLength = body.contentLength()
                val contentRange = resp.header("Content-Range")
                val parsedRange = parseContentRangeBounds(contentRange)
                if (parsedRange != null) {
                    startOffset = parsedRange.first
                    endOffset = parsedRange.second
                    expectedLength = (endOffset - startOffset + 1L).coerceAtLeast(0L)
                } else {
                    val reqBounds = parseRequestRangeBounds(rangeHeader)
                    startOffset = reqBounds?.first ?: 0L
                    endOffset = reqBounds?.second ?: if (contentLength > 0L) startOffset + contentLength - 1L else -1L
                    expectedLength = contentLength
                }

                val statusMsg = if (statusCode == 206) "Partial Content" else "OK"
                lastDiagnostic = "GET -> HTTP $statusCode ($safeMime)"

                val headerBlock = buildString {
                    append("HTTP/1.1 $statusCode $statusMsg\r\n")
                    append("Content-Type: $safeMime\r\n")
                    if (contentLength >= 0L) append("Content-Length: $contentLength\r\n")
                    if (!contentRange.isNullOrBlank()) append("Content-Range: $contentRange\r\n")
                    append("Accept-Ranges: bytes\r\n")
                    append("Access-Control-Allow-Origin: *\r\n")
                    append("transferMode.dlna.org: Streaming\r\n")
                    append("contentFeatures.dlna.org: $dlnaFeatures\r\n")
                    append("Connection: close\r\n\r\n")
                }
                try {
                    out.write(headerBlock.toByteArray(StandardCharsets.ISO_8859_1))
                    out.flush()
                } catch (_: Throwable) {
                    return
                }

                // Probes curtos (ex.: cabeçalho/moov atom de MP4 <= 256 KB): entrega direta sem criar thread extra
                if (expectedLength in 1..(256 * 1024L)) {
                    val buffer = ByteArray(32 * 1024)
                    var sent = 0L
                    while (running && sent < expectedLength) {
                        val toRead = minOf(buffer.size.toLong(), expectedLength - sent).toInt()
                        val read = try {
                            input.read(buffer, 0, toRead)
                        } catch (_: Throwable) {
                            -1
                        }
                        if (read <= 0) break
                        try {
                            out.write(buffer, 0, read)
                            sent += read
                        } catch (_: Throwable) {
                            break
                        }
                    }
                    runCatching { out.flush() }
                    return
                }

                // Buffer assíncrono de pré-leitura (~4 MB = 64 x 64 KB) + reconexão transparente por Range:
                // absorve oscilações de internet/CDN e retomadas pós-pausa sem deixar a Smart TV sem bytes.
                val queue = ArrayBlockingQueue<ByteArray>(64)
                val eofSentinel = ByteArray(0)
                val clientDisconnected = AtomicBoolean(false)
                val producerFinished = AtomicBoolean(false)

                fun abortProducer() {
                    clientDisconnected.set(true)
                    activeCall.getAndSet(null)?.cancel()
                }

                fun enqueueChunk(chunk: ByteArray): Boolean {
                    while (running && !clientDisconnected.get()) {
                        try {
                            if (queue.offer(chunk, 250L, TimeUnit.MILLISECONDS)) return true
                        } catch (_: InterruptedException) {
                            return false
                        }
                    }
                    return false
                }

                respOwnedByProducer = true
                val producerFuture = try {
                    executor.submit {
                        var upstreamBytesRead = 0L
                        var upstreamReadError = false
                        try {
                            resp.use {
                                val buffer = ByteArray(64 * 1024)
                                while (running && !clientDisconnected.get() && (expectedLength <= 0L || upstreamBytesRead < expectedLength)) {
                                    val toRead = if (expectedLength > 0L) {
                                        minOf(buffer.size.toLong(), expectedLength - upstreamBytesRead).toInt()
                                    } else {
                                        buffer.size
                                    }
                                    val read = try {
                                        input.read(buffer, 0, toRead)
                                    } catch (_: Throwable) {
                                        upstreamReadError = true
                                        -1
                                    }
                                    if (read <= 0) break
                                    if (!enqueueChunk(buffer.copyOf(read))) return@submit
                                    upstreamBytesRead += read
                                }
                            }

                            // Reconexão transparente por Range mantendo o buffer local abastecido para a TV
                            var resumeRetries = 0
                            while (
                                running &&
                                !clientDisconnected.get() &&
                                resumeRetries < 40 &&
                                (
                                    (expectedLength > 0L && upstreamBytesRead < expectedLength) ||
                                        (expectedLength <= 0L && upstreamReadError && upstreamBytesRead > 0L)
                                    )
                            ) {
                                evictIdleUpstreamConnections()
                                val nextOffset = startOffset + upstreamBytesRead
                                val resumeRange = if (endOffset >= nextOffset) {
                                    "bytes=$nextOffset-$endOffset"
                                } else {
                                    "bytes=$nextOffset-"
                                }
                                val targetUrl = if (resumeRetries % 2 == 0) resumeUrl else defaultUrl
                                val forceClose = resumeRetries > 0
                                lastDiagnostic = "VOD retomando em byte $nextOffset/$expectedLength (tentativa ${resumeRetries + 1})"

                                var resumed = openUpstreamWithRetry(
                                    url = targetUrl,
                                    rangeHeader = resumeRange,
                                    maxAttempts = 2,
                                    forceCloseConnection = forceClose,
                                    onCallCreated = { activeCall.set(it) },
                                )
                                if (resumed != null && resumed.code != 206 && !(resumed.code == 200 && nextOffset == 0L)) {
                                    runCatching { resumed.close() }
                                    resumed = null
                                }
                                if (resumed == null && targetUrl != defaultUrl && !clientDisconnected.get()) {
                                    resumed = openUpstreamWithRetry(
                                        url = defaultUrl,
                                        rangeHeader = resumeRange,
                                        maxAttempts = 2,
                                        forceCloseConnection = true,
                                        onCallCreated = { activeCall.set(it) },
                                    )
                                }

                                if (resumed == null) {
                                    resumeRetries += 1
                                    if (clientDisconnected.get() || !safeSleep(minOf(400L + resumeRetries * 250L, 2_000L))) return@submit
                                    continue
                                }

                                var chunkBytes = 0L
                                upstreamReadError = false
                                resumed.use { r ->
                                    val rBody = r.body
                                    val validResume = (r.code == 206) || (r.code == 200 && nextOffset == 0L)
                                    if (!validResume || rBody == null) {
                                        resumeRetries += 1
                                        return@use
                                    }
                                    resumeUrl = r.request.url.toString()
                                    val rInput = BufferedInputStream(rBody.byteStream(), 64 * 1024)
                                    val buffer = ByteArray(64 * 1024)
                                    while (running && !clientDisconnected.get() && (expectedLength <= 0L || upstreamBytesRead < expectedLength)) {
                                        val toRead = if (expectedLength > 0L) {
                                            minOf(buffer.size.toLong(), expectedLength - upstreamBytesRead).toInt()
                                        } else {
                                            buffer.size
                                        }
                                        val read = try {
                                            rInput.read(buffer, 0, toRead)
                                        } catch (_: Throwable) {
                                            upstreamReadError = true
                                            -1
                                        }
                                        if (read <= 0) break
                                        if (!enqueueChunk(buffer.copyOf(read))) return@submit
                                        upstreamBytesRead += read
                                        chunkBytes += read
                                    }
                                }

                                if (clientDisconnected.get()) return@submit
                                if (chunkBytes >= 64 * 1024L) {
                                    resumeRetries = 0
                                } else {
                                    resumeRetries += 1
                                    if (!safeSleep(minOf(400L + resumeRetries * 250L, 2_000L))) return@submit
                                }
                            }
                        } finally {
                            activeCall.set(null)
                            producerFinished.set(true)
                            while (running && !clientDisconnected.get()) {
                                try {
                                    if (queue.offer(eofSentinel, 200L, TimeUnit.MILLISECONDS)) break
                                } catch (_: InterruptedException) {
                                    break
                                }
                            }
                        }
                    }
                } catch (ex: Throwable) {
                    respOwnedByProducer = false
                    throw ex
                }

                try {
                    while (running && !clientDisconnected.get()) {
                        val chunk = try {
                            queue.poll(500L, TimeUnit.MILLISECONDS)
                        } catch (_: InterruptedException) {
                            break
                        }
                        if (chunk == null) {
                            if (producerFinished.get() && queue.isEmpty()) break
                            continue
                        }
                        if (chunk === eofSentinel) break
                        try {
                            out.write(chunk, 0, chunk.size)
                            if (queue.isEmpty()) out.flush()
                        } catch (_: Throwable) {
                            abortProducer()
                            break
                        }
                    }
                    runCatching { out.flush() }
                } finally {
                    abortProducer()
                    runCatching { producerFuture.cancel(true) }
                }
                return
            }
        } finally {
            if (!respOwnedByProducer) {
                runCatching { resp.close() }
            }
        }

        val hlsStart = initialHlsData
        if (hlsStart != null) {
            val myGen = activeLiveClientGen.incrementAndGet()
            fun isStillActiveClient(): Boolean = running && activeLiveClientGen.get() == myGen
            val liveOut = SynchronizedLiveOutputStream(out)
            val keepaliveActive = AtomicBoolean(true)
            val keepaliveFuture = executor.submit {
                while (isStillActiveClient() && keepaliveActive.get() && !liveOut.clientFailed) {
                    try {
                        Thread.sleep(500L)
                    } catch (_: InterruptedException) {
                        break
                    }
                    if (!isStillActiveClient() || !keepaliveActive.get()) break
                    if (!liveOut.writeKeepaliveIfIdle(1_500L)) break
                }
            }
            try {
                streamHlsAsMpegTs(
                    initialText = hlsStart.second,
                    initialUrl = hlsStart.first,
                    out = liveOut,
                    dlnaFeatures = "DLNA.ORG_OP=00;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000",
                    normalizer = BestCineMpegTsTools.MpegTsNormalizer(),
                    alreadySentHeaders = false,
                    clientGen = myGen,
                )
            } finally {
                keepaliveActive.set(false)
                runCatching { keepaliveFuture.cancel(true) }
                evictIdleUpstreamConnections()
            }
        }
    }

    /**
     * Entrega canais Ao Vivo (sejam TS puros ou HLS/Pluto TV) em `video/mp2t` contínuo:
     * - Em TS puro: reconexão contínua + keepalive NULL + normalizador PTS/PCR/CC;
     * - Em HLS/Pluto TV: loop externo resiliente + muxer vídeo+áudio separado + renovação de tokens + keepalive NULL!
     */
    private fun handleLiveOrHlsAsTsStream(rawOut: OutputStream, dlnaFeatures: String) {
        val myGen = activeLiveClientGen.incrementAndGet()
        fun isStillActiveClient(): Boolean = running && activeLiveClientGen.get() == myGen

        val out = SynchronizedLiveOutputStream(rawOut)
        val keepaliveActive = AtomicBoolean(true)
        val keepaliveFuture = executor.submit {
            while (isStillActiveClient() && keepaliveActive.get() && !out.clientFailed) {
                try {
                    Thread.sleep(500L)
                } catch (_: InterruptedException) {
                    break
                }
                if (!isStillActiveClient() || !keepaliveActive.get()) break
                if (!out.writeKeepaliveIfIdle(1_500L)) break
            }
        }

        try {
            val normalizer = BestCineMpegTsTools.MpegTsNormalizer()
            var headersSent = false
            var reconnects = 0

            while (isStillActiveClient() && !out.clientFailed && reconnects < 30) {
                if (reconnects > 0 || headersSent) {
                    evictIdleUpstreamConnections()
                }
                val resp = openUpstreamWithRetry(
                    url = defaultUrl,
                    rangeHeader = null,
                    maxAttempts = 3,
                    forceCloseConnection = true,
                )
                if (resp == null) {
                    evictIdleUpstreamConnections()
                    if (!headersSent) {
                        runCatching {
                            out.write("HTTP/1.1 502 Bad Gateway\r\nConnection: close\r\n\r\n".toByteArray(StandardCharsets.ISO_8859_1))
                            out.flush()
                        }
                        return
                    }
                    if (!writeKeepaliveNullPacket(out)) return
                    reconnects += 1
                    val backoffMs = minOf(700L + reconnects * 200L, 1_800L)
                    if (!safeSleep(backoffMs)) return
                    continue
                }

                var clientDisconnected = false
                var streamedBytes = 0L
                var wasHls = false
                var initialHlsData: Pair<String, String>? = null
                resp.use { r ->
                    val statusCode = r.code
                    val body = r.body
                    if (body == null || statusCode !in 200..299) {
                        lastDiagnostic = "Live origem retornou HTTP $statusCode"
                        if (!headersSent) {
                            runCatching {
                                out.write("HTTP/1.1 $statusCode Bad Gateway\r\nConnection: close\r\n\r\n".toByteArray(StandardCharsets.ISO_8859_1))
                                out.flush()
                            }
                            clientDisconnected = true
                            return@use
                        }
                        return@use
                    }

                    val finalUrl = r.request.url.toString()
                    val upstreamMime = r.header("Content-Type")?.lowercase().orEmpty()
                    val input = BufferedInputStream(body.byteStream(), 64 * 1024)
                    input.mark(8192)
                    val probeBuf = ByteArray(256)
                    val probeRead = input.read(probeBuf).coerceAtLeast(0)
                    input.reset()

                    val probeText = if (probeRead > 0) String(probeBuf, 0, probeRead, StandardCharsets.UTF_8).trimStart() else ""
                    val isHlsPlaylist = probeText.startsWith("#EXTM3U") ||
                        upstreamMime.contains("mpegurl") ||
                        finalUrl.substringBefore('?').lowercase().endsWith(".m3u8")

                    if (isHlsPlaylist) {
                        wasHls = true
                        lastDiagnostic = "Live HLS -> video/mp2t (muxed+normalizado)"
                        val initialPlaylist = input.bufferedReader(StandardCharsets.UTF_8).readText()
                        initialHlsData = finalUrl to initialPlaylist
                        return@use
                    }

                    lastDiagnostic = "Live TS -> video/mp2t"
                    if (!headersSent) {
                        try {
                            writeLiveTsHeaders(out, dlnaFeatures)
                            headersSent = true
                        } catch (_: Throwable) {
                            clientDisconnected = true
                            return@use
                        }
                    } else {
                        normalizer.markDiscontinuity()
                    }

                    val buffer = ByteArray(16 * 1024)
                    while (isStillActiveClient() && !out.clientFailed) {
                        val read = try {
                            input.read(buffer)
                        } catch (_: Throwable) {
                            -1
                        }
                        if (read <= 0) break
                        try {
                            normalizer.normalizeChunk(buffer, read) { bytes ->
                                out.write(bytes)
                                out.flush()
                            }
                            streamedBytes += read
                        } catch (_: Throwable) {
                            clientDisconnected = true
                            break
                        }
                    }
                }

                val hlsStart = initialHlsData
                if (hlsStart != null && !clientDisconnected && isStillActiveClient()) {
                    val hlsResult = streamHlsAsMpegTs(
                        initialText = hlsStart.second,
                        initialUrl = hlsStart.first,
                        out = out,
                        dlnaFeatures = dlnaFeatures,
                        normalizer = normalizer,
                        alreadySentHeaders = headersSent,
                        clientGen = myGen,
                    )
                    headersSent = headersSent || hlsResult.headersSent
                    clientDisconnected = hlsResult.clientDisconnected
                    if (hlsResult.streamedAnySegment) {
                        streamedBytes = 512 * 1024L
                    }
                }

                evictIdleUpstreamConnections()
                if (clientDisconnected || out.clientFailed || !isStillActiveClient()) return
                if (headersSent && !writeKeepaliveNullPacket(out)) return
                if (streamedBytes > 128 * 1024L) {
                    reconnects = 0
                    if (wasHls) normalizer.markDiscontinuity()
                } else {
                    reconnects += 1
                }
                val reconnectDelayMs = if (streamedBytes > 128 * 1024L) {
                    if (wasHls) 800L else 500L
                } else {
                    minOf(700L + reconnects * 200L, 1_800L)
                }
                if (!safeSleep(reconnectDelayMs)) return
            }
        } finally {
            keepaliveActive.set(false)
            runCatching { keepaliveFuture.cancel(true) }
            evictIdleUpstreamConnections()
        }
    }

    private fun writeKeepaliveNullPacket(out: OutputStream): Boolean = try {
        out.write(BestCineMpegTsTools.NULL_PACKET)
        out.flush()
        true
    } catch (_: Throwable) {
        false
    }

    private fun writeLiveTsHeaders(out: OutputStream, dlnaFeatures: String) {
        val headerBlock = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("Content-Type: video/mp2t\r\n")
            append("Accept-Ranges: none\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("transferMode.dlna.org: Streaming\r\n")
            append("contentFeatures.dlna.org: $dlnaFeatures\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(headerBlock.toByteArray(StandardCharsets.ISO_8859_1))
        out.flush()
        if (out is SynchronizedLiveOutputStream) {
            out.markHeadersSent()
        }
    }

    private data class SelectedVariant(
        val videoPlaylistUrl: String,
        val externalAudioPlaylistUrl: String?,
    )

    private data class HlsStreamOutcome(
        val clientDisconnected: Boolean,
        val headersSent: Boolean,
        val streamedAnySegment: Boolean,
    )

    private fun streamHlsAsMpegTs(
        initialText: String,
        initialUrl: String,
        out: OutputStream,
        dlnaFeatures: String,
        normalizer: BestCineMpegTsTools.MpegTsNormalizer,
        alreadySentHeaders: Boolean,
        clientGen: Int? = null,
    ): HlsStreamOutcome {
        fun isStillActive(): Boolean = running && (clientGen == null || activeLiveClientGen.get() == clientGen)
        var videoMediaUrl = initialUrl
        var audioMediaUrl: String? = null
        var videoPlaylistText = initialText
        var headersSent = alreadySentHeaders
        var streamedAny = false

        if (videoPlaylistText.contains("#EXT-X-STREAM-INF")) {
            val selected = pickBestVariantWithAudio(videoPlaylistText, videoMediaUrl) ?: run {
                if (!headersSent) {
                    runCatching {
                        out.write("HTTP/1.1 502 Bad Gateway\r\nConnection: close\r\n\r\n".toByteArray(StandardCharsets.ISO_8859_1))
                        out.flush()
                    }
                }
                return HlsStreamOutcome(clientDisconnected = false, headersSent = headersSent, streamedAnySegment = false)
            }
            videoMediaUrl = selected.videoPlaylistUrl
            audioMediaUrl = selected.externalAudioPlaylistUrl
            videoPlaylistText = fetchTextWithRetry(videoMediaUrl, attempts = 3) ?: run {
                if (!headersSent) {
                    runCatching {
                        out.write("HTTP/1.1 502 Bad Gateway\r\nConnection: close\r\n\r\n".toByteArray(StandardCharsets.ISO_8859_1))
                        out.flush()
                    }
                }
                return HlsStreamOutcome(clientDisconnected = false, headersSent = headersSent, streamedAnySegment = false)
            }
        }

        if (headersSent) {
            normalizer.markDiscontinuity()
        }

        val sentKeys = LinkedHashSet<String>()
        val keyCache = HashMap<String, ByteArray>()
        var lastStreamedSeq = -1L
        var isFirstPoll = true
        var consecutiveEmptyPolls = 0
        var lastNewSegmentAtMs = System.currentTimeMillis()

        while (isStillActive()) {
            val pollStartMs = System.currentTimeMillis()
            val parsedVideo = parseHlsMediaPlaylist(videoPlaylistText, videoMediaUrl)
            val segments = parsedVideo.segments

            if (segments.isEmpty()) {
                consecutiveEmptyPolls += 1
                if (headersSent && !writeKeepaliveNullPacket(out)) {
                    return HlsStreamOutcome(true, headersSent, streamedAny)
                }
                if (consecutiveEmptyPolls >= 16) break
                if (!safeSleep(850L)) return HlsStreamOutcome(true, headersSent, streamedAny)
                val refreshed = refreshVideoAndAudioUrls(videoMediaUrl, audioMediaUrl, forceMaster = consecutiveEmptyPolls >= 3)
                if (refreshed != null) {
                    videoMediaUrl = refreshed.first
                    audioMediaUrl = refreshed.second
                    videoPlaylistText = refreshed.third
                }
                continue
            }
            consecutiveEmptyPolls = 0

            if (lastStreamedSeq >= 0L && !parsedVideo.isVod) {
                val firstSeq = segments.first().sequence
                val lastSeq = segments.last().sequence
                if (lastSeq < lastStreamedSeq - 30L || firstSeq > lastStreamedSeq + 60L) {
                    sentKeys.clear()
                    normalizer.markDiscontinuity()
                    isFirstPoll = true
                }
            }

            // Se houver playlist de áudio separado (Pluto TV), renova master caso o token do áudio expire
            var audioBySeq: Map<Long, HlsSegment> = emptyMap()
            val curAudioUrl = audioMediaUrl
            if (curAudioUrl != null) {
                var activeAudioUrl = curAudioUrl
                var aText = fetchTextWithRetry(activeAudioUrl, attempts = 2)
                if (aText == null) {
                    val refreshed = refreshVideoAndAudioUrls(videoMediaUrl, activeAudioUrl, forceMaster = true)
                    val newAudioUrl = refreshed?.second
                    if (refreshed != null && newAudioUrl != null) {
                        videoMediaUrl = refreshed.first
                        audioMediaUrl = newAudioUrl
                        activeAudioUrl = newAudioUrl
                        videoPlaylistText = refreshed.third
                        aText = fetchTextWithRetry(newAudioUrl, attempts = 2)
                    }
                }
                if (aText != null) {
                    val parsedAudio = parseHlsMediaPlaylist(aText, activeAudioUrl)
                    audioBySeq = parsedAudio.segments.associateBy { it.sequence }
                }
            }

            val toStream = if (isFirstPoll && !parsedVideo.isVod && segments.size > 3) {
                segments.dropLast(2).forEach { sentKeys.add(segmentDedupeKey(it)) }
                segments.takeLast(2)
            } else {
                segments.filter { segmentDedupeKey(it) !in sentKeys }
            }
            isFirstPoll = false

            if (toStream.isEmpty()) {
                if (headersSent && !writeKeepaliveNullPacket(out)) {
                    return HlsStreamOutcome(true, headersSent, streamedAny)
                }
            }

            var consecutiveSegFailures = 0
            for (seg in toStream) {
                if (!isStillActive()) return HlsStreamOutcome(true, headersSent, streamedAny)
                if (seg.precededByDiscontinuity) {
                    normalizer.markDiscontinuity()
                }

                val matchingAudioSeg = if (audioMediaUrl != null) {
                    audioBySeq[seg.sequence] ?: audioBySeq.values.firstOrNull()
                } else {
                    null
                }

                val streamed = if (matchingAudioSeg != null) {
                    streamMuxedDualSegment(
                        videoSeg = seg,
                        audioSeg = matchingAudioSeg,
                        keyCache = keyCache,
                        normalizer = normalizer,
                        out = out,
                        sendHeadersFirst = !headersSent,
                        dlnaFeatures = dlnaFeatures,
                    )
                } else {
                    streamSingleSegmentChunked(
                        seg = seg,
                        keyCache = keyCache,
                        normalizer = normalizer,
                        out = out,
                        sendHeadersFirst = !headersSent,
                        dlnaFeatures = dlnaFeatures,
                    )
                }

                if (streamed == SegmentStreamResult.CLIENT_DISCONNECTED) {
                    return HlsStreamOutcome(true, headersSent, streamedAny)
                }
                if (streamed == SegmentStreamResult.OK) {
                    headersSent = true
                    streamedAny = true
                    consecutiveSegFailures = 0
                    lastStreamedSeq = seg.sequence
                    lastNewSegmentAtMs = System.currentTimeMillis()
                    sentKeys.add(segmentDedupeKey(seg))
                    if (sentKeys.size > 2048) {
                        val it = sentKeys.iterator()
                        if (it.hasNext()) {
                            it.next()
                            it.remove()
                        }
                    }
                } else {
                    consecutiveSegFailures += 1
                    if (headersSent && !writeKeepaliveNullPacket(out)) {
                        return HlsStreamOutcome(true, headersSent, streamedAny)
                    }
                    if (consecutiveSegFailures >= 2) break
                }
            }

            if (parsedVideo.isVod && consecutiveSegFailures == 0) {
                return HlsStreamOutcome(clientDisconnected = true, headersSent = headersSent, streamedAnySegment = streamedAny)
            }

            if (consecutiveSegFailures == 0) {
                val targetPollMs = (parsedVideo.targetDurationSec.coerceIn(2, 12)) * 450L
                val elapsedMs = System.currentTimeMillis() - pollStartMs
                val waitMs = (targetPollMs - elapsedMs).coerceAtLeast(350L)
                if (!safeSleep(waitMs)) return HlsStreamOutcome(true, headersSent, streamedAny)
            }

            var refreshed: Triple<String, String?, String>? = null
            var pollTry = 0
            val staleTimeoutMs = maxOf(parsedVideo.targetDurationSec * 2_500L, 22_000L)
            val isStaleNoNewSegs = (System.currentTimeMillis() - lastNewSegmentAtMs) >= staleTimeoutMs
            val forceMasterNow = isStaleNoNewSegs || consecutiveSegFailures >= 2
            while (isStillActive() && pollTry < 20 && refreshed == null) {
                refreshed = refreshVideoAndAudioUrls(
                    currentVideoUrl = videoMediaUrl,
                    currentAudioUrl = audioMediaUrl,
                    forceMaster = forceMasterNow || pollTry >= 2,
                )
                if (refreshed == null) {
                    pollTry += 1
                    if (headersSent && !writeKeepaliveNullPacket(out)) {
                        return HlsStreamOutcome(true, headersSent, streamedAny)
                    }
                    if (!safeSleep(900L)) return HlsStreamOutcome(true, headersSent, streamedAny)
                }
            }
            if (refreshed == null) break
            videoMediaUrl = refreshed.first
            audioMediaUrl = refreshed.second
            videoPlaylistText = refreshed.third
            if (forceMasterNow) {
                lastNewSegmentAtMs = System.currentTimeMillis()
            }
        }
        return HlsStreamOutcome(clientDisconnected = false, headersSent = headersSent, streamedAnySegment = streamedAny)
    }

    private fun segmentDedupeKey(seg: HlsSegment): String =
        "${seg.sequence}|${seg.url.substringBefore('?')}"

    private fun safeSleep(ms: Long): Boolean {
        if (!running) return false
        return try {
            Thread.sleep(ms)
            running
        } catch (_: InterruptedException) {
            false
        }
    }

    private enum class SegmentStreamResult { OK, UPSTREAM_FAILED, CLIENT_DISCONNECTED }

    private fun streamMuxedDualSegment(
        videoSeg: HlsSegment,
        audioSeg: HlsSegment,
        keyCache: HashMap<String, ByteArray>,
        normalizer: BestCineMpegTsTools.MpegTsNormalizer,
        out: OutputStream,
        sendHeadersFirst: Boolean,
        dlnaFeatures: String,
    ): SegmentStreamResult {
        val videoFuture = executor.submit<ByteArray?> { fetchSegmentDecryptedBytes(videoSeg, keyCache) }
        val audioBytes = fetchSegmentDecryptedBytes(audioSeg, keyCache)
        val videoBytes = runCatching { videoFuture.get(15, TimeUnit.SECONDS) }.getOrNull()
            ?: return SegmentStreamResult.UPSTREAM_FAILED

        val combined = if (audioBytes != null && audioBytes.isNotEmpty()) {
            BestCineMpegTsTools.muxVideoAndAudioSegments(videoBytes, audioBytes)
        } else {
            videoBytes
        }

        return try {
            if (sendHeadersFirst) {
                writeLiveTsHeaders(out, dlnaFeatures)
            }
            var off = 0
            val step = 16 * 1024
            while (running && off < combined.size) {
                val len = minOf(step, combined.size - off)
                val slice = if (off == 0 && len == combined.size) combined else combined.copyOfRange(off, off + len)
                normalizer.normalizeChunk(slice, len) { bytes ->
                    out.write(bytes)
                    out.flush()
                }
                off += len
            }
            SegmentStreamResult.OK
        } catch (_: Throwable) {
            SegmentStreamResult.CLIENT_DISCONNECTED
        }
    }

    private fun fetchSegmentDecryptedBytes(
        seg: HlsSegment,
        keyCache: HashMap<String, ByteArray>,
    ): ByteArray? {
        val resp = openUpstreamWithRetry(seg.url, rangeHeader = null, maxAttempts = 2) ?: return null
        return resp.use { r ->
            val body = r.body
            if (!r.isSuccessful || body == null) return@use null
            val raw = body.bytes()
            if (seg.keyUri != null) {
                val keyBytes = keyCache.getOrPut(seg.keyUri) {
                    fetchBytes(seg.keyUri) ?: ByteArray(0)
                }
                if (keyBytes.size == 16) {
                    runCatching {
                        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
                        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), IvParameterSpec(seg.iv))
                        cipher.doFinal(raw)
                    }.getOrDefault(raw)
                } else {
                    raw
                }
            } else {
                raw
            }
        }
    }

    private fun streamSingleSegmentChunked(
        seg: HlsSegment,
        keyCache: HashMap<String, ByteArray>,
        normalizer: BestCineMpegTsTools.MpegTsNormalizer,
        out: OutputStream,
        sendHeadersFirst: Boolean,
        dlnaFeatures: String,
    ): SegmentStreamResult {
        val resp = openUpstreamWithRetry(seg.url, rangeHeader = null, maxAttempts = 2)
            ?: return SegmentStreamResult.UPSTREAM_FAILED

        return resp.use { r ->
            val body = r.body
            if (!r.isSuccessful || body == null) return@use SegmentStreamResult.UPSTREAM_FAILED

            val rawStream = if (seg.keyUri != null) {
                val keyBytes = keyCache.getOrPut(seg.keyUri) {
                    fetchBytes(seg.keyUri) ?: ByteArray(0)
                }
                if (keyBytes.size == 16) {
                    val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
                    cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), IvParameterSpec(seg.iv))
                    CipherInputStream(body.byteStream(), cipher)
                } else {
                    body.byteStream()
                }
            } else {
                body.byteStream()
            }

            var headerWritten = !sendHeadersFirst
            var segmentBytesDelivered = 0L
            val buf = ByteArray(16 * 1024)
            try {
                rawStream.use { inp ->
                    while (running) {
                        val read = inp.read(buf)
                        if (read <= 0) break
                        if (!headerWritten) {
                            writeLiveTsHeaders(out, dlnaFeatures)
                            headerWritten = true
                        }
                        try {
                            normalizer.normalizeChunk(buf, read) { bytes ->
                                out.write(bytes)
                                out.flush()
                            }
                            segmentBytesDelivered += read
                        } catch (_: Throwable) {
                            return@use SegmentStreamResult.CLIENT_DISCONNECTED
                        }
                    }
                }
                if (segmentBytesDelivered > 0L) SegmentStreamResult.OK else SegmentStreamResult.UPSTREAM_FAILED
            } catch (_: Throwable) {
                if (segmentBytesDelivered > 0L) {
                    normalizer.markDiscontinuity()
                    SegmentStreamResult.OK
                } else {
                    SegmentStreamResult.UPSTREAM_FAILED
                }
            }
        }
    }

    private fun refreshVideoAndAudioUrls(
        currentVideoUrl: String,
        currentAudioUrl: String?,
        forceMaster: Boolean = false,
    ): Triple<String, String?, String>? {
        if (!forceMaster) {
            fetchText(currentVideoUrl)?.let { text ->
                if (text.contains("#EXTM3U")) return Triple(currentVideoUrl, currentAudioUrl, text)
            }
        }
        // Se a sessão/token da variante expirou, fecha conexões antigas e re-resolve a master playlist a partir do defaultUrl!
        evictIdleUpstreamConnections()
        val resp = runCatching {
            openUpstream(defaultUrl, rangeHeader = null, forceCloseConnection = true)
        }.getOrNull() ?: return null
        return resp.use { r ->
            if (!r.isSuccessful) return@use null
            val resolvedUrl = r.request.url.toString()
            val text = r.body?.string() ?: return@use null
            if (!text.contains("#EXTM3U")) return@use null
            if (text.contains("#EXT-X-STREAM-INF")) {
                val selected = pickBestVariantWithAudio(text, resolvedUrl) ?: return@use null
                val variantText = fetchText(selected.videoPlaylistUrl) ?: return@use null
                Triple(selected.videoPlaylistUrl, selected.externalAudioPlaylistUrl, variantText)
            } else {
                Triple(resolvedUrl, null, text)
            }
        }
    }

    private fun openUpstreamWithRetry(
        url: String,
        rangeHeader: String?,
        maxAttempts: Int,
        forceCloseConnection: Boolean = false,
        onCallCreated: ((Call) -> Unit)? = null,
    ): Response? {
        var attempt = 0
        while (running && attempt < maxAttempts) {
            attempt += 1
            if (attempt > 1) {
                evictIdleUpstreamConnections()
            }
            val resp = runCatching {
                openUpstream(
                    url = url,
                    rangeHeader = rangeHeader,
                    forceCloseConnection = forceCloseConnection,
                    onCallCreated = onCallCreated,
                )
            }.getOrElse { ex ->
                lastDiagnostic = "Origem erro (tentativa $attempt): ${ex.message}"
                null
            }
            if (resp != null) {
                if (resp.isSuccessful) return resp
                val code = resp.code
                lastDiagnostic = "Origem HTTP $code (tentativa $attempt)"
                if (attempt >= maxAttempts) return resp
                resp.close()
            }
            if (attempt < maxAttempts && !safeSleep(450L * attempt)) {
                return null
            }
        }
        return null
    }

    private fun openUpstream(
        url: String,
        rangeHeader: String?,
        forceCloseConnection: Boolean = false,
        onCallCreated: ((Call) -> Unit)? = null,
    ): Response {
        val builder = Request.Builder().url(url).get()
        defaultHeaders.forEach { (k, v) ->
            if (!k.equals("host", ignoreCase = true) && !k.equals("range", ignoreCase = true)) {
                builder.header(k, v)
            }
        }
        if (!rangeHeader.isNullOrBlank()) {
            builder.header("Range", rangeHeader)
        }
        if (forceCloseConnection) {
            builder.header("Connection", "close")
        }
        if (defaultHeaders.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
            builder.header("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36")
        }
        val call = httpClient.newCall(builder.build())
        onCallCreated?.invoke(call)
        return call.execute()
    }

    private fun fetchTextWithRetry(url: String, attempts: Int): String? {
        repeat(attempts) { idx ->
            fetchText(url)?.let { return it }
            if (idx + 1 < attempts && !safeSleep(350L)) return null
        }
        return null
    }

    private fun fetchText(url: String): String? = runCatching {
        openUpstream(url, null).use { resp ->
            if (!resp.isSuccessful) return@runCatching null
            resp.body?.string()
        }
    }.getOrNull()

    private fun fetchBytes(url: String): ByteArray? = runCatching {
        openUpstream(url, null).use { resp ->
            if (!resp.isSuccessful) return@runCatching null
            resp.body?.bytes()
        }
    }.getOrNull()

    private fun normalizeVideoMime(raw: String?, fallback: String): String {
        val clean = raw?.substringBefore(';')?.trim()?.lowercase().orEmpty()
        return when {
            clean.startsWith("video/") -> clean
            else -> fallback
        }
    }

    private fun parseTotalSizeFromRange(contentRange: String?): Long? {
        if (contentRange.isNullOrBlank()) return null
        val slash = contentRange.substringAfter('/', "").trim()
        return slash.toLongOrNull()
    }

    private fun parseContentRangeBounds(contentRange: String?): Pair<Long, Long>? {
        if (contentRange.isNullOrBlank()) return null
        val match = Regex("""bytes\s+(\d+)-(\d+)/(\d+|\*)""", RegexOption.IGNORE_CASE).find(contentRange) ?: return null
        val s = match.groupValues[1].toLongOrNull() ?: return null
        val e = match.groupValues[2].toLongOrNull() ?: return null
        return s to e
    }

    private fun parseRequestRangeBounds(rangeHeader: String?): Pair<Long, Long>? {
        if (rangeHeader.isNullOrBlank()) return null
        val match = Regex("""bytes=(\d+)-(\d*)""", RegexOption.IGNORE_CASE).find(rangeHeader) ?: return null
        val s = match.groupValues[1].toLongOrNull() ?: return null
        val e = match.groupValues[2].toLongOrNull() ?: -1L
        return s to e
    }

    private data class HlsSegment(
        val url: String,
        val sequence: Long,
        val keyUri: String?,
        val iv: ByteArray,
        val precededByDiscontinuity: Boolean,
    )

    private data class HlsPlaylist(
        val segments: List<HlsSegment>,
        val targetDurationSec: Int,
        val isVod: Boolean,
    )

    /**
     * Escolhe a melhor variante da master playlist:
     * 1) Se existir variante MUXED (áudio+vídeo juntos), prefere a de melhor qualidade (720p/1080p);
     * 2) Se TODAS tiverem áudio separado (`#EXT-X-MEDIA:TYPE=AUDIO,URI="..."`, como Pluto TV),
     *    escolhe uma variante limpa (até ~3.5 Mbps para Wi-Fi móvel suave) + a URL de áudio PT/DEFAULT!
     */
    private fun pickBestVariantWithAudio(masterText: String, baseUrl: String): SelectedVariant? {
        val base = URL(baseUrl)
        val lines = masterText.lines().map { it.trim() }.filter { it.isNotEmpty() }

        // Mapeia GROUP-ID -> melhor URL de áudio externa (prioriza Português / DEFAULT=YES)
        val audioGroupBest = HashMap<String, Pair<Int, String>>()
        for (line in lines) {
            if (line.startsWith("#EXT-X-MEDIA:") &&
                line.contains("TYPE=AUDIO", ignoreCase = true) &&
                line.contains("URI=\"", ignoreCase = true)
            ) {
                val groupId = Regex("""GROUP-ID="([^"]+)"""").find(line)?.groupValues?.getOrNull(1) ?: continue
                val uriRel = Regex("""URI="([^"]+)"""").find(line)?.groupValues?.getOrNull(1) ?: continue
                val resolved = runCatching { URL(base, uriRel).toString() }.getOrNull() ?: continue
                var score = 0
                if (line.contains("LANGUAGE=\"pt", ignoreCase = true) || line.contains("LANGUAGE=\"por", ignoreCase = true)) score += 20
                if (line.contains("DEFAULT=YES", ignoreCase = true)) score += 10
                if (line.contains("AUTOSELECT=YES", ignoreCase = true)) score += 5
                val prev = audioGroupBest[groupId]
                if (prev == null || score > prev.first) {
                    audioGroupBest[groupId] = score to resolved
                }
            }
        }

        var bestMuxed: Pair<Long, String>? = null
        var bestSplitUnderCap: Pair<Long, SelectedVariant>? = null
        var bestSplitAny: Pair<Long, SelectedVariant>? = null

        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            if (line.startsWith("#EXT-X-STREAM-INF")) {
                val bw = Regex("""BANDWIDTH=(\d+)""").find(line)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
                val audioGroup = Regex("""AUDIO="([^"]+)"""").find(line)?.groupValues?.getOrNull(1)
                val externalAudioUrl = audioGroup?.let { audioGroupBest[it]?.second }
                val nextUri = lines.drop(i + 1).firstOrNull { !it.startsWith("#") }
                val resolved = nextUri?.let { runCatching { URL(base, it).toString() }.getOrNull() }
                if (resolved != null) {
                    if (externalAudioUrl == null) {
                        if (bestMuxed == null || bw >= bestMuxed.first) {
                            bestMuxed = bw to resolved
                        }
                    } else {
                        val candidate = SelectedVariant(resolved, externalAudioUrl)
                        if (bestSplitAny == null || bw >= bestSplitAny.first) {
                            bestSplitAny = bw to candidate
                        }
                        // Em áudio separado no celular, prefere qualidade até 3.8 Mbps (720p/1080p leve) para mux rápido
                        if (bw in 500_000L..3_800_000L && (bestSplitUnderCap == null || bw >= bestSplitUnderCap.first)) {
                            bestSplitUnderCap = bw to candidate
                        }
                    }
                }
            }
            i += 1
        }

        return bestMuxed?.let { SelectedVariant(it.second, null) }
            ?: bestSplitUnderCap?.second
            ?: bestSplitAny?.second
    }

    private fun parseHlsMediaPlaylist(text: String, baseUrl: String): HlsPlaylist {
        val base = URL(baseUrl)
        val segments = mutableListOf<HlsSegment>()
        var targetDuration = 4
        var mediaSeq = 0L
        var isVod = false
        var currentKeyUri: String? = null
        var currentKeyIv: ByteArray? = null
        var nextDiscontinuity = false

        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            when {
                line.startsWith("#EXT-X-TARGETDURATION:") -> {
                    targetDuration = line.substringAfter(':').trim().toDoubleOrNull()?.toInt() ?: 4
                }
                line.startsWith("#EXT-X-MEDIA-SEQUENCE:") -> {
                    mediaSeq = line.substringAfter(':').trim().toLongOrNull() ?: 0L
                }
                line.startsWith("#EXT-X-DISCONTINUITY") && !line.startsWith("#EXT-X-DISCONTINUITY-SEQUENCE") -> {
                    nextDiscontinuity = true
                }
                line.startsWith("#EXT-X-ENDLIST") -> {
                    isVod = true
                }
                line.startsWith("#EXT-X-KEY:") -> {
                    if (line.contains("METHOD=AES-128", ignoreCase = true)) {
                        val uriRel = Regex("""URI="([^"]+)"""").find(line)?.groupValues?.getOrNull(1)
                        currentKeyUri = uriRel?.let { runCatching { URL(base, it).toString() }.getOrNull() }
                        val ivHex = Regex("""IV=0x([0-9A-Fa-f]+)""").find(line)?.groupValues?.getOrNull(1)
                        currentKeyIv = ivHex?.let(::hexToIv16)
                    } else if (line.contains("METHOD=NONE", ignoreCase = true)) {
                        currentKeyUri = null
                        currentKeyIv = null
                    }
                }
                !line.startsWith("#") -> {
                    val segUrl = runCatching { URL(base, line).toString() }.getOrNull() ?: continue
                    val seq = mediaSeq + segments.size
                    val iv = currentKeyIv ?: sequenceToIv16(seq)
                    segments.add(
                        HlsSegment(
                            url = segUrl,
                            sequence = seq,
                            keyUri = currentKeyUri,
                            iv = iv,
                            precededByDiscontinuity = nextDiscontinuity,
                        ),
                    )
                    nextDiscontinuity = false
                }
            }
        }
        return HlsPlaylist(segments, targetDuration, isVod)
    }

    private fun hexToIv16(hex: String): ByteArray {
        val padded = hex.takeLast(32).padStart(32, '0')
        return ByteArray(16) { idx ->
            padded.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
        }
    }

    private fun sequenceToIv16(seq: Long): ByteArray {
        val out = ByteArray(16)
        for (i in 0 until 8) {
            out[15 - i] = ((seq ushr (i * 8)) and 0xFF).toByte()
        }
        return out
    }
}
