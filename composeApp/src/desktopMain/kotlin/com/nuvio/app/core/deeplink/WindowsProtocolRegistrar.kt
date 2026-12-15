package com.nuvio.app.core.deeplink

import co.touchlab.kermit.Logger
import com.nuvio.app.core.storage.DesktopStorage
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.Base64
import kotlin.concurrent.thread

internal object WindowsProtocolRegistrar {
    private val log = Logger.withTag("WindowsProtocol")
    private const val BRIDGE_FILE_NAME = "deeplink-bridge.txt"

    @Volatile
    private var serverSocket: ServerSocket? = null

    fun registerProtocolAsync() {
        if (!isWindows()) return
        val exePath = resolveCurrentExecutablePath() ?: return
        thread(start = true, isDaemon = true, name = "bestcine-protocol-reg") {
            runCatching {
                registerProtocolInRegistry(exePath)
            }.onFailure { err ->
                log.w(err) { "Falha ao registrar protocolo bestcine:// no Windows" }
            }
        }
    }

    internal fun buildRegistryScript(exePath: String): String {
        val escapedExe = exePath.replace("'", "''")
        return """
            ${'$'}ErrorActionPreference = 'Stop'
            ${'$'}exe = '$escapedExe'
            ${'$'}base = [Microsoft.Win32.Registry]::CurrentUser.CreateSubKey('Software\Classes\bestcine')
            try {
                ${'$'}base.SetValue('', 'URL:BestCine Protocol', [Microsoft.Win32.RegistryValueKind]::String)
                ${'$'}base.SetValue('URL Protocol', '', [Microsoft.Win32.RegistryValueKind]::String)
            } finally {
                ${'$'}base.Close()
            }
            ${'$'}icon = [Microsoft.Win32.Registry]::CurrentUser.CreateSubKey('Software\Classes\bestcine\DefaultIcon')
            try {
                ${'$'}icon.SetValue('', '"' + ${'$'}exe + '",0', [Microsoft.Win32.RegistryValueKind]::String)
            } finally {
                ${'$'}icon.Close()
            }
            ${'$'}cmd = [Microsoft.Win32.Registry]::CurrentUser.CreateSubKey('Software\Classes\bestcine\shell\open\command')
            try {
                ${'$'}cmd.SetValue('', '"' + ${'$'}exe + '" "%1"', [Microsoft.Win32.RegistryValueKind]::String)
            } finally {
                ${'$'}cmd.Close()
            }
        """.trimIndent()
    }

    private fun registerProtocolInRegistry(exePath: String) {
        val script = buildRegistryScript(exePath)
        val encoded = Base64.getEncoder().encodeToString(script.toByteArray(Charsets.UTF_16LE))
        val proc = ProcessBuilder(
            "powershell.exe",
            "-NoProfile",
            "-NonInteractive",
            "-WindowStyle",
            "Hidden",
            "-EncodedCommand",
            encoded,
        )
            .redirectErrorStream(true)
            .start()
        val output = proc.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val exitCode = proc.waitFor()
        if (exitCode != 0) {
            error("PowerShell registry write exited with code $exitCode: ${output.trim()}")
        }
    }

    /**
     * If another BestCine instance is already running and this launch received a deep-link URL,
     * forwards the URL to the existing instance and returns true so this process can exit cleanly.
     */
    fun forwardToRunningInstanceIfAny(urls: List<String>): Boolean {
        if (!isWindows() || urls.isEmpty()) return false
        val bridgeFile = bridgeInfoFile()
        if (!bridgeFile.exists()) return false
        val parts = runCatching { bridgeFile.readText(Charsets.UTF_8).trim().split("|") }.getOrNull() ?: return false
        if (parts.size != 2) return false
        val port = parts[0].toIntOrNull()?.takeIf { it in 1024..65535 } ?: return false
        val token = parts[1].takeIf { it.length >= 16 } ?: return false

        return runCatching {
            Socket(InetAddress.getLoopbackAddress(), port).use { socket ->
                socket.soTimeout = 1500
                val writer = socket.getOutputStream().bufferedWriter(Charsets.UTF_8)
                urls.forEach { url ->
                    writer.write("$token $url\n")
                }
                writer.flush()
                runCatching { socket.shutdownOutput() }
                val ack = socket.getInputStream().bufferedReader(Charsets.UTF_8).readLine()
                ack == "OK"
            }
        }.getOrDefault(false)
    }

    fun startBridgeListener(onDeepLinkReceived: (String) -> Unit) {
        if (!isWindows() || serverSocket != null) return
        runCatching {
            val socket = ServerSocket(0, 8, InetAddress.getLoopbackAddress())
            val token = generateSessionToken()
            serverSocket = socket
            val file = bridgeInfoFile()
            file.parentFile?.mkdirs()
            file.writeText("${socket.localPort}|$token", Charsets.UTF_8)
            Runtime.getRuntime().addShutdownHook(
                Thread {
                    runCatching { socket.close() }
                    runCatching { file.delete() }
                },
            )
            thread(start = true, isDaemon = true, name = "bestcine-deeplink-bridge") {
                while (!socket.isClosed) {
                    val client = runCatching { socket.accept() }.getOrNull() ?: break
                    runCatching {
                        client.use { conn ->
                            conn.soTimeout = 1500
                            val reader = conn.getInputStream().bufferedReader(Charsets.UTF_8)
                            val writer = conn.getOutputStream().bufferedWriter(Charsets.UTF_8)
                            var accepted = false
                            while (true) {
                                val line = reader.readLine() ?: break
                                if (line.startsWith("$token ")) {
                                    val url = line.removePrefix("$token ").trim()
                                    if (url.isNotEmpty()) {
                                        accepted = true
                                        onDeepLinkReceived(url)
                                    }
                                }
                            }
                            if (accepted) {
                                writer.write("OK\n")
                                writer.flush()
                            }
                        }
                    }
                }
            }
        }.onFailure { err ->
            log.w(err) { "Falha ao iniciar listener local de deep-link" }
        }
    }

    private fun resolveCurrentExecutablePath(): String? {
        val raw = runCatching { ProcessHandle.current().info().command().orElse(null) }.getOrNull()
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: return null
        val file = File(raw)
        if (!file.exists()) return null
        // Never register java.exe / javaw.exe during dev or unit tests
        return if (file.name.equals("BestCine.exe", ignoreCase = true)) file.absolutePath else null
    }

    private fun bridgeInfoFile(): File =
        DesktopStorage.rootDir.resolve(BRIDGE_FILE_NAME).toFile()

    private fun generateSessionToken(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { b -> ((b.toInt() and 0xFF) + 0x100).toString(16).substring(1) }
    }

    private fun isWindows(): Boolean =
        System.getProperty("os.name").orEmpty().contains("win", ignoreCase = true)
}
