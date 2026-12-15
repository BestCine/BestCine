package com.nuvio.app.features.party

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.core.ui.DialogButton
import com.nuvio.app.core.ui.DialogButtonStyle
import com.nuvio.app.core.ui.nuvio
import com.nuvio.app.features.player.PlayerDialogButton
import com.nuvio.app.features.player.PlayerPanelHeader
import com.nuvio.app.features.player.PlayerSidePanel
import com.nuvio.app.features.player.formatPlaybackTime
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.action_close
import nuvio.composeapp.generated.resources.party_behind_title
import nuvio.composeapp.generated.resources.party_catch_up
import nuvio.composeapp.generated.resources.party_experimental
import nuvio.composeapp.generated.resources.party_now_watching
import nuvio.composeapp.generated.resources.party_share_unavailable
import nuvio.composeapp.generated.resources.party_sign_in_required
import nuvio.composeapp.generated.resources.party_start_action
import nuvio.composeapp.generated.resources.party_start_description
import nuvio.composeapp.generated.resources.party_start_title
import nuvio.composeapp.generated.resources.party_switch
import nuvio.composeapp.generated.resources.party_switch_confirm
import nuvio.composeapp.generated.resources.party_switch_message
import nuvio.composeapp.generated.resources.party_switch_title
import nuvio.composeapp.generated.resources.party_sync_now
import nuvio.composeapp.generated.resources.party_sync_room
import nuvio.composeapp.generated.resources.party_title
import nuvio.composeapp.generated.resources.party_unavailable
import nuvio.composeapp.generated.resources.party_visibility_private
import nuvio.composeapp.generated.resources.party_visibility_private_hint
import nuvio.composeapp.generated.resources.party_visibility_public
import nuvio.composeapp.generated.resources.party_visibility_public_warning
import nuvio.composeapp.generated.resources.party_watch_with_party
import org.jetbrains.compose.resources.stringResource

private enum class PanelPage {
    Start,
    Party,
    Chat,
}

private data class PanelTarget(
    val page: PanelPage,
    val party: ActiveParty?,
)

