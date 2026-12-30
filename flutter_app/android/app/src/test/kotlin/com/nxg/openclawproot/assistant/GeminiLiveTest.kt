package com.nxg.openclawproot.assistant

import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.ByteString.Companion.encodeUtf8
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class GeminiLiveTest {
    private val server = MockWebServer()
    private val received = LinkedBlockingQueue<JSONObject>()
    private val events = LinkedBlockingQueue<Any>()
    private lateinit var remote: WebSocket
    private object NoError

    private fun open(onSetup: (WebSocket) -> Unit): GeminiLive {
        server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { remote = webSocket }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(code, null) }
            override fun onMessage(webSocket: WebSocket, text: String) {
                val m = JSONObject(text)
                if (m.has("setup")) onSetup(webSocket)
                received.add(m)
            }
        }))
        server.start()
        return GeminiLive("test-key", object : GeminiLive.Listener {
            override fun onReady() { events.add("ready") }
            override fun onAudio(pcm: ByteArray) { events.add(pcm) }
            override fun onInterrupted() { events.add("interrupted") }
            override fun onUserText(text: String) { events.add("user:$text") }
            override fun onModelText(text: String) { events.add("model:$text") }
            override fun onTurnComplete() { events.add("turn") }
            override fun onToolCall(id: String, name: String, args: JSONObject) { events.add("tool:$id:$name:${args.optString("komut")}") }
            override fun onToolCancelled(id: String) { events.add("cancel:$id") }
            override fun onSearched() {}
            override fun onClosed(error: String?) { events.add(error ?: NoError) }
        }, url = server.url("/live").toString())
    }

    private fun event() = events.poll(5, TimeUnit.SECONDS)
    private fun message() = received.poll(5, TimeUnit.SECONDS)!!

    @After fun tearDown() = server.shutdown()

    @Test fun speechSaidWhileConnectingIsSentAfterSetupInOrder() {
        val live = open { it.send("""{"setupComplete":{}}""".encodeUtf8()) }
        live.sendAudio(byteArrayOf(1, 2)); live.sendText("merhaba")
        live.connect()
        val setup = message().getJSONObject("setup")
        assertEquals("models/gemini-live-1", setup.getString("model"))
        val speech = setup.getJSONObject("generationConfig").getJSONObject("speechConfig")
        assertEquals("tr-TR", speech.getString("languageCode"))
        assertEquals("Kore", speech.getJSONObject("voiceConfig").getJSONObject("prebuiltVoiceConfig").getString("voiceName"))
        assertEquals("NO_INTERRUPTION", setup.getJSONObject("realtimeInputConfig").getString("activityHandling"))
        assertEquals("AQI=", message().getJSONObject("realtimeInput").getJSONObject("audio").getString("data"))
        assertEquals("merhaba", message().getJSONObject("realtimeInput").getString("text"))
        assertEquals("ready", event())
    }

    @Test fun keyIsSentInHeaderAndNeverInUrl() {
        open { it.send("""{"setupComplete":{}}""") }.connect()
        val request = server.takeRequest(5, TimeUnit.SECONDS)!!
        assertEquals("test-key", request.getHeader("x-goog-api-key"))
        assertFalse(request.path!!.contains("test-key"))
    }

    @Test fun deliversSpeechTextAndToolCalls() {
        val audio = Base64.getEncoder().encodeToString(byteArrayOf(9, 8, 7, 6))
        val live = open {
            it.send("""{"setupComplete":{}}""")
            it.send("""{"serverContent":{"inputTranscription":{"text":"feneri aç"}}}""")
            it.send("""{"toolCall":{"functionCalls":[{"id":"7","name":"telefon_komutu","args":{"komut":"feneri aç"}}]}}""")
            it.send("""{"serverContent":{"modelTurn":{"parts":[{"inlineData":{"mimeType":"audio/pcm;rate=24000","data":"$audio"}}]},"outputTranscription":{"text":"Açtım"},"turnComplete":true}}""")
        }
        live.connect()
        assertEquals("ready", event())
        assertEquals("user:feneri aç", event())
        assertEquals("tool:7:telefon_komutu:feneri aç", event())
        assertArrayEquals(byteArrayOf(9, 8, 7, 6), event() as ByteArray)
        assertEquals("model:Açtım", event())
        assertEquals("turn", event())
        message()
        live.sendToolResult("7", "telefon_komutu", true, "Fener açıldı")
        val answer = message().getJSONObject("toolResponse").getJSONArray("functionResponses").getJSONObject(0)
        assertEquals("7", answer.getString("id"))
        assertTrue(answer.getJSONObject("response").getBoolean("basarili"))
    }

    @Test fun cancelledToolCallsAreReported() {
        open { it.send("""{"toolCallCancellation":{"ids":["7","8"]}}""") }.connect()
        assertEquals("cancel:7", event())
        assertEquals("cancel:8", event())
    }

    @Test fun invalidKeyIsExplainedOnce() {
        open { it.close(1007, "API key not valid. Please pass a valid API key.") }.connect()
        assertTrue((event() as String).contains("API key not valid"))
        assertNull(events.poll(300, TimeUnit.MILLISECONDS))
    }

    @Test fun errorNeverShowsTheKey() {
        open { it.close(1007, "API key test-key expired") }.connect()
        val error = event() as String
        assertTrue(error.contains("expired"))
        assertFalse(error.contains("test-key"))
    }

    @Test fun closingOurselvesIsNotAnError() {
        val live = open { it.send("""{"setupComplete":{}}""") }
        live.connect()
        assertEquals("ready", event())
        live.close()
        assertEquals(NoError, event())
        assertNull(events.poll(300, TimeUnit.MILLISECONDS))
    }

    @Test fun garbageFromServerEndsTheConversation() {
        open { it.send("not json") }.connect()
        assertTrue((event() as String).contains("anlaşılmayan"))
    }

    @Test fun memoryIsPartOfTheSetup() {
        assertTrue(GeminiLive.setupMessage(memory = "1. Ankara'da yaşıyor").toString().contains("1. Ankara'da yaşıyor"))
        assertTrue(GeminiLive.setupMessage().toString().contains("Hafızan şu an boş"))
    }

    @Test fun picturesAreOfferedOnlyWithTheirOwnPermission() {
        val name = GeminiLive.TOOL_LOOK
        assertFalse(GeminiLive.setupMessage(screen = true).toString().contains(name))
        assertFalse(GeminiLive.setupMessage(screen = false, look = true).toString().contains(name))
        assertTrue(GeminiLive.setupMessage(screen = true, look = true).toString().contains(name))
    }

    @Test fun canSearchTheWebAndKnowsTheDate() {
        for (screen in listOf(true, false)) {
            val setup = GeminiLive.setupMessage(screen).getJSONObject("setup")
            val tools = setup.getJSONArray("tools")
            assertTrue((0 until tools.length()).any { tools.getJSONObject(it).has("googleSearch") })
            val instructions = setup.getJSONObject("systemInstruction").toString()
            assertFalse(instructions.contains("arama yapamazsın"))
            assertTrue(instructions.contains(java.time.LocalDate.now().year.toString()))
        }
    }
}
