package com.nuvio.app.bestcine.cast

import co.touchlab.kermit.Logger
import com.nuvio.app.bestcine.bestCineCurrentTimeMillis
import com.nuvio.app.core.network.createApiHttpClient
import com.nuvio.app.features.debrid.DirectDebridPlayableResult
import com.nuvio.app.features.debrid.DirectDebridPlaybackResolver
import com.nuvio.app.features.p2p.P2pStreamRequest
import com.nuvio.app.features.p2p.P2pStreamingEngine
import com.nuvio.app.features.player.PlayerPlaybackSnapshot
import com.nuvio.app.features.player.PlayerStreamsRepository
import com.nuvio.app.features.player.sanitizePlaybackHeaders
import com.nuvio.app.features.streams.StreamItem
import com.nuvio.app.features.watchprogress.WatchProgressRepository
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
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

    private val _episodeSwitchedEvents = MutableSharedFlow<BestCineCastEpisodeSwitchedEvent>(extraBufferCapacity = 4)
    val episodeSwitchedEvents: SharedFlow<BestCineCastEpisodeSwitchedEvent> = _episodeSwitchedEvents.asSharedFlow()

    private val _nextEpisodeFallbackEvents = MutableSharedFlow<BestCineCastNextEpisodeFallbackEvent>(extraBufferCapacity = 4)
    val nextEpisodeFallbackEvents: SharedFlow<BestCineCastNextEpisodeFallbackEvent> = _nextEpisodeFallbackEvents.asSharedFlow()

    private var activePlayerOverlayCount = 0
    private val _isPlayerCastOverlayVisible = MutableStateFlow(false)
    val isPlayerCastOverlayVisible: StateFlow<Boolean> = _isPlayerCastOverlayVisible.asStateFlow()

    private var activeCastDialogCount = 0
    private val _isCastDialogOpen = MutableStateFlow(false)
    val isCastDialogOpen: StateFlow<Boolean> = _isCastDialogOpen.asStateFlow()

    private var activeDesktopTopBarCount = 0
    private val _isDesktopTopBarVisible = MutableStateFlow(false)
    val isDesktopTopBarVisible: StateFlow<Boolean> = _isDesktopTopBarVisible.asStateFlow()

    val hasActiveDevice: Boolean
        get() = _state.value.activeDevice != null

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

    internal fun registerDesktopTopBarVisible() {
        activeDesktopTopBarCount += 1
        _isDesktopTopBarVisible.value = activeDesktopTopBarCount > 0
    }

    internal fun unregisterDesktopTopBarVisible() {
        activeDesktopTopBarCount = (activeDesktopTopBarCount - 1).coerceAtLeast(0)
        _isDesktopTopBarVisible.value = activeDesktopTopBarCount > 0
    }

    private var scanJob: Job? = null
    private var castJob: Job? = null
    private var positionPollJob: Job? = null
    private var resumeSeekJob: Job? = null
    private var nextEpisodeJob: Job? = null
    private var lastKnownPositionSec: Int = 0
    private var lastSeekTimestampMs: Long = 0L
    private var lastProgressSaveTimestampMs: Long = 0L
    private val rememberedLocations = linkedSetOf<String>()

    fun isCastingP2p(): Boolean {
        val s = _state.value
        return (s.isCasting || s.isConnecting || s.isLoadingNextEpisode) &&
            (s.activeMedia?.isP2pSource == true || s.activeMedia?.seriesContext?.wasP2p == true)
    }

    fun toggleAutoPlayNextEpisode() {
        _state.update { it.copy(autoPlayNextEpisode = !it.autoPlayNextEpisode) }
    }

    fun setAutoPlayNextEpisode(enabled: Boolean) {
        _state.update { it.copy(autoPlayNextEpisode = enabled) }
    }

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
        val wasSameDevice = _state.value.activeDevice?.id == device.id
        castJob?.cancel()
        positionPollJob?.cancel()
        positionPollJob = null
        resumeSeekJob?.cancel()
        resumeSeekJob = null
        nextEpisodeJob?.cancel()
        nextEpisodeJob = null
        castJob = scope.launch {
            castMediaInternal(device, media, isSwitch = wasSameDevice)
        }
    }

    /**
     * Troca imediatamente a mídia em reprodução na TV DLNA já conectada (canal, fonte, filme ou episódio)
     * sem exigir que o usuário pare a transmissão e reconecte.
     * Retorna `true` se havia uma TV conectada e a troca foi assumida (ou já estava tocando o mesmo link).
     */
    fun switchMediaOnActiveDevice(media: BestCineCastMedia): Boolean {
        val current = _state.value
        val device = current.activeDevice ?: return false
        val sameMedia = current.activeMedia?.url == media.url &&
            current.activeMedia?.title == media.title &&
            (current.isPlayingOnTv || current.isConnecting)
        if (sameMedia) return true

        castJob?.cancel()
        positionPollJob?.cancel()
        positionPollJob = null
        resumeSeekJob?.cancel()
        resumeSeekJob = null
        nextEpisodeJob?.cancel()
        nextEpisodeJob = null
        castJob = scope.launch {
            // Salva o progresso do filme/episódio anterior antes de trocar na TV.
            val prevMedia = current.activeMedia
            if (prevMedia != null && !prevMedia.isLive && current.positionSec > 0) {
                recordCastProgress(
                    media = prevMedia,
                    positionSec = current.positionSec,
                    durationSec = current.durationSec,
                    markCompleted = false,
                )
            }
            castMediaInternal(device, media, isSwitch = true)
        }
        return true
    }

    private suspend fun castMediaInternal(
        device: BestCineCastDevice,
        media: BestCineCastMedia,
        isSwitch: Boolean = false,
    ): Boolean {
        val wasAlreadyCasting = _state.value.activeDevice != null
        _state.update {
            it.copy(
                activeDevice = device,
                activeMedia = if (isSwitch) media else it.activeMedia,
                isConnecting = true,
                isLoadingNextEpisode = false,
                errorMessage = null,
                statusMessage = if (isSwitch) {
                    "Trocando para ${media.title.ifBlank { "mídia" }} na ${device.friendlyName}..."
                } else {
                    "Conectando a ${device.friendlyName}..."
                },
            )
        }

        return runCatching {
                val dlnaMimeType = inferDlnaMimeType(media.url, media.contentType, media.isLive)
                val isHlsOrLive = media.isLive ||
                    media.url.substringBefore('?').lowercase().endsWith(".m3u8") ||
                    media.contentType.contains("mpegurl", ignoreCase = true)

                // Em TV Ao Vivo, aguarda o player local (ExoPlayer/mpv) fechar a conexão IPTV
                // antes da TV conectar, evitando conflito de 2 conexões simultâneas ("Arquivo não suportado").
                // Se já estava em DLNA (troca direta de canal/fonte), o player local já estava pausado.
                if (isHlsOrLive && !wasAlreadyCasting) {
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

                val initialDurationSec = (media.durationMs / 1000L).toInt().coerceAtLeast(0)
                val initialResumeTargetSec = if (!media.isLive) {
                    BestCineCastResumeHelper.resolveResumeTargetSeconds(
                        startPositionMs = media.startPositionMs,
                        startProgressFraction = media.startProgressFraction,
                        knownDurationSec = initialDurationSec,
                    )
                } else {
                    0
                }
                val needsInitialResumeSeek = !media.isLive &&
                    (initialResumeTargetSec >= BestCineCastResumeHelper.MIN_RESUME_SEC ||
                        (media.startProgressFraction != null && media.startProgressFraction > 0f))

                lastKnownPositionSec = initialResumeTargetSec
                lastProgressSaveTimestampMs = bestCineCurrentTimeMillis()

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
                        isLoadingNextEpisode = false,
                        isPlayingOnTv = true,
                        volumePercent = currentVol,
                        positionSec = resolvedPositionSec,
                        durationSec = resolvedDurationSec,
                        statusMessage = if (needsInitialResumeSeek && initialResumeTargetSec >= BestCineCastResumeHelper.MIN_RESUME_SEC) {
                            "Retomando em ${formatDlnaTime(initialResumeTargetSec)}..."
                        } else {
                            "Transmitindo para ${device.friendlyName}"
                        },
                        errorMessage = null,
                    )
                }
                if (!media.isLive) {
                    startPositionPolling(device, media, resolvedDurationSec)
                    if (needsInitialResumeSeek) {
                        launchInitialResumeSeek(device, media, resolvedDurationSec)
                    } else {
                        resumeSeekJob?.cancel()
                        resumeSeekJob = null
                    }
                } else {
                    resumeSeekJob?.cancel()
                    resumeSeekJob = null
                    startLiveTransportMonitoring(device, media)
                }
                true
            }.getOrElse { error ->
                if (error is kotlinx.coroutines.CancellationException) throw error
                log.w(error) { "Erro ao transmitir para ${device.friendlyName}" }
                resumeSeekJob?.cancel()
                resumeSeekJob = null
                positionPollJob?.cancel()
                positionPollJob = null
                BestCineCastPlatform.stopLocalStreamProxy()
                _state.update {
                    it.copy(
                        isConnecting = false,
                        isLoadingNextEpisode = false,
                        // Em troca direta de fonte/canal, preserva a TV conectada para o usuário
                        // escolher outra fonte/canal imediatamente sem reconectar do zero.
                        activeDevice = if (isSwitch) device else null,
                        activeMedia = if (isSwitch) media else null,
                        isPlayingOnTv = false,
                        positionSec = 0,
                        durationSec = 0,
                        statusMessage = if (isSwitch) "Conectada a ${device.friendlyName} • escolha outra fonte" else null,
                        errorMessage = error.message ?: "Não foi possível iniciar a transmissão na TV.",
                    )
                }
                false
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
        resumeSeekJob?.cancel()
        resumeSeekJob = null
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
        resumeSeekJob?.cancel()
        resumeSeekJob = null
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

    private fun startLiveTransportMonitoring(
        device: BestCineCastDevice,
        media: BestCineCastMedia,
    ) {
        positionPollJob?.cancel()
        positionPollJob = scope.launch {
            val startedAtMs = bestCineCurrentTimeMillis()
            val monitor = BestCineCastPlaybackMonitor(isLive = true, startedAtMs = startedAtMs)
            while (true) {
                delay(2000L)
                val cur = _state.value
                if (cur.activeDevice?.id != device.id ||
                    cur.activeMedia?.url != media.url ||
                    !cur.activeMedia.isLive
                ) {
                    break
                }
                val transportInfo = fetchTransportInfo(device.avTransportControlUrl)
                val nowMs = bestCineCurrentTimeMillis()
                val lastProxyActivityMs = BestCineCastPlatform.lastLocalProxyActivityAtMs()
                val proxyRecentlyActive = lastProxyActivityMs > 0L &&
                    (nowMs - lastProxyActivityMs) in 0L..BestCineCastPlaybackMonitor.RECENT_ACTIVITY_GUARD_MS
                when (
                    val outcome = monitor.onSample(
                        transport = transportInfo,
                        nowMs = nowMs,
                        proxyRecentlyActive = proxyRecentlyActive,
                    )
                ) {
                    DlnaMonitorOutcome.KeepPlaying -> Unit
                    is DlnaMonitorOutcome.PlaybackFailed -> {
                        log.w { "DLNA Ao Vivo falhou na TV (${device.friendlyName}): state=${transportInfo?.state} status=${transportInfo?.status}" }
                        stopCastingInternal(
                            preserveError = outcome.reason,
                            sendStopToTv = false,
                        )
                        break
                    }
                    is DlnaMonitorOutcome.PlaybackEnded -> {
                        log.i { "DLNA Ao Vivo encerrado na TV (${device.friendlyName}): state=${transportInfo?.state}" }
                        stopCastingInternal(
                            preserveStatus = outcome.statusMessage,
                            sendStopToTv = false,
                        )
                        break
                    }
                }
            }
        }
    }

    private fun startPositionPolling(
        device: BestCineCastDevice,
        media: BestCineCastMedia,
        fallbackDurationSec: Int,
    ) {
        positionPollJob?.cancel()
        positionPollJob = scope.launch {
            val startedAtMs = bestCineCurrentTimeMillis()
            val detector = BestCineCastCompletionDetector(initialDurationSec = fallbackDurationSec)
            val playbackMonitor = BestCineCastPlaybackMonitor(isLive = false, startedAtMs = startedAtMs)
            var preloadedNextVideoId: String? = null
            var pollCount = 0
            while (true) {
                delay(1500L)
                val cur = _state.value
                if (cur.activeDevice?.id != device.id ||
                    cur.activeMedia?.url != media.url ||
                    cur.activeMedia.isLive
                ) {
                    break
                }
                pollCount++
                val nowMs = bestCineCurrentTimeMillis()
                val info = fetchPositionInfo(device.avTransportControlUrl)
                val sinceSeekMs = nowMs - lastSeekTimestampMs
                val bestDuration = when {
                    info != null && info.durationSec > 0 -> info.durationSec
                    cur.durationSec > 0 -> cur.durationSec
                    else -> fallbackDurationSec
                }
                val clampedPos = if (info != null) {
                    if (bestDuration > 0) info.positionSec.coerceIn(0, bestDuration) else info.positionSec.coerceAtLeast(0)
                } else {
                    cur.positionSec
                }

                // Evita "pulo pra trás" durante ~2s logo após o usuário soltar o slider
                if (info != null && sinceSeekMs >= 2000L) {
                    lastKnownPositionSec = clampedPos
                    _state.update {
                        if (it.activeDevice?.id != device.id || it.activeMedia?.url != media.url) it
                        else it.copy(
                            positionSec = clampedPos,
                            durationSec = bestDuration,
                        )
                    }
                    // Salva progresso periodicamente (~30s) para Filmes e Séries no Continuar assistindo
                    if (cur.isPlayingOnTv &&
                        clampedPos >= 15 &&
                        bestDuration >= 60 &&
                        nowMs - lastProgressSaveTimestampMs >= 30_000L
                    ) {
                        lastProgressSaveTimestampMs = nowMs
                        recordCastProgress(
                            media = media,
                            positionSec = clampedPos,
                            durationSec = bestDuration,
                            markCompleted = clampedPos >= (bestDuration * 0.95).toInt(),
                        )
                    }
                }

                val seriesCtx = media.seriesContext
                val nextEp = seriesCtx?.nextEpisode
                val autoNextEligible = seriesCtx != null && nextEp != null && cur.autoPlayNextEpisode && !cur.isLoadingNextEpisode
                if (autoNextEligible && info != null) {
                    // Pré-carrega streams do próximo episódio ~25s antes do fim para troca rápida
                    val remainingSec = if (bestDuration > 0) bestDuration - clampedPos else Int.MAX_VALUE
                    if (bestDuration >= BestCineCastCompletionDetector.MIN_VALID_DURATION_SEC &&
                        remainingSec in 1..25 &&
                        preloadedNextVideoId != nextEp.videoId
                    ) {
                        preloadedNextVideoId = nextEp.videoId
                        runCatching {
                            PlayerStreamsRepository.loadEpisodeStreams(
                                type = seriesCtx.contentType ?: seriesCtx.parentMetaType,
                                videoId = nextEp.videoId,
                                season = nextEp.season,
                                episode = nextEp.episode,
                            )
                        }
                    }
                }

                val elapsedSinceStartMs = (nowMs - startedAtMs).coerceAtLeast(0L)
                val needsAutoNextTransport = autoNextEligible && info != null &&
                    detector.shouldQueryTransportState(info.positionSec, bestDuration)
                // Nos primeiros 25s (onde ocorre rejeição de codec/formato) ou quando GetPositionInfo falhar,
                // consulta GetTransportInfo a cada ciclo; depois consulta a cada 3 ciclos (~4,5s).
                val shouldQueryTransport = needsAutoNextTransport ||
                    elapsedSinceStartMs < 25_000L ||
                    info == null ||
                    (pollCount % 3 == 0)

                val transportInfo = if (shouldQueryTransport) {
                    fetchTransportInfo(device.avTransportControlUrl)
                } else {
                    null
                }

                if (autoNextEligible && info != null) {
                    val episodeFinished = detector.onPoll(
                        positionSec = info.positionSec,
                        durationSec = bestDuration,
                        transportState = transportInfo?.state,
                        isPlayingFlag = cur.isPlayingOnTv,
                        withinSeekGracePeriod = sinceSeekMs < 3000L,
                    )
                    if (episodeFinished) {
                        log.i { "DLNA fim de episódio detectado (auto próximo) -> avançando para ${nextEp.displayLabel}" }
                        playNextEpisodeOnTv(triggeredAutomatically = true)
                        break
                    }
                }

                if (transportInfo != null && !cur.isLoadingNextEpisode) {
                    val lastProxyActivityMs = BestCineCastPlatform.lastLocalProxyActivityAtMs()
                    val proxyRecentlyActive = lastProxyActivityMs > 0L &&
                        (nowMs - lastProxyActivityMs) in 0L..BestCineCastPlaybackMonitor.RECENT_ACTIVITY_GUARD_MS
                    when (
                        val outcome = playbackMonitor.onSample(
                            transport = transportInfo,
                            nowMs = nowMs,
                            positionSec = clampedPos,
                            durationSec = bestDuration,
                            withinSeekGracePeriod = sinceSeekMs < 6_000L,
                            proxyRecentlyActive = proxyRecentlyActive,
                        )
                    ) {
                        DlnaMonitorOutcome.KeepPlaying -> Unit
                        is DlnaMonitorOutcome.PlaybackFailed -> {
                            log.w { "DLNA VOD falhou na TV (${device.friendlyName}): state=${transportInfo.state} status=${transportInfo.status}" }
                            stopCastingInternal(
                                preserveError = outcome.reason,
                                sendStopToTv = false,
                            )
                            break
                        }
                        is DlnaMonitorOutcome.PlaybackEnded -> {
                            log.i { "DLNA VOD encerrado na TV (${device.friendlyName}): completed=${outcome.completed} state=${transportInfo.state}" }
                            stopCastingInternal(
                                preserveStatus = outcome.statusMessage,
                                sendStopToTv = false,
                                forceMarkCompleted = outcome.completed,
                            )
                            break
                        }
                    }
                }
            }
        }
    }

    private fun launchInitialResumeSeek(
        device: BestCineCastDevice,
        media: BestCineCastMedia,
        initialKnownDurationSec: Int,
    ) {
        resumeSeekJob?.cancel()
        resumeSeekJob = scope.launch {
            val startedAtMs = bestCineCurrentTimeMillis()
            val maxWaitMs = 12_000L
            var bestDurationSec = initialKnownDurationSec
            var tvReady = false
            var lastTvPosSec = 0

            fun isStillSameSession(): Boolean {
                val cur = _state.value
                return cur.activeDevice?.id == device.id &&
                    cur.activeMedia?.url == media.url &&
                    !cur.isConnecting &&
                    !cur.isLoadingNextEpisode &&
                    cur.isPlayingOnTv
            }

            fun restoreNormalStatus() {
                _state.update { cur ->
                    if (cur.activeDevice?.id == device.id && cur.activeMedia?.url == media.url) {
                        cur.copy(statusMessage = "Transmitindo para ${device.friendlyName}")
                    } else {
                        cur
                    }
                }
            }

            // 1. Aguarda a TV sair de TRANSITIONING e confirmar estado PLAYING antes do Seek
            while (bestCineCurrentTimeMillis() - startedAtMs < maxWaitMs) {
                if (!isStillSameSession()) return@launch
                val transportState = fetchTransportState(device.avTransportControlUrl)
                val tvInfo = fetchPositionInfo(device.avTransportControlUrl)
                if (tvInfo != null) {
                    if (tvInfo.durationSec > 0) bestDurationSec = tvInfo.durationSec
                    lastTvPosSec = tvInfo.positionSec
                }
                val curDur = _state.value.durationSec
                if (curDur > bestDurationSec) bestDurationSec = curDur

                val ready = BestCineCastResumeHelper.isTvReadyForInitialSeek(
                    transportState = transportState,
                    positionSec = lastTvPosSec,
                    durationSec = bestDurationSec,
                )
                val needsDurationForFraction = media.startPositionMs < BestCineCastResumeHelper.MIN_RESUME_SEC * 1000L &&
                    media.startProgressFraction != null &&
                    bestDurationSec < 60
                if (ready && !needsDurationForFraction) {
                    tvReady = true
                    break
                }
                delay(700L)
            }

            if (!isStillSameSession()) return@launch
            val targetSec = BestCineCastResumeHelper.resolveResumeTargetSeconds(
                startPositionMs = media.startPositionMs,
                startProgressFraction = media.startProgressFraction,
                knownDurationSec = bestDurationSec,
            )
            if (targetSec < BestCineCastResumeHelper.MIN_RESUME_SEC) {
                restoreNormalStatus()
                return@launch
            }
            if (!tvReady && lastTvPosSec == 0 && bestDurationSec == 0) {
                log.i { "DLNA resume: TV não confirmou estado PLAYING a tempo; tentando Seek único seguro em ${formatDlnaTime(targetSec)}" }
            }

            // Se a TV já estiver perto do alvo por algum motivo, não precisa buscar de novo
            if (BestCineCastResumeHelper.hasTvLandedNearTarget(lastTvPosSec, targetSec)) {
                restoreNormalStatus()
                return@launch
            }

            // 2. Até 3 tentativas seguras de Seek com confirmação de posição real na TV
            val retryDelaysMs = longArrayOf(1500L, 2000L, 2500L)
            for (attempt in retryDelaysMs.indices) {
                if (!isStillSameSession()) return@launch
                _state.update { cur ->
                    if (cur.activeDevice?.id == device.id && cur.activeMedia?.url == media.url) {
                        cur.copy(statusMessage = "Retomando em ${formatDlnaTime(targetSec)}...")
                    } else {
                        cur
                    }
                }
                val result = sendAvTransportAction(
                    controlUrl = device.avTransportControlUrl,
                    action = "Seek",
                    bodyXml = """
                        <InstanceID>0</InstanceID>
                        <Unit>REL_TIME</Unit>
                        <Target>${formatDlnaTime(targetSec)}</Target>
                    """.trimIndent(),
                )
                if (result.ok) {
                    lastKnownPositionSec = targetSec
                    lastSeekTimestampMs = bestCineCurrentTimeMillis()
                    _state.update { cur ->
                        if (cur.activeDevice?.id == device.id && cur.activeMedia?.url == media.url) {
                            cur.copy(
                                positionSec = targetSec,
                                durationSec = if (bestDurationSec > cur.durationSec) bestDurationSec else cur.durationSec,
                            )
                        } else {
                            cur
                        }
                    }
                } else {
                    log.w { "DLNA resume Seek tentativa ${attempt + 1} falhou (${result.diagnosticSummary()})" }
                }

                delay(retryDelaysMs[attempt])
                if (!isStillSameSession()) return@launch

                val verify = fetchPositionInfo(device.avTransportControlUrl)
                if (verify != null) {
                    if (verify.durationSec > 0) bestDurationSec = verify.durationSec
                    if (BestCineCastResumeHelper.hasTvLandedNearTarget(verify.positionSec, targetSec)) {
                        log.i { "DLNA resume confirmado em ${formatDlnaTime(verify.positionSec)} (alvo ${formatDlnaTime(targetSec)}) na tentativa ${attempt + 1}" }
                        lastKnownPositionSec = verify.positionSec
                        _state.update { cur ->
                            if (cur.activeDevice?.id == device.id && cur.activeMedia?.url == media.url) {
                                cur.copy(
                                    positionSec = verify.positionSec,
                                    durationSec = if (bestDurationSec > cur.durationSec) bestDurationSec else cur.durationSec,
                                    statusMessage = "Transmitindo para ${device.friendlyName}",
                                )
                            } else {
                                cur
                            }
                        }
                        return@launch
                    }
                }
            }

            // Fail-safe: se a TV/fonte não aceitar Seek, mantém reprodução normal sem erro
            log.i { "DLNA resume não confirmado após tentativas; seguindo reprodução normal sem interromper a TV." }
            restoreNormalStatus()
        }
    }

    fun playNextEpisodeOnTv(triggeredAutomatically: Boolean = false) {
        val cur = _state.value
        if (cur.isLoadingNextEpisode || cur.isConnecting) return
        val device = cur.activeDevice ?: return
        val media = cur.activeMedia ?: return
        val seriesCtx = media.seriesContext ?: return
        val nextEp = seriesCtx.nextEpisode ?: return

        resumeSeekJob?.cancel()
        resumeSeekJob = null
        nextEpisodeJob?.cancel()
        nextEpisodeJob = scope.launch {
            // Salva progresso do episódio atual antes de trocar
            recordCastProgress(
                media = media,
                positionSec = cur.positionSec,
                durationSec = cur.durationSec,
                markCompleted = triggeredAutomatically ||
                    (cur.durationSec >= BestCineCastCompletionDetector.MIN_VALID_DURATION_SEC &&
                        cur.positionSec >= (cur.durationSec * 0.90).toInt()),
            )

            _state.update {
                it.copy(
                    isLoadingNextEpisode = true,
                    errorMessage = null,
                    statusMessage = "Buscando mesma fonte para ${nextEp.displayLabel}...",
                )
            }

            val streamTypeQuery = seriesCtx.contentType ?: seriesCtx.parentMetaType
            PlayerStreamsRepository.loadEpisodeStreams(
                type = streamTypeQuery,
                videoId = nextEp.videoId,
                season = nextEp.season,
                episode = nextEp.episode,
            )

            val matchResult = awaitSameSourceStream(seriesCtx)
            if (matchResult == null) {
                handleNextEpisodeNotFound(
                    device = device,
                    seriesCtx = seriesCtx,
                    nextEp = nextEp,
                    triggeredAutomatically = triggeredAutomatically,
                    reason = "Nenhuma fonte compatível disponível em ${nextEp.displayLabel}.",
                )
                return@launch
            }

            if (matchResult.isFallback) {
                val resInfo = matchResult.matchedResolutionLabel?.let { " ($it)" }.orEmpty()
                log.i { "DLNA ${nextEp.displayLabel}: usando fallback ${matchResult.kind}$resInfo -> ${matchResult.stream.streamLabel}" }
                _state.update {
                    it.copy(statusMessage = "Carregando ${nextEp.displayLabel} em outra fonte$resInfo...")
                }
            }

            // Resolve Debrid caso o stream do próximo episódio exija resolução direta
            var candidate = matchResult.stream
            if (candidate.needsLocalDebridResolve || candidate.isDirectDebridStream) {
                _state.update {
                    it.copy(statusMessage = "Resolvendo link para ${nextEp.displayLabel}...")
                }
                when (
                    val debridRes = DirectDebridPlaybackResolver.resolveToPlayableStream(
                        stream = candidate,
                        season = nextEp.season,
                        episode = nextEp.episode,
                    )
                ) {
                    is DirectDebridPlayableResult.Success -> {
                        candidate = debridRes.stream
                    }
                    else -> {
                        if (candidate.p2pInfoHash == null) {
                            handleNextEpisodeNotFound(
                                device = device,
                                seriesCtx = seriesCtx,
                                nextEp = nextEp,
                                triggeredAutomatically = triggeredAutomatically,
                                reason = "Não foi possível resolver a mesma fonte em ${nextEp.displayLabel}.",
                            )
                            return@launch
                        }
                    }
                }
            }

            val directUrl = candidate.playableDirectUrl
            val p2pHash = candidate.p2pInfoHash
            val resolvedUrl: String
            val isNextP2p: Boolean

            if (directUrl != null) {
                if (media.isP2pSource) {
                    runCatching { P2pStreamingEngine.stopStream() }
                }
                resolvedUrl = directUrl
                isNextP2p = false
            } else if (p2pHash != null) {
                _state.update {
                    it.copy(statusMessage = "Preparando P2P para ${nextEp.displayLabel}...")
                }
                val localP2pUrl = withTimeoutOrNull(30_000L) {
                    runCatching {
                        P2pStreamingEngine.startStream(
                            P2pStreamRequest(
                                infoHash = p2pHash,
                                fileIdx = candidate.p2pFileIdx,
                                filename = candidate.behaviorHints.filename,
                                trackers = candidate.p2pTrackers,
                            ),
                        )
                    }.getOrNull()
                }
                if (localP2pUrl.isNullOrBlank()) {
                    handleNextEpisodeNotFound(
                        device = device,
                        seriesCtx = seriesCtx,
                        nextEp = nextEp,
                        triggeredAutomatically = triggeredAutomatically,
                        reason = "O torrent P2P de ${nextEp.displayLabel} não respondeu a tempo.",
                    )
                    return@launch
                }
                resolvedUrl = localP2pUrl
                isNextP2p = true
            } else {
                handleNextEpisodeNotFound(
                    device = device,
                    seriesCtx = seriesCtx,
                    nextEp = nextEp,
                    triggeredAutomatically = triggeredAutomatically,
                    reason = "A mesma fonte não é compatível com DLNA em ${nextEp.displayLabel}.",
                )
                return@launch
            }

            val nextTitle = buildString {
                append(seriesCtx.seriesTitle)
                append(" • S${nextEp.season}E${nextEp.episode}")
                if (nextEp.title.isNotBlank()) {
                    append(" - ${nextEp.title}")
                }
            }
            val nextHeaders = if (isNextP2p) {
                emptyMap()
            } else {
                sanitizePlaybackHeaders(candidate.behaviorHints.proxyHeaders?.request)
            }
            val updatedSessionTemplate = seriesCtx.playbackSessionTemplate?.copy(
                videoId = nextEp.videoId,
                seasonNumber = nextEp.season,
                episodeNumber = nextEp.episode,
                episodeTitle = nextEp.title,
                episodeThumbnail = nextEp.thumbnail,
                providerName = candidate.addonName.ifBlank { seriesCtx.providerName.orEmpty() },
                providerAddonId = candidate.addonId.ifBlank { seriesCtx.providerAddonId.orEmpty() },
                lastStreamTitle = candidate.streamLabel,
                lastStreamSubtitle = candidate.streamSubtitle,
                pauseDescription = nextEp.overview,
                lastSourceUrl = resolvedUrl,
            )
            // Se usou fallback (outra fonte ou resolução menor), preserva a preferência
            // original (bingeGroup / servidor / resolução / transporte) para tentar voltar a ela no episódio seguinte.
            val nextSeriesCtx = if (matchResult.isFallback) {
                seriesCtx.copy(
                    currentEpisode = nextEp,
                    playbackSessionTemplate = updatedSessionTemplate,
                )
            } else {
                seriesCtx.copy(
                    currentEpisode = nextEp,
                    bingeGroup = candidate.behaviorHints.bingeGroup?.takeIf { it.isNotBlank() } ?: seriesCtx.bingeGroup,
                    providerAddonId = candidate.addonId.takeIf { it.isNotBlank() } ?: seriesCtx.providerAddonId,
                    providerName = candidate.addonName.takeIf { it.isNotBlank() } ?: seriesCtx.providerName,
                    streamName = candidate.streamLabel,
                    streamSubtitle = candidate.streamSubtitle,
                    streamFilename = candidate.behaviorHints.filename ?: seriesCtx.streamFilename,
                    wasP2p = isNextP2p,
                    playbackSessionTemplate = updatedSessionTemplate,
                )
            }
            val nextMedia = BestCineCastMedia(
                title = nextTitle,
                url = resolvedUrl,
                headers = nextHeaders,
                contentType = candidate.streamType?.takeIf { it.isNotBlank() } ?: "video/mp4",
                isLive = false,
                startPositionMs = 0L,
                startProgressFraction = null,
                durationMs = 0L,
                isP2pSource = isNextP2p,
                playbackSession = updatedSessionTemplate,
                seriesContext = nextSeriesCtx,
            )

            val castStarted = castMediaInternal(device, nextMedia)
            if (castStarted) {
                _episodeSwitchedEvents.tryEmit(
                    BestCineCastEpisodeSwitchedEvent(
                        id = bestCineCurrentTimeMillis(),
                        parentMetaId = seriesCtx.parentMetaId,
                        episode = nextEp,
                        stream = candidate,
                        resolvedUrl = resolvedUrl,
                        isP2pSource = isNextP2p,
                    ),
                )
            }
        }
    }

    private suspend fun awaitSameSourceStream(
        seriesCtx: BestCineCastSeriesContext,
    ): BestCineCastNextEpisodeMatcher.MatchResult? {
        val settled = CompletableDeferred<BestCineCastNextEpisodeMatcher.MatchResult?>()
        val collectorJob = scope.launch {
            PlayerStreamsRepository.episodeStreamsState.collectLatest { streamsState ->
                val allStreams = streamsState.groups.flatMap { it.streams }
                val isLoading = streamsState.isAnyLoading || streamsState.groups.any { it.isLoading }
                val hasResolvedResponse = streamsState.groups.isNotEmpty() || streamsState.emptyStateReason != null
                val match = BestCineCastNextEpisodeMatcher.findSameSourceStream(allStreams, seriesCtx)
                when {
                    match != null && match.kind == BestCineCastNextEpisodeMatcher.MatchKind.EXACT_BINGE_GROUP -> {
                        if (!settled.isCompleted) settled.complete(match)
                    }
                    !isLoading && hasResolvedResponse -> {
                        if (!settled.isCompleted) settled.complete(match)
                    }
                }
            }
        }
        val result = withTimeoutOrNull(20_000L) { settled.await() }
        collectorJob.cancel()
        if (result != null) return result
        val finalStreams = PlayerStreamsRepository.episodeStreamsState.value.groups.flatMap { it.streams }
        return BestCineCastNextEpisodeMatcher.findSameSourceStream(finalStreams, seriesCtx)
    }

    private suspend fun handleNextEpisodeNotFound(
        device: BestCineCastDevice,
        seriesCtx: BestCineCastSeriesContext,
        nextEp: BestCineCastEpisodeRef,
        triggeredAutomatically: Boolean,
        reason: String,
    ) {
        log.i { "DLNA próximo episódio sem mesma fonte (${nextEp.displayLabel}): $reason" }
        _nextEpisodeFallbackEvents.tryEmit(
            BestCineCastNextEpisodeFallbackEvent(
                id = bestCineCurrentTimeMillis(),
                parentMetaId = seriesCtx.parentMetaId,
                episode = nextEp,
                reason = reason,
            ),
        )
        if (triggeredAutomatically || _isPlayerCastOverlayVisible.value) {
            stopCastingInternal(
                preserveError = if (triggeredAutomatically) null else reason,
                preserveStatus = if (triggeredAutomatically) "Episódio concluído • $reason" else null,
            )
        } else {
            _state.update {
                it.copy(
                    isLoadingNextEpisode = false,
                    statusMessage = "Transmitindo para ${device.friendlyName}",
                    errorMessage = "$reason Abra o player para escolher outra fonte.",
                )
            }
        }
    }

    private fun recordCastProgress(
        media: BestCineCastMedia,
        positionSec: Int,
        durationSec: Int,
        markCompleted: Boolean,
    ) {
        val session = media.playbackSession ?: media.seriesContext?.playbackSessionTemplate ?: return
        if (!markCompleted && (positionSec < 15 || durationSec < 60)) return
        val durMs = (durationSec.coerceAtLeast(1) * 1000L)
        val posMs = if (markCompleted) durMs else (positionSec.coerceAtLeast(0) * 1000L).coerceAtMost(durMs)
        runCatching {
            WatchProgressRepository.upsertPlaybackProgress(
                session = session,
                snapshot = PlayerPlaybackSnapshot(
                    isLoading = false,
                    isPlaying = false,
                    isEnded = markCompleted,
                    durationMs = durMs,
                    positionMs = posMs,
                ),
            )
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
        castJob?.cancel()
        castJob = null
        resumeSeekJob?.cancel()
        resumeSeekJob = null
        nextEpisodeJob?.cancel()
        nextEpisodeJob = null
        scope.launch {
            stopCastingInternal()
        }
    }

    private suspend fun stopCastingInternal(
        preserveError: String? = null,
        preserveStatus: String? = null,
        sendStopToTv: Boolean = true,
        forceMarkCompleted: Boolean = false,
    ) {
        val snapshot = _state.value
        val device = snapshot.activeDevice
        val media = snapshot.activeMedia
        val currentJob = coroutineContext[Job]
        if (resumeSeekJob !== currentJob) resumeSeekJob?.cancel()
        resumeSeekJob = null
        if (positionPollJob !== currentJob) positionPollJob?.cancel()
        positionPollJob = null
        if (media != null && !media.isLive) {
            recordCastProgress(
                media = media,
                positionSec = snapshot.positionSec,
                durationSec = snapshot.durationSec,
                markCompleted = forceMarkCompleted ||
                    (snapshot.durationSec >= BestCineCastCompletionDetector.MIN_VALID_DURATION_SEC &&
                        snapshot.positionSec >= (snapshot.durationSec * 0.95).toInt()),
            )
        }
        if (device != null && sendStopToTv) {
            runCatching {
                sendAvTransportAction(
                    controlUrl = device.avTransportControlUrl,
                    action = "Stop",
                    bodyXml = "<InstanceID>0</InstanceID>",
                )
            }
        }
        BestCineCastPlatform.stopLocalStreamProxy()
        if (media?.isP2pSource == true && !_isPlayerCastOverlayVisible.value) {
            runCatching { P2pStreamingEngine.stopStream() }
        }
        lastKnownPositionSec = 0
        lastSeekTimestampMs = 0L
        _state.update {
            it.copy(
                activeDevice = null,
                activeMedia = null,
                isConnecting = false,
                isLoadingNextEpisode = false,
                isPlayingOnTv = false,
                positionSec = 0,
                durationSec = 0,
                statusMessage = preserveStatus,
                errorMessage = preserveError,
            )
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

    private suspend fun fetchTransportInfo(controlUrl: String): DlnaTransportInfo? = runCatching {
        val envelope = """
            <?xml version="1.0" encoding="utf-8"?>
            <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
              <s:Body>
                <u:GetTransportInfo xmlns:u="$AV_TRANSPORT_SERVICE">
                  <InstanceID>0</InstanceID>
                </u:GetTransportInfo>
              </s:Body>
            </s:Envelope>
        """.trimIndent()
        val resp = httpClient.post(controlUrl) {
            contentType(ContentType.Text.Xml.withParameter("charset", "utf-8"))
            header("SOAPACTION", "\"$AV_TRANSPORT_SERVICE#GetTransportInfo\"")
            setBody(envelope)
        }
        if (!resp.status.isSuccess()) return@runCatching null
        val xml = resp.bodyAsText()
        val state = extractXmlTag(xml, "CurrentTransportState")?.trim()?.takeIf { it.isNotEmpty() }
        val status = extractXmlTag(xml, "CurrentTransportStatus")?.trim()?.takeIf { it.isNotEmpty() }
        if (state == null && status == null) return@runCatching null
        DlnaTransportInfo(state = state, status = status)
    }.getOrNull()

    private suspend fun fetchTransportState(controlUrl: String): String? =
        fetchTransportInfo(controlUrl)?.state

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
