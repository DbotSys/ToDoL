@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.todol.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.todol.app.FocusMode
import com.todol.app.TodoViewModel

@Composable
fun FocusScreen(vm: TodoViewModel) {
    val s = vm.focus
    val tasks by vm.tasks.collectAsState()
    val pending = tasks.filter { !it.done }
    val current = pending.firstOrNull { it.id == vm.focusTaskId }
    val isFocus = s.mode == FocusMode.FOCUS
    val ringColor = if (isFocus) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary

    LaunchedEffect(Unit) { vm.refreshFocusStats() }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Text(
            if (isFocus) "🎯 זמן פוקוס" else "☕ הפסקה",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
        )

        Box {
            var expanded by remember { mutableStateOf(false) }
            OutlinedButton(onClick = { expanded = true }) {
                Text(
                    current?.let { "עובד על: ${it.title}" } ?: "בחר משימה לעבוד עליה",
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                DropdownMenuItem(text = { Text("ללא משימה") }, onClick = { vm.focusTaskId = null; expanded = false })
                pending.forEach { t ->
                    DropdownMenuItem(text = { Text(t.title) }, onClick = { vm.focusTaskId = t.id; expanded = false })
                }
            }
        }

        val idle = !s.running && s.remainingSec == s.totalSec
        if (idle) {
            // Focus length is picked before starting; break length only once the focus time is over
            if (isFocus) {
                DurationPicker(s.focusSec, vm::setFocusSeconds)
            } else {
                Text(
                    "זמן להפסקה ☕",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.outline,
                )
                WheelColumn("כמה זמן הפסקה?", s.breakLen, 1..60, vm::setBreakLength, highlighted = true)
            }
        } else {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(260.dp)) {
                CircularProgressIndicator(
                    progress = { if (s.totalSec == 0) 0f else s.remainingSec / s.totalSec.toFloat() },
                    modifier = Modifier.fillMaxSize(),
                    color = ringColor,
                    strokeWidth = 14.dp,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    strokeCap = StrokeCap.Round,
                )
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "%02d:%02d".format(s.remainingSec / 60, s.remainingSec % 60),
                        fontSize = 60.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        if (s.running) "רץ…" else "מושהה",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(
                onClick = { if (s.running) vm.pauseTimer() else vm.startTimer() },
                enabled = s.running || s.remainingSec > 0,
                modifier = Modifier.height(56.dp),
            ) {
                Icon(if (s.running) Icons.Filled.Pause else Icons.Filled.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(if (s.running) "השהה" else if (!isFocus && idle) "התחל הפסקה" else "התחל")
            }
            if (!idle) {
                OutlinedButton(onClick = vm::resetTimer, modifier = Modifier.height(56.dp)) {
                    Icon(Icons.Filled.Replay, contentDescription = "איפוס")
                }
            }
            OutlinedButton(onClick = vm::skipPhase, modifier = Modifier.height(56.dp)) {
                if (!isFocus && idle) Text("דלג על ההפסקה")
                else Icon(Icons.Filled.SkipNext, contentDescription = "דלג")
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                StatPair("${vm.sessionsToday}", "סשנים היום")
                StatPair("${vm.focusMinutesToday}", "דקות פוקוס היום")
            }
        }

        Text(
            "שיטת פומודורו: עבוד בריכוז מלא עד שהטיימר נגמר, ואז קח הפסקה קצרה. " +
                "תקבל התראה גם אם האפליקציה סגורה.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.outline,
        )
    }
}

private val WHEEL_W = 88.dp

/** Hours : minutes : seconds wheels plus quick presets, like the phone's timer. */
@Composable
private fun DurationPicker(totalSec: Int, onChange: (Int) -> Unit) {
    val h = totalSec / 3600
    val m = totalSec % 3600 / 60
    val sec = totalSec % 60

    // Clock digits always read left-to-right: hours on the left, seconds on the right
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                listOf("שעות", "דקות", "שניות").forEachIndexed { i, label ->
                    if (i > 0) Spacer(Modifier.width(16.dp))
                    Text(
                        label,
                        modifier = Modifier.width(WHEEL_W),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                NumberWheel(0..99, h, { onChange(it * 3600 + m * 60 + sec) }, Modifier.width(WHEEL_W),
                    itemHeight = 60.dp, visibleCount = 3, loop = true, pad = true, centerSp = 40)
                Colon()
                NumberWheel(0..59, m, { onChange(h * 3600 + it * 60 + sec) }, Modifier.width(WHEEL_W),
                    itemHeight = 60.dp, visibleCount = 3, loop = true, pad = true, centerSp = 40)
                Colon()
                NumberWheel(0..59, sec, { onChange(h * 3600 + m * 60 + it) }, Modifier.width(WHEEL_W),
                    itemHeight = 60.dp, visibleCount = 3, loop = true, pad = true, centerSp = 40)
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                listOf(15, 25, 45).forEach { min ->
                    Box(
                        Modifier.size(78.dp).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .clickable { onChange(min * 60) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("%02d:00".format(min), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun Colon() {
    Text(":", modifier = Modifier.width(16.dp), textAlign = TextAlign.Center, fontSize = 40.sp, fontWeight = FontWeight.Bold)
}

@Composable
private fun WheelColumn(label: String, value: Int, range: IntRange, onChange: (Int) -> Unit, highlighted: Boolean) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            label,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = if (highlighted) FontWeight.Bold else FontWeight.Normal,
            color = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(8.dp))
        NumberWheel(range = range, value = value, onValueChange = onChange, modifier = Modifier.width(110.dp))
        Spacer(Modifier.height(4.dp))
        Text("דקות", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.outline)
    }
}

@Composable
private fun StatPair(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.bodySmall)
    }
}
