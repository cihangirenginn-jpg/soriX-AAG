# Changelog

## 1.6.0 (2026-12-30)

- New name: soriX-AAG (AI Android Agent). Settings, permissions and learned phrases are kept.
- The screens and notifications can be switched to English in the settings. Turkish is the default, and commands and
  answers stay Turkish.
- The documents are in English.

## 1.5.0 (2026-12-30)

- Reasoning engine: when no rule understands a sentence, a small language model on the phone (Qwen3.5 0.8B) works out
  what was meant. "Merdivenlerde ışık yanmıyor" (the stairs are dark) makes it ask about the flashlight.
- It can only choose one of 102 known jobs and never acts without asking. A confirmed sentence is learned.
- It starts to open when the wake word is heard, waits while speech is written down and closes when it is not needed.
- "Açık uygulamalar" (open apps) shows the recent apps instead of clearing them. "Öncekine dön" (go back) returns to the
  previous screen, not the previous song.
- More phrases for VPN, data saver, battery details and opening apps.

## 1.4.0 (2026-12-30)

- A new speech model, seda v0.2, writes down the commands. Vosk only waits for the wake word, and fills in until the new
  model is loaded.
- The list of known commands can no longer replace a command that was clearly heard.
- One-letter hearing mistakes are repaired. Negative forms do nothing.

## 1.3.2 (2026-12-30)

- "Ana sayfa" (home), "dur" (stop) and "kapat" (close) work on their own.
- Scrolling is understood as it is really heard.

## 1.3.1 (2026-12-30)

- A separate ear for single words that are on the screen. It asks when a second hearing does not agree.

## 1.3.0 (2026-12-30)

- The wake word turns the screen on. A locked phone stays locked.
- The open screen counts as context, so the name of an entry is enough to tap it.

## 1.2.0 (2026-12-30)

- Second brain: learned phrases and a diary of actions are kept on the phone.
- Phrases can be taught, corrected with "yanlış" (wrong), seen and deleted.

## 1.1.0 (2026-12-30)

- Unclear commands are also compared by syllables, and the closest one is found by sound.

## 1.0.0 (2026-12-30)

- New design, and all settings on one page.
- The menu, terminal, server and setup of OpenClaw were removed, together with permissions the assistant does not use.

## Earlier (2026-12-28 to 2026-12-29)

- Control by voice, screen control, optional Gemini chat, 326 commands, a small trained model, Turkish answers, and
  going on without the wake word.
