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

    fun onSample(
        transport: DlnaTransportInfo?,
        nowMs: Long,
        positionSec: Int = 0,
        durationSec: Int = 0,
        withinSeekGracePeriod: Boolean = false,
    ): DlnaMonitorOutcome {
        if (positionSec > maxObservedPositionSec) maxObservedPositionSec = positionSec
        if (durationSec > maxObservedDurationSec) maxObservedDurationSec = durationSec

        // Falha pontual de rede/SOAP ao consultar a TV não deve derrubar a sessão
        if (transport == null) return DlnaMonitorOutcome.KeepPlaying

        val state = transport.state?.trim()?.uppercase().orEmpty()
        val status = transport.status?.trim()?.uppercase().orEmpty()

        val hasErrorStatus = status.isNotEmpty() &&
            status != "OK" &&
            (status.contains("ERROR") || status.contains("FAIL") || status.contains("UNSUPPORTED"))

        if (hasErrorStatus) {
            consecutiveErrorStatusPolls++
            val stateIsStopped = state == "STOPPED" || state == "NO_MEDIA_PRESENT" || state.isEmpty()
            if (stateIsStopped || consecutiveErrorStatusPolls >= 2) {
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

                consecutiveStoppedPolls++
                if (consecutiveStoppedPolls < REQUIRED_STOPPED_POLLS) {
                    return DlnaMonitorOutcome.KeepPlaying
                }

                val playedSinceMs = sawPlayingAtMs
                val failedBeforeStablePlayback = playedSinceMs == null ||
                    ((nowMs - playedSinceMs) < EARLY_FAILURE_PLAYING_MS && maxObservedPositionSec < 5)

                if (failedBeforeStablePlayback) {
                    return DlnaMonitorOutcome.PlaybackFailed(CODEC_OR_FORMAT_ERROR_MESSAGE)
                }

                val completedVod = !isLive &&
                    maxObservedDurationSec >= MIN_COMPLETED_DURATION_SEC &&
                    maxObservedPositionSec >= (maxObservedDurationSec * COMPLETED_FRACTION).toInt()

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
        const val REQUIRED_STOPPED_POLLS = 2
        const val MIN_COMPLETED_DURATION_SEC = 60
        const val COMPLETED_FRACTION = 0.92
        const val CODEC_OR_FORMAT_ERROR_MESSAGE =
            "A TV não conseguiu reproduzir este vídeo (formato ou codec não suportado)."
    }
}
