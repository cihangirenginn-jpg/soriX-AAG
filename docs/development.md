# Development

## Structure

- `flutter_app/lib/`: the screens only. Their languages are in `l10n.dart`.
- `flutter_app/android/app/src/main/kotlin/com/nxg/openclawproot/assistant/`: the assistant itself. It also works while the
  screen is off.
- `mantik/`: the reasoning engine ("mantık" is Turkish for logic).

| File | Job |
|---|---|
| `VoiceService.kt` | Microphone, silence, first recognition |
| `Loudness.kt`, `QuietGate.kt` | Raises quiet speech, stops recognition while it is silent |
| `Ear.kt` | Writes down the command with seda |
| `SecondPass.kt` | Listens to a sentence in several ways and picks the meaning that fits best |
| `Syllables.kt`, `Mend.kt` | Finds the command that sounds closest, repairs small hearing mistakes |
| `Understanding.kt`, `IntentModel.kt` | Rules first, then a small trained model |
| `ModelStore.kt` | Downloads the language model, goes on after a break, checks it |
| `Reason.kt`, `NameWatch.kt` | Asks the language model when nothing else understood |
| `Brain.kt` | Learned phrases and the diary |
| `Kin.kt` | Whether two sentences say the same, nearly the same or the opposite |
| `Diary.kt` | Answers "neden yaptın", "neyi anlamadın", "dün ne yaptın" |
| `ScreenService.kt`, `ScreenContext.kt` | Reads and taps the app in front |
| `Catalog.kt`, `resources/anlama/komutlar.txt` | The list of commands |
| `FollowUp.kt` | Going on without the wake word |
| `Language.kt` | Language of screens and notifications |
| `AssistantEngine.kt` | Carries out a request from start to finish |

The application ID is still `com.nxg.openclawproot`, from the project this one started from. Changing it would make Android
treat the app as a different one, and existing users would lose their settings.

## Files that are not in git

They are too large. The quickest way is to take them out of a released APK:

```sh
scripts/fetch-large-files.sh sorix-aag.apk
```

Then put `sherpa-onnx-2.0.4.jar` from the [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx/releases) release into
`flutter_app/android/app/libs/`. The original sources:

- Wake word: `scripts/fetch-vosk-model.sh` downloads the Vosk model.
- Commands: [seda v0.2](https://huggingface.co/atasoglu/seda-v0.2), revision `f5919dc9`. The three `.onnx` files in `final/` and
  `tokens.txt` go into `flutter_app/android/app/src/main/assets/seda/`.
- Voice: the Turkish Piper voice "fettah" medium (int8) and the arm64 library, both from sherpa-onnx. Their places are listed in
  `flutter_app/.gitignore`.

## Check and build

```sh
cd flutter_app
flutter analyze
flutter test
flutter build apk --release --target-platform android-arm64
cd android
./gradlew :app:testDebugUnitTest
```

Without `flutter_app/android/key.properties` the APK is signed with your own debug key. To update an app that is already
installed, use the same key and do not uninstall it, or its settings and memory are lost:

```sh
adb install -r flutter_app/build/app/outputs/flutter-apk/app-release.apk
```

## Adding commands

Add a line to `komutlar.txt`, then train the small model again: run the test `ModelTraining` with the environment variable
`SORIX_TRAIN` set to the path of a Turkish word list, one word per line.

The files `anlama-*.txt` in the test resources are exams. They were written before training and must not be used as
training data. `anlama-tuzak.txt` holds sentences that must not do anything.

## Reasoning engine

`mantik.cpp` runs on the phone as a program of its own. `katman.cpp` trains the final decision on a computer.
`dersler.txt` holds the lessons: the job, the sentence the assistant understands, and examples. The exams `sinav1.txt` to
`sinav11.txt` were written before the lessons and results they test. `sinav8.txt` and `sinav10.txt` have been looked at
since, `sinav9.txt` and `sinav11.txt` have not: only their totals are known. Write a new exam before the next training.
`EngineMeasure` counts what the user would get for them: rules, model, results and the settings search together.

`sonuclar.txt` says what is different after a job, one line each: name, the sentence the assistant understands, the
result. A new job needs only such a line. Keep the copy in `resources/anlama/` the same, `Diary.kt` explains with it. A sentence is compared with all results (`fits` in `ortak.h`), and the trained
layer decides about the jobs it knows and about everyday talk.

At night the same program runs with `-gece` on the phone, see `Night.kt`. It trains the layer once more with the user's
own phrases and keeps the new one only when `sinav.bin` does not get worse.

1. `mantik/derle.sh` builds the programs. Copy `libmantik.so` into `jniLibs/arm64-v8a`.
2. `mantik/egit.sh` trains in WSL and prints the exam results. Copy the `.bin` files and `isler.txt` into
   `assets/mantik`.

The language model is `Qwen3.5-0.8B-Q4_0.gguf` (507 MB) from
[unsloth/Qwen3.5-0.8B-GGUF](https://huggingface.co/unsloth/Qwen3.5-0.8B-GGUF). The app downloads it from there, always
the same version: address, size and SHA-256 are in `ModelStore.kt`. With another model the trained layer does not fit, so
train again when you change it. To try one that is not published, put it into the private folder of the app, which only
root can write to:

```sh
adb push Qwen3.5-0.8B-Q4_0.gguf /data/local/tmp/model.gguf
adb shell
su
D=/data/data/com.nxg.openclawproot/files
mkdir -p $D/mantik
mv /data/local/tmp/model.gguf $D/mantik/model.gguf
chown -R $(stat -c %u:%g $D) $D/mantik
chcon -R $(stat -c %C $D) $D/mantik
```

It stays there when the app is updated. It is only started when at least 1.2 GB of memory is free, and it closes again
after a while.

## Design

Colors are in `lib/theme.dart`, the mark is in `lib/widgets/voice_mark.dart`. The Android icons were drawn with the same
numbers, so change them together. To draw the pictures in the README from the real screens:

```sh
flutter test tool/screenshots.dart --update-goldens
```
