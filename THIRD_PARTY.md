# Third-party parts

The source code of soriX-AAG is under the [MIT License](LICENSE). The APK also contains these parts, unchanged:

| Part | Used for | License |
|---|---|---|
| [seda v0.2](https://huggingface.co/atasoglu/seda-v0.2) by atasoglu, revision `f5919dc9` | Writes down commands | [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/) |
| [vosk-model-small-tr-0.3](https://alphacephei.com/vosk/models) by Alpha Cephei | Waits for the wake word | Apache 2.0 |
| [Vosk](https://github.com/alphacep/vosk-api) | Speech recognition library | Apache 2.0 |
| [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) 2.0.4 | Runs seda and the voice | Apache 2.0 |
| [ONNX Runtime](https://github.com/microsoft/onnxruntime), inside sherpa-onnx | Runs the networks | MIT |
| [Piper voice "fettah" medium](https://huggingface.co/rhasspy/piper-voices) | Turkish voice | Dataset CC0, see its `MODEL_CARD` |
| [llama.cpp](https://github.com/ggml-org/llama.cpp) b13810 | Runs the language model | MIT |
| [Flutter](https://github.com/flutter/flutter) | Screens | BSD 3-Clause |
| [permission_handler](https://pub.dev/packages/permission_handler) | Permission dialogs | MIT |
| [OkHttp](https://github.com/square/okhttp) | Optional Gemini chat | Apache 2.0 |
| [JNA](https://github.com/java-native-access/jna) | Used by Vosk | Apache 2.0 or LGPL 2.1 |

Not in the APK, downloaded separately if you want it: [Qwen3.5 0.8B](https://huggingface.co/Qwen/Qwen3.5-0.8B), Apache 2.0.

The CC BY-SA license covers the seda model files, which are included as they were published.
