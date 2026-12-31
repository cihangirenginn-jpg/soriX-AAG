package com.nxg.openclawproot.assistant

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import com.nxg.openclawproot.MainActivity
import com.nxg.openclawproot.R
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/** What the program of the night school said, see mantik.cpp. */
class School(val lessons: Int, val exam: List<Int>, val own: List<Int>, val better: Boolean, val ideas: List<Pair<String, Reason.Thought>>, val finished: Boolean) {
    companion object {
        fun read(lines: List<String>): School {
            fun numbers(name: String) = lines.firstOrNull { it.startsWith("$name\t") }?.split("\t")?.drop(1)?.mapNotNull { it.toIntOrNull() }.orEmpty()
            val ideas = lines.filter { it.startsWith("fikir\t") }.mapNotNull { l -> l.split("\t", limit = 3).takeIf { it.size == 3 }?.let { p -> Reason.thought(p[2])?.let { p[1] to it } } }
            return School(numbers("soz").firstOrNull() ?: 0, numbers("sinav"), numbers("kendi"), "sonuc\tyeni" in lines, ideas, "bitti" in lines)
        }
    }
}

/**
 * Thinks while the phone charges and nobody uses it: counts what happens again and again, trains the
 * small layer of the language model with the user's own sentences, and looks once more at what it did
 * not understand. A new state that does worse in the old exam is thrown away.
 */
object Night {
    private const val TAG = "Night"
    private const val JOB = 4120
    private const val EVERY_MS = 3 * 60 * 60_000L
    /** Once a night is enough. */
    private const val REST_MS = 16 * 60 * 60_000L
    private const val LIMIT_MS = 25 * 60_000L
    private const val LOOK_BACK_MS = 14 * 86_400_000L
    private const val THREADS = 4
    private const val CHANNEL = "assistant_notebook"
    private const val NOTICE = 4121
    @Volatile private var program: Process? = null
    @Volatile private var stopped = false
    @Volatile var working = false
        private set

    private fun reportFile(context: Context) = File(context.filesDir, "beyin/gece.json")

    /** What the last night brought, for the notebook. */
    fun report(context: Context): Map<String, Any> = try {
        JSONObject(reportFile(context).readText()).let { o -> o.keys().asSequence().associateWith { o.get(it) } }
    } catch (_: IOException) { emptyMap() } catch (_: JSONException) { emptyMap() }

    fun forget(context: Context) { reportFile(context).delete() }

    /** Asks Android for quiet hours: charging and not in use. Also after a restart. */
    fun plan(context: Context) {
        val jobs = context.getSystemService(JobScheduler::class.java)
        if (jobs.getPendingJob(JOB) == null) jobs.schedule(
            JobInfo.Builder(JOB, ComponentName(context, NightService::class.java)).setRequiresCharging(true).setRequiresDeviceIdle(true)
                .setPeriodic(EVERY_MS).setPersisted(true).build()
        )
        arm(context)
    }

    /** An update brings a new layer and throws away the one the night had made, so that has to be made again. */
    fun due(context: Context) = report(context).let { r ->
        System.currentTimeMillis() - ((r["an"] as? Number)?.toLong() ?: 0L) > REST_MS || r["yeni"] == true && !Mine.night(context).exists()
    }

    fun stop() { stopped = true; program?.destroyForcibly() }

    /** Only the counting, which takes no time. */
    @Synchronized
    fun count(context: Context) {
        val now = System.currentTimeMillis()
        val trail = Watch.trail(context)
        Watch.collect(context, maxOf(now - LOOK_BACK_MS, Access.cleared(context), trail.all().filter { it.what.startsWith("app:") }.maxOfOrNull { it.at }?.plus(1) ?: 0), now)
        trail.tidy(now)
        Watch.notebook(context).habits(Habits.find(trail.all(), now), now)
        arm(context)
    }

    /** Everything. Takes minutes, so never on the main thread. False when it could not finish. */
    fun think(context: Context): Boolean {
        if (working) return false
        working = true; stopped = false
        AssistantEngine.publish()
        val began = System.currentTimeMillis()
        try {
            count(context)
            val school = learn(context)
            val report = JSONObject().put("an", began).put("sure", System.currentTimeMillis() - began).put("sozler", school?.lessons ?: 0).put("okul", school != null)
            if (school != null) {
                val book = Watch.notebook(context)
                val brain = AssistantEngine.brain(context)
                val ideas = school.ideas.mapNotNull { (said, thought) -> offer(brain, said, thought)?.let { said to it } }
                book.only(ideas.map { it.first })
                for ((said, idea) in ideas) book.idea(said, idea.first, idea.second, began)
                report.put("fikir", ideas.size).put("yeni", school.better)
                if (school.exam.size == 5) report.put("sinav", school.exam[0]).put("eski", school.exam[1]).put("simdi", school.exam[3])
                if (school.own.size == 5) report.put("kendiEski", school.own[1]).put("kendiSimdi", school.own[3])
            }
            if (stopped) return false
            reportFile(context).apply { parentFile?.mkdirs() }.writeText(report.toString())
            Log.i(TAG, "done: $report")
            return true
        } catch (e: IOException) {
            Log.w(TAG, "not finished", e)
            return false
        } finally {
            program = null
            working = false
            AssistantEngine.publish()
        }
    }

