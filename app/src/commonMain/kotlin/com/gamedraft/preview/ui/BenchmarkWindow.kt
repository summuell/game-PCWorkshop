package com.gamedraft.preview

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val BenchmarkFace = Color(0xFF0E1B28)
private val BenchmarkPanel = Color(0xFF17283A)
private val BenchmarkAccent = AccentCyan
private const val BenchmarkSampleMillis = 120L
private val BenchmarkSamples = BenchmarkTest.entries.sumOf { it.samples }

@Composable
internal fun BenchmarkWindow(
    session: RepairSession,
    paused: Boolean,
    onBenchmarkCompleted: (BenchmarkReport) -> Unit = {},
) {
    var report by remember(session.assembly, session.parts) { mutableStateOf<BenchmarkReport?>(null) }
    var sample by remember { mutableIntStateOf(0) }
    var cancelled by remember { mutableStateOf(false) }
    val running = report != null && sample < BenchmarkSamples
    val isPaused = rememberUpdatedState(paused)
    val onDone by rememberUpdatedState(onBenchmarkCompleted)
    LaunchedEffect(running, report) {
        val activeReport = report ?: return@LaunchedEffect
        if (!running) return@LaunchedEffect
        while (sample < BenchmarkSamples) {
            gameDelay(BenchmarkSampleMillis, isPaused)
            sample++
        }
        onDone(activeReport)
    }

    val current = report
    val bestRecord = session.benchmarkRecord?.takeIf { it.hasRun }
    when {
        running -> BenchmarkProgress(sample, paused, cancel = {
            report = null
            cancelled = true
        })
        current != null -> BenchmarkResults(current, bestRecord, runAgain = {
            sample = 0
            report = session.runHardwareBenchmark()
        })
        else -> Column(
            Modifier.fillMaxWidth().clip(CardShape)
                .background(Brush.verticalGradient(listOf(BenchmarkPanel, BenchmarkFace)))
                .border(1.dp, BorderHighlight.copy(alpha = 0.65f), CardShape)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    GameText("整机性能测试", fontSize = 18, color = BenchmarkAccent)
                    GameText(
                        if (bestRecord != null) "当前配置历史最高：${bestRecord.bestOverall} 分" else "处理器 · 显卡 · 内存 · 存储",
                        fontSize = 12,
                        color = if (bestRecord != null) AccentGreen else MutedText,
                    )
                }
                Box(Modifier.clip(SmallShape).background(BenchmarkFace).border(1.dp, Border, SmallShape).padding(horizontal = 8.dp, vertical = 3.dp)) {
                    GameText(if (cancelled) "测试已取消" else "预计 15 秒", fontSize = 11, color = if (cancelled) Amber else MutedText)
                }
            }
            WorkloadPreview(BenchmarkTest.Graphics, .22f)
            GameButton(
                "开始跑分",
                {
                    sample = 0
                    cancelled = false
                    report = session.runHardwareBenchmark()
                },
                Modifier.fillMaxWidth(),
                primary = true,
            )
        }
    }
}

