package com.todol.app

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.todol.app.data.CalendarRepository
import com.todol.app.data.ExamEvent
import com.todol.app.data.StatResets
import com.todol.app.data.Subtask
import com.todol.app.data.Task
import com.todol.app.data.TaskRepository
import com.todol.app.data.VaultEntry
import com.todol.app.data.VaultRepository
import com.todol.app.data.VaultType
import com.todol.app.sync.AccountStore
import com.todol.app.sync.BackupFile
import com.todol.app.sync.HttpTransport
import com.todol.app.sync.Outcome
import com.todol.app.sync.SyncConfig
import com.todol.app.sync.SyncDoc
import com.todol.app.sync.SyncEngine
import com.todol.app.sync.SyncMerge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter

enum class FocusMode { FOCUS, BREAK }

enum class ExamStatus { LOADING, LIVE, OFFLINE }

enum class StatKey(val label: String) {
    DONE_TODAY("הושלמו היום"), STREAK("רצף ימים"), FOCUS_MIN("דקות פוקוס היום"),
    SESSIONS("סשנים היום"), WEEK("גרף 7 הימים"), ALL("כל הסטטיסטיקות")
}

enum class SyncStatus { IDLE, SYNCING, OFFLINE, ERROR }

class AccountInfo(val signedIn: Boolean, val username: String, val lastSyncAt: Long)

/** A line shown on the account screen; [error] picks the colour. */
class AccountMessage(val text: String, val error: Boolean)

data class FocusState(
    val mode: FocusMode = FocusMode.FOCUS,
    val focusSec: Int = 25 * 60,
    val breakLen: Int = 5,
    val remainingSec: Int = 25 * 60,
    val running: Boolean = false,
) {
    val totalSec: Int get() = if (mode == FocusMode.FOCUS) focusSec else breakLen * 60
}

class TodoViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = TaskRepository(app)
    private val ctx get() = getApplication<Application>()

    private val _tasks = MutableStateFlow(repo.loadTasks())
    val tasks: StateFlow<List<Task>> = _tasks.asStateFlow()

    /** Deleted task ids with the time of deletion, kept so that other phones delete them too. */
    private var taskTombs: Map<Long, Long> = repo.loadTombstones()

    private fun commit(list: List<Task>) {
        val now = System.currentTimeMillis()
        val before = _tasks.value.associateBy { it.id }
        // Mark what really changed (so the newest edit wins between phones) and remember what was deleted
        val stamped = list.map { t ->
            val old = before[t.id]
            if (old == null || old.copy(updatedAt = t.updatedAt) != t) t.copy(updatedAt = now) else t
        }
        val kept = stamped.mapTo(HashSet()) { it.id }
        val removed = before.keys.filter { it !in kept }
        if (removed.isNotEmpty()) {
            taskTombs = taskTombs + removed.associateWith { now }
            repo.saveTombstones(taskTombs)
        }
        _tasks.value = stamped
        repo.saveTasks(stamped)
        markDirty()
    }

    fun save(task: Task) {
        val list = _tasks.value
        commit(
            if (list.any { it.id == task.id }) list.map { if (it.id == task.id) task else it }
            else list + task
        )
        ReminderScheduler.sync(ctx, task)
    }

    fun toggleDone(task: Task) {
        val nowDone = !task.done
        save(task.copy(done = nowDone, completedAt = if (nowDone) System.currentTimeMillis() else null))
    }

    fun delete(task: Task) {
        commit(_tasks.value.filterNot { it.id == task.id })
        ReminderScheduler.cancel(ctx, task.alarmCode)
    }

    private fun update(task: Task, change: (Task) -> Task) {
        val current = _tasks.value.firstOrNull { it.id == task.id } ?: return
        save(change(current))
    }

    fun togglePin(task: Task) = update(task) { it.copy(pinned = !it.pinned) }

    fun addSubtask(task: Task, title: String) = update(task) { t ->
        val id = maxOf(System.currentTimeMillis(), (t.subtasks.maxOfOrNull { it.id } ?: 0L) + 1)
        t.copy(subtasks = t.subtasks + Subtask(id, title))
    }

    fun toggleSubtask(task: Task, sub: Subtask) = update(task) { t ->
        t.copy(subtasks = t.subtasks.map {
            if (it.id != sub.id) it
            else if (it.done) it.copy(done = false, completedAt = null)
            else it.copy(done = true, completedAt = System.currentTimeMillis())
        })
    }

    /** Completed subtasks are removed automatically 3 days after being completed. */
    fun cleanupSubtasks() {
        val limit = System.currentTimeMillis() - 3L * 24 * 3600 * 1000
        var changed = false
        val cleaned = _tasks.value.map { t ->
            val kept = t.subtasks.filterNot { it.done && (it.completedAt ?: 0L) < limit }
            if (kept.size != t.subtasks.size) {
                changed = true
                t.copy(subtasks = kept)
            } else t
        }
        if (changed) commit(cleaned)
    }

    fun clearDone() {
        commit(_tasks.value.filterNot { it.done })
    }

    // ---------- Info vault ----------

    private val vaultRepo = VaultRepository(app)
    private val _vault = MutableStateFlow(vaultRepo.load())
    val vault: StateFlow<List<VaultEntry>> = _vault.asStateFlow()

    private var vaultTombs: Map<Long, Long> = vaultRepo.loadTombstones()

    private fun commitVault(list: List<VaultEntry>) {
        val kept = list.mapTo(HashSet()) { it.id }
        val removed = _vault.value.map { it.id }.filter { it !in kept }
        if (removed.isNotEmpty()) {
            val now = System.currentTimeMillis()
            vaultTombs = vaultTombs + removed.associateWith { now }
            vaultRepo.saveTombstones(vaultTombs)
        }
        _vault.value = list
        vaultRepo.save(list)
        markDirty()
    }

    fun saveEntry(entry: VaultEntry) {
        val stamped = entry.copy(updatedAt = System.currentTimeMillis())
        val list = _vault.value
        commitVault(
            if (list.any { it.id == stamped.id }) list.map { if (it.id == stamped.id) stamped else it }
            else list + stamped
        )
    }

    fun toggleEntryPin(entry: VaultEntry) = saveEntry(entry.copy(pinned = !entry.pinned))

    fun deleteEntry(entry: VaultEntry) = commitVault(_vault.value.filterNot { it.id == entry.id })

    /** Turns a task into a note in the Info tab (title, notes, subtasks and due date) and removes it from the task list. */
    fun moveTaskToInfo(task: Task) {
        val t = _tasks.value.firstOrNull { it.id == task.id } ?: return
        val notes = buildString {
            if (t.notes.isNotBlank()) append(t.notes.trim())
            if (t.subtasks.isNotEmpty()) {
                if (isNotEmpty()) append("\n\n")
                append(t.subtasks.joinToString("\n") { (if (it.done) "☑ " else "☐ ") + it.title })
            }
            t.dueAt?.let {
                if (isNotEmpty()) append("\n\n")
                append("מועד: ").append(it.toLocalDateTime().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")))
            }
        }
        val now = System.currentTimeMillis()
        var id = now
        while (_vault.value.any { it.id == id }) id++
        // Saved in the vault first, so nothing is lost if the app is closed in between
        saveEntry(VaultEntry(id = id, type = VaultType.NOTE, title = t.title, notes = notes, pinned = t.pinned, createdAt = now, updatedAt = now))
        delete(t)
    }

    /** The vault is locked on a fresh start and after the app has been in the background for a minute. */
    var vaultLocked by mutableStateOf(true)
        private set
    private var backgroundedAt = 0L

    fun unlockVault() {
        vaultLocked = false
    }

    fun lockVault() {
        vaultLocked = true
    }

    fun onAppBackgrounded() {
        backgroundedAt = System.currentTimeMillis()
        // Send pending changes now, while the app is still alive
        if (isSignedIn() && hasUnsyncedChanges()) requestSync(0)
    }

    fun onAppForegrounded() {
        // The nightly background refresh may have saved a newer calendar while the app was in memory
        if (calendarRepo.lastUpdated > examUpdatedAt) {
            _exams.value = calendarRepo.cachedOrSnapshot()
            examUpdatedAt = calendarRepo.lastUpdated
        }
        if (backgroundedAt != 0L && System.currentTimeMillis() - backgroundedAt > 60_000) lockVault()
        backgroundedAt = 0L
        val session = accountStore.session
        if (syncAvailable && session != null &&
            (System.currentTimeMillis() - session.lastSyncAt > STALE_MS || hasUnsyncedChanges())
        ) requestSync(0)
    }

    // ---------- Account and cloud sync ----------

    private val accountStore = AccountStore(app)
    private val transport = HttpTransport { accountStore.endpoint }
    private val engine = SyncEngine(transport, accountStore)
    private val netLock = Mutex()
    private var syncJob: Job? = null

    /** Address of the sync server (empty until set up). */
    var syncEndpoint by mutableStateOf(accountStore.endpoint)
        private set
    val syncAvailable: Boolean get() = syncEndpoint.isNotBlank()

    var account by mutableStateOf(readAccount())
        private set
    var syncStatus by mutableStateOf(SyncStatus.IDLE)
        private set
    var accountBusy by mutableStateOf(false)
        private set
    var accountMessage by mutableStateOf<AccountMessage?>(null)
    /** True until the first-run "back up your data?" screen has been answered. */
    var accountPromptPending by mutableStateOf(accountStore.endpoint.isNotBlank() && accountStore.session == null && !accountStore.promptSeen)
        private set

    private fun isSignedIn() = syncAvailable && accountStore.session != null

    /** Saves the server address typed in by the user. Returns false when it isn't a valid HTTPS address. */
    fun saveEndpoint(raw: String): Boolean {
        val url = SyncConfig.normalize(raw) ?: return false
        accountStore.endpoint = url
        syncEndpoint = url
        accountMessage = null
        return true
    }

    fun testServer() {
        accountMessage = null
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { transport.ping() }
            accountMessage = if (ok) AccountMessage("החיבור לשרת תקין ✓", error = false)
            else AccountMessage("לא הצלחתי להתחבר לכתובת הזאת. בדוק שהעתקת אותה נכון ושהשרת מופעל.", error = true)
        }
    }

    private fun readAccount(): AccountInfo {
        val s = accountStore.session
        return AccountInfo(s != null, s?.username.orEmpty(), s?.lastSyncAt ?: 0L)
    }

    fun dismissAccountPrompt() {
        accountStore.promptSeen = true
        accountPromptPending = false
    }

    private fun snapshot() = SyncDoc(
        tasks = _tasks.value,
        taskTombs = taskTombs,
        vault = _vault.value,
        vaultTombs = vaultTombs,
        focus = repo.focusDays(),
        settings = repo.loadSettings(),
        resets = resets,
    )

    private fun hasUnsyncedChanges(): Boolean {
        val s = accountStore.session ?: return false
        return SyncEngine.digest(snapshot()) != s.syncedDigest
    }

    /** Called after every local change: uploads a little later, so a burst of edits becomes one upload. */
    private fun markDirty() = requestSync()

    fun requestSync(delayMs: Long = SYNC_DEBOUNCE_MS) {
        if (!isSignedIn()) return
        syncJob?.cancel()
        syncJob = viewModelScope.launch {
            delay(delayMs)
            runSync()
        }
    }

    fun syncNow() {
        if (!isSignedIn()) return
        syncJob?.cancel()
        syncJob = viewModelScope.launch { runSync(manual = true) }
    }

    /**
     * Once a sync starts it always runs to the end: the phone has to apply what it received
     * before it remembers that it is up to date.
     */
    private suspend fun runSync(manual: Boolean = false) = withContext(NonCancellable) {
        netLock.withLock {
            if (accountStore.session == null) return@withLock
            syncStatus = SyncStatus.SYNCING
            val local = snapshot()
            val outcome = withContext(Dispatchers.IO) { engine.sync(local) }
            when (outcome) {
                is Outcome.Done -> {
                    applyOutcome(outcome)
                    syncStatus = SyncStatus.IDLE
                    if (manual) accountMessage = AccountMessage("הכל מסונכרן", error = false)
                }
                Outcome.Offline -> {
                    syncStatus = SyncStatus.OFFLINE
                    if (manual) accountMessage = AccountMessage("אין חיבור לשרת. המידע נשמר בטלפון וישלח כשיהיה חיבור.", error = true)
                }
                Outcome.BadCredentials -> {
                    // The password was changed on another phone: this phone's saved login no longer fits
                    accountStore.clear()
                    account = readAccount()
                    syncStatus = SyncStatus.IDLE
                    accountMessage = AccountMessage("הסיסמה שונתה במכשיר אחר. התחבר שוב עם הסיסמה החדשה (המידע בטלפון נשאר).", error = true)
                }
                else -> {
                    syncStatus = SyncStatus.ERROR
                    if (manual) accountMessage = AccountMessage(describe(outcome), error = true)
                }
            }
        }
    }

    /** Puts what the sync produced onto the phone, and only then remembers the new session state. */
    private fun applyOutcome(outcome: Outcome.Done) {
        outcome.merged?.let { applyDoc(it) }
        outcome.newSession?.let { accountStore.save(it) }
        if (outcome.clearSession) accountStore.clear()
        account = readAccount()
    }

    private fun applyDoc(merged: SyncDoc) {
        // Anything edited while we were talking to the server is newer, so it wins
        val doc = SyncMerge.merge(snapshot(), merged, System.currentTimeMillis())
        val oldTasks = _tasks.value.associateBy { it.id }
        val newIds = doc.tasks.mapTo(HashSet()) { it.id }

        _tasks.value = doc.tasks
        repo.saveTasks(doc.tasks)
        taskTombs = doc.taskTombs
        repo.saveTombstones(taskTombs)
        doc.tasks.forEach { if (oldTasks[it.id] != it) ReminderScheduler.sync(ctx, it) }
        oldTasks.values.forEach { if (it.id !in newIds) ReminderScheduler.cancel(ctx, it.alarmCode) }

        _vault.value = doc.vault
        vaultRepo.save(doc.vault)
        vaultTombs = doc.vaultTombs
        vaultRepo.saveTombstones(vaultTombs)

        repo.applyFocusDays(doc.focus)
        refreshFocusStats()
        doc.settings?.let { s ->
            repo.applySettings(s)
            if (!focus.running && (s.focusSec != focus.focusSec || s.breakLen != focus.breakLen)) {
                focus = focus.copy(focusSec = s.focusSec, breakLen = s.breakLen).let { it.copy(remainingSec = it.totalSec) }
            }
        }
        resets = doc.resets
        repo.saveResets(doc.resets)
    }

    fun register(username: String, password: String) = authenticate { local -> engine.register(username, password, local) }

    fun login(username: String, password: String) = authenticate { local -> engine.login(username, password, local) }

    private fun authenticate(call: (SyncDoc) -> Outcome) {
        if (accountBusy || !syncAvailable) return
        accountBusy = true
        accountMessage = null
        viewModelScope.launch {
            withContext(NonCancellable) {
                netLock.withLock {
                    val local = snapshot()
                    val outcome = withContext(Dispatchers.IO) { call(local) }
                    if (outcome is Outcome.Done) {
                        applyOutcome(outcome)
                        accountStore.promptSeen = true
                        accountPromptPending = false
                        syncStatus = SyncStatus.IDLE
                    } else {
                        accountMessage = AccountMessage(describe(outcome, signingIn = true), error = true)
                    }
                }
            }
            accountBusy = false
        }
    }

    fun changePassword(newPassword: String) {
        if (accountBusy || !isSignedIn()) return
        accountBusy = true
        accountMessage = null
        viewModelScope.launch {
            withContext(NonCancellable) {
                netLock.withLock {
                    val outcome = withContext(Dispatchers.IO) { engine.changePassword(newPassword) }
                    if (outcome is Outcome.Done) {
                        applyOutcome(outcome)
                        accountMessage = AccountMessage("הסיסמה שונתה. בשאר המכשירים תצטרך להתחבר מחדש עם הסיסמה החדשה.", error = false)
                    } else {
                        accountMessage = AccountMessage(describe(outcome), error = true)
                    }
                }
            }
            accountBusy = false
        }
    }

    /** Removes the cloud copy, signs out and empties this phone too: with the account gone, the data goes with it. */
    fun deleteCloudAccount() {
        if (accountBusy || !isSignedIn()) return
        accountBusy = true
        accountMessage = null
        viewModelScope.launch {
            withContext(NonCancellable) {
                netLock.withLock {
                    val outcome = withContext(Dispatchers.IO) { engine.deleteAccount() }
                    if (outcome is Outcome.Done) {
                        applyOutcome(outcome)
                        wipeLocalData()
                        syncStatus = SyncStatus.IDLE
                        accountMessage = AccountMessage("החשבון והמידע נמחקו, גם מהענן וגם מהטלפון.", error = false)
                    } else {
                        accountMessage = AccountMessage(describe(outcome), error = true)
                    }
                }
            }
            accountBusy = false
        }
    }

    // ---------- Encrypted backup file (works without the server) ----------

    var backupBusy by mutableStateOf(false)
        private set

    /** Writes everything, encrypted with [password], to the file the user picked. */
    fun exportBackup(uri: Uri, password: String) {
        if (backupBusy) return
        backupBusy = true
        accountMessage = null
        val doc = snapshot()
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                try {
                    val bytes = BackupFile.encode(doc, password)
                    val stream = ctx.contentResolver.openOutputStream(uri, "wt") ?: return@withContext false
                    stream.use { it.write(bytes) }
                    true
                } catch (e: Exception) {
                    false
                }
            }
            accountMessage = if (saved) {
                AccountMessage("הגיבוי נשמר. שמור את סיסמת הגיבוי: בלעדיה אי אפשר לפתוח את הקובץ.", error = false)
            } else {
                AccountMessage("לא הצלחתי לשמור את הקובץ.", error = true)
            }
            backupBusy = false
        }
    }

    /** Opens a backup file and merges it into what is on the phone (newer edits win, deletions are kept). */
    fun importBackup(uri: Uri, password: String) {
        if (backupBusy) return
        backupBusy = true
        accountMessage = null
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    val bytes = ctx.contentResolver.openInputStream(uri)?.use { BackupFile.readCapped(it) }
                    if (bytes == null) null else BackupFile.decode(bytes, password)
                } catch (e: Exception) {
                    null
                }
            }
            when (result) {
                is BackupFile.Result.Ok -> {
                    netLock.withLock { applyDoc(result.doc) }
                    markDirty()
                    accountMessage = AccountMessage(
                        "הגיבוי שוחזר ואוחד עם המידע שבטלפון (בגיבוי: ${result.doc.tasks.size} משימות, ${result.doc.vault.size} פריטי מידע).",
                        error = false,
                    )
                }
                BackupFile.Result.WrongPasswordOrDamaged ->
                    accountMessage = AccountMessage("סיסמה שגויה, או שהקובץ פגום.", error = true)
                BackupFile.Result.NotBackup ->
                    accountMessage = AccountMessage("זה לא קובץ גיבוי של Cockpit.", error = true)
                BackupFile.Result.TooNew ->
                    accountMessage = AccountMessage("הגיבוי נשמר בגרסה חדשה יותר של האפליקציה. עדכן את האפליקציה.", error = true)
                null ->
                    accountMessage = AccountMessage("לא הצלחתי לקרוא את הקובץ.", error = true)
            }
            backupBusy = false
        }
    }

    /**
     * Signs out and empties this phone; the cloud copy is untouched and comes back on the next sign-in.
     * Because the cloud then holds the only copy, the latest changes are uploaded first, and if that fails
     * nothing is deleted.
     */
    fun signOut() {
        if (accountBusy || !isSignedIn()) return
        accountBusy = true
        accountMessage = null
        viewModelScope.launch {
            withContext(NonCancellable) {
                netLock.withLock {
                    syncJob?.cancel()
                    var safe = !hasUnsyncedChanges()
                    if (!safe) {
                        val outcome = withContext(Dispatchers.IO) { engine.sync(snapshot()) }
                        if (outcome is Outcome.Done) {
                            applyOutcome(outcome)
                            safe = !hasUnsyncedChanges()
                        } else {
                            accountMessage = AccountMessage(
                                "לא הצלחתי לשמור את השינויים האחרונים בענן, אז לא התנתקתי ולא מחקתי כלום. בדוק חיבור לאינטרנט ונסה שוב.",
                                error = true,
                            )
                        }
                    }
                    if (safe) {
                        accountStore.clear()
                        wipeLocalData()
                        account = readAccount()
                        syncStatus = SyncStatus.IDLE
                        accountMessage = AccountMessage("התנתקת והמידע נמחק מהטלפון. הוא שמור בענן.", error = false)
                    }
                }
            }
            accountBusy = false
        }
    }

    private fun wipeLocalData() {
        _tasks.value.forEach { ReminderScheduler.cancel(ctx, it.alarmCode) }
        _tasks.value = emptyList()
        _vault.value = emptyList()
        repo.clearAll()
        vaultRepo.clearAll()
        taskTombs = emptyMap()
        vaultTombs = emptyMap()
        resets = StatResets()
        if (!focus.running) focus = FocusState()
        refreshFocusStats()
        lockVault()
    }

    private fun describe(outcome: Outcome, signingIn: Boolean = false): String = when (outcome) {
        Outcome.Exists -> "שם המשתמש הזה כבר תפוס. אם זה החשבון שלך, התחבר במקום להירשם."
        Outcome.BadCredentials -> if (signingIn) "שם משתמש או סיסמה שגויים." else "ההתחברות נכשלה, נסה להתחבר מחדש."
        is Outcome.Locked -> "יותר מדי ניסיונות. נסה שוב בעוד ${maxOf(1, (outcome.retryAfterSec + 59) / 60)} דקות."
        Outcome.Offline -> "אין חיבור לשרת. בדוק אינטרנט ונסה שוב."
        Outcome.Corrupt -> "המידע בענן פגום ולא ניתן לפתיחה."
        Outcome.TooNew -> "המידע בענן נשמר בגרסה חדשה יותר של האפליקציה. עדכן את האפליקציה."
        Outcome.NotSignedIn -> "לא מחובר."
        is Outcome.Failed -> when (outcome.code) {
            403 -> "ההרשמה סגורה: הגעת למספר החשבונות המרבי בשרת."
            404 -> "שרת הסנכרון לא נמצא."
            else -> "שגיאת שרת (${outcome.code})."
        }
        is Outcome.Done -> ""
    }

    // ---------- Exam calendar (read-only) ----------

    private val calendarRepo = CalendarRepository(app)
    private val _exams = MutableStateFlow(calendarRepo.cachedOrSnapshot())
    val exams: StateFlow<List<ExamEvent>> = _exams.asStateFlow()
    var examStatus by mutableStateOf(ExamStatus.LOADING)
        private set
    var examUpdatedAt by mutableLongStateOf(calendarRepo.lastUpdated)
        private set

    init {
        cleanupSubtasks()
        refreshExams()
    }

    fun refreshExams() {
        examStatus = ExamStatus.LOADING
        viewModelScope.launch {
            val fresh = withContext(Dispatchers.IO) { calendarRepo.fetch() }
            if (fresh != null) {
                _exams.value = fresh
                examUpdatedAt = System.currentTimeMillis()
                examStatus = ExamStatus.LIVE
            } else {
                examStatus = ExamStatus.OFFLINE
            }
        }
    }

    // ---------- Focus (Pomodoro) timer ----------

    var focus by mutableStateOf(
        FocusState(focusSec = repo.focusSeconds, breakLen = repo.breakLength, remainingSec = repo.focusSeconds)
    )
        private set
    var focusTaskId by mutableStateOf<Long?>(null)
    var focusMinutesToday by mutableIntStateOf(repo.focusMinutes(LocalDate.now()))
        private set
    var sessionsToday by mutableIntStateOf(repo.focusSessions(LocalDate.now()))
        private set

    private var timerJob: Job? = null

    var resets by mutableStateOf(repo.loadResets())
        private set

    /** Zeroes one statistic (or all of them). The tasks themselves are kept. */
    fun resetStat(stat: StatKey) {
        val now = System.currentTimeMillis()
        val today = LocalDate.now()
        resets = when (stat) {
            StatKey.DONE_TODAY -> resets.copy(done = now)
            StatKey.STREAK -> resets.copy(streak = now)
            StatKey.WEEK -> resets.copy(week = now)
            StatKey.ALL -> StatResets(now, now, now)
            else -> resets
        }
        repo.saveResets(resets)
        when (stat) {
            StatKey.FOCUS_MIN -> repo.clearFocusMinutes(today)
            StatKey.SESSIONS -> repo.clearFocusSessions(today)
            StatKey.ALL -> repo.clearAllFocus()
            else -> {}
        }
        refreshFocusStats()
        markDirty()
    }

    fun refreshFocusStats() {
        focusMinutesToday = repo.focusMinutes(LocalDate.now())
        sessionsToday = repo.focusSessions(LocalDate.now())
    }

    fun setFocusSeconds(sec: Int) {
        if (focus.running || sec == focus.focusSec) return
        repo.focusSeconds = sec
        focus = focus.copy(focusSec = sec).let { it.copy(remainingSec = it.totalSec) }
        markDirty()
    }

    fun setBreakLength(min: Int) {
        if (focus.running || min == focus.breakLen) return
        repo.breakLength = min
        focus = focus.copy(breakLen = min).let { it.copy(remainingSec = it.totalSec) }
        markDirty()
    }

    fun startTimer() {
        if (focus.running || focus.remainingSec <= 0) return
        val endAt = System.currentTimeMillis() + focus.remainingSec * 1000L
        focus = focus.copy(running = true)
        val taskTitle = _tasks.value.firstOrNull { it.id == focusTaskId }?.title
        val (title, text) = if (focus.mode == FocusMode.FOCUS) {
            "🎯 סשן פוקוס הסתיים" to (taskTitle?.let { "עבודה טובה על: $it. זמן להפסקה!" } ?: "עבודה טובה! זמן להפסקה.")
        } else {
            "☕ ההפסקה נגמרה" to "חוזרים לפוקוס!"
        }
        ReminderScheduler.scheduleRinging(ctx, ReminderScheduler.FOCUS_CODE, endAt, title, text)

        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (isActive) {
                val left = ((endAt - System.currentTimeMillis() + 999) / 1000).toInt()
                if (left <= 0) {
                    finishPhase(completed = true)
                    break
                }
                focus = focus.copy(remainingSec = left)
                delay(250)
            }
        }
    }

    fun pauseTimer() {
        timerJob?.cancel()
        ReminderScheduler.cancel(ctx, ReminderScheduler.FOCUS_CODE)
        focus = focus.copy(running = false)
    }

    fun resetTimer() {
        pauseTimer()
        focus = focus.copy(remainingSec = focus.totalSec)
    }

    fun skipPhase() {
        pauseTimer()
        finishPhase(completed = false)
    }

    private fun finishPhase(completed: Boolean) {
        if (completed && focus.mode == FocusMode.FOCUS) {
            repo.addFocusSession(LocalDate.now(), (focus.focusSec + 30) / 60)
            refreshFocusStats()
            markDirty()
        }
        val next = if (focus.mode == FocusMode.FOCUS) FocusMode.BREAK else FocusMode.FOCUS
        focus = focus.copy(mode = next, running = false).let { it.copy(remainingSec = it.totalSec) }
    }

    override fun onCleared() {
        timerJob?.cancel()
    }

    private companion object {
        /** Wait this long after the last edit before uploading, so a burst of edits is one upload. */
        const val SYNC_DEBOUNCE_MS = 30_000L
        /** Opening the app checks the cloud copy if the last check is older than this. */
        const val STALE_MS = 10 * 60 * 1000L
    }
}
