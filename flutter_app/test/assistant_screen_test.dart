import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sorix_aag/l10n.dart';
import 'package:sorix_aag/screens/assistant_screen.dart';

void main() {
  const methods = MethodChannel('com.nxg.openclawproot/assistant');
  const events = EventChannel('com.nxg.openclawproot/assistant_state');
  final calls = <MethodCall>[];

  Future<void> pump(WidgetTester tester, Map<String, Object> state) async {
    calls.clear();
    final messenger = tester.binding.defaultBinaryMessenger;
    messenger.setMockMethodCallHandler(methods, (call) async {
      calls.add(call);
      return true;
    });
    messenger.setMockStreamHandler(
      events,
      MockStreamHandler.inline(onListen: (_, sink) => sink.success(state)),
    );
    await tester.pumpWidget(const MaterialApp(home: AssistantScreen()));
    await tester.pumpAndSettle();
  }

  Future<void> openSettings(WidgetTester tester) async {
    // Tall enough to show every row of the list at once.
    tester.view.physicalSize = const Size(1200, 4200);
    addTearDown(tester.view.reset);
    await tester.pumpAndSettle();
    await tester.tap(find.byTooltip('Ayarlar'));
    await tester.pumpAndSettle();
  }

  testWidgets('typed command is sent to the native side', (tester) async {
    await pump(tester, {'voice': 'off'});
    await tester.enterText(find.byType(TextField), ' pil kaç ');
    await tester.tap(find.byIcon(Icons.arrow_upward));
    await tester.pump();
    expect(calls.single.method, 'submit');
    expect(calls.single.arguments, {'text': 'pil kaç'});
  });

  testWidgets('dangerous command waits for an explicit tap', (tester) async {
    await pump(tester, {'voice': 'on', 'pending': 'telefonu kapat'});
    expect(calls, isEmpty);
    await tester.tap(find.text('Vazgeç'));
    expect(calls.single.arguments, {'accept': false});
  });

  testWidgets('shows results and root state', (tester) async {
    await pump(tester, {
      'voice': 'on',
      'root': 'granted',
      'log': [
        {'text': 'feneri aç', 'reply': 'Fener açıldı', 'ok': true},
      ],
    });
    expect(find.text('Fener açıldı'), findsOneWidget);
    expect(find.text('"Asistan" de'), findsOneWidget);
    await openSettings(tester);
    expect(find.text('Root açık'), findsOneWidget);
  });

  testWidgets('shows what it hears in syllables', (tester) async {
    await pump(tester, {
      'voice': 'on',
      'partial': 'feneri aç',
      'syllables': 'fe·ne·ri  aç',
      'log': [
        {
          'text': 'galeriyi aç',
          'reply': 'Galeri açıldı',
          'ok': true,
          'syllables': 'ga·le·ri·yi·aç'
        },
      ],
    });
    expect(find.text('fe·ne·ri  aç'), findsOneWidget);
    expect(find.text('Duyduğum: ga·le·ri·yi·aç'), findsOneWidget);
  });

  testWidgets('Gemini key is hidden while typing and sent once',
      (tester) async {
    await pump(tester, {'voice': 'off'});
    await openSettings(tester);
    await tester.scrollUntilVisible(find.text('Gemini anahtarı'), 200);
    await tester.tap(find.text('Gemini anahtarı'));
    await tester.pumpAndSettle();
    final field = find.descendant(
      of: find.byType(AlertDialog),
      matching: find.byType(TextField),
    );
    expect(tester.widget<TextField>(field).obscureText, isTrue);
    await tester.enterText(field, ' test-key ');
    await tester.tap(find.text('Kaydet'));
    await tester.pumpAndSettle();
    expect(calls.single.method, 'setGeminiKey');
    expect(calls.single.arguments, {'key': 'test-key'});
  });

  testWidgets('a running conversation can be ended', (tester) async {
    await pump(tester, {'voice': 'on', 'chat': 'live', 'hasKey': true});
    expect(find.text('Gemini dinliyor'), findsOneWidget);
    await tester.tap(find.text('Sohbeti bitir'));
    expect(calls.single.method, 'endChat');
  });

  testWidgets('screen control is only enabled after the explanation',
      (tester) async {
    await pump(tester, {'voice': 'off'});
    await openSettings(tester);
    await tester.tap(find.text('Ekran kontrolü'));
    await tester.pumpAndSettle();
    expect(calls, isEmpty);
    await tester.tap(find.widgetWithText(FilledButton, 'Aç'));
    await tester.pumpAndSettle();
    expect(calls.single.method, 'setScreenControl');
    expect(calls.single.arguments, {'enabled': true});
  });

  testWidgets('shows that it is working instead of listening', (tester) async {
    await pump(tester, {'voice': 'on', 'chat': 'working'});
    expect(find.text('İşlem yapıyor'), findsOneWidget);
    expect(find.text('Sohbeti bitir'), findsOneWidget);
  });

  testWidgets('a note can be read and deleted', (tester) async {
    await pump(tester, {
      'voice': 'off',
      'notes': ['Çayı şekersiz içer', 'Ankara\'da yaşıyor'],
    });
    await openSettings(tester);
    await tester.scrollUntilVisible(find.text('Hafıza'), 200);
    await tester.tap(find.text('Hafıza'));
    await tester.pumpAndSettle();
    expect(find.text('Çayı şekersiz içer'), findsOneWidget);
    await tester.tap(find.byTooltip('Sil').last);
    await tester.pumpAndSettle();
    expect(calls.single.method, 'forget');
    expect(calls.single.arguments, {'no': 2, 'note': 'Ankara\'da yaşıyor'});
  });

  testWidgets('a learned sentence can be read and forgotten', (tester) async {
    await pump(tester, {
      'voice': 'off',
      'lessons': [
        {'said': 'yolumu göremiyorum', 'means': 'feneri aç'},
      ],
    });
    await openSettings(tester);
    await tester.scrollUntilVisible(find.text('Öğrendiği sözler'), 200);
    await tester.tap(find.text('Öğrendiği sözler'));
    await tester.pumpAndSettle();
    expect(find.text('feneri aç'), findsOneWidget);
    await tester.tap(find.byTooltip('Unut'));
    await tester.pumpAndSettle();
    expect(calls.single.method, 'unlearn');
    expect(calls.single.arguments, {'said': 'yolumu göremiyorum'});
    expect(find.text('feneri aç'), findsNothing);
  });

  testWidgets('pictures need their own switch', (tester) async {
    await pump(tester, {'voice': 'off', 'screen': true, 'canLook': true});
    await openSettings(tester);
    await tester.tap(find.text('Ekran kontrolü'));
    await tester.pumpAndSettle();
    final picture = find.descendant(
        of: find.byType(AlertDialog), matching: find.byType(SwitchListTile));
    expect(tester.widget<SwitchListTile>(picture).value, isFalse);
    await tester.ensureVisible(picture);
    await tester.tap(picture);
    await tester.pumpAndSettle();
    expect(calls.single.method, 'setLook');
    expect(calls.single.arguments, {'enabled': true});
  });

  testWidgets('settings follow the state and switch it', (tester) async {
    await pump(tester, {'voice': 'on', 'spoken': true});
    await openSettings(tester);
    final speech = find.widgetWithText(SwitchListTile, 'Sesli cevap');
    expect(tester.widget<SwitchListTile>(speech).value, isTrue);
    await tester.tap(speech);
    await tester
        .tap(find.widgetWithText(SwitchListTile, 'Yalnız telefonda çalış'));
    expect(calls.map((c) => (c.method, (c.arguments as Map)['enabled'])),
        [('setSpeaker', false), ('setLocalOnly', true)]);
  });

  testWidgets('screens follow the chosen language', (tester) async {
    addTearDown(() => language = 'tr');
    await pump(tester, {'voice': 'on', 'language': 'en'});
    expect(find.text('Say "Asistan"'), findsOneWidget);
    expect(find.text('Feneri aç (flashlight on)'), findsOneWidget);
    await tester.tap(find.byTooltip('Settings'));
    await tester.pumpAndSettle();
    expect(find.text('Spoken answers'), findsOneWidget);
    await tester.tap(find.text('English'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Türkçe').last);
    await tester.pumpAndSettle();
    expect(calls.single.method, 'setLanguage');
    expect(calls.single.arguments, {'code': 'tr'});
  });

  testWidgets('nothing of the old gateway is left on the screens',
      (tester) async {
    await pump(tester, {'voice': 'off'});
    expect(find.textContaining('OpenClaw'), findsNothing);
    await openSettings(tester);
    expect(find.textContaining('OpenClaw'), findsNothing);
  });

  testWidgets('answers stay visible on a small phone with large text',
      (tester) async {
    tester.view.physicalSize = const Size(320, 640);
    tester.view.devicePixelRatio = 1;
    tester.platformDispatcher.textScaleFactorTestValue = 1.3;
    addTearDown(tester.view.reset);
    addTearDown(tester.platformDispatcher.clearTextScaleFactorTestValue);
    await pump(tester, {
      'voice': 'on',
      'log': [
        {'text': 'pil kaç', 'reply': 'Pil yüzde 80', 'ok': true}
      ]
    });
    expect(find.text('Pil yüzde 80').hitTestable(), findsOneWidget);
  });
}
