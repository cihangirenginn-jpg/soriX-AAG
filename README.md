![soriX-AAG: AI Android Agent. Speak Turkish, the phone does it. Offline and free.](docs/design/cover.svg)

# soriX-AAG

**AAG = AI Android Agent.** A Turkish voice assistant that runs entirely on an Android phone. Say "Asistan",
give a command, and the phone does it. No server, no subscription, no computer.

[Download the demo APK](../../releases/latest) | [Development](docs/development.md) | [Changelog](CHANGELOG.md) | [Contributing](CONTRIBUTING.md)

| Listening | Waiting for a command | Settings |
|---|---|---|
| <img src="docs/design/home-light.png" width="250" alt="Home screen with the latest actions"> | <img src="docs/design/home-dark.png" width="250" alt="The button turns orange while it waits for a command"> | <img src="docs/design/settings.png" width="250" alt="Settings page"> |

> The screens are available in Turkish (default) and English. **Commands and spoken answers are Turkish only**,
> because the speech models and the training data are Turkish.

## What can you say?

| Job | Example | Meaning |
|---|---|---|
| Switch things | "Asistan, feneri aç" | Turn on the flashlight |
| Sound and screen | "Sesi kıs" | Lower the volume |
| Ask the phone | "Pil kaç" | Battery level |
| Open apps and settings | "Galeriyi aç" | Open the gallery |
| Use what is on the screen | "Güvenlik ve gizlilik" | Taps that entry while Settings is open |
| Alarms and timers | "Yediye çeyrek kala alarm kur" | Alarm at 6:45 |
| Several at once | "Feneri aç, sesi kıs" | Flashlight on, volume down |
| Say it indirectly | "Merdivenlerde ışık yanmıyor" | "The stairs are dark": it asks whether you want the flashlight |
| Teach it | "Yolumu göremiyorum deyince feneri aç" | When I say I cannot see my way, turn on the flashlight |
| Correct it | "Yanlış" | "Wrong", then say what you wanted |
| Ask why | "Neden yaptın" | "Why did you do that?" |

There are 326 built-in commands. For 15 seconds after an answer you can go on without saying "Asistan".

## How it works

```mermaid
flowchart LR
  mic[Microphone] --> wake[Vosk<br>waits for Asistan]
  wake --> ear[seda v0.2<br>writes the command]
  ear --> rules[Rules and a small<br>intent model]
  rules -->|understood| act[Phone action]
  rules -->|not understood| qwen[Qwen3.5 0.8B suggests a known job<br>and the phone's settings are searched]
  qwen --> ask[Asks you first]
  learn --> night[Night school<br>while charging]
  night --> qwen
  ask -->|yes| act
  ask -->|yes| learn[Learned phrases]
  learn --> rules
```

The language model never acts on its own. It can only pick from known jobs, and it always asks first. It has two ways to
find one: a small trained layer for sentences like those in its lessons, and a comparison with what each job changes
("a dark place becomes bright"), which needs no lessons at all. In three tests we wrote ourselves, the right job was offered
for 154 of 175 requests, and 15 of 118 sentences of everyday talk led to a needless question. So it does get things wrong,
which is why it asks.

## It gets to know you

- **Night school.** While the phone charges and is not in use, it trains its layer with the phrases you taught it. On the
  test phone this took six to ten minutes. A new state that does worse in the old exam is thrown away.
- **Notebook.** It counts what you do again and again and writes it down: "Every day around 23.30 you lower the
  brightness. Seen 6 times, not sure yet." You approve, deny or delete every line. The counting is plain code, so the
  language model cannot make things up about you.
- **What it may see.** App usage, brightness and volume, charger and headphones, contacts and calendar each have their own
  switch, off at first. Messages, the screen, sounds, notifications and your location are never recorded.

| Part | Technology |
|---|---|
| Assistant, services, screen control | Kotlin |
| Screens | Dart, Flutter |
| Reasoning program and trainer | C++, llama.cpp |
| Speech in and out | Vosk, sherpa-onnx |

## Try the demo

You need an arm64 phone with Android 10 or later.

1. Download the APK from [Releases](../../releases/latest) and install it. Android will ask you to allow installing from
   this source.
2. Tap the mark in the middle and allow the microphone.
3. Say "Asistan, feneri aç".
4. For English screens open the settings and choose **Uygulama dili > English**.

Good to know:

- It has only been tested on one phone: a rooted Xiaomi Mi 9 Lite with LineageOS 22.2 (Android 15).
- Root is optional. Without it, turn on **Screen control** for Wi-Fi, Bluetooth, airplane mode, opening apps and listening
  in the background. Brightness and the silent mode ask for a permission of their own.
- Some commands still need root, such as mobile data, location, restarting and switching off.
- **Screen control** is an accessibility service. It can read and tap the open app, so turn it on only if you want that.
- The language model (507 MB) is not in the APK. The app offers to download it once from its public page on Hugging Face,
  and it needs no internet after that. Everything except indirect sentences and night school works without it. It needs
  a processor from about 2018 or later and 1.2 GB of free memory while it thinks.
- This is a demo, signed with a development key. A later release may have to be installed from scratch.

## Privacy

- Commands are handled on the phone. Neither your voice nor your words are sent anywhere.
- The app has no analytics and no ads.
- Searches such as "Dolar kaç lira" open the browser.
- Downloading the language model contacts huggingface.co, only when you tap the button. Nothing you said is sent.
- Free conversation with Google Gemini is optional, off by default and needs your own key. During such a chat your voice
  goes to Google. **Work on the phone only** switches it off completely.
- Learned phrases, the notebook and the diary of actions stay on the phone. Text that looks like a password or a number is not stored.
- It asks before it deletes, sends or buys something.

## Known limits

- It still mishears some words from a distance and in noise.
- Much of what is new in 1.7.0 was tried on the phone by typing, not yet by voice.
- Listening all night used about 1.8 percent of the battery per hour on the test phone, measured with version 1.0.0 or
  earlier.

## License and credits

The source code is under the [MIT License](LICENSE). The models have their own licenses, listed in
[THIRD_PARTY.md](THIRD_PARTY.md). soriX-AAG began as a fork of
[openclaw-termux](https://github.com/mithun50/openclaw-termux) by Mithun Gowda B. The parts of that app were removed in
version 1.0.0.
