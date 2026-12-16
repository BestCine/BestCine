package com.nuvio.app.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.bestcine.BestCineAccountRepository
import com.nuvio.app.core.auth.AuthRepository
import com.nuvio.app.core.auth.AuthState
import com.nuvio.app.core.sync.BestCineSyncBootstrap
import com.nuvio.app.core.ui.NuvioLoadingIndicator
import com.nuvio.app.core.ui.nuvio
import com.nuvio.app.features.library.LibraryRepository
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.watchprogress.WatchProgressSourceCoordinator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

private val BestCineSyncCardBrush = Brush.linearGradient(
    colors = listOf(Color(0xFF0E2A5C), Color(0xFF1953B5), Color(0xFF1D74D8)),
)
private val BestCineSyncErrorColor = Color(0xFFFFDAD6)

@Composable
internal fun NuvioAccountProviderCard(
    modifier: Modifier = Modifier,
) {
    val tokens = MaterialTheme.nuvio
    val scope = rememberCoroutineScope()
    val authState by AuthRepository.state.collectAsStateWithLifecycle()
    val bestCineState by remember {
        BestCineAccountRepository.ensureLoaded()
        BestCineAccountRepository.state
    }.collectAsStateWithLifecycle()
    val connectedAuth = (authState as? AuthState.Authenticated)?.takeIf { !it.isAnonymous }
    val isConnected = connectedAuth != null && bestCineState.isConnected

    var isSyncing by rememberSaveable { mutableStateOf(false) }
    var statusMessage by rememberSaveable { mutableStateOf<String?>(null) }
    var errorMessage by rememberSaveable { mutableStateOf<String?>(null) }

    Box(
        modifier = modifier
            .clip(tokens.shapes.card)
            .background(BestCineSyncCardBrush, tokens.shapes.card)
            .border(
                width = tokens.borders.hairline,
                color = Color.White.copy(alpha = 0.22f),
                shape = tokens.shapes.card,
            ),
    ) {
        Icon(
            imageVector = Icons.Rounded.Sync,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(12.dp)
                .size(144.dp)
                .alpha(0.08f),
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Sync,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(26.dp),
                )
                Text(
                    text = "Sincronização BestCine",
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                )
                Surface(
                    color = Color.White.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(999.dp),
                ) {
                    Text(
                        text = if (isConnected) "Ativo" else "Automático",
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            if (isConnected) {
                val userLabel = bestCineState.session?.user?.let { user ->
                    user.nome.takeIf { it.isNotBlank() } ?: user.email.takeIf { it.isNotBlank() }
                } ?: connectedAuth.email?.takeIf(String::isNotBlank)

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = userLabel?.let { "Sincronizando na conta $it" }
                            ?: "Sincronização nativa da Conta BestCine ativa",
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Perfis, Continuar assistindo, Assistidos, Biblioteca, Coleções, credenciais MDBList/TMDB e addons configurados são sincronizados automaticamente entre PC, celular e BestCine TV.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.82f),
                    )
                }

                val syncButtonEnabled = !isSyncing
                val syncButtonContentColor = if (syncButtonEnabled) Color(0xFF171717) else Color.White.copy(alpha = 0.7f)
                Button(
                    onClick = {
                        if (isSyncing) return@Button
                        scope.launch {
                            isSyncing = true
                            statusMessage = null
                            errorMessage = null
                            try {
                                withTimeout(30_000L) {
                                    val profileId = ProfileRepository.activeProfileId
                                    val serverReachable = BestCineSyncBootstrap.ensureBootstrapped(profileId)
                                    if (!serverReachable) {
                                        errorMessage = "Não foi possível conectar ao servidor de sincronização BestCine."
                                        return@withTimeout
                                    }
                                    ProfileRepository.pullProfiles()
                                    com.nuvio.app.features.addons.AddonRepository.pullFromServer(profileId)
                                    LibraryRepository.pullFromServer(profileId)
                                    com.nuvio.app.features.collection.CollectionSyncService.pullFromServer(profileId)
                                    runCatching {
                                        com.nuvio.app.core.sync.ProviderCredentialSync.syncFromRemote(profileId)
                                    }
                                    runCatching {
                                        com.nuvio.app.core.sync.ProfileSettingsSync.pull(profileId)
                                    }
                                    WatchProgressSourceCoordinator.refreshActiveSource(
                                        profileId = profileId,
                                        force = true,
                                    )
                                    statusMessage = "Sincronização BestCine concluída."
                                }
                            } catch (e: CancellationException) {
                                if (e is kotlinx.coroutines.TimeoutCancellationException) {
                                    errorMessage = "Tempo esgotado ao sincronizar. Tente novamente."
                                } else {
                                    throw e
                                }
                            } catch (e: Throwable) {
                                errorMessage = e.message ?: "Não foi possível sincronizar agora."
                            } finally {
                                isSyncing = false
                            }
                        }
                    },
                    enabled = syncButtonEnabled,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color(0xFF171717),
                        disabledContainerColor = Color.White.copy(alpha = 0.34f),
                        disabledContentColor = Color.White.copy(alpha = 0.7f),
                    ),
                ) {
                    if (isSyncing) {
                        NuvioLoadingIndicator(
                            color = syncButtonContentColor,
                            modifier = Modifier.size(18.dp),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Sync,
                            contentDescription = null,
                            tint = syncButtonContentColor,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isSyncing) "Sincronizando..." else "Sincronizar agora",
                        color = syncButtonContentColor,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            } else {
                Text(
                    text = "Entre na sua Conta BestCine para sincronizar automaticamente Perfis, Continuar assistindo, Assistidos, Biblioteca, Coleções e addons entre PC, celular e BestCine TV.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.84f),
                )
            }

            statusMessage?.takeIf(String::isNotBlank)?.let { msg ->
                BestCineSyncCardMessage(text = msg, isError = false)
            }
            errorMessage?.takeIf(String::isNotBlank)?.let { msg ->
                BestCineSyncCardMessage(text = msg, isError = true)
            }
        }
    }
}

@Composable
private fun BestCineSyncCardMessage(
    text: String,
    isError: Boolean,
) {
    Surface(
        color = if (isError) Color(0xFF6B1E1E).copy(alpha = 0.45f) else Color.White.copy(alpha = 0.14f),
        shape = RoundedCornerShape(10.dp),
    ) {
        Text(
            text = text,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            style = MaterialTheme.typography.bodySmall,
            color = if (isError) BestCineSyncErrorColor else Color.White,
        )
    }
}
