@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.todol.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.todol.app.TodoViewModel
import com.todol.app.VaultAuth
import com.todol.app.data.VaultEntry
import com.todol.app.data.VaultField
import com.todol.app.data.VaultType
import com.todol.app.data.template
import com.todol.app.toLocalDate
import kotlinx.coroutines.delay
import java.security.SecureRandom
import java.time.format.DateTimeFormatter

private val DATE_FMT = DateTimeFormatter.ofPattern("d/M/yyyy")
private const val CLIP_LABEL_SECRET = "cockpit-secret"

private fun typeColor(t: VaultType): Color = when (t) {
    VaultType.PASSWORD -> Color(0xFF6366F1)
    VaultType.SUBSCRIPTION -> Color(0xFF14B8A6)
    VaultType.CODE -> Color(0xFFF59E0B)
    VaultType.NOTE -> Color(0xFF94A3B8)
}

internal fun Context.findActivity(): FragmentActivity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is FragmentActivity) return c
        c = c.baseContext
    }
    return null
}

// ---------------------------------------------------------------------------------------------
// Entry point: lock screen, then the vault itself
// ---------------------------------------------------------------------------------------------

@Composable
fun InfoScreen(vm: TodoViewModel) {
    LockGate(vm, title = "המידע נעול", message = "אמת זהות עם טביעת אצבע או קוד המכשיר כדי להציג את הסיסמאות שלך.") {
        VaultContent(vm)
    }
}

/**
 * Fingerprint / device-PIN gate shared by the Info and Account tabs. One unlock opens both,
 * and both lock again after the app has been in the background for a minute.
 */
@Composable
internal fun LockGate(vm: TodoViewModel, title: String, message: String, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val lockAvailable = remember { VaultAuth.isAvailable(context) }
    val locked = vm.vaultLocked

    // Ask for fingerprint / PIN when the tab opens (or when the app comes back after a while)
    LaunchedEffect(locked) {
        if (locked) {
            if (!lockAvailable || activity == null) {
                vm.unlockVault()
            } else {
                delay(300)
                VaultAuth.prompt(activity, onSuccess = { vm.unlockVault() }, onFail = {})
            }
        }
    }

    if (locked) {
        LockedView(
            title = title,
            message = message,
            onUnlock = {
                if (activity != null && lockAvailable) {
                    VaultAuth.prompt(activity, onSuccess = { vm.unlockVault() }, onFail = {})
                } else {
                    vm.unlockVault()
                }
            },
        )
    } else {
        content()
    }
}

@Composable
private fun LockedView(title: String, message: String, onUnlock: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            Icons.Filled.Lock, contentDescription = null,
            modifier = Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.outline,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onUnlock) {
            Icon(Icons.Filled.LockOpen, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("פתח")
        }
    }
}

// ---------------------------------------------------------------------------------------------
// The vault list
// ---------------------------------------------------------------------------------------------

