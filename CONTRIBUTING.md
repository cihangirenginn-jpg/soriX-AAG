# Contributing

Bug reports, ideas, translations and code are welcome. You can write in English or Turkish.

## Report a problem

Open an [issue](../../issues/new/choose). The most useful reports say which phone and Android version you use, whether it is
rooted, what you said and what happened instead. Leave out private information, and do not attach your voice unless
you want it to be public.

## Add a language for the screens

1. Add the language and a table to `flutter_app/lib/l10n.dart`. The Turkish text is the key.
2. Add its code to `Language.kt`, and the notification texts next to it.
3. Run `flutter test`. It lists every text that is still missing.

Commands in another language are a bigger job. They need speech models, a command catalog and new lessons for that
language. Please open an issue first.

## Add or fix a Turkish command

Edit `flutter_app/android/app/src/main/resources/anlama/komutlar.txt`, then follow
[Adding commands](docs/development.md#adding-commands). Write the test sentences before you change anything, so
the test stays honest.

## Before you send a pull request

- Run the checks in [Check and build](docs/development.md#check-and-build).
- Root commands must be fixed strings. Nothing that was heard or typed may become part of a shell command.
- Never commit recordings, keys or what somebody said to the assistant.
