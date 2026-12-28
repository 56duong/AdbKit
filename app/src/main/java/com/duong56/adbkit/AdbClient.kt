package com.duong56.adbkit

import android.content.Context
import android.util.Base64
import android.util.Log
import com.duong56.adbkit.adblib.AdbBase64
import com.duong56.adbkit.adblib.AdbConnection
import com.duong56.adbkit.adblib.AdbCrypto
import com.duong56.adbkit.adblib.AdbStream
import java.io.InputStream
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Timer
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.schedule

class AdbClient {

    private var connection: AdbConnection? = null
    private var shell: AdbStream? = null
    private var outputListener: ((String) -> Unit)? = null

    fun setOutputListener(listener: (String) -> Unit) {
        outputListener = listener
    }

    fun connect(context: Context, host: String, onResult: (Boolean, String) -> Unit) {
        Thread {
            val socket = Socket()
            try {
                val priv = File(context.filesDir, "priv.key")
                val pub  = File(context.filesDir, "pub.key")

                val crypto = if (priv.exists() && pub.exists()) {
                    AdbCrypto.loadAdbKeyPair(base64(), priv, pub)
                } else {
                    val c = AdbCrypto.generateAdbKeyPair(base64())
                    c.saveAdbKeyPair(priv, pub)
                    c
                }

                socket.connect(InetSocketAddress(host, 5555), 5_000)
                val conn = AdbConnection.create(socket, crypto)
                connection = conn

                // Give up if the handshake stalls (10 s leaves time to tap "Allow" on the device)
                val watchdog = Timer()
                watchdog.schedule(10_000L) { socket.close() }
                try {
                    conn.connect()
                } finally {
                    watchdog.cancel()
                }

                Log.d("ADB", "Connected + Shell opened")
                onResult(true, "Connected to $host")
            } catch (e: Exception) {
                try { socket.close() } catch (_: Exception) {}
                Log.e("ADB", "Connect failed: ${e.message}")
                onResult(false, e.message ?: "Connection failed")
            }
        }.start()
    }

    fun sendKey(key: Int) { runCommand("input keyevent $key") }

    fun runCommand(command: String) {
        Thread {
            try {
                val cmdStream = connection?.open("shell:$command")
                if (cmdStream == null) {
                    outputListener?.invoke("$ $command\n(not connected)\n\n")
                    return@Thread
                }

                outputListener?.invoke("$ $command\n")

                try {
                    while (true) {
                        val data = cmdStream.read()
                        if (data.isEmpty()) break
                        outputListener?.invoke(String(data, Charsets.UTF_8))
                    }
                } catch (e: Exception) {
                    // stream closed / EOF — normal for one-shot exec
                }

                try { cmdStream.close() } catch (_: Exception) {}
                outputListener?.invoke("\n")
            } catch (e: Exception) {
                Log.e("ADB", "Command failed: ${e.message}")
                outputListener?.invoke("Error: ${e.message}\n")
            }
        }.start()
    }

    fun runShell(command: String) = runCommand(command)

    /** Streams logcat until the returned function is called or the connection drops. */
    fun startLogcat(onLine: (String) -> Unit, onEnd: (String?) -> Unit): () -> Unit {
        val stopped = AtomicBoolean(false)
        val stream = AtomicReference<AdbStream?>()
        Thread {
            var error: String? = null
            try {
                val s = connection?.open("shell:logcat -v threadtime -T 1000") ?: throw IllegalStateException("Not connected")
                stream.set(s)
                if (stopped.get()) s.close()
                val line = java.io.ByteArrayOutputStream()
                while (!stopped.get()) {
                    for (b in s.read()) {
                        if (b == '\n'.code.toByte()) {
                            onLine(line.toString("UTF-8").trimEnd('\r'))
                            line.reset()
                        } else line.write(b.toInt())
                    }
                }
            } catch (e: Exception) {
                error = e.message
            }
            try { stream.get()?.close() } catch (_: Exception) {}
            onEnd(if (stopped.get()) null else error)
        }.start()
        return {
            stopped.set(true)
            // close() writes to the socket, so keep it off the main thread
            Thread { try { stream.get()?.close() } catch (_: Exception) {} }.start()
        }
    }

    fun setBrightness(value: Int) {
        runCommand("settings put system screen_brightness $value")
    }