@Composable
private fun VaultContent(vm: TodoViewModel) {
    val entries by vm.vault.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var typeFilter by rememberSaveable { mutableStateOf<VaultType?>(null) }
    var creating by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<VaultEntry?>(null) }
    var deleting by remember { mutableStateOf<VaultEntry?>(null) }
    var returning by remember { mutableStateOf<VaultEntry?>(null) }

    val visible = remember(entries, query, typeFilter) {
        val q = query.trim().lowercase()
        entries
            .filter { e ->
                (typeFilter == null || e.type == typeFilter) &&
                    (q.isEmpty() ||
                        e.title.lowercase().contains(q) ||
                        e.notes.lowercase().contains(q) ||
                        e.fields.any { f ->
                            !f.secret && (f.value.lowercase().contains(q) || f.label.lowercase().contains(q))
                        })
            }
            .sortedWith(compareByDescending<VaultEntry> { it.pinned }.thenBy { it.title.lowercase() })
    }

    if (creating || editing != null) {
        EntryEditor(
            initial = editing,
            onClose = { creating = false; editing = null },
            onSave = { vm.saveEntry(it); creating = false; editing = null },
        )
    } else {
        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("מידע", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                            Text(
                                if (entries.isEmpty()) "הסיסמאות וההרשמות שלך – במקום אחד"
                                else "${entries.size} פריטים שמורים",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.outline,
                            )
                        }
                        IconButton(onClick = { vm.lockVault() }) {
                            Icon(Icons.Filled.Lock, contentDescription = "נעל")
                        }
                    }
                }
                item {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("חיפוש…") },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        trailingIcon = {
                            if (query.isNotEmpty()) {
                                IconButton(onClick = { query = "" }) {
                                    Icon(Icons.Filled.Close, contentDescription = "נקה")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VaultType.entries.forEach { t ->
                            FilterChip(
                                selected = typeFilter == t,
                                onClick = { typeFilter = if (typeFilter == t) null else t },
                                label = { Text("${t.emoji} ${t.label}") },
                            )
                        }
                    }
                }
                if (visible.isEmpty()) {
                    item { EmptyInfo(hasAny = entries.isNotEmpty()) }
                }
                items(visible, key = { it.id }) { entry ->
                    VaultCard(
                        entry,
                        onEdit = { editing = entry },
                        onPin = { vm.toggleEntryPin(entry) },
                        onDelete = { deleting = entry },
                        onMoveToTasks = if (entry.type == VaultType.NOTE) ({ returning = entry }) else null,
                    )
                }
            }
            ExtendedFloatingActionButton(
                onClick = { creating = true },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("הוסף מידע") },
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            )
        }
    }

    returning?.let { entry ->
        AlertDialog(
            onDismissRequest = { returning = null },
            title = { Text("להחזיר למשימות?") },
            text = {
                Text(
                    "\"${entry.title}\" תימחק מטאב מידע ותופיע ברשימת המשימות, " +
                        "עם המועד והעדיפות שלה ושורות ה-☐ כתתי-משימות.",
                )
            },
            confirmButton = { TextButton(onClick = { vm.moveInfoToTasks(entry); returning = null }) { Text("החזר") } },
            dismissButton = { TextButton(onClick = { returning = null }) { Text("ביטול") } },
        )
    }

    deleting?.let { entry ->
        TripleDelete(
            entry = entry,
            onDelete = { vm.deleteEntry(entry); deleting = null },
            onCancel = { deleting = null },
        )
    }
}