    /** What a sentence that was not understood may have meant: only one clear thing, or nothing. */
    fun offer(brain: Brain, said: String, thought: Reason.Thought): Pair<String, String>? {
        val words = thought.firm ?: return null
        if (Brain.steps(words).isEmpty() || brain.isRefused(said, words) || brain.against(said, words) || brain.recall(said) != null || brain.same(said) != null || Brain.known(said)) return null
        return words to words.removePrefix("ayar: ")
    }

    private fun learn(context: Context): School? {
        val brain = AssistantEngine.brain(context)
        val open = brain.unsolved()
        if (!Reason.available(context) || brain.all().isEmpty() && open.isEmpty()) return null
        Reason.closed()
        if (!Reason.roomy(context)) { Log.w(TAG, "too little memory"); return null }
        Mine.write(context, brain)
        val folder = Mine.list(context).parentFile!!
        val asked = File(folder, "eksik.txt").apply { writeText(open.map(Reason::clean).filter { it.isNotEmpty() }.distinct().joinToString("") { it + "\n" }) }
        val fresh = File(folder, "gece-yeni.bin").apply { delete() }
        val seen = brain.all().size
        fun part(name: String) = Mine.asset(context, name).path
        // The exam compares with what came with the app, so many small steps down cannot add up.
        val p = ProcessBuilder(Reason.program(context), Reason.model(context).path, "-gece", part("katman.bin"), part("dersler.bin"), part("sinav.bin"), part("sonuc.bin"),
            Mine.list(context).path, Mine.numbers(context).path, asked.path, fresh.path, "$THREADS").redirectError(File("/dev/null")).start()
        program = p
        if (stopped) p.destroyForcibly()
        val guard = guard(p, LIMIT_MS)
        val said = p.inputStream.bufferedReader().use { it.readLines() }
        p.waitFor(); guard.interrupt()
        asked.delete()
        val school = School.read(said)
        // A lesson that was taken back meanwhile must not return through the night.
        if (!school.finished || stopped || brain.all().size < seen) { fresh.delete(); if (!school.finished) throw IOException("night school ended early") else return null }
        if (school.better && fresh.exists()) { fresh.renameTo(Mine.night(context)); Reason.release() }
        return school
    }

    /** Ends [p] when it takes longer than [limit]. Interrupted once the program is done, which must not end the app. */
    fun guard(p: Process, limit: Long) = Thread {
        try { if (!p.waitFor(limit, TimeUnit.MILLISECONDS)) p.destroyForcibly() } catch (_: InterruptedException) { }
    }.apply { isDaemon = true; start() }

    /** One quiet line for the morning. It never rings. */
    fun greet(context: Context) {
        val entry = Watch.notebook(context).question() ?: return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, Language.text(context, "Tanıma defteri", "Notebook"), NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(context, 4, Intent(context, MainActivity::class.java).putExtra("notebook", true), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        manager.notify(NOTICE, Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_mark)
            .setContentTitle(Language.text(context, "Doğru mu anladım?", "Did I get this right?")).setContentText(entry.text).setStyle(Notification.BigTextStyle().bigText(entry.text))
            .setContentIntent(open).setAutoCancel(true).build())
    }

    // Habits that may be done alone.

    private const val LATE_MIN = 20

    /** Minutes from [now] until the entry is due next. */
    fun wait(e: Notebook.Entry, now: LocalDateTime): Long? {
        if (e.minute !in 0..1439) return null
        for (d in 0..7L) {
            val at = now.toLocalDate().plusDays(d).atTime(e.minute / 60, e.minute % 60)
            // Counted days begin at four in the morning, so half past midnight belongs to the evening before.
            val day = (if (e.minute < 240) at.minusDays(1) else at).dayOfWeek
            val rest = day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY
            if (at.isAfter(now) && (e.days == "ALL" || (e.days == "REST") == rest)) return java.time.Duration.between(now, at).toMinutes()
        }
        return null
    }

    private fun alone(context: Context) = if (Access.may(context, Source.SETTINGS, Access.WRITE)) Watch.notebook(context).all().filter { it.alone && it.state == Notebook.State.RIGHT && !it.fading } else emptyList()

    fun arm(context: Context) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val intent = PendingIntent.getBroadcast(context, 5, Intent(context, HabitReceiver::class.java), PendingIntent.FLAG_IMMUTABLE)
        val next = alone(context).mapNotNull { wait(it, LocalDateTime.now()) }.minOrNull()
        if (next == null) alarms.cancel(intent) else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + (next + 1) * 60_000, intent)
    }

    /** The alarm went off: what is due, unless Android was much too late with it. */
    fun dueNow(entries: List<Notebook.Entry>, now: LocalDateTime) = entries.filter { e -> wait(e, now.minusMinutes(LATE_MIN.toLong()))?.let { it <= LATE_MIN } == true }

    fun habits(context: Context) {
        for (e in dueNow(alone(context), LocalDateTime.now(ZoneId.systemDefault())).distinctBy { it.does }) AssistantEngine.habit(context, e)
        arm(context)
    }
}

class NightService : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        if (!Night.due(this)) return false
        Thread({
            val done = Night.think(applicationContext)
            if (done) Night.greet(applicationContext)
            jobFinished(params, false)
        }, "night").start()
        return true
    }

    /** Unplugged, or somebody picked the phone up: they come first. It tries again later. */
    override fun onStopJob(params: JobParameters): Boolean { Night.stop(); return false }
}

class HabitReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        Thread { try { Night.habits(context.applicationContext) } finally { pending.finish() } }.start()
    }
}
