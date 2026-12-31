package com.nxg.openclawproot.assistant

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import com.nxg.openclawproot.MainActivity
import com.nxg.openclawproot.R
import org.json.JSONArray
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Listens on the device only: audio goes straight into the offline model and is never stored. */
class VoiceService : Service() {
    companion object {
        private const val TAG = "VoiceService"
        private const val CHANNEL = "assistant_voice"
        private const val NOTIFICATION_ID = 4107
        private const val ACTION_STOP = "stop"
        private const val MODEL_ASSET = "vosk-tr"
        private const val MODEL_VERSION = "small-tr-0.3"
        const val RATE = 16000
        private const val LOG_EVERY_MS = 15 * 60 * 1000L
        private const val MAX_RETRY_MS = 60_000L

        @Volatile private var current: VoiceService? = null

        /** The notification is in the language of the app, so it is written again when that changes. */
        fun renameNotice() { current?.let { it.getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, it.notification()) } }

        /** Whether the service exists in this process. */
        @Volatile var alive = false
            private set

        fun start(context: Context) = context.startForegroundService(Intent(context, VoiceService::class.java))
        fun stop(context: Context) = context.stopService(Intent(context, VoiceService::class.java))

        /** Below this the offline model was guessing, typically at a free question. */
        const val MIN_CONFIDENCE = 0.8
        /** Only for the wake word itself, so a television is less likely to start a conversation. */
        const val MIN_WAKE_CONFIDENCE = 0.5
        private const val BUFFER_SECONDS = 4
        private const val NO_SOUND_MS = 2000L
        private const val CHECK_MS = 10_000L
        private const val DEAF_MS = 5 * 60_000L
        private const val RENEW_MS = 24 * 60 * 60_000L
        private const val FAILURES_TO_TELL = 3

        /** How sure Vosk was of the last wake word. 1 when there are no word details to judge. */
        fun wakeConfidence(result: JSONObject): Double {
            val words = result.optJSONArray("result") ?: return 1.0
            return (0 until words.length()).map { words.getJSONObject(it) }
                .lastOrNull { it.optString("word") == CommandParser.WAKE_WORD }?.optDouble("conf", 1.0) ?: 1.0
        }

        /** Lowest word confidence in a Vosk result, 0 when it heard unknown words. */
        fun confidence(result: JSONObject): Double {
            val words = result.optJSONArray("result") ?: return 0.0
            var min = 1.0
            for (i in 0 until words.length()) {
                val w = words.getJSONObject(i)
                min = minOf(min, if (w.optString("word") == "[unk]") 0.0 else w.optDouble("conf", 0.0))
            }
            return min
        }

        /** Seconds from the start of the stream to the last wake word in a result, or null. */
        fun wakeStart(result: JSONObject): Double? {
            val words = result.optJSONArray("result") ?: return null
            return (0 until words.length()).map { words.getJSONObject(it) }
                .lastOrNull { it.optString("word") == CommandParser.WAKE_WORD }?.optDouble("start")
        }

        val grammarJson: String get() = JSONArray(CommandParser.grammar + "[unk]").toString()

        /** Vosk needs real files, so the bundled model is copied out of the APK once. */
        @Synchronized
        fun modelDir(context: Context): File {
            val target = File(context.filesDir, MODEL_ASSET)
            val marker = File(target, ".version")
            if (marker.exists() && marker.readText() == MODEL_VERSION) return target
            copyAsset(context, MODEL_ASSET, target)
            marker.writeText(MODEL_VERSION)
            return target
        }

