package com.nuvio.app.bestcine.cast

import co.touchlab.kermit.Logger
import com.nuvio.app.bestcine.bestCineCurrentTimeMillis
import com.nuvio.app.core.network.createApiHttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Controlador universal de transmissão DLNA / UPnP do BestCine.
 * Funciona para Filmes, Séries e TV Ao Vivo em Smart TVs (Samsung antigas e novas,
 * LG, Sony, Philips, TCL, consoles e TV Boxes) na mesma rede Wi-Fi, com proxy HTTP local
 * com DoH (DNS-over-HTTPS) que resolve bloqueios de operadora, TLS antigo e HLS -> MPEG-TS.
 */
object BestCineCastController {
    private val log = Logger.withTag("BestCineCast")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val httpClient by lazy { createApiHttpClient() }

    private val _state = MutableStateFlow(BestCineCastState())
    val state: StateFlow<BestCineCastState> = _state.asStateFlow()

    private var activePlayerOverlayCount = 0
    private val _isPlayerCastOverlayVisible = MutableStateFlow(false)
    val isPlayerCastOverlayVisible: StateFlow<Boolean> = _isPlayerCastOverlayVisible.asStateFlow()

    private var activeCastDialogCount = 0
    private val _isCastDialogOpen = MutableStateFlow(false)
    val isCastDialogOpen: StateFlow<Boolean> = _isCastDialogOpen.asStateFlow()

    internal fun registerPlayerCastOverlay() {
        activePlayerOverlayCount += 1
        _isPlayerCastOverlayVisible.value = activePlayerOverlayCount > 0
    }

    internal fun unregisterPlayerCastOverlay() {
        activePlayerOverlayCount = (activePlayerOverlayCount - 1).coerceAtLeast(0)
        _isPlayerCastOverlayVisible.value = activePlayerOverlayCount > 0
    }

    internal fun registerCastDialogOpen() {
        activeCastDialogCount += 1
        _isCastDialogOpen.value = activeCastDialogCount > 0
    }

    internal fun unregisterCastDialogOpen() {
        activeCastDialogCount = (activeCastDialogCount - 1).coerceAtLeast(0)
        _isCastDialogOpen.value = activeCastDialogCount > 0
    }

    private var scanJob: Job? = null
    private var positionPollJob: Job? = null
    private var lastKnownPositionSec: Int = 0
    private var lastSeekTimestampMs: Long = 0L
    private val rememberedLocations = linkedSetOf<String>()

    private data class TvPositionInfo(
        val positionSec: Int,
        val durationSec: Int,
    )

    private data class SoapResult(
        val ok: Boolean,
        val statusCode: Int = 0,
        val upnpErrorCode: String? = null,
        val upnpErrorDesc: String? = null,
        val exceptionMessage: String? = null,
    ) {
        fun diagnosticSummary(): String {
            val parts = mutableListOf<String>()
            if (statusCode > 0) parts.add("HTTP $statusCode")
            if (!upnpErrorCode.isNullOrBlank()) {
                val desc = upnpErrorDesc?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                parts.add("UPnP $upnpErrorCode$desc")
            } else if (!exceptionMessage.isNullOrBlank()) {
                parts.add(exceptionMessage)
            }
            return parts.joinToString(" • ")
        }
    }

    val supportsSystemScreenCastShortcut: Boolean
        get() = BestCineCastPlatform.supportsSystemScreenCastShortcut

    val isBatteryOptimizationRestricting: Boolean
        get() = BestCineCastPlatform.isBatteryOptimizationRestricting

    internal var pendingCastTitle: String? = null
        private set
    internal var pendingCastDeviceName: String? = null
        private set

    fun openSystemScreenCastSettings(): Boolean =
        BestCineCastPlatform.openSystemScreenCastSettings()

    fun openBatteryOptimizationSettings(): Boolean =
        BestCineCastPlatform.openBatteryOptimizationSettings()

    fun clearError() {
        _state.update { it.copy(errorMessage = null) }
    }

