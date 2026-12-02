package com.nuvio.app.features.updater

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.core.ui.platformTouchScroll
import com.nuvio.app.core.build.AppFeaturePolicy
import com.nuvio.app.core.ui.AppTheme
import com.nuvio.app.core.ui.DialogButton
import com.nuvio.app.core.ui.DialogButtons
import com.nuvio.app.core.ui.DialogButtonStyle
import com.nuvio.app.core.ui.DialogSurface
import com.nuvio.app.core.ui.themePalette
import com.nuvio.app.core.ui.accentBrush
import com.nuvio.app.core.ui.appTheme
import com.nuvio.app.core.ui.nuvio
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.action_close
import nuvio.composeapp.generated.resources.action_continue
import nuvio.composeapp.generated.resources.action_install
import nuvio.composeapp.generated.resources.action_later
import nuvio.composeapp.generated.resources.action_retry
import nuvio.composeapp.generated.resources.action_update
import nuvio.composeapp.generated.resources.updates_debug_test_complete
import nuvio.composeapp.generated.resources.updates_downloading_progress
import nuvio.composeapp.generated.resources.updates_message_allow_installs
import nuvio.composeapp.generated.resources.updates_message_ready
import nuvio.composeapp.generated.resources.updates_no_release_notes
import nuvio.composeapp.generated.resources.updates_preparing_download
import nuvio.composeapp.generated.resources.updates_release_notes
import nuvio.composeapp.generated.resources.updates_title_allow_installs
import nuvio.composeapp.generated.resources.updates_title_available
import org.jetbrains.compose.resources.stringResource

