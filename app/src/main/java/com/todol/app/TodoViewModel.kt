package com.todol.app

import android.app.Application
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

enum class FocusMode { FOCUS, BREAK }

enum class ExamStatus { LOADING, LIVE, OFFLINE }

enum class StatKey(val label: String) {
    DONE_TODAY("הושלמו היום"), STREAK("רצף ימים"), FOCUS_MIN("דקות פוקוס היום"),
    SESSIONS("סשנים היום"), WEEK("גרף 7 הימים"), ALL("כל הסטטיסטיקות")
}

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

    private fun commit(list: List<Task>) {
        _tasks.value = list
        repo.saveTasks(list)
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

    private fun commitVault(list: List<VaultEntry>) {
        _vault.value = list
        vaultRepo.save(list)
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
    }

    fun onAppForegrounded() {
        if (backgroundedAt != 0L && System.currentTimeMillis() - backgroundedAt > 60_000) lockVault()
        backgroundedAt = 0L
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
    }

    fun refreshFocusStats() {
        focusMinutesToday = repo.focusMinutes(LocalDate.now())
        sessionsToday = repo.focusSessions(LocalDate.now())
    }

    fun setFocusSeconds(sec: Int) {
        if (focus.running || sec == focus.focusSec) return
        repo.focusSeconds = sec
        focus = focus.copy(focusSec = sec).let { it.copy(remainingSec = it.totalSec) }
    }

    fun setBreakLength(min: Int) {
        if (focus.running || min == focus.breakLen) return
        repo.breakLength = min
        focus = focus.copy(breakLen = min).let { it.copy(remainingSec = it.totalSec) }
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
        }
        val next = if (focus.mode == FocusMode.FOCUS) FocusMode.BREAK else FocusMode.FOCUS
        focus = focus.copy(mode = next, running = false).let { it.copy(remainingSec = it.totalSec) }
    }

    override fun onCleared() {
        timerJob?.cancel()
    }
}
