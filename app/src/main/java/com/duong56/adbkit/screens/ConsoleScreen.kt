package com.duong56.adbkit.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import com.duong56.adbkit.*
import com.duong56.adbkit.components.DisconnectedHint
import com.duong56.adbkit.components.InputTextStyle
import com.duong56.adbkit.components.ScreenHeader
import com.duong56.adbkit.ui.theme.*
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.delay

data class LogEntry(val time: String, val pid: Int, val level: Char, val tag: String, val message: String)

// threadtime format: date time pid tid level tag: message
private val logPattern = Regex("""^\S+\s+(\S+)\s+(\d+)\s+\d+\s+([VDIWEF])\s+(.*?)\s*: (.*)$""")

private fun parseLog(line: String): LogEntry {
    val m = logPattern.find(line) ?: return LogEntry("", 0, 'V', "", line)
    val (time, pid, level, tag, message) = m.destructured
    return LogEntry(time, pid.toInt(), level[0], tag, message)
}

class ConsoleState {
    var logcatMode by mutableStateOf(false)
    var wrap by mutableStateOf(true)
    val history = mutableStateListOf<String>()
    val lines = mutableStateListOf<LogEntry>()
    /** Process ID to package name on the connected device. */
    val packages = HashMap<Int, String>()
    private val latestPackages = AtomicReference<Map<Int, String>?>()
    var running by mutableStateOf(false)
        private set
    var level by mutableStateOf('V')
    var query by mutableStateOf("")
    var version by mutableStateOf(0)
        private set

    /** Shell output, one entry per line. The last entry may still be incomplete. */
    val shell = mutableStateListOf<String>()
    var shellVersion by mutableStateOf(0)
        private set
    private val shellPending = ConcurrentLinkedQueue<String>()

    private val pending = ConcurrentLinkedQueue<String>()
    private var stopStream: (() -> Unit)? = null
    private var session = 0

    fun start(adbClient: AdbClient) {
        val id = ++session
        clear()
        packages.clear()
        latestPackages.set(null)
        running = true
        stopStream = adbClient.startLogcat(
            onLine = { if (id == session) pending.add(it) },
            onEnd = { error ->
                if (id == session) {
                    if (error != null) pending.add("W/Adbkit: logcat stopped: $error")
                    running = false
                }
            }
        )
    }

    /** Safe to call from any thread. */
    fun appendShell(output: String) {
        shellPending.add(output)
    }

    fun clearShell() {
        shellPending.clear()
        shell.clear()
        shellVersion++
    }

    private fun flushShell() {
        if (shellPending.isEmpty()) return
        val text = generateSequence { shellPending.poll() }.joinToString("")
        val parts = text.split('\n').map { it.trimEnd('\r') }
        // Continue the last line, as output can arrive split in the middle of a line
        val first = (shell.removeLastOrNull() ?: "") + parts.first()
        shell.addAll(listOf(first) + parts.drop(1))
        if (shell.size > MAX_SHELL_LINES) shell.removeRange(0, shell.size - MAX_SHELL_LINES)
        shellVersion++
    }

    fun refreshPackages(adbClient: AdbClient) {
        val id = session
        adbClient.runCommandWithOutput("ps -A") { output ->
            val found = output.lines().mapNotNull { row ->
                val parts = row.trim().split(Regex("\\s+"))
                parts.getOrNull(1)?.toIntOrNull()?.let { it to parts.last() }
            }.toMap()
            if (id == session) latestPackages.set(found)
        }
    }

    fun stop() {
        stopStream?.invoke()
        running = false
    }

    fun clear() {
        pending.clear()
        lines.clear()
        version++
    }

    /** Moves new lines to the screen in one batch. */
    fun flush() {
        flushShell()
        val found = latestPackages.getAndSet(null)
        // Old entries are kept so logs from a closed app can still be filtered
        val changed = found != null && found.count { packages.put(it.key, it.value) != it.value } > 0
        if (pending.isEmpty() && !changed) return
        val batch = generateSequence { pending.poll() }.take(5000).map(::parseLog).toList()
        lines.addAll(batch)
        if (lines.size > 5000) lines.removeRange(0, lines.size - 5000)
        version++
    }
}

private const val MAX_SHELL_LINES = 10_000
private const val LEVELS = "VDIWE"
private val levelNames = listOf("Verbose", "Debug", "Info", "Warn", "Error")

private val quickCommands = listOf(
    "getprop ro.build.version.release" to "Android",
    "df -h" to "Disk",
    "free -h" to "Memory",
    "uptime" to "Uptime",
    "ip addr show wlan0" to "IP",
    "top -n 1 -b" to "Top",
    "ps -A" to "Processes",
    "netstat -an" to "Network",
    "ls /sdcard/" to "Files",
)