    fun startDiscovery() {
        scanJob?.cancel()
        _state.update { it.copy(isScanning = true, errorMessage = null) }
        scanJob = scope.launch {
            runCatching {
                var resolved = runDiscoveryPass(timeoutMs = 2800L)
                // No iOS, a 1a varredura apos atualizar/instalar pode coincidir com o popup
                // de permissao "Rede Local": fazemos 1 nova tentativa rapida antes de desistir.
                if (resolved.isEmpty()) {
                    delay(750L)
                    resolved = runDiscoveryPass(timeoutMs = 2200L)
                }

                resolved.forEach { rememberedLocations.add(it.locationUrl) }

                _state.update { current ->
                    current.copy(
                        isScanning = false,
                        devices = resolved,
                        statusMessage = if (resolved.isEmpty()) {
                            "Nenhuma Smart TV DLNA encontrada neste Wi-Fi."
                        } else {
                            null
                        },
                    )
                }
            }.onFailure { error ->
                log.w(error) { "Falha na descoberta DLNA" }
                _state.update {
                    it.copy(
                        isScanning = false,
                        errorMessage = "Não foi possível procurar dispositivos na rede Wi-Fi.",
                    )
                }
            }
        }
    }

    fun discoverManualHost(rawIp: String) {
        val cleanIp = rawIp.trim()
        if (!BestCineCastDiscoveryHelpers.isValidIpv4Address(cleanIp)) {
            _state.update {
                it.copy(errorMessage = "Informe um endereço IP válido (ex.: 192.168.1.50).")
            }
            return
        }
        scanJob?.cancel()
        _state.update {
            it.copy(
                isScanning = true,
                errorMessage = null,
                statusMessage = "Procurando TV em $cleanIp...",
            )
        }
        scanJob = scope.launch {
            runCatching {
                val locations = BestCineCastPlatform.probeHostLocations(cleanIp, timeoutMs = 1800L)
                val found = resolveLocationCandidates(locations)
                found.forEach { rememberedLocations.add(it.locationUrl) }
                _state.update { current ->
                    val merged = (current.devices + found)
                        .distinctBy { it.avTransportControlUrl }
                        .distinctBy { it.id }
                        .sortedBy { it.friendlyName.lowercase() }
                    current.copy(
                        isScanning = false,
                        devices = merged,
                        statusMessage = if (found.isEmpty()) null else "TV localizada em $cleanIp",
                        errorMessage = if (found.isEmpty()) {
                            "Nenhuma Smart TV DLNA respondeu em $cleanIp. Confirme se a TV está ligada no mesmo Wi-Fi."
                        } else {
                            null
                        },
                    )
                }
            }.onFailure { error ->
                log.w(error) { "Falha ao consultar IP manual $cleanIp" }
                _state.update {
                    it.copy(
                        isScanning = false,
                        errorMessage = "Não foi possível conectar ao IP $cleanIp.",
                    )
                }
            }
        }
    }

    private suspend fun runDiscoveryPass(timeoutMs: Long): List<BestCineCastDevice> {
        val discovered = BestCineCastPlatform.discoverSsdpLocations(timeoutMs = timeoutMs)
        val combined = (rememberedLocations.toList() + discovered).distinct()
        return resolveLocationCandidates(combined)
    }

    private suspend fun resolveLocationCandidates(locations: List<String>): List<BestCineCastDevice> =
        kotlinx.coroutines.coroutineScope {
            locations.distinct().map { locationUrl ->
                async { fetchDeviceDescription(locationUrl) }
            }.awaitAll()
                .filterNotNull()
                .distinctBy { it.avTransportControlUrl }
                .distinctBy { it.id }
                .sortedBy { it.friendlyName.lowercase() }
        }

