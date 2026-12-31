package com.nxg.openclawproot.assistant

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import io.flutter.plugin.common.BinaryMessenger
import io.flutter.plugin.common.EventChannel
import io.flutter.plugin.common.MethodChannel
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File

/** Flutter side of the assistant. The screens call it, the work happens in AssistantEngine. */
object AssistantBridge {
    fun register(context: Context, messenger: BinaryMessenger) {
        val app = context.applicationContext
        AssistantEngine.refreshKey(app)
        AssistantEngine.refreshLook(app)
        AssistantEngine.refreshMemory(app)
        AssistantEngine.refreshLocal(app)
        AssistantEngine.refreshSpeaker(app)
        AssistantEngine.refreshLanguage(app)
        AssistantEngine.refreshAccess(app)
        ModelStore.refresh(app)
        Night.plan(app)
        KeepAlive.ensure(app, "uygulama")
        MethodChannel(messenger, "com.nxg.openclawproot/assistant").setMethodCallHandler { call, result ->
            when (call.method) {
                "start" -> try {
                    VoiceService.start(app); KeepAlive.setWanted(app, true); result.success(true)
                } catch (e: Exception) {
                    result.error("VOICE", e.message, null)
                }
                "stop" -> { KeepAlive.setWanted(app, false); VoiceService.stop(app); result.success(true) }
                "arm" -> { AssistantEngine.arm(); result.success(true) }
                "submit" -> { AssistantEngine.submit(app, call.argument<String>("text") ?: ""); result.success(true) }
                "confirm" -> { AssistantEngine.confirm(app, call.argument<Boolean>("accept") == true); result.success(true) }
                "setGeminiKey" -> try {
                    SecretStore.setGeminiKey(app, call.argument<String>("key") ?: "")
                    AssistantEngine.refreshKey(app)
                    result.success(true)
                } catch (e: Exception) {
                    // Never include the exception text: it could carry the key.
                    result.error("KEY", "Anahtar kaydedilemedi", null)
                }
                "endChat" -> { Conversation.stop(); result.success(true) }
                "setScreenControl" -> {
                    if (call.argument<Boolean>("enabled") == true) {
                        ScreenService.enable(app) { ok -> Handler(Looper.getMainLooper()).post { result.success(ok) } }
                    } else {
                        ScreenService.instance?.disableSelf()
                        result.success(true)
                    }
                }
                "setLook" -> { ScreenService.setLook(app, call.argument<Boolean>("enabled") == true); result.success(true) }
                "setLocalOnly" -> { LocalMode.set(app, call.argument<Boolean>("enabled") != false); result.success(true) }
                "setSpeaker" -> { Speaker.set(app, call.argument<Boolean>("enabled") != false); result.success(true) }
                "setLanguage" -> { Language.set(app, call.argument<String>("code") ?: ""); result.success(true) }
                "forget" -> {
                    val done = Conversation.memory(app).remove(call.argument<Int>("no") ?: 0, call.argument<String>("note"))
                    AssistantEngine.refreshMemory(app)
                    result.success(done.ok)
                }
                "unlearn" -> {
                    val done = AssistantEngine.brain(app).forget(call.argument<String>("said") ?: "")
                    AssistantEngine.refreshMemory(app)
                    if (done) AssistantEngine.quietly { Mine.unlearn(app) }
                    result.success(done)
                }
                "notebook" -> AssistantEngine.quietly {
                    // Somebody who opens it wants to see what is true now.
                    if (!Night.working) Night.count(app)
                    val book = notebook(app)
                    main.post { result.success(book) }
                }
                "answerEntry" -> AssistantEngine.quietly {
                    val right = call.argument<Boolean>("right") == true
                    val entry = Watch.notebook(app).answer(call.argument<String>("id") ?: "", right)
                    if (entry?.kind == Notebook.SAID) {
                        val said = entry.id.removePrefix("soz:")
                        if (right) AssistantEngine.brain(app).teach(said, entry.does) else AssistantEngine.brain(app).wrong(said, entry.does)
                        // It is a lesson from now on and stands in that list.
                        if (right) Watch.notebook(app).remove(entry.id)
                        AssistantEngine.refreshMemory(app)
                    }
                    Night.arm(app)
                    val book = notebook(app)
                    main.post { result.success(book) }
                }
                "aloneEntry" -> AssistantEngine.quietly {
                    Watch.notebook(app).alone(call.argument<String>("id") ?: "", call.argument<Boolean>("on") == true)
                    Night.arm(app)
                    val book = notebook(app)
                    main.post { result.success(book) }
                }
                "clearNotebook" -> AssistantEngine.quietly {
                    Night.stop(); Access.clearedNow(app); AssistantEngine.brain(app).clearDiary()
                    Watch.notebook(app).clear(); Watch.trail(app).clear(); Night.forget(app); Night.arm(app)
                    val book = notebook(app)
                    main.post { result.success(book) }
                }
                "notebookShown" -> { AssistantEngine.showNotebook(false); result.success(true) }
                "access" -> result.success(Access.all(app))
                "setAccess" -> {
                    Access.set(app, call.argument<String>("id") ?: "", call.argument<Int>("level") ?: 0)
                    AssistantEngine.refreshAccess(app)
                    AssistantEngine.quietly { Night.arm(app) }
                    result.success(Access.all(app))
                }
                "usagePage" -> result.success(try { app.startActivity(Access.usagePage()); true } catch (_: android.content.ActivityNotFoundException) { false })
                "thinkNow" -> { if (!Night.working) Thread({ Night.think(app) }, "night").start(); result.success(true) }
                "modelMetered" -> result.success(ModelStore.metered(app))
                "modelLoad" -> try {
                    ModelService.start(app, call.argument<Boolean>("mayCost") == true); result.success(true)
                } catch (e: IllegalStateException) {
                    result.error("MODEL", e.message, null)
                }
                "modelStop" -> { ModelStore.stop(); result.success(true) }
                "modelDelete" -> AssistantEngine.quietly { ModelStore.delete(app); main.post { result.success(true) } }
                "modelHide" -> { ModelStore.hide(app); result.success(true) }
                "checkRoot" -> { AssistantEngine.checkRoot(); result.success(true) }
                else -> result.notImplemented()
            }
        }
        EventChannel(messenger, "com.nxg.openclawproot/assistant_state").setStreamHandler(object : EventChannel.StreamHandler {
            override fun onListen(arguments: Any?, events: EventChannel.EventSink) {
                AssistantEngine.listener = { events.success(it) }
                events.success(AssistantEngine.snapshot())
            }
            override fun onCancel(arguments: Any?) { AssistantEngine.listener = null }
        })
    }