        fun copyAsset(context: Context, path: String, target: File) {
            val children = context.assets.list(path) ?: emptyArray()
            if (children.isEmpty()) {
                context.assets.open(path).use { input -> target.outputStream().use { input.copyTo(it) } }
            } else {
                target.mkdirs()
                for (child in children) copyAsset(context, "$path/$child", File(target, child))
            }
        }
    }

    @Volatile private var running = false
    @Volatile private var retrying = false
    private var thread: Thread? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            KeepAlive.setWanted(this, false)
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            startForeground(NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } catch (e: Exception) {
            // A renewal that fails must not end listening that works.
            if (running) return START_STICKY
            // Android refuses a microphone service without the permission or from the background.
            Log.e(TAG, "cannot start in foreground", e)
            AssistantEngine.setVoice("error")
            stopSelf()
            KeepAlive.ensure(this, "reddedildi")
            return START_NOT_STICKY
        }
        KeepAlive.clearNotice(this)
        // The user does not want to wait for the next automatic attempt.
        if (retrying) thread?.interrupt()
        if (!running) {
            running = true
            alive = true
            current = this
            wakeLock = (getSystemService(POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "sorix:voice").apply { acquire() }
            thread = Thread({ keepListening() }, "voice").apply { start() }
        }
        // After a crash Android restarts us. If it refuses the microphone, KeepAlive takes over.
        return START_STICKY
    }

    /** Another app can take the microphone away. Come back on our own instead of giving up. */
    private fun keepListening() {
        ListenLog.event(this, "basladi")
        Speaker.prepare(this)
        Ear.prepare(this)
        Watch.start(this)
        var wait = 5000L
        var failures = 0
        while (running) {
            val began = SystemClock.elapsedRealtime()
            val healthy = listen()
            if (!running) break
            if (healthy) continue // It only wanted a fresh start.
            if (SystemClock.elapsedRealtime() - began > MAX_RETRY_MS) { wait = 5000L; failures = 0 }
            if (++failures == FAILURES_TO_TELL) showProblem(Language.text(this, "Mikrofon açılamıyor, denemeye devam ediyorum.", "The microphone does not open, still trying."))
            ListenLog.event(this, "hata")
            try {
                retrying = true
                Thread.sleep(wait)
            } catch (_: InterruptedException) {
            } finally {
                retrying = false
            }
            wait = minOf(wait * 2, MAX_RETRY_MS)
        }
        ListenLog.event(this, "durdu")
    }

    /** Returns false when it broke, true when it was stopped or wants to begin afresh. */
    @SuppressLint("MissingPermission") // startForeground above already fails without it.
    private fun listen(): Boolean {
        var failed = false
        try {
            AssistantEngine.setVoice("loading")
            Model(modelDir(this).absolutePath).use { model ->
                // One ear for the name and for every sentence we know. It gets used to the room, and a
                // second one that only starts after the name would miss short commands.
                Recognizer(model, RATE.toFloat(), SecondPass.expected).use { recognizer ->
                    recognizer.setWords(true)
                    val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                    val record = AudioRecord(
                        MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE,
                        AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                        maxOf(min, RATE * 2 * BUFFER_SECONDS) // Nothing may be lost while a conversation is being opened.
                    )
                    var stopper = StopListener(model) { AssistantEngine.onStopWord() }
                    try {
                        check(record.state == AudioRecord.STATE_INITIALIZED) { "microphone unavailable" }
                        record.startRecording()
                        // A refused start does not throw, and then every read returns nothing at once.
                        check(record.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "microphone did not start" }
                        AssistantEngine.refreshMemory(this)
                        AssistantEngine.setVoice("on")
                        showProblem(null)
                        val buffer = ShortArray(RATE / 5)
                        val gate = QuietGate()
                        val loudness = Loudness()
                        val sentence = Sentence()
                        val name = NameWatch()
                        var chatting = false
                        val began = SystemClock.elapsedRealtime()
                        var logAt = began
                        var readAt = began
                        var checkedAt = began
                        var deafSince = 0L
                        var sound = ListenLog.Sound()
                        while (running) {
                            val n = record.read(buffer, 0, buffer.size)
                            check(n >= 0) { "microphone read error $n" }
                            val now = SystemClock.elapsedRealtime()
                            if (n == 0) {
                                check(now - readAt < NO_SOUND_MS) { "microphone delivers nothing" }
                                Thread.sleep(20)
                                continue
                            }
                            val length = n * 1000L / RATE
                            sound.longestGap = maxOf(sound.longestGap, now - readAt)
                            sound.heard += length
                            readAt = now
                            if ((0 until n).all { buffer[it] == 0.toShort() }) sound.zeros += length
                            if (now - checkedAt >= CHECK_MS) {
                                val silenced = record.activeRecordingConfiguration?.isClientSilenced == true
                                if (silenced) sound.silenced += now - checkedAt
                                checkedAt = now
                                if (!silenced || Conversation.inCall(this)) {
                                    if (deafSince != 0L) showProblem(null)
                                    deafSince = 0
                                } else if (deafSince == 0L) {
                                    deafSince = now
                                    showProblem(Language.text(this, "Android mikrofonu susturdu. Mikrofon izni kapalı olabilir.", "Android muted the microphone. The microphone permission may be off."))
                                    KeepAlive.renewMicrophone(this)
                                } else {
                                    check(now - deafSince < DEAF_MS) { "microphone silenced" }
                                }
                                if (!stopper.working) {
                                    stopper.close()
                                    stopper = StopListener(model) { AssistantEngine.onStopWord() }
                                }
                            }
                            if (now - logAt >= LOG_EVERY_MS) {
                                ListenLog.event(this, "dinliyor", now - logAt, sound)
                                logAt = now
                                sound = ListenLog.Sound()
                            }
                            val piece = buffer.copyOf(n)
                            if (Conversation.active) {
                                chatting = true
                                val pcm = bytes(piece)
                                // While Gemini hears the user, it handles "dur" itself.
                                if (Conversation.feed(pcm)) stopper.offer(pcm, Conversation.quiet)
                                continue
                            }
                            if (Speaker.audible) {
                                // Our own voice is no command, but "asistan dur" must still get through.
                                chatting = true
                                AssistantEngine.followUp.speaking(now)
                                stopper.offer(bytes(piece), false)
                                continue
                            }
                            if (chatting) {
                                // Start clean: the recogniser must not join words across the conversation.
                                chatting = false
                                stopper.conversationOver()
                                recognizer.reset()
                                sentence.clear()
                                gate.reset()
                            }
                            for (raw in gate.pass(piece)) {
                                val part = loudness.even(raw)
                                sound.recognised += part.size * 1000L / RATE
                                sentence.add(bytes(part))
                                if (recognizer.acceptWaveForm(part, part.size)) {
                                    understood(model, JSONObject(recognizer.result), sentence)
                                } else {
                                    val partial = JSONObject(recognizer.partialResult).optString("partial")
                                    if (partial.isNotBlank()) AssistantEngine.followUp.hearing(now)
                                    if (name.heard(partial)) { Reason.warm(this); AssistantEngine.warm(this) }
                                    AssistantEngine.setPartial(partial.replace("[unk]", "").trim())
                                }
                                if (Conversation.active) break
                            }
                            // The room went quiet in the middle of a guess. Finish it now, or it would
                            // be joined with whatever is said next, perhaps hours later.
                            if (!gate.open && !sentence.isEmpty) understood(model, JSONObject(recognizer.finalResult), sentence)
                            // Long-running native counters and memory start over once a day, in a quiet moment.
                            if (now - began > RENEW_MS && sentence.isEmpty && !Conversation.active) break
                        }
                    } finally {
                        record.release()
                        stopper.close()
                    }
                }
            }
        } catch (e: Throwable) {
            Log.e(TAG, "listening failed", e)
            failed = true
        }
        AssistantEngine.setVoice(if (failed) "error" else "off")
        return !failed
    }

    private fun bytes(piece: ShortArray) = ByteArray(piece.size * 2).also {
        ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(piece)
    }

    private fun understood(model: Model, result: JSONObject, sentence: Sentence) {
        // Forward only what follows the wake word, never earlier talk in the room.
        val audio = sentence.from(wakeStart(result) ?: 0.0)
        sentence.clear()
        val text = result.optString("text")
        val sure = confidence(result) >= MIN_CONFIDENCE
        try {
            AssistantEngine.onSpeech(
                this, text, sure, audio,
                called = wakeConfidence(result) >= MIN_WAKE_CONFIDENCE
            ) {
                val words = ScreenService.instance?.vocabulary().orEmpty()
                Reason.holding { SecondPass.hear(model, it, words, text, sure, ScreenService.instance?.view?.titles.orEmpty()) }
            }
        } catch (e: Exception) {
            // One failed request must not stop the assistant from listening.
            Log.e(TAG, "request failed", e)
            AssistantEngine.add("Asistan", "Beklenmeyen hata: ${e.javaClass.simpleName}", false)
        }
    }

    @Volatile private var problem: String? = null

    /** The permanent notification must not claim that we listen when we cannot. */
    private fun showProblem(text: String?) {
        if (problem == text) return
        problem = text
        if (running) getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification())
    }

    private fun notification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, Language.text(this, "Asistan dinleme", "Assistant listening"), NotificationManager.IMPORTANCE_LOW)
        )
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(
            this, 1, Intent(this, VoiceService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_mark)
            .setContentTitle(if (problem == null) Language.text(this, "Asistan dinliyor", "The assistant is listening")
                else Language.text(this, "Asistan duyamıyor", "The assistant cannot hear"))
            .setContentText(problem ?: Language.text(this, "\"Asistan\" deyip komutunu söyle. Ardından adını söylemeden devam edebilirsin.",
                "Say \"Asistan\" and then a command in Turkish. After that you can go on without the name."))
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, Language.text(this, "Durdur", "Stop"), stop).build())
            .build()
    }

    override fun onDestroy() {
        running = false
        alive = false
        current = null
        thread?.let { if (retrying) it.interrupt() }
        Conversation.stop()
        Ear.release()
        Reason.release()
        Watch.stop()
        wakeLock?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }
}