    fun setVolume(stream: Int, value: Int) {
        runCommand("media volume --stream $stream --set $value")
    }

    // ─── App listing ─────────────────────────────────────────────────────────

    fun listApps(callback: (List<AppInfo>) -> Unit) = listAppsDetailed(callback)

    fun listAppsDetailed(callback: (List<AppInfo>) -> Unit) {
        val thirdParty = mutableSetOf<String>()
        val system     = mutableSetOf<String>()
        runCommandWithOutput("pm list packages -3") { out3 ->
            out3.lines().filter { it.startsWith("package:") }
                .forEach { thirdParty.add(it.removePrefix("package:").trim()) }
            runCommandWithOutput("pm list packages -s") { outs ->
                outs.lines().filter { it.startsWith("package:") }
                    .forEach { system.add(it.removePrefix("package:").trim()) }
                val apps = (thirdParty + system).map { pkg ->
                    val name = pkg.split(".").lastOrNull()
                        ?.replaceFirstChar { it.uppercase() } ?: pkg
                    AppInfo(pkg, name, isSystem = pkg in system && pkg !in thirdParty)
                }.distinctBy { it.packageName }.sortedBy { it.displayName }
                callback(apps)
            }
        }
    }

    // ─── Device info ─────────────────────────────────────────────────────────

    fun getDeviceInfo(callback: (Map<String, String>) -> Unit) {
        runCommandWithOutput(
            "echo MODEL:\$(getprop ro.product.model);" +
                    "echo BRAND:\$(getprop ro.product.brand);" +
                    "echo ANDROID:\$(getprop ro.build.version.release);" +
                    "echo SDK:\$(getprop ro.build.version.sdk);" +
                    "echo BUILD:\$(getprop ro.build.display.id);" +
                    "echo SERIAL:\$(getprop ro.serialno);" +
                    "echo BOARD:\$(getprop ro.product.board);" +
                    "echo CPU_ABI:\$(getprop ro.product.cpu.abi);" +
                    "echo TOTAL_RAM:\$(cat /proc/meminfo | grep MemTotal | awk '{print \$2}');" +
                    "echo FREE_RAM:\$(cat /proc/meminfo | grep MemAvailable | awk '{print \$2}');" +
                    "echo STORAGE:\$(df /data | tail -1 | awk '{print \$2}');" +
                    "echo FREE_STORAGE:\$(df /data | tail -1 | awk '{print \$4}');" +
                    "echo UPTIME:\$(uptime | sed 's/.*up //' | sed 's/,.*//');" +
                    "echo RESOLUTION:\$(wm size | awk '{print \$3}');" +
                    "echo DENSITY:\$(wm density | awk '{print \$3}');" +
                    "echo BATTERY:\$(dumpsys battery | grep level | awk '{print \$2}');" +
                    "echo BATTERY_STATUS:\$(dumpsys battery | grep status | head -1 | awk '{print \$2}');" +
                    "echo IP:\$(ip addr show wlan0 | grep 'inet ' | awk '{print \$2}');" +
                    "echo WIFI_SSID:\$(dumpsys wifi | grep 'mWifiInfo' | grep -o 'SSID: [^,]*' | head -1);"
        ) { output ->
            val map = mutableMapOf<String, String>()
            output.lines().forEach { line ->
                val idx = line.indexOf(':')
                if (idx > 0) {
                    val key   = line.substring(0, idx).trim()
                    val value = line.substring(idx + 1).trim()
                    if (value.isNotEmpty()) map[key] = value
                }
            }
            callback(map)
        }
    }

    // ─── Install APK from URL (device downloads it itself) ───────────────────