    fun castMedia(device: BestCineCastDevice, media: BestCineCastMedia) {
        scope.launch {
            _state.update {
                it.copy(
                    isConnecting = true,
                    errorMessage = null,
                    statusMessage = "Conectando a ${device.friendlyName}...",
                )
            }

            runCatching {
                val dlnaMimeType = inferDlnaMimeType(media.url, media.contentType, media.isLive)
                val isHlsOrLive = media.isLive ||
                    media.url.substringBefore('?').lowercase().endsWith(".m3u8") ||
                    media.contentType.contains("mpegurl", ignoreCase = true)

                // Em TV Ao Vivo, aguarda o player local (ExoPlayer/mpv) fechar a conexão IPTV
                // antes da TV conectar, evitando conflito de 2 conexões simultâneas ("Arquivo não suportado").
                if (isHlsOrLive) {
                    delay(700L)
                }

                // Sempre tenta proxy local primeiro (resolve DoH, TLS 1.3 para TVs antigas, headers e HLS->TS)
                pendingCastTitle = media.title.ifBlank { "BestCine" }
                pendingCastDeviceName = device.friendlyName
                val proxiedUrl = BestCineCastPlatform.startLocalStreamProxy(
                    sourceUrl = media.url,
                    headers = media.headers,
                    contentType = dlnaMimeType,
                    isLive = isHlsOrLive,
                    targetHostIp = device.hostIp.ifBlank { null },
                )
                val usingProxy = !proxiedUrl.isNullOrBlank()
                var playbackUrl = proxiedUrl ?: media.url

                log.i {
                    "DLNA cast -> device=${device.friendlyName} (${device.hostIp}) " +
                        "mime=$dlnaMimeType live=$isHlsOrLive proxy=$usingProxy url=$playbackUrl"
                }

                // 1. Limpa reprodução anterior na TV (ignora erro se já estiver parada)
                runCatching {
                    sendAvTransportAction(
                        controlUrl = device.avTransportControlUrl,
                        action = "Stop",
                        bodyXml = "<InstanceID>0</InstanceID>",
                    )
                }

                // 2. Define URI + metadados DIDL-Lite com fallback automático.
                //    Se o proxy entregou `/live.m3u8` (HLS nativo com suporte a áudio separado tipo Pluto TV)
                //    e uma TV muito antiga recusar `.m3u8`, cai automaticamente para `/live.ts` no mesmo proxy!
                var setUriResult = trySetAvTransportUri(
                    controlUrl = device.avTransportControlUrl,
                    title = media.title,
                    uri = playbackUrl,
                    mimeType = dlnaMimeType,
                    isLive = isHlsOrLive,
                )

                if (!setUriResult.ok && usingProxy && playbackUrl.endsWith("/live.m3u8", ignoreCase = true)) {
                    val tsFallbackUrl = playbackUrl.replace("/live.m3u8", "/live.ts", ignoreCase = true)
                    log.w { "TV recusou /live.m3u8 (${setUriResult.diagnosticSummary()}); tentando fallback /live.ts..." }
                    val tsResult = trySetAvTransportUri(
                        controlUrl = device.avTransportControlUrl,
                        title = media.title,
                        uri = tsFallbackUrl,
                        mimeType = "video/mp2t",
                        isLive = true,
                    )
                    if (tsResult.ok) {
                        playbackUrl = tsFallbackUrl
                        setUriResult = tsResult
                    }
                }

                // Se usou proxy e a TV sequer alcançou o proxy (ex.: Firewall do Windows bloqueando),
                // tenta enviar o link direto como plano B antes de falhar!
                var proxyBlockedByFirewall = usingProxy && !BestCineCastPlatform.hasLocalProxyReceivedRequest()
                if (!setUriResult.ok && proxyBlockedByFirewall && !isHlsOrLive && media.headers.isEmpty()) {
                    log.w { "Proxy local não recebeu conexão da TV (possível Firewall); tentando link direto..." }
                    val directResult = trySetAvTransportUri(
                        controlUrl = device.avTransportControlUrl,
                        title = media.title,
                        uri = media.url,
                        mimeType = dlnaMimeType,
                        isLive = false,
                    )
                    if (directResult.ok) {
                        BestCineCastPlatform.stopLocalStreamProxy()
                        setUriResult = directResult
                        proxyBlockedByFirewall = false
                    }
                }

                if (!setUriResult.ok) {
                    val diag = setUriResult.diagnosticSummary()
                    val proxyDiag = BestCineCastPlatform.lastLocalProxyDiagnostic()
                    val extra = when {
                        proxyBlockedByFirewall ->
                            " A TV não conseguiu acessar o proxy local ($playbackUrl). Libere o BestCine no Firewall do Windows (Rede Privada)."
                        !proxyDiag.isNullOrBlank() ->
                            " Detalhe do proxy: $proxyDiag."
                        else -> ""
                    }
                    error(
                        "A TV recusou receber o vídeo" +
                            (if (diag.isNotBlank()) " ($diag)" else "") +
                            ".$extra",
                    )
                }

                // 3. Pequena pausa para TVs Samsung mais antigas prepararem o transporte antes do Play
                delay(300L)
                var playResult = sendAvTransportAction(
                    controlUrl = device.avTransportControlUrl,
                    action = "Play",
                    bodyXml = "<InstanceID>0</InstanceID><Speed>1</Speed>",
                )
                if (!playResult.ok) {
                    delay(600L)
                    playResult = sendAvTransportAction(
                        controlUrl = device.avTransportControlUrl,
                        action = "Play",
                        bodyXml = "<InstanceID>0</InstanceID><Speed>1</Speed>",
                    )
                }
                if (!playResult.ok && usingProxy && playbackUrl.endsWith("/live.m3u8", ignoreCase = true)) {
                    val tsFallbackUrl = playbackUrl.replace("/live.m3u8", "/live.ts", ignoreCase = true)
                    log.w { "Play falhou em /live.m3u8; tentando fallback automático para /live.ts..." }
                    val tsSet = trySetAvTransportUri(
                        controlUrl = device.avTransportControlUrl,
                        title = media.title,
                        uri = tsFallbackUrl,
                        mimeType = "video/mp2t",
                        isLive = true,
                    )
                    if (tsSet.ok) {
                        delay(300L)
                        val tsPlay = sendAvTransportAction(
                            controlUrl = device.avTransportControlUrl,
                            action = "Play",
                            bodyXml = "<InstanceID>0</InstanceID><Speed>1</Speed>",
                        )
                        if (tsPlay.ok) {
                            playbackUrl = tsFallbackUrl
                            playResult = tsPlay
                        }
                    }
                }
                if (!playResult.ok) {
                    val diag = playResult.diagnosticSummary()
                    val proxyDiag = BestCineCastPlatform.lastLocalProxyDiagnostic()
                    val extra = when {
                        usingProxy && !BestCineCastPlatform.hasLocalProxyReceivedRequest() ->
                            " A TV não conseguiu alcançar o proxy local deste PC ($playbackUrl) — libere o BestCine no Firewall do Windows (Rede Privada)."
                        !proxyDiag.isNullOrBlank() ->
                            " Detalhe do proxy: $proxyDiag."
                        else -> ""
                    }
                    error(
                        "A TV recebeu o link, mas não conseguiu iniciar a reprodução" +
                            (if (diag.isNotBlank()) " ($diag)" else "") +
                            ".$extra",
                    )
                }

                lastKnownPositionSec = (media.startPositionMs / 1000L).toInt().coerceAtLeast(0)
                val initialDurationSec = (media.durationMs / 1000L).toInt().coerceAtLeast(0)
                if (!media.isLive && lastKnownPositionSec >= 5) {
                    delay(1200L)
                    runCatching {
                        sendAvTransportAction(
                            controlUrl = device.avTransportControlUrl,
                            action = "Seek",
                            bodyXml = """
                                <InstanceID>0</InstanceID>
                                <Unit>REL_TIME</Unit>
                                <Target>${formatDlnaTime(lastKnownPositionSec)}</Target>
                            """.trimIndent(),
                        )
                    }
                }

                val currentVol = device.renderingControlUrl?.let { fetchCurrentVolume(it) } ?: 50
                val initialTvPos = if (!media.isLive) {
                    fetchPositionInfo(device.avTransportControlUrl)
                } else null
                val resolvedDurationSec = initialTvPos?.durationSec?.takeIf { it > 0 } ?: initialDurationSec
                val resolvedPositionSec = initialTvPos?.positionSec?.takeIf { it > 0 } ?: lastKnownPositionSec
                _state.update {
                    it.copy(
                        activeDevice = device,
                        activeMedia = media,
                        isConnecting = false,
                        isPlayingOnTv = true,
                        volumePercent = currentVol,
                        positionSec = resolvedPositionSec,
                        durationSec = resolvedDurationSec,
                        statusMessage = "Transmitindo para ${device.friendlyName}",
                        errorMessage = null,
                    )
                }
                if (!media.isLive) {
                    startPositionPolling(device, initialDurationSec)
                } else {
                    positionPollJob?.cancel()
                    positionPollJob = null
                }
            }.onFailure { error ->
                log.w(error) { "Erro ao transmitir para ${device.friendlyName}" }
                positionPollJob?.cancel()
                positionPollJob = null
                BestCineCastPlatform.stopLocalStreamProxy()
                _state.update {
                    it.copy(
                        isConnecting = false,
                        activeDevice = null,
                        activeMedia = null,
                        isPlayingOnTv = false,
                        positionSec = 0,
                        durationSec = 0,
                        statusMessage = null,
                        errorMessage = error.message ?: "Não foi possível iniciar a transmissão na TV.",
                    )
                }
            }
        }
    }

