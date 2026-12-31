import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sorix_aag/screens/access_screen.dart';
import 'package:sorix_aag/screens/notebook_screen.dart';
import 'package:sorix_aag/services/assistant_service.dart';

void main() {
  const methods = MethodChannel('com.nxg.openclawproot/assistant');
  final calls = <MethodCall>[];
  final state = ValueNotifier(const AssistantState());

  Future<void> pump(WidgetTester tester, Widget screen, Object answer) async {
    calls.clear();
    tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(methods,
        (call) async {
      calls.add(call);
      return answer;
    });
    tester.view.physicalSize = const Size(1080, 4200);
    tester.view.devicePixelRatio = 3;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(MaterialApp(home: screen));
    await tester.pumpAndSettle();
  }

  Map<String, Object> entry({bool right = false, bool alone = false}) => {
        'id': 'parlak-',
        'text': 'Her gün 23.30 gibi parlaklığı kısıyorsun.',
        'right': right,
        'alone': alone,
        'canAlone': true,
      };

  testWidgets('an empty notebook asks for permission first', (tester) async {
    await pump(tester, NotebookScreen(state: state), <String, Object>{});
    expect(find.text('Seni tanımam için izin gerekiyor'), findsOneWidget);
    expect(find.textContaining('Henüz gece çalışmadım'), findsOneWidget);
  });

  testWidgets('a guess is approved or denied', (tester) async {
    await pump(tester, NotebookScreen(state: state), {
      'entries': [entry()],
      'watching': true,
      'mayWrite': true,
    });
    expect(find.text('Bunu kendin yap'), findsNothing);
    await tester.tap(find.text('Yanlış'));
    await tester.pumpAndSettle();
    expect(calls.last.arguments, {'id': 'parlak-', 'right': false});
  });

  testWidgets('only an approved habit can be done alone', (tester) async {
    await pump(tester, NotebookScreen(state: state), {
      'entries': [entry(right: true)],
      'watching': true,
      'mayWrite': true,
    });
    await tester.tap(find.byType(Switch));
    await tester.pumpAndSettle();
    expect(calls.last.method, 'aloneEntry');
    expect(calls.last.arguments, {'id': 'parlak-', 'on': true});
  });

  testWidgets('shows what the night brought', (tester) async {
    await pump(tester, NotebookScreen(state: state), {
      'report': {
        'an': DateTime(2026, 12, 31, 3, 5).millisecondsSinceEpoch,
        'sure': 192000,
        'sozler': 4,
        'sinav': 255,
        'eski': 227,
        'simdi': 228,
        'yeni': true,
      },
    });
    expect(find.text('Son düşünme: 31.12 03.05, 3 dk 12 sn'), findsOneWidget);
    expect(find.text('Sınav: 227/255, şimdi 228/255'), findsOneWidget);
  });

  testWidgets('writing is only offered where it makes sense', (tester) async {
    await pump(tester, const AccessScreen(), [
      {'id': 'sarj', 'level': 0, 'most': 1, 'granted': true},
      {'id': 'ayar', 'level': 0, 'most': 2, 'granted': true},
    ]);
    expect(find.text('Kapalı'), findsNWidgets(2));
    expect(find.text('Oku ve yaz'), findsOneWidget);
    await tester.tap(find.text('Oku ve yaz'));
    await tester.pumpAndSettle();
    expect(calls.last.arguments, {'id': 'ayar', 'level': 2});
  });

  testWidgets('a missing Android permission is shown', (tester) async {
    await pump(tester, const AccessScreen(), [
      {'id': 'uygulama', 'level': 1, 'most': 1, 'granted': false},
    ]);
    expect(find.textContaining('Android izni eksik'), findsOneWidget);
  });
}
