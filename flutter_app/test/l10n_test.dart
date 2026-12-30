import 'dart:io';
import 'package:flutter_test/flutter_test.dart';
import 'package:sorix_aag/l10n.dart';

void main() {
  tearDown(() => language = 'tr');

  /// Every text the screens pass to t(), joined the way Dart joins neighbouring strings.
  Set<String> used() {
    const one = r"'(?:[^'\\]|\\.)*'";
    final call = RegExp('\\bt\\(\\s*($one(?:\\s*$one)*)');
    return {
      for (final file in Directory('lib/screens').listSync().whereType<File>())
        for (final m in call.allMatches(file.readAsStringSync()))
          RegExp(one)
              .allMatches(m.group(1)!)
              .map((s) => s.group(0)!)
              .map((s) => s.substring(1, s.length - 1))
              .join()
              .replaceAll(r"\'", "'")
              .replaceAll(r'\n', '\n'),
    };
  }

  test('every text on the screens is translated into every language', () {
    final texts = used();
    expect(texts.length, greaterThan(80));
    for (final code in languages.keys.where((c) => c != 'tr')) {
      final table = translations[code]!;
      expect(texts.where((s) => !table.containsKey(s)), isEmpty, reason: code);
    }
  });

  test('Turkish is the default and an unknown text stays readable', () {
    expect(t('Ayarlar'), 'Ayarlar');
    language = 'en';
    expect(t('Ayarlar'), 'Settings');
    expect(t('çevrilmemiş'), 'çevrilmemiş');
  });
}
