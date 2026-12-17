package com.nuvio.app.bestcine

import androidx.compose.ui.graphics.Color

/**
 * Identidade visual e configurações centrais do fork BestCine.
 * Mantido em pacote isolado para facilitar futuros merges com o upstream do Nuvio.
 */
object BestCineBranding {
    const val APP_NAME = "BestCine"

    /**
     * URL base do servidor injetada exclusivamente em tempo de build via local.properties / GitHub Secrets
     * (`BESTCINE_SERVER_URL`), mantendo o código-fonte público livre de endereços fixos.
     */
    val PRODUCTION_BASE_URL: String
        get() = BestCineClientConfig.SERVER_BASE_URL.trim().trimEnd('/')

    val PRODUCTION_HOST: String
        get() = PRODUCTION_BASE_URL
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore("/")

    /**
     * Repositório GitHub padrão usado pelo sistema de atualização automática (GitHub Releases).
     * Basta alterar o owner/repo para a sua conta GitHub quando subir o repositório,
     * ou redirecionar via `${PRODUCTION_BASE_URL}/api/app/releases`.
     */
    const val GITHUB_UPDATE_OWNER = "BestCine"
    const val GITHUB_UPDATE_REPO = "BestCine"

    val PrimaryBlue = Color(0xFF1E6BFF)
    val PrimaryBlueBright = Color(0xFF4299FF)
    val DeepNightBackground = Color(0xFF0B0F17)

    val AuthGradientLarge: Array<Pair<Float, Color>> = arrayOf(
        0f to Color(0xFF151C28),
        0.22f to Color(0xFF101520),
        0.52f to Color(0xFF0B0F17),
        1f to Color(0xFF080B12),
    )

    val AuthGradientMobile: Array<Pair<Float, Color>> = arrayOf(
        0f to Color(0xFF151C28),
        0.26f to Color(0xFF101520),
        0.58f to Color(0xFF0B0F17),
        1f to Color(0xFF080B12),
    )
}
