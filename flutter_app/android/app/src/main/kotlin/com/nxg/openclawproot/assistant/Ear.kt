package com.nxg.openclawproot.assistant

import android.content.Context
import android.content.res.AssetManager
import android.os.SystemClock
import android.util.Log
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors

/**
 * Writes down one sentence with any word in it. Far better at that than Vosk, but too heavy to
 * listen all day, so Vosk keeps waiting for the name. Until it is loaded, or where it cannot run,
 * [hear] gives null and Vosk does this too.
 */
object Ear {
    private const val TAG = "Ear"
    private const val ASSET = "seda"
    private const val THREADS = 4
    /** The model works on pieces of 5.12 s. A piece that is not full is never looked at. */
    private const val PIECE = 81_920
    private const val PIECE_EXTRA = 4_000
    private const val BEFORE = 3_200
    private const val AFTER = 4_800
    /** "Asistem" and "pakistan" are our name, "sistem" is not. */
    private const val NAME = 0.7

    private val worker = Executors.newSingleThreadExecutor()
    private var recognizer: OnlineRecognizer? = null
    @Volatile private var wanted = false
    @Volatile var ready = false
        private set

    fun prepare(context: Context) {
        val assets = context.applicationContext.assets
        wanted = true
        worker.execute {
            if (!wanted || ready) return@execute
            try {
                val began = SystemClock.elapsedRealtime()
                load(assets, ASSET)
                Log.i(TAG, "ready in ${SystemClock.elapsedRealtime() - began} ms")
            } catch (e: Throwable) {
                Log.e(TAG, "cannot load, Vosk does it alone", e)
            }
        }
    }

    /** Gives the memory back when nobody listens any more. */
    fun release() {
        wanted = false
        worker.execute {
            if (!wanted) synchronized(this) { ready = false; recognizer?.release(); recognizer = null }
        }
    }

    /** From the package itself, or from a folder when [assets] is null. */
    fun load(assets: AssetManager?, dir: String) {
        val transducer = OnlineTransducerModelConfig()
        transducer.encoder = "$dir/encoder.int8.onnx"
        transducer.decoder = "$dir/decoder.onnx"
        transducer.joiner = "$dir/joiner.int8.onnx"
        val model = OnlineModelConfig()
        model.transducer = transducer
        model.tokens = "$dir/tokens.txt"
        model.numThreads = THREADS
        model.modelType = "zipformer2"
        val features = FeatureConfig()
        features.sampleRate = VoiceService.RATE
        features.featureDim = 80
        val config = OnlineRecognizerConfig()
        config.featConfig = features
        config.modelConfig = model
        config.enableEndpoint = false
        config.decodingMethod = "greedy_search"
        val made = OnlineRecognizer(assets, config)
        synchronized(this) { recognizer = made; ready = true }
    }

    /** How many samples to hand over for [spoken] samples of speech: whole pieces, or the end is lost. */
    fun padded(spoken: Int) = (BEFORE + spoken + AFTER + PIECE - 1) / PIECE * PIECE + PIECE_EXTRA

    /** What was said in [pcm], or null when somebody else has to listen. */
    fun hear(pcm: ByteArray): String? = synchronized(this) {
        val r = recognizer ?: return null
        try {
            val from = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            val spoken = from.remaining()
            val samples = FloatArray(padded(spoken))
            for (i in 0 until spoken) samples[BEFORE + i] = from.get(i) / 32768f
            val stream = r.createStream("")
            try {
                stream.acceptWaveform(samples, VoiceService.RATE)
                stream.inputFinished()
                while (r.isReady(stream)) r.decode(stream)
                named(r.getResult(stream).text)
            } finally {
                stream.release()
            }
        } catch (e: Throwable) {
            Log.e(TAG, "hearing failed", e)
            null
        }
    }

    /** Our name in its own spelling, when the sentence begins with something that is nearly it. */
    fun named(text: String): String {
        val words = text.trim().split(Regex("\\s+"))
        if (words.size > 0 && words[0].isNotEmpty() && SecondPass.alike(words[0], CommandParser.WAKE_WORD) >= NAME)
            return (listOf(CommandParser.WAKE_WORD) + words.drop(1)).joinToString(" ")
        return words.joinToString(" ")
    }
}
