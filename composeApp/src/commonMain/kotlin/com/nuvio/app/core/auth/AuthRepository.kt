package com.nuvio.app.core.auth

import co.touchlab.kermit.Logger
import com.nuvio.app.bestcine.BestCineAccountRepository
import com.nuvio.app.bestcine.BestCineSession
import com.nuvio.app.core.network.SupabaseProvider
import com.nuvio.app.core.storage.LocalAccountDataCleaner
import com.nuvio.app.core.sync.SyncManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private const val KEY_HAD_ACCOUNT_SESSION = "had_account_session"
private const val KEY_SIGNED_OUT_NOTICE = "signed_out_notice"

object AuthRepository {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val log = Logger.withTag("AuthRepository")

    private val _state = MutableStateFlow<AuthState>(AuthState.Loading)
    val state: StateFlow<AuthState> = _state.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private var initialized = false
    private var accountObserverJob: Job? = null
    private var lastSyncedSignature: String? = null

    fun initialize() {
        if (initialized) return
        initialized = true

        BestCineAccountRepository.ensureLoaded()
        // Limpa eventual sessão legada externa para evitar refresh residual
        runCatching { AuthStorage.clearSupabaseSessionJson() }
        runCatching { AuthStorage.saveFlag(KEY_SIGNED_OUT_NOTICE, false) }

        applyBestCineSession(BestCineAccountRepository.state.value.session)

        accountObserverJob = scope.launch {
            BestCineAccountRepository.state.collect { bestCineState ->
                applyBestCineSession(bestCineState.session)
            }
        }
    }

    internal fun bestCineSyncOwnerId(session: BestCineSession): String {
        val uid = session.user.id
        if (uid > 0L) return "bc_$uid"
        val cleanToken = session.user.tokenInstalacao.trim()
        return if (cleanToken.isNotBlank()) "bc_${cleanToken.take(24)}" else "bestcine-local-user"
    }

    private fun applyBestCineSession(session: BestCineSession?) {
        if (session != null && session.user.tokenInstalacao.trim().startsWith("bc_") && !session.user.isBanned) {
            val ownerId = bestCineSyncOwnerId(session)
            val signature = "${session.normalizedBaseUrl}|${session.user.tokenInstalacao.trim()}"
            if (lastSyncedSignature != null && lastSyncedSignature != signature) {
                SyncManager.cancelAccountSync()
                SupabaseProvider.invalidateClient()
            }
            lastSyncedSignature = signature
            AuthStorage.clearAnonymousUserId()
            AuthStorage.saveFlag(KEY_HAD_ACCOUNT_SESSION, true)
            AuthStorage.saveFlag(KEY_SIGNED_OUT_NOTICE, false)
            _error.value = null
            val targetState = AuthState.Authenticated(
                userId = ownerId,
                email = session.user.email.takeIf { it.isNotBlank() } ?: session.user.nome.takeIf { it.isNotBlank() },
                isAnonymous = false,
            )
            if (_state.value != targetState) {
                _state.value = targetState
            }
            return
        }

        if (lastSyncedSignature != null) {
            SyncManager.cancelAccountSync()
            SupabaseProvider.invalidateClient()
            lastSyncedSignature = null
        }
        AuthStorage.saveFlag(KEY_HAD_ACCOUNT_SESSION, false)
        _state.value = AuthState.Unauthenticated
    }

    fun signInAnonymously() {
        _error.value = null
        val currentSession = BestCineAccountRepository.state.value.session
        if (currentSession != null && currentSession.user.tokenInstalacao.trim().startsWith("bc_") && !currentSession.user.isBanned) {
            applyBestCineSession(currentSession)
            return
        }
        val userId = AuthStorage.loadAnonymousUserId()?.takeIf { it.isNotBlank() }
            ?: "bestcine-local-user"
        AuthStorage.saveAnonymousUserId(userId)
        _state.value = AuthState.Authenticated(
            userId = userId,
            email = null,
            isAnonymous = true,
        )
    }

    fun clearError() {
        _error.value = null
    }

    fun isNuvioBackendConfigured(): Boolean =
        SupabaseProvider.isNativeSyncConfigured()

    fun hasStoredNuvioTrackingSession(): Boolean =
        BestCineAccountRepository.state.value.isConnected

    fun prepareForNuvioTrackingSignIn() {
        _error.value = null
    }

    fun markNuvioTrackingSessionImported(userId: String, email: String?) {
        applyBestCineSession(BestCineAccountRepository.state.value.session)
    }

    fun restoreAnonymousIfNotAuthenticated() {
        applyBestCineSession(BestCineAccountRepository.state.value.session)
    }

    suspend fun connectNuvioTrackingWithEmail(
        email: String,
        password: String,
        isSignUp: Boolean,
    ): Result<String?> = Result.failure(
        IllegalStateException("A sincronização agora é nativa e automática pela sua Conta BestCine."),
    )

    suspend fun disconnectNuvioTrackingAccount(): Result<Unit> = Result.success(Unit)

    suspend fun signUpWithEmail(email: String, password: String): Result<Unit> =
        Result.failure(IllegalStateException("Use sua Conta BestCine para autenticar."))

    suspend fun signInWithEmail(email: String, password: String): Result<Unit> =
        Result.failure(IllegalStateException("Use sua Conta BestCine para autenticar."))

    suspend fun signOut(): Result<Unit> {
        _error.value = null
        SyncManager.cancelAccountSync()
        SupabaseProvider.invalidateClient()
        lastSyncedSignature = null
        AuthStorage.saveFlag(KEY_HAD_ACCOUNT_SESSION, false)
        AuthStorage.saveFlag(KEY_SIGNED_OUT_NOTICE, false)
        AuthStorage.clearAnonymousUserId()
        AuthStorage.clearSupabaseSessionJson()
        runCatching { LocalAccountDataCleaner.wipe() }
        _state.value = AuthState.Unauthenticated
        return Result.success(Unit)
    }

    suspend fun prepareForServerSwitch(): Result<Unit> {
        _error.value = null
        SyncManager.cancelAccountSync()
        SupabaseProvider.invalidateClient()
        return Result.success(Unit)
    }

    fun reinitialize() {
        accountObserverJob?.cancel()
        accountObserverJob = null
        initialized = false
        lastSyncedSignature = null
        _state.value = AuthState.Loading
        initialize()
    }

    suspend fun signOutIfSessionInvalid(error: Throwable, source: String): Boolean {
        // No Sync Nativo BestCine, nunca apaga dados locais por erro transitório de rede/503.
        // Se for 401 real (conta banida/token revogado), revalida o status da conta BestCine.
        if (error.isInvalidSessionError()) {
            log.w(error) { "$source retornou 401 no Sync BestCine; revalidando status da conta BestCine" }
            scope.launch {
                runCatching {
                    BestCineAccountRepository.refreshAccountStatus(triggerManifestSyncOnPlanChange = false)
                }
            }
        }
        return false
    }

    suspend fun deleteAccount(): Result<Unit> =
        Result.failure(IllegalStateException("Gerencie sua conta diretamente pelo painel do BestCine."))
}
