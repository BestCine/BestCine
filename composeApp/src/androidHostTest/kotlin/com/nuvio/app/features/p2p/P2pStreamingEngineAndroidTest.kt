package com.nuvio.app.features.p2p

import com.nuvio.engine.NuvioUploadMode
import com.nuvio.engine.NuvioTorrentProfile
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class P2pStreamingEngineAndroidTest {
    @Test
    fun appOwnedRoutesDisableAutomaticInactivityExpiry() {
        val stateDirectory = File("state")
        val cacheDirectory = File("cache")

        val uploading = buildNuvioEngineConfig(
            stateDirectory = stateDirectory,
            cacheDirectory = cacheDirectory,
            uploadEnabled = true,
            torrentProfile = P2pTorrentProfile.FAST,
            diskCacheCapacityBytes = P2pCacheSize.GB_5.bytes,
        )
        val downloadOnly = buildNuvioEngineConfig(
            stateDirectory = stateDirectory,
            cacheDirectory = cacheDirectory,
            uploadEnabled = false,
            torrentProfile = P2pTorrentProfile.SOFT,
            diskCacheCapacityBytes = P2pCacheSize.NONE.bytes,
        )

        assertEquals(0, uploading.streamInactivityTimeoutMilliseconds)
        assertEquals(NuvioUploadMode.Unlimited, uploading.uploadMode)
        assertEquals(NuvioTorrentProfile.Fast, uploading.torrentProfile)
        assertEquals(P2pCacheSize.GB_5.bytes, uploading.diskCacheCapacityBytes)
        assertEquals(0, downloadOnly.streamInactivityTimeoutMilliseconds)
        assertEquals(NuvioUploadMode.Disabled, downloadOnly.uploadMode)
        assertEquals(NuvioTorrentProfile.Soft, downloadOnly.torrentProfile)
        assertEquals(0L, downloadOnly.diskCacheCapacityBytes)
    }

    @Test
    fun matchingUnsolicitedStopBecomesTerminalError() {
        val error = unexpectedStreamStopError(
            requestId = 0L,
            eventStreamId = "stream",
            currentStreamId = "stream",
            message = "stream expired after inactivity",
            fallbackMessage = "unknown",
        )

        assertEquals(
            P2pStreamingState.Error("stream expired after inactivity"),
            error,
        )
    }

    @Test
    fun explicitAndStaleStopsAreIgnored() {
        assertNull(
            unexpectedStreamStopError(
                requestId = 7L,
                eventStreamId = "stream",
                currentStreamId = "stream",
                message = "stopped",
                fallbackMessage = "unknown",
            )
        )
        assertNull(
            unexpectedStreamStopError(
                requestId = 0L,
                eventStreamId = "old-stream",
                currentStreamId = "stream",
                message = "stopped",
                fallbackMessage = "unknown",
            )
        )
    }

    @Test
    fun blankStopMessageUsesFallback() {
        assertEquals(
            P2pStreamingState.Error("unknown"),
            unexpectedStreamStopError(
                requestId = 0L,
                eventStreamId = "stream",
                currentStreamId = "stream",
                message = "  ",
                fallbackMessage = "unknown",
            ),
        )
    }

    @Test
    fun globalCachePressureDoesNotBecomeTerminalError() {
        assertNull(
            unexpectedTorrentError(
                requestId = 0L,
                eventTorrentId = null,
                currentTorrentId = "torrent",
                message = "disk cache budget is exceeded by protected torrent data",
                fallbackMessage = "unknown",
            )
        )
    }

    @Test
    fun matchingUnsolicitedTorrentFailureBecomesTerminalError() {
        assertEquals(
            P2pStreamingState.Error("file write failed"),
            unexpectedTorrentError(
                requestId = 0L,
                eventTorrentId = "torrent",
                currentTorrentId = "torrent",
                message = "file write failed",
                fallbackMessage = "unknown",
            ),
        )
    }

    @Test
    fun commandAndStaleTorrentFailuresAreIgnored() {
        assertNull(
            unexpectedTorrentError(
                requestId = 9L,
                eventTorrentId = "torrent",
                currentTorrentId = "torrent",
                message = "failed",
                fallbackMessage = "unknown",
            )
        )
        assertNull(
            unexpectedTorrentError(
                requestId = 0L,
                eventTorrentId = "old-torrent",
                currentTorrentId = "torrent",
                message = "failed",
                fallbackMessage = "unknown",
            )
        )
    }

    @Test
    fun nestedPayloadMovesToTheEnginePayloadDirectory() {
        val cacheDirectory = Files.createTempDirectory("nuvio-engine-cache-").toFile()
        try {
            val legacy = File(cacheDirectory, "payload/payload/$TORRENT_ID").apply { mkdirs() }
            File(legacy, "video.mkv").writeText("cached")

            migrateNestedPayloadDirectory(cacheDirectory)

            assertEquals("cached", File(cacheDirectory, "payload/$TORRENT_ID/video.mkv").readText())
            assertFalse(File(cacheDirectory, "payload/payload").exists())
        } finally {
            cacheDirectory.deleteRecursively()
        }
    }

    @Test
    fun nestedPayloadNeverReplacesCurrentPayload() {
        val cacheDirectory = Files.createTempDirectory("nuvio-engine-cache-").toFile()
        try {
            val current = File(cacheDirectory, "payload/$TORRENT_ID").apply { mkdirs() }
            File(current, "video.mkv").writeText("current")
            val legacy = File(cacheDirectory, "payload/payload/$TORRENT_ID").apply { mkdirs() }
            File(legacy, "video.mkv").writeText("stale")

            migrateNestedPayloadDirectory(cacheDirectory)

            assertEquals("current", File(current, "video.mkv").readText())
            assertFalse(File(cacheDirectory, "payload/payload").exists())
        } finally {
            cacheDirectory.deleteRecursively()
        }
    }

    @Test
    fun missingNestedPayloadLeavesCacheUntouched() {
        val cacheDirectory = Files.createTempDirectory("nuvio-engine-cache-").toFile()
        try {
            migrateNestedPayloadDirectory(cacheDirectory)

            assertTrue(cacheDirectory.listFiles().isNullOrEmpty())
        } finally {
            cacheDirectory.deleteRecursively()
        }
    }

    @Test
    fun pruneStalePayloadsKeepsAtMostTwoRecentTorrentsAndCleansOrphanResume() {
        val cacheDirectory = Files.createTempDirectory("nuvio-engine-cache-").toFile()
        val stateDirectory = Files.createTempDirectory("nuvio-engine-state-").toFile()
        try {
            val nowMs = 1_750_000_000_000L
            val hourMs = 60L * 60L * 1000L
            val resumeDir = File(stateDirectory, "nuvio-engine-state/resume").apply { mkdirs() }
            val dhtFile = File(stateDirectory, "nuvio-engine-state/session.dht").apply { writeText("dht") }

            fun createTorrent(id: String, ageHours: Long): File {
                val dir = File(cacheDirectory, "payload/$id").apply { mkdirs() }
                val media = File(dir, "video.mkv").apply { writeText(id) }
                val ts = nowMs - ageHours * hourMs
                media.setLastModified(ts)
                dir.setLastModified(ts)
                File(resumeDir, "$id.resume").writeText("resume-$id")
                return dir
            }

            val recent1 = createTorrent("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", 1)
            val recent2 = createTorrent("bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb", 4)
            val recent3Excess = createTorrent("cccccccccccccccccccccccccccccccccccccccc", 8)
            val staleOld = createTorrent("dddddddddddddddddddddddddddddddddddddddd", 36)

            val removed = pruneStaleP2pPayloads(
                cacheDirectory = cacheDirectory,
                stateDirectory = stateDirectory,
                maxRecentTorrents = 2,
                maxAgeMs = 24L * hourMs,
                nowMs = nowMs,
            )

            assertEquals(2, removed)
            assertTrue(recent1.exists())
            assertTrue(recent2.exists())
            assertFalse(recent3Excess.exists())
            assertFalse(staleOld.exists())
            assertTrue(File(resumeDir, "${recent1.name}.resume").exists())
            assertTrue(File(resumeDir, "${recent2.name}.resume").exists())
            assertFalse(File(resumeDir, "${recent3Excess.name}.resume").exists())
            assertFalse(File(resumeDir, "${staleOld.name}.resume").exists())
            assertTrue(dhtFile.exists())
        } finally {
            cacheDirectory.deleteRecursively()
            stateDirectory.deleteRecursively()
        }
    }

    @Test
    fun pruneStalePayloadsRemovesAllWhenMaxRecentIsZero() {
        val cacheDirectory = Files.createTempDirectory("nuvio-engine-cache-").toFile()
        try {
            val nowMs = 1_750_000_000_000L
            val dir = File(cacheDirectory, "payload/$TORRENT_ID").apply { mkdirs() }
            File(dir, "video.mkv").apply {
                writeText("recent")
                setLastModified(nowMs - 1_000L)
            }
            dir.setLastModified(nowMs - 1_000L)

            val removed = pruneStaleP2pPayloads(
                cacheDirectory = cacheDirectory,
                maxRecentTorrents = 0,
                maxAgeMs = P2P_PRUNE_MAX_AGE_MS,
                nowMs = nowMs,
            )

            assertEquals(1, removed)
            assertFalse(dir.exists())
        } finally {
            cacheDirectory.deleteRecursively()
        }
    }

    private companion object {
        const val TORRENT_ID = "0123456789abcdef0123456789abcdef01234567"
    }
}
