package com.nuvio.app.features.profiles

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.window.PopupPositionProvider

@Composable
internal expect fun ProfilePopupHost(
    popupPositionProvider: PopupPositionProvider,
    anchorBoundsInWindow: Rect?,
    onDismissRequest: () -> Unit,
    content: @Composable () -> Unit,
)