@Composable
fun ConsoleScreen(
    adbClient: AdbClient,
    isConnected: Boolean,
    state: ConsoleState
) {
    if (!isConnected) {
        Column(
            modifier = Modifier.fillMaxSize().background(Bg).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ScreenHeader(title = "Console")
            DisconnectedHint()
        }
        return
    }

    Column(
        modifier = Modifier.fillMaxSize().background(Bg).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Toggle("Shell", !state.logcatMode) { state.logcatMode = false }
            Toggle("Logcat", state.logcatMode) { state.logcatMode = true }
            Spacer(Modifier.weight(1f))
            Toggle("Wrap", state.wrap) { state.wrap = !state.wrap }
            val clipboard = LocalClipboardManager.current
            IconButton(onClick = {
                val text = if (state.logcatMode)
                    state.lines.joinToString("\n") { "${it.time} ${it.level}/${it.tag}: ${it.message}" }
                else state.shell.joinToString("\n")
                // A very large clipboard can crash the app, so keep the latest part
                clipboard.setText(AnnotatedString(text.takeLast(100_000)))
            }) {
                Icon(Icons.Default.ContentCopy, "Copy all", tint = TextSecondary)
            }
            IconButton(onClick = { if (state.logcatMode) state.clear() else state.clearShell() }) {
                Icon(Icons.Default.DeleteSweep, "Clear", tint = TextSecondary)
            }
        }
        if (state.logcatMode) LogcatPane(adbClient, state) else ShellPane(adbClient, state)
    }
}

@Composable
private fun Toggle(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text,
        color = if (selected) Accent else TextSecondary,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) AccentGlow else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    )
}

private fun Modifier.panel() = this
    .fillMaxWidth()
    .clip(RoundedCornerShape(10.dp))
    .background(Color(0xFF060810))
    .border(1.dp, Border, RoundedCornerShape(10.dp))

private val mono = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp)

@Composable
private fun ColumnScope.ShellPane(adbClient: AdbClient, state: ConsoleState) {
    var command by remember { mutableStateOf("") }
    var showHistory by remember { mutableStateOf(false) }
    var follow by remember { mutableStateOf(true) }
    val listState = rememberLazyListState()
    val horizontal = rememberScrollState()

    fun run(cmd: String) {
        if (cmd.isBlank()) return
        state.history.remove(cmd)
        state.history.add(0, cmd)
        follow = true
        adbClient.runCommand(cmd)
        command = ""
    }

    // Scrolling up pauses auto-scroll; returning to the bottom resumes it
    LaunchedEffect(listState.isScrollInProgress) {
        if (!listState.isScrollInProgress) follow = !listState.canScrollForward
    }
    LaunchedEffect(state.shellVersion) {
        if (follow && state.shell.isNotEmpty()) listState.scrollToItem(state.shell.lastIndex)
    }

    Box(
        Modifier.weight(1f).panel()
            .then(if (state.wrap) Modifier else Modifier.horizontalScroll(horizontal))
    ) {
        SelectionContainer {
            LazyColumn(
                state = listState,
                modifier = (if (state.wrap) Modifier.fillMaxWidth() else Modifier.width(1400.dp))
                    .fillMaxHeight()
                    .padding(8.dp)
            ) {
                if (state.shell.isEmpty()) {
                    item { Text("Run a command to see its output here.", style = mono, color = TextDim) }
                }
                items(state.shell.size) { index ->
                    Text(state.shell[index], style = mono, color = AccentSuccess, softWrap = state.wrap)
                }
            }
        }
    }

    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        quickCommands.forEach { (cmd, label) -> Toggle(label, false) { run(cmd) } }
    }

    Input(
        value = command,
        onValueChange = { command = it },
        hint = "Enter shell command...",
        onDone = { run(command) }
    ) {
        Box {
            IconButton(onClick = { showHistory = true }, enabled = state.history.isNotEmpty()) {
                Icon(Icons.Default.History, "History", tint = TextSecondary)
            }
            DropdownMenu(expanded = showHistory, onDismissRequest = { showHistory = false }) {
                state.history.take(20).forEach { old ->
                    DropdownMenuItem(
                        text = { Text(old, style = mono) },
                        onClick = { command = old; showHistory = false }
                    )
                }
            }
        }
        IconButton(onClick = { run(command) }) { Icon(Icons.Default.Send, "Run", tint = Accent) }
    }
}

