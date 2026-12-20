package com.nuvio.app.bestcine.tv

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.nuvio.app.bestcine.BestCineAccountRepository
import com.nuvio.app.bestcine.BestCineBranding
import com.nuvio.app.bestcine.cast.BestCineCastController
import com.nuvio.app.bestcine.cast.BestCineCastDialog
import com.nuvio.app.bestcine.cast.BestCineCastMedia
import com.nuvio.app.bestcine.cast.BestCineCastPlayerLockOverlay
import com.nuvio.app.isDesktop
import com.nuvio.app.core.ui.LocalNuvioBottomNavigationOverlayPadding
import com.nuvio.app.core.ui.NuvioLoadingIndicator
import com.nuvio.app.core.ui.NuvioToastController
import com.nuvio.app.core.ui.PlatformBackHandler
import com.nuvio.app.core.ui.isFullscreenActionActive
import com.nuvio.app.core.ui.isFullscreenActionSupported
import com.nuvio.app.core.ui.nuvio
import com.nuvio.app.core.ui.nuvioSafeBottomPadding
import com.nuvio.app.core.ui.toggleFullscreenAction
import com.nuvio.app.features.party.PartyChat
import com.nuvio.app.features.party.PartyError
import com.nuvio.app.features.party.PartyEvent
import com.nuvio.app.features.party.PartyInlinePanel
import com.nuvio.app.features.party.PartyMedia
import com.nuvio.app.features.party.PartyMemberStatus
import com.nuvio.app.features.party.PartyPanel
import com.nuvio.app.features.party.PartyRepository
import com.nuvio.app.features.party.PartySource
import com.nuvio.app.features.party.UnreadBadge
import com.nuvio.app.features.party.message
import com.nuvio.app.features.party.messageRes
import com.nuvio.app.features.player.handleLiveTvPartyControlsEvent
import com.nuvio.app.features.player.rememberLiveTvPartyControlsState
import com.nuvio.app.features.player.GestureFeedbackIcon
import com.nuvio.app.features.player.GestureFeedbackState
import com.nuvio.app.features.player.HidePlayerSystemBars
import com.nuvio.app.features.player.LockPlayerToLandscape
import com.nuvio.app.features.player.LockPlayerToPortrait
import com.nuvio.app.features.player.ManagePlayerPictureInPicture
import com.nuvio.app.features.player.PlatformPlayerSurface
import com.nuvio.app.features.player.PlayerAudioLevel
import com.nuvio.app.features.player.PlayerControlsAction
import com.nuvio.app.features.player.PlayerControlsState
import com.nuvio.app.features.player.PlayerDialogButton
import com.nuvio.app.features.player.PlayerEngineController
import com.nuvio.app.features.player.PlayerGestureOverlay
import com.nuvio.app.features.player.PlayerLaunch
import com.nuvio.app.features.player.PlayerLeftGestureBoundary
import com.nuvio.app.features.player.PlayerNowPlayingInfo
import com.nuvio.app.features.player.PlayerPanelHeader
import com.nuvio.app.features.player.PlayerPlaybackSnapshot
import com.nuvio.app.features.player.PlayerResizeMode
import com.nuvio.app.features.player.PlayerRightGestureBoundary
import com.nuvio.app.features.player.PlayerSettingsRepository
import com.nuvio.app.features.player.PlayerSideGesture
import com.nuvio.app.features.player.PlayerSideGestureSystemEdgeExclusion
import com.nuvio.app.features.player.PlayerVerticalGestureDominanceRatio
import com.nuvio.app.features.player.PlayerVerticalGestureMinHeightFraction
import com.nuvio.app.features.player.PlayerVerticalGestureSensitivity
import com.nuvio.app.features.player.PlayerVerticalGestureTouchSlopMultiplier
import com.nuvio.app.features.player.rememberIsInPictureInPicture
import com.nuvio.app.features.player.rememberPlayerGestureController
import com.nuvio.app.features.player.sanitizePlaybackHeaders
import com.nuvio.app.features.player.sanitizePlaybackResponseHeaders
import com.nuvio.app.features.player.togglePlayerPictureInPicture
import com.nuvio.app.features.streams.StreamItem
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.compose_player_brightness_level
import nuvio.composeapp.generated.resources.compose_player_muted
import nuvio.composeapp.generated.resources.compose_player_volume_level
import org.jetbrains.compose.resources.getString
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun BestCineTvScreen(
    isSelectedTab: Boolean,
    modifier: Modifier = Modifier,
    topChromePadding: Dp? = null,
    onPlayFullscreen: (PlayerLaunch) -> Unit,
    onOpenPartyMedia: ((PartyMedia) -> Unit)? = null,
) {
    val uiState by BestCineTvRepository.uiState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val tokens = MaterialTheme.nuvio
    val isInPip = rememberIsInPictureInPicture()
    val isFullscreen = (uiState.isFullscreen || (!isDesktop && isInPip)) &&
        uiState.activeChannel != null &&
        uiState.activeStream != null
    val isWindowFullscreen = isFullscreenActionActive()
    var enteredWindowFullscreenByTv by remember { mutableStateOf(false) }
    var previousWindowFullscreen by remember { mutableStateOf(isWindowFullscreen) }
    var epgBrtMinute by remember { mutableStateOf(BestCineTvRepository.currentBrtMinute()) }

    LaunchedEffect(isSelectedTab) {
        if (!isSelectedTab) return@LaunchedEffect
        while (true) {
            val currentMin = BestCineTvRepository.currentBrtMinute()
            if (epgBrtMinute != currentMin) {
                epgBrtMinute = currentMin
            }
            delay(60_000L)
        }
    }

    fun enterFullscreen() {
        if (uiState.activeChannel == null || uiState.activeStream == null) return
        BestCineTvRepository.setFullscreen(true)
        if (isFullscreenActionSupported && !isWindowFullscreen) {
            enteredWindowFullscreenByTv = true
            toggleFullscreenAction()
        }
    }

    fun exitFullscreen() {
        BestCineTvRepository.setFullscreen(false)
        if (enteredWindowFullscreenByTv && isWindowFullscreen) {
            enteredWindowFullscreenByTv = false
            toggleFullscreenAction()
        }
    }

    fun toggleTvFullscreen() {
        if (isFullscreen) exitFullscreen() else enterFullscreen()
    }

    LaunchedEffect(isWindowFullscreen) {
        if (previousWindowFullscreen && !isWindowFullscreen && uiState.isFullscreen) {
            enteredWindowFullscreenByTv = false
            BestCineTvRepository.setFullscreen(false)
        }
        previousWindowFullscreen = isWindowFullscreen
    }

    val isMatchesCategory = uiState.selectedCategory == BESTCINE_TV_MATCHES_CATEGORY

    LaunchedEffect(isSelectedTab) {
        if (isSelectedTab) {
            BestCineTvRepository.ensureCatalogLoaded(forceRefresh = false)
        } else {
            if (uiState.isFullscreen) {
                exitFullscreen()
            }
            if (uiState.activeChannel != null) {
                // Ao sair da aba TV (ex: ir pesquisar filmes/séries), fecha o player embutido
                // mantendo o grupo selecionado para que ao voltar carregue na grade de canais do grupo!
                BestCineTvRepository.closeEmbeddedPlayer()
            }
        }
    }

    LaunchedEffect(isSelectedTab, isMatchesCategory) {
        if (isSelectedTab && (isMatchesCategory || !uiState.matchesState.hasLoadedOnce)) {
            BestCineTvRepository.ensureMatchesLoaded(forceRefresh = false)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            if (BestCineTvRepository.uiState.value.isFullscreen) {
                BestCineTvRepository.setFullscreen(false)
            }
            if (BestCineTvRepository.uiState.value.activeChannel != null) {
                BestCineTvRepository.closeEmbeddedPlayer()
            }
        }
    }

    PlatformBackHandler(enabled = isSelectedTab && isFullscreen) {
        exitFullscreen()
    }

    val tvCastDialogOpen by BestCineCastController.isCastDialogOpen.collectAsStateWithLifecycle()
    val tvCastState by BestCineCastController.state.collectAsStateWithLifecycle()
    if (isSelectedTab && isFullscreen && !isInPip) {
        if (tvCastDialogOpen || tvCastState.isCasting) {
            LockPlayerToPortrait()
        } else {
            LockPlayerToLandscape()
            HidePlayerSystemBars()
        }
    }

    LaunchedEffect(Unit) {
        BestCineTvRepository.ensureCatalogLoaded(forceRefresh = false)
    }

    // Lista pré-filtrada em background no repositório (Dispatchers.Default) para não travar a UI no Android
    val availableMatches = uiState.matchesState.availableMatches

    val filteredCategories = remember(
        uiState.categories,
        uiState.channels,
        uiState.categorySearchQuery,
        availableMatches,
    ) {
        val q = uiState.categorySearchQuery.trim()
        if (q.isEmpty()) {
            val existingMatches = uiState.categories.firstOrNull { it.name == BESTCINE_TV_MATCHES_CATEGORY }
            if (existingMatches == null || existingMatches.count == availableMatches.size) {
                uiState.categories
            } else {
                uiState.categories.map { category ->
                    if (category.name == BESTCINE_TV_MATCHES_CATEGORY) {
                        category.copy(count = availableMatches.size)
                    } else {
                        category
                    }
                }
            }
        } else {
            val matchingChannels = uiState.channels.filter { ch ->
                ch.name.contains(q, ignoreCase = true) ||
                    ch.group.contains(q, ignoreCase = true) ||
                    ch.epgSummary.contains(q, ignoreCase = true)
            }
            val matchingCountsByGroup = matchingChannels.groupingBy { it.group.lowercase() }.eachCount()
            val matchingMatchesCount = availableMatches.count { m ->
                matchMatchesSearchQuery(m, q)
            }

            uiState.categories.mapNotNull { category ->
                if (category.name == BESTCINE_TV_ALL_CATEGORY) {
                    if (matchingChannels.isNotEmpty()) {
                        category.copy(count = matchingChannels.size)
                    } else {
                        null
                    }
                } else if (category.name == BESTCINE_TV_FAVORITES_CATEGORY) {
                    val favMatches = matchingChannels.count { it.id in uiState.favoriteChannelIds }
                    when {
                        category.name.contains(q, ignoreCase = true) -> category
                        favMatches > 0 -> category.copy(count = favMatches)
                        else -> null
                    }
                } else if (category.name == BESTCINE_TV_RECENTS_CATEGORY) {
                    val recentSet = uiState.recentChannelIds.toSet()
                    val recMatches = matchingChannels.count { it.id in recentSet }
                    when {
                        category.name.contains(q, ignoreCase = true) -> category
                        recMatches > 0 -> category.copy(count = recMatches)
                        else -> null
                    }
                } else if (category.name == BESTCINE_TV_MATCHES_CATEGORY) {
                    when {
                        category.name.contains(q, ignoreCase = true) || "futebol".contains(q, ignoreCase = true) ->
                            category.copy(count = availableMatches.size)
                        matchingMatchesCount > 0 -> category.copy(count = matchingMatchesCount)
                        else -> null
                    }
                } else {
                    val groupNameMatches = category.name.contains(q, ignoreCase = true)
                    val channelMatchCount = matchingCountsByGroup[category.name.lowercase()] ?: 0
                    when {
                        groupNameMatches -> category
                        channelMatchCount > 0 -> category.copy(count = channelMatchCount)
                        else -> null
                    }
                }
            }
        }
    }

    val filteredMatches = remember(
        availableMatches,
        uiState.matchesState.selectedSportKey,
        uiState.searchQuery,
        uiState.categorySearchQuery,
    ) {
        val selectedSport = uiState.matchesState.selectedSportKey
        val bySport = if (selectedSport == null) {
            availableMatches
        } else {
            availableMatches.filter { it.sportKey == selectedSport }
        }
        val q = uiState.searchQuery.trim().ifEmpty {
            val leftQ = uiState.categorySearchQuery.trim()
            if (leftQ.isEmpty() || BESTCINE_TV_MATCHES_CATEGORY.contains(leftQ, ignoreCase = true) || "futebol".contains(leftQ, ignoreCase = true) || "esportes".contains(leftQ, ignoreCase = true)) "" else leftQ
        }
        if (q.isEmpty()) {
            bySport
        } else {
            bySport.filter { matchMatchesSearchQuery(it, q) }
        }
    }

    val filteredChannels = remember(
        uiState.channels,
        uiState.channelsByCategory,
        uiState.selectedCategory,
        uiState.favoriteChannelIds,
        uiState.recentChannelIds,
        uiState.categorySearchQuery,
        uiState.searchQuery,
    ) {
        val leftQuery = uiState.categorySearchQuery.trim()
        val rightQuery = uiState.searchQuery.trim()
        val isFavoritesCategory = uiState.selectedCategory == BESTCINE_TV_FAVORITES_CATEGORY
        val isRecentsCategory = uiState.selectedCategory == BESTCINE_TV_RECENTS_CATEGORY

        // Caminho rápido O(1) ao trocar de grupo sem busca ativa (evita varrer ~2.500 canais na UI Thread)
        if (leftQuery.isEmpty() && rightQuery.isEmpty()) {
            return@remember when {
                uiState.selectedCategory == BESTCINE_TV_ALL_CATEGORY -> uiState.channels
                isFavoritesCategory -> uiState.channels.filter { it.id in uiState.favoriteChannelIds }
                isRecentsCategory -> {
                    if (uiState.recentChannelIds.isEmpty()) {
                        emptyList()
                    } else {
                        val recentSet = uiState.recentChannelIds.toSet()
                        val byId = uiState.channels
                            .filter { it.id in recentSet }
                            .associateBy { it.id }
                        uiState.recentChannelIds.mapNotNull { byId[it] }
                    }
                }
                else -> uiState.channelsByCategory[uiState.selectedCategory]
                    ?: uiState.channels.filter { it.group.equals(uiState.selectedCategory, ignoreCase = true) }
            }
        }

        val recentRankById = if (isRecentsCategory) {
            uiState.recentChannelIds.withIndex().associate { (idx, id) -> id to idx }
        } else {
            emptyMap()
        }

        // Se o usuário digitou o nome de um canal na busca da esquerda e o grupo atual não tem esse canal,
        // exibe automaticamente os canais encontrados em qualquer grupo!
        val selectedGroupMatchesLeftQuery = leftQuery.isNotEmpty() &&
            uiState.selectedCategory != BESTCINE_TV_ALL_CATEGORY &&
            uiState.selectedCategory.contains(leftQuery, ignoreCase = true)

        val hasMatchInSelectedCategory = if (leftQuery.isEmpty() || uiState.selectedCategory == BESTCINE_TV_ALL_CATEGORY) {
            true
        } else if (isFavoritesCategory) {
            uiState.channels.any { ch ->
                ch.id in uiState.favoriteChannelIds && (
                    ch.name.contains(leftQuery, ignoreCase = true) ||
                        ch.group.contains(leftQuery, ignoreCase = true) ||
                        ch.epgSummary.contains(leftQuery, ignoreCase = true)
                    )
            }
        } else if (isRecentsCategory) {
            uiState.channels.any { ch ->
                ch.id in recentRankById && (
                    ch.name.contains(leftQuery, ignoreCase = true) ||
                        ch.group.contains(leftQuery, ignoreCase = true) ||
                        ch.epgSummary.contains(leftQuery, ignoreCase = true)
                    )
            }
        } else {
            uiState.channels.any { ch ->
                ch.group.equals(uiState.selectedCategory, ignoreCase = true) && (
                    ch.name.contains(leftQuery, ignoreCase = true) ||
                        ch.group.contains(leftQuery, ignoreCase = true) ||
                        ch.epgSummary.contains(leftQuery, ignoreCase = true)
                    )
            }
        }

        val result = uiState.channels.filter { channel ->
            val matchesCategory = uiState.selectedCategory == BESTCINE_TV_ALL_CATEGORY ||
                (!hasMatchInSelectedCategory && leftQuery.isNotEmpty()) ||
                when {
                    isFavoritesCategory -> channel.id in uiState.favoriteChannelIds
                    isRecentsCategory -> channel.id in recentRankById
                    else -> channel.group.equals(uiState.selectedCategory, ignoreCase = true)
                }

            val matchesLeftQuery = leftQuery.isEmpty() ||
                selectedGroupMatchesLeftQuery ||
                channel.name.contains(leftQuery, ignoreCase = true) ||
                channel.group.contains(leftQuery, ignoreCase = true) ||
                channel.epgSummary.contains(leftQuery, ignoreCase = true)

            val matchesRightQuery = rightQuery.isEmpty() ||
                channel.name.contains(rightQuery, ignoreCase = true) ||
                channel.group.contains(rightQuery, ignoreCase = true) ||
                channel.epgSummary.contains(rightQuery, ignoreCase = true)

            matchesCategory && matchesLeftQuery && matchesRightQuery
        }
        if (isRecentsCategory && hasMatchInSelectedCategory) {
            result.sortedBy { recentRankById[it.id] ?: Int.MAX_VALUE }
        } else {
            result
        }
    }

    fun selectChannel(channel: BestCineTvChannel) {
        scope.launch {
            BestCineTvRepository.openChannelEmbedded(channel)
        }
    }

    fun zapRelative(delta: Int) {
        val current = uiState.activeChannel ?: return
        val list = filteredChannels.ifEmpty { uiState.channels }
        if (list.isEmpty()) return
        val idx = list.indexOfFirst { it.id == current.id }
        val nextIdx = if (idx < 0) 0 else (idx + delta + list.size) % list.size
        selectChannel(list[nextIdx])
    }

    val screenBackground by animateColorAsState(
        targetValue = if (isFullscreen) Color.Black else tokens.colors.background,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "tv_screen_background",
    )
    val statusBarTopPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val animatedTopPadding by animateDpAsState(
        targetValue = if (isFullscreen) 0.dp else (topChromePadding ?: (statusBarTopPadding + 12.dp)),
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "tv_top_padding",
    )
    val animatedContentHorizontalPadding by animateDpAsState(
        targetValue = if (isFullscreen) 0.dp else 18.dp,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "tv_content_horizontal_padding",
    )
    val animatedContentVerticalPadding by animateDpAsState(
        targetValue = if (isFullscreen) 0.dp else 8.dp,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "tv_content_vertical_padding",
    )
    val bottomNavOverlayPadding = if (!isFullscreen && LocalNuvioBottomNavigationOverlayPadding.current > 0.dp) {
        nuvioSafeBottomPadding()
    } else {
        0.dp
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(screenBackground)
            .padding(top = animatedTopPadding),
    ) {
        val isCompactMobile = maxWidth < 680.dp
        val sidebarWidth = when {
            maxWidth >= 1150.dp -> 265.dp
            maxWidth >= 900.dp -> 240.dp
            else -> 210.dp
        }

        Row(
            modifier = Modifier.fillMaxSize(),
        ) {
            // ============================================================
            // COLUNA 1 (ESQUERDA): PAINEL VERTICAL DE CATEGORIAS / GRUPOS (DESKTOP / TABLET)
            // ============================================================
            AnimatedVisibility(
                visible = !isFullscreen && !isCompactMobile,
                enter = fadeIn(tween(200)) + expandHorizontally(tween(220, easing = FastOutSlowInEasing)),
                exit = fadeOut(tween(140)) + shrinkHorizontally(tween(220, easing = FastOutSlowInEasing)),
            ) {
                Row(modifier = Modifier.fillMaxHeight()) {
                    BestCineTvCategoriesSidebar(
                        categories = filteredCategories,
                        selectedCategory = uiState.selectedCategory,
                        categorySearchQuery = uiState.categorySearchQuery,
                        matchesHasLoadedOnce = uiState.matchesState.hasLoadedOnce,
                        onCategorySearchChange = BestCineTvRepository::setCategorySearchQuery,
                        onSelectCategory = BestCineTvRepository::setSelectedCategory,
                        width = sidebarWidth,
                    )

                    VerticalDivider(
                        thickness = 1.dp,
                        color = Color.White.copy(alpha = 0.08f),
                    )
                }
            }

            // ============================================================
            // ÁREA PRINCIPAL (DIREITA): GRADE OU PLAYER EMBUTIDO + CANAIS
            // ============================================================
            val horizontalContentPadding = if (isFullscreen) {
                0.dp
            } else if (isCompactMobile) {
                12.dp
            } else {
                animatedContentHorizontalPadding
            }
            val bottomContentPadding = if (isFullscreen || bottomNavOverlayPadding > 0.dp) {
                0.dp
            } else {
                animatedContentVerticalPadding
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(
                        start = horizontalContentPadding,
                        end = horizontalContentPadding,
                        top = animatedContentVerticalPadding,
                        bottom = bottomContentPadding,
                    ),
            ) {
                AnimatedVisibility(
                    visible = !isFullscreen,
                    enter = fadeIn(tween(200)) + expandVertically(tween(220, easing = FastOutSlowInEasing)),
                    exit = fadeOut(tween(140)) + shrinkVertically(tween(220, easing = FastOutSlowInEasing)),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        // Cabeçalho superior
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(BestCineBranding.PrimaryBlue.copy(alpha = 0.18f))
                                    .border(1.dp, BestCineBranding.PrimaryBlue.copy(alpha = 0.45f), RoundedCornerShape(9.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.LiveTv,
                                    contentDescription = null,
                                    tint = BestCineBranding.PrimaryBlueBright,
                                    modifier = Modifier.size(18.dp),
                                )
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = when (uiState.selectedCategory) {
                                        BESTCINE_TV_ALL_CATEGORY -> "TV ao Vivo"
                                        BESTCINE_TV_MATCHES_CATEGORY -> "Jogos de hoje"
                                        else -> uiState.selectedCategory
                                    },
                                    style = MaterialTheme.typography.titleLarge,
                                    color = tokens.colors.textPrimary,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = if (isMatchesCategory) {
                                        when {
                                            uiState.matchesState.isLoading && filteredMatches.isEmpty() -> "Carregando jogos de hoje..."
                                            filteredMatches.size == 1 -> "1 jogo"
                                            else -> "${filteredMatches.size} jogos"
                                        }
                                    } else {
                                        if (filteredChannels.size == 1) {
                                            "1 canal disponível"
                                        } else {
                                            "${filteredChannels.size} canais disponíveis"
                                        }
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.colors.textMuted,
                                )
                            }

                            if (!isCompactMobile) {
                                // Busca de canal/programa em memória (Desktop/Tablet)
                                CompactSearchField(
                                    value = uiState.searchQuery,
                                    placeholder = if (isMatchesCategory) {
                                        "Buscar time, liga ou canal..."
                                    } else {
                                        "Buscar canal ou programa..."
                                    },
                                    onValueChange = BestCineTvRepository::setSearchQuery,
                                    modifier = Modifier.width(240.dp),
                                )
                            }

                            if (uiState.activeChannel != null) {
                                Button(
                                    onClick = BestCineTvRepository::closeEmbeddedPlayer,
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color.White.copy(alpha = 0.08f),
                                        contentColor = tokens.colors.textPrimary,
                                    ),
                                ) {
                                    Icon(Icons.Rounded.GridView, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Grade", style = MaterialTheme.typography.labelMedium)
                                }
                            }

                            Button(
                                onClick = {
                                    scope.launch {
                                        if (isMatchesCategory) {
                                            BestCineTvRepository.ensureMatchesLoaded(forceRefresh = true)
                                            if (uiState.channels.isEmpty()) {
                                                BestCineTvRepository.ensureCatalogLoaded(forceRefresh = false)
                                            }
                                        } else {
                                            BestCineTvRepository.ensureCatalogLoaded(forceRefresh = true)
                                        }
                                    }
                                },
                                enabled = if (isMatchesCategory) !uiState.matchesState.isLoading else !uiState.isLoadingCatalog,
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color.White.copy(alpha = 0.08f),
                                    contentColor = tokens.colors.textPrimary,
                                ),
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                if (!isCompactMobile) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Atualizar", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }

                        if (isCompactMobile && uiState.activeChannel == null) {
                            Spacer(modifier = Modifier.height(10.dp))
                            CompactSearchField(
                                value = uiState.searchQuery,
                                placeholder = "Buscar grupo, canal ou programa...",
                                onValueChange = { q ->
                                    BestCineTvRepository.setSearchQuery(q)
                                    BestCineTvRepository.setCategorySearchQuery(q)
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            LazyRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(filteredCategories, key = { it.name }) { category ->
                                    val isSelected = category.name == uiState.selectedCategory
                                    Surface(
                                        onClick = { BestCineTvRepository.setSelectedCategory(category.name) },
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (isSelected) {
                                            BestCineBranding.PrimaryBlue.copy(alpha = 0.24f)
                                        } else {
                                            Color.White.copy(alpha = 0.06f)
                                        },
                                        border = BorderStroke(
                                            1.dp,
                                            if (isSelected) BestCineBranding.PrimaryBlueBright else Color.White.copy(alpha = 0.10f),
                                        ),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Text(
                                                text = category.name,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = if (isSelected) Color.White else tokens.colors.textPrimary,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            )
                                            if (category.name != BESTCINE_TV_MATCHES_CATEGORY || uiState.matchesState.hasLoadedOnce) {
                                                Text(
                                                    text = "${category.count}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (isSelected) BestCineBranding.PrimaryBlueBright else tokens.colors.textMuted,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                    // Banner de aviso/erro (nunca empurra o layout durante "Sintonizando...")
                    val topAlertMessage = uiState.bannerMessage?.takeIf { uiState.openingChannelId == null }
                    topAlertMessage?.let { msg ->
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (uiState.isBannerError) {
                                tokens.colors.danger.copy(alpha = 0.16f)
                            } else {
                                BestCineBranding.PrimaryBlue.copy(alpha = 0.16f)
                            },
                            border = BorderStroke(
                                1.dp,
                                if (uiState.isBannerError) {
                                    tokens.colors.danger.copy(alpha = 0.45f)
                                } else {
                                    BestCineBranding.PrimaryBlue.copy(alpha = 0.40f)
                                },
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (uiState.isBannerError) tokens.colors.danger else tokens.colors.textPrimary,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = BestCineTvRepository::clearBanner,
                                    modifier = Modifier.size(22.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Fechar aviso",
                                        tint = tokens.colors.textMuted,
                                        modifier = Modifier.size(15.dp),
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                }
            }

            // Conteúdo principal
            when {
                uiState.activeChannel != null && uiState.activeStream != null -> {
                    // ============================================================
                    // MODO PLAYER EMBUTIDO + LISTA DE CANAIS DO GRUPO AO LADO
                    // (TELA CHEIA IN-PLACE SUAVE, SEM RECARREGAR O STREAM!)
                    // ============================================================
                    BestCineTvSplitPlayerLayout(
                        isSelectedTab = isSelectedTab,
                        isFullscreen = isFullscreen,
                        isCompactMobile = isCompactMobile,
                        bottomOverlayPadding = bottomNavOverlayPadding,
                        epgBrtMinute = epgBrtMinute,
                        selectedCategory = uiState.selectedCategory,
                        channels = filteredChannels.ifEmpty { uiState.channels },
                        favoriteChannelIds = uiState.favoriteChannelIds,
                        activeChannel = uiState.activeChannel!!,
                        activeStreams = uiState.activeStreams,
                        activeStreamIndex = uiState.activeStreamIndex,
                        activeEpgDetails = uiState.activeEpgDetails,
                        isLoadingEpg = uiState.isLoadingEpg,
                        openingChannelId = uiState.openingChannelId,
                        openingChannelName = uiState.openingChannelId?.let { id ->
                            uiState.channels.firstOrNull { it.id == id }?.name
                        },
                        onSelectChannel = ::selectChannel,
                        onToggleFavoriteChannel = BestCineTvRepository::toggleFavoriteChannel,
                        onSelectSourceIndex = { idx ->
                            BestCineTvRepository.selectActiveStreamIndex(idx)
                        },
                        onPreviousChannel = { zapRelative(-1) },
                        onNextChannel = { zapRelative(+1) },
                        onEnterFullscreen = ::enterFullscreen,
                        onExitFullscreen = ::exitFullscreen,
                        onToggleFullscreen = ::toggleTvFullscreen,
                        onClosePlayer = {
                            exitFullscreen()
                            BestCineTvRepository.closeEmbeddedPlayer()
                        },
                        onOpenPartyMedia = onOpenPartyMedia,
                    )
                }

                isMatchesCategory -> {
                    BestCineTvMatchesPanel(
                        matches = filteredMatches,
                        availableMatches = availableMatches,
                        matchesState = uiState.matchesState,
                        channels = uiState.channels,
                        openingChannelId = uiState.openingChannelId,
                        isCompactMobile = isCompactMobile,
                        bottomOverlayPadding = bottomNavOverlayPadding,
                        onSelectSportKey = BestCineTvRepository::setSelectedSportKey,
                        onRetry = {
                            scope.launch { BestCineTvRepository.ensureMatchesLoaded(forceRefresh = true) }
                        },
                        onSelectChannel = ::selectChannel,
                        onSearchBroadcast = BestCineTvRepository::openBroadcastSearch,
                    )
                }

                uiState.isLoadingCatalog && uiState.channels.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            NuvioLoadingIndicator(size = 34.dp, color = BestCineBranding.PrimaryBlueBright)
                            Text(
                                text = "Carregando grade de TV ao vivo...",
                                style = MaterialTheme.typography.bodyLarge,
                                color = tokens.colors.textSecondary,
                            )
                        }
                    }
                }

                uiState.catalogError != null && uiState.channels.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(24.dp),
                        ) {
                            Text(
                                text = uiState.catalogError.orEmpty(),
                                style = MaterialTheme.typography.bodyLarge,
                                color = tokens.colors.textSecondary,
                            )
                            Button(
                                onClick = {
                                    scope.launch { BestCineTvRepository.ensureCatalogLoaded(forceRefresh = true) }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = BestCineBranding.PrimaryBlue,
                                    contentColor = Color.White,
                                ),
                            ) {
                                Text("Tentar novamente")
                            }
                        }
                    }
                }

                filteredChannels.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = when (uiState.selectedCategory) {
                                BESTCINE_TV_FAVORITES_CATEGORY ->
                                    "Nenhum canal favorito ainda. Toque na estrela ☆ em qualquer canal para adicioná-lo aqui."
                                BESTCINE_TV_RECENTS_CATEGORY ->
                                    "Nenhum canal recém assistido ainda. Os 10 últimos canais que você assistir aparecerão aqui."
                                else ->
                                    "Nenhum canal encontrado para esse filtro."
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            color = tokens.colors.textMuted,
                            modifier = Modifier.padding(horizontal = 24.dp),
                        )
                    }
                }

                else -> {
                    // ============================================================
                    // MODO GRADE COMPACTA (ESTILO IPTV)
                    // ============================================================
                    Box(modifier = Modifier.fillMaxSize()) {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = if (isCompactMobile) 140.dp else 158.dp),
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                bottom = if (bottomNavOverlayPadding > 0.dp) {
                                    bottomNavOverlayPadding + 16.dp
                                } else {
                                    24.dp
                                },
                            ),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(filteredChannels, key = { it.id }) { channel ->
                                BestCineTvGridCard(
                                    channel = channel,
                                    epgBrtMinute = epgBrtMinute,
                                    isFavorite = channel.id in uiState.favoriteChannelIds,
                                    isOpening = uiState.openingChannelId == channel.id,
                                    enabled = uiState.openingChannelId == null,
                                    onToggleFavorite = { BestCineTvRepository.toggleFavoriteChannel(channel.id) },
                                    onClick = { selectChannel(channel) },
                                )
                            }
                        }

                        val openingGridName = uiState.openingChannelId?.let { id ->
                            uiState.channels.firstOrNull { it.id == id }?.name
                        }
                        androidx.compose.animation.AnimatedVisibility(
                            visible = uiState.openingChannelId != null,
                            enter = fadeIn(tween(150)),
                            exit = fadeOut(tween(180)),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(
                                    bottom = if (bottomNavOverlayPadding > 0.dp) {
                                        bottomNavOverlayPadding + 12.dp
                                    } else {
                                        20.dp
                                    },
                                ),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = Color(0xE60A1120),
                                border = BorderStroke(1.dp, BestCineBranding.PrimaryBlueBright.copy(alpha = 0.48f)),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    NuvioLoadingIndicator(size = 16.dp, color = BestCineBranding.PrimaryBlueBright)
                                    Text(
                                        text = if (!openingGridName.isNullOrBlank()) {
                                            "Sintonizando $openingGridName..."
                                        } else {
                                            "Sintonizando canal..."
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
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

@Composable
private fun BestCineTvCategoriesSidebar(
    categories: List<BestCineTvCategoryItem>,
    selectedCategory: String,
    categorySearchQuery: String,
    matchesHasLoadedOnce: Boolean,
    onCategorySearchChange: (String) -> Unit,
    onSelectCategory: (String) -> Unit,
    width: Dp = 260.dp,
) {
    val tokens = MaterialTheme.nuvio

    Column(
        modifier = Modifier
            .width(width)
            .fillMaxHeight()
            .background(Color(0xFF0A0E18))
            .padding(horizontal = 10.dp, vertical = 10.dp),
    ) {
        CompactSearchField(
            value = categorySearchQuery,
            placeholder = "Buscar grupo ou canal...",
            onValueChange = onCategorySearchChange,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(modifier = Modifier.height(10.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(3.dp),
            contentPadding = PaddingValues(bottom = 20.dp),
        ) {
            items(categories, key = { it.name }) { category ->
                val isSelected = category.name == selectedCategory
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(9.dp))
                        .background(
                            if (isSelected) BestCineBranding.PrimaryBlue else Color.Transparent,
                        )
                        .clickable { onSelectCategory(category.name) }
                        .padding(horizontal = 11.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = category.name,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isSelected) Color.White else tokens.colors.textSecondary,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (category.name != BESTCINE_TV_MATCHES_CATEGORY || matchesHasLoadedOnce) {
                        Text(
                            text = category.count.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSelected) Color.White.copy(alpha = 0.92f) else tokens.colors.textMuted,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BestCineTvSplitPlayerLayout(
    isSelectedTab: Boolean,
    isFullscreen: Boolean,
    epgBrtMinute: Int,
    selectedCategory: String,
    channels: List<BestCineTvChannel>,
    favoriteChannelIds: Set<String>,
    activeChannel: BestCineTvChannel,
    activeStreams: List<StreamItem>,
    activeStreamIndex: Int,
    activeEpgDetails: BestCineTvEpgDetails?,
    isLoadingEpg: Boolean,
    openingChannelId: String?,
    openingChannelName: String? = null,
    onSelectChannel: (BestCineTvChannel) -> Unit,
    onToggleFavoriteChannel: (String) -> Unit,
    onSelectSourceIndex: (Int) -> Unit,
    onPreviousChannel: () -> Unit,
    onNextChannel: () -> Unit,
    onEnterFullscreen: () -> Unit,
    onExitFullscreen: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onClosePlayer: () -> Unit,
    isCompactMobile: Boolean = false,
    bottomOverlayPadding: Dp = 0.dp,
    onOpenPartyMedia: ((PartyMedia) -> Unit)? = null,
) {
    val tokens = MaterialTheme.nuvio
    val currentStream = activeStreams.getOrNull(activeStreamIndex) ?: activeStreams.firstOrNull() ?: return
    val sourceUrl = currentStream.url?.trim().orEmpty()
    val requestHeaders = remember(currentStream) {
        sanitizePlaybackHeaders(currentStream.behaviorHints.proxyHeaders?.request.orEmpty())
    }
    val responseHeaders = remember(currentStream) {
        sanitizePlaybackResponseHeaders(currentStream.behaviorHints.proxyHeaders?.response.orEmpty())
    }

    LaunchedEffect(activeChannel.id) {
        BestCineTvRepository.loadChannelEpgDetails(activeChannel)
    }

    var playbackRetryNonce by remember(activeChannel.id, sourceUrl) { mutableStateOf(0) }
    var failedSourceIndices by remember(activeChannel.id) { mutableStateOf(emptySet<Int>()) }
    var failoverStatusMessage by remember(activeChannel.id) { mutableStateOf<String?>(null) }
    var hasPlayedCurrentSource by remember(activeChannel.id, sourceUrl, playbackRetryNonce) { mutableStateOf(false) }

    var controller by remember(activeChannel.id, sourceUrl, playbackRetryNonce) { mutableStateOf<PlayerEngineController?>(null) }
    val snapshotState = remember(activeChannel.id, sourceUrl, playbackRetryNonce) { mutableStateOf(PlayerPlaybackSnapshot()) }
    var isPlaying by remember(activeChannel.id, sourceUrl, playbackRetryNonce) { mutableStateOf(false) }
    var isLoading by remember(activeChannel.id, sourceUrl, playbackRetryNonce) { mutableStateOf(true) }
    var isEnded by remember(activeChannel.id, sourceUrl, playbackRetryNonce) { mutableStateOf(false) }
    var eofReconnectAttempts by remember(activeChannel.id, sourceUrl) { mutableStateOf(0) }
    var videoSize by remember(activeChannel.id, sourceUrl, playbackRetryNonce) { mutableStateOf(IntSize.Zero) }
    var playerError by remember(activeChannel.id, sourceUrl, playbackRetryNonce) { mutableStateOf<String?>(null) }
    var isMuted by remember { mutableStateOf(false) }
    var resizeMode by remember { mutableStateOf(PlayerResizeMode.Fit) }
    var playbackSpeed by remember { mutableStateOf(1f) }
    var playerControlsVisible by remember(activeChannel.id, sourceUrl) { mutableStateOf(true) }
    var controlsActivityTick by remember { mutableStateOf(0) }
    val isInPip = rememberIsInPictureInPicture()
    val castState by BestCineCastController.state.collectAsStateWithLifecycle()
    val isCastingNow = castState.isCasting || castState.isConnecting
    var showCastDialog by remember { mutableStateOf(false) }

    val castLiveStreamAt: (Int) -> Unit = { targetIndex ->
        val targetStream = activeStreams.getOrNull(targetIndex)
        val targetUrl = targetStream?.url?.trim().orEmpty()
        if (targetStream != null && targetUrl.isNotBlank() && BestCineCastController.hasActiveDevice) {
            val targetHeaders = sanitizePlaybackHeaders(targetStream.behaviorHints.proxyHeaders?.request.orEmpty())
            val liveMedia = BestCineCastMedia(
                title = activeChannel.name,
                url = targetUrl,
                headers = targetHeaders,
                contentType = targetStream.streamType?.takeIf { it.isNotBlank() } ?: "application/vnd.apple.mpegurl",
                isLive = true,
            )
            BestCineTvRepository.rememberPreferredSourceForChannel(activeChannel, targetIndex)
            controller?.pause()
            BestCineCastController.switchMediaOnActiveDevice(liveMedia)
        }
    }

    val partyScope = rememberCoroutineScope()
    val partyState by PartyRepository.state.collectAsStateWithLifecycle()
    val partyAvailable by PartyRepository.available.collectAsStateWithLifecycle()
    val partyCanCreate by PartyRepository.canCreate.collectAsStateWithLifecycle()
    val partyAccountState by BestCineAccountRepository.state.collectAsStateWithLifecycle()
    val pendingOpenPartyPanelToken by BestCineTvRepository.pendingOpenPartyPanelToken.collectAsStateWithLifecycle()
    var showTvPartyPanel by remember { mutableStateOf(false) }
    var showTvPartyChat by remember { mutableStateOf(false) }
    var tvPartyPanelToken by remember { mutableStateOf(0L) }
    LaunchedEffect(pendingOpenPartyPanelToken) {
        if (pendingOpenPartyPanelToken > 0L) {
            PartyRepository.refreshStatusAsync()
            showTvPartyPanel = true
            showTvPartyChat = true
            BestCineTvRepository.consumePendingOpenPartyPanelToken(pendingOpenPartyPanelToken)
        }
    }
    var tvPartyMessage by remember { mutableStateOf("") }
    var tvPartyMessageToken by remember { mutableStateOf(0L) }
    var tvPartyChatVisibleDesktop by remember { mutableStateOf(false) }
    var tvCopyPartyInvite by remember { mutableStateOf<() -> Unit>({}) }

    val showTvPartyFeedback: (String) -> Unit = { msg ->
        if (isDesktop) {
            tvPartyMessage = msg
            tvPartyMessageToken += 1L
        } else {
            NuvioToastController.show(msg)
        }
    }

    val currentTvPartyMedia = remember(activeChannel, activeStreamIndex, activeStreams) {
        val stream = activeStreams.getOrNull(activeStreamIndex)
        val sourceLabel = listOfNotNull(
            stream?.name?.trim()?.takeIf { it.isNotEmpty() },
            stream?.title?.trim()?.takeIf { it.isNotEmpty() },
        ).distinct().joinToString(" · ").take(160).takeIf { it.isNotBlank() }
        PartyMedia(
            type = "tv",
            metaId = activeChannel.id,
            metaType = "tv",
            videoId = activeChannel.id,
            title = activeChannel.name,
            description = activeChannel.epgSummary.takeIf { it.isNotBlank() }?.take(300),
            poster = activeChannel.logoUrl,
            background = activeChannel.backgroundUrl,
            logo = activeChannel.logoUrl,
            tvGroup = activeChannel.group.takeIf { it.isNotBlank() },
            source = PartySource(
                addonId = "bestcine",
                name = sourceLabel,
            ),
        )
    }

    val startTvParty: (Boolean) -> Unit = { isPublic ->
        partyScope.launch {
            val error = PartyRepository.create(currentTvPartyMedia, isPublic = isPublic)
            if (error != null) {
                showTvPartyFeedback(getString(error.messageRes))
            }
        }
    }

    val openTvPartyUi: () -> Unit = {
        PartyRepository.refreshStatusAsync()
        val next = !showTvPartyPanel
        if (next && PartyChat.unread.value > 0) showTvPartyChat = true
        showTvPartyPanel = next
    }

    val switchTvPartyToCurrentChannel: () -> Unit = {
        PartyRepository.publishMedia(currentTvPartyMedia, positionMs = 0L)
    }

    val watchWithTvPartyChannel: () -> Unit = {
        val media = PartyRepository.state.value.party?.media
        if (media != null && media.isLiveTv) {
            showTvPartyPanel = false
            partyScope.launch {
                val result = BestCineTvRepository.openChannelForParty(
                    channelId = media.metaId,
                    channelName = media.title,
                    preferredGroup = media.tvGroup,
                )
                when (result) {
                    is BestCineTvResolveResult.Cooldown -> showTvPartyFeedback(result.message)
                    is BestCineTvResolveResult.Error -> showTvPartyFeedback(result.message)
                    is BestCineTvResolveResult.Ready -> Unit
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        PartyRepository.refreshStatusAsync()
    }

    LaunchedEffect(currentTvPartyMedia.key) {
        val party = PartyRepository.state.value.party ?: return@LaunchedEffect
        if (party.isHost && party.media.key != currentTvPartyMedia.key) {
            PartyRepository.publishMedia(currentTvPartyMedia, positionMs = 0L)
        }
    }

    LaunchedEffect(partyState.party?.id, currentTvPartyMedia.key, isPlaying, isLoading, playerError) {
        val party = partyState.party ?: return@LaunchedEffect
        val status = when {
            playerError != null -> PartyMemberStatus.Browsing
            isLoading -> PartyMemberStatus.Buffering
            isPlaying -> PartyMemberStatus.Ready
            else -> PartyMemberStatus.Loading
        }
        PartyRepository.setLocalStatus(status, currentTvPartyMedia.key)
    }

    val latestSelectedTab by rememberUpdatedState(isSelectedTab)
    val latestCurrentTvPartyMedia by rememberUpdatedState(currentTvPartyMedia)
    val latestOnOpenPartyMedia by rememberUpdatedState(onOpenPartyMedia)
    LaunchedEffect(Unit) {
        PartyRepository.events.collect { event ->
            if (isDesktop && latestSelectedTab) showTvPartyFeedback(event.message())
            if (latestSelectedTab && event is PartyEvent.MediaChanged) {
                if (event.media.isLiveTv) {
                    if (event.media.key != latestCurrentTvPartyMedia.key) {
                        partyScope.launch {
                            BestCineTvRepository.openChannelForParty(
                                channelId = event.media.metaId,
                                channelName = event.media.title,
                                preferredGroup = event.media.tvGroup,
                            )
                        }
                    }
                } else {
                    latestOnOpenPartyMedia?.invoke(event.media)
                }
            }
        }
    }

    val tvPartyControlsState = rememberLiveTvPartyControlsState(
        channelMedia = currentTvPartyMedia,
        panelToken = tvPartyPanelToken,
        message = tvPartyMessage,
        messageToken = tvPartyMessageToken,
        chatVisible = tvPartyChatVisibleDesktop,
        onShowMessage = showTvPartyFeedback,
        onCopyInviteChanged = { tvCopyPartyInvite = it },
    )

    fun nextUntriedSourceIndex(excluding: Set<Int>): Int? {
        if (activeStreams.size <= 1) return null
        for (offset in 1 until activeStreams.size) {
            val candidate = (activeStreamIndex + offset) % activeStreams.size
            if (candidate !in excluding) return candidate
        }
        return null
    }

    val hasUntriedFallbackSources = activeStreams.size > 1 &&
        nextUntriedSourceIndex(failedSourceIndices + activeStreamIndex) != null

    val selectSourceManually: (Int) -> Unit = { idx ->
        failedSourceIndices = failedSourceIndices - idx
        eofReconnectAttempts = 0
        failoverStatusMessage = null
        playerError = null
        BestCineTvRepository.rememberPreferredSourceForChannel(activeChannel, idx)
        onSelectSourceIndex(idx)
        if (BestCineCastController.hasActiveDevice) {
            castLiveStreamAt(idx)
        }
    }

    val retryActiveChannelPlayback: () -> Unit = {
        failedSourceIndices = emptySet()
        eofReconnectAttempts = 0
        failoverStatusMessage = null
        playerError = null
        playbackRetryNonce += 1
    }

    // Auto-failover imediato quando a fonte atual retorna erro de reprodução
    LaunchedEffect(
        activeChannel.id,
        activeStreamIndex,
        sourceUrl,
        playerError,
        activeStreams.size,
        openingChannelId,
    ) {
        if (playerError == null || activeStreams.size <= 1 || openingChannelId != null || isCastingNow) {
            return@LaunchedEffect
        }
        delay(500L)
        val updatedFailed = failedSourceIndices + activeStreamIndex
        val nextIdx = nextUntriedSourceIndex(updatedFailed)
        failedSourceIndices = updatedFailed
        if (nextIdx != null) {
            val currentLabel = formatBestCineTvSourceLabel(activeStreams.getOrNull(activeStreamIndex), activeStreamIndex)
            val nextLabel = formatBestCineTvSourceLabel(activeStreams.getOrNull(nextIdx), nextIdx)
            failoverStatusMessage = "$currentLabel indisponível — alternando para $nextLabel..."
            playerError = null
            onSelectSourceIndex(nextIdx)
        } else {
            failoverStatusMessage = null
        }
    }

    // Auto-failover por timeout caso a fonte trave carregando sem nunca iniciar
    LaunchedEffect(
        activeChannel.id,
        activeStreamIndex,
        sourceUrl,
        playbackRetryNonce,
        hasPlayedCurrentSource,
        playerError,
        activeStreams.size,
        openingChannelId,
        isSelectedTab,
        castState.isCasting,
        castState.isConnecting,
    ) {
        if (
            !isSelectedTab ||
            sourceUrl.isBlank() ||
            hasPlayedCurrentSource ||
            playerError != null ||
            activeStreams.size <= 1 ||
            openingChannelId != null ||
            castState.isCasting ||
            castState.isConnecting
        ) {
            return@LaunchedEffect
        }
        delay(12_000L)
        if (hasPlayedCurrentSource || isPlaying || playerError != null) {
            return@LaunchedEffect
        }
        val updatedFailed = failedSourceIndices + activeStreamIndex
        val nextIdx = nextUntriedSourceIndex(updatedFailed)
        failedSourceIndices = updatedFailed
        if (nextIdx != null) {
            val currentLabel = formatBestCineTvSourceLabel(activeStreams.getOrNull(activeStreamIndex), activeStreamIndex)
            val nextLabel = formatBestCineTvSourceLabel(activeStreams.getOrNull(nextIdx), nextIdx)
            failoverStatusMessage = "$currentLabel sem resposta — alternando para $nextLabel..."
            onSelectSourceIndex(nextIdx)
        } else {
            failoverStatusMessage = null
            playerError = "Nenhuma fonte respondeu no tempo limite."
        }
    }

    // Oculta o aviso de alternância assim que a nova fonte estabiliza em reprodução
    LaunchedEffect(failoverStatusMessage, isPlaying) {
        if (failoverStatusMessage != null && isPlaying) {
            delay(2600L)
            failoverStatusMessage = null
        }
    }

    // Zera contagem de reconexões por EOF após 20s contínuos de reprodução estável
    LaunchedEffect(activeChannel.id, sourceUrl, playbackRetryNonce, isPlaying, isEnded) {
        if (isPlaying && !isEnded && eofReconnectAttempts > 0) {
            delay(20_000L)
            if (isPlaying && !isEnded) {
                eofReconnectAttempts = 0
            }
        }
    }

    // TV ao vivo não tem "fim": se a fonte encerrar a conexão (EOF / isEnded),
    // reconecta automaticamente com backoff progressivo e faz failover após quedas repetidas.
    LaunchedEffect(
        activeChannel.id,
        activeStreamIndex,
        sourceUrl,
        playbackRetryNonce,
        isEnded,
        playerError,
        activeStreams.size,
        openingChannelId,
        isSelectedTab,
        castState.isCasting,
        castState.isConnecting,
    ) {
        if (
            !isSelectedTab ||
            sourceUrl.isBlank() ||
            !isEnded ||
            playerError != null ||
            openingChannelId != null ||
            castState.isCasting ||
            castState.isConnecting
        ) {
            return@LaunchedEffect
        }
        val nextAttempt = eofReconnectAttempts + 1
        val maxSameSourceAttempts = 3
        if (nextAttempt <= maxSameSourceAttempts) {
            val backoffMs = when (nextAttempt) {
                1 -> 600L
                2 -> 1_800L
                else -> 3_500L
            }
            failoverStatusMessage = "Conexão da fonte encerrou — reconectando..."
            delay(backoffMs)
            if (!isEnded || playerError != null || !isSelectedTab) {
                return@LaunchedEffect
            }
            eofReconnectAttempts = nextAttempt
            playbackRetryNonce += 1
        } else {
            val updatedFailed = failedSourceIndices + activeStreamIndex
            val nextIdx = nextUntriedSourceIndex(updatedFailed)
            failedSourceIndices = updatedFailed
            if (nextIdx != null) {
                val currentLabel = formatBestCineTvSourceLabel(activeStreams.getOrNull(activeStreamIndex), activeStreamIndex)
                val nextLabel = formatBestCineTvSourceLabel(activeStreams.getOrNull(nextIdx), nextIdx)
                failoverStatusMessage = "$currentLabel caiu repetidamente — alternando para $nextLabel..."
                onSelectSourceIndex(nextIdx)
            } else {
                failoverStatusMessage = "Reconectando canal..."
                delay(5_000L)
                if (!isEnded || playerError != null || !isSelectedTab) {
                    return@LaunchedEffect
                }
                eofReconnectAttempts = 1
                playbackRetryNonce += 1
            }
        }
    }

    if (isSelectedTab && sourceUrl.isNotBlank()) {
        ManagePlayerPictureInPicture(
            isPlaying = isPlaying,
            videoSize = videoSize,
        )
    }

    LaunchedEffect(
        controller,
        isSelectedTab,
        activeChannel.id,
        activeChannel.name,
        activeChannel.epgFirstLine,
        activeChannel.group,
        activeChannel.logoUrl,
    ) {
        val activeController = controller ?: return@LaunchedEffect
        if (!isSelectedTab) return@LaunchedEffect
        activeController.updateNowPlayingMetadata(
            PlayerNowPlayingInfo(
                title = activeChannel.name,
                subtitle = activeChannel.epgFirstLine.ifBlank { activeChannel.group },
                artworkUrl = activeChannel.logoUrl,
            ),
        )
    }

    DisposableEffect(controller) {
        val activeController = controller
        onDispose {
            activeController?.clearNowPlayingInfo()
        }
    }

    // Ao entrar/sair da tela cheia ou pausar, garante os controles visíveis imediatamente
    LaunchedEffect(isFullscreen) {
        playerControlsVisible = true
        controlsActivityTick += 1
    }

    LaunchedEffect(isPlaying, isLoading) {
        if (!isPlaying || isLoading) {
            playerControlsVisible = true
        }
    }

    // Auto-hide sincronizado com Kotlin para que qualquer movimento do mouse reexiba sempre
    LaunchedEffect(
        playerControlsVisible,
        controlsActivityTick,
        isPlaying,
        isLoading,
    ) {
        if (!playerControlsVisible || !isPlaying || isLoading) {
            return@LaunchedEffect
        }
        delay(4500L)
        playerControlsVisible = false
    }

    val resizeModeLabel = when (resizeMode) {
        PlayerResizeMode.Fit -> "Fit"
        PlayerResizeMode.Fill -> "Fill"
        PlayerResizeMode.Zoom -> "Zoom"
        PlayerResizeMode.Stretch -> "Stretch"
    }
    val speedLabel = if (playbackSpeed == 1f) "1x" else "${playbackSpeed}x"
    val isSwitchingChannel = openingChannelId != null
    val tuningMessage = if (isSwitchingChannel) {
        if (!openingChannelName.isNullOrBlank()) "Sintonizando $openingChannelName..." else "Sintonizando canal..."
    } else {
        null
    }
    val playerControlsState = PlayerControlsState(
        title = if (isSwitchingChannel && !openingChannelName.isNullOrBlank()) openingChannelName else activeChannel.name,
        episodeText = activeChannel.group,
        streamTitle = tuningMessage
            ?: activeEpgDetails?.nowLine
            ?: activeChannel.epgSummary.lineSequence().map(String::trim).firstOrNull { it.isNotEmpty() }.orEmpty(),
        providerName = BestCineBranding.APP_NAME,
        pauseOverlayEnabled = false,
        resizeModeLabel = resizeModeLabel,
        playbackSpeedLabel = speedLabel,
        holdToSpeedEnabled = false,
        playLabel = "Play",
        pauseLabel = "Pause",
        closeLabel = if (isFullscreen) "Sair da tela cheia" else "Fechar player",
        pipLabel = "Picture-in-Picture",
        pipPlaceholderTitle = "Reproduzindo em janela flutuante",
        pipRestoreLabel = "Restaurar",
        pipWindowTitle = "${activeChannel.name} • ${BestCineBranding.APP_NAME}",
        themeAccentColor = "#1E6BFF",
        themeAccentStrongColor = "#4299FF",
        themeSelectedRingColor = "rgba(30, 107, 255, .38)",
        isPlaying = isPlaying && !isSwitchingChannel,
        isLoading = isLoading || isSwitchingChannel || (!hasPlayedCurrentSource && playerError == null),
        controlsVisible = playerControlsVisible || isSwitchingChannel,
        durationMs = 0L,
        positionMs = 0L,
        bufferedPositionMs = 0L,
        showSources = false,
        showEpisodes = false,
        showExternalPlayer = false,
        showCast = sourceUrl.isNotBlank(),
        castActive = castState.isCasting,
        castLabel = "Transmitir para TV",
        showSubmitIntro = false,
        showVideoSettings = false,
        party = tvPartyControlsState,
    )

    val rowSpacing by animateDpAsState(
        targetValue = if (isFullscreen) 0.dp else 14.dp,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "tv_split_row_spacing",
    )

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
    ) {
        val workspaceWidth = maxWidth
        val workspaceHeight = maxHeight
        val dockTvPartyPanel = isFullscreen && !isInPip && workspaceWidth > workspaceHeight
        val tvPartyPanelWidth = if (dockTvPartyPanel) {
            (workspaceWidth * 0.38f).coerceIn(280.dp, 360.dp).coerceAtMost(workspaceWidth * 0.45f)
        } else {
            380.dp
        }
        val animatedTvPartyInset by animateDpAsState(
            targetValue = if (isFullscreen && showTvPartyPanel && dockTvPartyPanel) tvPartyPanelWidth else 0.dp,
            animationSpec = tween(if (showTvPartyPanel) 250 else 200),
            label = "tvPartyInset",
        )
        val tvStartBlockedError = when {
            !partyAvailable -> PartyError.Unavailable
            !partyAccountState.isConnected -> PartyError.SignInRequired
            !partyCanCreate -> PartyError.ApoiadorRequired
            else -> null
        }
        val framePaddingTarget = if (isDesktop) 8.dp else 4.dp
        val desiredPreviewHeight = (workspaceHeight * 0.57f).coerceIn(220.dp, 540.dp)
        val idealRightPaneWidth = ((desiredPreviewHeight - framePaddingTarget * 2).coerceAtLeast(180.dp) * 16f / 9f) +
            framePaddingTarget * 2
        val minChannelListWidth = (workspaceWidth * 0.34f).coerceIn(290.dp, 360.dp)
        val maxChannelListWidth = (workspaceWidth * 0.58f).coerceIn(420.dp, 700.dp)
        val channelListWidth = (workspaceWidth - rowSpacing - idealRightPaneWidth)
            .coerceIn(minChannelListWidth, maxChannelListWidth)
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(rowSpacing),
        ) {
            // ============================================================
            // LISTA VERTICAL DOS CANAIS DO GRUPO (ZAPPING COM 1 CLIQUE)
            // Recolhe suavemente quando o painel lateral de Watch Party está aberto fora da tela cheia
            // ============================================================
            AnimatedVisibility(
                visible = !isFullscreen && !isCompactMobile && !showTvPartyPanel,
                enter = fadeIn(tween(200)) + expandHorizontally(tween(220, easing = FastOutSlowInEasing)),
                exit = fadeOut(tween(140)) + shrinkHorizontally(tween(220, easing = FastOutSlowInEasing)),
            ) {
                BestCineTvSplitChannelList(
                    width = channelListWidth,
                    selectedCategory = selectedCategory,
                    channels = channels,
                    activeChannelId = activeChannel.id,
                    openingChannelId = openingChannelId,
                    favoriteChannelIds = favoriteChannelIds,
                    epgBrtMinute = epgBrtMinute,
                    onSelectChannel = onSelectChannel,
                    onToggleFavoriteChannel = onToggleFavoriteChannel,
                )
            }

        // ============================================================
        // PLAYER EMBUTIDO (EXPANDE SUAVEMENTE IN-PLACE) + EPG COMPLETO
        // ============================================================
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
        ) {
            val imeBottomPx = WindowInsets.ime.getBottom(LocalDensity.current)
            val isPortraitChatKeyboardOpen =
                isCompactMobile && !isFullscreen && showTvPartyPanel && showTvPartyChat && imeBottomPx > 0
            val (previewWidth, previewHeight) = if (isCompactMobile) {
                if (isPortraitChatKeyboardOpen) {
                    maxWidth to 132.dp
                } else {
                    val aspectTarget = (maxWidth * 9f / 16f).coerceIn(180.dp, 230.dp)
                    val maxAllowedForEpg = ((maxHeight - bottomOverlayPadding) * 0.38f).coerceAtLeast(168.dp)
                    maxWidth to minOf(aspectTarget, maxAllowedForEpg)
                }
            } else {
                val maxAllowedHeight = (maxHeight * 0.57f).coerceIn(220.dp, 540.dp)
                val maxInnerWidth = (maxWidth - framePaddingTarget * 2).coerceAtLeast(160.dp)
                val maxInnerHeight = (maxAllowedHeight - framePaddingTarget * 2).coerceAtLeast(140.dp)
                val heightForFullWidth = maxInnerWidth * 9f / 16f
                val (innerW, innerH) = if (heightForFullWidth <= maxInnerHeight) {
                    maxInnerWidth to heightForFullWidth
                } else {
                    (maxInnerHeight * 16f / 9f) to maxInnerHeight
                }
                (innerW + framePaddingTarget * 2) to (innerH + framePaddingTarget * 2)
            }
            val animatedPlayerWidth by animateDpAsState(
                targetValue = if (isFullscreen) maxWidth else previewWidth,
                animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                label = "tv_player_width",
            )
            val animatedPlayerHeight by animateDpAsState(
                targetValue = if (isFullscreen) maxHeight else previewHeight,
                animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                label = "tv_player_height",
            )
            // No Desktop (HWND/SwingPanel retangular), usa moldura slim de 10dp com respiro
            // simétrico de 8dp + linha interna de 1dp, mantendo o retângulo 100% encaixado sem
            // jamais colidir com a quina curva. No Android/iOS aplica clip concêntrico real.
            val animatedCornerRadius by animateDpAsState(
                targetValue = if (isFullscreen) 0.dp else if (isDesktop) 10.dp else 14.dp,
                animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                label = "tv_player_corner_radius",
            )
            val animatedInnerCornerRadius by animateDpAsState(
                targetValue = if (isFullscreen || isDesktop) 0.dp else 10.dp,
                animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                label = "tv_player_inner_corner_radius",
            )
            val animatedFramePadding by animateDpAsState(
                targetValue = if (isFullscreen) 0.dp else framePaddingTarget,
                animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                label = "tv_player_frame_padding",
            )
            val animatedSpacing by animateDpAsState(
                targetValue = if (isFullscreen) 0.dp else 8.dp,
                animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                label = "tv_player_column_spacing",
            )
            // A moldura de preview agora preserva proporção interna 16:9 exata;
            // respeita sempre o modo escolhido (Fit por padrão, sem distorcer/cortar).
            val effectiveResizeMode = resizeMode

            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(animatedSpacing),
            ) {
                // Moldura moderna com encaixe limpo ao redor do player (sem quina invadindo a curva)
                Surface(
                    shape = RoundedCornerShape(animatedCornerRadius),
                    color = if (isFullscreen) Color.Black else Color(0xFF0A101D),
                    border = if (isFullscreen) {
                        null
                    } else {
                        BorderStroke(1.dp, Color(0xFF22314A).copy(alpha = 0.85f))
                    },
                    modifier = Modifier
                        .width(animatedPlayerWidth)
                        .height(animatedPlayerHeight),
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(end = animatedTvPartyInset)
                            .padding(animatedFramePadding)
                            .then(
                                if (!isFullscreen && !isDesktop) {
                                    Modifier.clip(RoundedCornerShape(animatedInnerCornerRadius))
                                } else {
                                    Modifier
                                },
                            )
                            .background(Color.Black)
                            .then(
                                if (!isFullscreen && isDesktop) {
                                    Modifier.border(1.dp, Color.White.copy(alpha = 0.08f))
                                } else {
                                    Modifier
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isCastingNow) {
                            val currentSourceLabel = remember(currentStream, activeStreamIndex) {
                                formatBestCineTvSourceLabel(currentStream, activeStreamIndex)
                            }
                            val isSelectedDifferentFromCast = sourceUrl.isNotBlank() &&
                                !castState.activeMedia?.url.equals(sourceUrl, ignoreCase = false)
                            BestCineCastPlayerLockOverlay(
                                castState = castState,
                                fallbackTitle = activeChannel.name,
                                compact = !isFullscreen,
                                pendingSwitchLabel = if (isSelectedDifferentFromCast) {
                                    "${activeChannel.name} · $currentSourceLabel"
                                } else {
                                    null
                                },
                                onConfirmSwitch = if (isSelectedDifferentFromCast) {
                                    { castLiveStreamAt(activeStreamIndex) }
                                } else {
                                    null
                                },
                                onOpenControls = { showCastDialog = true },
                                onBack = if (isFullscreen) onExitFullscreen else null,
                            )
                        } else if (isSelectedTab && sourceUrl.isNotBlank()) {
                            BestCineTvPlayerSurfaceHost(
                                surfaceKey = "${activeChannel.id}|$sourceUrl|$playbackRetryNonce",
                                sourceUrl = sourceUrl,
                                sourceHeaders = requestHeaders,
                                sourceResponseHeaders = responseHeaders,
                                streamType = currentStream.streamType?.takeIf { it.isNotBlank() } ?: "live",
                                resizeMode = if (animatedTvPartyInset > 0.dp) PlayerResizeMode.Fit else effectiveResizeMode,
                                baseControlsState = playerControlsState,
                                snapshotState = snapshotState,
                                onPlayerControlsEvent = { type, value ->
                                    when (type) {
                                        "cursorActivity",
                                        "keepChromeVisible" -> {
                                            playerControlsVisible = true
                                            controlsActivityTick += 1
                                            true
                                        }
                                        "hideChrome" -> {
                                            // Aceita sempre o hideChrome do WebView2 para manter
                                            // Kotlin e controls.js 100% sincronizados (evita overlay travado oculto).
                                            playerControlsVisible = false
                                            true
                                        }
                                        "setPlaybackState",
                                        "setPlaybackStateQuiet" -> {
                                            val c = controller
                                            if (c != null) {
                                                if (value >= 0.5) c.play() else c.pause()
                                            }
                                            if (type == "setPlaybackState") {
                                                playerControlsVisible = true
                                                controlsActivityTick += 1
                                            }
                                            true
                                        }
                                        "toggleFullscreen" -> {
                                            onToggleFullscreen()
                                            playerControlsVisible = true
                                            controlsActivityTick += 1
                                            true
                                        }
                                        "setPlaybackSpeed" -> {
                                            val speed = value.toFloat().coerceIn(0.5f, 2f)
                                            playbackSpeed = speed
                                            controller?.setPlaybackSpeed(speed)
                                            playerControlsVisible = true
                                            controlsActivityTick += 1
                                            true
                                        }
                                        else -> handleLiveTvPartyControlsEvent(
                                            type = type,
                                            value = value,
                                            onTogglePanel = openTvPartyUi,
                                            onStart = { startTvParty(false) },
                                            onCopyInvite = { tvCopyPartyInvite() },
                                            onWatchWithParty = watchWithTvPartyChannel,
                                            onSwitchParty = switchTvPartyToCurrentChannel,
                                            onLeave = {
                                                showTvPartyPanel = false
                                                PartyRepository.leave()
                                            },
                                            onEnd = {
                                                showTvPartyPanel = false
                                                PartyRepository.end()
                                            },
                                            onChatVisibleChange = { tvPartyChatVisibleDesktop = it },
                                        )
                                    }
                                },
                                onPlayerControlsAction = { action ->
                                    when (action) {
                                        PlayerControlsAction.ToggleChrome -> {
                                            if (PartyChat.isComposerFocused) {
                                                PartyChat.dismissKeyboard()
                                                true
                                            } else {
                                                playerControlsVisible = !playerControlsVisible
                                                if (playerControlsVisible) {
                                                    controlsActivityTick += 1
                                                }
                                                true
                                            }
                                        }
                                        PlayerControlsAction.Back -> {
                                            if (isFullscreen) {
                                                onExitFullscreen()
                                            } else {
                                                onClosePlayer()
                                            }
                                            true
                                        }
                                        PlayerControlsAction.TogglePlayback,
                                        PlayerControlsAction.KeyboardTogglePlayback -> {
                                            if (action == PlayerControlsAction.KeyboardTogglePlayback && PartyChat.isComposerFocused) {
                                                false
                                            } else {
                                                val c = controller
                                                if (c != null) {
                                                    if (isPlaying) c.pause() else c.play()
                                                }
                                                playerControlsVisible = true
                                                controlsActivityTick += 1
                                                true
                                            }
                                        }
                                        PlayerControlsAction.ResizeMode -> {
                                            resizeMode = when (resizeMode) {
                                                PlayerResizeMode.Fit -> PlayerResizeMode.Fill
                                                PlayerResizeMode.Fill -> PlayerResizeMode.Zoom
                                                PlayerResizeMode.Zoom -> PlayerResizeMode.Stretch
                                                PlayerResizeMode.Stretch -> PlayerResizeMode.Fit
                                            }
                                            playerControlsVisible = true
                                            controlsActivityTick += 1
                                            true
                                        }
                                        PlayerControlsAction.Cast -> {
                                            showCastDialog = true
                                            playerControlsVisible = true
                                            controlsActivityTick += 1
                                            true
                                        }
                                        PlayerControlsAction.PictureInPicture -> {
                                            togglePlayerPictureInPicture()
                                            true
                                        }
                                        PlayerControlsAction.KeyboardVolumeUp -> {
                                            controller?.adjustVolumeBy(0.1f)
                                            playerControlsVisible = true
                                            controlsActivityTick += 1
                                            true
                                        }
                                        PlayerControlsAction.KeyboardVolumeDown -> {
                                            controller?.adjustVolumeBy(-0.1f)
                                            playerControlsVisible = true
                                            controlsActivityTick += 1
                                            true
                                        }
                                        else -> {
                                            playerControlsVisible = true
                                            controlsActivityTick += 1
                                            false
                                        }
                                    }
                                },
                                onControllerReady = { readyController ->
                                    controller = readyController
                                    if (isMuted) {
                                        readyController.setMuted(true)
                                    }
                                },
                                onSnapshot = { snap ->
                                    snapshotState.value = snap
                                    if (isPlaying != snap.isPlaying) isPlaying = snap.isPlaying
                                    if (isLoading != snap.isLoading) isLoading = snap.isLoading
                                    if (isEnded != snap.isEnded) isEnded = snap.isEnded
                                    if (videoSize.width != snap.videoWidth || videoSize.height != snap.videoHeight) {
                                        videoSize = IntSize(snap.videoWidth, snap.videoHeight)
                                    }
                                    if (snap.isPlaying) {
                                        if (playerError != null) playerError = null
                                        if (!hasPlayedCurrentSource) hasPlayedCurrentSource = true
                                        if (activeStreamIndex in failedSourceIndices) {
                                            failedSourceIndices = failedSourceIndices - activeStreamIndex
                                        }
                                    }
                                },
                                onError = { err -> playerError = err },
                            )
                        if (playerError != null && hasUntriedFallbackSources && openingChannelId == null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color(0xD9080C16))
                                    .padding(horizontal = 20.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    NuvioLoadingIndicator(
                                        size = 30.dp,
                                        color = BestCineBranding.PrimaryBlueBright,
                                    )
                                    Text(
                                        text = "Alternando para outra fonte...",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = Color.White,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        } else if (playerError != null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color(0xE6080C16))
                                    .padding(horizontal = 20.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.LiveTv,
                                        contentDescription = null,
                                        tint = BestCineBranding.PrimaryBlueBright,
                                        modifier = Modifier.size(30.dp),
                                    )
                                    Text(
                                        text = "Canal em manutenção ou indisponível",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = Color.White,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = if (activeStreams.size > 1) {
                                            "Todas as fontes disponíveis foram testadas. Tente novamente ou escolha outro canal."
                                        } else {
                                            "Tente outra alternativa ou volte novamente mais tarde."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = tokens.colors.textMuted,
                                        textAlign = TextAlign.Center,
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Button(
                                            onClick = retryActiveChannelPlayback,
                                            shape = RoundedCornerShape(10.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = BestCineBranding.PrimaryBlue,
                                                contentColor = Color.White,
                                            ),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Refresh,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Tentar novamente")
                                        }
                                        if (isFullscreen) {
                                            Button(
                                                onClick = onExitFullscreen,
                                                shape = RoundedCornerShape(10.dp),
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = Color.White.copy(alpha = 0.14f),
                                                    contentColor = Color.White,
                                                ),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.FullscreenExit,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Sair da tela cheia")
                                            }
                                        }
                                    }
                                }
                            }
                        } else if (!isDesktop && isFullscreen && !isInPip) {
                            BestCineTvMobileFullscreenOverlay(
                                channelName = activeChannel.name,
                                programTitle = activeEpgDetails?.nowWindow?.title
                                    ?: activeChannel.epgWindow?.title
                                    ?: activeChannel.group,
                                isPlaying = isPlaying,
                                isLoading = isLoading,
                                isMuted = isMuted,
                                isFavorite = activeChannel.id in favoriteChannelIds,
                                isCasting = castState.isCasting,
                                partyAvailable = partyAvailable,
                                partyActive = partyState.party != null,
                                controlsVisible = playerControlsVisible,
                                resizeModeLabel = resizeModeLabel,
                                activeStreams = activeStreams,
                                activeStreamIndex = activeStreamIndex,
                                openingChannelId = openingChannelId,
                                onToggleControls = {
                                    if (PartyChat.isComposerFocused) {
                                        PartyChat.dismissKeyboard()
                                    } else {
                                        playerControlsVisible = !playerControlsVisible
                                        if (playerControlsVisible) {
                                            controlsActivityTick += 1
                                        }
                                    }
                                },
                                onUserActivity = {
                                    playerControlsVisible = true
                                    controlsActivityTick += 1
                                },
                                onTogglePlayPause = {
                                    val c = controller
                                    if (c != null) {
                                        if (isPlaying) c.pause() else c.play()
                                    }
                                    playerControlsVisible = true
                                    controlsActivityTick += 1
                                },
                                onPreviousChannel = {
                                    playerControlsVisible = true
                                    controlsActivityTick += 1
                                    onPreviousChannel()
                                },
                                onNextChannel = {
                                    playerControlsVisible = true
                                    controlsActivityTick += 1
                                    onNextChannel()
                                },
                                onToggleMute = {
                                    val nextMuted = !isMuted
                                    isMuted = nextMuted
                                    controller?.setMuted(nextMuted)
                                    playerControlsVisible = true
                                    controlsActivityTick += 1
                                },
                                onToggleFavorite = {
                                    onToggleFavoriteChannel(activeChannel.id)
                                    playerControlsVisible = true
                                    controlsActivityTick += 1
                                },
                                onCycleResizeMode = {
                                    resizeMode = when (resizeMode) {
                                        PlayerResizeMode.Fit -> PlayerResizeMode.Fill
                                        PlayerResizeMode.Fill -> PlayerResizeMode.Zoom
                                        PlayerResizeMode.Zoom -> PlayerResizeMode.Stretch
                                        PlayerResizeMode.Stretch -> PlayerResizeMode.Fit
                                    }
                                    playerControlsVisible = true
                                    controlsActivityTick += 1
                                },
                                onSelectSourceIndex = { idx ->
                                    selectSourceManually(idx)
                                    playerControlsVisible = true
                                    controlsActivityTick += 1
                                },
                                onTogglePip = {
                                    togglePlayerPictureInPicture()
                                },
                                onCastClick = {
                                    showCastDialog = true
                                    playerControlsVisible = true
                                    controlsActivityTick += 1
                                },
                                onPartyClick = if (partyAvailable) {
                                    { openTvPartyUi() }
                                } else {
                                    null
                                },
                                onExitFullscreen = onExitFullscreen,
                            )
                        }
                        val showInPlayerLoadingOverlay = !isDesktop &&
                            !isCastingNow &&
                            !isInPip &&
                            playerError == null &&
                            (isSwitchingChannel || (!isPlaying && (isLoading || !hasPlayedCurrentSource))) &&
                            !(isFullscreen && playerControlsVisible && !isSwitchingChannel)

                        androidx.compose.animation.AnimatedVisibility(
                            visible = showInPlayerLoadingOverlay,
                            enter = fadeIn(tween(150)),
                            exit = fadeOut(tween(180)),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(if (isSwitchingChannel) Color(0x99060A13) else Color(0x66060A13)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.padding(horizontal = 20.dp),
                                ) {
                                    NuvioLoadingIndicator(
                                        size = 34.dp,
                                        color = BestCineBranding.PrimaryBlueBright,
                                    )
                                    Text(
                                        text = tuningMessage ?: "Carregando ${activeChannel.name}...",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = Color.White,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }

                        androidx.compose.animation.AnimatedVisibility(
                            visible = failoverStatusMessage != null && playerError == null && !isInPip,
                            enter = fadeIn(tween(180)),
                            exit = fadeOut(tween(220)),
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = if (isFullscreen) 18.dp else 10.dp, start = 16.dp, end = 16.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = Color(0xCC0B1220),
                                border = BorderStroke(1.dp, BestCineBranding.PrimaryBlueBright.copy(alpha = 0.45f)),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (!isPlaying) {
                                        NuvioLoadingIndicator(
                                            size = 14.dp,
                                            color = BestCineBranding.PrimaryBlueBright,
                                        )
                                    }
                                    Text(
                                        text = failoverStatusMessage.orEmpty(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    } else {
                        Text(
                            text = "Player pausado em segundo plano",
                            style = MaterialTheme.typography.bodyMedium,
                            color = tokens.colors.textMuted,
                        )
                    }
                    }
                    if (isFullscreen) {
                        PartyPanel(
                            visible = showTvPartyPanel && !isInPip,
                            width = tvPartyPanelWidth,
                            modal = !dockTvPartyPanel,
                            state = partyState,
                            showChat = showTvPartyChat,
                            onShowChatChange = { showTvPartyChat = it },
                            playerMedia = currentTvPartyMedia,
                            isSupported = partyAvailable,
                            canStart = tvStartBlockedError == null,
                            startBlockedError = tvStartBlockedError,
                            onStart = startTvParty,
                            onSwitchParty = switchTvPartyToCurrentChannel,
                            onWatchWithParty = watchWithTvPartyChannel,
                            onLeave = {
                                showTvPartyPanel = false
                                PartyRepository.leave()
                            },
                            onEnd = {
                                showTvPartyPanel = false
                                PartyRepository.end()
                            },
                            onRemove = { member -> PartyRepository.removeMember(member.id) },
                            onHostOnlyChange = { enabled -> PartyRepository.setHostOnly(enabled) },
                            canShareStream = false,
                            onSharingChange = { PartyRepository.setSharing(false) },
                            behindMs = null,
                            onCatchUp = {},
                            onDismiss = { showTvPartyPanel = false },
                        )
                    }
                    }
                }

                AnimatedVisibility(
                    visible = !isFullscreen,
                    enter = fadeIn(tween(200)) + expandVertically(tween(220, easing = FastOutSlowInEasing)),
                    exit = fadeOut(tween(140)) + shrinkVertically(tween(220, easing = FastOutSlowInEasing)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        // Barra compacta de controles + fontes (recolhe enquanto o teclado do chat está aberto no celular em pé)
                        AnimatedVisibility(
                            visible = !isPortraitChatKeyboardOpen,
                            enter = fadeIn(tween(150)) + expandVertically(tween(180)),
                            exit = fadeOut(tween(100)) + shrinkVertically(tween(150)),
                        ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0xFF0D1422),
                            border = BorderStroke(1.dp, Color(0xFF22314A).copy(alpha = 0.72f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(
                                    horizontal = if (isCompactMobile) 10.dp else 12.dp,
                                    vertical = if (isCompactMobile) 8.dp else 7.dp,
                                ),
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                if (isCompactMobile) {
                                    // Layout Mobile Compacto: Linha 1 = Nome do Canal + AO VIVO + Fechar (X)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = activeChannel.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = tokens.colors.textPrimary,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(BestCineBranding.PrimaryBlue.copy(alpha = 0.22f))
                                                .padding(horizontal = 6.dp, vertical = 2.dp),
                                        ) {
                                            Text(
                                                text = "AO VIVO",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = BestCineBranding.PrimaryBlueBright,
                                                maxLines = 1,
                                                softWrap = false,
                                            )
                                        }
                                        IconButton(
                                            onClick = onClosePlayer,
                                            modifier = Modifier.size(28.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = "Fechar player",
                                                tint = tokens.colors.textMuted,
                                                modifier = Modifier.size(17.dp),
                                            )
                                        }
                                    }
                                    // Linha 2 Mobile = Botões compactos bem espaçados (Tela cheia sem quebrar linha!)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(0.dp),
                                        ) {
                                            IconButton(
                                                onClick = onPreviousChannel,
                                                enabled = openingChannelId == null,
                                                modifier = Modifier.size(32.dp),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.SkipPrevious,
                                                    contentDescription = "Canal anterior",
                                                    tint = tokens.colors.textPrimary,
                                                    modifier = Modifier.size(19.dp),
                                                )
                                            }
                                            IconButton(
                                                onClick = {
                                                    val c = controller ?: return@IconButton
                                                    if (isPlaying) c.pause() else c.play()
                                                },
                                                modifier = Modifier.size(29.dp),
                                            ) {
                                                Icon(
                                                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                                    contentDescription = if (isPlaying) "Pausar" else "Reproduzir",
                                                    tint = BestCineBranding.PrimaryBlueBright,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                            IconButton(
                                                onClick = onNextChannel,
                                                enabled = openingChannelId == null,
                                                modifier = Modifier.size(29.dp),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.SkipNext,
                                                    contentDescription = "Próximo canal",
                                                    tint = tokens.colors.textPrimary,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                            IconButton(
                                                onClick = {
                                                    isMuted = !isMuted
                                                    controller?.setMuted(isMuted)
                                                },
                                                modifier = Modifier.size(29.dp),
                                            ) {
                                                Icon(
                                                    imageVector = if (isMuted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                                                    contentDescription = if (isMuted) "Ativar som" else "Silenciar",
                                                    tint = tokens.colors.textPrimary,
                                                    modifier = Modifier.size(17.dp),
                                                )
                                            }
                                        }

                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(1.dp),
                                        ) {
                                            val activeIsFavorite = activeChannel.id in favoriteChannelIds
                                            IconButton(
                                                onClick = { onToggleFavoriteChannel(activeChannel.id) },
                                                modifier = Modifier.size(29.dp),
                                            ) {
                                                Icon(
                                                    imageVector = if (activeIsFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                                    contentDescription = if (activeIsFavorite) "Remover favorito" else "Favoritar canal",
                                                    tint = if (activeIsFavorite) Color(0xFFFFCA28) else tokens.colors.textPrimary,
                                                    modifier = Modifier.size(17.dp),
                                                )
                                            }
                                            if (partyAvailable) {
                                                IconButton(
                                                    onClick = openTvPartyUi,
                                                    modifier = Modifier.size(29.dp),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Groups,
                                                        contentDescription = "Sessão em grupo",
                                                        tint = if (partyState.party != null) BestCineBranding.PrimaryBlueBright else tokens.colors.textPrimary,
                                                        modifier = Modifier.size(17.dp),
                                                    )
                                                }
                                            }
                                            IconButton(
                                                onClick = { showCastDialog = true },
                                                modifier = Modifier.size(29.dp),
                                            ) {
                                                Icon(
                                                    imageVector = if (castState.isCasting) Icons.Rounded.CastConnected else Icons.Rounded.Cast,
                                                    contentDescription = "Transmitir para TV",
                                                    tint = if (castState.isCasting) BestCineBranding.PrimaryBlueBright else tokens.colors.textPrimary,
                                                    modifier = Modifier.size(17.dp),
                                                )
                                            }
                                            IconButton(
                                                onClick = { togglePlayerPictureInPicture() },
                                                modifier = Modifier.size(29.dp),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.PictureInPictureAlt,
                                                    contentDescription = "Picture-in-Picture",
                                                    tint = if (isInPip) BestCineBranding.PrimaryBlueBright else tokens.colors.textPrimary,
                                                    modifier = Modifier.size(17.dp),
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(2.dp))
                                            Button(
                                                onClick = onEnterFullscreen,
                                                shape = RoundedCornerShape(8.dp),
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                                modifier = Modifier.height(30.dp),
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = BestCineBranding.PrimaryBlue,
                                                    contentColor = Color.White,
                                                ),
                                            ) {
                                                Icon(Icons.Rounded.Fullscreen, contentDescription = null, modifier = Modifier.size(14.dp))
                                                Spacer(modifier = Modifier.width(3.dp))
                                                Text(
                                                    text = "Tela cheia",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    // Layout Desktop / Tablet (1 linha horizontal enxuta)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        IconButton(
                                            onClick = onPreviousChannel,
                                            enabled = openingChannelId == null,
                                            modifier = Modifier.size(34.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.SkipPrevious,
                                                contentDescription = "Canal anterior",
                                                tint = tokens.colors.textPrimary,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }

                                        IconButton(
                                            onClick = {
                                                val c = controller ?: return@IconButton
                                                if (isPlaying) c.pause() else c.play()
                                            },
                                            modifier = Modifier.size(34.dp),
                                        ) {
                                            Icon(
                                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                                contentDescription = if (isPlaying) "Pausar" else "Reproduzir",
                                                tint = BestCineBranding.PrimaryBlueBright,
                                                modifier = Modifier.size(22.dp),
                                            )
                                        }

                                        IconButton(
                                            onClick = onNextChannel,
                                            enabled = openingChannelId == null,
                                            modifier = Modifier.size(34.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.SkipNext,
                                                contentDescription = "Próximo canal",
                                                tint = tokens.colors.textPrimary,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }

                                        IconButton(
                                            onClick = {
                                                isMuted = !isMuted
                                                controller?.setMuted(isMuted)
                                            },
                                            modifier = Modifier.size(34.dp),
                                        ) {
                                            Icon(
                                                imageVector = if (isMuted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                                                contentDescription = if (isMuted) "Ativar som" else "Silenciar",
                                                tint = tokens.colors.textPrimary,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }

                                        Spacer(modifier = Modifier.width(6.dp))

                                        Row(
                                            modifier = Modifier.weight(1f),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Text(
                                                text = activeChannel.name,
                                                style = MaterialTheme.typography.titleMedium,
                                                color = tokens.colors.textPrimary,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false),
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(BestCineBranding.PrimaryBlue.copy(alpha = 0.22f))
                                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                            ) {
                                                Text(
                                                    text = "AO VIVO",
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = BestCineBranding.PrimaryBlueBright,
                                                )
                                            }
                                        }

                                        val activeIsFavoriteDesktop = activeChannel.id in favoriteChannelIds
                                        IconButton(
                                            onClick = { onToggleFavoriteChannel(activeChannel.id) },
                                            modifier = Modifier.size(34.dp),
                                        ) {
                                            Icon(
                                                imageVector = if (activeIsFavoriteDesktop) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                                contentDescription = if (activeIsFavoriteDesktop) "Remover favorito" else "Favoritar canal",
                                                tint = if (activeIsFavoriteDesktop) Color(0xFFFFCA28) else tokens.colors.textPrimary,
                                                modifier = Modifier.size(19.dp),
                                            )
                                        }

                                        if (partyAvailable) {
                                            IconButton(
                                                onClick = openTvPartyUi,
                                                modifier = Modifier.size(34.dp),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Groups,
                                                    contentDescription = "Sessão em grupo",
                                                    tint = if (partyState.party != null) BestCineBranding.PrimaryBlueBright else tokens.colors.textPrimary,
                                                    modifier = Modifier.size(20.dp),
                                                )
                                            }
                                        }

                                        IconButton(
                                            onClick = { showCastDialog = true },
                                            modifier = Modifier.size(34.dp),
                                        ) {
                                            Icon(
                                                imageVector = if (castState.isCasting) Icons.Rounded.CastConnected else Icons.Rounded.Cast,
                                                contentDescription = "Transmitir para TV",
                                                tint = if (castState.isCasting) BestCineBranding.PrimaryBlueBright else tokens.colors.textPrimary,
                                                modifier = Modifier.size(19.dp),
                                            )
                                        }

                                        IconButton(
                                            onClick = { togglePlayerPictureInPicture() },
                                            modifier = Modifier.size(34.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.PictureInPictureAlt,
                                                contentDescription = "Picture-in-Picture",
                                                tint = if (isInPip) BestCineBranding.PrimaryBlueBright else tokens.colors.textPrimary,
                                                modifier = Modifier.size(19.dp),
                                            )
                                        }

                                        Spacer(modifier = Modifier.width(2.dp))

                                        Button(
                                            onClick = onEnterFullscreen,
                                            shape = RoundedCornerShape(9.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                            modifier = Modifier.height(34.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = BestCineBranding.PrimaryBlue,
                                                contentColor = Color.White,
                                            ),
                                        ) {
                                            Icon(Icons.Rounded.Fullscreen, contentDescription = null, modifier = Modifier.size(17.dp))
                                            Spacer(modifier = Modifier.width(5.dp))
                                            Text("Tela cheia", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                        }

                                        IconButton(
                                            onClick = onClosePlayer,
                                            modifier = Modifier.size(34.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = "Fechar player",
                                                tint = tokens.colors.textMuted,
                                                modifier = Modifier.size(19.dp),
                                            )
                                        }
                                    }
                                }

                                if (playerError != null) {
                                    Text(
                                        text = if (activeStreams.size > 1) {
                                            "Canal em manutenção nesta fonte. Tente outra opção abaixo ou escolha outro canal."
                                        } else {
                                            "Canal em manutenção ou temporariamente indisponível. Tente outra alternativa."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = tokens.colors.danger,
                                    )
                                }

                                if (activeStreams.size > 1) {
                                    if (isCastingNow) {
                                        val targetTvName = castState.activeDevice?.friendlyName ?: "Smart TV"
                                        Text(
                                            text = "Toque em uma fonte abaixo para enviar direto para $targetTvName",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color(0xFF93C5FD).copy(alpha = 0.88f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    BestCineTvSourcesStrip(
                                        streams = activeStreams,
                                        activeIndex = activeStreamIndex,
                                        showPrefixLabel = true,
                                        isFullscreenOverlay = false,
                                        onSelectSource = { idx -> selectSourceManually(idx) },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }
                        }

                        // ============================================================
                        // PAINEL ABAIXO DO PLAYER: NO CELULAR EM PÉ, EXIBE SESSÃO EM GRUPO / CHAT
                        // ESTILO YOUTUBE/TWITCH (VÍDEO NO TOPO + CHAT EMBAIXO ACIMA DA BARRA INFERIOR)
                        // ============================================================
                        if (isCompactMobile && showTvPartyPanel && partyAvailable) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = tokens.colors.surfaceElevated,
                                border = BorderStroke(1.dp, Color(0xFF22314A).copy(alpha = 0.85f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .padding(bottom = if (isPortraitChatKeyboardOpen) 0.dp else bottomOverlayPadding),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(
                                            horizontal = 14.dp,
                                            vertical = if (isPortraitChatKeyboardOpen) 6.dp else 12.dp,
                                        ),
                                ) {
                                    AnimatedVisibility(
                                        visible = !isPortraitChatKeyboardOpen,
                                        enter = fadeIn(tween(150)) + expandVertically(tween(180)),
                                        exit = fadeOut(tween(100)) + shrinkVertically(tween(150)),
                                    ) {
                                        Column {
                                            PlayerPanelHeader(title = "Sessão em grupo") {
                                                PlayerDialogButton(
                                                    label = "Fechar",
                                                    onClick = { showTvPartyPanel = false },
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(10.dp))
                                        }
                                    }
                                    PartyInlinePanel(
                                        state = partyState,
                                        showChat = showTvPartyChat,
                                        onShowChatChange = { showTvPartyChat = it },
                                        hideTabs = isPortraitChatKeyboardOpen,
                                        playerMedia = currentTvPartyMedia,
                                        isSupported = partyAvailable,
                                        canStart = tvStartBlockedError == null,
                                        startBlockedError = tvStartBlockedError,
                                        onStart = startTvParty,
                                        onSwitchParty = switchTvPartyToCurrentChannel,
                                        onWatchWithParty = watchWithTvPartyChannel,
                                        onLeave = {
                                            showTvPartyPanel = false
                                            PartyRepository.leave()
                                        },
                                        onEnd = {
                                            showTvPartyPanel = false
                                            PartyRepository.end()
                                        },
                                        onRemove = { member -> PartyRepository.removeMember(member.id) },
                                        onHostOnlyChange = { enabled -> PartyRepository.setHostOnly(enabled) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(1f),
                                    )
                                }
                            }
                        } else {
                            BestCineTvEpgPanel(
                                channel = activeChannel,
                                epgDetails = activeEpgDetails,
                                epgBrtMinute = epgBrtMinute,
                                isLoading = isLoadingEpg,
                                bottomExtraPadding = 16.dp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .padding(bottom = bottomOverlayPadding),
                            )
                        }
                    }
                }
            }
        }

            // ============================================================
            // PAINEL LATERAL DIREITO DE ALTURA INTEIRA (WATCH PARTY / CHAT FORA DA TELA CHEIA)
            // ============================================================
            AnimatedVisibility(
                visible = !isFullscreen && !isCompactMobile && showTvPartyPanel && partyAvailable,
                enter = fadeIn(tween(200)) + expandHorizontally(tween(220, easing = FastOutSlowInEasing)),
                exit = fadeOut(tween(140)) + shrinkHorizontally(tween(220, easing = FastOutSlowInEasing)),
            ) {
                val sidePartyWidth = minOf(360.dp, (workspaceWidth * 0.34f).coerceAtLeast(310.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = tokens.colors.surfaceElevated,
                    border = BorderStroke(1.dp, Color(0xFF22314A).copy(alpha = 0.85f)),
                    modifier = Modifier
                        .width(sidePartyWidth)
                        .fillMaxHeight()
                        .padding(bottom = bottomOverlayPadding),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                    ) {
                        PlayerPanelHeader(title = "Sessão em grupo") {
                            PlayerDialogButton(
                                label = "Fechar",
                                onClick = { showTvPartyPanel = false },
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        PartyInlinePanel(
                            state = partyState,
                            showChat = showTvPartyChat,
                            onShowChatChange = { showTvPartyChat = it },
                            playerMedia = currentTvPartyMedia,
                            isSupported = partyAvailable,
                            canStart = tvStartBlockedError == null,
                            startBlockedError = tvStartBlockedError,
                            onStart = startTvParty,
                            onSwitchParty = switchTvPartyToCurrentChannel,
                            onWatchWithParty = watchWithTvPartyChannel,
                            onLeave = {
                                showTvPartyPanel = false
                                PartyRepository.leave()
                            },
                            onEnd = {
                                showTvPartyPanel = false
                                PartyRepository.end()
                            },
                            onRemove = { member -> PartyRepository.removeMember(member.id) },
                            onHostOnlyChange = { enabled -> PartyRepository.setHostOnly(enabled) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                        )
                    }
                }
            }
        }
    }

    BestCineCastDialog(
        visible = showCastDialog,
        media = sourceUrl.takeIf { it.isNotBlank() }?.let { url ->
            BestCineCastMedia(
                title = activeChannel.name,
                url = url,
                headers = requestHeaders,
                contentType = currentStream.streamType?.takeIf { it.isNotBlank() } ?: "application/vnd.apple.mpegurl",
                isLive = true,
            )
        },
        onPauseLocalPlayback = {
            BestCineTvRepository.rememberPreferredSourceForChannel(activeChannel, activeStreamIndex)
            controller?.pause()
        },
        onDismiss = { showCastDialog = false },
    )
}

@Composable
private fun BestCineTvPlayerSurfaceHost(
    surfaceKey: String,
    sourceUrl: String,
    sourceHeaders: Map<String, String>,
    sourceResponseHeaders: Map<String, String>,
    streamType: String,
    resizeMode: PlayerResizeMode,
    baseControlsState: PlayerControlsState,
    snapshotState: androidx.compose.runtime.State<PlayerPlaybackSnapshot>,
    onPlayerControlsEvent: (String, Double) -> Boolean,
    onPlayerControlsAction: (PlayerControlsAction) -> Boolean,
    onControllerReady: (PlayerEngineController) -> Unit,
    onSnapshot: (PlayerPlaybackSnapshot) -> Unit,
    onError: (String?) -> Unit,
) {
    // Isola as leituras de 250ms de positionMs/bufferedPositionMs aqui dentro para que
    // o layout inteiro da aba TV (lista de canais, sidebar e EPG) não recomponha 4x/segundo.
    val snap = snapshotState.value
    val controlsWithTiming = baseControlsState.copy(
        durationMs = snap.durationMs,
        positionMs = snap.positionMs,
        bufferedPositionMs = snap.bufferedPositionMs,
    )
    // Mantém o key completo por canal/fonte: no Desktop (PlayerEngine.desktop.kt) o
    // DisposableEffect(sourceUrl) faz dispose do controller/overlay WebView2 e o
    // LaunchedEffect(controller) captura a closure inicial de onSnapshot.
    key(surfaceKey) {
        PlatformPlayerSurface(
            sourceUrl = sourceUrl,
            sourceHeaders = sourceHeaders,
            sourceResponseHeaders = sourceResponseHeaders,
            streamType = streamType,
            modifier = Modifier.fillMaxSize(),
            playWhenReady = true,
            resizeMode = resizeMode,
            playerControlsState = controlsWithTiming,
            onPlayerControlsEvent = onPlayerControlsEvent,
            onPlayerControlsAction = onPlayerControlsAction,
            onControllerReady = onControllerReady,
            onSnapshot = onSnapshot,
            onError = onError,
        )
    }
}

@Composable
private fun BestCineTvSplitChannelList(
    width: Dp,
    selectedCategory: String,
    channels: List<BestCineTvChannel>,
    activeChannelId: String,
    openingChannelId: String?,
    favoriteChannelIds: Set<String>,
    epgBrtMinute: Int,
    onSelectChannel: (BestCineTvChannel) -> Unit,
    onToggleFavoriteChannel: (String) -> Unit,
) {
    val tokens = MaterialTheme.nuvio
    val listState = rememberLazyListState()
    LaunchedEffect(selectedCategory) {
        if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) {
            listState.scrollToItem(0)
        }
    }

    Column(
        modifier = Modifier
            .width(width)
            .fillMaxHeight()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF0D1422))
            .border(1.dp, Color(0xFF22314A).copy(alpha = 0.72f), RoundedCornerShape(14.dp))
            .padding(8.dp),
    ) {
        Text(
            text = "Canais do grupo (${channels.size})",
            style = MaterialTheme.typography.labelMedium,
            color = tokens.colors.textMuted,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
        )
        HorizontalDivider(color = Color.White.copy(alpha = 0.07f), modifier = Modifier.padding(vertical = 4.dp))
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(channels, key = { it.id }) { channel ->
                val isActive = channel.id == activeChannelId
                val isOpening = openingChannelId == channel.id
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (isActive) BestCineBranding.PrimaryBlue.copy(alpha = 0.24f) else Color.Transparent,
                        )
                        .border(
                            width = 1.dp,
                            color = if (isActive) BestCineBranding.PrimaryBlue else Color.Transparent,
                            shape = RoundedCornerShape(10.dp),
                        )
                        .clickable(enabled = openingChannelId == null) { onSelectChannel(channel) }
                        .padding(horizontal = 8.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF151E32)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (!channel.logoUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = channel.logoUrl,
                                contentDescription = channel.name,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(4.dp),
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.LiveTv,
                                contentDescription = null,
                                tint = BestCineBranding.PrimaryBlueBright,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = channel.name,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (isActive) Color.White else tokens.colors.textPrimary,
                            fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val epgWindow = channel.epgWindow
                        if (epgWindow != null) {
                            Text(
                                text = epgWindow.title,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isActive) BestCineBranding.PrimaryBlueBright else tokens.colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            BestCineEpgProgressBar(
                                startLabel = epgWindow.startLabel,
                                endLabel = epgWindow.endLabel,
                                progress = epgWindow.progressAtBrtMinute(epgBrtMinute),
                                compact = true,
                            )
                        } else if (channel.epgFirstLine.isNotEmpty()) {
                            Text(
                                text = channel.epgFirstLine,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isActive) BestCineBranding.PrimaryBlueBright else tokens.colors.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    val isFavorite = channel.id in favoriteChannelIds
                    IconButton(
                        onClick = { onToggleFavoriteChannel(channel.id) },
                        modifier = Modifier.size(28.dp),
                    ) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                            contentDescription = if (isFavorite) "Remover favorito" else "Favoritar canal",
                            tint = if (isFavorite) Color(0xFFFFCA28) else Color.White.copy(alpha = 0.35f),
                            modifier = Modifier.size(16.dp),
                        )
                    }

                    if (isOpening) {
                        NuvioLoadingIndicator(size = 14.dp, color = BestCineBranding.PrimaryBlueBright)
                    } else if (isActive) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(BestCineBranding.PrimaryBlueBright),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BestCineTvEpgPanel(
    channel: BestCineTvChannel,
    epgDetails: BestCineTvEpgDetails?,
    epgBrtMinute: Int,
    isLoading: Boolean,
    bottomExtraPadding: androidx.compose.ui.unit.Dp = 14.dp,
    modifier: Modifier = Modifier,
) {
    val tokens = MaterialTheme.nuvio
    val epgScrollState = rememberScrollState()
    LaunchedEffect(channel.id) {
        epgScrollState.scrollTo(0)
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF0E1422),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(epgScrollState)
                .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = bottomExtraPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Programação (EPG)",
                    style = MaterialTheme.typography.titleSmall,
                    color = BestCineBranding.PrimaryBlueBright,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "• ${channel.group}",
                    style = MaterialTheme.typography.labelMedium,
                    color = tokens.colors.textMuted,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (isLoading) {
                    NuvioLoadingIndicator(size = 14.dp, color = BestCineBranding.PrimaryBlueBright)
                }
            }

            val nowLine = epgDetails?.nowLine
            val synopsis = epgDetails?.synopsis
            val upcoming = epgDetails?.upcomingLines.orEmpty()

            if (nowLine != null) {
                val nowWindow = epgDetails?.nowWindow
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = BestCineBranding.PrimaryBlue.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, BestCineBranding.PrimaryBlue.copy(alpha = 0.30f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Text(
                            text = nowWindow?.title ?: nowLine,
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (nowWindow != null) {
                            BestCineEpgProgressBar(
                                startLabel = nowWindow.startLabel,
                                endLabel = nowWindow.endLabel,
                                progress = nowWindow.progressAtBrtMinute(epgBrtMinute),
                                compact = false,
                            )
                        }
                        if (!synopsis.isNullOrBlank()) {
                            Text(
                                text = synopsis,
                                style = MaterialTheme.typography.bodyMedium,
                                color = tokens.colors.textSecondary,
                                lineHeight = 20.sp,
                            )
                        }
                    }
                }
            } else if (!synopsis.isNullOrBlank()) {
                Text(
                    text = synopsis,
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.colors.textSecondary,
                    lineHeight = 20.sp,
                )
            } else if (channel.epgSummary.isNotBlank()) {
                Text(
                    text = channel.epgSummary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.colors.textSecondary,
                    lineHeight = 20.sp,
                )
            } else {
                Text(
                    text = "Guia de programação (EPG) indisponível para este canal no momento.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.colors.textMuted,
                )
            }

            if (upcoming.isNotEmpty()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "A seguir na grade",
                    style = MaterialTheme.typography.labelLarge,
                    color = tokens.colors.textPrimary,
                    fontWeight = FontWeight.SemiBold,
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    upcoming.forEach { item ->
                        Surface(
                            shape = RoundedCornerShape(9.dp),
                            color = Color.White.copy(alpha = 0.04f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.06f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = item,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.colors.textSecondary,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BestCineTvGridCard(
    channel: BestCineTvChannel,
    epgBrtMinute: Int,
    isFavorite: Boolean,
    isOpening: Boolean,
    enabled: Boolean,
    onToggleFavorite: () -> Unit,
    onClick: () -> Unit,
) {
    val tokens = MaterialTheme.nuvio

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color(0xFF101624),
        border = BorderStroke(
            1.dp,
            if (isOpening) BestCineBranding.PrimaryBlueBright else Color.White.copy(alpha = 0.08f),
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 10f)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xFF16223A), Color(0xFF0B101C)),
                        ),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (!channel.logoUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = channel.logoUrl,
                        contentDescription = channel.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.LiveTv,
                        contentDescription = null,
                        tint = BestCineBranding.PrimaryBlueBright.copy(alpha = 0.7f),
                        modifier = Modifier.size(34.dp),
                    )
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f))
                        .clickable(onClick = onToggleFavorite),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                        contentDescription = if (isFavorite) "Remover favorito" else "Favoritar canal",
                        tint = if (isFavorite) Color(0xFFFFCA28) else Color.White.copy(alpha = 0.72f),
                        modifier = Modifier.size(16.dp),
                    )
                }

                if (isOpening) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.55f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        NuvioLoadingIndicator(size = 24.dp, color = BestCineBranding.PrimaryBlueBright)
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = channel.name,
                    style = MaterialTheme.typography.labelLarge,
                    color = tokens.colors.textPrimary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val epgWindow = channel.epgWindow
                if (epgWindow != null) {
                    Text(
                        text = epgWindow.title,
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    BestCineEpgProgressBar(
                        startLabel = epgWindow.startLabel,
                        endLabel = epgWindow.endLabel,
                        progress = epgWindow.progressAtBrtMinute(epgBrtMinute),
                        compact = true,
                    )
                } else {
                    if (channel.epgFirstLine.isNotEmpty()) {
                        Text(
                            text = channel.epgFirstLine,
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.colors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    // Mantém altura visual uniforme com os cards que exibem a barra de progresso
                    Spacer(modifier = Modifier.height(15.dp))
                }
            }
        }
    }
}

@Composable
private fun CompactSearchField(
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = MaterialTheme.nuvio
    Row(
        modifier = modifier
            .height(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = tokens.colors.textMuted,
            modifier = Modifier.size(16.dp),
        )
        Box(modifier = Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall.copy(
                    color = tokens.colors.textPrimary,
                ),
                cursorBrush = SolidColor(BestCineBranding.PrimaryBlueBright),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty()) {
            IconButton(
                onClick = { onValueChange("") },
                modifier = Modifier.size(20.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Limpar",
                    tint = tokens.colors.textMuted,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

private val EpgTrackColor = Color(0x24FFFFFF)
private val EpgProgressColor = Color(0xFFEF4444)

@Composable
private fun BestCineEpgProgressBar(
    startLabel: String,
    endLabel: String,
    progress: Float,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val tokens = MaterialTheme.nuvio
    val barHeight = if (compact) 3.5.dp else 5.dp
    val fontSize = if (compact) 9.5.sp else 11.sp
    val clampedProgress = progress.coerceIn(0.02f, 1f)
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = startLabel,
            fontSize = fontSize,
            lineHeight = fontSize,
            color = tokens.colors.textMuted,
            maxLines = 1,
        )
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(barHeight),
        ) {
            val radius = size.height * 0.5f
            val corner = CornerRadius(radius, radius)
            drawRoundRect(
                color = EpgTrackColor,
                size = size,
                cornerRadius = corner,
            )
            val fillWidth = (size.width * clampedProgress).coerceAtLeast(size.height)
            drawRoundRect(
                color = EpgProgressColor,
                size = Size(fillWidth.coerceAtMost(size.width), size.height),
                cornerRadius = corner,
            )
        }
        Text(
            text = endLabel,
            fontSize = fontSize,
            lineHeight = fontSize,
            color = tokens.colors.textMuted,
            maxLines = 1,
        )
    }
}

private fun formatBestCineTvSourceLabel(stream: StreamItem?, index: Int): String =
    stream?.name
        ?.replace("\n", " ")
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?: "Fonte ${index + 1}"

@Composable
private fun BestCineTvSourcesStrip(
    streams: List<StreamItem>,
    activeIndex: Int,
    showPrefixLabel: Boolean,
    isFullscreenOverlay: Boolean,
    onSelectSource: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = MaterialTheme.nuvio
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    val scrollStepPx = with(LocalDensity.current) { 220.dp.toPx() }
    val dragState = rememberDraggableState { delta ->
        scope.launch { scrollState.scrollBy(-delta) }
    }

    val hasOverflow = scrollState.maxValue > 0

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (showPrefixLabel) {
            Text(
                text = "Fontes:",
                style = MaterialTheme.typography.labelMedium,
                color = tokens.colors.textMuted,
                maxLines = 1,
            )
        }

        if (hasOverflow) {
            val canBack = scrollState.canScrollBackward
            Surface(
                onClick = {
                    if (canBack) {
                        scope.launch {
                            scrollState.animateScrollTo((scrollState.value - scrollStepPx.toInt()).coerceAtLeast(0))
                        }
                    }
                },
                enabled = canBack,
                shape = CircleShape,
                color = if (isFullscreenOverlay) {
                    Color.Black.copy(alpha = if (canBack) 0.65f else 0.28f)
                } else {
                    Color.White.copy(alpha = if (canBack) 0.10f else 0.03f)
                },
                border = BorderStroke(1.dp, Color.White.copy(alpha = if (canBack) 0.18f else 0.06f)),
                modifier = Modifier.size(26.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.ChevronLeft,
                        contentDescription = "Ver fontes anteriores",
                        tint = Color.White.copy(alpha = if (canBack) 1f else 0.28f),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(scrollState)
                .draggable(
                    orientation = Orientation.Horizontal,
                    state = dragState,
                )
                .pointerInput(scrollState) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.type == PointerEventType.Scroll) {
                                val change = event.changes.firstOrNull()
                                if (change != null) {
                                    val rawDelta = if (change.scrollDelta.x != 0f) change.scrollDelta.x else change.scrollDelta.y
                                    if (rawDelta != 0f) {
                                        change.consume()
                                        scope.launch { scrollState.scrollBy(rawDelta * 64f) }
                                    }
                                }
                            }
                        }
                    }
                },
            horizontalArrangement = Arrangement.spacedBy(if (isFullscreenOverlay) 6.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            streams.forEachIndexed { idx, stream ->
                val selected = idx == activeIndex
                val label = formatBestCineTvSourceLabel(stream, idx)
                Surface(
                    onClick = { onSelectSource(idx) },
                    shape = RoundedCornerShape(8.dp),
                    color = when {
                        selected -> BestCineBranding.PrimaryBlue
                        isFullscreenOverlay -> Color.Black.copy(alpha = 0.55f)
                        else -> Color.White.copy(alpha = 0.06f)
                    },
                    border = BorderStroke(
                        1.dp,
                        when {
                            selected -> BestCineBranding.PrimaryBlueBright
                            isFullscreenOverlay -> Color.White.copy(alpha = 0.20f)
                            else -> Color.White.copy(alpha = 0.10f)
                        },
                    ),
                ) {
                    Text(
                        text = label,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected || isFullscreenOverlay) Color.White else tokens.colors.textSecondary,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                    )
                }
            }
        }

        if (hasOverflow) {
            val canNext = scrollState.canScrollForward
            Surface(
                onClick = {
                    if (canNext) {
                        scope.launch {
                            scrollState.animateScrollTo((scrollState.value + scrollStepPx.toInt()).coerceAtMost(scrollState.maxValue))
                        }
                    }
                },
                enabled = canNext,
                shape = CircleShape,
                color = if (isFullscreenOverlay) {
                    Color.Black.copy(alpha = if (canNext) 0.65f else 0.28f)
                } else {
                    Color.White.copy(alpha = if (canNext) 0.10f else 0.03f)
                },
                border = BorderStroke(1.dp, Color.White.copy(alpha = if (canNext) 0.18f else 0.06f)),
                modifier = Modifier.size(26.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = "Ver mais fontes",
                        tint = Color.White.copy(alpha = if (canNext) 1f else 0.28f),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun BestCineTvMobileFullscreenOverlay(
    channelName: String,
    programTitle: String,
    isPlaying: Boolean,
    isLoading: Boolean,
    isMuted: Boolean,
    isFavorite: Boolean,
    isCasting: Boolean = false,
    partyAvailable: Boolean = false,
    partyActive: Boolean = false,
    controlsVisible: Boolean,
    resizeModeLabel: String,
    activeStreams: List<StreamItem>,
    activeStreamIndex: Int,
    openingChannelId: String?,
    onToggleControls: () -> Unit,
    onUserActivity: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onPreviousChannel: () -> Unit,
    onNextChannel: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleFavorite: () -> Unit,
    onCycleResizeMode: () -> Unit,
    onSelectSourceIndex: (Int) -> Unit,
    onTogglePip: () -> Unit,
    onCastClick: (() -> Unit)? = null,
    onPartyClick: (() -> Unit)? = null,
    onExitFullscreen: () -> Unit,
) {
    val safePadding = WindowInsets.safeDrawing.asPaddingValues()
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val horizontalSafePadding = maxOf(
        safePadding.calculateLeftPadding(layoutDirection),
        safePadding.calculateRightPadding(layoutDirection),
    )
    val playerSettings by remember {
        PlayerSettingsRepository.ensureLoaded()
        PlayerSettingsRepository.uiState
    }.collectAsStateWithLifecycle()
    val gestureController = rememberPlayerGestureController(
        restoreBrightness = playerSettings.touchGesturesEnabled,
    )
    val sideGestureSystemEdgeExclusionPx = with(density) {
        PlayerSideGestureSystemEdgeExclusion.toPx()
    }
    val gestureScope = rememberCoroutineScope()
    var gestureFeedback by remember { mutableStateOf<GestureFeedbackState?>(null) }
    var renderedGestureFeedback by remember { mutableStateOf<GestureFeedbackState?>(null) }
    var gestureFeedbackJob by remember { mutableStateOf<Job?>(null) }

    val showGestureFeedback: (GestureFeedbackState) -> Unit = { feedback ->
        gestureFeedbackJob?.cancel()
        gestureFeedback = feedback
        renderedGestureFeedback = feedback
        gestureFeedbackJob = gestureScope.launch {
            delay(900L)
            gestureFeedback = null
        }
    }
    val showBrightnessFeedback: (Float) -> Unit = { level ->
        val clamped = level.coerceIn(0f, 1f)
        val percentage = (clamped * 100f).roundToInt()
        showGestureFeedback(
            GestureFeedbackState(
                messageRes = Res.string.compose_player_brightness_level,
                messageArgs = listOf("$percentage%"),
                icon = GestureFeedbackIcon.Brightness,
                level = clamped,
            ),
        )
    }
    val showVolumeFeedback: (PlayerAudioLevel) -> Unit = { audio ->
        val clamped = audio.fraction.coerceIn(0f, 1f)
        val percentage = (clamped * 100f).roundToInt()
        showGestureFeedback(
            GestureFeedbackState(
                messageRes = if (audio.isMuted) {
                    Res.string.compose_player_muted
                } else {
                    Res.string.compose_player_volume_level
                },
                messageArgs = if (audio.isMuted) emptyList() else listOf("$percentage%"),
                icon = if (audio.isMuted) GestureFeedbackIcon.VolumeMuted else GestureFeedbackIcon.Volume,
                isDanger = audio.isMuted,
                level = if (audio.isMuted) 0f else clamped,
            ),
        )
    }

    val onToggleControlsState = rememberUpdatedState(onToggleControls)
    val touchGesturesEnabledState = rememberUpdatedState(playerSettings.touchGesturesEnabled)
    val showBrightnessFeedbackState = rememberUpdatedState(showBrightnessFeedback)
    val showVolumeFeedbackState = rememberUpdatedState(showVolumeFeedback)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onToggleControlsState.value() },
                )
            }
            .pointerInput(gestureController, sideGestureSystemEdgeExclusionPx) {
                val controller = gestureController ?: return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = true)
                    if (!touchGesturesEnabledState.value) {
                        return@awaitEachGesture
                    }
                    val width = size.width.toFloat().takeIf { it > 0f } ?: return@awaitEachGesture
                    val height = size.height.toFloat().takeIf { it > 0f } ?: return@awaitEachGesture
                    val edgeExclusionPx = sideGestureSystemEdgeExclusionPx.coerceAtMost(height * 0.25f)
                    if (down.position.y <= edgeExclusionPx || down.position.y >= height - edgeExclusionPx) {
                        return@awaitEachGesture
                    }
                    val region = when {
                        down.position.x < width * PlayerLeftGestureBoundary -> PlayerSideGesture.Brightness
                        down.position.x > width * PlayerRightGestureBoundary -> PlayerSideGesture.Volume
                        else -> null
                    } ?: return@awaitEachGesture

                    val initialBrightness = if (region == PlayerSideGesture.Brightness) {
                        controller.currentBrightness()
                    } else {
                        null
                    }
                    val initialVolume = if (region == PlayerSideGesture.Volume) {
                        controller.currentVolume()
                    } else {
                        null
                    }
                    if (region == PlayerSideGesture.Brightness && initialBrightness == null) {
                        return@awaitEachGesture
                    }
                    if (region == PlayerSideGesture.Volume && initialVolume == null) {
                        return@awaitEachGesture
                    }

                    var totalDx = 0f
                    var totalDy = 0f
                    var activeSideGesture: PlayerSideGesture? = null
                    var activationDy = 0f

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break

                        val delta = change.position - change.previousPosition
                        totalDx += delta.x
                        totalDy += delta.y

                        if (activeSideGesture == null) {
                            val activationSlop = maxOf(
                                viewConfiguration.touchSlop * PlayerVerticalGestureTouchSlopMultiplier,
                                height * PlayerVerticalGestureMinHeightFraction,
                            )
                            if (
                                abs(totalDy) > activationSlop &&
                                abs(totalDy) > abs(totalDx) * PlayerVerticalGestureDominanceRatio
                            ) {
                                activeSideGesture = region
                                activationDy = totalDy
                            } else {
                                continue
                            }
                        }

                        val activeDy = totalDy - activationDy
                        val deltaFraction = (-activeDy / height) * PlayerVerticalGestureSensitivity
                        when (activeSideGesture) {
                            PlayerSideGesture.Brightness -> {
                                controller.setBrightness((initialBrightness ?: 0f) + deltaFraction)
                                    ?.let { level -> showBrightnessFeedbackState.value(level) }
                            }
                            PlayerSideGesture.Volume -> {
                                controller.setVolume((initialVolume?.fraction ?: 0f) + deltaFraction)
                                    ?.let { audio -> showVolumeFeedbackState.value(audio) }
                            }
                            null -> Unit
                        }
                        change.consume()
                    }
                }
            },
    ) {
        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180)),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to Color.Black.copy(alpha = 0.72f),
                                0.30f to Color.Black.copy(alpha = 0.18f),
                                0.70f to Color.Black.copy(alpha = 0.18f),
                                1.0f to Color.Black.copy(alpha = 0.78f),
                            ),
                        ),
                    )
                    .padding(safePadding)
                    .padding(horizontal = 18.dp, vertical = 12.dp),
            ) {
                // Topo: Voltar + Nome do Canal + AO VIVO + Favoritar
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    IconButton(
                        onClick = onExitFullscreen,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.50f)),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Sair da tela cheia",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp),
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = channelName,
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFFEF4444).copy(alpha = 0.90f))
                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = "AO VIVO",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                )
                            }
                        }
                        if (programTitle.isNotBlank()) {
                            Text(
                                text = programTitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.78f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    IconButton(
                        onClick = onToggleFavorite,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.50f)),
                    ) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                            contentDescription = if (isFavorite) "Remover favorito" else "Favoritar canal",
                            tint = if (isFavorite) Color(0xFFFFCA28) else Color.White,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }

                // Centro: Canal anterior · Play/Pause · Próximo canal
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(28.dp),
                ) {
                    IconButton(
                        onClick = onPreviousChannel,
                        enabled = openingChannelId == null,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.52f)),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipPrevious,
                            contentDescription = "Canal anterior",
                            tint = Color.White,
                            modifier = Modifier.size(28.dp),
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(BestCineBranding.PrimaryBlue.copy(alpha = 0.92f))
                            .clickable(onClick = onTogglePlayPause),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isLoading || openingChannelId != null) {
                            NuvioLoadingIndicator(size = 28.dp, color = Color.White)
                        } else {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) "Pausar" else "Reproduzir",
                                tint = Color.White,
                                modifier = Modifier.size(34.dp),
                            )
                        }
                    }

                    IconButton(
                        onClick = onNextChannel,
                        enabled = openingChannelId == null,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.52f)),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = "Próximo canal",
                            tint = Color.White,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }

                // Base: Fontes (se houver >1) + Mudo + Proporção + PiP + Sair da tela cheia
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (activeStreams.size > 1) {
                        BestCineTvSourcesStrip(
                            streams = activeStreams,
                            activeIndex = activeStreamIndex,
                            showPrefixLabel = false,
                            isFullscreenOverlay = true,
                            onSelectSource = onSelectSourceIndex,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }

                    IconButton(
                        onClick = onToggleMute,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.50f)),
                    ) {
                        Icon(
                            imageVector = if (isMuted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                            contentDescription = if (isMuted) "Ativar som" else "Silenciar",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    Surface(
                        onClick = onCycleResizeMode,
                        shape = RoundedCornerShape(8.dp),
                        color = Color.Black.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                    ) {
                        Text(
                            text = resizeModeLabel,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            fontWeight = FontWeight.Medium,
                        )
                    }

                    if (partyAvailable && onPartyClick != null) {
                        IconButton(
                            onClick = {
                                onUserActivity()
                                onPartyClick()
                            },
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.50f)),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Groups,
                                contentDescription = "Sessão em grupo",
                                tint = if (partyActive) BestCineBranding.PrimaryBlueBright else Color.White,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }

                    if (onCastClick != null) {
                        IconButton(
                            onClick = {
                                onUserActivity()
                                onCastClick()
                            },
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.50f)),
                        ) {
                            Icon(
                                imageVector = if (isCasting) Icons.Rounded.CastConnected else Icons.Rounded.Cast,
                                contentDescription = "Transmitir para TV",
                                tint = if (isCasting) BestCineBranding.PrimaryBlueBright else Color.White,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            onUserActivity()
                            onTogglePip()
                        },
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.50f)),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PictureInPictureAlt,
                            contentDescription = "Picture-in-Picture",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    IconButton(
                        onClick = onExitFullscreen,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.50f)),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FullscreenExit,
                            contentDescription = "Sair da tela cheia",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
        }

        PlayerGestureOverlay(
            currentFeedback = gestureFeedback,
            renderedFeedback = renderedGestureFeedback,
            useLegacyLayout = playerSettings.useLegacyPlayerLayout,
            horizontalSafePadding = horizontalSafePadding,
            horizontalPadding = 18.dp,
        )
    }
}