@Composable
internal fun PartyPanel(
    visible: Boolean,
    width: Dp,
    modal: Boolean,
    state: PartyUiState,
    showChat: Boolean,
    onShowChatChange: (Boolean) -> Unit,
    playerMedia: PartyMedia,
    isSupported: Boolean,
    canStart: Boolean,
    startBlockedError: PartyError? = null,
    onStart: (Boolean) -> Unit,
    onSwitchParty: () -> Unit,
    onWatchWithParty: () -> Unit,
    onLeave: () -> Unit,
    onEnd: () -> Unit,
    onRemove: (PartyMember) -> Unit,
    onHostOnlyChange: (Boolean) -> Unit,
    onPublicChange: (Boolean) -> Unit = PartyRepository::setPublic,
    canShareStream: Boolean,
    onSharingChange: (Boolean) -> Unit,
    behindMs: Long?,
    onCatchUp: () -> Unit,
    onSyncNow: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val unread by PartyChat.unread.collectAsStateWithLifecycle()
    val partyId = state.party?.id
    var lastPartyId by remember { mutableStateOf(partyId) }
    LaunchedEffect(partyId) {
        if (partyId != null && lastPartyId == null && visible) haptic.performHapticFeedback(HapticFeedbackType.Confirm)
        lastPartyId = partyId
    }

    PlayerSidePanel(
        visible = visible,
        onDismiss = onDismiss,
        width = width,
        modal = modal,
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val party = state.party
            val page = when {
                party == null -> PanelPage.Start
                showChat -> PanelPage.Chat
                else -> PanelPage.Party
            }
            val crowded = page == PanelPage.Chat && keyboardCrowds(maxHeight)
            val compactWidth = maxWidth < 310.dp
            val horizontalPad = if (compactWidth) 14.dp else 24.dp
            val topPad = when {
                crowded -> 10.dp
                compactWidth -> 16.dp
                else -> 24.dp
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = horizontalPad, end = horizontalPad, top = topPad),
            ) {
                AnimatedVisibility(
                    visible = !crowded,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    Column {
                        PlayerPanelHeader(title = stringResource(Res.string.party_title)) {
                            PlayerDialogButton(
                                label = stringResource(Res.string.action_close),
                                onClick = onDismiss,
                            )
                        }
                        Spacer(Modifier.height(if (compactWidth) 12.dp else 20.dp))
                        if (party != null) {
                            PartyTabs(
                                chatSelected = showChat,
                                unread = unread,
                                onSelect = onShowChatChange,
                            )
                            Spacer(Modifier.height(if (compactWidth) 12.dp else 16.dp))
                        }
                    }
                }
                AnimatedContent(
                    targetState = PanelTarget(page, party),
                    contentKey = { it.page },
                    transitionSpec = { fadeIn(tween(200, delayMillis = 90)) togetherWith fadeOut(tween(90)) },
                    modifier = Modifier.fillMaxSize(),
                ) { target ->
                    val current = target.party
                    when {
                        target.page == PanelPage.Start || current == null -> StartContent(
                            busy = state.busy,
                            isSupported = isSupported,
                            canStart = canStart,
                            startBlockedError = startBlockedError,
                            onStart = onStart,
                        )
                        target.page == PanelPage.Chat -> PartyChatContent(
                            members = current.members,
                            modifier = Modifier.fillMaxSize(),
                        )
                        else -> PartyContent(
                            party = current,
                            playerMedia = playerMedia,
                            behindMs = behindMs,
                            onCatchUp = onCatchUp,
                            onSyncNow = onSyncNow,
                            onSwitchParty = onSwitchParty,
                            onWatchWithParty = onWatchWithParty,
                            onLeave = onLeave,
                            onEnd = onEnd,
                            onRemove = onRemove,
                            onHostOnlyChange = onHostOnlyChange,
                            onPublicChange = onPublicChange,
                            canShareStream = canShareStream,
                            onSharingChange = onSharingChange,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun PartyInlinePanel(
    state: PartyUiState,
    showChat: Boolean,
    onShowChatChange: (Boolean) -> Unit,
    playerMedia: PartyMedia,
    isSupported: Boolean,
    canStart: Boolean,
    startBlockedError: PartyError? = null,
    hideTabs: Boolean = false,
    onStart: (Boolean) -> Unit,
    onSwitchParty: () -> Unit,
    onWatchWithParty: () -> Unit,
    onLeave: () -> Unit,
    onEnd: () -> Unit,
    onRemove: (PartyMember) -> Unit,
    onHostOnlyChange: (Boolean) -> Unit,
    onPublicChange: (Boolean) -> Unit = PartyRepository::setPublic,
    modifier: Modifier = Modifier,
) {
    val unread by PartyChat.unread.collectAsStateWithLifecycle()
    val party = state.party
    val page = when {
        party == null -> PanelPage.Start
        showChat -> PanelPage.Chat
        else -> PanelPage.Party
    }
    Column(modifier = modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = party != null && !hideTabs,
            enter = fadeIn(tween(150)) + expandVertically(tween(180)),
            exit = fadeOut(tween(100)) + shrinkVertically(tween(150)),
        ) {
            Column {
                PartyTabs(
                    chatSelected = showChat,
                    unread = unread,
                    onSelect = onShowChatChange,
                )
                Spacer(Modifier.height(12.dp))
            }
        }
        AnimatedContent(
            targetState = PanelTarget(page, party),
            contentKey = { it.page },
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(90)) },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) { target ->
            val current = target.party
            when {
                target.page == PanelPage.Start || current == null -> StartContent(
                    busy = state.busy,
                    isSupported = isSupported,
                    canStart = canStart,
                    startBlockedError = startBlockedError,
                    onStart = onStart,
                )
                target.page == PanelPage.Chat -> PartyChatContent(
                    members = current.members,
                    modifier = Modifier.fillMaxSize(),
                )
                else -> PartyContent(
                    party = current,
                    playerMedia = playerMedia,
                    behindMs = null,
                    onCatchUp = {},
                    onSwitchParty = onSwitchParty,
                    onWatchWithParty = onWatchWithParty,
                    onLeave = onLeave,
                    onEnd = onEnd,
                    onRemove = onRemove,
                    onHostOnlyChange = onHostOnlyChange,
                    onPublicChange = onPublicChange,
                    canShareStream = false,
                    onSharingChange = {},
                )
            }
        }
    }
}

@Composable
private fun StartContent(
    busy: Boolean,
    isSupported: Boolean,
    canStart: Boolean,
    startBlockedError: PartyError?,
    onStart: (Boolean) -> Unit,
) {
    val tokens = MaterialTheme.nuvio
    var isPublic by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SeatsHero(
            size = 56.dp,
            ringColor = tokens.colors.surfaceElevated,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        Text(
            text = stringResource(Res.string.party_start_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = tokens.colors.textPrimary,
        )
        Text(
            text = stringResource(Res.string.party_start_description),
            style = MaterialTheme.typography.bodyMedium,
            color = tokens.colors.textSecondary,
        )
        when {
            !isSupported -> PartyNote(stringResource(Res.string.party_unavailable))
            startBlockedError != null -> PartyNote(stringResource(startBlockedError.messageRes))
            !canStart -> PartyNote(stringResource(Res.string.party_sign_in_required))
            else -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    VisibilityOptionPill(
                        label = stringResource(Res.string.party_visibility_private),
                        icon = Icons.Rounded.Lock,
                        selected = !isPublic,
                        onClick = { isPublic = false },
                        modifier = Modifier.weight(1f),
                    )
                    VisibilityOptionPill(
                        label = stringResource(Res.string.party_visibility_public),
                        icon = Icons.Rounded.Public,
                        selected = isPublic,
                        onClick = { isPublic = true },
                        modifier = Modifier.weight(1f),
                    )
                }
                Text(
                    text = stringResource(
                        if (isPublic) Res.string.party_visibility_public_warning else Res.string.party_visibility_private_hint,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isPublic) tokens.colors.accent else tokens.colors.textMuted,
                )
                DialogButton(
                    text = stringResource(Res.string.party_start_action),
                    onClick = { onStart(isPublic) },
                    style = DialogButtonStyle.Primary,
                    loading = busy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                )
            }
        }
        ExperimentalNote()
    }
}

@Composable
private fun VisibilityOptionPill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = MaterialTheme.nuvio
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (selected) tokens.colors.accent.copy(alpha = 0.22f) else tokens.colors.surfaceCard,
        border = BorderStroke(
            1.dp,
            if (selected) tokens.colors.accent else tokens.colors.borderDefault,
        ),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) tokens.colors.accent else tokens.colors.textMuted,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) tokens.colors.textPrimary else tokens.colors.textSecondary,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun PartyContent(
    party: ActiveParty,
    playerMedia: PartyMedia,
    behindMs: Long?,
    onCatchUp: () -> Unit,
    onSyncNow: (() -> Unit)? = null,
    onSwitchParty: () -> Unit,
    onWatchWithParty: () -> Unit,
    onLeave: () -> Unit,
    onEnd: () -> Unit,
    onRemove: (PartyMember) -> Unit,
    onHostOnlyChange: (Boolean) -> Unit,
    onPublicChange: (Boolean) -> Unit = PartyRepository::setPublic,
    canShareStream: Boolean,
    onSharingChange: (Boolean) -> Unit,
) {
    val tokens = MaterialTheme.nuvio
    var confirmSwitch by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        var lastBehindMs by remember { mutableStateOf(0L) }
        if (behindMs != null) lastBehindMs = behindMs
        AnimatedVisibility(
            visible = behindMs != null,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(Res.string.party_behind_title, formatPlaybackTime(lastBehindMs)),
                    style = MaterialTheme.typography.bodyLarge,
                    color = tokens.colors.textPrimary,
                )
                DialogButton(
                    text = stringResource(Res.string.party_catch_up),
                    onClick = onCatchUp,
                    style = DialogButtonStyle.Primary,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        PartyOverview(
            party = party,
            ringColor = tokens.colors.surfaceElevated,
            onRemove = onRemove,
            selfBehindMs = behindMs,
        )
        if (party.isHost) {
            HostSettings(
                party = party,
                onHostOnlyChange = onHostOnlyChange,
                onSharingChange = onSharingChange,
                onPublicChange = onPublicChange,
                sharingNote = stringResource(Res.string.party_share_unavailable).takeUnless { canShareStream },
            )
        }
        AnimatedVisibility(
            visible = !party.isHost && party.hostOnly,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            HostOnlyNote()
        }
        AnimatedVisibility(
            visible = playerMedia.key != party.media.key,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(Res.string.party_now_watching, party.media.displayTitle()),
                    style = MaterialTheme.typography.bodyLarge,
                    color = tokens.colors.textPrimary,
                )
                DialogButton(
                    text = stringResource(Res.string.party_watch_with_party),
                    onClick = onWatchWithParty,
                    style = DialogButtonStyle.Primary,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (party.isHost) {
                    if (confirmSwitch) {
                        InlineConfirmCard(
                            title = stringResource(Res.string.party_switch_title),
                            message = stringResource(Res.string.party_switch_message, playerMedia.displayTitle()),
                            confirmLabel = stringResource(Res.string.party_switch_confirm),
                            confirmStyle = DialogButtonStyle.Primary,
                            onConfirm = {
                                confirmSwitch = false
                                onSwitchParty()
                            },
                            onDismiss = { confirmSwitch = false },
                        )
                    } else {
                        DialogButton(
                            text = stringResource(Res.string.party_switch, playerMedia.displayTitle()),
                            onClick = { confirmSwitch = true },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
        if (onSyncNow != null && !party.media.isLiveTv && playerMedia.key == party.media.key) {
            DialogButton(
                text = stringResource(if (party.isHost) Res.string.party_sync_room else Res.string.party_sync_now),
                onClick = onSyncNow,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        PartyActions(
            party = party,
            onLeave = onLeave,
            onEnd = onEnd,
        )
    }
}

@Composable
internal fun SeatsHero(
    size: Dp,
    ringColor: Color,
    modifier: Modifier = Modifier,
) {
    val profile = rememberProfileAvatar()
    val step = size * 0.72f
    Box(modifier = modifier.width(size + step * 2)) {
        OpenSeat(size = size, modifier = Modifier.offset(x = step * 2))
        OpenSeat(size = size, modifier = Modifier.offset(x = step))
        PartyAvatar(
            name = profile.name,
            imageUrl = profile.imageUrl,
            color = profile.color,
            size = size,
            modifier = Modifier
                .zIndex(1f)
                .border(3.dp, ringColor, CircleShape),
        )
    }
}

@Composable
internal fun PartyNote(text: String) {
    val tokens = MaterialTheme.nuvio
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = tokens.colors.textMuted,
    )
}

@Composable
internal fun ExperimentalNote(textAlign: TextAlign = TextAlign.Start) {
    val tokens = MaterialTheme.nuvio
    Text(
        text = stringResource(Res.string.party_experimental),
        style = MaterialTheme.typography.bodySmall,
        color = tokens.colors.textMuted,
        textAlign = textAlign,
    )
}
