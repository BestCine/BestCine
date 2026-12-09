package com.nuvio.app.bestcine.cast

/**
 * Regras puras para retomada segura de reprodução (Continuar assistindo) no DLNA.
 *
 * - Evita Seek desnecessário no início (< 10s) ou nos créditos finais (>= 92% ou últimos 20s).
 * - Só dispara o Seek quando a TV sai de TRANSITIONING e confirma estado PLAYING (ou RelTime/duração válidos).
 * - Confirma se a TV realmente pulou para próximo do minuto alvo (tolerando snap de keyframe).
 */
internal object BestCineCastResumeHelper {
    const val MIN_RESUME_SEC = 10
    const val MAX_RESUME_FRACTION = 0.92
    const val END_SAFETY_MARGIN_SEC = 20
    const val SEEK_CONFIRM_TOLERANCE_SEC = 18
    const val SEEK_FORWARD_DRIFT_TOLERANCE_SEC = 45

    /**
     * Escolhe a melhor posição inicial em milissegundos ao abrir o DLNA no player:
     * 1) Se o player local já está em >= 10s (inclusive após scrub do usuário), usa a posição atual.
     * 2) Senão, se o player tinha um `activeInitialPositionMs` pendente (usuário clicou DLNA rápido), usa-o.
     * 3) Senão, usa o progresso salvo no repositório (desde que não esteja concluído nem nos créditos).
     */
    fun resolveInitialCastPositionMs(
        displayedPositionMs: Long,
        activeInitialPositionMs: Long,
        savedEntryPositionMs: Long,
        savedEntryDurationMs: Long,
        savedEntryCompleted: Boolean,
        knownDurationMs: Long = 0L,
    ): Long {
        val minMs = MIN_RESUME_SEC * 1000L
        val effectiveDurationSec = (knownDurationMs.takeIf { it > 0L } ?: savedEntryDurationMs)
            .coerceAtLeast(0L)
            .let { (it / 1000L).toInt() }

        if (displayedPositionMs >= minMs) {
            return if (isTooCloseToEnd((displayedPositionMs / 1000L).toInt(), effectiveDurationSec)) {
                0L
            } else {
                displayedPositionMs
            }
        }
        if (activeInitialPositionMs >= minMs) {
            return if (isTooCloseToEnd((activeInitialPositionMs / 1000L).toInt(), effectiveDurationSec)) {
                0L
            } else {
                activeInitialPositionMs
            }
        }
        if (!savedEntryCompleted && savedEntryPositionMs >= minMs) {
            val savedSec = (savedEntryPositionMs / 1000L).toInt()
            if (!isTooCloseToEnd(savedSec, effectiveDurationSec)) {
                return savedEntryPositionMs
            }
        }
        return 0L
    }

    /**
     * Resolve o alvo final em segundos para o Seek inicial na TV DLNA.
     * Retorna 0 quando não deve fazer Seek (início, concluído ou duração ainda desconhecida para fração).
     */
    fun resolveResumeTargetSeconds(
        startPositionMs: Long,
        startProgressFraction: Float?,
        knownDurationSec: Int,
    ): Int {
        val posSec = (startPositionMs / 1000L).toInt().coerceAtLeast(0)
        if (posSec >= MIN_RESUME_SEC) {
            if (isTooCloseToEnd(posSec, knownDurationSec)) return 0
            return posSec
        }
        val fraction = startProgressFraction?.takeIf { it.isFinite() && it > 0f }?.coerceIn(0f, 1f)
            ?: return 0
        if (fraction.toDouble() >= MAX_RESUME_FRACTION) return 0
        if (knownDurationSec < 60) return 0
        val targetSec = (knownDurationSec.toDouble() * fraction.toDouble()).toInt()
        if (targetSec < MIN_RESUME_SEC || isTooCloseToEnd(targetSec, knownDurationSec)) return 0
        return targetSec
    }

    fun isTvReadyForInitialSeek(
        transportState: String?,
        positionSec: Int,
        durationSec: Int,
    ): Boolean {
        val state = transportState?.trim()?.uppercase()
        if (!state.isNullOrEmpty()) {
            return state == "PLAYING"
        }
        return positionSec > 0 || durationSec >= 60
    }

    fun hasTvLandedNearTarget(tvPositionSec: Int, targetSec: Int): Boolean {
        if (targetSec < MIN_RESUME_SEC || tvPositionSec < 0) return false
        val minAccepted = (targetSec - SEEK_CONFIRM_TOLERANCE_SEC).coerceAtLeast(MIN_RESUME_SEC)
        val maxAccepted = targetSec + SEEK_FORWARD_DRIFT_TOLERANCE_SEC
        return tvPositionSec in minAccepted..maxAccepted
    }

    private fun isTooCloseToEnd(positionSec: Int, durationSec: Int): Boolean {
        if (durationSec < 60) return false
        val maxByFraction = (durationSec.toDouble() * MAX_RESUME_FRACTION).toInt()
        val maxByMargin = (durationSec - END_SAFETY_MARGIN_SEC).coerceAtLeast(0)
        return positionSec >= maxByFraction || positionSec >= maxByMargin
    }
}
