// Draws the pictures in docs/design from the real screens, without a phone:
//   flutter test tool/screenshots.dart --update-goldens
// Needs the fonts that ship with the Flutter SDK (FLUTTER_ROOT is set by flutter test).
import 'dart:io';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sorix_aag/screens/assistant_screen.dart';
import 'package:sorix_aag/theme.dart';

void main() {
  const log = [
    {'text': 'karanlık temayı aç', 'reply': 'Karanlık tema açıldı', 'ok': true},
    {'text': 'pil kaç', 'reply': 'Pil yüzde 80', 'ok': true},
    {'text': 'feneri aç', 'reply': 'Fener açıldı', 'ok': true},
  ];
  final shots = <(String, Brightness, Map<String, Object>, bool)>[
    ('home-light', Brightness.light, {'voice': 'on', 'log': log}, false),
    (
      'home-dark',
      Brightness.dark,
      {
        'voice': 'on',
        'armed': true,
        'partial': 'sesi kıs',
        'syllables': 'se·si  kıs',
        'log': log
      },
      false
    ),
    ('off', Brightness.dark, {'voice': 'off'}, false),
    (
      'settings',
      Brightness.light,
      {
        'voice': 'on',
        'spoken': true,
        'screen': true,
        'root': 'granted',
        'localOnly': true
      },
      true
    ),
  ];

  setUpAll(() async {
    final fonts =
        '${Platform.environment['FLUTTER_ROOT']}/bin/cache/artifacts/material_fonts';
    Future<ByteData> read(String name) async =>
        ByteData.sublistView(await File('$fonts/$name').readAsBytes());
    final roboto = FontLoader('Roboto');
    for (final kind in ['regular', 'medium', 'bold']) {
      roboto.addFont(read('roboto-$kind.ttf'));
    }
    await roboto.load();
    await (FontLoader('MaterialIcons')
          ..addFont(read('materialicons-regular.otf')))
        .load();
  });

  for (final (name, brightness, state, settings) in shots) {
    testWidgets(name, (tester) async {
      debugDisableShadows = false;
      tester.view.physicalSize = const Size(786, 1704);
      tester.view.devicePixelRatio = 2;
      addTearDown(tester.view.reset);
      final messenger = tester.binding.defaultBinaryMessenger;
      messenger.setMockStreamHandler(
        const EventChannel('com.nxg.openclawproot/assistant_state'),
        MockStreamHandler.inline(
            onListen: (_, sink) => sink.success({...state, 'language': 'en'})),
      );
      await tester.pumpWidget(MaterialApp(
        debugShowCheckedModeBanner: false,
        theme: sorixTheme(brightness),
        home: const AssistantScreen(),
      ));
      await tester.pumpAndSettle();
      if (settings) {
        await tester.tap(find.byTooltip('Settings'));
        await tester.pumpAndSettle();
      }
      await expectLater(find.byType(MaterialApp),
          matchesGoldenFile('../../docs/design/$name.png'));
      debugDisableShadows = true;
    });
  }
}