@Composable
private fun BenchmarkProgress(sample: Int, paused: Boolean, cancel: () -> Unit) {
    var offset = 0
    val test = BenchmarkTest.entries.first {
        if (sample < offset + it.samples) true else {
            offset += it.samples
            false
        }
    }
    val progress = sample.toFloat() / BenchmarkSamples
    val stageProgress = (sample - offset).toFloat() / test.samples
    Column(
        Modifier.fillMaxWidth().clip(CardShape)
            .background(Brush.verticalGradient(listOf(BenchmarkPanel, BenchmarkFace)))
            .border(1.dp, BorderHighlight.copy(alpha = 0.65f), CardShape)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                GameText(if (paused) "测试已暂停" else test.workload, fontSize = 15, color = BenchmarkAccent)
                GameText("第 ${test.ordinal + 1} / ${BenchmarkTest.entries.size} 项 · ${test.label}", fontSize = 12, color = MutedText)
            }
            GameButton("取消", cancel)
        }
        WorkloadPreview(test, stageProgress)
        Row(
            Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.weight(1f).height(9.dp).clip(SmallShape).background(SlotBackground)
                    .border(1.dp, Border, SmallShape)
                    .semantics { progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f) },
            ) {
                Box(
                    Modifier.fillMaxWidth(progress).fillMaxHeight()
                        .background(Brush.horizontalGradient(listOf(BenchmarkAccent, AccentGreen))),
                )
            }
            GameText("${sample * 100 / BenchmarkSamples}%", color = BenchmarkAccent, fontSize = 14)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (stage in BenchmarkTest.entries) {
                val active = stage == test
                val done = stage.ordinal < test.ordinal
                val color = when {
                    done -> AccentGreen
                    active -> Amber
                    else -> MutedText
                }
                Row(
                    Modifier.weight(1f).clip(SmallShape)
                        .background(if (active) Amber.copy(alpha = 0.14f) else SlotBackground)
                        .border(1.dp, if (active) Amber.copy(alpha = 0.6f) else Border.copy(alpha = 0.5f), SmallShape)
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(5.dp).clip(CircleShape).background(color))
                    GameText(stage.label, fontSize = 11, color = color)
                }
            }
        }
    }
}

@Composable
private fun BenchmarkResults(report: BenchmarkReport, bestRecord: BenchmarkRecord?, runAgain: () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth().clip(CardShape)
                .background(Brush.horizontalGradient(listOf(Color(0xFF182E42), BenchmarkFace)))
                .border(1.dp, Amber.copy(alpha = 0.55f), CardShape)
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    GameText("综合得分", color = BenchmarkAccent, fontSize = 12)
                    if (bestRecord != null && bestRecord.bestOverall > 0) {
                        GameText("历史最高 ${bestRecord.bestOverall} 分", color = AccentGreen, fontSize = 11)
                    }
                }
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GameText("${report.score} 分", color = Amber, fontSize = 28)
                    if (report.theoreticalScore > report.score) {
                        GameText("最高 ${report.theoreticalScore} 分", color = AccentGreen, fontSize = 13)
                    }
                }
                if (report.theoreticalScore > 0) {
                    val totalRef = 30_000f
                    Box(Modifier.fillMaxWidth().height(5.dp).clip(SmallShape).background(BenchmarkFace)) {
                        Box(
                            Modifier.fillMaxWidth((report.theoreticalScore / totalRef).coerceIn(0f, 1f))
                                .fillMaxHeight().background(AccentGreen.copy(alpha = 0.75f)),
                        )
                        Box(
                            Modifier.fillMaxWidth((report.score / totalRef).coerceIn(0f, 1f))
                                .fillMaxHeight().background(if (report.score < report.theoreticalScore) Amber else BenchmarkAccent),
                        )
                    }
                }
            }
            GameButton("再次跑分", runAgain, primary = true)
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val groups = if (maxWidth >= 430.dp) report.sections.chunked(2) else report.sections.map { listOf(it) }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (group in groups) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (section in group) BenchmarkResultSection(section, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun BenchmarkResultSection(section: BenchmarkSection, modifier: Modifier) {
    val maxRef = when (section.test) {
        BenchmarkTest.Processor -> 28_000f
        BenchmarkTest.Graphics -> 50_000f
        BenchmarkTest.Memory -> 20_000f
        BenchmarkTest.Storage -> 7_000f
    }
    Column(
        modifier.clip(CardShape).background(BenchmarkPanel).border(1.dp, Border, CardShape).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            GameText("${section.test.label}得分", fontSize = 13, color = BenchmarkAccent)
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                GameText("${section.score} 分", fontSize = 13, color = Amber)
                if (section.theoreticalScore > section.score) {
                    GameText("/ ${section.theoreticalScore}", fontSize = 11, color = AccentGreen)
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(5.dp).clip(SmallShape).background(BenchmarkFace)) {
            // Green bar shows full theoretical score; overlaid bar shows actual achieved score.
            Box(
                Modifier.fillMaxWidth((section.theoreticalScore / maxRef).coerceIn(0f, 1f)).fillMaxHeight()
                    .background(AccentGreen.copy(alpha = 0.8f)),
            )
            Box(
                Modifier.fillMaxWidth((section.score / maxRef).coerceIn(0f, 1f)).fillMaxHeight()
                    .background(if (section.score < section.theoreticalScore) Amber else BenchmarkAccent),
            )
        }
        for (device in section.devices) {
            Row(
                Modifier.fillMaxWidth().clip(SmallShape).background(BenchmarkFace).padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    GameText(device.name, fontSize = 12)
                    GameText(device.details, fontSize = 11, color = MutedText)
                }
                val score = device.score
                GameText(
                    if (score == null) "未检测到" else "$score 分",
                    fontSize = 12,
                    color = if (score == null) MutedText else AccentGreen,
                )
            }
        }
    }
}