@Composable
private fun EmptyInfo(hasAny: Boolean) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            Icons.Filled.Lock, contentDescription = null,
            modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.outline,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            if (hasAny) "לא נמצאו תוצאות."
            else "עוד אין כאן מידע. לחץ על \"הוסף מידע\" כדי לשמור סיסמה, הרשמה או קוד.",
            color = MaterialTheme.colorScheme.outline,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun VaultCard(
    entry: VaultEntry,
    onEdit: () -> Unit,
    onPin: () -> Unit,
    onDelete: () -> Unit,
    onMoveToTasks: (() -> Unit)?,
) {
    var expanded by rememberSaveable(entry.id) { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val outline = MaterialTheme.colorScheme.outline
    val subtitle = entry.fields.filter { !it.secret && it.value.isNotBlank() }.take(2).joinToString(" · ") { it.value }

    Card(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
        Column {
            Row(Modifier.height(IntrinsicSize.Min)) {
                Box(Modifier.width(6.dp).fillMaxHeight().background(typeColor(entry.type)))
                Row(
                    Modifier.weight(1f).padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(entry.type.emoji, fontSize = 24.sp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(entry.title, style = MaterialTheme.typography.titleMedium)
                        if (subtitle.isNotEmpty()) {
                            Text(
                                subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = outline,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (entry.pinned) {
                        Icon(
                            Icons.Filled.PushPin, contentDescription = "מוצמד",
                            tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(18.dp),
                        )
                    }
                    // Arrow: points up when closed, down when the details are shown
                    Icon(
                        if (expanded) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowUp,
                        contentDescription = null, tint = outline,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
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
                            DropdownMenuItem(
                                text = { Text(if (entry.pinned) "בטל הצמדה" else "הצמד") },
                                leadingIcon = { Icon(Icons.Filled.PushPin, contentDescription = null) },
                                onClick = { menu = false; onPin() },
                            )
                            if (onMoveToTasks != null) {
                                DropdownMenuItem(
                                    text = { Text("החזר למשימות") },
                                    leadingIcon = { Icon(Icons.Filled.TaskAlt, contentDescription = null) },
                                    onClick = { menu = false; onMoveToTasks() },
                                )
                            }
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
            if (expanded) {
                Column(
                    Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    entry.fields.filter { it.value.isNotBlank() }.forEach { FieldRow(it) }
                    if (entry.notes.isNotBlank()) {
                        Column {
                            Text("הערות", style = MaterialTheme.typography.labelMedium, color = outline)
                            Text(entry.notes, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    Text(
                        "עודכן ${entry.updatedAt.toLocalDate().format(DATE_FMT)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = outline,
                    )
                }
            }
        }
    }
}

@Composable
private fun FieldRow(field: VaultField) {
    val context = LocalContext.current
    var shown by remember { mutableStateOf(false) }
    val isUrl = remember(field.label, field.value) { looksLikeUrl(field.label, field.value) }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(field.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline)
            Text(
                if (field.secret && !shown) "••••••••••" else field.value,
                style = MaterialTheme.typography.bodyLarge,
                fontFamily = if (field.secret) FontFamily.Monospace else null,
            )
        }
        if (field.secret) {
            IconButton(onClick = { shown = !shown }) {
                Icon(
                    if (shown) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                    contentDescription = if (shown) "הסתר" else "הצג",
                )
            }
        }
        if (isUrl) {
            IconButton(onClick = { openUrl(context, field.value) }) {
                Icon(Icons.Filled.OpenInNew, contentDescription = "פתח באתר")
            }
        }
        IconButton(onClick = { copyToClipboard(context, field.label, field.value, field.secret) }) {
            Icon(Icons.Filled.ContentCopy, contentDescription = "העתק")
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Editor (replaces the list while open)
// ---------------------------------------------------------------------------------------------

private var fieldCounter = 0L

private class FieldState(label: String, value: String, secret: Boolean) {
    val id: Long = fieldCounter++
    var label by mutableStateOf(label)
    var value by mutableStateOf(value)
    var secret by mutableStateOf(secret)
    var visible by mutableStateOf(false)
}

@Composable
private fun EntryEditor(initial: VaultEntry?, onClose: () -> Unit, onSave: (VaultEntry) -> Unit) {
    var type by remember { mutableStateOf(initial?.type ?: VaultType.PASSWORD) }
    var title by remember { mutableStateOf(initial?.title ?: "") }
    var notes by remember { mutableStateOf(initial?.notes ?: "") }
    val fields = remember {
        mutableStateListOf<FieldState>().apply {
            val source = initial?.fields ?: VaultType.PASSWORD.template()
            source.forEach { add(FieldState(it.label, it.value, it.secret)) }
        }
    }
    val canSave = title.isNotBlank() || fields.any { it.value.isNotBlank() }

    BackHandler(onBack = onClose)

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = "סגור") }
            Text(
                if (initial == null) "מידע חדש" else "עריכה",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
            Button(
                enabled = canSave,
                onClick = {
                    val saved = fields
                        .filter { it.value.isNotBlank() }
                        .map {
                            VaultField(
                                label = it.label.trim().ifBlank { "שדה" },
                                value = if (it.secret) it.value else it.value.trim(),
                                secret = it.secret,
                            )
                        }
                    val finalTitle = title.trim().ifBlank { saved.firstOrNull { f -> !f.secret }?.value ?: "ללא שם" }
                    val base = initial ?: VaultEntry(type = type, title = finalTitle)
                    onSave(base.copy(type = type, title = finalTitle, fields = saved, notes = notes.trim()))
                },
            ) { Text("שמור") }
        }

        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("סוג", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VaultType.entries.forEach { t ->
                    FilterChip(
                        selected = type == t,
                        onClick = {
                            type = t
                            // A new, still-empty entry gets the fields that fit the chosen type
                            if (initial == null && fields.all { it.value.isBlank() }) {
                                fields.clear()
                                t.template().forEach { fields.add(FieldState(it.label, it.value, it.secret)) }
                            }
                        },
                        label = { Text("${t.emoji} ${t.label}") },
                    )
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("שם (למשל: אינסטגרם)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            fields.forEach { f ->
                key(f.id) { FieldEditor(f, onRemove = { fields.remove(f) }) }
            }

            OutlinedButton(
                onClick = { fields.add(FieldState("", "", false)) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("הוסף שדה")
            }

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("הערות") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun FieldEditor(f: FieldState, onRemove: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = f.label,
                    onValueChange = { f.label = it },
                    label = { Text("שם השדה") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onRemove) {
                    Icon(Icons.Filled.Delete, contentDescription = "הסר שדה", tint = MaterialTheme.colorScheme.error)
                }
            }
            OutlinedTextField(
                value = f.value,
                onValueChange = { f.value = it },
                label = { Text("ערך") },
                singleLine = true,
                visualTransformation = if (f.secret && !f.visible) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = if (f.secret) KeyboardOptions(keyboardType = KeyboardType.Password) else KeyboardOptions.Default,
                trailingIcon = {
                    if (f.secret) {
                        Row {
                            IconButton(onClick = { f.visible = !f.visible }) {
                                Icon(
                                    if (f.visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = if (f.visible) "הסתר" else "הצג",
                                )
                            }
                            IconButton(onClick = { f.value = generatePassword(); f.visible = true }) {
                                Icon(Icons.Filled.Refresh, contentDescription = "צור סיסמה חזקה")
                            }
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = f.secret, onCheckedChange = { f.secret = it })
                Spacer(Modifier.width(8.dp))
                Text("הסתר את הערך (סיסמה / קוד)", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Deleting takes three steps
// ---------------------------------------------------------------------------------------------

@Composable
private fun TripleDelete(entry: VaultEntry, onDelete: () -> Unit, onCancel: () -> Unit) {
    var step by remember(entry.id) { mutableIntStateOf(1) }
    var typed by remember(entry.id) { mutableStateOf("") }

    when (step) {
        1 -> AlertDialog(
            onDismissRequest = onCancel,
            title = { Text("מחיקה – שלב 1 מתוך 3") },
            text = { Text("למחוק את \"${entry.title}\"?") },
            confirmButton = { TextButton(onClick = { step = 2 }) { Text("המשך") } },
            dismissButton = { TextButton(onClick = onCancel) { Text("ביטול") } },
        )
        2 -> AlertDialog(
            onDismissRequest = onCancel,
            title = { Text("מחיקה – שלב 2 מתוך 3") },
            text = { Text("כל מה ששמור בפריט הזה יימחק, כולל סיסמאות וקודים. אי אפשר לשחזר. להמשיך?") },
            confirmButton = { TextButton(onClick = { step = 3 }) { Text("כן, המשך") } },
            dismissButton = { TextButton(onClick = onCancel) { Text("ביטול") } },
        )
        else -> AlertDialog(
            onDismissRequest = onCancel,
            title = { Text("מחיקה – שלב 3 מתוך 3") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("אישור סופי: כדי למחוק לצמיתות כתוב את המילה \"מחק\".")
                    OutlinedTextField(
                        value = typed,
                        onValueChange = { typed = it },
                        singleLine = true,
                        placeholder = { Text("מחק") },
                    )
                }
            },
            confirmButton = {
                TextButton(enabled = typed.trim() == "מחק", onClick = onDelete) {
                    Text("מחק לצמיתות", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = onCancel) { Text("ביטול") } },
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Helpers
// ---------------------------------------------------------------------------------------------

private fun generatePassword(length: Int = 16): String {
    val rnd = SecureRandom()
    val groups = listOf("abcdefghijkmnopqrstuvwxyz", "ABCDEFGHJKLMNPQRSTUVWXYZ", "23456789", "!@#\$%^&*-_=+?")
    val all = groups.joinToString("")
    val chars = groups.map { it[rnd.nextInt(it.length)] }.toMutableList()
    while (chars.size < length) chars.add(all[rnd.nextInt(all.length)])
    java.util.Collections.shuffle(chars, rnd)
    return chars.joinToString("")
}

private fun looksLikeUrl(label: String, value: String): Boolean {
    val v = value.trim()
    if (v.contains(' ') || v.contains('@')) return false
    if (v.startsWith("http://", true) || v.startsWith("https://", true) || v.startsWith("www.", true)) return true
    return (label.contains("אתר") || label.contains("כתובת") || label.contains("שירות")) && v.contains('.')
}

private fun openUrl(context: Context, raw: String) {
    val v = raw.trim()
    val url = if (v.startsWith("http://", true) || v.startsWith("https://", true)) v else "https://$v"
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        Toast.makeText(context, "לא ניתן לפתוח את הכתובת", Toast.LENGTH_SHORT).show()
    }
}

/** Copies to the clipboard. Secrets are marked sensitive and cleared again after 30 seconds (best effort). */
private fun copyToClipboard(context: Context, label: String, text: String, secret: Boolean) {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    val clip = ClipData.newPlainText(if (secret) CLIP_LABEL_SECRET else label, text)
    if (secret) {
        clip.description.extras = PersistableBundle().apply {
            putBoolean("android.content.extra.IS_SENSITIVE", true)
        }
    }
    clipboard.setPrimaryClip(clip)
    // Android 13+ shows its own "copied" confirmation
    if (Build.VERSION.SDK_INT < 33) {
        Toast.makeText(context, "הועתק: $label", Toast.LENGTH_SHORT).show()
    }
    if (secret) {
        Handler(Looper.getMainLooper()).postDelayed({
            try {
                if (Build.VERSION.SDK_INT >= 28) clipboard.clearPrimaryClip()
                else clipboard.setPrimaryClip(ClipData.newPlainText("", ""))
            } catch (_: Exception) {
            }
        }, 30_000)
    }
}
