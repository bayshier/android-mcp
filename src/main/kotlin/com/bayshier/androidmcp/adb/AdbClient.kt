package com.bayshier.androidmcp.adb

import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Thin wrapper around the adb binary. No client libraries, no Appium —
 * a device agent only ever needs well-formed adb invocations and honest
 * process handling.
 */
class AdbClient(adbPath: String? = null) {

    val adb: String = adbPath
        ?: listOfNotNull(
            System.getenv("ANDROID_HOME"),
            System.getenv("ANDROID_SDK_ROOT"),
        ).map { "$it/platform-tools/adb" }
            .firstOrNull { File(it).canExecute() }
        ?: sequenceOf(
            "${System.getProperty("user.home")}/Library/Android/sdk/platform-tools/adb",
            "/usr/local/bin/adb",
            "/opt/homebrew/bin/adb",
        ).firstOrNull { File(it).canExecute() }
        ?: "adb" // last resort: PATH

    data class Result(
        val exitCode: Int,
        val stdout: String,
        val stderr: String,
        /** Raw bytes for binary invocations (e.g. exec-out screencap). */
        val bytes: ByteArray? = null,
    ) {
        val ok get() = exitCode == 0
        fun require(): String {
            if (!ok) error("adb failed (exit $exitCode): ${stderr.ifBlank { stdout }.take(300)}")
            return stdout
        }
    }

    fun run(vararg args: String, timeoutSec: Long = 30, binary: Boolean = false): Result {
        val cmd = mutableListOf(adb) + args
        val proc = ProcessBuilder(cmd).start()
        val bytes = proc.inputStream.readBytes()
        val err = proc.errorStream.bufferedReader().readText()
        proc.waitFor(timeoutSec, TimeUnit.SECONDS) || run {
            proc.destroyForcibly()
            error("adb timed out after ${timeoutCode(timeoutSec)}s: ${args.joinToString(" ")}")
        }
        return if (binary) {
            Result(proc.exitValue(), "", err, bytes)
        } else {
            Result(proc.exitValue(), String(bytes), err)
        }
    }

    private fun timeoutCode(s: Long) = s

    // ---- Devices -------------------------------------------------------

    data class Device(val serial: String, val state: String, val description: String) {
        val ready get() = state == "device"
    }

    fun devices(): List<Device> =
        run("devices", "-l").require().lineSequence()
            .filter { it.isNotBlank() && !it.startsWith("List of devices") }
            .map { line ->
                val parts = line.trim().split(Regex("\\s+"))
                Device(
                    serial = parts[0],
                    state = parts.getOrNull(1) ?: "unknown",
                    description = parts.drop(2).joinToString(" ") { it.substringAfter(":") }
                        .replace("product:", "").replace("model:", "model=").trim(),
                )
            }
            .toList()

    fun requireDevice(serial: String?): String {
        val devs = devices()
        if (devs.isEmpty()) error("没有发现任何 Android 设备（检查 USB 调试 / adb devices）")
        return when {
            serial != null -> devs.firstOrNull { it.serial == serial }?.takeIf { it.ready }
                ?.serial ?: error("设备 $serial 不存在或未就绪: ${devs.joinToString { "${it.serial}(${it.state})" }}")
            devs.count { it.ready } == 1 -> devs.first { it.ready }.serial
            else -> error("发现多台设备，请指定 serial: ${devs.joinToString { it.serial }}")
        }
    }

    fun shell(serial: String, vararg cmd: String): String =
        run("-s", serial, "shell", *cmd).require()

    fun shellBytes(serial: String, vararg cmd: String): ByteArray =
        run("-s", serial, "exec-out", *cmd, binary = true).let {
            if (!it.ok) error("adb exec-out failed: ${it.stderr.take(200)}")
            it.bytes ?: error("adb exec-out returned no bytes")
        }
}