    private suspend fun trySetAvTransportUri(
        controlUrl: String,
        title: String,
        uri: String,
        mimeType: String,
        isLive: Boolean,
    ): SoapResult {
        val isM3u8 = uri.substringBefore('?').lowercase().endsWith(".m3u8")
        val metadataCandidates = buildList {
            if (isM3u8) {
                add(buildDidlLiteMetadata(title, uri, "application/x-mpegURL", isLive))
                add(buildDidlLiteMetadata(title, uri, "application/vnd.apple.mpegurl", isLive))
                add(buildDidlLiteMetadata(title, uri, "video/mp2t", isLive))
                add("")
            } else {
                add(buildDidlLiteMetadata(title, uri, mimeType, isLive))
                if (mimeType != "video/mp4") {
                    add(buildDidlLiteMetadata(title, uri, "video/mp4", isLive))
                }
                add("") // Fallback sem DIDL-Lite (aceito por vários modelos Samsung/LG antigos)
            }
        }
        var lastResult = SoapResult(ok = false)
        for (didl in metadataCandidates) {
            lastResult = sendAvTransportAction(
                controlUrl = controlUrl,
                action = "SetAVTransportURI",
                bodyXml = """
                    <InstanceID>0</InstanceID>
                    <CurrentURI>${escapeXml(uri)}</CurrentURI>
                    <CurrentURIMetaData>${escapeXml(didl)}</CurrentURIMetaData>
                """.trimIndent(),
            )
            if (lastResult.ok) return lastResult
            log.w { "SetAVTransportURI falhou (${lastResult.diagnosticSummary()}); tentando próximo perfil de metadados..." }
        }
        return lastResult
    }