    fun installApkFromUrl(
        url: String,
        onProgress: (String) -> Unit,
        onResult: (Boolean, String) -> Unit
    ) {
        Thread {
            val tmpPath = "/data/local/tmp/install_tmp_${System.currentTimeMillis()}.apk"
            try {
                onProgress("Checking download tools on device...")
                var downloader = ""
                runCommandWithOutput("which curl 2>/dev/null || which wget 2>/dev/null") { out ->
                    downloader = out.trim().lines().firstOrNull { it.isNotBlank() } ?: ""
                }
                if (downloader.isEmpty()) {
                    onProgress("No download tools found. Switching to ADB install…")

                    // fallback: download APK on phone instead
                    val apkBytes = java.net.URL(url).openStream()

                    installApkFromStream(
                        inputStream = apkBytes,
                        fileName = "remote.apk",
                        fileSize = -1,
                        onProgress = { _, _, msg -> onProgress(msg) },
                        onResult = onResult
                    )
                    return@Thread
                }

                onProgress("Downloading APK to device…\n$url")
                val downloadCmd = if (downloader.contains("curl")) {
                    "curl -L -o '$tmpPath' '$url' 2>&1"
                } else {
                    "wget -O '$tmpPath' '$url' 2>&1"
                }
                var downloadOutput = ""
                runCommandWithOutput(downloadCmd) { out -> downloadOutput = out.trim() }

                var fileSize = 0L
                runCommandWithOutput(
                    "stat -c%s '$tmpPath' 2>/dev/null || wc -c < '$tmpPath' 2>/dev/null"
                ) { out -> fileSize = out.trim().toLongOrNull() ?: 0L }

                if (fileSize < 10_000) {
                    runCommandWithOutput("rm -f '$tmpPath'") {}
                    onResult(false, "Download failed or file too small (${fileSize}B).\n$downloadOutput")
                    return@Thread
                }

                onProgress("Downloaded ${formatBytes(fileSize)}. Installing…")

                var installOutput = ""
                runCommandWithOutput("pm install -r -t '$tmpPath' 2>&1") { out ->
                    installOutput = out.trim()
                }
                runCommandWithOutput("rm -f '$tmpPath'") {}

                val success = installOutput.contains("Success", ignoreCase = true)
                onResult(
                    success,
                    if (success) "Installed successfully!" else "Install failed:\n$installOutput"
                )
            } catch (e: Exception) {
                runCommandWithOutput("rm -f '$tmpPath'") {}
                Log.e("ADB", "installApkFromUrl error: ${e.message}")
                onResult(false, "Error: ${e.message}")
            }
        }.start()
    }

    // ─── Install APK from local file (push then install) ─────────────────────

