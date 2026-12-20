package com.nuvio.app.bestcine.cast

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.bestcine.BestCineBranding
import com.nuvio.app.core.ui.NuvioLoadingIndicator

@Composable
fun BestCineCastDialog(
    visible: Boolean,
    media: BestCineCastMedia?,
    onPauseLocalPlayback: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    if (!visible) return

    DisposableEffect(Unit) {
        BestCineCastController.registerCastDialogOpen()
        onDispose {
            BestCineCastController.unregisterCastDialogOpen()
        }
    }

    val castState by BestCineCastController.state.collectAsStateWithLifecycle()

    LaunchedEffect(visible) {
        if (visible && !castState.isCasting) {
            BestCineCastController.startDiscovery()
        }
    }

    val cardShape = RoundedCornerShape(24.dp)
    val cardBgBrush = Brush.verticalGradient(
        colors = listOf(
            Color(0xFF131D33),
            Color(0xFF0B1120),
            Color(0xFF080D18),
        ),
    )
    val cardBorderBrush = Brush.linearGradient(
        colors = listOf(
            BestCineBranding.PrimaryBlueBright.copy(alpha = 0.55f),
            Color.White.copy(alpha = 0.14f),
            BestCineBranding.PrimaryBlue.copy(alpha = 0.25f),
        ),
    )

    BestCineCastModalContainer(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .border(1.2.dp, cardBorderBrush, cardShape),
            shape = cardShape,
            color = Color.Transparent,
            shadowElevation = 28.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(cardBgBrush),
            ) {
                // ============================================================
                // CABEÇALHO PREMIUM COM GLOW AZUL BESTCINE
                // ============================================================
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    BestCineBranding.PrimaryBlue.copy(alpha = 0.22f),
                                    BestCineBranding.PrimaryBlueBright.copy(alpha = 0.08f),
                                    Color.Transparent,
                                ),
                            ),
                        )
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        // Ícone principal em squircle com gradiente BestCine
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    Brush.linearGradient(
                                        colors = listOf(
                                            BestCineBranding.PrimaryBlueBright,
                                            BestCineBranding.PrimaryBlue,
                                        ),
                                    ),
                                )
                                .border(
                                    1.dp,
                                    Color.White.copy(alpha = 0.28f),
                                    RoundedCornerShape(14.dp),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (castState.isCasting) Icons.Rounded.CastConnected else Icons.Rounded.Cast,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(23.dp),
                            )
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = "Transmitir para TV",
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                castState.isCasting -> Color(0xFF22C55E)
                                                castState.isScanning -> BestCineBranding.PrimaryBlueBright
                                                castState.devices.isNotEmpty() -> Color(0xFF38BDF8)
                                                else -> Color(0xFF64748B)
                                            },
                                        ),
                                )
                                Text(
                                    text = when {
                                        castState.isCasting -> "Conectado na rede local"
                                        castState.isScanning -> "Buscando Smart TVs no Wi-Fi..."
                                        castState.devices.size == 1 -> "1 Smart TV pronta na rede"
                                        castState.devices.size > 1 -> "${castState.devices.size} Smart TVs prontas na rede"
                                        else -> "DLNA • Rede Wi-Fi local"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFF94A3B8),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        // Botão circular de atualizar
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.08f))
                                .border(1.dp, Color.White.copy(alpha = 0.10f), CircleShape)
                                .clickable(enabled = !castState.isScanning) {
                                    BestCineCastController.startDiscovery()
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (castState.isScanning) {
                                NuvioLoadingIndicator(size = 16.dp, color = BestCineBranding.PrimaryBlueBright)
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Procurar TVs",
                                    tint = Color(0xFFE2E8F0),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }

                        // Botão circular de fechar
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.08f))
                                .border(1.dp, Color.White.copy(alpha = 0.10f), CircleShape)
                                .clickable(onClick = onDismiss),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Fechar",
                                tint = Color(0xFFCBD5E1),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.07f))

                // ============================================================
                // CORPO DO MODAL (SCROLL UNIFICADO — SUPORTA MUITAS TVs SEM CORTAR)
                // ============================================================
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    // Faixa do conteúdo selecionado ("Pronto para enviar")
                    if (media != null && media.title.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color.White.copy(alpha = 0.045f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = if (media.isLive) Icons.Rounded.LiveTv else Icons.Rounded.Movie,
                                    contentDescription = null,
                                    tint = if (media.isLive) Color(0xFFF87171) else BestCineBranding.PrimaryBlueBright,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = media.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color(0xFFF1F5F9),
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(
                                            if (media.isLive) {
                                                Color(0xFFEF4444).copy(alpha = 0.20f)
                                            } else {
                                                BestCineBranding.PrimaryBlue.copy(alpha = 0.22f)
                                            },
                                        )
                                        .border(
                                            1.dp,
                                            if (media.isLive) {
                                                Color(0xFFEF4444).copy(alpha = 0.45f)
                                            } else {
                                                BestCineBranding.PrimaryBlueBright.copy(alpha = 0.40f)
                                            },
                                            RoundedCornerShape(6.dp),
                                        )
                                        .padding(horizontal = 8.dp, vertical = 3.dp),
                                ) {
                                    Text(
                                        text = if (media.isLive) "AO VIVO" else "VÍDEO",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.6.sp,
                                        color = if (media.isLive) Color(0xFFFCA5A5) else Color(0xFF93C5FD),
                                    )
                                }
                            }
                        }
                    }

                    // Painel de controle remoto ativo quando já está transmitindo
                    val activeDevice = castState.activeDevice
                    if (castState.isCasting && activeDevice != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            BestCineBranding.PrimaryBlue.copy(alpha = 0.24f),
                                            BestCineBranding.PrimaryBlue.copy(alpha = 0.10f),
                                        ),
                                    ),
                                )
                                .border(
                                    1.dp,
                                    BestCineBranding.PrimaryBlueBright.copy(alpha = 0.45f),
                                    RoundedCornerShape(18.dp),
                                )
                                .padding(14.dp),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(RoundedCornerShape(11.dp))
                                            .background(BestCineBranding.PrimaryBlue.copy(alpha = 0.30f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Tv,
                                            contentDescription = null,
                                            tint = Color(0xFF93C5FD),
                                            modifier = Modifier.size(21.dp),
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = activeDevice.friendlyName,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = castState.statusMessage ?: "Transmitindo na TV",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Color(0xFF93C5FD),
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(Color(0xFF22C55E).copy(alpha = 0.18f))
                                            .border(1.dp, Color(0xFF22C55E).copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                                            .padding(horizontal = 9.dp, vertical = 3.dp),
                                    ) {
                                        Text(
                                            text = "ATIVA",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFF86EFAC),
                                        )
                                    }
                                }

                                // Barra de progresso arrastável (somente Filmes / Séries com duração)
                                if (castState.activeMedia?.isLive != true && castState.durationSec > 0) {
                                    BestCineCastSeekBar(
                                        positionSec = castState.positionSec,
                                        durationSec = castState.durationSec,
                                        onSeekFinished = { targetSec ->
                                            BestCineCastController.seekToSeconds(targetSec)
                                        },
                                    )
                                }

                                // Controles táteis de reprodução + volume
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (castState.activeMedia?.isLive != true) {
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clip(CircleShape)
                                                .background(Color.White.copy(alpha = 0.08f))
                                                .clickable { BestCineCastController.seekBySeconds(-15) },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Replay10,
                                                contentDescription = "Voltar 15 segundos",
                                                tint = Color.White,
                                                modifier = Modifier.size(21.dp),
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(12.dp))
                                    }

                                    Box(
                                        modifier = Modifier
                                            .size(52.dp)
                                            .clip(CircleShape)
                                            .background(
                                                Brush.linearGradient(
                                                    colors = listOf(
                                                        BestCineBranding.PrimaryBlueBright,
                                                        BestCineBranding.PrimaryBlue,
                                                    ),
                                                ),
                                            )
                                            .border(1.dp, Color.White.copy(alpha = 0.30f), CircleShape)
                                            .clickable { BestCineCastController.togglePlayPause() },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = if (castState.isPlayingOnTv) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                            contentDescription = if (castState.isPlayingOnTv) "Pausar na TV" else "Reproduzir na TV",
                                            tint = Color.White,
                                            modifier = Modifier.size(28.dp),
                                        )
                                    }

                                    if (castState.activeMedia?.isLive != true) {
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clip(CircleShape)
                                                .background(Color.White.copy(alpha = 0.08f))
                                                .clickable { BestCineCastController.seekBySeconds(15) },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Forward10,
                                                contentDescription = "Avançar 15 segundos",
                                                tint = Color.White,
                                                modifier = Modifier.size(21.dp),
                                            )
                                        }
                                    }

                                    if (activeDevice.renderingControlUrl != null) {
                                        Spacer(modifier = Modifier.width(16.dp))
                                        Row(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(Color.Black.copy(alpha = 0.28f))
                                                .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(999.dp))
                                                .padding(horizontal = 4.dp, vertical = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            IconButton(
                                                onClick = { BestCineCastController.adjustVolume(-10) },
                                                modifier = Modifier.size(32.dp),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Rounded.VolumeDown,
                                                    contentDescription = "Diminuir volume",
                                                    tint = Color(0xFFE2E8F0),
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                            Text(
                                                text = "${castState.volumePercent}%",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = Color.White,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                            IconButton(
                                                onClick = { BestCineCastController.adjustVolume(10) },
                                                modifier = Modifier.size(32.dp),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                                                    contentDescription = "Aumentar volume",
                                                    tint = Color(0xFFE2E8F0),
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        }
                                    }
                                }

                                val nextEp = castState.nextEpisode
                                if (nextEp != null) {
                                    Surface(
                                        shape = RoundedCornerShape(13.dp),
                                        color = Color.Black.copy(alpha = 0.24f),
                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 10.dp, vertical = 9.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Button(
                                                    onClick = {
                                                        BestCineCastController.playNextEpisodeOnTv(triggeredAutomatically = false)
                                                    },
                                                    enabled = !castState.isLoadingNextEpisode,
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(36.dp),
                                                    shape = RoundedCornerShape(10.dp),
                                                    colors = ButtonDefaults.buttonColors(
                                                        containerColor = BestCineBranding.PrimaryBlue,
                                                        contentColor = Color.White,
                                                    ),
                                                ) {
                                                    if (castState.isLoadingNextEpisode) {
                                                        NuvioLoadingIndicator(size = 15.dp, color = Color.White)
                                                    } else {
                                                        Icon(
                                                            imageVector = Icons.Rounded.SkipNext,
                                                            contentDescription = null,
                                                            modifier = Modifier.size(18.dp),
                                                        )
                                                    }
                                                    Spacer(modifier = Modifier.width(5.dp))
                                                    Text(
                                                        text = if (castState.isLoadingNextEpisode) {
                                                            "Buscando ${nextEp.displayLabel}..."
                                                        } else {
                                                            "Próximo (${nextEp.displayLabel})"
                                                        },
                                                        style = MaterialTheme.typography.labelMedium,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }

                                                val autoActive = castState.autoPlayNextEpisode
                                                Surface(
                                                    onClick = { BestCineCastController.toggleAutoPlayNextEpisode() },
                                                    shape = CircleShape,
                                                    color = if (autoActive) {
                                                        BestCineBranding.PrimaryBlue.copy(alpha = 0.34f)
                                                    } else {
                                                        Color.White.copy(alpha = 0.08f)
                                                    },
                                                    border = BorderStroke(
                                                        1.dp,
                                                        if (autoActive) {
                                                            BestCineBranding.PrimaryBlueBright.copy(alpha = 0.72f)
                                                        } else {
                                                            Color.White.copy(alpha = 0.16f)
                                                        },
                                                    ),
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Autorenew,
                                                            contentDescription = null,
                                                            tint = if (autoActive) Color(0xFF93C5FD) else Color(0xFF94A3B8),
                                                            modifier = Modifier.size(14.dp),
                                                        )
                                                        Text(
                                                            text = if (autoActive) "Auto ON" else "Auto OFF",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = if (autoActive) Color.White else Color(0xFFCBD5E1),
                                                        )
                                                    }
                                                }
                                            }
                                            Text(
                                                text = if (castState.autoPlayNextEpisode) {
                                                    "Automático ativo: ao finalizar na TV, tenta iniciar ${nextEp.displayLabel} usando a mesma fonte."
                                                } else {
                                                    "Usa a mesma fonte em ${nextEp.displayLabel}. Ative Auto para avançar sozinho ao terminar."
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color(0xFF94A3B8),
                                            )
                                        }
                                    }
                                }

                                Button(
                                    onClick = { BestCineCastController.stopCasting() },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(40.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color(0xFFDC2626),
                                        contentColor = Color.White,
                                    ),
                                ) {
                                    Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Parar transmissão na TV", fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }

                    // Aviso de erro estilizado
                    castState.errorMessage?.let { err ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xFF7F1D1D).copy(alpha = 0.36f),
                            border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.50f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ErrorOutline,
                                    contentDescription = null,
                                    tint = Color(0xFFF87171),
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = err,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFFECACA),
                                )
                            }
                        }
                    }

                    // Título da seção de dispositivos
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "DISPOSITIVOS NA REDE",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.9.sp,
                            color = Color(0xFF64748B),
                        )
                        if (castState.devices.isNotEmpty()) {
                            Text(
                                text = "Toque para enviar",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF64748B),
                            )
                        }
                    }

                    // Lista de TVs DLNA encontradas (integrada ao scroll principal para rolar suavemente com muitas TVs)
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (castState.isConnecting) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = BestCineBranding.PrimaryBlue.copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, BestCineBranding.PrimaryBlueBright.copy(alpha = 0.30f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 20.dp, horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    NuvioLoadingIndicator(size = 22.dp, color = BestCineBranding.PrimaryBlueBright)
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Text(
                                        text = castState.statusMessage ?: "Enviando vídeo para a TV...",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color.White,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                            }
                        } else if (castState.devices.isEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = Color.White.copy(alpha = 0.035f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.07f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 18.dp, vertical = 22.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (castState.isScanning) {
                                        NuvioLoadingIndicator(size = 26.dp, color = BestCineBranding.PrimaryBlueBright)
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "Procurando Smart TVs no Wi-Fi...",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = Color.White,
                                            fontWeight = FontWeight.Medium,
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .size(44.dp)
                                                .clip(CircleShape)
                                                .background(Color.White.copy(alpha = 0.06f)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Tv,
                                                contentDescription = null,
                                                tint = Color(0xFF64748B),
                                                modifier = Modifier.size(22.dp),
                                            )
                                        }
                                        Text(
                                            text = "Nenhuma Smart TV encontrada",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = Color.White,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            text = "Ligue sua TV (Samsung, LG, Sony, Philips, TCL...) no mesmo Wi-Fi e toque no botão de atualizar acima. No iPhone/iPad, confirme também em Ajustes > BestCine > Rede Local.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Color(0xFF94A3B8),
                                        )
                                        var showManualIp by remember { mutableStateOf(false) }
                                        var manualIp by remember { mutableStateOf("") }
                                        TextButton(onClick = { showManualIp = !showManualIp }) {
                                            Text(
                                                text = if (showManualIp) "Ocultar busca por IP" else "Não encontrou? Buscar pelo IP da TV",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = BestCineBranding.PrimaryBlueBright,
                                            )
                                        }
                                        if (showManualIp) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                OutlinedTextField(
                                                    value = manualIp,
                                                    onValueChange = { manualIp = it },
                                                    singleLine = true,
                                                    placeholder = {
                                                        Text(
                                                            text = "Ex.: 192.168.1.50",
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = Color(0xFF64748B),
                                                        )
                                                    },
                                                    colors = OutlinedTextFieldDefaults.colors(
                                                        focusedTextColor = Color.White,
                                                        unfocusedTextColor = Color.White,
                                                        focusedBorderColor = BestCineBranding.PrimaryBlueBright,
                                                        unfocusedBorderColor = Color.White.copy(alpha = 0.22f),
                                                        cursorColor = BestCineBranding.PrimaryBlueBright,
                                                    ),
                                                    modifier = Modifier.weight(1f),
                                                )
                                                Button(
                                                    onClick = { BestCineCastController.discoverManualHost(manualIp) },
                                                    enabled = manualIp.isNotBlank() && !castState.isScanning,
                                                    shape = RoundedCornerShape(10.dp),
                                                    colors = ButtonDefaults.buttonColors(
                                                        containerColor = BestCineBranding.PrimaryBlue,
                                                        contentColor = Color.White,
                                                    ),
                                                ) {
                                                    Text("Buscar", fontWeight = FontWeight.SemiBold)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            castState.devices.forEach { device ->
                                val isCurrent = activeDevice?.id == device.id
                                val itemShape = RoundedCornerShape(16.dp)
                                Surface(
                                    onClick = {
                                        val targetMedia = media ?: return@Surface
                                        onPauseLocalPlayback()
                                        BestCineCastController.castMedia(device, targetMedia)
                                    },
                                    enabled = media != null && !castState.isConnecting,
                                    shape = itemShape,
                                    color = if (isCurrent) {
                                        BestCineBranding.PrimaryBlue.copy(alpha = 0.20f)
                                    } else {
                                        Color(0xFF141E33)
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (isCurrent) {
                                            BestCineBranding.PrimaryBlueBright.copy(alpha = 0.75f)
                                        } else {
                                            Color.White.copy(alpha = 0.09f)
                                        },
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        // Ícone da TV em container próprio
                                        Box(
                                            modifier = Modifier
                                                .size(42.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(
                                                    if (isCurrent) {
                                                        BestCineBranding.PrimaryBlue.copy(alpha = 0.30f)
                                                    } else {
                                                        Color.White.copy(alpha = 0.07f)
                                                    },
                                                )
                                                .border(
                                                    1.dp,
                                                    if (isCurrent) {
                                                        BestCineBranding.PrimaryBlueBright.copy(alpha = 0.50f)
                                                    } else {
                                                        Color.White.copy(alpha = 0.08f)
                                                    },
                                                    RoundedCornerShape(12.dp),
                                                ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Tv,
                                                contentDescription = null,
                                                tint = if (isCurrent) Color(0xFF93C5FD) else Color(0xFFCBD5E1),
                                                modifier = Modifier.size(22.dp),
                                            )
                                        }

                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            Text(
                                                text = device.friendlyName,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = Color.White,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = device.subtitle,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = Color(0xFF94A3B8),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }

                                        val isDifferentMediaOnCurrent = isCurrent &&
                                            media != null &&
                                            media.url != castState.activeMedia?.url
                                        // Botão pill destacado em vez de texto plano
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(
                                                    if (isCurrent && !isDifferentMediaOnCurrent) {
                                                        Color(0xFF22C55E).copy(alpha = 0.20f)
                                                    } else {
                                                        BestCineBranding.PrimaryBlue
                                                    },
                                                )
                                                .border(
                                                    1.dp,
                                                    if (isCurrent && !isDifferentMediaOnCurrent) {
                                                        Color(0xFF22C55E).copy(alpha = 0.45f)
                                                    } else {
                                                        BestCineBranding.PrimaryBlueBright.copy(alpha = 0.55f)
                                                    },
                                                    RoundedCornerShape(10.dp),
                                                )
                                                .padding(horizontal = 13.dp, vertical = 7.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = when {
                                                    isDifferentMediaOnCurrent -> "Trocar"
                                                    isCurrent -> "Conectada"
                                                    else -> "Transmitir"
                                                },
                                                style = MaterialTheme.typography.labelMedium,
                                                color = if (isCurrent && !isDifferentMediaOnCurrent) Color(0xFF86EFAC) else Color.White,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Aviso opcional no Android quando a otimização de bateria (ex.: MIUI/Xiaomi) pode cortar a transmissão minimizada
                    if (BestCineCastController.isBatteryOptimizationRestricting) {
                        Surface(
                            onClick = { BestCineCastController.openBatteryOptimizationSettings() },
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xFFF59E0B).copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 13.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.BatteryChargingFull,
                                    contentDescription = null,
                                    tint = Color(0xFFFBBF24),
                                    modifier = Modifier.size(20.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Não cair ao minimizar o app",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = Color(0xFFFEF3C7),
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = "Toque aqui e marque \"Sem restrições\" na bateria",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFFFDE68A).copy(alpha = 0.85f),
                                    )
                                }
                            }
                        }
                    }

                    // Rodapé discreto de ajuda
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Wifi,
                            contentDescription = null,
                            tint = Color(0xFF475569),
                            modifier = Modifier.size(13.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "TV e aparelho precisam estar na mesma rede Wi-Fi",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF64748B),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun BestCineCastSeekBar(
    positionSec: Int,
    durationSec: Int,
    onSeekFinished: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val safeDuration = durationSec.coerceAtLeast(1)
    var isDragging by remember { mutableStateOf(false) }
    var dragSec by remember { mutableIntStateOf(positionSec.coerceIn(0, safeDuration)) }

    val displayedSec = if (isDragging) dragSec else positionSec.coerceIn(0, safeDuration)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Slider(
            value = displayedSec.toFloat(),
            onValueChange = { next ->
                isDragging = true
                dragSec = next.toInt().coerceIn(0, safeDuration)
            },
            onValueChangeFinished = {
                val target = dragSec.coerceIn(0, safeDuration)
                isDragging = false
                onSeekFinished(target)
            },
            valueRange = 0f..safeDuration.toFloat(),
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = BestCineBranding.PrimaryBlueBright,
                inactiveTrackColor = Color.White.copy(alpha = 0.22f),
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = formatCastTimeLabel(displayedSec),
                style = MaterialTheme.typography.labelSmall,
                color = if (isDragging) Color.White else Color(0xFFCBD5E1),
                fontWeight = if (isDragging) FontWeight.Bold else FontWeight.Medium,
            )
            Text(
                text = formatCastTimeLabel(safeDuration),
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF94A3B8),
            )
        }
    }
}

internal fun formatCastTimeLabel(totalSeconds: Int): String {
    val clamped = totalSeconds.coerceAtLeast(0)
    val h = clamped / 3600
    val m = (clamped % 3600) / 60
    val s = clamped % 60
    return if (h > 0) {
        "${h}:${m.toString().padStart(2, '0')}:${s.toString().padStart(2, '0')}"
    } else {
        "${m.toString().padStart(2, '0')}:${s.toString().padStart(2, '0')}"
    }
}
