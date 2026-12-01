package com.nuvio.app.features.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.flow.MutableStateFlow
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.outputVolume
import platform.Foundation.NSNotificationCenter
import platform.MediaPlayer.MPVolumeView
import platform.UIKit.UIApplication
import platform.UIKit.UIControlEventValueChanged
import platform.UIKit.UIScreen
import platform.UIKit.UISlider

private const val lockPlayerToLandscapeNotification = "NuvioPlayerLockLandscape"
private const val lockPlayerToPortraitNotification = "NuvioPlayerLockPortrait"
private const val unlockPlayerOrientationNotification = "NuvioPlayerUnlockOrientation"
private var playerLandscapeLockCount = 0
private var playerPortraitLockCount = 0

private fun syncIosPlayerOrientationLock() {
    val notification = when {
        playerPortraitLockCount > 0 -> lockPlayerToPortraitNotification
        playerLandscapeLockCount > 0 -> lockPlayerToLandscapeNotification
        else -> unlockPlayerOrientationNotification
    }
    NSNotificationCenter.defaultCenter.postNotificationName(notification, null)
}

@Composable
actual fun LockPlayerToLandscape() {
    DisposableEffect(Unit) {
        playerLandscapeLockCount += 1
        syncIosPlayerOrientationLock()

        onDispose {
            playerLandscapeLockCount = (playerLandscapeLockCount - 1).coerceAtLeast(0)
            syncIosPlayerOrientationLock()
        }
    }
}

@Composable
actual fun LockPlayerToPortrait() {
    DisposableEffect(Unit) {
        playerPortraitLockCount += 1
        syncIosPlayerOrientationLock()

        onDispose {
            playerPortraitLockCount = (playerPortraitLockCount - 1).coerceAtLeast(0)
            syncIosPlayerOrientationLock()
        }
    }
}

@Composable
actual fun FullscreenPlayerDialog(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            usePlatformInsets = false,
            useSoftwareKeyboardInset = false,
        ),
        content = content,
    )
}

@Composable
actual fun HidePlayerSystemBars() = Unit

@Composable
actual fun EnterImmersivePlayerMode(keepScreenAwake: Boolean) {
    SideEffect {
        UIApplication.sharedApplication.setIdleTimerDisabled(keepScreenAwake)
    }

    DisposableEffect(Unit) {
        onDispose {
            UIApplication.sharedApplication.setIdleTimerDisabled(false)
        }
    }
}

private var activeIosPlayerBridge: NuvioPlayerBridge? = null
private val iosPictureInPictureState = MutableStateFlow(false)

internal fun registerIosActivePlayerBridge(bridge: NuvioPlayerBridge) {
    activeIosPlayerBridge = bridge
    iosPictureInPictureState.value = runCatching { bridge.isPictureInPictureActive() }.getOrDefault(false)
}

internal fun unregisterIosActivePlayerBridge(bridge: NuvioPlayerBridge) {
    if (activeIosPlayerBridge === bridge) {
        activeIosPlayerBridge = null
        iosPictureInPictureState.value = false
    }
}

internal fun updateIosPictureInPictureState(active: Boolean) {
    if (iosPictureInPictureState.value != active) {
        iosPictureInPictureState.value = active
    }
}

@Composable
actual fun ManagePlayerPictureInPicture(
    isPlaying: Boolean,
    videoSize: IntSize,
) = Unit

actual fun togglePlayerPictureInPicture() {
    val bridge = activeIosPlayerBridge ?: return
    runCatching { bridge.togglePictureInPicture() }
    val active = runCatching { bridge.isPictureInPictureActive() }.getOrDefault(false)
    updateIosPictureInPictureState(active)
}

@Composable
actual fun rememberIsInPictureInPicture(): Boolean {
    val isInPip by iosPictureInPictureState.collectAsState()
    return isInPip
}

// The iOS player has no audio delay control yet.
@Composable
internal actual fun rememberAudioOutputKey(enabled: Boolean): String? = null

@Composable
internal actual fun rememberPlatformPlayerGestureController(): PlayerGestureController? {
    val controller = remember { IOSPlayerGestureController() }

    DisposableEffect(controller) {
        onDispose {
            controller.restoreBrightness()
        }
    }

    return controller
}

private class IOSPlayerGestureController : PlayerGestureController {
    private val volumeView = MPVolumeView().apply {
        hidden = true
        alpha = 0.01
    }
    private val originalBrightness = UIScreen.mainScreen.brightness
    private var brightnessRestored = false

    override fun currentBrightness(): Float =
        UIScreen.mainScreen.brightness.toFloat().coerceIn(0f, 1f)

    override fun setBrightness(level: Float): Float {
        val target = level.coerceIn(0f, 1f)
        UIScreen.mainScreen.brightness = target.toDouble()
        return target
    }

    override fun currentVolume(): PlayerAudioLevel {
        val current = AVAudioSession.sharedInstance().outputVolume.coerceIn(0f, 1f)
        return PlayerAudioLevel(
            fraction = current,
            isMuted = current <= 0.001f,
        )
    }

    override fun setVolume(level: Float): PlayerAudioLevel {
        val target = level.coerceIn(0f, 1f)
        val slider = volumeView.subviews.filterIsInstance<UISlider>().firstOrNull()
            ?: return currentVolume()
        slider.value = target
        slider.sendActionsForControlEvents(UIControlEventValueChanged)
        return PlayerAudioLevel(
            fraction = target,
            isMuted = target <= 0.001f,
        )
    }

    fun restoreBrightness() {
        if (brightnessRestored) return
        brightnessRestored = true
        UIScreen.mainScreen.brightness = originalBrightness
    }
}
