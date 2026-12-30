package com.nxg.openclawproot.assistant

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.SystemClock
import android.util.Log
import com.k2fsa.sherpa.onnx.GeneratedAudio
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import java.io.File
import java.util.concurrent.Executors

/** Turns what we show on the screen into something pleasant to hear. Pure, so it is unit tested. */
object Spoken {
    private const val MAX = 220
    private val quoted = Regex("\"([^\"]*)\"")
    private val clock = Regex("\\b(\\d{1,2}):(\\d{2})\\b")

    fun of(message: String): String {
        // A row reads "Sistem, Diller, hareketler, saat": its title is enough.
        val short = quoted.replace(message) { it.groupValues[1].substringBefore(',').substringBefore(" - ").trim() }
        val timed = clock.replace(short) { m ->
            val minutes = m.groupValues[2].toInt()
            m.groupValues[1].toInt().toString() + when { minutes == 0 -> ""; minutes < 10 -> " sıfır $minutes"; else -> " $minutes" }
        }
        val words = timed.replace("Wi-Fi", "vay fay").replace("Bluetooth", "blutut").replace("soriX-AAG", "soriks")
            .replace("enter'a basıldı", "arandı").replace("%", " yüzde ").replace(Regex("\\s+"), " ").trim()
            .replace("Google", "gugıl").replace("YouTube", "yutup").replace("WhatsApp", "vatsap").replace("Chrome", "krom")
            .replace(Regex("\\d{1,6}")) { " " + Pronounce.number(it.value.toInt()) + " " }
            .replace(Regex("\\s+"), " ").replace(Regex(" ([.,!?])"), "$1").trim()
        val cut = if (words.length <= MAX) words else words.take(MAX).substringBeforeLast(' ')
        return if (cut.isEmpty() || cut.last() in ".!?") cut else "$cut."
    }
}

/** Speaks Turkish with a voice that lives on the phone. Nothing is sent anywhere. */
object Speaker {
    private const val TAG = "Speaker"
    private const val PREFS = "assistant_speaker"
    private const val ON = "on"
    private const val ASSET = "fettah"
    private const val VERSION = "fettah-medium-int8-2"
    private const val TAIL_MS = 500L
    private const val THREADS = 4 // Measured on a Snapdragon 710: 1.1 s for a short answer, 1.2 with 2, 1.5 with 1.
    private val COMMON = listOf("Fener açıldı", "Fener kapatıldı", "Wi-Fi açıldı", "Wi-Fi kapatıldı", AssistantEngine.NOT_UNDERSTOOD)

    private val worker = Executors.newSingleThreadExecutor()
    private var tts: OfflineTts? = null
    private var broken = false
    @Volatile private var turn = 0
    @Volatile private var talking = false
    @Volatile private var quietAt = 0L