    fun togglePlayPause() {
        val current = _state.value
        val device = current.activeDevice ?: return
        val nextPlaying = !current.isPlayingOnTv
        scope.launch {
            val action = if (nextPlaying) "Play" else "Pause"
            val body = if (nextPlaying) {
                "<InstanceID>0</InstanceID><Speed>1</Speed>"
            } else {
                "<InstanceID>0</InstanceID>"
            }
            val result = sendAvTransportAction(device.avTransportControlUrl, action, body)
            if (result.ok) {
                _state.update {
                    it.copy(
                        isPlayingOnTv = nextPlaying,
                        statusMessage = if (nextPlaying) {
                            "Transmitindo para ${device.friendlyName}"
                        } else {
                            "Pausado em ${device.friendlyName}"
                        },
                    )
                }
            }
        }
    }

    fun seekToSeconds(targetSec: Int) {
        val current = _state.value
        val device = current.activeDevice ?: return
        if (current.activeMedia?.isLive == true) return
        val maxDur = current.durationSec
        val clamped = if (maxDur > 0) targetSec.coerceIn(0, maxDur) else targetSec.coerceAtLeast(0)
        lastKnownPositionSec = clamped
        lastSeekTimestampMs = bestCineCurrentTimeMillis()
        _state.update { it.copy(positionSec = clamped) }
        scope.launch {
            val result = sendAvTransportAction(
                controlUrl = device.avTransportControlUrl,
                action = "Seek",
                bodyXml = """
                    <InstanceID>0</InstanceID>
                    <Unit>REL_TIME</Unit>
                    <Target>${formatDlnaTime(clamped)}</Target>
                """.trimIndent(),
            )
            if (result.ok) {
                lastKnownPositionSec = clamped
            } else {
                // Se a TV recusar o seek, ressincroniza com a posição real sem derrubar a reprodução
                val tvInfo = fetchPositionInfo(device.avTransportControlUrl)
                if (tvInfo != null) {
                    lastKnownPositionSec = tvInfo.positionSec
                    _state.update {
                        it.copy(
                            positionSec = tvInfo.positionSec,
                            durationSec = if (tvInfo.durationSec > 0) tvInfo.durationSec else it.durationSec,
                        )
                    }
                }
            }
        }
    }

