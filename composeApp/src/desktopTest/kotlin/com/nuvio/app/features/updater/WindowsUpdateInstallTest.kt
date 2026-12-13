package com.nuvio.app.features.updater

import java.io.File
import java.nio.charset.StandardCharsets
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WindowsUpdateInstallTest {

    @Test
    fun `msi update uses hidden powershell with passive msiexec and automatic relaunch`() {
        val msiFile = File("C:\\Users\\Joao's PC\\AppData\\Local\\BestCine\\updates\\BestCine-Windows-x64-1.1.27.msi")
        val exePath = "C:\\Program Files\\BestCine\\BestCine.exe"

        val command = windowsInstallerCommand(
            updateFile = msiFile,
            appExecutablePath = exePath,
            currentPid = 4321L,
            powerShellExecutable = "C:\\Windows\\System32\\WindowsPowerShell\\v1.0\\powershell.exe",
        )

        assertEquals("C:\\Windows\\System32\\WindowsPowerShell\\v1.0\\powershell.exe", command[0])
        assertTrue("-WindowStyle" in command)
        assertTrue("Hidden" in command)
        assertTrue("-EncodedCommand" in command)

        val encoded = command.last()
        val decoded = String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_16LE)

        assertTrue(decoded.contains("Joao''s PC"))
        assertTrue(decoded.contains("Get-Process -Id 4321"))
        assertTrue(decoded.contains("'/i', \$msiArg, '/passive', '/norestart'"))
        assertTrue(decoded.contains("Start-Process -FilePath \$exe"))
        assertTrue(decoded.contains("elseif (\$code -ne 1602)"))
    }

    @Test
    fun `msi script skips pid wait loop when pid is zero`() {
        val script = windowsMsiUpdateScript(
            msiPath = "C:\\temp\\BestCine.msi",
            appExecutablePath = null,
            currentPid = 0L,
        )
        assertFalse(script.contains("Get-Process -Id"))
        assertTrue(script.contains("Join-Path \$env:ProgramFiles 'BestCine\\BestCine.exe'"))
    }

    @Test
    fun `exe update launches executable directly without powershell wrapper`() {
        val exeInstaller = File("C:\\temp\\BestCine-Setup.exe")
        assertEquals(listOf(exeInstaller.absolutePath), windowsInstallerCommand(exeInstaller))
    }

    @Test
    fun `windowsLauncherPathFrom prefers jpackage path and ignores java exe`() {
        assertEquals(
            "C:\\Program Files\\BestCine\\BestCine.exe",
            windowsLauncherPathFrom(
                jpackageAppPath = "C:\\Program Files\\BestCine\\BestCine.exe",
                processCommand = "C:\\Program Files\\Java\\bin\\javaw.exe",
            ),
        )
        assertNull(
            windowsLauncherPathFrom(
                jpackageAppPath = null,
                processCommand = "C:\\Program Files\\Java\\bin\\javaw.exe",
            ),
        )
        assertEquals(
            "C:\\Custom\\BestCine.exe",
            windowsLauncherPathFrom(
                jpackageAppPath = null,
                processCommand = "C:\\Custom\\BestCine.exe",
            ),
        )
    }
}
