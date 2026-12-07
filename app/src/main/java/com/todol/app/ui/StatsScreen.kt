package com.todol.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.PendingActions
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.todol.app.HEBREW
import com.todol.app.StatKey
import com.todol.app.TodoViewModel
import com.todol.app.toLocalDate
import java.time.LocalDate
import java.time.format.TextStyle

@Composable
fun StatsScreen(vm: TodoViewModel) {
    var showAccount by rememberSaveable { mutableStateOf(false) }
    if (showAccount) AccountScreen(vm, firstRun = false, onClose = { showAccount = false })
    else StatsBody(vm, onAccount = { showAccount = true })
}

@Composable
private fun StatsBody(vm: TodoViewModel, onAccount: () -> Unit) {
    val tasks by vm.tasks.collectAsState()
    LaunchedEffect(Unit) { vm.refreshFocusStats() }
    var confirm by remember { mutableStateOf<StatKey?>(null) }

    val now = System.currentTimeMillis()
    val today = LocalDate.now()
    val r = vm.resets
    fun completionsSince(since: Long) =
        tasks.mapNotNull { t -> t.completedAt?.takeIf { it >= since }?.toLocalDate() }.groupingBy { it }.eachCount()
    val doneByDay = completionsSince(r.done)
    val streakDays = completionsSince(r.streak)
    val weekDays = completionsSince(r.week)
    val doneToday = doneByDay[today] ?: 0
    val pending = tasks.count { !it.done }
    val overdue = tasks.count { t -> !t.done && t.dueAt != null && t.dueAt < now }
    val streakStart = if ((streakDays[today] ?: 0) > 0) today else today.minusDays(1)
    val streak = generateSequence(streakStart) { it.minusDays(1) }.takeWhile { (streakDays[it] ?: 0) > 0 }.count()
    val week = (6 downTo 0).map { today.minusDays(it.toLong()) }
    val weekMax = maxOf(1, week.maxOf { weekDays[it] ?: 0 })
    val categories = tasks.filter { !it.done }
        .groupingBy { it.category.ifBlank { "ללא קטגוריה" } }.eachCount()
        .entries.sortedByDescending { it.value }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "סטטיסטיקה", style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onAccount) {
                Icon(
                    Icons.Filled.AccountCircle, contentDescription = "חשבון וגיבוי",
                    tint = if (vm.account.signedIn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatCard("הושלמו היום", "$doneToday", Icons.Filled.TaskAlt, PriorityLow, Modifier.weight(1f)) { confirm = StatKey.DONE_TODAY }
            StatCard("רצף ימים", "$streak", Icons.Filled.LocalFireDepartment, Color(0xFFF97316), Modifier.weight(1f)) { confirm = StatKey.STREAK }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatCard("ממתינות", "$pending", Icons.Filled.PendingActions, MaterialTheme.colorScheme.primary, Modifier.weight(1f))
            StatCard("באיחור", "$overdue", Icons.Filled.Warning, PriorityHigh, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatCard("דקות פוקוס היום", "${vm.focusMinutesToday}", Icons.Filled.Timer, MaterialTheme.colorScheme.secondary, Modifier.weight(1f)) { confirm = StatKey.FOCUS_MIN }
            StatCard("סשנים היום", "${vm.sessionsToday}", Icons.Filled.Whatshot, MaterialTheme.colorScheme.tertiary, Modifier.weight(1f)) { confirm = StatKey.SESSIONS }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("משימות שהושלמו – 7 ימים אחרונים", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    ResetIcon { confirm = StatKey.WEEK }
                }
                Row(
                    Modifier.fillMaxWidth().height(170.dp).padding(top = 12.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    week.forEach { day ->
                        val count = weekDays[day] ?: 0
                        Column(
                            Modifier.weight(1f).fillMaxHeight(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Bottom,
                        ) {
                            Text("$count", style = MaterialTheme.typography.labelSmall)
                            Box(
                                Modifier
                                    .width(22.dp)
                                    .height((4 + 110 * count / weekMax).dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(
                                        if (day == today) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                    )
                            )
                            Text(
                                day.dayOfWeek.getDisplayName(TextStyle.NARROW, HEBREW),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (day == today) FontWeight.Bold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }
        }

        OutlinedButton(onClick = { confirm = StatKey.ALL }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.RestartAlt, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("אפס את כל הסטטיסטיקות")
        }

        if (categories.isNotEmpty()) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("משימות פתוחות לפי קטגוריה", style = MaterialTheme.typography.titleMedium)
                    categories.forEach { (name, count) ->
                        Column {
                            Row {
                                Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                Text("$count", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                            }
                            LinearProgressIndicator(
                                progress = { count / pending.toFloat() },
                                modifier = Modifier.fillMaxWidth().height(6.dp).padding(top = 2.dp),
                            )
                        }
                    }
                }
            }
        }
    }
    confirm?.let { stat ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(if (stat == StatKey.ALL) "לאפס את כל הסטטיסטיקות?" else "לאפס את \"${stat.label}\"?") },
            text = { Text("המשימות עצמן לא יימחקו. אי אפשר לשחזר את הנתונים שיתאפסו.") },
            confirmButton = {
                TextButton(onClick = { vm.resetStat(stat); confirm = null }) {
                    Text("כן, אפס", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("ביטול") } },
        )
    }
}

@Composable
private fun ResetIcon(onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(32.dp)) {
        Icon(
            Icons.Filled.RestartAlt, contentDescription = "אפס",
            tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun StatCard(
    label: String, value: String, icon: ImageVector, tint: Color,
    modifier: Modifier = Modifier, onReset: (() -> Unit)? = null,
) {
    Card(modifier) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
                Spacer(Modifier.weight(1f))
                if (onReset != null) ResetIcon(onReset)
            }
            Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.bodySmall)
        }
    }
}
