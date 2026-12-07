@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)

package com.todol.app.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.todol.app.HEADER_FMT
import com.todol.app.TodoViewModel
import com.todol.app.data.Subtask
import com.todol.app.data.Task
import com.todol.app.dueOn
import com.todol.app.formatDue
import com.todol.app.formatMinutes
import com.todol.app.startOfDay
import com.todol.app.toLocalDate
import com.todol.app.toLocalDateTime
import com.todol.app.withTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.Calendar

enum class Filter(val label: String) {
    ALL("הכל"), TODAY("היום"), UPCOMING("קרובות"), DONE("הושלמו")
}

private val CATEGORY_SUGGESTIONS = listOf("לימודים", "פרויקטים", "אישי", "עבודה", "בית", "ספורט")

fun filterTasks(tasks: List<Task>, filter: Filter): List<Task> {
    val tomorrow = startOfDay(LocalDate.now().plusDays(1))
    // Pinned tasks first, then by due time and priority
    val byTime = compareByDescending<Task> { it.pinned }.thenBy { it.dueAt ?: Long.MAX_VALUE }.thenByDescending { it.priority }
    return when (filter) {
        Filter.TODAY -> tasks.filter { !it.done && it.dueAt != null && it.dueAt < tomorrow }.sortedWith(byTime)
        Filter.UPCOMING -> tasks.filter { !it.done && it.dueAt != null && it.dueAt >= tomorrow }.sortedWith(byTime)
        Filter.ALL -> tasks.filter { !it.done }.sortedWith(byTime)
        Filter.DONE -> tasks.filter { it.done }.sortedByDescending { it.completedAt ?: 0L }
    }
}