    private val main = Handler(Looper.getMainLooper())

    private fun notebook(app: Context): Map<String, Any> = mapOf(
        "entries" to Watch.notebook(app).shown().map {
            mapOf("id" to it.id, "kind" to it.kind, "text" to it.text, "right" to (it.state == Notebook.State.RIGHT), "alone" to it.alone,
                "canAlone" to (it.kind == Notebook.HABIT && !it.fading && it.minute >= 0 && Notebook.harmless(it.does)), "fading" to it.fading)
        },
        "events" to Watch.trail(app).all().size,
        "watching" to Source.entries.any { it != Source.COMMANDS && it.permission == null && Access.may(app, it) },
        "mayWrite" to Access.may(app, Source.SETTINGS, Access.WRITE),
        "canThink" to Reason.available(app),
        "report" to Night.report(app)
    )

    /**
     * Debug builds only: recognises 16 kHz mono WAV files from the app's external files
     * directory and writes the text next to them, so speech can be tested without a speaker.
     */
    fun recognizeTestFiles(context: Context) {
        if (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) return
        val dir = File(context.getExternalFilesDir(null), "voice-test")
        val files = dir.listFiles { f -> f.extension == "wav" }?.sorted() ?: return
        Thread {
            val out = StringBuilder()
            try {
                Model(VoiceService.modelDir(context).absolutePath).use { model ->
                    // Requests about a screen, with the words a settings page would show.
                    val screen = listOf("Ağ ve internet", "Bağlı cihazlar", "Uygulamalar", "Bildirimler", "Pil, %82",
                        "Depolama", "Ses ve titreşim", "Ekran", "Güvenlik ve gizlilik", "Konum", "Sistem", "Kaydedici", "Galeri")
                    for (f in files) {
                        val data = f.readBytes().let { it.copyOfRange(46, it.size) }
                        val t0 = SystemClock.elapsedRealtime()
                        val heard = SecondPass.hear(model, data, screen)
                        out.append("LOCAL ${f.name}\t${heard.free}\t${heard.screen} / ${heard.catalog} ${heard.catalogSure}\t${heard.sure}\t")
                            .append("${SecondPass.understand(heard, false)}\t${SystemClock.elapsedRealtime() - t0}/${data.size / 32} ms\n")
                    }
                    // The rest takes minutes, so show what is known already.
                    File(dir, "result.txt").writeText(out.toString())
                    for (f in files) {
                        val begin = SystemClock.elapsedRealtime()
                        Recognizer(model, VoiceService.RATE.toFloat(), VoiceService.grammarJson).use { r ->
                            r.setWords(true)
                            var min = 1.0
                            fun take(json: String) = JSONObject(json).let {
                                if (it.optString("text").isNotBlank()) min = minOf(min, VoiceService.confidence(it))
                                it.optString("text")
                            }
                            val bytes = f.readBytes()
                            // The header length varies, so look for the data chunk itself.
                            val start = String(bytes, 0, minOf(200, bytes.size), Charsets.ISO_8859_1).indexOf("data") + 8
                            val data = bytes.copyOfRange(start, bytes.size)
                            val parts = mutableListOf<String>()
                            for (i in data.indices step 6400) {
                                val chunk = data.copyOfRange(i, minOf(i + 6400, data.size))
                                if (r.acceptWaveForm(chunk, chunk.size)) parts += take(r.result)
                            }
                            parts += take(r.finalResult)
                            val text = parts.filter { it.isNotBlank() }.joinToString(" ")
                            val commands = CommandParser.afterWakeWord(text)?.let { CommandParser.parse(it) }
                            out.append("${f.name}\t$text\t${"%.2f".format(min)}\t${commands?.map { it.action }}\t${SystemClock.elapsedRealtime() - begin} ms\n")
                            // The stop word must be found in "dur" files and nowhere else.
                            Recognizer(model, VoiceService.RATE.toFloat()).use { s ->
                                val word = StopWord()
                                val t0 = SystemClock.elapsedRealtime()
                                val padded = data + ByteArray(32000)
                                val hit = (padded.indices step 6400).firstOrNull { i ->
                                    StopListener.step(s, word, padded.copyOfRange(i, minOf(i + 6400, padded.size)), quiet = true)
                                }
                                out.append("STOP ${f.name}\t${hit?.let { "at ${it / 32} ms" }}\t${SystemClock.elapsedRealtime() - t0}/${padded.size / 32} ms\n")
                            }
                        }
                    }
                    // Can our own answers be understood, and how long do they take?
                    for (line in listOf("Pil yüzde 92", "Fener açıldı", "Saat 08:20", "Ayarlar açıldı, \"Sistem, Diller\" seçildi",
                        "Sayaç kuruldu: 5 dakika", "\"Depolama\" bulamadım. Numarasını söyle.", "Bunu yapamıyorum ya da yanlış duydum")) {
                        val t0 = SystemClock.elapsedRealtime()
                        val (sound, rate) = Speaker.make(context, line) ?: break
                        val took = SystemClock.elapsedRealtime() - t0
                        val lead = rate / 2 // The recogniser needs a moment of silence before the first word.
                        val pcm = ShortArray(sound.size + lead) { if (it < lead) 0 else (sound[it - lead] * 32767).toInt().coerceIn(-32768, 32767).toShort() }
                        val heard = Recognizer(model, rate.toFloat()).use { r -> r.acceptWaveForm(pcm, pcm.size); JSONObject(r.finalResult).optString("text") }
                        out.append("SPEAK ${Spoken.of(line)}\t$heard\t$took/${sound.size * 1000L / rate} ms\n")
                    }
                    // Word times must keep counting across sentences and resets: see VoiceService.wakeStart.
                    Recognizer(model, VoiceService.RATE.toFloat(), VoiceService.grammarJson).use { r ->
                        r.setWords(true)
                        var fed = 0L
                        for ((n, f) in files.take(3).withIndex()) {
                            if (n == 2) r.reset()
                            val begin = fed / 32000.0
                            val data = f.readBytes().let { it.copyOfRange(46, it.size) } + ByteArray(64000)
                            for (i in data.indices step 6400) {
                                val chunk = data.copyOfRange(i, minOf(i + 6400, data.size))
                                fed += chunk.size
                                if (r.acceptWaveForm(chunk, chunk.size)) {
                                    val at = VoiceService.wakeStart(JSONObject(r.result))
                                    if (at != null) out.append("TIME file=$n begins=%.2f wake=%.2f\n".format(begin, at))
                                }
                            }
                        }
                    }
                    // The quiet gate must not change what is recognised, only how much work it takes.
                    val noise = java.util.Random(1)
                    val stream = files.map { f ->
                        val data = f.readBytes().let { it.copyOfRange(46, it.size) }
                        val sound = ShortArray(data.size / 2 + VoiceService.RATE * 8) { (noise.nextGaussian() * 10).toInt().toShort() }
                        for (i in 0 until data.size / 2) {
                            sound[i] = (sound[i] + (data[2 * i].toInt() and 255 or (data[2 * i + 1].toInt() shl 8))).coerceIn(-32768, 32767).toShort()
                        }
                        sound
                    }
                    for (gated in listOf(false, true)) Recognizer(model, VoiceService.RATE.toFloat(), VoiceService.grammarJson).use { r ->
                        val gate = QuietGate()
                        val t0 = android.os.Process.getElapsedCpuTime()
                        for ((n, sound) in stream.withIndex()) {
                            val heard = mutableListOf<String>()
                            var open = false
                            for (i in sound.indices step 3200) {
                                val piece = sound.copyOfRange(i, minOf(i + 3200, sound.size))
                                for (part in if (gated) gate.pass(piece) else listOf(piece)) {
                                    open = true
                                    if (r.acceptWaveForm(part, part.size)) { heard += JSONObject(r.result).optString("text"); open = false }
                                }
                                if (gated && open && !gate.open) { heard += JSONObject(r.finalResult).optString("text"); open = false }
                            }
                            out.append("GATE $gated ${files[n].name}\t${heard.filter { it.isNotBlank() }.joinToString(" | ")}\n")
                        }
                        out.append("GATE $gated cpu ${android.os.Process.getElapsedCpuTime() - t0} ms, sound ${stream.sumOf { it.size } / 16} ms\n")
                    }
                }
            } catch (e: Throwable) {
                out.append("ERROR $e\n")
            }
            File(dir, "result.txt").writeText(out.append("DONE\n").toString())
        }.start()
    }
}
