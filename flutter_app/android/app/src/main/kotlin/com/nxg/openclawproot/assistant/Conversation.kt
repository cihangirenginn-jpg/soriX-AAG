package com.nxg.openclawproot.assistant

import android.content.Context
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import org.json.JSONObject
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * The current Gemini conversation, if any. Audio leaves the phone only between start()
 * and the end of the conversation, which closes itself after a short silence.
 */
object Conversation {
    private const val IDLE_MS = 12000L
    /** A web search can keep the model busy for longer than a pause in the talk. */
    private const val ANSWER_MS = 25000L
    private const val MAX_WAIT_MS = 10000L
    /** The written form of a question can arrive after its answer. */
    private const val LATE_MS = 1500L
    private const val MAX_TOOL_S = 60L
    private const val ECHO_MS = 200L
    private const val MAX_SCREEN_STEPS = 60
    private const val CHUNK = 6400 // 0.2 s of 16 kHz audio
    private const val MAX_MS = 10 * 60 * 1000L

    private val main = Handler(Looper.getMainLooper())
    private var live: GeminiLive? = null
    private var appContext: Context? = null // The application, never a screen.
    private var player: VoicePlayer? = null
    private var gate = SpeechGate()
    private var startedAt = 0L
    private var lastActivity = 0L
    private var closeAfterSpeech = false
    private var ready = false
    /** The server hung up, only the rest of its speech is still playing. */
    private var serverGone = false
    /** The model owes an answer to a question or to the result of a tool. */
    private var awaiting = false
    private var turnEndedAt = 0L
    private val said = StringBuilder() // Everything from the user in this conversation.
    private val known = mutableListOf<String>() // Notes under the numbers the model knows them by.
    private var toolsRunning = 0
    private var screenSteps = 0
    /** Something other than the user, such as a web page, may have spoken to the model. */
    private var sawScreen = false
    private val cancelled = mutableSetOf<String>()
    private val toolQueue = Executors.newSingleThreadExecutor()
    private val userText = StringBuilder()
    private val modelText = StringBuilder()

    /** True while no speech comes out of the speaker. */
    val quiet: Boolean @Synchronized get() = player?.playing() != true

    private var notes: Memory? = null

    @Synchronized
    fun memory(context: Context): Memory =
        notes ?: Memory(File(context.applicationContext.filesDir, "hafiza.json")).also { notes = it }

    val active: Boolean @Synchronized get() = live != null

    fun available(context: Context) = !LocalMode.on(context) && SecretStore.hasGeminiKey(context) && online(context)