    fun seekBySeconds(deltaSec: Int) {
        val current = _state.value
        val device = current.activeDevice ?: return
        if (current.activeMedia?.isLive == true) return
        scope.launch {
            val tvPos = fetchPositionInfo(device.avTransportControlUrl)?.positionSec ?: current.positionSec.takeIf { it > 0 } ?: lastKnownPositionSec
            val targetSec = (tvPos + deltaSec).coerceAtLeast(0)
            seekToSeconds(targetSec)
        }
    }

    private fun startPositionPolling(device: BestCineCastDevice, fallbackDurationSec: Int) {
        positionPollJob?.cancel()
        positionPollJob = scope.launch {
            while (true) {
                delay(1500L)
                val cur = _state.value
                if (cur.activeDevice?.id != device.id || cur.activeMedia?.isLive == true) break
                val info = fetchPositionInfo(device.avTransportControlUrl) ?: continue
                // Evita "pulo pra trás" durante ~2s logo após o usuário soltar o slider
                if (bestCineCurrentTimeMillis() - lastSeekTimestampMs < 2000L) continue
                val bestDuration = when {
                    info.durationSec > 0 -> info.durationSec
                    cur.durationSec > 0 -> cur.durationSec
                    else -> fallbackDurationSec
                }
                val clampedPos = if (bestDuration > 0) info.positionSec.coerceIn(0, bestDuration) else info.positionSec.coerceAtLeast(0)
                lastKnownPositionSec = clampedPos
                _state.update {
                    if (it.activeDevice?.id != device.id) it
                    else it.copy(
                        positionSec = clampedPos,
                        durationSec = bestDuration,
                    )
                }
            }
        }
    }

    fun adjustVolume(deltaPercent: Int) {
        val current = _state.value
        val device = current.activeDevice ?: return
        val rcUrl = device.renderingControlUrl ?: return
        val nextVol = (current.volumePercent + deltaPercent).coerceIn(0, 100)
        scope.launch {
            val result = sendSoapAction(
                controlUrl = rcUrl,
                serviceType = RENDERING_CONTROL_SERVICE,
                action = "SetVolume",
                bodyXml = """
                    <InstanceID>0</InstanceID>
                    <Channel>Master</Channel>
                    <DesiredVolume>$nextVol</DesiredVolume>
                """.trimIndent(),
            )
            if (result.ok) {
                _state.update { it.copy(volumePercent = nextVol) }
            }
        }
    }

    fun stopCasting() {
        val device = _state.value.activeDevice
        positionPollJob?.cancel()
        positionPollJob = null
        scope.launch {
            if (device != null) {
                runCatching {
                    sendAvTransportAction(
                        controlUrl = device.avTransportControlUrl,
                        action = "Stop",
                        bodyXml = "<InstanceID>0</InstanceID>",
                    )
                }
            }
            BestCineCastPlatform.stopLocalStreamProxy()
            lastKnownPositionSec = 0
            lastSeekTimestampMs = 0L
            _state.update {
                it.copy(
                    activeDevice = null,
                    activeMedia = null,
                    isConnecting = false,
                    isPlayingOnTv = false,
                    positionSec = 0,
                    durationSec = 0,
                    statusMessage = null,
                    errorMessage = null,
                )
            }
        }
    }

    private suspend fun fetchDeviceDescription(locationUrl: String): BestCineCastDevice? =
        withTimeoutOrNull(3_000L) {
            runCatching {
                var currentUrl = locationUrl
                repeat(3) {
                    val response = httpClient.get(currentUrl)
                    val code = response.status.value
                    if (code in setOf(301, 302, 303, 307, 308)) {
                        val next = response.headers["Location"]?.trim()
                        val resolvedNext = next?.let { resolveRelativeUrl(currentUrl, it) }
                        if (resolvedNext != null && resolvedNext != currentUrl) {
                            currentUrl = resolvedNext
                            return@repeat
                        }
                        return@runCatching null
                    }
                    if (!response.status.isSuccess()) return@runCatching null
                    val xml = response.bodyAsText()
                    return@runCatching BestCineCastDiscoveryHelpers.parseDeviceDescriptionXml(currentUrl, xml)
                }
                null
            }.getOrNull()
        }