@Composable
private fun WorkloadPreview(test: BenchmarkTest, progress: Float) {
    Canvas(
        Modifier.fillMaxWidth().height(88.dp).clip(SmallShape)
            .background(Color(0xFF09131D)).border(1.dp, Border.copy(alpha = 0.7f), SmallShape),
    ) {
        val grid = Color(0xFF1A3142)
        for (column in 1..11) {
            val x = size.width * column / 12
            drawLine(grid, Offset(x, 0f), Offset(x, size.height))
        }
        for (row in 1..5) {
            val y = size.height * row / 6
            drawLine(grid, Offset(0f, y), Offset(size.width, y))
        }
        when (test) {
            BenchmarkTest.Processor -> {
                val unit = minOf(size.height / 7, size.width / 12)
                val left = center.x - 6 * unit
                for (tile in 0 until 60) {
                    val x = tile % 12
                    val y = tile / 12
                    val isRendered = tile < progress * 60
                    val glow = .3f + .7f * (1 - (kotlin.math.abs(x - 6) + kotlin.math.abs(y - 2)) / 9f)
                    val color = if (isRendered) BenchmarkAccent.copy(alpha = glow) else grid
                    drawRect(color, Offset(left + x * unit, (y + 1) * unit), Size(unit - 2, unit - 2))
                }
            }
            BenchmarkTest.Graphics -> {
                val radius = minOf(size.height * .37f, size.width / 5)
                val rotation = progress * 2 * PI
                fun point(i: Int, phase: Double): Offset {
                    val angle = 2 * PI * i / 18 + rotation
                    return center + Offset(
                        (cos(angle) * radius * 2.3).toFloat(),
                        (sin(angle + phase) * radius + sin(phase) * radius * .28).toFloat(),
                    )
                }
                for (i in 0 until 18) {
                    val first = point(i, 0.0)
                    val second = point(i, 1.0)
                    drawLine(BenchmarkAccent, first, point(i + 1, 0.0), strokeWidth = 2.2f)
                    drawLine(Amber.copy(alpha = .78f), second, point(i + 1, 1.0), strokeWidth = 2.2f)
                    drawLine(BenchmarkAccent.copy(alpha = .42f), first, second)
                }
            }
            BenchmarkTest.Memory -> {
                val unit = minOf(size.height / 5, size.width / 16)
                val left = center.x - 8 * unit
                val active = (progress * 42).toInt() % 16
                for (column in 0 until 16) {
                    val color = if (column in active..active + 2) Amber else BenchmarkAccent.copy(alpha = .32f)
                    repeat(3) { row ->
                        drawRect(color, Offset(left + column * unit, (row + 1) * unit), Size(unit - 3, unit - 3))
                    }
                }
            }
            BenchmarkTest.Storage -> {
                val unit = size.width / 28
                for (column in 1..26) {
                    val intensity = .22f + .54f * ((column * 11 + (progress * 45).toInt()) % 17) / 16f
                    val height = size.height * intensity
                    drawRect(
                        BenchmarkAccent.copy(alpha = .38f + intensity * .6f),
                        Offset(column * unit, size.height - height - 4),
                        Size(unit * .7f, height),
                    )
                }
            }
        }
    }
}
