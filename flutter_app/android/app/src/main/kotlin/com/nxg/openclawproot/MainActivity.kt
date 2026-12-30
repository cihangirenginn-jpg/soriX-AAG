package com.nxg.openclawproot

import com.nxg.openclawproot.assistant.AssistantBridge
import com.nxg.openclawproot.assistant.AssistantEngine
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine

/** Only shows the screens. Listening lives in VoiceService and goes on without this activity. */
class MainActivity : FlutterActivity() {
    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        AssistantBridge.register(applicationContext, flutterEngine.dartExecutor.binaryMessenger)
        if (intent?.getBooleanExtra("voiceTest", false) == true) {
            AssistantBridge.recognizeTestFiles(applicationContext)
        }
    }

    override fun onStart() {
        super.onStart()
        AssistantEngine.uiVisible = true
    }

    override fun onStop() {
        AssistantEngine.uiVisible = false
        super.onStop()
    }
}