    private suspend fun sendAvTransportAction(
        controlUrl: String,
        action: String,
        bodyXml: String,
    ): SoapResult = sendSoapAction(
        controlUrl = controlUrl,
        serviceType = AV_TRANSPORT_SERVICE,
        action = action,
        bodyXml = bodyXml,
    )

    private suspend fun sendSoapAction(
        controlUrl: String,
        serviceType: String,
        action: String,
        bodyXml: String,
    ): SoapResult = runCatching {
        val envelope = """
            <?xml version="1.0" encoding="utf-8"?>
            <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
              <s:Body>
                <u:$action xmlns:u="$serviceType">
                  $bodyXml
                </u:$action>
              </s:Body>
            </s:Envelope>
        """.trimIndent()
        val resp = httpClient.post(controlUrl) {
            contentType(ContentType.Text.Xml.withParameter("charset", "utf-8"))
            header("SOAPACTION", "\"$serviceType#$action\"")
            setBody(envelope)
        }
        val status = resp.status.value
        if (resp.status.isSuccess()) {
            SoapResult(ok = true, statusCode = status)
        } else {
            val body = runCatching { resp.bodyAsText() }.getOrDefault("")
            val errCode = extractXmlTag(body, "errorCode")?.trim()
            val errDesc = extractXmlTag(body, "errorDescription")?.trim()
            SoapResult(
                ok = false,
                statusCode = status,
                upnpErrorCode = errCode,
                upnpErrorDesc = errDesc,
            )
        }
    }.getOrElse { ex ->
        SoapResult(ok = false, exceptionMessage = ex.message)
    }

    private suspend fun fetchPositionInfo(controlUrl: String): TvPositionInfo? = runCatching {
        val envelope = """
            <?xml version="1.0" encoding="utf-8"?>
            <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
              <s:Body>
                <u:GetPositionInfo xmlns:u="$AV_TRANSPORT_SERVICE">
                  <InstanceID>0</InstanceID>
                </u:GetPositionInfo>
              </s:Body>
            </s:Envelope>
        """.trimIndent()
        val resp = httpClient.post(controlUrl) {
            contentType(ContentType.Text.Xml.withParameter("charset", "utf-8"))
            header("SOAPACTION", "\"$AV_TRANSPORT_SERVICE#GetPositionInfo\"")
            setBody(envelope)
        }
        if (!resp.status.isSuccess()) return@runCatching null
        val xml = resp.bodyAsText()
        val relTime = extractXmlTag(xml, "RelTime") ?: return@runCatching null
        val posSec = parseDlnaTimeToSeconds(relTime) ?: return@runCatching null
        val durSec = extractXmlTag(xml, "TrackDuration")?.let { parseDlnaTimeToSeconds(it) } ?: 0
        TvPositionInfo(positionSec = posSec.coerceAtLeast(0), durationSec = durSec.coerceAtLeast(0))
    }.getOrNull()

    private suspend fun fetchCurrentVolume(controlUrl: String): Int? = runCatching {
        val envelope = """
            <?xml version="1.0" encoding="utf-8"?>
            <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
              <s:Body>
                <u:GetVolume xmlns:u="$RENDERING_CONTROL_SERVICE">
                  <InstanceID>0</InstanceID>
                  <Channel>Master</Channel>
                </u:GetVolume>
              </s:Body>
            </s:Envelope>
        """.trimIndent()
        val resp = httpClient.post(controlUrl) {
            contentType(ContentType.Text.Xml.withParameter("charset", "utf-8"))
            header("SOAPACTION", "\"$RENDERING_CONTROL_SERVICE#GetVolume\"")
            setBody(envelope)
        }
        if (!resp.status.isSuccess()) return@runCatching null
        extractXmlTag(resp.bodyAsText(), "CurrentVolume")?.trim()?.toIntOrNull()?.coerceIn(0, 100)
    }.getOrNull()

