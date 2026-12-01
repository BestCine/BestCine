package com.nuvio.app.features.profiles

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindow
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberDialogState
import com.nuvio.app.features.player.DesktopNativePlayerSurfaceRegistry
import java.awt.KeyboardFocusManager
import javax.swing.RootPaneContainer
import kotlin.math.roundToInt

@Composable
internal actual fun ProfilePopupHost(
    popupPositionProvider: PopupPositionProvider,
    anchorBoundsInWindow: Rect?,
    onDismissRequest: () -> Unit,
    content: @Composable () -> Unit,
) {
    val activeEmbeddedPlayers by DesktopNativePlayerSurfaceRegistry.activeCount.collectAsState()
    if (activeEmbeddedPlayers <= 0 || anchorBoundsInWindow == null) {
        Popup(
            popupPositionProvider = popupPositionProvider,
            properties = PopupProperties(focusable = true),
            onDismissRequest = onDismissRequest,
            content = content,
        )
        return
    }

    // Quando há player nativo embutido (ex.: aba TV com libmpv/SwingPanel), o HWND nativo
    // fica acima dos Popups do Compose. Um DialogWindow filho transparente alinhado ao
    // contentPane da janela principal flutua 100% acima do vídeo sem pausar nem piscar.
    val paneGeometry = remember {
        val activeWindow = KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow
        val contentPane = (activeWindow as? RootPaneContainer)?.contentPane
        val origin = runCatching {
            if (contentPane != null && contentPane.isShowing) {
                contentPane.locationOnScreen
            } else {
                activeWindow?.locationOnScreen
            }
        }.getOrNull()
        val width = contentPane?.width?.takeIf { it > 0 }
            ?: activeWindow?.width?.takeIf { it > 0 }
            ?: 1280
        val height = contentPane?.height?.takeIf { it > 0 }
            ?: activeWindow?.height?.takeIf { it > 0 }
            ?: 720
        Triple(origin, width, height)
    }
    val screenOrigin = paneGeometry.first
    if (screenOrigin == null) {
        Popup(
            popupPositionProvider = popupPositionProvider,
            properties = PopupProperties(focusable = true),
            onDismissRequest = onDismissRequest,
            content = content,
        )
        return
    }

    val dialogState = rememberDialogState(
        position = WindowPosition(x = screenOrigin.x.dp, y = screenOrigin.y.dp),
        width = paneGeometry.second.dp,
        height = paneGeometry.third.dp,
    )
    val anchorIntRect = IntRect(
        left = anchorBoundsInWindow.left.roundToInt(),
        top = anchorBoundsInWindow.top.roundToInt(),
        right = anchorBoundsInWindow.right.roundToInt(),
        bottom = anchorBoundsInWindow.bottom.roundToInt(),
    )

    DialogWindow(
        onCloseRequest = onDismissRequest,
        state = dialogState,
        title = "Perfis — BestCine",
        undecorated = true,
        transparent = true,
        resizable = false,
        alwaysOnTop = false,
        onPreviewKeyEvent = { event ->
            if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                onDismissRequest()
                true
            } else {
                false
            }
        },
    ) {
        val layoutDirection = LocalLayoutDirection.current
        var containerSize by remember { mutableStateOf(IntSize.Zero) }
        var popupSize by remember { mutableStateOf(IntSize.Zero) }
        val popupOffset = remember(anchorIntRect, containerSize, popupSize, layoutDirection, popupPositionProvider) {
            if (containerSize == IntSize.Zero || popupSize == IntSize.Zero) {
                IntOffset(anchorIntRect.left, anchorIntRect.bottom)
            } else {
                popupPositionProvider.calculatePosition(
                    anchorBounds = anchorIntRect,
                    windowSize = containerSize,
                    layoutDirection = layoutDirection,
                    popupContentSize = popupSize,
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { containerSize = it }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismissRequest,
                ),
        ) {
            Box(
                modifier = Modifier
                    .offset { popupOffset }
                    .onSizeChanged { popupSize = it }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
            ) {
                content()
            }
        }
    }
}
