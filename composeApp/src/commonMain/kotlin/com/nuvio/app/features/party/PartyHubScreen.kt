package com.nuvio.app.features.party

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.nuvio.app.bestcine.BestCineAccountRepository
import com.nuvio.app.bestcine.BestCineBranding
import com.nuvio.app.core.ui.LocalNuvioBottomNavigationOverlayPadding
import com.nuvio.app.core.ui.NuvioToastController
import com.nuvio.app.core.ui.nuvio
import com.nuvio.app.core.ui.nuvioPlatformExtraTopPadding
import com.nuvio.app.core.ui.nuvioSafeBottomPadding
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.party_hub_active_banner
import nuvio.composeapp.generated.resources.party_hub_apoiador_only
import nuvio.composeapp.generated.resources.party_hub_empty_description
import nuvio.composeapp.generated.resources.party_hub_empty_title
import nuvio.composeapp.generated.resources.party_hub_enter_code
import nuvio.composeapp.generated.resources.party_hub_filter_all
import nuvio.composeapp.generated.resources.party_hub_filter_tv
import nuvio.composeapp.generated.resources.party_hub_filter_vod
import nuvio.composeapp.generated.resources.party_hub_full
import nuvio.composeapp.generated.resources.party_hub_hosted_by
import nuvio.composeapp.generated.resources.party_hub_refresh
import nuvio.composeapp.generated.resources.party_hub_return_to_party
import nuvio.composeapp.generated.resources.party_hub_subtitle
import nuvio.composeapp.generated.resources.party_hub_title
import nuvio.composeapp.generated.resources.party_join_action
import nuvio.composeapp.generated.resources.party_leave
import nuvio.composeapp.generated.resources.party_seats
import nuvio.composeapp.generated.resources.party_sign_in_required
import nuvio.composeapp.generated.resources.party_unavailable
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

private enum class PartyHubFilter {
    All,
    LiveTv,
    Vod,
}