    private fun online(context: Context): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val caps = manager.getNetworkCapabilities(manager.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /** [speech] is what the user already said after waking us, [text] is a typed question. */
    @Synchronized
    fun start(context: Context, speech: ByteArray? = null, text: String? = null) {
        val app = context.applicationContext
        val current = live
        if (current != null && !serverGone) {
            text?.let { touch(); showUser(it); current.sendText(it) }
            return
        }
        if (current != null) end(null)
        if (inCall(app)) {
            AssistantEngine.add(text ?: "Asistan", "Telefon görüşmesi sırasında sohbet açılmaz", false)
            return
        }
        val key = SecretStore.geminiKey(app)
        if (key == null) {
            AssistantEngine.add("Gemini", "Gemini anahtarı okunamadı. Yeniden gir.", false)
            return
        }
        // Before anything else changes: without a speaker there must be no half-started conversation.
        val speaker = try { VoicePlayer() } catch (_: RuntimeException) {
            AssistantEngine.add("Gemini", "Hoparlör açılamadı. Biraz sonra dene.", false)
            return
        }
        userText.clear(); modelText.clear()
        closeAfterSpeech = false
        ready = false
        serverGone = false
        awaiting = false
        said.clear()
        val notes = memory(app).all()
        known.clear(); known += notes
        toolsRunning = 0
        screenSteps = 0
        sawScreen = false
        cancelled.clear()
        startedAt = SystemClock.elapsedRealtime()
        touch()
        lateinit var session: GeminiLive
        // Late callbacks of an ended conversation must not touch the next one.
        fun mine(block: () -> Unit) = synchronized(this) { if (live === session) block() }
        session = GeminiLive(key, object : GeminiLive.Listener {
            override fun onReady() = mine { ready = true; AssistantEngine.setChat("live") }
            override fun onAudio(pcm: ByteArray) = mine { touch(); gate.onAudio(lastActivity); player?.play(pcm) }
            override fun onInterrupted() = mine { gate.onAnswerEnd(); player?.flush() }
            override fun onUserText(text: String) = mine { touch(); if (lastActivity - turnEndedAt > LATE_MS) awaiting = true; userText.append(text); said.append(text) }
            override fun onModelText(text: String) = mine { modelText.append(text) }
            override fun onTurnComplete() = mine { awaiting = false; turnEndedAt = SystemClock.elapsedRealtime(); gate.onAnswerEnd(); publishTurn() }
            override fun onSearched() = mine { sawScreen = true }
            override fun onToolCancelled(id: String) = mine { cancelled += id }
            override fun onToolCall(id: String, name: String, args: JSONObject) {
                mine { touch(); toolsRunning++; gate.onWorkStart(); AssistantEngine.setChat("working") }
                val finish = { ok: Boolean?, message: String ->
                    mine {
                        toolsRunning--
                        awaiting = true
                        touch()
                        gate.onWorkEnd(lastActivity)
                        if (toolsRunning == 0) AssistantEngine.setChat("live")
                    }
                    if (ok != null) session.sendToolResult(id, name, ok, message)
                }
                // Speech arrives faster than it is spoken. Let the sentence end before acting on it.
                toolQueue.execute {
                    awaitQuiet(session)
                    var wanted = false
                    mine { wanted = id !in cancelled && !serverGone }
                    if (!wanted) { finish(null, ""); return@execute }
                    // One tool at a time: two questions on the screen at once would be confusing.
                    val over = CountDownLatch(1)
                    val answer = { ok: Boolean, message: String -> finish(ok, message); over.countDown() }
                    try { runTool(app, session, name, args, answer) } catch (e: Exception) {
                        answer(false, "İşlem başarısız: ${e.javaClass.simpleName}")
                    }
                    over.await(MAX_TOOL_S, TimeUnit.SECONDS)
                }
            }
            override fun onClosed(error: String?) = mine {
                // The server hung up normally: let the last sentence play to its end.
                if (error == null && player?.playing() == true) { serverGone = true; closeAfterSpeech = true } else end(error)
            }
        }, screen = ScreenService.enabled, look = ScreenService.mayLook(app), memory = notes.mapIndexed { i, note -> "${i + 1}. $note" }.joinToString("\n"))
        live = session
        player = speaker
        gate = SpeechGate()
        AssistantEngine.setChat("connecting")
        try {
            speech?.let {
                for (i in it.indices step CHUNK) session.sendAudio(it.copyOfRange(i, minOf(i + CHUNK, it.size)))
            }
            text?.let { showUser(it); session.sendText(it) }
            session.connect()
            if (app.getSystemService(AudioManager::class.java).getStreamVolume(AudioManager.STREAM_MUSIC) == 0) {
                AssistantEngine.add("Gemini", "Medya sesi kapalı, cevabı duyamazsın. Sesi aç.", false)
            }
            appContext = app
            main.post(ticker)
        } catch (e: RuntimeException) {
            // Anything left behind here would keep the microphone away from the wake word for ever.
            end("Sohbet başlatılamadı: ${e.javaClass.simpleName}")
            session.close()
        }
    }

    /** The assistant must never talk over a phone call or send it to Google. */
    fun inCall(context: Context) = context.getSystemService(AudioManager::class.java).mode in
        setOf(AudioManager.MODE_RINGTONE, AudioManager.MODE_IN_CALL, AudioManager.MODE_IN_COMMUNICATION)

    /** Blocks until everything said so far has been heard, or the conversation is over. */
    private fun awaitQuiet(session: GeminiLive) {
        val start = SystemClock.elapsedRealtime()
        var spoke = false
        while (SystemClock.elapsedRealtime() - start < MAX_WAIT_MS) {
            val playing = synchronized(this) { live === session && player?.playing() == true }
            if (!playing) break
            spoke = true
            Thread.sleep(50)
        }
        if (spoke) Thread.sleep(ECHO_MS)
    }

    /**
     * Whether the user said one of [stems]. Keeps search results from writing into the memory.
     * The written form of the last words can arrive a little after the call.
     */
    private fun asked(vararg stems: String): Boolean {
        repeat(20) {
            val text = CommandParser.fold(synchronized(this) { said.toString() })
            if (stems.any { if (it.length > 4) it in text else Regex("\\b$it").containsMatchIn(text) }) return true
            Thread.sleep(100)
        }
        return false
    }

    private fun runTool(
        app: Context, session: GeminiLive, name: String, args: JSONObject, done: (Boolean, String) -> Unit
    ) {
        when (name) {
            GeminiLive.TOOL_COMMAND -> AssistantEngine.runForChat(app, args.optString("komut"), done)
            GeminiLive.TOOL_END -> {
                synchronized(this) { if (live === session) closeAfterSpeech = true }
                done(true, "Kapatılıyor")
            }
            GeminiLive.TOOL_REMEMBER -> {
                // A text on the screen must not be able to plant something in every later conversation.
                val result = if (synchronized(this) { sawScreen })
                    ActionResult(false, "Ekrana ya da internete bakılan sohbette hafızaya yazılmaz. Kullanıcı yeni bir sohbette söylemeli.")
                else if (!asked("hatirla", "unutma", "kaydet", "aklinda", "not al", "not et", "aklina", "notlar", "hafiza", "ogren"))
                    ActionResult(false, "Kullanıcı bunu hatırlamanı istemedi. İsterse \"hatırla\" demeli.")
                else memory(app).run {
                    val before = all().size
                    add(args.optString("bilgi")).let { r ->
                        if (!r.ok || all().size == before) r
                        else synchronized(this@Conversation) { known += all().last(); ActionResult(true, "${r.message} (${known.size} numara)") }
                    }
                }
                AssistantEngine.add("Hafıza", result.message, result.ok)
                AssistantEngine.refreshMemory(app)
                done(result.ok, result.message)
            }
            GeminiLive.TOOL_FORGET -> {
                val result = if (synchronized(this) { sawScreen })
                    ActionResult(false, "Ekrana ya da internete bakılan sohbette hafıza değiştirilmez. Kullanıcı yeni bir sohbette söylemeli.")
                else if (!asked("unut", "sil", "hafiza", "kaldir", "cikar"))
                    ActionResult(false, "Kullanıcı bir notun silinmesini istemedi")
                else synchronized(this) { known.getOrNull(args.optInt("no", 0) - 1) }?.let { memory(app).remove(it) }
                    ?: ActionResult(false, "Hafızada bu numarada not yok")
                AssistantEngine.add("Hafıza", result.message, result.ok)
                AssistantEngine.refreshMemory(app)
                done(result.ok, result.message)
            }
            in GeminiLive.SCREEN_TOOLS -> {
                val service = ScreenService.instance
                val allowed = synchronized(this) { live === session && screenSteps++ < MAX_SCREEN_STEPS }
                when {
                    service == null -> done(false, "Ekran kontrolü kapalı. Kullanıcı soriX-AAG'de açmalı.")
                    !allowed -> done(false, "Bu sohbet için adım sınırına ulaşıldı. Dur ve durumu anlat.")
                    else -> {
                        synchronized(this) { sawScreen = true }
                        service.run(name, args, { synchronized(Conversation) { live === session && !serverGone } }, session::sendImage, done)
                    }
                }
            }
            else -> done(false, "Böyle bir araç yok")
        }
    }

    /**
     * Microphone audio. Sends silence while we speak or work, so the model does not hear itself.
     * Returns whether that was the case.
     */
    fun feed(pcm: ByteArray): Boolean {
        val (session, muted) = synchronized(this) { (live ?: return false) to muted() }
        session.sendAudio(if (muted) ByteArray(pcm.size) else pcm)
        return muted
    }

    fun stop() = stop(null)

    /** [only] protects a conversation that began after the decision to stop. */
    private fun stop(only: GeminiLive?, error: String? = null) {
        // End here first, so a running tool stops even before the server is told.
        val session = synchronized(this) {
            live?.takeIf { only == null || it === only }?.also { end(error) }
        } ?: return
        session.close()
    }

    private fun muted() = gate.muted(SystemClock.elapsedRealtime(), player?.playing() == true)

    private fun touch() { lastActivity = SystemClock.elapsedRealtime() }

    private fun showUser(text: String) { userText.clear(); userText.append(text); said.append(' ').append(text); awaiting = true }

    private fun publishTurn() {
        val user = userText.toString().trim()
        val model = modelText.toString().trim()
        if (model.isNotEmpty()) AssistantEngine.add(user, model, true)
        userText.clear(); modelText.clear()
    }

    private fun end(error: String?) {
        publishTurn()
        live = null
        player?.release()
        player = null
        ScreenService.instance?.endSession()
        main.removeCallbacks(ticker)
        if (error != null) AssistantEngine.add("Gemini", error, false)
        AssistantEngine.setChat("off")
    }

    private val ticker = object : Runnable {
        override fun run() {
            var error: String? = null
            val session: GeminiLive
            val done = synchronized(this@Conversation) {
                session = live ?: return
                val now = SystemClock.elapsedRealtime()
                val speaking = muted()
                if (speaking || toolsRunning > 0) touch()
                AssistantEngine.setSpeaking(speaking && toolsRunning == 0)
                val patience = if (ready && awaiting) ANSWER_MS else IDLE_MS
                if (!ready && now - startedAt > IDLE_MS) error = "Gemini cevap vermedi. İnternet bağlantını kontrol et."
                error != null || serverGone && player?.playing() != true || appContext?.let(::inCall) == true || now - startedAt > MAX_MS ||
                    (!speaking && (closeAfterSpeech && now - lastActivity > 1500 || now - lastActivity > patience))
            }
            if (done) stop(session, error) else main.postDelayed(this, 500)
        }
    }
}
