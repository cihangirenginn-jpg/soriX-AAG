# AGENTS.md

Instructions for AI agents working in this repository.

## What this is

soriX-AAG (AI Android Agent), a Turkish voice assistant for Android phones. It must work without a computer,
without the internet and without paid services. It is developed on one rooted phone.
Structure, build steps and missing files: [docs/development.md](docs/development.md).

## Hard rules

- **Do not rename the application ID `com.nxg.openclawproot`.** Android would treat it as another app and
  the settings, notes, permissions and the Gemini key on the phone would be lost.
- Install with `adb install -r`. Never uninstall. `am force-stop` turns off the screen control permission.
- Root commands are fixed strings. Nothing that was heard or typed may become part of a shell command.
- Never log or commit what the user said, the Gemini key, voice recordings or signing keys.
- Raise the `+build` number in `pubspec.yaml` with every version that goes to the phone.
- Keep the copyright line of the original author in `LICENSE`.

## Style

- Plain ASCII hyphens and quotes only, no em or en dashes. `flutter test` checks the dashes.
- Comments say why, not what.
- Documents, code and comments are English. Spoken text is Turkish. Texts on the screens are Turkish in the code and
  need a translation in `lib/l10n.dart`, `flutter test` checks that.
- Commit messages: `fix:`, `feat:`, `docs:`, `chore:`.

## Before claiming that something works

`flutter analyze` with 0 errors, `flutter test`, and `./gradlew :app:testDebugUnitTest` in `flutter_app/android`.
Say separately what was tried on the phone.