@Composable
fun PartyHubScreen(
    isSelectedTab: Boolean,
    topChromePadding: Dp? = null,
    onOpenJoinWithCode: () -> Unit,
    onOpenPartyMedia: (PartyMedia) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = MaterialTheme.nuvio
    val scope = rememberCoroutineScope()
    val partyState by PartyRepository.state.collectAsStateWithLifecycle()
    val publicParties by PartyRepository.publicParties.collectAsStateWithLifecycle()
    val loading by PartyRepository.loadingPublicParties.collectAsStateWithLifecycle()
    val hasLoadedOnce by PartyRepository.publicPartiesLoadedOnce.collectAsStateWithLifecycle()
    val available by PartyRepository.available.collectAsStateWithLifecycle()
    val accountState by BestCineAccountRepository.state.collectAsStateWithLifecycle()
    val bottomOverlayPadding = LocalNuvioBottomNavigationOverlayPadding.current
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val effectiveTopPadding = topChromePadding ?: (statusBarTop + nuvioPlatformExtraTopPadding + 10.dp)

    var selectedFilter by remember { mutableStateOf(PartyHubFilter.All) }
    var joiningPartyId by remember { mutableStateOf<String?>(null) }
    var manualRefreshing by remember { mutableStateOf(false) }

    fun triggerManualRefresh() {
        if (manualRefreshing) return
        manualRefreshing = true
        scope.launch {
            try {
                PartyRepository.refreshStatus()
                PartyRepository.refreshPublicParties(silent = true)
            } finally {
                manualRefreshing = false
            }
        }
    }

    LaunchedEffect(isSelectedTab, accountState.isConnected) {
        if (!isSelectedTab) return@LaunchedEffect
        val firstLoad = !PartyRepository.publicPartiesLoadedOnce.value
        PartyRepository.refreshStatus()
        PartyRepository.refreshPublicParties(silent = !firstLoad)
        // Auto-refresh silencioso e econômico: 45s, limite de ~10 min parado na aba (nunca pisca a tela).
        repeat(13) {
            delay(45_000L)
            if (!isActive) return@LaunchedEffect
            PartyRepository.refreshPublicParties(silent = true)
        }
    }

    val liveCount = remember(publicParties) { publicParties.count { it.media.isLiveTv } }
    val vodCount = remember(publicParties) { publicParties.count { !it.media.isLiveTv } }
    val filteredParties = remember(publicParties, selectedFilter) {
        when (selectedFilter) {
            PartyHubFilter.All -> publicParties
            PartyHubFilter.LiveTv -> publicParties.filter { it.media.isLiveTv }
            PartyHubFilter.Vod -> publicParties.filter { !it.media.isLiveTv }
        }
    }

    fun joinPublicParty(summary: PublicPartySummary) {
        if (joiningPartyId != null || partyState.busy) return
        if (!summary.canJoin) {
            scope.launch {
                val msg = if (summary.restrictedGroup != null) {
                    getString(PartyError.ApoiadorChannelRequired.messageRes)
                } else {
                    getString(PartyError.ApoiadorQualityRequired.messageRes)
                }
                NuvioToastController.show(msg)
            }
            return
        }
        if (summary.isFull) {
            scope.launch { NuvioToastController.show(getString(PartyError.Full.messageRes)) }
            return
        }
        joiningPartyId = summary.id
        scope.launch {
            val error = PartyRepository.join(summary.code)
            val active = PartyRepository.state.value.party
            joiningPartyId = null
            if (error == null && active != null) {
                onOpenPartyMedia(active.media)
            } else {
                val resolved = error ?: PartyError.Network
                NuvioToastController.show(getString(resolved.messageRes))
                PartyRepository.refreshPublicParties()
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(tokens.colors.background)
            .padding(top = effectiveTopPadding),
    ) {
        val columns = when {
            maxWidth >= 1040.dp -> 3
            maxWidth >= 660.dp -> 2
            else -> 1
        }
        val horizontalPadding = if (maxWidth < 600.dp) 16.dp else 28.dp
        val bottomPadding = nuvioSafeBottomPadding(bottomOverlayPadding + 20.dp)

        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = horizontalPadding,
                end = horizontalPadding,
                top = 8.dp,
                bottom = bottomPadding,
            ),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                PartyHubHeader(
                    compact = maxWidth < 600.dp,
                    loading = manualRefreshing,
                    onEnterCode = onOpenJoinWithCode,
                    onRefresh = ::triggerManualRefresh,
                )
            }

            partyState.party?.let { activeParty ->
                item(span = { GridItemSpan(maxLineSpan) }) {
                    ActivePartyBanner(
                        party = activeParty,
                        onReturn = { onOpenPartyMedia(activeParty.media) },
                        onLeave = { PartyRepository.leave() },
                    )
                }
            }

            if (publicParties.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PartyFilterChip(
                            label = "${stringResource(Res.string.party_hub_filter_all)} (${publicParties.size})",
                            selected = selectedFilter == PartyHubFilter.All,
                            onClick = { selectedFilter = PartyHubFilter.All },
                        )
                        PartyFilterChip(
                            label = "${stringResource(Res.string.party_hub_filter_tv)} ($liveCount)",
                            selected = selectedFilter == PartyHubFilter.LiveTv,
                            onClick = { selectedFilter = PartyHubFilter.LiveTv },
                        )
                        PartyFilterChip(
                            label = "${stringResource(Res.string.party_hub_filter_vod)} ($vodCount)",
                            selected = selectedFilter == PartyHubFilter.Vod,
                            onClick = { selectedFilter = PartyHubFilter.Vod },
                        )
                    }
                }
            }

            when {
                !accountState.isConnected -> {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        PartyHubEmptyCard(
                            title = stringResource(Res.string.party_hub_title),
                            description = stringResource(Res.string.party_sign_in_required),
                            showEnterCode = false,
                            refreshing = false,
                            onEnterCode = onOpenJoinWithCode,
                            onRefresh = null,
                        )
                    }
                }
                !available && hasLoadedOnce -> {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        PartyHubEmptyCard(
                            title = stringResource(Res.string.party_hub_title),
                            description = stringResource(Res.string.party_unavailable),
                            showEnterCode = false,
                            refreshing = manualRefreshing,
                            onEnterCode = onOpenJoinWithCode,
                            onRefresh = ::triggerManualRefresh,
                        )
                    }
                }
                !hasLoadedOnce && (loading || publicParties.isEmpty()) -> {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 72.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(
                                color = BestCineBranding.PrimaryBlueBright,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(30.dp),
                            )
                        }
                    }
                }
                filteredParties.isEmpty() -> {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        PartyHubEmptyCard(
                            title = stringResource(Res.string.party_hub_empty_title),
                            description = stringResource(Res.string.party_hub_empty_description),
                            showEnterCode = true,
                            refreshing = manualRefreshing,
                            onEnterCode = onOpenJoinWithCode,
                            onRefresh = ::triggerManualRefresh,
                        )
                    }
                }
                else -> {
                    items(filteredParties, key = { it.id }) { summary ->
                        val isCurrentRoom = partyState.party?.id == summary.id
                        PublicPartyCard(
                            summary = summary,
                            isCurrentRoom = isCurrentRoom,
                            joining = joiningPartyId == summary.id,
                            onJoin = {
                                if (isCurrentRoom) {
                                    onOpenPartyMedia(summary.media)
                                } else {
                                    joinPublicParty(summary)
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PartyHubHeader(
    compact: Boolean,
    loading: Boolean,
    onEnterCode: () -> Unit,
    onRefresh: () -> Unit,
) {
    val tokens = MaterialTheme.nuvio
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(BestCineBranding.PrimaryBlue.copy(alpha = 0.22f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Groups,
                contentDescription = null,
                tint = BestCineBranding.PrimaryBlueBright,
                modifier = Modifier.size(22.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(Res.string.party_hub_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = tokens.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(Res.string.party_hub_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = tokens.colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Surface(
            onClick = onEnterCode,
            shape = RoundedCornerShape(10.dp),
            color = BestCineBranding.PrimaryBlue.copy(alpha = 0.2f),
            border = BorderStroke(1.dp, BestCineBranding.PrimaryBlueBright.copy(alpha = 0.45f)),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = if (compact) 10.dp else 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Key,
                    contentDescription = null,
                    tint = BestCineBranding.PrimaryBlueBright,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = stringResource(Res.string.party_hub_enter_code),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = Color.White.copy(alpha = 0.06f),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.1f)),
        ) {
            IconButton(
                onClick = onRefresh,
                modifier = Modifier.size(36.dp),
            ) {
                if (loading) {
                    CircularProgressIndicator(
                        color = BestCineBranding.PrimaryBlueBright,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = stringResource(Res.string.party_hub_refresh),
                        tint = tokens.colors.textPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ActivePartyBanner(
    party: ActiveParty,
    onReturn: () -> Unit,
    onLeave: () -> Unit,
) {
    val tokens = MaterialTheme.nuvio
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = BestCineBranding.PrimaryBlue.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, BestCineBranding.PrimaryBlueBright.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Public,
                contentDescription = null,
                tint = BestCineBranding.PrimaryBlueBright,
                modifier = Modifier.size(20.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(Res.string.party_hub_active_banner, party.media.displayTitle()),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${formatPartyCode(party.code)} • ${stringResource(Res.string.party_seats, party.members.size, party.maxMembers)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.colors.textSecondary,
                    maxLines = 1,
                )
            }
            Button(
                onClick = onReturn,
                shape = RoundedCornerShape(9.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = BestCineBranding.PrimaryBlue,
                    contentColor = Color.White,
                ),
            ) {
                Text(
                    text = stringResource(Res.string.party_hub_return_to_party),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
            Text(
                text = stringResource(Res.string.party_leave),
                style = MaterialTheme.typography.labelMedium,
                color = tokens.colors.textMuted,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onLeave)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun PartyFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val tokens = MaterialTheme.nuvio
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (selected) BestCineBranding.PrimaryBlue else Color.White.copy(alpha = 0.06f),
        border = BorderStroke(
            1.dp,
            if (selected) BestCineBranding.PrimaryBlueBright else Color.White.copy(alpha = 0.1f),
        ),
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) Color.White else tokens.colors.textSecondary,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun PublicPartyCard(
    summary: PublicPartySummary,
    isCurrentRoom: Boolean,
    joining: Boolean,
    onJoin: () -> Unit,
) {
    val tokens = MaterialTheme.nuvio
    val media = summary.media
    val imageUrl = media.background ?: media.poster ?: media.logo
    val hostMember = remember(summary) {
        PartyMember(
            id = summary.id,
            displayName = summary.hostName.ifBlank { "BestCine" },
            avatarUrl = summary.hostAvatarUrl,
            avatarColor = summary.hostAvatarColor,
        )
    }
    val restricted = !summary.canJoin
    val mediaSubtitle = buildString {
        append(media.displayTitle())
        if (media.isLiveTv && !media.tvGroup.isNullOrBlank()) {
            append(" • ").append(media.tvGroup)
        }
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFF0E1627),
        border = BorderStroke(
            1.dp,
            if (isCurrentRoom) BestCineBranding.PrimaryBlueBright else Color(0xFF22314A).copy(alpha = 0.85f),
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(128.dp)
                    .background(Color(0xFF0A101D)),
            ) {
                if (!imageUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = imageUrl,
                        contentDescription = media.title,
                        contentScale = if (media.isLiveTv && media.background.isNullOrBlank()) ContentScale.Fit else ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(if (media.isLiveTv && media.background.isNullOrBlank()) 22.dp else 0.dp),
                    )
                } else {
                    Icon(
                        imageVector = if (media.isLiveTv) Icons.Rounded.LiveTv else Icons.Rounded.Movie,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.25f),
                        modifier = Modifier
                            .size(44.dp)
                            .align(Alignment.Center),
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Black.copy(alpha = 0.22f), Color(0xE60E1627)),
                            ),
                        ),
                )
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (media.isLiveTv) BestCineBranding.PrimaryBlue else Color.Black.copy(alpha = 0.65f),
                    ) {
                        Text(
                            text = if (media.isLiveTv) "AO VIVO" else if (media.season != null) "SÉRIE" else "FILME",
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                        )
                    }
                    if (summary.requiredQuality != null || summary.restrictedGroup != null) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Color(0xCC4A3200),
                            border = BorderStroke(1.dp, Color(0xFFFFCA28).copy(alpha = 0.65f)),
                        ) {
                            Text(
                                text = summary.requiredQuality ?: "Apoiador",
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFFFD54F),
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PartyAvatar(member = hostMember, size = 34.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(Res.string.party_hub_hosted_by, hostMember.displayName),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = mediaSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.82f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (summary.isFull) Color(0xFFEF4444) else Color(0xFF22C55E)),
                    )
                    Text(
                        text = stringResource(Res.string.party_seats, summary.memberCount, summary.maxMembers),
                        style = MaterialTheme.typography.labelMedium,
                        color = tokens.colors.textSecondary,
                    )
                }

                val buttonLabel = when {
                    isCurrentRoom -> stringResource(Res.string.party_hub_return_to_party)
                    restricted -> stringResource(Res.string.party_hub_apoiador_only)
                    summary.isFull -> stringResource(Res.string.party_hub_full)
                    else -> stringResource(Res.string.party_join_action)
                }
                Button(
                    onClick = onJoin,
                    enabled = !joining && (!summary.isFull || isCurrentRoom),
                    shape = RoundedCornerShape(9.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    modifier = Modifier.height(34.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (restricted) Color(0xFF2A3347) else BestCineBranding.PrimaryBlue,
                        contentColor = Color.White,
                    ),
                ) {
                    if (joining) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(14.dp),
                        )
                    } else {
                        if (restricted) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(5.dp))
                        }
                        Text(
                            text = buttonLabel,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PartyHubEmptyCard(
    title: String,
    description: String,
    showEnterCode: Boolean,
    refreshing: Boolean = false,
    onEnterCode: () -> Unit,
    onRefresh: (() -> Unit)? = null,
) {
    val tokens = MaterialTheme.nuvio
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, Color(0xFF233554).copy(alpha = 0.65f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 18.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF101A2E),
                            Color(0xFF0A101D),
                        ),
                    ),
                )
                .padding(horizontal = 28.dp, vertical = 48.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    BestCineBranding.PrimaryBlueBright.copy(alpha = 0.28f),
                                    BestCineBranding.PrimaryBlue.copy(alpha = 0.08f),
                                ),
                            ),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Groups,
                        contentDescription = null,
                        tint = BestCineBranding.PrimaryBlueBright,
                        modifier = Modifier.size(34.dp),
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = tokens.colors.textPrimary,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.colors.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
                if (showEnterCode || onRefresh != null) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (showEnterCode) {
                            Button(
                                onClick = onEnterCode,
                                shape = RoundedCornerShape(11.dp),
                                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = BestCineBranding.PrimaryBlue,
                                    contentColor = Color.White,
                                ),
                            ) {
                                Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    text = stringResource(Res.string.party_hub_enter_code),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                        if (onRefresh != null) {
                            Surface(
                                onClick = { if (!refreshing) onRefresh() },
                                shape = RoundedCornerShape(11.dp),
                                color = Color.White.copy(alpha = 0.06f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                                ) {
                                    if (refreshing) {
                                        CircularProgressIndicator(
                                            color = BestCineBranding.PrimaryBlueBright,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(15.dp),
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.Refresh,
                                            contentDescription = null,
                                            tint = tokens.colors.textPrimary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                    Text(
                                        text = stringResource(Res.string.party_hub_refresh),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = tokens.colors.textPrimary,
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
