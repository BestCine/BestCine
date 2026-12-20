package com.nuvio.app.bestcine

internal expect object BestCinePlatformStorage {
    fun loadSessionJson(): String?
    fun saveSessionJson(payload: String)
    fun clearSession()
    fun loadTvFavoriteChannelIds(profileId: Int = 1): Set<String>
    fun saveTvFavoriteChannelIds(profileId: Int = 1, ids: Set<String>)
    fun loadTvRecentChannelKeys(profileId: Int): List<String>
    fun saveTvRecentChannelKeys(profileId: Int, keys: List<String>)
    fun loadTvPreferredSourceMapJson(): String?
    fun saveTvPreferredSourceMapJson(payload: String)
}

internal expect object BestCinePlatformAuth {
    suspend fun launchGoogleLogin(baseUrl: String): BestCineAuthResult
    fun cancelPendingLogin()
}

internal expect fun bestCineCurrentTimeMillis(): Long
