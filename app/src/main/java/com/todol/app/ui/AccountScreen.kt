package com.todol.app.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.todol.app.SyncStatus
import com.todol.app.TodoViewModel
import com.todol.app.sync.PasswordRules
import java.time.LocalDate

/** The account tab: locked behind fingerprint / device PIN, exactly like the Info tab. */
@Composable
fun AccountTab(vm: TodoViewModel, onClose: () -> Unit) {
    LockGate(vm, title = "החשבון נעול", message = "אמת זהות עם טביעת אצבע או קוד המכשיר כדי לגשת לחשבון ולגיבוי.") {
        AccountScreen(vm, firstRun = false, onClose = onClose)
    }
}

/**
 * Create an account / sign in, and manage the signed-in account.
 * [firstRun] = shown once after the update as a full screen; otherwise it replaces the Statistics tab while open.
 */
@Composable
fun AccountScreen(vm: TodoViewModel, firstRun: Boolean, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val frame = if (firstRun) Modifier.fillMaxSize().systemBarsPadding().imePadding() else Modifier.fillMaxSize()
    Surface(modifier = frame, color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "חשבון וגיבוי", style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = "סגור") }
            }
            vm.accountMessage?.let { m ->
                Card(
                    Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = if (m.error) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                    ),
                ) { Text(m.text, Modifier.padding(14.dp), style = MaterialTheme.typography.bodyMedium) }
            }
            when {
                !vm.syncAvailable -> ServerSetup(vm, editing = true)
                !vm.account.signedIn -> {
                    SignInForm(vm, firstRun, onClose)
                    ServerSetup(vm, editing = false)
                }
                else -> SignedIn(vm)
            }
            BackupCard(vm)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Server address
// ---------------------------------------------------------------------------------------------