private fun matchMatchesSearchQuery(match: BestCineSportsMatch, query: String): Boolean {
    val q = BestCineTvMatchesParser.foldPortugueseAccents(query.trim()).lowercase()
    if (q.isEmpty()) return true
    val fields = listOfNotNull(
        match.sportLabel,
        match.league,
        match.title,
        match.home?.name,
        match.away?.name,
    ) + match.broadcasts
    return fields.any { BestCineTvMatchesParser.foldPortugueseAccents(it).lowercase().contains(q) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BestCineTvMatchesPanel(
    matches: List<BestCineSportsMatch>,
    availableMatches: List<BestCineSportsMatch>,
    matchesState: BestCineMatchesState,
    channels: List<BestCineTvChannel>,
    openingChannelId: String?,
    isCompactMobile: Boolean,
    bottomOverlayPadding: Dp,
    onSelectSportKey: (String?) -> Unit,
    onRetry: () -> Unit,
    onSelectChannel: (BestCineTvChannel) -> Unit,
    onSearchBroadcast: (String) -> Unit,
) {
    val tokens = MaterialTheme.nuvio
    var openMatchId by remember { mutableStateOf<String?>(null) }
    val sportCounts = remember(availableMatches, matchesState.sportPills) {
        matchesState.sportPills.map { pill ->
            pill to availableMatches.count { it.sportKey == pill.id }
        }
    }

    when {
        matchesState.isLoading && matchesState.matches.isEmpty() -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    NuvioLoadingIndicator(size = 34.dp, color = BestCineBranding.PrimaryBlueBright)
                    Text(
                        text = "Carregando jogos de hoje...",
                        style = MaterialTheme.typography.bodyLarge,
                        color = tokens.colors.textSecondary,
                    )
                }
            }
        }

        matchesState.error != null && matchesState.matches.isEmpty() -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(24.dp),
                ) {
                    Text(
                        text = matchesState.error,
                        style = MaterialTheme.typography.bodyLarge,
                        color = tokens.colors.textSecondary,
                        textAlign = TextAlign.Center,
                    )
                    Button(
                        onClick = onRetry,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BestCineBranding.PrimaryBlue,
                            contentColor = Color.White,
                        ),
                    ) {
                        Text("Tentar novamente")
                    }
                }
            }
        }

        else -> {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (matchesState.hasLoadedOnce || matchesState.matches.isNotEmpty()) {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item(key = "sport_all") {
                            val selected = matchesState.selectedSportKey == null
                            BestCineSportFilterChip(
                                label = "Todos (${availableMatches.size})",
                                selected = selected,
                                onClick = { onSelectSportKey(null) },
                            )
                        }
                        items(sportCounts, key = { it.first.id }) { (pill, count) ->
                            val selected = matchesState.selectedSportKey == pill.id
                            BestCineSportFilterChip(
                                label = "${pill.icon} ${pill.label} ($count)",
                                selected = selected,
                                onClick = {
                                    onSelectSportKey(if (selected) null else pill.id)
                                },
                            )
                        }
                    }
                }

                if (matches.isEmpty()) {
                    val selectedPill = matchesState.selectedSportKey?.let { key ->
                        matchesState.sportPills.firstOrNull { it.id == key }
                    }
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = when {
                                availableMatches.isEmpty() -> "Nenhum jogo com transmissão disponível nos seus canais agora."
                                selectedPill != null -> "Nenhum evento de ${selectedPill.label} com transmissão disponível nos seus canais."
                                else -> "Nenhum evento encontrado para esse filtro."
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            color = tokens.colors.textMuted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(24.dp),
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(
                            bottom = if (bottomOverlayPadding > 0.dp) bottomOverlayPadding + 16.dp else 24.dp,
                        ),
                    ) {
                        items(matches, key = { it.id }) { match ->
                            val isOpen = openMatchId == match.id
                            BestCineTvMatchCard(
                                match = match,
                                isExpanded = isOpen,
                                channels = channels,
                                openingChannelId = openingChannelId,
                                isCompact = isCompactMobile,
                                onToggleExpand = {
                                    openMatchId = if (isOpen) null else match.id
                                },
                                onSelectChannel = onSelectChannel,
                                onSearchBroadcast = onSearchBroadcast,
                            )
                        }

                        item(key = "matches_footer") {
                            Text(
                                text = when (matchesState.source) {
                                    BestCineMatchesSource.BESTCINE_SERVER -> "Jogos e canais: BestCine (FutebolnaTV, ESPN e grade ao vivo)."
                                    BestCineMatchesSource.ESPN -> "Placares e eventos: ESPN."
                                    BestCineMatchesSource.FUTEBOL_NA_TV_AND_ESPN -> "Jogos e canais: FutebolnaTV e ESPN."
                                    BestCineMatchesSource.FUTEBOL_NA_TV -> "Jogos e canais: FutebolnaTV."
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.colors.textMuted,
                                modifier = Modifier.padding(top = 4.dp, start = 4.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BestCineSportFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val tokens = MaterialTheme.nuvio
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = if (selected) {
            BestCineBranding.PrimaryBlue.copy(alpha = 0.24f)
        } else {
            Color(0xFF101624)
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) {
                BestCineBranding.PrimaryBlueBright.copy(alpha = 0.72f)
            } else {
                Color.White.copy(alpha = 0.10f)
            },
        ),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) Color.White else tokens.colors.textSecondary,
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BestCineTvMatchCard(
    match: BestCineSportsMatch,
    isExpanded: Boolean,
    channels: List<BestCineTvChannel>,
    openingChannelId: String?,
    isCompact: Boolean,
    onToggleExpand: () -> Unit,
    onSelectChannel: (BestCineTvChannel) -> Unit,
    onSearchBroadcast: (String) -> Unit,
) {
    val tokens = MaterialTheme.nuvio
    val isLive = match.state == BestCineMatchState.LIVE
    val isFinished = match.state == BestCineMatchState.FINISHED

    val borderColor = when {
        isExpanded -> BestCineBranding.PrimaryBlueBright.copy(alpha = 0.62f)
        isLive -> Color(0xFF2DD4BF).copy(alpha = 0.42f)
        else -> Color.White.copy(alpha = 0.08f)
    }

    val epgMatchedHits = remember(isExpanded, match.id, channels) {
        if (isExpanded) BestCineTvMatchesParser.findEpgChannelHitsForMatch(channels, match) else emptyList()
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF101624),
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onToggleExpand),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (isCompact) 14.dp else 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Cabeçalho: logo da liga + nome + horário / ao vivo
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!match.leagueLogoUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = match.leagueLogoUrl,
                        contentDescription = match.league,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape),
                    )
                }
                Text(
                    text = "${match.sportIcon} ${match.league}",
                    style = MaterialTheme.typography.labelMedium,
                    color = tokens.colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )

                val timeOrStatus = when {
                    isLive -> "● ${match.statusLabel.ifBlank { "AO VIVO" }}"
                    isFinished -> match.statusLabel.ifBlank { "FIM" }
                    else -> match.kickoffLabel
                }
                if (timeOrStatus.isNotEmpty()) {
                    Text(
                        text = timeOrStatus,
                        style = MaterialTheme.typography.labelMedium,
                        color = when {
                            isLive -> Color(0xFF2DD4BF)
                            isFinished -> tokens.colors.textMuted
                            else -> tokens.colors.textPrimary
                        },
                        fontWeight = if (isLive || !isFinished) FontWeight.Bold else FontWeight.Medium,
                    )
                }
            }

            // Times e placares
            if (match.home != null || match.away != null) {
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    match.home?.let { BestCineMatchTeamRow(team = it) }
                    match.away?.let { BestCineMatchTeamRow(team = it) }
                }
            } else {
                Text(
                    text = match.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.colors.textPrimary,
                    fontWeight = FontWeight.Medium,
                )
            }

            // Área expandida ("Confirmado no EPG" + "PASSA NA TV EM")
            if (isExpanded) {
                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

                if (epgMatchedHits.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "✓ CONFIRMADO NO EPG",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF5EEAD4),
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                        )
                        epgMatchedHits.forEach { hit ->
                            val channel = hit.channel
                            val isOpening = openingChannelId == channel.id
                            Surface(
                                onClick = { onSelectChannel(channel) },
                                enabled = openingChannelId == null,
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0xFF0F3540).copy(alpha = 0.55f),
                                border = BorderStroke(1.dp, Color(0xFF2DD4BF).copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    if (!channel.logoUrl.isNullOrBlank()) {
                                        AsyncImage(
                                            model = channel.logoUrl,
                                            contentDescription = channel.name,
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier.size(28.dp),
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.LiveTv,
                                            contentDescription = null,
                                            tint = BestCineBranding.PrimaryBlueBright,
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = channel.name,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = Color(0xFF99F6E4),
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        val programHint = hit.matchedProgramLine.ifBlank { channel.epgFirstLine }
                                        if (programHint.isNotEmpty()) {
                                            Text(
                                                text = programHint,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = tokens.colors.textSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    if (isOpening) {
                                        NuvioLoadingIndicator(size = 16.dp, color = BestCineBranding.PrimaryBlueBright)
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
                                            contentDescription = "Assistir ${channel.name}",
                                            tint = Color(0xFF2DD4BF),
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                val epgConfirmedIds = remember(epgMatchedHits) {
                    epgMatchedHits.mapTo(hashSetOf()) { it.channel.id }
                }
                val remainingBroadcasts = remember(match.broadcasts, channels, epgConfirmedIds) {
                    match.broadcasts.filter { broadcastName ->
                        val ch = BestCineTvMatchesParser.findMatchingChannel(channels, broadcastName)
                        ch == null || ch.id !in epgConfirmedIds
                    }
                }

                if (remainingBroadcasts.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = if (epgMatchedHits.isNotEmpty()) "OUTROS CANAIS DIVULGADOS" else "PASSA NA TV EM",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.colors.textMuted,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            remainingBroadcasts.forEach { broadcastName ->
                                val matchedChannel = BestCineTvMatchesParser.findMatchingChannel(channels, broadcastName)
                                val audit = BestCineTvMatchesParser.auditBroadcastChannelAgainstEpg(matchedChannel, match)
                                val pillBg = when {
                                    audit.isConflictingNow -> Color(0xFF3A2A14).copy(alpha = 0.72f)
                                    matchedChannel != null -> Color(0xFF0F3540)
                                    else -> Color.White.copy(alpha = 0.06f)
                                }
                                val pillBorder = when {
                                    audit.isConflictingNow -> Color(0xFFF59E0B).copy(alpha = 0.55f)
                                    matchedChannel != null -> Color(0xFF2DD4BF).copy(alpha = 0.55f)
                                    else -> Color.White.copy(alpha = 0.12f)
                                }
                                val pillLabel = if (audit.isConflictingNow && !audit.currentProgramTitle.isNullOrBlank()) {
                                    val shortProg = audit.currentProgramTitle.let {
                                        if (it.length > 26) it.take(25).trimEnd() + "…" else it
                                    }
                                    "$broadcastName · EPG: $shortProg"
                                } else {
                                    broadcastName
                                }
                                Surface(
                                    onClick = {
                                        if (matchedChannel != null) {
                                            onSelectChannel(matchedChannel)
                                        } else {
                                            onSearchBroadcast(broadcastName)
                                        }
                                    },
                                    enabled = openingChannelId == null || matchedChannel == null,
                                    shape = RoundedCornerShape(999.dp),
                                    color = pillBg,
                                    border = BorderStroke(1.dp, pillBorder),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(
                                            imageVector = if (matchedChannel != null) Icons.Rounded.PlayArrow else Icons.Rounded.Search,
                                            contentDescription = null,
                                            tint = when {
                                                audit.isConflictingNow -> Color(0xFFFBBF24)
                                                matchedChannel != null -> Color(0xFF5EEAD4)
                                                else -> tokens.colors.textSecondary
                                            },
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Text(
                                            text = pillLabel,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = when {
                                                audit.isConflictingNow -> Color(0xFFFDE68A)
                                                matchedChannel != null -> Color(0xFF99F6E4)
                                                else -> tokens.colors.textPrimary
                                            },
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else if (epgMatchedHits.isEmpty()) {
                    Text(
                        text = "Transmissão no Brasil não confirmada na grade dos canais.",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.colors.textMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun BestCineMatchTeamRow(team: BestCineSportsTeam) {
    val tokens = MaterialTheme.nuvio
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (!team.logoUrl.isNullOrBlank()) {
            AsyncImage(
                model = team.logoUrl,
                contentDescription = team.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(22.dp),
            )
        } else {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.12f)),
            )
        }
        Text(
            text = team.name,
            style = MaterialTheme.typography.bodyMedium,
            color = tokens.colors.textPrimary,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (!team.score.isNullOrBlank()) {
            Text(
                text = team.score,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}