    /**
     * Pushes [inputStream] (an APK file from the controller device) to the
     * target device via the ADB sync protocol, then runs pm install on it.
     *
     * [fileName]   – used only for display/logging
     * [fileSize]   – total bytes, used for progress calculation (-1 if unknown)
     * [onProgress] – called with (bytesTransferred, totalBytes, statusMessage)
     * [onResult]   – called once at the end with (success, message)
     */
    fun installApkFromStream(
        inputStream: InputStream,
        fileName: String,
        fileSize: Long,
        onProgress: (Long, Long, String) -> Unit,
        onResult: (Boolean, String) -> Unit
    ) {
        Thread {
            val remoteTmp = "/data/local/tmp/push_install_${System.currentTimeMillis()}.apk"
            var syncStream: AdbStream? = null
            try {
                val conn = connection
                    ?: return@Thread onResult(false, "Not connected")

                // ── 1. Open the sync service ──────────────────────────────
                onProgress(0, fileSize, "Opening sync channel…")
                syncStream = conn.open("sync:")

                // ── 2. Send SEND request ──────────────────────────────────
                // Protocol: "SEND" + 4-byte LE length of the argument string
                // Argument: "<remote_path>,<mode>"
                val arg       = "$remoteTmp,33188"   // 33188 = 0100644 octal = regular file rw-r--r--
                val argBytes  = arg.toByteArray(Charsets.UTF_8)
                val sendHdr   = ByteBuffer.allocate(8 + argBytes.size)
                    .order(ByteOrder.LITTLE_ENDIAN)
                    .put("SEND".toByteArray())
                    .putInt(argBytes.size)
                    .put(argBytes)
                syncStream.write(sendHdr.array())

                // ── 3. Stream file data in DATA chunks (max 64 KB each) ───
                val maxData = conn.getMaxData()
                val chunkSize = minOf(maxData - 64, 4096)
                val buf       = ByteArray(chunkSize)
                var transferred = 0L
                var read: Int

                onProgress(0, fileSize, "Pushing ${formatBytes(fileSize)} to device…")

                while (inputStream.read(buf).also { read = it } != -1) {
                    // ADB sync DATA packet format:
                    // [4 bytes: "DATA"] + [4 bytes: payload size (LE)] + [payload bytes]
                    val packet = ByteBuffer.allocate(8 + read)
                        .order(ByteOrder.LITTLE_ENDIAN)
                        .put("DATA".toByteArray())
                        .putInt(read)
                        .put(buf, 0, read)

                    syncStream.write(packet.array())

                    transferred += read
                    val pct = if (fileSize > 0) transferred * 100 / fileSize else -1
                    onProgress(
                        transferred, fileSize,
                        "Pushing… ${formatBytes(transferred)} / ${if (fileSize > 0) formatBytes(fileSize) else "?"}" +
                                if (pct >= 0) "  ($pct%)" else ""
                    )
                }

                // ── 4. Send DONE with mtime (seconds since epoch) ─────────
                val mtime = (System.currentTimeMillis() / 1000).toInt()
                val doneMsg = ByteBuffer.allocate(8)
                    .order(ByteOrder.LITTLE_ENDIAN)
                    .put("DONE".toByteArray())
                    .putInt(mtime)
                syncStream.write(doneMsg.array())
                val resp = syncStream.read()

                // ── 5. Read OKAY / FAIL response ──────────────────────────
                onProgress(transferred, fileSize, "Waiting for device confirmation…")
                val respStr = String(resp, Charsets.UTF_8)
                if (!respStr.startsWith("OKAY")) {
                    val errMsg = if (resp.size > 8) String(resp, 8, resp.size - 8) else respStr
                    try { syncStream?.close() } catch (_: Exception) {}
                    syncStream = null
                    runCommandWithOutput("rm -f '$remoteTmp'") {}
                    onResult(false, "Push failed: $errMsg")
                    return@Thread
                }

                try { syncStream?.close() } catch (_: Exception) {}
                syncStream = null

                // ── 6. Run pm install ─────────────────────────
                onProgress(transferred, fileSize, "Push complete! Running pm install…")
                runCommandWithOutput(
                    "pm install -r $remoteTmp 2>&1"
                ) { out ->
                    val success = out.contains("Success", true)
                    runCommandWithOutput("rm -f '$remoteTmp'") {}
                    onResult(
                        success,
                        if (success) "Installed successfully"
                        else "Install failed:\n$out"
                    )
                }
            } catch (e: Exception) {
                try { syncStream?.close() } catch (_: Exception) {}
                runCommandWithOutput("rm -f '$remoteTmp'") {}
                Log.e("ADB", "installApkFromStream error: ${e.message}")
                onResult(false, "Error: ${e.message}")
            } finally {
                try { inputStream.close() } catch (_: Exception) {}
            }
        }.start()
    }

    // ─── Generic output helpers ───────────────────────────────────────────────

    fun runCommandWithOutput(command: String, callback: (String) -> Unit) {
        Thread {
            try {
                val cmdStream = connection?.open("shell:$command")
                if (cmdStream == null) {
                    callback("")
                    return@Thread
                }

                val sb = StringBuilder()
                try {
                    while (true) {
                        val data = cmdStream.read()
                        if (data.isEmpty()) {
                            break
                        }

                        val text = String(data, Charsets.UTF_8)
                        sb.append(text)
                    }
                } catch (e: Exception) {
                }

                try {
                    cmdStream.close()
                } catch (_: Exception) {
                }

                callback(sb.toString())

            } catch (e: Exception) {
                Log.e("ADB", "Command output failed", e)
                callback("")
            }
        }.start()
    }

    fun formatBytes(bytes: Long): String = when {
        bytes >= 1_000_000 -> "%.1f MB".format(bytes / 1_000_000.0)
        bytes >= 1_000     -> "%.0f KB".format(bytes / 1_000.0)
        else               -> "$bytes B"
    }

    // ─── Connection management ────────────────────────────────────────────────

    fun disconnect() {
        try {
            shell?.close()
            connection?.close()
            shell = null
            connection = null
            Log.d("ADB", "Disconnected")
        } catch (e: Exception) {
            Log.e("ADB", "Disconnect error: ${e.message}")
        }
    }

    fun isConnected() = connection != null && shell != null && !shell!!.isClosed

    private fun base64(): AdbBase64 =
        AdbBase64 { data ->
            Base64.encodeToString(
                data,
                Base64.NO_WRAP
            )
        }
}

data class AppInfo(
    val packageName: String,
    val displayName: String,
    val isSystem: Boolean = false
)