@Composable
private fun ServerSetup(vm: TodoViewModel, editing: Boolean) {
    var open by rememberSaveable { mutableStateOf(editing) }
    var address by rememberSaveable { mutableStateOf(vm.syncEndpoint) }
    var bad by remember { mutableStateOf(false) }

    if (!open) {
        TextButton(onClick = { open = true }) { Text("כתובת שרת הסנכרון") }
        return
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("שרת הסנכרון", style = MaterialTheme.typography.titleMedium)
            if (!vm.syncAvailable) {
                Text(
                    "כדי לגבות את המידע בענן צריך שרת קטן וחינמי משלך (Cloudflare). ההוראות נמצאות בקובץ server/README.md בריפו. " +
                        "אחרי שהקמת אותו, הדבק כאן את הכתובת שלו.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            OutlinedTextField(
                value = address,
                onValueChange = { address = it; bad = false },
                label = { Text("כתובת (https://…)") },
                singleLine = true,
                isError = bad,
                supportingText = if (bad) ({ Text("הכתובת צריכה להתחיל ב-https://") }) else null,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { if (vm.saveEndpoint(address)) { address = vm.syncEndpoint; vm.testServer() } else bad = true }) {
                    Text("שמור ובדוק")
                }
                if (vm.syncAvailable) {
                    OutlinedButton(onClick = { vm.testServer() }) { Text("בדוק חיבור") }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Create account / sign in
// ---------------------------------------------------------------------------------------------

@Composable
private fun SignInForm(vm: TodoViewModel, firstRun: Boolean, onClose: () -> Unit) {
    var register by rememberSaveable { mutableStateOf(true) }
    var username by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var confirm by rememberSaveable { mutableStateOf("") }
    var show by rememberSaveable { mutableStateOf(false) }
    var understood by rememberSaveable { mutableStateOf(false) }
    val busy = vm.accountBusy

    val userOk = username.trim().length >= 3
    val problem = if (register && password.isNotEmpty()) PasswordRules.problem(password, username) else null
    val canSubmit = !busy && userOk && password.isNotEmpty() &&
        (!register || (PasswordRules.problem(password, username) == null && confirm == password && understood))

    Text(
        if (register) "צור חשבון כדי שהמידע שלך יישמר בענן, ותוכל להתחבר ממכשיר אחר גם אם הטלפון הזה ילך לאיבוד."
        else "התחבר לחשבון הקיים. המידע שבחשבון יתמזג עם המידע שבטלפון הזה.",
        style = MaterialTheme.typography.bodyMedium,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = register, onClick = { register = true; vm.accountMessage = null }, label = { Text("יצירת חשבון") })
        FilterChip(selected = !register, onClick = { register = false; vm.accountMessage = null }, label = { Text("התחברות") })
    }

    OutlinedTextField(
        value = username,
        onValueChange = { username = it },
        label = { Text("שם משתמש") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None),
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = password,
        onValueChange = { password = it },
        label = { Text("סיסמה") },
        singleLine = true,
        isError = problem != null,
        supportingText = problem?.let { p -> ({ Text(p) }) },
        visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, keyboardType = KeyboardType.Password),
        trailingIcon = {
            IconButton(onClick = { show = !show }) {
                Icon(if (show) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = if (show) "הסתר" else "הצג")
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )

    if (register) {
        val strength = PasswordRules.strength(password)
        if (password.isNotEmpty()) {
            LinearProgressIndicator(
                progress = { (strength + 1) / 5f },
                color = when (strength) {
                    0, 1 -> MaterialTheme.colorScheme.error
                    2 -> Color(0xFFF59E0B)
                    else -> Color(0xFF16A34A)
                },
                modifier = Modifier.fillMaxWidth().height(6.dp),
            )
            Text(
                "חוזק הסיסמה: " + listOf("חלשה", "חלשה", "בינונית", "טובה", "חזקה")[strength],
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.outline,
            )
        }
        OutlinedTextField(
            value = confirm,
            onValueChange = { confirm = it },
            label = { Text("אימות סיסמה") },
            singleLine = true,
            isError = confirm.isNotEmpty() && confirm != password,
            supportingText = if (confirm.isNotEmpty() && confirm != password) ({ Text("הסיסמאות לא זהות") }) else null,
            visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth(),
        )
        Card(
            Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("חשוב לדעת", fontWeight = FontWeight.Bold)
                Text(
                    "המידע מוצפן בטלפון לפני שהוא נשלח, ורק הסיסמה שלך פותחת אותו. לכן אם תשכח את הסיסמה אי אפשר לשחזר את המידע שבענן, " +
                        "לא אני, לא השרת ולא אף אחד אחר. בחר סיסמה שתזכור.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = understood, onCheckedChange = { understood = it })
                    Text("הבנתי", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }

    Button(
        onClick = { if (register) vm.register(username, password) else vm.login(username, password) },
        enabled = canSubmit,
        modifier = Modifier.fillMaxWidth(),
    ) { Text(if (register) "צור חשבון" else "התחבר") }
    if (busy) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            Text("מצפין ומתחבר… זה לוקח כמה שניות", style = MaterialTheme.typography.bodySmall)
        }
    }
    if (firstRun) {
        TextButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("אחר כך, המשך בלי חשבון") }
    }
}

// ---------------------------------------------------------------------------------------------
// Backup to a file (no server, no account)
// ---------------------------------------------------------------------------------------------

@Composable
private fun BackupCard(vm: TodoViewModel) {
    var askNewPassword by remember { mutableStateOf(false) }
    var pendingPassword by remember { mutableStateOf<String?>(null) }
    var fileToOpen by remember { mutableStateOf<Uri?>(null) }

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val password = pendingPassword
        pendingPassword = null
        if (uri != null && password != null) vm.exportBackup(uri, password)
    }
    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) fileToOpen = uri
    }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("גיבוי לקובץ", style = MaterialTheme.typography.titleMedium)
            Text(
                "שומר את כל המידע בקובץ מוצפן אחד שאפשר לשמור בכל מקום (דרייב, מייל, כרטיס זיכרון). עובד בלי חשבון ובלי שרת. " +
                    "לשחזור צריך את סיסמת הגיבוי.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { askNewPassword = true }, enabled = !vm.backupBusy) { Text("שמור גיבוי") }
                OutlinedButton(onClick = { openLauncher.launch(arrayOf("*/*")) }, enabled = !vm.backupBusy) { Text("שחזר מקובץ") }
            }
            if (vm.backupBusy) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text("מצפין…", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }

    if (askNewPassword) {
        var pw by remember { mutableStateOf("") }
        var again by remember { mutableStateOf("") }
        val problem = if (pw.isNotEmpty()) PasswordRules.problem(pw, "") else null
        AlertDialog(
            onDismissRequest = { askNewPassword = false },
            title = { Text("סיסמה לגיבוי") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "הסיסמה הזאת נפרדת מסיסמת החשבון ואי אפשר לשחזר אותה. בלעדיה הקובץ לא ייפתח לעולם.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = pw, onValueChange = { pw = it }, label = { Text("סיסמה") }, singleLine = true,
                        isError = problem != null, supportingText = problem?.let { p -> ({ Text(p) }) },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, keyboardType = KeyboardType.Password),
                    )
                    OutlinedTextField(
                        value = again, onValueChange = { again = it }, label = { Text("אימות") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, keyboardType = KeyboardType.Password),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = pw.isNotEmpty() && problem == null && pw == again,
                    onClick = {
                        pendingPassword = pw
                        askNewPassword = false
                        saveLauncher.launch("cockpit-backup-${LocalDate.now()}.ckbak")
                    },
                ) { Text("המשך") }
            },
            dismissButton = { TextButton(onClick = { askNewPassword = false }) { Text("ביטול") } },
        )
    }

    fileToOpen?.let { uri ->
        var pw by remember(uri) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { fileToOpen = null },
            title = { Text("שחזור מגיבוי") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "הגיבוי יתמזג עם המידע שבטלפון. עריכות חדשות יותר נשארות, ומה שמחקת אחרי הגיבוי נשאר מחוק.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = pw, onValueChange = { pw = it }, label = { Text("סיסמת הגיבוי") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, keyboardType = KeyboardType.Password),
                    )
                }
            },
            confirmButton = {
                TextButton(enabled = pw.isNotEmpty(), onClick = { vm.importBackup(uri, pw); fileToOpen = null }) { Text("שחזר") }
            },
            dismissButton = { TextButton(onClick = { fileToOpen = null }) { Text("ביטול") } },
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Signed in
// ---------------------------------------------------------------------------------------------

