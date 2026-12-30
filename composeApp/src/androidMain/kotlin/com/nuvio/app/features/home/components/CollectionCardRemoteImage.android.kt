package com.nuvio.app.features.home.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImage
import coil3.request.ImageRequest

@Composable
internal actual fun CollectionCardRemoteImage(
    imageUrl: String,
    staticImageUrl: String?,
    contentDescription: String,
    modifier: Modifier,
    contentScale: ContentScale,
    animateIfPossible: Boolean,
) {
    val fixedCover = staticImageUrl?.takeIf { it.isNotBlank() }
    val displayUrl = if (!animateIfPossible || fixedCover != null) {
        fixedCover ?: imageUrl
    } else {
        imageUrl
    }
    val context = LocalContext.current
    val request: ImageRequest = remember(context, displayUrl) {
        ImageRequest.Builder(context)
            .data(displayUrl)
            .memoryCacheKey("home-collection:$displayUrl")
            .diskCacheKey(displayUrl)
            .build()
    }

    AsyncImage(
        model = request,
        contentDescription = contentDescription,
        modifier = modifier,
        contentScale = contentScale,
    )
}
