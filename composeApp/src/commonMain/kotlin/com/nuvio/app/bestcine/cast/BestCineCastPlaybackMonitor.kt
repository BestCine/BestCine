package com.nuvio.app.bestcine.cast

/**
 * Resultado completo de uma consulta UPnP `GetTransportInfo`.
 */
data class DlnaTransportInfo(
    val state: String?,
    val status: String?,
)

sealed interface DlnaMonitorOutcome {
    data object KeepPlaying : DlnaMonitorOutcome
    data class PlaybackFailed(val reason: String) : DlnaMonitorOutcome
    data class PlaybackEnded(
        val completed: Boolean,
        val statusMessage: String,
    ) : DlnaMonitorOutcome
}

/**
 * Monitora as respostas de `GetTransportInfo` da Smart TV durante a transmissão DLNA
 * (tanto TV Ao Vivo quanto Filmes/Séries) para detectar de forma segura e sem falsos-positivos:
 *  - Rejeição de codec / formato pela TV (`ERROR_OCCURRED` ou queda para `STOPPED`/`NO_MEDIA_PRESENT`
 *    antes de estabilizar a reprodução);
 *  - Encerramento natural ou manual da reprodução pelo controle remoto da TV.
 */
class BestCineCastPlaybackMonitor(
    private val isLive: Boolean,
    private val startedAtMs: Long,
) {
    private var sawTransitioning: Boolean = false
    private var sawPlayingAtMs: Long? = null
    private var consecutiveStoppedPolls: Int = 0
    private var consecutiveErrorStatusPolls: Int = 0
    private var maxObservedPositionSec: Int = 0
    private var maxObservedDurationSec: Int = 0
    private var lastObservedPositionSec: Int = -1
    private var lastPositionAdvancedAtMs: Long = 0L

    fun onSample(
        transport: DlnaTransportInfo?,
        nowMs: Long,
        positionSec: Int = 0,
        durationSec: Int = 0,
        withinSeekGracePeriod: Boolean = false,
        proxyRecentlyActive: Boolean = false,
    ): DlnaMonitorOutcome {
        if (positionSec > maxObservedPositionSec) maxObservedPositionSec = positionSec
        if (durationSec > maxObservedDurationSec) maxObservedDurationSec = durationSec
        if (positionSec > 0) {
            if (lastObservedPositionSec >= 0 && positionSec > lastObservedPositionSec) {
                lastPositionAdvancedAtMs = nowMs
            }
            lastObservedPositionSec = positionSec
        }

        // Falha pontual de rede/SOAP ao consultar a TV não deve derrubar a sessão
        if (transport == null) return DlnaMonitorOutcome.KeepPlaying

        val state = transport.state?.trim()?.uppercase().orEmpty()
        val status = transport.status?.trim()?.uppercase().orEmpty()

        val playedSinceMs = sawPlayingAtMs
        val isPlaybackEstablished = playedSinceMs != null &&
            ((nowMs - playedSinceMs) >= EARLY_FAILURE_PLAYING_MS || maxObservedPositionSec >= 5)
        val positionRecentlyAdvanced = lastPositionAdvancedAtMs > 0L &&
            (nowMs - lastPositionAdvancedAtMs) in 0L..RECENT_ACTIVITY_GUARD_MS

        val hasErrorStatus = status.isNotEmpty() &&
            status != "OK" &&
            (status.contains("ERROR") || status.contains("FAIL") || status.contains("UNSUPPORTED"))

        if (hasErrorStatus) {
            if (isPlaybackEstablished && (proxyRecentlyActive || positionRecentlyAdvanced)) {
                consecutiveErrorStatusPolls = 0
                return DlnaMonitorOutcome.KeepPlaying
            }
            consecutiveErrorStatusPolls++
            val stateIsStopped = state == "STOPPED" || state == "NO_MEDIA_PRESENT" || state.isEmpty()
            val shouldFail = if (isPlaybackEstablished) {
                consecutiveErrorStatusPolls >= ESTABLISHED_ERROR_POLLS
            } else {
                stateIsStopped || consecutiveErrorStatusPolls >= 2
            }
            if (shouldFail) {
                return DlnaMonitorOutcome.PlaybackFailed(CODEC_OR_FORMAT_ERROR_MESSAGE)
            }
            return DlnaMonitorOutcome.KeepPlaying
        } else {
            consecutiveErrorStatusPolls = 0
        }

        when (state) {
            "PLAYING", "PAUSED_PLAYBACK", "PAUSED_RECORDING" -> {
                if (sawPlayingAtMs == null) {
                    sawPlayingAtMs = nowMs
                }
                consecutiveStoppedPolls = 0
                return DlnaMonitorOutcome.KeepPlaying
            }

            "TRANSITIONING" -> {
                sawTransitioning = true
                consecutiveStoppedPolls = 0
                return DlnaMonitorOutcome.KeepPlaying
            }

            "STOPPED", "NO_MEDIA_PRESENT" -> {
                if (withinSeekGracePeriod) {
                    consecutiveStoppedPolls = 0
                    return DlnaMonitorOutcome.KeepPlaying
                }

                val elapsedMs = (nowMs - startedAtMs).coerceAtLeast(0L)
                // Nos primeiros 5s após enviar Play, algumas TVs ainda reportam STOPPED antes de entrar em TRANSITIONING
                if (!sawTransitioning && sawPlayingAtMs == null && elapsedMs < STARTUP_STOPPED_GRACE_MS) {
                    return DlnaMonitorOutcome.KeepPlaying
                }

                val completedVod = !isLive &&
                    maxObservedDurationSec >= MIN_COMPLETED_DURATION_SEC &&
                    maxObservedPositionSec >= (maxObservedDurationSec * COMPLETED_FRACTION).toInt()

                // Após reprodução estabilizada (e antes do fim natural do vídeo), se a TV ainda está
                // puxando bytes do proxy local ou avançando o RelTime, trata STOPPED como oscilação
                // transitória de UPnP/rebuffer e nunca mata o proxy local no meio do filme/série.
                if (isPlaybackEstablished && !completedVod && (proxyRecentlyActive || positionRecentlyAdvanced)) {
                    consecutiveStoppedPolls = 0
                    return DlnaMonitorOutcome.KeepPlaying
                }

                val requiredPolls = when {
                    !isPlaybackEstablished -> REQUIRED_STOPPED_POLLS
                    completedVod -> REQUIRED_STOPPED_POLLS
                    else -> ESTABLISHED_STOPPED_POLLS
                }

                consecutiveStoppedPolls++
                if (consecutiveStoppedPolls < requiredPolls) {
                    return DlnaMonitorOutcome.KeepPlaying
                }

                if (!isPlaybackEstablished) {
                    return DlnaMonitorOutcome.PlaybackFailed(CODEC_OR_FORMAT_ERROR_MESSAGE)
                }

                return DlnaMonitorOutcome.PlaybackEnded(
                    completed = completedVod,
                    statusMessage = if (completedVod) {
                        "Reprodução concluída na TV."
                    } else {
                        "Reprodução encerrada na TV."
                    },
                )
            }

            else -> return DlnaMonitorOutcome.KeepPlaying
        }
    }

    companion object {
        const val STARTUP_STOPPED_GRACE_MS = 5_000L
        const val EARLY_FAILURE_PLAYING_MS = 4_000L
        const val RECENT_ACTIVITY_GUARD_MS = 12_000L
        const val REQUIRED_STOPPED_POLLS = 2
        const val ESTABLISHED_STOPPED_POLLS = 4
        const val ESTABLISHED_ERROR_POLLS = 3
        const val MIN_COMPLETED_DURATION_SEC = 60
        const val COMPLETED_FRACTION = 0.92
        const val CODEC_OR_FORMAT_ERROR_MESSAGE =
            "A TV não conseguiu reproduzir este vídeo (formato ou codec não suportado)."
    }
}