@Composable
private fun SignedIn(vm: TodoViewModel) {
    val account = vm.account
    var changePassword by remember { mutableStateOf(false) }
    var signOut by remember { mutableStateOf(false) }
    var deleteCloud by remember { mutableStateOf(false) }
    val busy = vm.accountBusy

    val status = when (vm.syncStatus) {
        SyncStatus.SYNCING -> "מסנכרן…"
        SyncStatus.OFFLINE -> "אין חיבור. יסונכרן אוטומטית כשיהיה."
        SyncStatus.ERROR -> "שגיאה בסנכרון"
        SyncStatus.IDLE -> if (account.lastSyncAt > 0) "סונכרן ${ago(account.lastSyncAt)}" else "עדיין לא סונכרן"
    }
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                when (vm.syncStatus) {
                    SyncStatus.OFFLINE, SyncStatus.ERROR -> Icons.Filled.CloudOff
                    SyncStatus.SYNCING -> Icons.Filled.Cloud
                    SyncStatus.IDLE -> Icons.Filled.CloudDone
                },
                contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp),
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("מחובר כ-${account.username}", style = MaterialTheme.typography.titleMedium)
                Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
            }
        }
    }
    Text(
        "כל שינוי נשמר בענן אוטומטית. המידע מוצפן בטלפון, והשרת רואה רק טקסט מוצפן. " +
            "התנתקות או מחיקת החשבון מוחקות את המידע גם מהטלפון הזה.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
    )
    Button(onClick = { vm.syncNow() }, enabled = vm.syncStatus != SyncStatus.SYNCING && !busy, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Filled.Sync, contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text("סנכרן עכשיו")
    }
    Text(
        "פעולות רגישות: כדי שהכפתור יהפוך לפעיל, לחץ קודם על כפתורי האימות שמתחתיו, לפי הסדר.",
        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline,
    )
    GuardedAction("שנה סיסמה", verifications = 2, enabled = !busy) { changePassword = true }
    GuardedAction("התנתק", verifications = 2, enabled = !busy) { signOut = true }
    GuardedAction("מחק את החשבון", verifications = 3, enabled = !busy, destructive = true) { deleteCloud = true }
    if (busy) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            Text("רגע…", style = MaterialTheme.typography.bodySmall)
        }
    }

    // Change password: 2 steps
    if (changePassword) ChangePasswordFlow(vm, onDone = { changePassword = false })

    // Sign out (which also empties this phone): 2 steps
    if (signOut) {
        StepsConfirm(
            what = "התנתקות",
            messages = listOf(
                "בטוח שאתה רוצה להתנתק?",
                "ההתנתקות מוחקת את כל המידע מהטלפון הזה: משימות, סיסמאות והגדרות. " +
                    "הוא נשאר שמור בענן, ותקבל אותו בחזרה כשתתחבר שוב עם אותו משתמש וסיסמה.",
            ),
            typeWord = false,
            confirmLabel = "התנתק ומחק מהטלפון",
            onConfirm = { signOut = false; vm.signOut() },
            onCancel = { signOut = false },
        )
    }

    // Delete the account (cloud and this phone): 3 steps
    if (deleteCloud) {
        StepsConfirm(
            what = "מחיקת החשבון",
            messages = listOf(
                "בטוח שאתה רוצה למחוק את החשבון?",
                "הגיבוי בענן יימחק לצמיתות, וכל המידע שבטלפון הזה יימחק איתו: משימות, סיסמאות והגדרות. אי אפשר לשחזר את זה.",
            ),
            typeWord = true,
            confirmLabel = "מחק הכל",
            onConfirm = { deleteCloud = false; vm.deleteCloudAccount() },
            onCancel = { deleteCloud = false },
        )
    }
}

/**
 * A sensitive button that stays disabled until [verifications] verification buttons were pressed, in order.
 * Pressing the action resets them, so every attempt starts from zero.
 */
