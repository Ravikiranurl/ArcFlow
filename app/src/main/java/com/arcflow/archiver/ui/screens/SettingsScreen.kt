package com.arcflow.archiver.ui.screens

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.arcflow.archiver.data.DisplaySettings
import com.arcflow.archiver.data.model.BenchmarkResult
import com.arcflow.archiver.data.model.CompressionLevel
import com.arcflow.archiver.data.model.EngineSettings
import com.arcflow.archiver.data.model.FormatUtils
import com.arcflow.archiver.ui.MainUiState
import com.arcflow.archiver.ui.theme.ThemeMode
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    state: MainUiState,
    onUpdateEngine: ((EngineSettings) -> EngineSettings) -> Unit,
    onUpdateDisplay: ((DisplaySettings) -> DisplaySettings) -> Unit,
    onRunBenchmark: () -> Unit,
    modifier: Modifier = Modifier
) {
    val engine = state.engineSettings
    val display = state.displaySettings
    val bufferOptions = listOf(64 * 1024 to "64K", 256 * 1024 to "256K", 512 * 1024 to "512K", 1024 * 1024 to "1M")

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(modifier = Modifier.padding(horizontal = 4.dp)) {
                Text("Settings", style = MaterialTheme.typography.headlineMedium)
                Text(
                    text = "Engine optimization & Material You appearance",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Live Performance Benchmark Card
        item {
            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Speed, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("On-device speed benchmark", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Compare 1-thread 8 KB vs ${engine.workerThreads}-thread ${engine.bufferSizeBytes / 1024} KB pooled",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    state.benchmarkResult?.let { result ->
                        Spacer(Modifier.height(12.dp))
                        BenchmarkComparisonBars(result)
                    }

                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = onRunBenchmark,
                        enabled = !state.isBenchmarking,
                        modifier = Modifier.fillMaxWidth(),
                        shape = CircleShape
                    ) {
                        if (state.isBenchmarking) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeCap = StrokeCap.Round
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Running 12 MB benchmark...")
                        } else {
                            Icon(Icons.Rounded.Bolt, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (state.benchmarkResult == null) "Run Live Benchmark" else "Re-run Benchmark")
                        }
                    }
                }
            }
        }

        // Engine Optimization Section
        item {
            SectionCard(title = "Performance Engine", icon = Icons.Rounded.Bolt) {
                Text(
                    text = "Parallel extraction workers: ${engine.workerThreads} threads",
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    text = "Used for multi-entry ZIP random-access extraction (CPU cores: ${Runtime.getRuntime().availableProcessors()})",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Slider(
                    value = engine.workerThreads.toFloat(),
                    onValueChange = { value ->
                        val w = value.roundToInt().coerceIn(1, 8)
                        onUpdateEngine { it.copy(workerThreads = w) }
                    },
                    valueRange = 1f..8f,
                    steps = 6
                )

                Spacer(Modifier.height(8.dp))
                Text("Pooled I/O buffer size", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    bufferOptions.forEachIndexed { idx, (bytes, label) ->
                        SegmentedButton(
                            selected = engine.bufferSizeBytes == bytes,
                            onClick = { onUpdateEngine { it.copy(bufferSizeBytes = bytes) } },
                            shape = SegmentedButtonDefaults.itemShape(index = idx, count = bufferOptions.size)
                        ) {
                            Text(label)
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Text("Default compression level", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CompressionLevel.entries.forEach { level ->
                        FilterChip(
                            selected = engine.defaultCompression == level,
                            onClick = { onUpdateEngine { it.copy(defaultCompression = level) } },
                            label = { Text(level.label, style = MaterialTheme.typography.labelMedium) },
                            shape = CircleShape
                        )
                    }
                }

                Spacer(Modifier.height(6.dp))
                SettingToggleRow(
                    title = "Delete archive after extract",
                    subtitle = "Automatically remove source archive when full extraction succeeds",
                    checked = engine.deleteAfterExtract,
                    onCheckedChange = { v -> onUpdateEngine { it.copy(deleteAfterExtract = v) } }
                )
            }
        }

        // Security Guards
        item {
            SectionCard(title = "Archive Security", icon = Icons.Rounded.Security) {
                SettingToggleRow(
                    title = "Zip Slip protection",
                    subtitle = "Block entries attempting path traversal outside destination folder",
                    checked = engine.zipSlipProtection,
                    onCheckedChange = { v -> onUpdateEngine { it.copy(zipSlipProtection = v) } }
                )
                SettingToggleRow(
                    title = "Zip Bomb ratio guard",
                    subtitle = "Abort suspicious payloads exceeding 120:1 expansion over 64 MB",
                    checked = engine.zipBombGuard,
                    onCheckedChange = { v -> onUpdateEngine { it.copy(zipBombGuard = v) } }
                )
            }
        }

        // Material You Appearance
        item {
            SectionCard(title = "Material You Appearance", icon = Icons.Rounded.Palette) {
                SettingToggleRow(
                    title = "Dynamic Color",
                    subtitle = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        "Match colors from your wallpaper (Android 12+)"
                    } else {
                        "Using Google-style Material 3 fallback palette (requires Android 12+)"
                    },
                    checked = display.dynamicColor,
                    onCheckedChange = { v -> onUpdateDisplay { it.copy(dynamicColor = v) } }
                )

                Spacer(Modifier.height(6.dp))
                Text("Theme mode", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    ThemeMode.entries.forEachIndexed { idx, mode ->
                        SegmentedButton(
                            selected = display.themeMode == mode,
                            onClick = { onUpdateDisplay { it.copy(themeMode = mode) } },
                            shape = SegmentedButtonDefaults.itemShape(index = idx, count = ThemeMode.entries.size)
                        ) {
                            Text(mode.label)
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                SettingToggleRow(
                    title = "Pure Black AMOLED",
                    subtitle = "True #000000 backgrounds when dark theme is active",
                    checked = display.pureBlackDark,
                    onCheckedChange = { v -> onUpdateDisplay { it.copy(pureBlackDark = v) } }
                )
                SettingToggleRow(
                    title = "Compact file rows",
                    subtitle = "Show more files per screen with tighter padding",
                    checked = display.compactDensity,
                    onCheckedChange = { v -> onUpdateDisplay { it.copy(compactDensity = v) } }
                )
                SettingToggleRow(
                    title = "Show hidden dotfiles",
                    subtitle = "Display files and directories starting with a dot",
                    checked = engine.showHiddenFiles,
                    onCheckedChange = { v -> onUpdateEngine { it.copy(showHiddenFiles = v) } }
                )
            }
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    icon: ImageVector,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun BenchmarkComparisonBars(result: BenchmarkResult) {
    val maxSpeed = maxOf(result.baselineMbPerSec, result.optimizedMbPerSec, 1.0)
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${FormatUtils.formatBytes(result.datasetSizeBytes)} · ${result.fileCount} files",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary
                ) {
                    Text(
                        text = String.format("%.2f× faster", result.speedupFactor),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            BenchBar(
                label = "Baseline (1T · 8K)",
                value = "${FormatUtils.formatSpeed(result.baselineMbPerSec)} (${result.baselineDurationMs} ms)",
                fraction = (result.baselineMbPerSec / maxSpeed).toFloat().coerceIn(0.08f, 1f),
                color = MaterialTheme.colorScheme.outline
            )
            BenchBar(
                label = "ArcFlow (${result.workersUsed}T · ${result.bufferKb}K)",
                value = "${FormatUtils.formatSpeed(result.optimizedMbPerSec)} (${result.optimizedDurationMs} ms)",
                fraction = (result.optimizedMbPerSec / maxSpeed).toFloat().coerceIn(0.08f, 1f),
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun BenchBar(
    label: String,
    value: String,
    fraction: Float,
    color: Color
) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelSmall)
            Text(value, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold))
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(8.dp)
                    .clip(CircleShape)
                    .background(color)
            )
        }
    }
}
