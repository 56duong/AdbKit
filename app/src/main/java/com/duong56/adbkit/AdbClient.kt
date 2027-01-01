package com.duong56.adbkit

import android.content.Context
import android.util.Base64
import android.util.Log
import com.duong56.adbkit.adblib.AdbBase64
import com.duong56.adbkit.adblib.AdbConnection
import com.duong56.adbkit.adblib.AdbCrypto
import com.duong56.adbkit.adblib.AdbProtocol
import com.duong56.adbkit.adblib.AdbStream
import java.io.IOException
import java.io.InputStream
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Timer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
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

    /**
     * Splits "host" or "host:port" (IPv6 with a port: "[::1]:5555").
     * The port defaults to 5555.
     */
    private fun parseAddress(address: String): Pair<String, Int> {
        val text = address.trim()
        val match = Regex("""^\[(.+)\](?::(.*))?$|^([^:]*):([^:]*)$""").find(text)
            ?: return text to 5555 // no port, or a bare IPv6 address
        val (v6Host, v6Port, host, port) = match.destructured
        val portText = if (v6Host.isNotEmpty()) v6Port else port
        val number = if (portText.isEmpty()) 5555 else portText.toIntOrNull()
        require(number != null && number in 1..65535) { "Invalid port: $portText" }
        return v6Host.ifEmpty { host }.trim() to number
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

                val (address, port) = parseAddress(host)
                socket.connect(InetSocketAddress(address, port), 5_000)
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

    /** Types text into the focused field. Not echoed to the console, as it may be a password. */
    fun sendText(text: String, onDone: (String) -> Unit) {
        // "input text" reads %s as a space, so a literal "%s" is sent in two parts
        val command = text.split(Regex("(?<=%)(?=s)")).joinToString("; ") { part ->
            val quoted = part.replace(" ", "%s").replace("'", "'\\''")
            "input text '$quoted' 2>&1"
        }
        runCommandWithOutput(command) { onDone(it.trim()) }
    }

    fun setBrightness(value: Int) {
        runCommand("settings put system screen_brightness $value")
    }

    fun setVolume(stream: Int, value: Int) {
        val args = "volume --stream $stream --set $value"
        // Newer Android has no "media" command; older versions may need it
        runCommand("cmd media_session $args || media $args")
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
                runCommandWithOutput("pm list packages -d") { outd ->
                    val disabled = outd.lines().filter { it.startsWith("package:") }
                        .map { it.removePrefix("package:").trim() }.toSet()
                    val apps = (thirdParty + system).map { pkg ->
                        val name = pkg.split(".").lastOrNull()
                            ?.replaceFirstChar { it.uppercase() } ?: pkg
                        AppInfo(pkg, name, isSystem = pkg in system && pkg !in thirdParty,
                            isDisabled = pkg in disabled)
                    }.distinctBy { it.packageName }.sortedBy { it.displayName }
                    callback(apps)
                }
            }
        }
    }

    fun setAppEnabled(packageName: String, enabled: Boolean, onResult: (Boolean, String) -> Unit) {
        val action = if (enabled) "enable" else "disable-user --user 0"
        runCommandWithOutput("pm $action $packageName 2>&1") { output ->
            onResult(output.contains("new state:"), output.trim().ifEmpty { "No response from device" })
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
                val downloader = exec("which curl 2>/dev/null || which wget 2>/dev/null")
                    .lines().first()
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
                val downloadOutput = exec(downloadCmd)

                val fileSize = exec("stat -c%s '$tmpPath' 2>/dev/null || wc -c < '$tmpPath' 2>/dev/null")
                    .toLongOrNull() ?: 0L

                if (fileSize < 10_000) {
                    runCommandWithOutput("rm -f '$tmpPath'") {}
                    onResult(false, "Download failed or file too small (${fileSize}B).\n$downloadOutput")
                    return@Thread
                }

                onProgress("Downloaded ${formatBytes(fileSize)}. Installing…")

                val installOutput = exec("pm install -r -t '$tmpPath' 2>&1")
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
            try {
                push(inputStream, remoteTmp) { transferred ->
                    val pct = if (fileSize > 0) "  (${transferred * 100 / fileSize}%)" else ""
                    val total = if (fileSize > 0) formatBytes(fileSize) else "?"
                    onProgress(transferred, fileSize, "Pushing… ${formatBytes(transferred)} / $total$pct")
                }
                val transferred = fileSize.coerceAtLeast(0)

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
                runCommandWithOutput("rm -f '$remoteTmp'") {}
                Log.e("ADB", "installApkFromStream error: ${e.message}")
                onResult(false, "Error: ${e.message}")
            } finally {
                try { inputStream.close() } catch (_: Exception) {}
            }
        }.start()
    }

    // ─── File transfer ────────────────────────────────────────────────────────

    /** Copies a file to the connected device. [onResult] gets null on success, or the error. */
    fun sendFile(
        inputStream: InputStream,
        remotePath: String,
        onProgress: (Long) -> Unit,
        onResult: (String?) -> Unit
    ) {
        Thread {
            try {
                inputStream.use { push(it, remotePath, onProgress) }
                onResult(null)
            } catch (e: Exception) {
                Log.e("ADB", "sendFile error: ${e.message}")
                onResult(e.message ?: "Transfer failed")
            }
        }.start()
    }

    /** Writes a file through the ADB sync protocol. Throws if it fails. */
    private fun push(input: InputStream, remotePath: String, onSent: (Long) -> Unit) {
        val conn = connection ?: throw IOException("Not connected")
        val stream = conn.open("sync:")
        fun packet(id: String, value: Int, payload: ByteArray = ByteArray(0), length: Int = payload.size) =
            ByteBuffer.allocate(8 + length)
                .order(ByteOrder.LITTLE_ENDIAN)
                .put(id.toByteArray())
                .putInt(value)
                .put(payload, 0, length)
                .array()
        try {
            // "<path>,<mode>", where 33188 is a regular file with rw-r--r--
            val target = "$remotePath,33188".toByteArray(Charsets.UTF_8)
            stream.write(packet("SEND", target.size, target))

            // A packet must fit the payload limit, including the 8-byte "DATA" header
            val maxPayload = minOf(conn.getMaxData(), AdbProtocol.CONNECT_MAXDATA)
            val buffer = ByteArray(maxPayload - 8)
            var sent = 0L
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                stream.write(packet("DATA", read, buffer, read))
                sent += read
                onSent(sent)
            }

            stream.write(packet("DONE", (System.currentTimeMillis() / 1000).toInt()))
            val response = stream.read()
            val text = String(response, Charsets.UTF_8)
            if (!text.startsWith("OKAY")) {
                val reason = if (response.size > 8) String(response, 8, response.size - 8) else text
                throw IOException("Push failed: $reason")
            }
        } finally {
            try { stream.close() } catch (_: Exception) {}
        }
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

    /** Runs a command and waits for its output. Never call this on the main thread. */
    private fun exec(command: String): String {
        val done = CountDownLatch(1)
        var output = ""
        runCommandWithOutput(command) { output = it; done.countDown() }
        done.await()
        return output.trim()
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

    /** Asks the device to reply. Waits up to 5 seconds, so never call this on the main thread. */
    fun isAlive(): Boolean {
        val done = CountDownLatch(1)
        var reply = ""
        runCommandWithOutput("echo ok") { reply = it; done.countDown() }
        return done.await(5, TimeUnit.SECONDS) && reply.trim() == "ok"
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
    val isSystem: Boolean = false,
    val isDisabled: Boolean = false
)