@Composable
private fun GuardedAction(label: String, verifications: Int, enabled: Boolean, destructive: Boolean = false, onActivate: () -> Unit) {
    var pressed by remember { mutableIntStateOf(0) }
    val ready = pressed >= verifications && enabled
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (destructive) {
            Button(
                onClick = { pressed = 0; onActivate() },
                enabled = ready,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(label) }
        } else {
            OutlinedButton(onClick = { pressed = 0; onActivate() }, enabled = ready, modifier = Modifier.fillMaxWidth()) { Text(label) }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("אימות:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline)
            repeat(verifications) { i ->
                FilterChip(
                    selected = pressed > i,
                    enabled = enabled && pressed >= i,
                    onClick = { if (pressed == i) pressed = i + 1 },
                    label = { Text("${i + 1}") },
                    leadingIcon = if (pressed > i) ({ Icon(Icons.Filled.Check, contentDescription = null, Modifier.size(18.dp)) }) else null,
                )
            }
        }
    }
}

/** Two steps: pick the new password, then confirm. */
@Composable
private fun ChangePasswordFlow(vm: TodoViewModel, onDone: () -> Unit) {
    var step by remember { mutableIntStateOf(1) }
    var pw by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    val problem = if (pw.isNotEmpty()) PasswordRules.problem(pw, vm.account.username) else null

    if (step == 1) {
        AlertDialog(
            onDismissRequest = onDone,
            title = { Text("שינוי סיסמה – שלב 1 מתוך 2") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = pw, onValueChange = { pw = it }, label = { Text("סיסמה חדשה") }, singleLine = true,
                        isError = problem != null, supportingText = problem?.let { p -> ({ Text(p) }) },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, keyboardType = KeyboardType.Password),
                    )
                    OutlinedTextField(
                        value = again, onValueChange = { again = it }, label = { Text("אימות") }, singleLine = true,
                        isError = again.isNotEmpty() && again != pw,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, keyboardType = KeyboardType.Password),
                    )
                }
            },
            confirmButton = {
                TextButton(enabled = pw.isNotEmpty() && problem == null && pw == again, onClick = { step = 2 }) { Text("המשך") }
            },
            dismissButton = { TextButton(onClick = onDone) { Text("ביטול") } },
        )
    } else {
        AlertDialog(
            onDismissRequest = onDone,
            title = { Text("שינוי סיסמה – שלב 2 מתוך 2") },
            text = {
                Text(
                    "בשאר המכשירים תצטרך להתחבר מחדש עם הסיסמה החדשה. " +
                        "אם תשכח אותה, אי אפשר לשחזר את המידע שבענן. לשנות את הסיסמה?",
                )
            },
            confirmButton = { TextButton(onClick = { vm.changePassword(pw); onDone() }) { Text("שנה סיסמה") } },
            dismissButton = { TextButton(onClick = onDone) { Text("ביטול") } },
        )
    }
}

/**
 * A row of confirmation dialogs, one per message. With [typeWord] there is one more at the end
 * that asks to type the word "מחק". The last dialog carries the red confirm button.
 */
@Composable
private fun StepsConfirm(
    what: String,
    messages: List<String>,
    typeWord: Boolean,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    val total = messages.size + if (typeWord) 1 else 0
    var step by remember { mutableIntStateOf(0) }
    var typed by remember { mutableStateOf("") }
    val title = "$what – שלב ${step + 1} מתוך $total"

    if (step < messages.size) {
        val isLast = step == messages.size - 1 && !typeWord
        AlertDialog(
            onDismissRequest = onCancel,
            title = { Text(title) },
            text = { Text(messages[step]) },
            confirmButton = {
                if (isLast) {
                    TextButton(onClick = onConfirm) { Text(confirmLabel, color = MaterialTheme.colorScheme.error) }
                } else {
                    TextButton(onClick = { step += 1 }) { Text("המשך") }
                }
            },
            dismissButton = { TextButton(onClick = onCancel) { Text("ביטול") } },
        )
    } else {
        AlertDialog(
            onDismissRequest = onCancel,
            title = { Text(title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("אישור סופי: כדי להמשיך כתוב את המילה \"מחק\".")
                    OutlinedTextField(value = typed, onValueChange = { typed = it }, singleLine = true, placeholder = { Text("מחק") })
                }
            },
            confirmButton = {
                TextButton(enabled = typed.trim() == "מחק", onClick = onConfirm) {
                    Text(confirmLabel, color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = onCancel) { Text("ביטול") } },
        )
    }
}

private fun ago(at: Long): String {
    val minutes = (System.currentTimeMillis() - at) / 60_000
    return when {
        minutes < 1 -> "הרגע"
        minutes < 60 -> "לפני $minutes דק׳"
        minutes < 24 * 60 -> "לפני ${minutes / 60} שעות"
        else -> "לפני ${minutes / (24 * 60)} ימים"
    }
}