    private fun extractServiceControlUrl(xml: String, serviceKeyword: String): String? {
        val serviceRegex = Regex("<service\\b[^>]*>([\\s\\S]*?)</service>", RegexOption.IGNORE_CASE)
        for (match in serviceRegex.findAll(xml)) {
            val block = match.groupValues[1]
            val serviceType = extractXmlTag(block, "serviceType").orEmpty()
            if (serviceType.contains(serviceKeyword, ignoreCase = true)) {
                val ctrl = extractXmlTag(block, "controlURL")?.trim()
                if (!ctrl.isNullOrBlank()) return ctrl
            }
        }
        return null
    }

    private fun extractXmlTag(xml: String, tagName: String): String? {
        val regex = Regex("<(?:[\\w-]+:)?$tagName\\b[^>]*>([\\s\\S]*?)</(?:[\\w-]+:)?$tagName>", RegexOption.IGNORE_CASE)
        return regex.find(xml)?.groupValues?.getOrNull(1)
    }

    private fun resolveRelativeUrl(baseUrl: String, path: String): String? {
        val clean = path.trim()
        if (clean.isEmpty()) return null
        if (clean.startsWith("http://", ignoreCase = true) || clean.startsWith("https://", ignoreCase = true)) {
            return clean
        }
        val schemeIdx = baseUrl.indexOf("://")
        if (schemeIdx <= 0) return null
        val pathIdx = baseUrl.indexOf('/', schemeIdx + 3)
        val origin = if (pathIdx > 0) baseUrl.substring(0, pathIdx) else baseUrl
        return if (clean.startsWith("/")) {
            "$origin$clean"
        } else {
            val dir = if (pathIdx > 0) baseUrl.substringBeforeLast('/') else origin
            "$dir/$clean"
        }
    }

    private fun extractHostFromUrl(url: String): String? {
        val afterScheme = url.substringAfter("://", "")
        if (afterScheme.isBlank()) return null
        val authority = afterScheme.substringBefore('/')
        return authority.substringBefore(':').takeIf { it.isNotBlank() }
    }

    private fun inferDlnaMimeType(url: String, hint: String, isLive: Boolean): String {
        val lower = url.substringBefore('?').lowercase()
        val hintLower = hint.lowercase()
        return when {
            isLive || lower.endsWith(".m3u8") || lower.endsWith(".ts") || hintLower.contains("mpegurl") || hintLower.contains("mp2t") ->
                "video/mp2t"
            lower.endsWith(".mkv") || hintLower.contains("matroska") || hintLower.contains("mkv") ->
                "video/x-mkv"
            lower.endsWith(".webm") || hintLower.contains("webm") ->
                "video/webm"
            else -> "video/mp4"
        }
    }

    private fun buildDidlLiteMetadata(
        title: String,
        uri: String,
        mimeType: String,
        isLive: Boolean,
    ): String {
        val safeTitle = escapeXml(title.ifBlank { "BestCine" })
        val safeUri = escapeXml(uri)
        val op = if (isLive) "00" else "01"
        val protocolInfo = "http-get:*:$mimeType:DLNA.ORG_OP=$op;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000"
        val upnpClass = if (isLive) "object.item.videoItem.videoBroadcast" else "object.item.videoItem.movie"
        return """<DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/"><item id="0" parentID="-1" restricted="1"><dc:title>$safeTitle</dc:title><upnp:class>$upnpClass</upnp:class><res protocolInfo="$protocolInfo">$safeUri</res></item></DIDL-Lite>"""
    }

    private fun formatDlnaTime(totalSeconds: Int): String {
        val clamped = totalSeconds.coerceAtLeast(0)
        val h = clamped / 3600
        val m = (clamped % 3600) / 60
        val s = clamped % 60
        return "${h.toString().padStart(2, '0')}:${m.toString().padStart(2, '0')}:${s.toString().padStart(2, '0')}"
    }

    private fun parseDlnaTimeToSeconds(text: String): Int? {
        val parts = text.trim().substringBefore('.').split(':')
        if (parts.size != 3) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        val s = parts[2].toIntOrNull() ?: return null
        return h * 3600 + m * 60 + s
    }

    private fun escapeXml(input: String): String =
        input
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")

    private fun decodeXmlEntities(input: String): String =
        input
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")

    private const val AV_TRANSPORT_SERVICE = "urn:schemas-upnp-org:service:AVTransport:1"
    private const val RENDERING_CONTROL_SERVICE = "urn:schemas-upnp-org:service:RenderingControl:1"
}
