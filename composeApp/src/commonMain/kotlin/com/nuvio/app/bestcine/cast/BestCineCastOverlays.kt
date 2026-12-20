package com.nuvio.app.bestcine.cast

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.bestcine.BestCineBranding
import com.nuvio.app.core.ui.NuvioLoadingIndicator
import com.nuvio.app.isDesktop

/**
 * Tela de bloqueio exibida no lugar do player local (em Filmes/Séries e TV Ao Vivo)
 * enquanto há transmissão DLNA ativa na Smart TV:
 * - Impede reprodução simultânea no celular/PC e na TV;
 * - Permite reabrir os controles DLNA (volume, avançar/voltar, trocar TV) com 1 toque;
 * - Oferece ações diretas de Pausar/Reproduzir e Parar transmissão.
 */
@Composable
fun BestCineCastPlayerLockOverlay(
    castState: BestCineCastState,
    fallbackTitle: String = "",
    compact: Boolean = false,
    pendingSwitchLabel: String? = null,
    onConfirmSwitch: (() -> Unit)? = null,
    onOpenControls: () -> Unit,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    DisposableEffect(Unit) {
        BestCineCastController.registerPlayerCastOverlay()
        onDispose {
            BestCineCastController.unregisterPlayerCastOverlay()
        }
    }

    val safePadding = if (compact) PaddingValues(0.dp) else WindowInsets.safeDrawing.asPaddingValues()
    val deviceName = castState.activeDevice?.friendlyName ?: "Smart TV"
    val mediaTitle = castState.activeMedia?.title?.takeIf { it.isNotBlank() } ?: fallbackTitle

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF0E172A),
                        Color(0xFF070C17),
                        Color(0xFF050810),
                    ),
                ),
            )
            .clickable(onClick = onOpenControls),
    ) {
        // Botão Voltar no canto superior esquerdo (para sair do player de Filmes/Séries sem derrubar a TV)
        if (onBack != null) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(safePadding)
                    .padding(14.dp)
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.10f))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Voltar",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        val hasPendingSwitch = !pendingSwitchLabel.isNullOrBlank() && onConfirmSwitch != null && !castState.isConnecting
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .widthIn(max = 460.dp)
                .padding(horizontal = if (compact) 14.dp else 24.dp, vertical = if (compact) 8.dp else 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (compact) (if (hasPendingSwitch) 6.dp else 8.dp) else 14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(if (compact) (if (hasPendingSwitch) 38.dp else 46.dp) else 64.dp)
                    .clip(RoundedCornerShape(if (compact) 12.dp else 20.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                BestCineBranding.PrimaryBlueBright,
                                BestCineBranding.PrimaryBlue,
                            ),
                        ),
                    )
                    .border(1.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(if (compact) 12.dp else 20.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (castState.isConnecting || castState.isLoadingNextEpisode) {
                    NuvioLoadingIndicator(size = if (compact) 20.dp else 28.dp, color = Color.White)
                } else {
                    Icon(
                        imageVector = Icons.Rounded.CastConnected,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(if (compact) (if (hasPendingSwitch) 20.dp else 24.dp) else 32.dp),
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = when {
                        castState.isConnecting || castState.isLoadingNextEpisode ->
                            castState.statusMessage ?: "Conectando à TV..."
                        else ->
                            "Transmitindo para $deviceName"
                    },
                    style = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                if (mediaTitle.isNotBlank()) {
                    Text(
                        text = mediaTitle,
                        style = if (compact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
                        color = Color(0xFF93C5FD),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (!compact && !castState.errorMessage.isNullOrBlank()) {
                    Text(
                        text = castState.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFFCA5A5),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (!castState.isConnecting) {
                if (hasPendingSwitch) {
                    Button(
                        onClick = onConfirmSwitch!!,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = if (compact) 12.dp else 16.dp, vertical = 6.dp),
                        modifier = Modifier.height(if (compact) 34.dp else 40.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF059669),
                            contentColor = Color.White,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Cast,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Enviar ${pendingSwitchLabel!!}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (!compact && castState.activeMedia?.isLive != true && castState.durationSec > 0) {
                    BestCineCastSeekBar(
                        positionSec = castState.positionSec,
                        durationSec = castState.durationSec,
                        onSeekFinished = { targetSec ->
                            BestCineCastController.seekToSeconds(targetSec)
                        },
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = { BestCineCastController.togglePlayPause() },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = if (compact) 10.dp else 14.dp, vertical = 6.dp),
                        modifier = Modifier.height(if (compact) 34.dp else 40.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BestCineBranding.PrimaryBlue,
                            contentColor = Color.White,
                        ),
                    ) {
                        Icon(
                            imageVector = if (castState.isPlayingOnTv) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = if (castState.isPlayingOnTv) "Pausar" else "Reproduzir",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }

                    OutlinedButton(
                        onClick = onOpenControls,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = if (compact) 10.dp else 14.dp, vertical = 6.dp),
                        modifier = Modifier.height(if (compact) 34.dp else 40.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "Controles",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }

                    Button(
                        onClick = { BestCineCastController.stopCasting() },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = if (compact) 10.dp else 14.dp, vertical = 6.dp),
                        modifier = Modifier.height(if (compact) 34.dp else 40.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFDC2626),
                            contentColor = Color.White,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Stop,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        if (!compact) {
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "Parar",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }

                val nextEp = castState.nextEpisode
                if (!compact && nextEp != null) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = { BestCineCastController.playNextEpisodeOnTv(triggeredAutomatically = false) },
                            enabled = !castState.isLoadingNextEpisode,
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            modifier = Modifier.height(36.dp),
                            border = BorderStroke(
                                1.dp,
                                BestCineBranding.PrimaryBlueBright.copy(alpha = 0.55f),
                            ),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = BestCineBranding.PrimaryBlue.copy(alpha = 0.20f),
                                contentColor = Color.White,
                            ),
                        ) {
                            if (castState.isLoadingNextEpisode) {
                                NuvioLoadingIndicator(size = 15.dp, color = Color.White)
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.SkipNext,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = if (castState.isLoadingNextEpisode) {
                                    "Carregando ${nextEp.displayLabel}..."
                                } else {
                                    "Próximo (${nextEp.displayLabel})"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }

                        val autoActive = castState.autoPlayNextEpisode
                        Surface(
                            onClick = { BestCineCastController.toggleAutoPlayNextEpisode() },
                            shape = CircleShape,
                            color = if (autoActive) {
                                BestCineBranding.PrimaryBlue.copy(alpha = 0.32f)
                            } else {
                                Color.White.copy(alpha = 0.07f)
                            },
                            border = BorderStroke(
                                1.dp,
                                if (autoActive) {
                                    BestCineBranding.PrimaryBlueBright.copy(alpha = 0.70f)
                                } else {
                                    Color.White.copy(alpha = 0.16f)
                                },
                            ),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Autorenew,
                                    contentDescription = null,
                                    tint = if (autoActive) Color(0xFF93C5FD) else Color(0xFF94A3B8),
                                    modifier = Modifier.size(15.dp),
                                )
                                Text(
                                    text = if (autoActive) "Auto: ON" else "Auto: OFF",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (autoActive) Color.White else Color(0xFFCBD5E1),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Mini-barra flutuante global (estilo YouTube/Netflix) exibida quando o usuário sai do player
 * e navega pela Home/Catálogos/Busca enquanto a transmissão DLNA continua passando na TV.
 * Garante que o controle DLNA possa SEMPRE ser reaberto de qualquer tela!
 */
/**
 * Pílula compacta integrada na barra superior do Desktop (Windows/macOS/Linux):
 * exibe o status do DLNA ao lado dos botões de Tela Cheia e Perfil sem cobrir nenhuma lista ou tela.
 */
@Composable
fun BestCineDesktopTopBarCastPill(
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    DisposableEffect(Unit) {
        BestCineCastController.registerDesktopTopBarVisible()
        onDispose {
            BestCineCastController.unregisterDesktopTopBarVisible()
        }
    }

    val castState by BestCineCastController.state.collectAsStateWithLifecycle()
    var showCastDialog by remember { mutableStateOf(false) }
    val active = castState.isCasting || castState.isConnecting

    AnimatedVisibility(
        visible = active,
        enter = fadeIn(tween(180)) + scaleIn(tween(180), initialScale = 0.92f),
        exit = fadeOut(tween(150)) + scaleOut(tween(150), targetScale = 0.92f),
        modifier = modifier,
    ) {
        val pillShape = RoundedCornerShape(999.dp)
        val interaction = remember { MutableInteractionSource() }
        val hovered by interaction.collectIsHoveredAsState()
        val label = castState.activeMedia?.title?.takeIf { it.isNotBlank() }
            ?: castState.activeDevice?.friendlyName
            ?: "TV"

        Row(
            modifier = Modifier
                .height(36.dp)
                .clip(pillShape)
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            BestCineBranding.PrimaryBlue.copy(alpha = if (hovered) 0.42f else 0.28f),
                            Color(0xFF0E1A30).copy(alpha = if (hovered) 0.95f else 0.88f),
                        ),
                    ),
                )
                .border(
                    width = 1.dp,
                    color = BestCineBranding.PrimaryBlueBright.copy(alpha = 0.55f),
                    shape = pillShape,
                )
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    onClick = { showCastDialog = true },
                )
                .padding(start = 6.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(BestCineBranding.PrimaryBlue),
                contentAlignment = Alignment.Center,
            ) {
                if (castState.isConnecting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(13.dp),
                        strokeWidth = 1.8.dp,
                        color = Color.White,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.CastConnected,
                        contentDescription = "Controles DLNA",
                        tint = Color.White,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }

            if (!compact) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 156.dp),
                )
            }

            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.12f))
                    .clickable { BestCineCastController.togglePlayPause() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (castState.isPlayingOnTv) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (castState.isPlayingOnTv) "Pausar na TV" else "Reproduzir na TV",
                    tint = Color.White,
                    modifier = Modifier.size(14.dp),
                )
            }

            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFDC2626).copy(alpha = 0.85f))
                    .clickable { BestCineCastController.stopCasting() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Stop,
                    contentDescription = "Parar transmissão",
                    tint = Color.White,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
    }

    BestCineCastDialog(
        visible = showCastDialog,
        media = castState.activeMedia,
        onDismiss = { showCastDialog = false },
    )
}

/**
 * Indicador global compacto de DLNA (Opção A):
 * - No Desktop com barra superior visível: oculta completamente (o chip nativo já está na barra superior).
 * - No Desktop sem barra superior (Detalhes/Fontes): chip discreto no canto superior direito (nunca cobre listas).
 * - No Android/iOS: pílula compacta retrátil no canto inferior direito que encolhe para uma bolha de 46dp com 1 toque.
 */
@Composable
fun BoxScope.BestCineGlobalCastMiniBar() {
    val castState by BestCineCastController.state.collectAsStateWithLifecycle()
    val overlayVisible by BestCineCastController.isPlayerCastOverlayVisible.collectAsStateWithLifecycle()
    val desktopTopBarVisible by BestCineCastController.isDesktopTopBarVisible.collectAsStateWithLifecycle()
    var showCastDialog by remember { mutableStateOf(false) }
    var collapsedToBubble by remember(castState.activeDevice?.id) { mutableStateOf(false) }

    val active = castState.isCasting || castState.isConnecting
    val showFloatingChip = active && !overlayVisible && !(isDesktop && desktopTopBarVisible)
    val navPadding = WindowInsets.navigationBars.asPaddingValues()
    val statusPadding = WindowInsets.statusBars.asPaddingValues()

    AnimatedVisibility(
        visible = showFloatingChip,
        enter = fadeIn(tween(180)) + scaleIn(tween(180), initialScale = 0.90f),
        exit = fadeOut(tween(150)) + scaleOut(tween(150), targetScale = 0.90f),
        modifier = if (isDesktop) {
            Modifier
                .align(Alignment.TopEnd)
                .padding(top = 8.dp, end = 20.dp)
        } else {
            Modifier
                .align(Alignment.BottomEnd)
                .padding(navPadding)
                .padding(
                    end = 14.dp,
                    bottom = 86.dp,
                    top = statusPadding.calculateTopPadding(),
                )
        },
    ) {
        AnimatedContent(
            targetState = collapsedToBubble,
            transitionSpec = {
                (fadeIn(tween(180)) + scaleIn(tween(180), initialScale = 0.88f))
                    .togetherWith(fadeOut(tween(140)) + scaleOut(tween(140), targetScale = 0.88f))
            },
            label = "bestcine_cast_floating_mode",
        ) { isBubble ->
            if (isBubble) {
                Surface(
                    onClick = { collapsedToBubble = false },
                    shape = CircleShape,
                    color = BestCineBranding.PrimaryBlue,
                    border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.45f)),
                    shadowElevation = 14.dp,
                    modifier = Modifier.size(if (isDesktop) 38.dp else 46.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (castState.isConnecting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = Color.White,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.CastConnected,
                                contentDescription = "Expandir controle DLNA",
                                tint = Color.White,
                                modifier = Modifier.size(if (isDesktop) 19.dp else 22.dp),
                            )
                        }
                    }
                }
            } else {
                val pillShape = RoundedCornerShape(999.dp)
                val titleText = castState.activeMedia?.title?.takeIf { it.isNotBlank() }
                    ?: castState.activeDevice?.friendlyName
                    ?: "TV"
                Surface(
                    onClick = { showCastDialog = true },
                    shape = pillShape,
                    color = Color(0xFF0E182B).copy(alpha = 0.94f),
                    border = BorderStroke(1.dp, BestCineBranding.PrimaryBlueBright.copy(alpha = 0.52f)),
                    shadowElevation = 16.dp,
                    modifier = if (isDesktop) Modifier.height(38.dp) else Modifier,
                ) {
                    Row(
                        modifier = Modifier
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        BestCineBranding.PrimaryBlue.copy(alpha = 0.28f),
                                        Color(0xFF0E182B).copy(alpha = 0.92f),
                                    ),
                                ),
                            )
                            .padding(
                                start = if (isDesktop) 5.dp else 6.dp,
                                end = if (isDesktop) 5.dp else 6.dp,
                                top = if (isDesktop) 2.dp else 6.dp,
                                bottom = if (isDesktop) 2.dp else 6.dp,
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(if (isDesktop) 7.dp else 8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(if (isDesktop) 26.dp else 32.dp)
                                .clip(CircleShape)
                                .background(BestCineBranding.PrimaryBlue),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (castState.isConnecting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = Color.White,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.CastConnected,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(if (isDesktop) 15.dp else 17.dp),
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.widthIn(max = if (isDesktop) 168.dp else 132.dp),
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                text = titleText,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontSize = if (isDesktop) 11.5.sp else 12.5.sp,
                                    lineHeight = if (isDesktop) 13.sp else 15.sp,
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = castState.activeDevice?.friendlyName ?: "TV DLNA",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = if (isDesktop) 10.sp else 10.5.sp,
                                    lineHeight = if (isDesktop) 11.5.sp else 13.sp,
                                ),
                                color = Color(0xFF93C5FD),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Box(
                            modifier = Modifier
                                .size(if (isDesktop) 26.dp else 30.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.12f))
                                .clickable { BestCineCastController.togglePlayPause() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (castState.isPlayingOnTv) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (castState.isPlayingOnTv) "Pausar na TV" else "Reproduzir na TV",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                        }

                        Box(
                            modifier = Modifier
                                .size(if (isDesktop) 26.dp else 30.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFDC2626).copy(alpha = 0.85f))
                                .clickable { BestCineCastController.stopCasting() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Stop,
                                contentDescription = "Parar transmissão",
                                tint = Color.White,
                                modifier = Modifier.size(15.dp),
                            )
                        }

                        Box(
                            modifier = Modifier
                                .size(if (isDesktop) 24.dp else 28.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.08f))
                                .clickable { collapsedToBubble = true },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "Recolher controle DLNA",
                                tint = Color.White.copy(alpha = 0.80f),
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    BestCineCastDialog(
        visible = showCastDialog,
        media = castState.activeMedia,
        onDismiss = { showCastDialog = false },
    )
}