@Composable
fun TasksScreen(vm: TodoViewModel) {
    val tasks by vm.tasks.collectAsState()
    var filter by rememberSaveable { mutableStateOf(Filter.ALL) }
    var editing by remember { mutableStateOf<Task?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Task?>(null) }
    var moving by remember { mutableStateOf<Task?>(null) }
    var quick by remember { mutableStateOf("") }
    val visible = remember(tasks, filter) { filterTasks(tasks, filter) }
    LaunchedEffect(Unit) { vm.cleanupSubtasks() }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { TodayHeader(tasks) }
            item {
                val addQuick = {
                    if (quick.isNotBlank()) {
                        vm.save(
                            Task(
                                title = quick.trim(),
                                dueAt = when (filter) {
                                    Filter.TODAY -> dueOn(LocalDate.now(), null)
                                    Filter.UPCOMING -> dueOn(LocalDate.now().plusDays(1), null)
                                    else -> null
                                },
                            )
                        )
                        quick = ""
                    }
                }
                OutlinedTextField(
                    value = quick,
                    onValueChange = { quick = it },
                    placeholder = { Text("הוסף משימה מהירה…") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { addQuick() }),
                    trailingIcon = {
                        IconButton(onClick = { addQuick() }, enabled = quick.isNotBlank()) {
                            Icon(Icons.Filled.ArrowUpward, contentDescription = "הוסף")
                        }
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Filter.entries.forEach { f ->
                        FilterChip(
                            selected = filter == f,
                            onClick = { filter = f },
                            label = { Text(f.label) },
                        )
                    }
                }
            }
            if (visible.isEmpty()) {
                item { EmptyState(filter) }
            }
            items(visible, key = { it.id }) { task ->
                TaskCard(
                    task,
                    onToggle = { vm.toggleDone(task) },
                    onEdit = { editing = task },
                    onDelete = { deleting = task },
                    onMoveToInfo = { moving = task },
                    onTogglePin = { vm.togglePin(task) },
                    onAddSub = { vm.addSubtask(task, it) },
                    onToggleSub = { vm.toggleSubtask(task, it) },
                )
            }
            if (filter == Filter.DONE && visible.isNotEmpty()) {
                item {
                    TextButton(onClick = vm::clearDone) {
                        Text("מחק את כל המשימות שהושלמו", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
        ExtendedFloatingActionButton(
            onClick = { creating = true },
            icon = { Icon(Icons.Filled.Add, contentDescription = null) },
            text = { Text("משימה חדשה") },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }

    moving?.let { task ->
        AlertDialog(
            onDismissRequest = { moving = null },
            title = { Text("להעביר למידע?") },
            text = {
                Text(
                    "\"${task.title}\" תימחק מרשימת המשימות ותישמר בטאב מידע כהערה, " +
                        "עם ההערות, תתי-המשימות שלא הושלמו, המועד והעדיפות שלה. תתי-משימות שהושלמו לא יועברו. " +
                        "אפשר להחזיר אותה למשימות מתפריט ההערה.",
                )
            },
            confirmButton = {
                TextButton(onClick = { vm.moveTaskToInfo(task); moving = null }) { Text("העבר") }
            },
            dismissButton = { TextButton(onClick = { moving = null }) { Text("ביטול") } },
        )
    }

    deleting?.let { task ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("למחוק את המשימה?") },
            text = { Text("\"${task.title}\" תימחק לצמיתות.") },
            confirmButton = {
                TextButton(onClick = { vm.delete(task); deleting = null }) {
                    Text("מחק", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("ביטול") } },
        )
    }

    if (creating) {
        TaskEditorDialog(
            initial = null,
            defaultDue = when (filter) {
                Filter.TODAY -> dueOn(LocalDate.now(), null)
                Filter.UPCOMING -> dueOn(LocalDate.now().plusDays(1), null)
                else -> null
            },
            onDismiss = { creating = false },
            onSave = { vm.save(it); creating = false },
            onDelete = null,
        )
    }
    editing?.let { task ->
        TaskEditorDialog(
            initial = task,
            defaultDue = null,
            onDismiss = { editing = null },
            onSave = { vm.save(it); editing = null },
            onDelete = { editing = null; deleting = task },
        )
    }
}

@Composable
private fun TodayHeader(tasks: List<Task>) {
    val today = LocalDate.now()
    val tomorrow = startOfDay(today.plusDays(1))
    val doneToday = tasks.count { it.done && it.completedAt?.toLocalDate() == today }
    val pendingToday = tasks.filter { !it.done && it.dueAt != null && it.dueAt < tomorrow }
    val plannedMin = pendingToday.sumOf { it.estimateMin }
    val total = doneToday + pendingToday.size

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(today.format(HEADER_FMT), style = MaterialTheme.typography.labelLarge)
            Text(
                when {
                    total == 0 -> "אין משימות להיום"
                    pendingToday.isEmpty() -> "סיימת הכל להיום! 🎉"
                    else -> "נשארו ${pendingToday.size} משימות להיום"
                },
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            if (plannedMin > 0) {
                Text("זמן מתוכנן: ${formatMinutes(plannedMin)}", style = MaterialTheme.typography.bodyMedium)
            }
            if (total > 0) {
                Spacer(Modifier.height(4.dp))
                LinearProgressIndicator(
                    progress = { doneToday / total.toFloat() },
                    modifier = Modifier.fillMaxWidth().height(8.dp),
                    strokeCap = androidx.compose.ui.graphics.StrokeCap.Round,
                )
                Text("$doneToday מתוך $total הושלמו", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun EmptyState(filter: Filter) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            Icons.Filled.HourglassEmpty, contentDescription = null,
            modifier = Modifier.size(48.dp),
            tint = MaterialTheme.colorScheme.outline,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            when (filter) {
                Filter.TODAY -> "אין משימות להיום. לחץ על \"משימה חדשה\" כדי להוסיף."
                Filter.UPCOMING -> "אין משימות מתוכננות לימים הקרובים."
                Filter.ALL -> "אין משימות פתוחות."
                Filter.DONE -> "עוד לא השלמת משימות."
            },
            color = MaterialTheme.colorScheme.outline,
        )
    }
}

@Composable
private fun TaskCard(
    task: Task,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onMoveToInfo: () -> Unit,
    onTogglePin: () -> Unit,
    onAddSub: (String) -> Unit,
    onToggleSub: (Subtask) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    var expanded by rememberSaveable(task.id) { mutableStateOf(false) }
    val due = task.dueAt
    val overdue = !task.done && due != null && due < System.currentTimeMillis()
    val faded = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)

    Card(onClick = onEdit, modifier = Modifier.fillMaxWidth()) {
        Column {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(
                Modifier.width(6.dp).fillMaxHeight()
                    .background(if (task.done) Color.Transparent else priorityColor(task.priority))
            )
            Row(
                Modifier.weight(1f).padding(start = 4.dp, end = 0.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = task.done, onCheckedChange = { onToggle() })
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        task.title,
                        style = MaterialTheme.typography.titleMedium,
                        textDecoration = if (task.done) TextDecoration.LineThrough else null,
                        color = if (task.done) faded else MaterialTheme.colorScheme.onSurface,
                    )
                    if (task.notes.isNotBlank()) {
                        Text(
                            task.notes,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = faded,
                        )
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (due != null) {
                            Meta(
                                Icons.Filled.Schedule,
                                (if (overdue) "באיחור · " else "") + formatDue(due),
                                if (overdue) MaterialTheme.colorScheme.error else faded,
                            )
                        }
                        if (task.estimateMin > 0) Meta(Icons.Filled.HourglassEmpty, formatMinutes(task.estimateMin), faded)
                        if (task.category.isNotBlank()) Meta(Icons.Filled.Label, task.category, faded)
                    }
                }
                if (task.pinned) {
                    Icon(
                        Icons.Filled.PushPin, contentDescription = "מוצמד",
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(18.dp),
                    )
                }
                // Arrow: points up when closed, down when the subtasks are shown
                Row(
                    Modifier.clip(RoundedCornerShape(20.dp)).clickable { expanded = !expanded }
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (task.subtasks.isNotEmpty()) {
                        Text(
                            "${task.subtasks.count { it.done }}/${task.subtasks.size}",
                            style = MaterialTheme.typography.labelMedium, color = faded,
                        )
                    }
                    Icon(
                        if (expanded) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowUp,
                        contentDescription = "תתי משימות",
                    )
                }
                if (task.reminder && !task.done) {
                    Icon(
                        Icons.Filled.Alarm, contentDescription = "תזכורת",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Box {
                    IconButton(onClick = { menu = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "אפשרויות")
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("עריכה") },
                            leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                            onClick = { menu = false; onEdit() },
                        )
                        if (!task.done) {
                            DropdownMenuItem(
                                text = { Text(if (task.pinned) "בטל הצמדה" else "הצמד") },
                                leadingIcon = { Icon(Icons.Filled.PushPin, contentDescription = null) },
                                onClick = { menu = false; onTogglePin() },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(if (task.done) "החזר לפעילות" else "הושלם") },
                            leadingIcon = {
                                Icon(if (task.done) Icons.Filled.Undo else Icons.Filled.CheckCircle, contentDescription = null)
                            },
                            onClick = { menu = false; onToggle() },
                        )
                        DropdownMenuItem(
                            text = { Text("העבר למידע") },
                            leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null) },
                            onClick = { menu = false; onMoveToInfo() },
                        )
                        DropdownMenuItem(
                            text = { Text("מחיקה", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = {
                                Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            },
                            onClick = { menu = false; onDelete() },
                        )
                    }
                }
            }
        }
        if (expanded) SubtasksSection(task, onAddSub, onToggleSub)
        }
    }
}

@Composable
private fun SubtasksSection(
    task: Task,
    onAdd: (String) -> Unit,
    onToggle: (Subtask) -> Unit,
) {
    var doneOpen by rememberSaveable(task.id) { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    val bringIntoView = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    val open = task.subtasks.filter { !it.done }
    val done = task.subtasks.filter { it.done }.sortedByDescending { it.completedAt ?: 0L }
    val addNow = {
        if (text.isNotBlank()) {
            onAdd(text.trim())
            text = ""
        }
    }

    Column(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            placeholder = { Text("הוסף תת משימה…") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { addNow() }),
            trailingIcon = {
                IconButton(onClick = { addNow() }, enabled = text.isNotBlank()) {
                    Icon(Icons.Filled.Add, contentDescription = "הוסף")
                }
            },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 4.dp)
                .bringIntoViewRequester(bringIntoView)
                .onFocusChanged { state ->
                    if (state.isFocused) {
                        scope.launch {
                            delay(350) // wait for the keyboard to finish opening
                            bringIntoView.bringIntoView()
                        }
                    }
                },
        )

        open.forEach { SubtaskRow(it, onToggle) }

        if (done.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { doneOpen = !doneOpen }
                    .padding(vertical = 8.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "הושלמו (${done.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    if (doneOpen) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowUp,
                    contentDescription = null, tint = MaterialTheme.colorScheme.outline,
                )
            }
            if (doneOpen) {
                done.forEach { SubtaskRow(it, onToggle) }
                Text(
                    "תת משימות שהושלמו נמחקות אוטומטית אחרי 3 ימים.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
        }
    }
}

@Composable
private fun SubtaskRow(sub: Subtask, onToggle: (Subtask) -> Unit) {
    // The circle stays level with the first line of text, even when the title wraps
    Row(verticalAlignment = Alignment.Top) {
        IconButton(onClick = { onToggle(sub) }, modifier = Modifier.size(40.dp)) {
            Icon(
                if (sub.done) Icons.Filled.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                contentDescription = if (sub.done) "בטל השלמה" else "סמן כהושלם",
                tint = if (sub.done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
            )
        }
        Text(
            sub.title,
            modifier = Modifier.weight(1f).padding(start = 4.dp, end = 8.dp, top = 8.dp),
            style = MaterialTheme.typography.bodyLarge,
            textDecoration = if (sub.done) TextDecoration.LineThrough else null,
            color = if (sub.done) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f) else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun Meta(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(4.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = color)
    }
}

private fun pickDateTime(context: Context, initial: Long?, onPicked: (Long) -> Unit) {
    val cal = Calendar.getInstance().apply { if (initial != null) timeInMillis = initial }
    DatePickerDialog(context, { _, y, m, d ->
        TimePickerDialog(context, { _, h, min ->
            cal.set(y, m, d, h, min, 0)
            cal.set(Calendar.MILLISECOND, 0)
            onPicked(cal.timeInMillis)
        }, cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), true).show()
    }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
}

@Composable
private fun TaskEditorDialog(
    initial: Task?,
    defaultDue: Long?,
    onDismiss: () -> Unit,
    onSave: (Task) -> Unit,
    onDelete: (() -> Unit)?,
) {
    val context = LocalContext.current
    var title by remember { mutableStateOf(initial?.title ?: "") }
    var notes by remember { mutableStateOf(initial?.notes ?: "") }
    var dueAt by remember { mutableStateOf(initial?.dueAt ?: defaultDue) }
    var priority by remember { mutableIntStateOf(initial?.priority ?: 1) }
    var category by remember { mutableStateOf(initial?.category ?: "") }
    var estimate by remember { mutableStateOf(initial?.estimateMin?.takeIf { it > 0 }?.toString() ?: "") }
    var reminder by remember { mutableStateOf(initial?.reminder ?: false) }
    val today = LocalDate.now()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "משימה חדשה" else "עריכת משימה") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = title, onValueChange = { title = it },
                    label = { Text("מה צריך לעשות?") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = notes, onValueChange = { notes = it },
                    label = { Text("הערות") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )

                Text("מועד", style = MaterialTheme.typography.labelLarge)
                val dueDay = dueAt?.toLocalDate()
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = dueDay == today,
                        onClick = { dueAt = dueOn(today, dueAt) },
                        label = { Text("היום") },
                    )
                    FilterChip(
                        selected = dueDay == today.plusDays(1),
                        onClick = { dueAt = dueOn(today.plusDays(1), dueAt) },
                        label = { Text("מחר") },
                    )
                    FilterChip(
                        selected = dueAt == null,
                        onClick = { dueAt = null; reminder = false },
                        label = { Text("ללא") },
                    )
                }
                AssistChip(
                    onClick = { pickDateTime(context, dueAt) { dueAt = it } },
                    label = { Text(dueAt?.let { "📅 " + formatDue(it) + " · שנה" } ?: "בחר תאריך ושעה") },
                    leadingIcon = { Icon(Icons.Filled.Event, contentDescription = null) },
                )
                if (dueAt != null) {
                    val t = dueAt!!.toLocalDateTime()
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("בוקר" to 9, "צהריים" to 12, "אחה״צ" to 16, "ערב" to 20).forEach { (name, h) ->
                            FilterChip(
                                selected = t.hour == h && t.minute == 0,
                                onClick = { dueAt = withTime(dueAt!!, h, 0) },
                                label = { Text("$name ${"%02d".format(h)}:00") },
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("תזכורת", style = MaterialTheme.typography.labelLarge)
                        Text(
                            if (dueAt == null) "בחר מועד כדי להפעיל" else "התראה בזמן המשימה",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Switch(checked = reminder, onCheckedChange = { reminder = it }, enabled = dueAt != null)
                }

                Text("עדיפות", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(2, 1, 0).forEach { p ->
                        FilterChip(
                            selected = priority == p,
                            onClick = { priority = p },
                            label = { Text(priorityLabel(p)) },
                            leadingIcon = {
                                Icon(Icons.Filled.Flag, contentDescription = null, tint = priorityColor(p), modifier = Modifier.size(18.dp))
                            },
                        )
                    }
                }

                OutlinedTextField(
                    value = estimate,
                    onValueChange = { v -> estimate = v.filter { it.isDigit() }.take(4) },
                    label = { Text("זמן משוער (דקות)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(15, 30, 45, 60, 90, 120).forEach { m ->
                        SuggestionChip(onClick = { estimate = m.toString() }, label = { Text(formatMinutes(m)) })
                    }
                }

                OutlinedTextField(
                    value = category, onValueChange = { category = it },
                    label = { Text("קטגוריה") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CATEGORY_SUGGESTIONS.forEach { c ->
                        SuggestionChip(onClick = { category = c }, label = { Text(c) })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank(),
                onClick = {
                    val base = initial ?: Task(title = "")
                    onSave(
                        base.copy(
                            title = title.trim(),
                            notes = notes.trim(),
                            dueAt = dueAt,
                            priority = priority,
                            category = category.trim(),
                            estimateMin = estimate.toIntOrNull() ?: 0,
                            reminder = reminder && dueAt != null,
                        )
                    )
                },
            ) { Text("שמור") }
        },
        dismissButton = {
            Row {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) { Text("מחק", color = MaterialTheme.colorScheme.error) }
                }
                TextButton(onClick = onDismiss) { Text("ביטול") }
            }
        },
        shape = RoundedCornerShape(24.dp),
    )
}
