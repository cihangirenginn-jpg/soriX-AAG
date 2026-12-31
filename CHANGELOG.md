# Changelog

## 1.7.0 (2026-12-31)

The builds 1.8.0 to 1.11.0 were only on the test phone. This release holds all of them. It has been tried on the phone by
typing, most of the newest parts not yet by voice.

Learning

- Night school: while the phone charges and nobody uses it, it trains its small layer with your own phrases, on the phone
  itself. The new state is kept only when it passes the old exam.
- A phrase you taught reaches further. "Şimdi eve geldim" does what "eve geldim" was taught for, "eve geliyorum" is asked
  about, and the opposite, "eve gelmedim", is not offered.
- Learns from "hayır": it asks what you wanted, and links your next command to what you had said first. It always tells you
  so, and "yanlış" takes it back. "Hayır, sesi kıs" also works in one breath.
- Notebook: soriX-AAG counts what you do again and again and writes it down in plain sentences, together with firm guesses
  about what it did not understand. You approve, deny or delete each one. An approved habit about brightness or volume can
  be done at its time, if you want that.
- "What it may see": a separate choice for each kind of data. Everything that watches is off at first. Turning one off
  deletes what was collected.

Language model

- The app downloads Qwen itself: 507 MB, once, only after you agree. It shows the progress, can be paused, goes on where
  it stopped and checks the file. It warns before it uses mobile data. Until now this needed root and a computer.

Understanding

- Understands by the result: every job has a line that says what is different afterwards ("a dark place becomes bright").
  The language model compares a new sentence with these results, so a job no longer needs lessons. It still asks first.
- The small model learned from 1,214 more sentences. In three exams we wrote beforehand, the right thing is offered for 154
  of 175 requests instead of 131, and 15 of 118 everyday sentences lead to a needless question instead of 18.
- Requests nobody planned for: it searches the pages and rows of the phone's own settings, offline, and offers up to three
  choices. Answer with "bir", "iki", "üç", the name or "hiçbiri". It only opens pages, it never changes a setting this way.
- Weather for a place, a day or rain: "konya'da hava nasıl", "cumartesi hava nasıl olacak". It opens a search.
- "Yarın sabah altıda uyanacağımı hatırla" sets the alarm, "uygulama indirmek istiyorum" opens the app store.
- "Annemi ara" finds the number in your contacts and "yarın ne işim var" reads your calendar, if you allow it.
- Short words the ear gets wrong are put right by the word next to them: "adam kur", "telfi çek", "anne menüye dön".

Explaining itself

- "Neden yaptın", "neden yapmadın" and "bunu neden sordun" are answered with the reason that was written down at that time.
- "Neyi anlamadın" lists what is still open. "Dün ne yaptın", "bu hafta ne yaptın" and "dün ne öğrendin" read the diary.

Without root

- Most commands no longer need root. They use the permissions of the app first and root only when that does not work.
- Wi-Fi, Bluetooth, airplane mode and night light are switched in the quick settings, which open for a moment. This needs
  screen control.
- Listening can start by itself without root while screen control is on.
- When a permission is missing and there is no root, soriX-AAG names it and opens its page.

Fixed

- The ringer could not be turned up again after it had been silenced.
- "Tarayıcıyı aç" could switch on the torch, and other clearly heard sentences were replaced by commands that only sounded
  like them.
- Choices were lost when the answer was not understood. It now asks once more, and "aç" counts as "üç" there.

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