    fun on(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(ON, true)

    fun set(context: Context, value: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(ON, value).commit()
        if (!value) stop()
        AssistantEngine.refreshSpeaker(context)
    }

    /** While true the microphone hears us and not the user. */
    val audible get() = talking || SystemClock.elapsedRealtime() < quietAt

    /** Loads the voice early, so the first answer is not the slowest. */
    fun prepare(context: Context) {
        if (!on(context)) return
        val app = context.applicationContext
        worker.execute { voice(app) }
        // One job each, so a real answer never waits behind all of them.
        for (line in COMMON) worker.execute {
            try { voice(app)?.let { kept(it, Spoken.of(line)) } } catch (e: Exception) { Log.e(TAG, "preparing failed", e) }
        }
    }

    fun stop() { turn++ }

    fun say(context: Context, message: String) {
        val app = context.applicationContext
        if (!on(app) || Conversation.active || Conversation.inCall(app)) return
        val text = Spoken.of(message)
        if (text.isEmpty()) return
        val mine = ++turn // A newer answer replaces an older one.
        worker.execute {
            if (mine != turn) return@execute
            try {
                val engine = voice(app) ?: return@execute
                val began = SystemClock.elapsedRealtime()
                val sound = kept(engine, text)
                if (sound.samples.isEmpty() || sound.sampleRate <= 0) return@execute
                Log.i(TAG, "made ${sound.samples.size * 1000L / sound.sampleRate} ms of speech in ${SystemClock.elapsedRealtime() - began} ms")
                if (mine == turn && !Conversation.active) play(app, sound.samples, sound.sampleRate, mine)
            } catch (e: Exception) {
                Log.e(TAG, "speaking failed", e)
            }
        }
    }

    /** For measuring in debug builds. */
    fun make(context: Context, text: String) = worker.submit<Pair<FloatArray, Int>?> {
        voice(context.applicationContext)?.let { speech(it, Spoken.of(text)) }?.let { it.samples to it.sampleRate }
    }.get()

    /** The same few answers come up all day, so they are kept. Only used on [worker]. */
    private val made = object : LinkedHashMap<String, GeneratedAudio>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, GeneratedAudio>) = size > 40
    }

    private fun kept(engine: OfflineTts, text: String): GeneratedAudio {
        made[text]?.let { return it }
        return speech(engine, text).also { if (it.samples.isNotEmpty()) made[text] = it }
    }

    fun speech(engine: OfflineTts, text: String): GeneratedAudio {
        val config = GenerationConfig()
        config.phonemeCodepoints = arrayOf(Pronounce.of(text).codePoints().toArray())
        return engine.generateWithConfig(text, config)
    }

    private fun voice(context: Context): OfflineTts? {
        tts?.let { return it }
        if (broken) return null
        return try {
            val began = SystemClock.elapsedRealtime()
            load(context, THREADS).also { tts = it; Log.i(TAG, "voice ready in ${SystemClock.elapsedRealtime() - began} ms") }
        } catch (e: Throwable) {
            // Other processors have no engine in this build. Answers stay on the screen.
            Log.e(TAG, "no voice", e)
            broken = true
            null
        }
    }

    fun load(context: Context, threads: Int): OfflineTts {
        val dir = files(context)
        val vits = OfflineTtsVitsModelConfig()
        vits.model = File(dir, "tr_TR-fettah-medium.onnx").path
        vits.tokens = File(dir, "tokens.txt").path
        val model = OfflineTtsModelConfig()
        model.vits = vits
        model.numThreads = threads
        val config = OfflineTtsConfig()
        config.model = model
        return OfflineTts(null, config)
    }

    private fun files(context: Context): File {
        val target = File(context.filesDir, ASSET)
        val marker = File(target, ".version")
        if (!marker.exists() || marker.readText() != VERSION) {
            target.deleteRecursively()
            VoiceService.copyAsset(context, ASSET, target)
            marker.writeText(VERSION)
        }
        return target
    }

    private fun play(context: Context, samples: FloatArray, rate: Int, mine: Int) {
        val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
        val audio = context.getSystemService(AudioManager::class.java)
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attributes).build()
        val pcm = ShortArray(samples.size) { (samples[it] * 32767).toInt().coerceIn(-32768, 32767).toShort() }
        val track = AudioTrack.Builder().setAudioAttributes(attributes)
            .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(maxOf(2, pcm.size * 2)).setTransferMode(AudioTrack.MODE_STATIC).build()
        talking = true
        try {
            audio.requestAudioFocus(focus)
            track.write(pcm, 0, pcm.size)
            track.play()
            val end = SystemClock.elapsedRealtime() + pcm.size * 1000L / rate + 1000
            while (mine == turn && !Conversation.active && track.playbackHeadPosition < pcm.size && SystemClock.elapsedRealtime() < end) Thread.sleep(30)
        } finally {
            track.release()
            audio.abandonAudioFocusRequest(focus)
            quietAt = SystemClock.elapsedRealtime() + TAIL_MS
            talking = false
        }
    }
}
