package com.nuvio.app.features.p2p

import com.nuvio.engine.NuvioEngineConfig
import com.nuvio.engine.NuvioTorrentProfile
import com.nuvio.engine.NuvioUploadMode
import java.io.File

internal fun buildNuvioEngineConfig(
    stateDirectory: File,
    cacheDirectory: File,
    uploadEnabled: Boolean,
    torrentProfile: P2pTorrentProfile,
    diskCacheCapacityBytes: Long,
): NuvioEngineConfig = NuvioEngineConfig(
    dataDirectory = stateDirectory,
    cacheDirectory = cacheDirectory,
    diskCacheCapacityBytes = diskCacheCapacityBytes,
    torrentProfile = when (torrentProfile) {
        P2pTorrentProfile.SOFT -> NuvioTorrentProfile.Soft
        P2pTorrentProfile.BALANCED -> NuvioTorrentProfile.Balanced
        P2pTorrentProfile.FAST -> NuvioTorrentProfile.Fast
    },
    uploadMode = if (uploadEnabled) {
        NuvioUploadMode.Unlimited
    } else {
        NuvioUploadMode.Disabled
    },
    streamInactivityTimeoutMilliseconds = 0,
)

internal const val P2P_PRUNE_MAX_RECENT_TORRENTS = 2
internal const val P2P_PRUNE_MAX_AGE_MS = 24L * 60L * 60L * 1000L

internal fun migrateNestedPayloadDirectory(cacheDirectory: File) {
    val payloadDirectory = File(cacheDirectory, "payload")
    val nestedDirectory = File(payloadDirectory, "payload")
    val entries = nestedDirectory.listFiles() ?: return
    entries.forEach { entry ->
        val target = File(payloadDirectory, entry.name)
        if (target.exists() || !entry.renameTo(target)) {
            entry.deleteRecursively()
        }
    }
    nestedDirectory.deleteRecursively()
}

internal fun pruneStaleP2pPayloads(
    cacheDirectory: File,
    stateDirectory: File? = null,
    maxRecentTorrents: Int = P2P_PRUNE_MAX_RECENT_TORRENTS,
    maxAgeMs: Long = P2P_PRUNE_MAX_AGE_MS,
    nowMs: Long = System.currentTimeMillis(),
): Int {
    val payloadDirectory = File(cacheDirectory, "payload")
    val entries = payloadDirectory.listFiles()?.filter { it.name != "payload" } ?: return 0
    if (entries.isEmpty()) return 0

    val cutoffMs = nowMs - maxAgeMs.coerceAtLeast(0L)
    val ranked = entries
        .map { entry -> entry to latestModifiedTimestampMs(entry) }
        .sortedByDescending { it.second }

    val keepLimit = maxRecentTorrents.coerceAtLeast(0)
    val resumeDir = stateDirectory?.let { File(it, "nuvio-engine-state/resume") }
    var removed = 0

    ranked.forEachIndexed { index, (entry, modifiedMs) ->
        val keep = index < keepLimit && modifiedMs >= cutoffMs
        if (!keep) {
            if (runCatching { entry.deleteRecursively() }.getOrDefault(false)) {
                removed += 1
            }
            if (resumeDir != null && resumeDir.isDirectory) {
                runCatching { File(resumeDir, "${entry.name}.resume").delete() }
            }
        }
    }
    return removed
}

private fun latestModifiedTimestampMs(file: File): Long {
    var latest = file.lastModified()
    if (file.isDirectory) {
        val stack = ArrayDeque<File>()
        stack.addLast(file)
        while (stack.isNotEmpty()) {
            val dir = stack.removeLast()
            val children = dir.listFiles() ?: continue
            for (child in children) {
                val ts = child.lastModified()
                if (ts > latest) latest = ts
                if (child.isDirectory) stack.addLast(child)
            }
        }
    }
    return latest
}

internal fun unexpectedStreamStopError(
    requestId: Long,
    eventStreamId: String?,
    currentStreamId: String?,
    message: String?,
    fallbackMessage: String,
): P2pStreamingState.Error? {
    if (requestId != 0L || currentStreamId == null || eventStreamId != currentStreamId) {
        return null
    }
    return P2pStreamingState.Error(message?.trim()?.takeIf(String::isNotEmpty) ?: fallbackMessage)
}

internal fun unexpectedTorrentError(
    requestId: Long,
    eventTorrentId: String?,
    currentTorrentId: String?,
    message: String?,
    fallbackMessage: String,
): P2pStreamingState.Error? {
    if (requestId != 0L ||
        eventTorrentId == null ||
        currentTorrentId == null ||
        eventTorrentId != currentTorrentId
    ) {
        return null
    }
    return P2pStreamingState.Error(message?.trim()?.takeIf(String::isNotEmpty) ?: fallbackMessage)
}
