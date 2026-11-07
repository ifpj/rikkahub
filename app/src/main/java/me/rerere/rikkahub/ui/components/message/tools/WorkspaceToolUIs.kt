package me.rerere.rikkahub.ui.components.message.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import me.rerere.ai.ui.DiffMetadata
import me.rerere.ai.ui.UIMessagePart
import me.rerere.ai.ui.metadataAs
import me.rerere.common.http.jsonObjectOrNull
import me.rerere.rikkahub.ui.components.richtext.CodeHighlightText
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ComputerTerminal01
import me.rerere.hugeicons.stroke.FileAdd
import me.rerere.hugeicons.stroke.FileEdit
import me.rerere.hugeicons.stroke.FileView
import me.rerere.rikkahub.service.BackgroundShellManager
import me.rerere.rikkahub.service.BackgroundShellStatus
import me.rerere.rikkahub.ui.components.ai.BackgroundTaskLog
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.ai.tools.SHELL_TERMINAL_OUTPUT_METADATA_KEY
import me.rerere.rikkahub.ui.components.richtext.HighlightCodeBlock
import me.rerere.rikkahub.ui.modifier.shimmer
import me.rerere.rikkahub.utils.generateUnifiedDiff
import me.rerere.rikkahub.utils.jsonPrimitiveOrNull
import me.rerere.ui.richtext.DiffAddedColor
import me.rerere.ui.richtext.DiffRemovedColor
import me.rerere.ui.richtext.DiffView
import me.rerere.ui.richtext.parseDiffStats
import org.koin.compose.koinInject

/**
 * 工作空间编辑文件: 摘要显示增删统计与精简 diff, 详情为完整 diff view
 */
object EditFileToolUI : ToolUIRenderer {
    private const val SUMMARY_MAX_LINES = 10

    override val toolName: String = "workspace_edit_file"

    override fun icon(context: ToolUIContext): ImageVector = HugeIcons.FileEdit

    @Composable
    override fun title(context: ToolUIContext): String {
        val path = context.arguments.getStringContent("path")
        return if (path != null) stringResource(R.string.tool_ui_edit_file, path) else stringResource(R.string.tool_ui_edit_file_default)
    }

    /**
     * 执行后读取输出部件 metadata 中的全文件 diff;
     * 未执行 (如等待审批) 时基于入参的 old_text/new_text 片段生成预览 diff
     */
    private fun diffOf(context: ToolUIContext): String? {
        if (context.tool.isExecuted) {
            return context.tool.output.firstOrNull()?.metadataAs<DiffMetadata>()?.diff
        }
        val path = context.arguments.getStringContent("path") ?: return null
        val oldText = context.arguments.getStringContent("old_text") ?: return null
        val newText = context.arguments.getStringContent("new_text") ?: return null
        return generateUnifiedDiff(oldText, newText, path)
    }

    override fun hasSummary(context: ToolUIContext): Boolean = diffOf(context) != null