@Composable
fun AppUpdaterHost(
    controller: AppUpdaterController,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    if (!AppFeaturePolicy.inAppUpdaterEnabled || !AppUpdaterPlatform.isSupported) {
        content()
        return
    }

    val state by controller.uiState.collectAsStateWithLifecycle()
    var showReleaseNotes by rememberSaveable { mutableStateOf(false) }
    var showStartupPrompt by rememberSaveable(state.update?.tag) { mutableStateOf(true) }

    LaunchedEffect(controller) {
        controller.ensureAutoCheckStarted()
    }
    LaunchedEffect(state.update?.tag) {
        showReleaseNotes = false
        showStartupPrompt = true
    }

    val update = state.update
    val showBanner = state.showDialog && update != null

    Column(modifier = modifier) {
        AnimatedVisibility(
            visible = showBanner,
            enter = expandVertically(
                expandFrom = Alignment.Top,
                animationSpec = tween(durationMillis = 300),
            ) + fadeIn(animationSpec = tween(durationMillis = 180)),
            exit = shrinkVertically(
                shrinkTowards = Alignment.Top,
                animationSpec = tween(durationMillis = 240),
            ) + fadeOut(animationSpec = tween(durationMillis = 150)),
        ) {
            update?.let { availableUpdate ->
                AppUpdateBanner(
                    state = state,
                    update = availableUpdate,
                    onDownload = controller::downloadUpdate,
                    onInstall = controller::installDownloadedUpdate,
                    onShowReleaseNotes = { showReleaseNotes = true },
                    onDismiss = controller::dismissDialog,
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .then(
                    if (showBanner) {
                        Modifier.consumeWindowInsets(WindowInsets.statusBars)
                    } else {
                        Modifier
                    },
                ),
        ) {
            content()
        }
    }

    if (showBanner && showStartupPrompt && update != null && !state.showInstallPermissionDialog) {
        BestCineUpdatePromptDialog(
            state = state,
            update = update,
            onDownload = controller::downloadUpdate,
            onInstall = controller::installDownloadedUpdate,
            onLater = { showStartupPrompt = false },
            onIgnoreVersion = {
                showStartupPrompt = false
                controller.ignoreThisVersion()
            },
        )
    }

    if (showReleaseNotes && update != null) {
        ReleaseNotesDialog(
            update = update,
            onDismiss = { showReleaseNotes = false },
        )
    }

    if (state.showInstallPermissionDialog) {
        UnknownSourcesDialog(
            onContinue = controller::resumeInstallation,
            onDismiss = controller::dismissDialog,
        )
    }
}

@Composable
private fun AppUpdateBanner(
    state: AppUpdaterUiState,
    update: AppUpdate,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
    onShowReleaseNotes: () -> Unit,
    onDismiss: () -> Unit,
) {
    val tokens = MaterialTheme.nuvio
    val targetProgress = when {
        state.isDownloading -> state.downloadProgress ?: 0f
        state.isDebugTest && !state.isUpdateAvailable -> 1f
        else -> 0f
    }.coerceIn(0f, 1f)
    val progress by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = tween(durationMillis = 180),
        label = "updateBannerProgress",
    )
    val containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val isWhiteTheme = MaterialTheme.appTheme == AppTheme.WHITE
    val progressBrush = MaterialTheme.themePalette.accentBrush()
    val progressAlpha = if (isWhiteTheme) 0.18f else 1f
    val dividerColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)
    val debugTestComplete = state.isDebugTest && !state.isDownloading && !state.isUpdateAvailable
    val subtitle = when {
        state.errorMessage != null -> state.errorMessage
        state.isDownloading && state.downloadProgress != null -> stringResource(
            Res.string.updates_downloading_progress,
            (state.downloadProgress * 100).toInt().coerceIn(0, 100),
        )
        state.isDownloading -> stringResource(Res.string.updates_preparing_download)
        debugTestComplete -> stringResource(Res.string.updates_debug_test_complete)
        state.downloadedUpdatePath != null -> stringResource(Res.string.updates_message_ready)
        else -> stringResource(Res.string.updates_title_available)
    }
    val updateLabel = listOfNotNull(
        update.tag,
        update.assetSizeBytes?.let(::formatFileSize),
    ).joinToString(separator = " • ")

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                drawRect(containerColor)
                if (progress > 0f) {
                    drawRect(
                        brush = progressBrush,
                        alpha = progressAlpha,
                        size = Size(width = size.width * progress, height = size.height),
                    )
                }
                drawRect(
                    color = dividerColor,
                    topLeft = Offset(0f, size.height - 1.dp.toPx()),
                    size = Size(width = size.width, height = 1.dp.toPx()),
                )
            }
            .windowInsetsPadding(WindowInsets.statusBars),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 68.dp)
                .padding(horizontal = tokens.spacing.screenHorizontal, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = if (debugTestComplete) Icons.Rounded.CheckCircle else Icons.Rounded.CloudDownload,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(24.dp),
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = updateLabel,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = when {
                        state.errorMessage != null -> MaterialTheme.colorScheme.error
                        state.isDownloading && isWhiteTheme -> MaterialTheme.colorScheme.onSurface
                        state.isDownloading -> MaterialTheme.colorScheme.onPrimary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 2,
                )
            }

            IconButton(
                onClick = onShowReleaseNotes,
                enabled = update.notes.isNotBlank(),
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = stringResource(Res.string.updates_release_notes),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }

            if (!state.isDownloading && !debugTestComplete) {
                Button(
                    onClick = if (state.downloadedUpdatePath != null) onInstall else onDownload,
                    enabled = state.downloadedUpdatePath != null || state.isUpdateAvailable,
                    modifier = Modifier.heightIn(min = 40.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(
                        if (state.downloadedUpdatePath != null) {
                            stringResource(Res.string.action_install)
                        } else if (state.errorMessage != null) {
                            stringResource(Res.string.action_retry)
                        } else {
                            stringResource(Res.string.action_update)
                        },
                    )
                }
            }

            if (!state.isDownloading) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(Res.string.action_close),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

@Composable
private fun ReleaseNotesDialog(
    update: AppUpdate,
    onDismiss: () -> Unit,
) {
    BestCineChangelogModal(
        badgeText = "NOVIDADES DA VERSÃO",
        update = update,
        state = null,
        onDismissRequest = onDismiss,
        onPrimaryAction = onDismiss,
        onLater = onDismiss,
        onIgnoreVersion = null,
        isInfoOnly = true,
    )
}

@Composable
private fun BestCineUpdatePromptDialog(
    state: AppUpdaterUiState,
    update: AppUpdate,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
    onLater: () -> Unit,
    onIgnoreVersion: () -> Unit,
) {
    val badgeText = when {
        state.isDownloading -> "BAIXANDO ATUALIZAÇÃO"
        state.downloadedUpdatePath != null -> "PRONTA PARA INSTALAR"
        else -> "NOVA VERSÃO"
    }

    BestCineChangelogModal(
        badgeText = badgeText,
        update = update,
        state = state,
        onDismissRequest = { if (!state.isDownloading) onLater() },
        onPrimaryAction = if (state.downloadedUpdatePath != null) onInstall else onDownload,
        onLater = onLater,
        onIgnoreVersion = onIgnoreVersion,
        isInfoOnly = false,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BestCineChangelogModal(
    badgeText: String,
    update: AppUpdate,
    state: AppUpdaterUiState?,
    onDismissRequest: () -> Unit,
    onPrimaryAction: () -> Unit,
    onLater: () -> Unit,
    onIgnoreVersion: (() -> Unit)?,
    isInfoOnly: Boolean,
) {
    val tokens = MaterialTheme.nuvio
    val parsed = remember(update.notes, update.title, update.tag) {
        ReleaseNotesParser.parse(
            rawNotes = update.notes,
            fallbackTitle = update.title,
            fallbackTag = update.tag,
        )
    }
    val sizeText = update.assetSizeBytes?.let(::formatFileSize)
    val versionSubtitle = buildString {
        append("Você usa a ")
        append(AppUpdaterPlatform.currentVersionName)
        if (!isInfoOnly && sizeText != null) {
            append(" · ")
            append(sizeText)
        }
    }
    val badgeAccent = if (state?.downloadedUpdatePath != null) tokens.colors.success else tokens.colors.accent

    BasicAlertDialog(
        onDismissRequest = onDismissRequest,
        modifier = Modifier
            .padding(horizontal = 16.dp, vertical = 20.dp)
            .platformTouchScroll(),
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 580.dp)
                .heightIn(max = 700.dp),
            shape = RoundedCornerShape(22.dp),
            color = tokens.colors.surfaceDialog,
            contentColor = tokens.colors.textPrimary,
            border = BorderStroke(1.dp, badgeAccent.copy(alpha = 0.28f)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Centered pill badge + version title + current version subtitle
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(badgeAccent.copy(alpha = 0.14f))
                            .border(1.dp, badgeAccent.copy(alpha = 0.45f), CircleShape)
                            .padding(horizontal = 14.dp, vertical = 5.dp),
                    ) {
                        Text(
                            text = badgeText,
                            color = badgeAccent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.9.sp,
                            maxLines = 1,
                        )
                    }

                    Text(
                        text = parsed.cleanTitle,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = tokens.colors.textPrimary,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Text(
                        text = versionSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.colors.textMuted,
                        textAlign = TextAlign.Center,
                    )
                }

                // Inner bordered dark panel holding individual rounded changelog cards
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(min = 100.dp, max = 380.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = tokens.colors.background.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, tokens.colors.borderSubtle),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (parsed.items.isNotEmpty()) {
                            parsed.items.forEach { item ->
                                ChangelogItemCard(item = item)
                            }
                        } else {
                            Text(
                                text = stringResource(Res.string.updates_no_release_notes),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 18.dp),
                                style = MaterialTheme.typography.bodyMedium,
                                color = tokens.colors.textMuted,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }

                parsed.creditFooter?.let { credit ->
                    Text(
                        text = credit,
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.colors.textMuted.copy(alpha = 0.85f),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                if (state != null && state.isDownloading) {
                    val pct = ((state.downloadProgress ?: 0f) * 100).toInt().coerceIn(0, 100)
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = tokens.colors.surfaceCard,
                        border = BorderStroke(1.dp, tokens.colors.borderSubtle),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (state.downloadProgress != null) {
                                LinearProgressIndicator(
                                    progress = { state.downloadProgress.coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth(),
                                    color = tokens.colors.accent,
                                    trackColor = Color.White.copy(alpha = 0.08f),
                                )
                                Text(
                                    text = stringResource(Res.string.updates_downloading_progress, pct),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = tokens.colors.accent,
                                )
                            } else {
                                LinearProgressIndicator(
                                    modifier = Modifier.fillMaxWidth(),
                                    color = tokens.colors.accent,
                                    trackColor = Color.White.copy(alpha = 0.08f),
                                )
                                Text(
                                    text = stringResource(Res.string.updates_preparing_download),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = tokens.colors.textSecondary,
                                )
                            }
                        }
                    }
                }

                state?.errorMessage?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                // Bottom action row
                if (isInfoOnly) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        Button(
                            onClick = onPrimaryAction,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = tokens.colors.accent,
                                contentColor = tokens.colors.onAccent,
                            ),
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                        ) {
                            Text(
                                text = stringResource(Res.string.action_close),
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                } else {
                    val isDownloading = state?.isDownloading == true
                    val primaryLabel = when {
                        state?.downloadedUpdatePath != null -> stringResource(Res.string.action_install)
                        state?.errorMessage != null -> stringResource(Res.string.action_retry)
                        else -> "Atualizar agora"
                    }

                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val compactWidth = maxWidth < 430.dp
                        if (compactWidth) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    OutlinedButton(
                                        onClick = onLater,
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, tokens.colors.borderDefault),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            containerColor = tokens.colors.surfaceCard.copy(alpha = 0.65f),
                                            contentColor = tokens.colors.textPrimary,
                                        ),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                    ) {
                                        Text(
                                            text = stringResource(Res.string.action_later),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (!isDownloading) {
                                        Button(
                                            onClick = onPrimaryAction,
                                            modifier = Modifier.weight(1.2f),
                                            shape = RoundedCornerShape(10.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = tokens.colors.accent,
                                                contentColor = tokens.colors.onAccent,
                                            ),
                                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                        ) {
                                            Text(
                                                text = primaryLabel,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                                if (!isDownloading && onIgnoreVersion != null) {
                                    TextButton(
                                        onClick = onIgnoreVersion,
                                        modifier = Modifier.align(Alignment.CenterHorizontally),
                                        colors = ButtonDefaults.textButtonColors(
                                            contentColor = tokens.colors.textMuted,
                                        ),
                                    ) {
                                        Text(
                                            text = "Ignorar versão",
                                            style = MaterialTheme.typography.labelMedium,
                                        )
                                    }
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (!isDownloading && onIgnoreVersion != null) {
                                    TextButton(
                                        onClick = onIgnoreVersion,
                                        colors = ButtonDefaults.textButtonColors(
                                            contentColor = tokens.colors.textMuted,
                                        ),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                    ) {
                                        Text(
                                            text = "Ignorar versão",
                                            style = MaterialTheme.typography.labelMedium,
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.weight(1f))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    OutlinedButton(
                                        onClick = onLater,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, tokens.colors.borderDefault),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            containerColor = tokens.colors.surfaceCard.copy(alpha = 0.65f),
                                            contentColor = tokens.colors.textPrimary,
                                        ),
                                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                                    ) {
                                        Text(
                                            text = stringResource(Res.string.action_later),
                                            maxLines = 1,
                                        )
                                    }
                                    if (!isDownloading) {
                                        Button(
                                            onClick = onPrimaryAction,
                                            shape = RoundedCornerShape(10.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = tokens.colors.accent,
                                                contentColor = tokens.colors.onAccent,
                                            ),
                                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                                        ) {
                                            Text(
                                                text = primaryLabel,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChangelogItemCard(item: ChangelogCardItem) {
    val tokens = MaterialTheme.nuvio
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = tokens.colors.surfaceCard.copy(alpha = 0.88f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.06f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 11.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Text(
                text = item.icon,
                fontSize = 15.sp,
                lineHeight = 20.sp,
            )

            if (item.subItems.isEmpty()) {
                val annotatedBody = remember(item, tokens.colors.textPrimary, tokens.colors.textSecondary) {
                    buildChangelogAnnotatedText(
                        title = item.title,
                        spans = item.bodySpans,
                        primaryColor = tokens.colors.textPrimary,
                        secondaryColor = tokens.colors.textSecondary,
                    )
                }
                Text(
                    text = annotatedBody,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                    lineHeight = 19.sp,
                )
            } else {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    item.title?.let { title ->
                        Text(
                            text = title,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = tokens.colors.textPrimary,
                            lineHeight = 19.sp,
                        )
                    }
                    item.subItems.forEach { subSpans ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Text(
                                text = "•",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.colors.textMuted,
                                lineHeight = 18.sp,
                            )
                            Text(
                                text = buildSpansAnnotatedText(
                                    spans = subSpans,
                                    primaryColor = tokens.colors.textPrimary,
                                    secondaryColor = tokens.colors.textSecondary,
                                ),
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodySmall,
                                lineHeight = 18.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun buildChangelogAnnotatedText(
    title: String?,
    spans: List<ChangelogTextSpan>,
    primaryColor: Color,
    secondaryColor: Color,
): AnnotatedString = buildAnnotatedString {
    if (!title.isNullOrBlank()) {
        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = primaryColor)) {
            append(title)
            if (spans.isNotEmpty()) append(": ")
        }
    }
    appendSpans(spans, primaryColor, secondaryColor)
}

private fun buildSpansAnnotatedText(
    spans: List<ChangelogTextSpan>,
    primaryColor: Color,
    secondaryColor: Color,
): AnnotatedString = buildAnnotatedString {
    appendSpans(spans, primaryColor, secondaryColor)
}

private fun AnnotatedString.Builder.appendSpans(
    spans: List<ChangelogTextSpan>,
    primaryColor: Color,
    secondaryColor: Color,
) {
    spans.forEach { span ->
        withStyle(
            if (span.isBold) {
                SpanStyle(fontWeight = FontWeight.SemiBold, color = primaryColor)
            } else {
                SpanStyle(color = secondaryColor)
            },
        ) {
            append(span.text)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UnknownSourcesDialog(
    onContinue: () -> Unit,
    onDismiss: () -> Unit,
) {
    DialogSurface(
        onDismissRequest = onDismiss,
        title = stringResource(Res.string.updates_title_allow_installs),
    ) {
        Text(
            text = stringResource(Res.string.updates_message_allow_installs),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        DialogButtons {
            DialogButton(
                text = stringResource(Res.string.action_later),
                onClick = onDismiss,
            )
            DialogButton(
                text = stringResource(Res.string.action_continue),
                onClick = onContinue,
                style = DialogButtonStyle.Primary,
            )
        }
    }
}
