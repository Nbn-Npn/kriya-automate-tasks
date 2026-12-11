package com.automatetasks.app.runtime.privilege

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import com.automatetasks.app.core.model.PrivilegeLevel
import java.io.File

data class CommandResult(
    val success: Boolean,
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val executedTier: PrivilegeLevel,
)

interface PrivilegeEscalator {
    fun executeCommand(command: String): CommandResult
    fun modifySecureSetting(key: String, value: String): Boolean
    fun getExecutionPrivilegeLevel(): PrivilegeLevel
}

class PrivilegeManager(
    private val context: Context? = null,
    private val isAccessibilityActiveProvider: () -> Boolean = { false },
) : PrivilegeEscalator {

    fun isRootAvailable(): Boolean {
        for (path in SU_CANDIDATE_PATHS) {
            val binary = try {
                File(path)
            } catch (_: SecurityException) {
                continue
            }
            val executable = try {
                binary.exists() && binary.isFile && binary.canExecute()
            } catch (_: SecurityException) {
                false
            }
            if (executable) return true
        }

        val pathEnv = System.getenv("PATH").orEmpty()
        if (pathEnv.isNotBlank()) {
            for (dir in pathEnv.split(File.pathSeparatorChar)) {
                if (dir.isBlank()) continue
                val executable = try {
                    val candidate = File(dir, "su")
                    candidate.exists() && candidate.isFile && candidate.canExecute()
                } catch (_: SecurityException) {
                    false
                }
                if (executable) return true
            }
        }
        return false
    }

    fun isShizukuAuthorized(): Boolean = try {
        val shizukuClass = Class.forName(SHIZUKU_CLASS_NAME)
        val pingBinder = shizukuClass.getMethod("pingBinder")
        val binderAlive = (pingBinder.invoke(null) as? Boolean) == true
        if (!binderAlive) {
            false
        } else {
            val checkSelfPermission = shizukuClass.getMethod("checkSelfPermission")
            (checkSelfPermission.invoke(null) as? Int) == PackageManager.PERMISSION_GRANTED
        }
    } catch (_: Throwable) {
        false
    }

    fun hasWriteSecureSettingsPermission(): Boolean {
        val appContext = context ?: return false
        return try {
            appContext.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) ==
                PackageManager.PERMISSION_GRANTED
        } catch (_: Throwable) {
            false
        }
    }

    fun isAccessibilityEnabled(): Boolean = try {
        isAccessibilityActiveProvider()
    } catch (_: Throwable) {
        false
    }

    override fun getExecutionPrivilegeLevel(): PrivilegeLevel = when {
        isRootAvailable() -> PrivilegeLevel.SUPERUSER_ROOT
        isShizukuAuthorized() -> PrivilegeLevel.SHIZUKU_ADB_SHELL
        hasWriteSecureSettingsPermission() -> PrivilegeLevel.WRITE_SECURE_SETTINGS
        isAccessibilityEnabled() -> PrivilegeLevel.ACCESSIBILITY_SERVICE
        else -> PrivilegeLevel.STANDARD_SANDBOX
    }

    override fun executeCommand(command: String): CommandResult {
        val tier = getExecutionPrivilegeLevel()
        if (command.isBlank()) {
            return CommandResult(
                success = false,
                exitCode = -1,
                stdout = "",
                stderr = "Command must not be blank",
                executedTier = tier,
            )
        }

        val processResult = when (tier) {
            PrivilegeLevel.SUPERUSER_ROOT -> runSystemProcess(listOf("su", "-c", command), tier)
            PrivilegeLevel.SHIZUKU_ADB_SHELL -> runShizukuProcess(command)
                ?: runSystemProcess(listOf("sh", "-c", command), PrivilegeLevel.STANDARD_SANDBOX)
            PrivilegeLevel.WRITE_SECURE_SETTINGS,
            PrivilegeLevel.ACCESSIBILITY_SERVICE,
            PrivilegeLevel.STANDARD_SANDBOX -> runSystemProcess(listOf("sh", "-c", command), tier)
        }
        return processResult
    }

    override fun modifySecureSetting(key: String, value: String): Boolean {
        if (key.isBlank()) return false

        if (hasWriteSecureSettingsPermission() && context != null) {
            val wroteDirect = try {
                Settings.Secure.putString(context.contentResolver, key, value)
            } catch (_: Throwable) {
                false
            }
            if (wroteDirect) return true
        }

        if (isRootAvailable() || isShizukuAuthorized()) {
            val result = executeCommand("settings put secure ${shellQuote(key)} ${shellQuote(value)}")
            return result.success
        }

        return false
    }

    fun containsRefusalOutput(output: String): Boolean {
        if (output.isEmpty()) return false
        return REFUSAL_MARKERS.any { marker -> output.contains(marker, ignoreCase = true) }
    }

    private fun runSystemProcess(cmd: List<String>, tier: PrivilegeLevel): CommandResult {
        return try {
            val process = ProcessBuilder(cmd).start()
            collectProcessResult(process, tier)
        } catch (t: Throwable) {
            CommandResult(
                success = false,
                exitCode = -1,
                stdout = "",
                stderr = t.message ?: t.javaClass.simpleName,
                executedTier = tier,
            )
        }
    }

    private fun runShizukuProcess(command: String): CommandResult? {
        return try {
            val shizukuClass = Class.forName(SHIZUKU_CLASS_NAME)
            val newProcess = shizukuClass.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java,
            ).apply { isAccessible = true }

            val process = newProcess.invoke(
                null,
                arrayOf("sh", "-c", command),
                null,
                null,
            ) as? Process ?: return null

            collectProcessResult(process, PrivilegeLevel.SHIZUKU_ADB_SHELL)
        } catch (_: Throwable) {
            null
        }
    }

    private fun collectProcessResult(process: Process, tier: PrivilegeLevel): CommandResult {
        var stdout = ""
        var stderr = ""
        val outReader = Thread {
            stdout = try {
                process.inputStream.bufferedReader().use { it.readText() }
            } catch (_: Throwable) {
                ""
            }
        }
        val errReader = Thread {
            stderr = try {
                process.errorStream.bufferedReader().use { it.readText() }
            } catch (_: Throwable) {
                ""
            }
        }

        outReader.start()
        errReader.start()
        val exitCode = process.waitFor()
        outReader.join()
        errReader.join()

        val refused = containsRefusalOutput(stdout) || containsRefusalOutput(stderr)
        return CommandResult(
            success = exitCode == 0 && !refused,
            exitCode = exitCode,
            stdout = stdout,
            stderr = stderr,
            executedTier = tier,
        )
    }

    private fun shellQuote(arg: String): String =
        "'" + arg.replace("'", "'\"'\"'") + "'"

    companion object {
        private const val SHIZUKU_CLASS_NAME = "rikka.shizuku.Shizuku"

        private val REFUSAL_MARKERS = listOf(
            "Permission Denial",
            "SecurityException",
            "Can't find service",
        )

        private val SU_CANDIDATE_PATHS = listOf(
            "/system/bin/su",
            "/system/xbin/su",
            "/sbin/su",
            "/su/bin/su",
            "/system/sd/xbin/su",
            "/data/local/xbin/su",
            "/data/local/bin/su",
            "/data/local/su",
            "/vendor/bin/su",
            "/magisk/.core/bin/su",
        )
    }
}