@Composable
private fun ColumnScope.LogcatPane(adbClient: AdbClient, state: ConsoleState) {
    var showLevels by remember { mutableStateOf(false) }
    var follow by remember { mutableStateOf(true) }
    val listState = rememberLazyListState()
    val horizontal = rememberScrollState()

    val shown = remember(state.version, state.level, state.query) {
        val min = LEVELS.indexOf(state.level)
        val words = state.query.trim().split(" ").filter { it.isNotEmpty() }
        state.lines.filter { entry ->
            (if (entry.level == 'F') 4 else LEVELS.indexOf(entry.level)) >= min && words.all { word ->
                when {
                    word.startsWith("package:") ->
                        state.packages[entry.pid]?.contains(word.removePrefix("package:"), true) == true
                    word.startsWith("tag:") -> entry.tag.contains(word.removePrefix("tag:"), true)
                    else -> entry.message.contains(word, true) || entry.tag.contains(word, true)
                }
            }
        }
    }

    LaunchedEffect(state.running) {
        while (state.running) {
            state.refreshPackages(adbClient)
            delay(3000)
        }
    }

    // Scrolling up pauses auto-scroll; returning to the bottom resumes it
    LaunchedEffect(listState.isScrollInProgress) {
        if (!listState.isScrollInProgress) follow = !listState.canScrollForward
    }
    LaunchedEffect(shown) {
        if (follow && shown.isNotEmpty()) listState.scrollToItem(shown.lastIndex)
    }

    Box(
        Modifier.weight(1f).panel()
            .then(if (state.wrap) Modifier else Modifier.horizontalScroll(horizontal))
    ) {
        SelectionContainer {
            LazyColumn(
                state = listState,
                modifier = (if (state.wrap) Modifier.fillMaxWidth() else Modifier.width(1400.dp))
                    .fillMaxHeight()
                    .padding(8.dp)
            ) {
                itemsIndexed(shown) { index, entry ->
                    val previous = shown.getOrNull(index - 1)
                    LogRow(
                        entry,
                        state.packages[entry.pid],
                        showHeader = previous == null || previous.pid != entry.pid || previous.tag != entry.tag,
                        wrap = state.wrap
                    )
                }
            }
        }
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Toggle(if (state.running) "Stop" else "Start", true) {
            if (state.running) state.stop() else { follow = true; state.start(adbClient) }
        }
        Box {
            Toggle(levelNames[LEVELS.indexOf(state.level)], false) { showLevels = true }
            DropdownMenu(expanded = showLevels, onDismissRequest = { showLevels = false }) {
                levelNames.forEachIndexed { i, name ->
                    DropdownMenuItem(
                        text = { Text(name) },
                        onClick = { state.level = LEVELS[i]; showLevels = false }
                    )
                }
            }
        }
        Spacer(Modifier.width(6.dp))
        Input(state.query, { state.query = it }, "package:  tag:  or text", {})
    }
}

@Composable
private fun LogRow(entry: LogEntry, packageName: String?, showHeader: Boolean, wrap: Boolean) {
    val color = when (entry.level) {
        'E', 'F' -> AccentDanger
        'W' -> AccentWarn
        'I' -> AccentSuccess
        'D' -> Accent
        else -> TextSecondary
    }
    Column(Modifier.padding(top = if (showHeader) 8.dp else 2.dp)) {
        if (showHeader && entry.tag.isNotEmpty()) {
            Text(
                "${entry.tag}  ${packageName ?: "pid ${entry.pid}"}",
                style = mono, color = TextDim, maxLines = 1
            )
        }
        Row {
            Text(
                entry.level.toString(),
                style = mono, fontWeight = FontWeight.Bold, color = Bg,
                modifier = Modifier.background(color).padding(horizontal = 4.dp)
            )
            Spacer(Modifier.width(6.dp))
            Column {
                Text(
                    entry.message, style = mono, softWrap = wrap,
                    color = if (entry.level in "EFW") color else TextPrimary
                )
                if (showHeader) Text(entry.time, style = mono.copy(fontSize = 9.sp), color = TextDim)
            }
        }
    }
}

@Composable
private fun Input(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    onDone: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Row(
        modifier = Modifier.panel().heightIn(min = 44.dp).padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.weight(1f),
            textStyle = InputTextStyle.copy(color = TextPrimary),
            cursorBrush = SolidColor(Accent),
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, autoCorrect = false),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            decorationBox = { inner ->
                if (value.isEmpty()) Text(hint, style = InputTextStyle, color = TextDim)
                inner()
            }
        )
        actions()
    }
}

// Helper extension to add a bottom border only
fun Modifier.border(bottomBorder: Dp, color: Color): Modifier = this.then(
    Modifier.drawWithContent {
        drawContent()
        drawLine(
            color = color,
            start = androidx.compose.ui.geometry.Offset(0f, size.height),
            end = androidx.compose.ui.geometry.Offset(size.width, size.height),
            strokeWidth = bottomBorder.toPx()
        )
    }
)