    @Composable
    override fun Summary(context: ToolUIContext) {
        val diff = remember(context) { diffOf(context) } ?: return
        val stats = remember(diff) { parseDiffStats(diff) }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "+${stats.additions}",
                style = MaterialTheme.typography.labelSmall,
                color = DiffAddedColor,
            )
            Text(
                text = "-${stats.deletions}",
                style = MaterialTheme.typography.labelSmall,
                color = DiffRemovedColor,
            )
        }
        DiffView(
            diff = diff,
            modifier = Modifier.fillMaxWidth(),
            maxLines = SUMMARY_MAX_LINES,
            showFileHeader = false,
        )
    }

    @Composable
    override fun Preview(context: ToolUIContext, onDismissRequest: () -> Unit) {
        val diff = remember(context) { diffOf(context) }
        if (diff == null) {
            DefaultToolPreview(context = context)
            return
        }
        val stats = remember(diff) { parseDiffStats(diff) }
        Column(
            modifier = Modifier
                .fillMaxHeight(0.8f)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = context.arguments.getStringContent("path") ?: toolName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "+${stats.additions}",
                    style = MaterialTheme.typography.labelMedium,
                    color = DiffAddedColor,
                )
                Text(
                    text = "-${stats.deletions}",
                    style = MaterialTheme.typography.labelMedium,
                    color = DiffRemovedColor,
                )
            }
            DiffView(
                diff = diff,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * 工作空间读取文件: 摘要显示内容首部预览, 详情为带语法高亮的完整内容
 */
object ReadFileToolUI : ToolUIRenderer {
    override val toolName: String = "workspace_read_file"

    override fun icon(context: ToolUIContext): ImageVector = HugeIcons.FileView

    @Composable
    override fun title(context: ToolUIContext): String {
        val path = context.arguments.getStringContent("path")
        return if (path != null) stringResource(R.string.tool_ui_read_file, path) else stringResource(R.string.tool_ui_read_file_default)
    }

    /** 已执行时从输出 JSON 读取文件内容 */
    private fun textOf(context: ToolUIContext): String? =
        context.content.getStringContent("text")

    override fun hasSummary(context: ToolUIContext): Boolean = textOf(context) != null

    @Composable
    override fun Summary(context: ToolUIContext) {
        val text = remember(context) { textOf(context) } ?: return
        FileContentSummary(
            text = text,
            path = context.arguments.getStringContent("path"),
            loading = context.loading,
        )
    }

    @Composable
    override fun Preview(context: ToolUIContext, onDismissRequest: () -> Unit) {
        val text = remember(context) { textOf(context) }
        if (text == null) {
            DefaultToolPreview(context = context)
            return
        }
        FileContentPreview(path = context.arguments.getStringContent("path"), code = text)
    }
}

/**
 * 工作空间写入文件: 内容取自入参 (未执行也可预览), 摘要为内容首部, 详情为完整内容
 */
object WriteFileToolUI : ToolUIRenderer {
    override val toolName: String = "workspace_write_file"

    override fun icon(context: ToolUIContext): ImageVector = HugeIcons.FileAdd

    @Composable
    override fun title(context: ToolUIContext): String {
        val path = context.arguments.getStringContent("path")
        return if (path != null) stringResource(R.string.tool_ui_write_file, path) else stringResource(R.string.tool_ui_write_file_default)
    }

    private fun textOf(context: ToolUIContext): String? =
        context.arguments.getStringContent("text")

    override fun hasSummary(context: ToolUIContext): Boolean = textOf(context) != null

    @Composable
    override fun Summary(context: ToolUIContext) {
        val text = remember(context) { textOf(context) } ?: return
        FileContentSummary(
            text = text,
            path = context.arguments.getStringContent("path"),
            loading = context.loading,
        )
    }

    @Composable
    override fun Preview(context: ToolUIContext, onDismissRequest: () -> Unit) {
        val text = remember(context) { textOf(context) }
        if (text == null) {
            DefaultToolPreview(context = context)
            return
        }
        FileContentPreview(path = context.arguments.getStringContent("path"), code = text)
    }
}

/** 内联摘要: 按扩展名语法高亮展示文件内容首部若干行 */
@Composable
private fun FileContentSummary(text: String, path: String?, loading: Boolean) {
    val preview = remember(text) {
        text.lineSequence().take(FILE_SUMMARY_MAX_LINES).joinToString("\n")
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .shimmer(isLoading = loading),
    ) {
        CodeHighlightText(
            code = preview,
            language = languageOf(path),
            fontSize = 11.sp,
            lineHeight = 14.sp,
            maxLines = FILE_SUMMARY_MAX_LINES,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** BottomSheet 详情: 文件路径 + 按扩展名语法高亮的完整内容 */
@Composable
private fun FileContentPreview(path: String?, code: String) {
    Column(
        modifier = Modifier
            .fillMaxHeight(0.8f)
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = path ?: stringResource(R.string.tool_ui_file),
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
        HighlightCodeBlock(
            code = code,
            language = languageOf(path),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * 工作空间执行 Shell: 摘要显示退出状态与最新输出, 详情为命令 + stdout/stderr
 */
object ShellToolUI : ToolUIRenderer {
    private const val TITLE_MAX_CHARS = 40
    private const val SUMMARY_MAX_LINES = 8
    private const val SUMMARY_COMMAND_MAX_LINES = 3

    private fun descriptionOf(context: ToolUIContext): String? =
        context.arguments.getStringContent("description")?.trim()?.takeIf { it.isNotEmpty() }

    override val toolName: String = "workspace_exec_command"

    override fun icon(context: ToolUIContext): ImageVector = HugeIcons.ComputerTerminal01

    @Composable
    override fun title(context: ToolUIContext): String {
        descriptionOf(context)?.let { return it }
        val command = context.arguments.getStringContent("command")
        if (command == null) {
            val action = when {
                context.arguments.getStringContent("chars")?.isNotEmpty() == true -> "input"
                context.arguments.boolean("interrupt") == true -> "interrupt"
                context.arguments.boolean("close_stdin") == true -> "eof"
                context.arguments.boolean("terminate") == true -> "terminate"
                else -> "poll"
            }
            val sessionId = context.arguments.getStringContent("session_id").orEmpty().take(8)
            return "${stringResource(R.string.tool_ui_shell_default)}: $action $sessionId"
        }
        val preview = command.replace("\n", " ").trim()
        val truncated = if (preview.length > TITLE_MAX_CHARS) preview.take(TITLE_MAX_CHARS) + "…" else preview
        return stringResource(R.string.tool_ui_shell, truncated)
    }

    // 标题换成 description 后命令要在摘要里露出来, 等待审批时用户才看得到要执行什么
    override fun hasSummary(context: ToolUIContext): Boolean =
        context.content?.let { it.jsonObjectOrNull?.containsKey("stdout") == true || it.getStringContent("task_id") != null } == true || descriptionOf(context) != null

    @Composable
    override fun Summary(context: ToolUIContext) {
        val content = context.content
        val command = context.arguments.getStringContent("command")?.trim()
            .takeIf { descriptionOf(context) != null && !it.isNullOrEmpty() }
        val plainOutput = remember(content) {
            listOf(content?.getStringContent("stdout"), content?.getStringContent("stderr"))
                .filterNot { it.isNullOrBlank() }
                .joinToString("\n")
                .trim()
        }
        val terminalOutput = remember(context.tool.output) { context.shellTerminalOutput() }
        val displayOutput = (terminalOutput ?: plainOutput).lastTerminalLines(SUMMARY_MAX_LINES)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (command != null) {
                Text(
                    text = command,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    maxLines = SUMMARY_COMMAND_MAX_LINES,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (content != null) content?.let { ShellExitStatus(it, MaterialTheme.typography.labelSmall) }
            if (combined.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.small)
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                        .shimmer(isLoading = context.loading),
                ) {
                    AnsiTerminalText(
                        text = displayOutput,
                        maxLines = SUMMARY_MAX_LINES,
                    )
                }
            }
        }
    }

    @Composable
    override fun Preview(context: ToolUIContext, onDismissRequest: () -> Unit) {
        val content = context.content
        if (content == null || (content.jsonObjectOrNull?.containsKey("stdout") != true && content.getStringContent("task_id") == null)) {
            DefaultToolPreview(context = context)
            return
        }
        val command = context.arguments.getStringContent("command")
        val workdir = context.arguments.getStringContent("workdir")
        val sessionId = context.arguments.getStringContent("session_id")
            ?: content.getStringContent("session_id")
            ?: content.getStringContent("sessionId") // Older conversation history
        val stdout = content.getStringContent("stdout").orEmpty()
        val stderr = content.getStringContent("stderr").orEmpty()
        val terminalOutput = remember(context.tool.output) { context.shellTerminalOutput() }
        Column(
            modifier = Modifier
                .fillMaxHeight(0.8f)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = descriptionOf(context) ?: stringResource(R.string.tool_ui_shell_default),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                ShellExitStatus(content, MaterialTheme.typography.labelMedium)
            }
            HighlightCodeBlock(
                code = when {
                    command == null -> "session: ${sessionId.orEmpty()}"
                    workdir.isNullOrBlank() -> command
                    else -> "# workdir: $workdir\n$command"
                },
                language = if (command == null) "plaintext" else "bash",
                modifier = Modifier.fillMaxWidth(),
            )
            content.getStringContent("task_id")?.let { BackgroundTaskPreviewLog(it) }
            if (!terminalOutput.isNullOrEmpty()) {
                Text(text = "terminal", style = MaterialTheme.typography.labelMedium)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.small)
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .padding(8.dp),
                ) {
                    AnsiTerminalText(text = terminalOutput)
                }
            } else if (stdout.isNotEmpty()) {
                Text(text = "stdout", style = MaterialTheme.typography.labelMedium)
                HighlightCodeBlock(
                    code = stdout,
                    language = "plaintext",
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (stderr.isNotEmpty() && terminalOutput.isNullOrEmpty()) {
                Text(
                    text = "stderr",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                HighlightCodeBlock(
                    code = stderr,
                    language = "plaintext",
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

private fun String.lastTerminalLines(maxLines: Int): String =
    trimEnd('\r', '\n').lineSequence().toList().takeLast(maxLines).joinToString("\n")

private fun ToolUIContext.shellTerminalOutput(): String? =
    tool.output.filterIsInstance<UIMessagePart.Text>()
        .firstOrNull()
        ?.metadata
        ?.get(SHELL_TERMINAL_OUTPUT_METADATA_KEY)
        ?.jsonPrimitiveOrNull
        ?.contentOrNull

@Composable
private fun AnsiTerminalText(
    text: String,
    maxLines: Int = Int.MAX_VALUE,
) {
    val defaultColor = MaterialTheme.colorScheme.onSurface
    val annotated = remember(text, defaultColor) { text.parseAnsiTerminalText(defaultColor) }
    Text(
        text = annotated,
        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
        fontSize = 11.sp,
        lineHeight = 14.sp,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

private data class AnsiStyleState(
    var foreground: Color,
    var background: Color = Color.Unspecified,
    var bold: Boolean = false,
)

private fun String.parseAnsiTerminalText(defaultColor: Color): AnnotatedString {
    val result = AnnotatedString.Builder()
    val state = AnsiStyleState(foreground = defaultColor)
    var index = 0
    var segmentStart = 0

    fun appendSegment(end: Int) {
        if (end <= segmentStart) return
        val segment = substring(segmentStart, end)
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace("\b", "")
        result.pushStyle(
            SpanStyle(
                color = state.foreground,
                background = state.background,
                fontWeight = if (state.bold) FontWeight.Bold else FontWeight.Normal,
            )
        )
        result.append(segment)
        result.pop()
    }

    while (index < length) {
        if (this[index] != '\u001B') {
            index++
            continue
        }
        appendSegment(index)
        if (getOrNull(index + 1) == '[') {
            val end = (index + 2 until length).firstOrNull { this[it] in '@'..'~' }
            if (end == null) {
                segmentStart = length
                break
            }
            if (this[end] == 'm') {
                applyAnsiSgr(substring(index + 2, end), state, defaultColor)
            }
            index = end + 1
        } else if (getOrNull(index + 1) == ']') {
            val bellEnd = indexOf('\u0007', startIndex = index + 2).takeIf { it >= 0 }
            val escapeEnd = indexOf("\u001B\\", startIndex = index + 2).takeIf { it >= 0 }?.plus(1)
            index = listOfNotNull(bellEnd, escapeEnd).minOrNull()?.plus(1) ?: length
        } else {
            index = (index + 2).coerceAtMost(length)
        }
        segmentStart = index
    }
    appendSegment(length)
    return result.toAnnotatedString()
}

private fun applyAnsiSgr(parameters: String, state: AnsiStyleState, defaultColor: Color) {
    val codes = if (parameters.isBlank()) listOf(0) else parameters.split(';').map { it.toIntOrNull() ?: 0 }
    var index = 0
    while (index < codes.size) {
        when (val code = codes[index]) {
            0 -> {
                state.foreground = defaultColor
                state.background = Color.Unspecified
                state.bold = false
            }

            1 -> state.bold = true
            22 -> state.bold = false
            39 -> state.foreground = defaultColor
            49 -> state.background = Color.Unspecified
            in 30..37 -> state.foreground = ansiColor(code - 30)
            in 90..97 -> state.foreground = ansiColor(code - 90 + 8)
            in 40..47 -> state.background = ansiColor(code - 40)
            in 100..107 -> state.background = ansiColor(code - 100 + 8)
            38, 48 -> {
                val color = when (codes.getOrNull(index + 1)) {
                    5 -> codes.getOrNull(index + 2)?.let(::ansiColor).also { index += 2 }
                    2 -> {
                        val red = codes.getOrNull(index + 2)
                        val green = codes.getOrNull(index + 3)
                        val blue = codes.getOrNull(index + 4)
                        index += 4
                        if (red != null && green != null && blue != null) {
                            Color(red.coerceIn(0, 255), green.coerceIn(0, 255), blue.coerceIn(0, 255))
                        } else {
                            null
                        }
                    }

                    else -> null
                }
                if (color != null) {
                    if (code == 38) state.foreground = color else state.background = color
                }
            }
        }
        index++
    }
}

private fun ansiColor(index: Int): Color {
    val basic = listOf(
        Color(0xFF1D1F21), Color(0xFFCC6666), Color(0xFFB5BD68), Color(0xFFF0C674),
        Color(0xFF81A2BE), Color(0xFFB294BB), Color(0xFF8ABEB7), Color(0xFFC5C8C6),
        Color(0xFF666666), Color(0xFFD54E53), Color(0xFFB9CA4A), Color(0xFFE7C547),
        Color(0xFF7AA6DA), Color(0xFFC397D8), Color(0xFF70C0B1), Color(0xFFEAEAEA),
    )
    if (index in basic.indices) return basic[index]
    if (index in 16..231) {
        val value = index - 16
        val red = value / 36
        val green = value / 6 % 6
        val blue = value % 6
        fun component(component: Int) = if (component == 0) 0 else 55 + component * 40
        return Color(component(red), component(green), component(blue))
    }
    val gray = (8 + (index.coerceIn(232, 255) - 232) * 10).coerceIn(0, 255)
    return Color(gray, gray, gray)
}

/** 后台命令的实时状态; 任务只存在内存里, 应用重启后查不到时只显示任务 ID */
@Composable
private fun BackgroundTaskStatus(taskId: String, style: androidx.compose.ui.text.TextStyle) {
    val manager = koinInject<BackgroundShellManager>()
    val tasks by manager.tasks.collectAsStateWithLifecycle()
    val task = tasks[taskId]
    val colors = MaterialTheme.colorScheme
    Text(
        text = when (task?.status) {
            BackgroundShellStatus.RUNNING -> stringResource(R.string.tool_ui_shell_background_running, taskId)
            BackgroundShellStatus.EXITED -> stringResource(R.string.tool_ui_shell_exit, "${task.exitCode}") + " · $taskId"
            BackgroundShellStatus.KILLED -> stringResource(R.string.tool_ui_shell_background_stopped, taskId)
            null -> stringResource(R.string.tool_ui_shell_background, taskId)
        },
        style = style,
        color = when {
            task?.status == BackgroundShellStatus.RUNNING -> colors.primary
            task?.status == BackgroundShellStatus.EXITED -> if (task.exitCode == 0) DiffAddedColor else colors.error
            else -> colors.onSurfaceVariant
        },
    )
}

/** 工具卡片详情里的日志, 任务已经不存在时不显示 */
@Composable
private fun BackgroundTaskPreviewLog(taskId: String) {
    val manager = koinInject<BackgroundShellManager>()
    val tasks by manager.tasks.collectAsStateWithLifecycle()
    val task = tasks[taskId] ?: return
    BackgroundTaskLog(
        task = task,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 360.dp),
    )
}

/** Shell 退出状态文本: exit code 为 0 显示绿色, 超时或非零显示错误色 */
@Composable
private fun ShellExitStatus(content: JsonElement, style: androidx.compose.ui.text.TextStyle) {
    val taskId = content.getStringContent("task_id") ?: content.getStringContent("taskId")
    if (taskId != null) {
        BackgroundTaskStatus(taskId, style)
        return
    }
    val running = content.getStringContent("status") == "running"
    val exitCode = content.int("exit_code") ?: content.int("exitCode")
    val timedOut = content.boolean("timed_out") ?: content.boolean("timedOut") ?: false
    val ok = !timedOut && exitCode == 0
    Text(
        text = when {
            running -> stringResource(R.string.tool_ui_shell_running)
            timedOut -> stringResource(R.string.tool_ui_shell_timeout)
            else -> stringResource(R.string.tool_ui_shell_exit, exitCode?.toString() ?: "?")
        },
        style = style,
        color = when {
            running -> MaterialTheme.colorScheme.primary
            ok -> DiffAddedColor
            else -> MaterialTheme.colorScheme.error
        },
    )
}

/** 从工具输出 JSON 读取布尔字段 */
private fun JsonElement?.boolean(key: String): Boolean? =
    this?.jsonObjectOrNull?.get(key)?.jsonPrimitiveOrNull?.booleanOrNull

/** 从工具输出 JSON 读取整型字段 */
private fun JsonElement?.int(key: String): Int? =
    this?.jsonObjectOrNull?.get(key)?.jsonPrimitiveOrNull?.intOrNull

/** 从工具输出 JSON 读取长整型字段 */
private fun JsonElement?.long(key: String): Long? =
    this?.jsonObjectOrNull?.get(key)?.jsonPrimitiveOrNull?.longOrNull

private const val FILE_SUMMARY_MAX_LINES = 10

/** 由文件扩展名推断语法高亮语言 */
private fun languageOf(path: String?): String = when (
    path?.substringAfterLast('.', "")?.lowercase().orEmpty()
) {
    "kt", "kts" -> "kotlin"
    "java" -> "java"
    "js", "mjs", "cjs" -> "javascript"
    "ts" -> "typescript"
    "tsx" -> "tsx"
    "jsx" -> "jsx"
    "py" -> "python"
    "rb" -> "ruby"
    "go" -> "go"
    "rs" -> "rust"
    "c", "h" -> "c"
    "cpp", "cc", "cxx", "hpp", "hxx" -> "cpp"
    "cs" -> "csharp"
    "swift" -> "swift"
    "php" -> "php"
    "sh", "bash", "zsh" -> "bash"
    "json" -> "json"
    "xml" -> "xml"
    "html", "htm" -> "html"
    "css" -> "css"
    "scss" -> "scss"
    "yaml", "yml" -> "yaml"
    "toml" -> "toml"
    "md", "markdown" -> "markdown"
    "sql" -> "sql"
    "gradle" -> "groovy"
    else -> "plaintext"
}
