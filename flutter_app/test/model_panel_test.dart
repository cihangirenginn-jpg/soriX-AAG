import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sorix_aag/services/assistant_service.dart';
import 'package:sorix_aag/widgets/model_panel.dart';

void main() {
  const methods = MethodChannel('com.nxg.openclawproot/assistant');
  final calls = <MethodCall>[];
  var metered = false;

  Future<void> pump(WidgetTester tester, Widget child) async {
    calls.clear();
    tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(methods,
        (call) async {
      calls.add(call);
      return call.method == 'modelMetered' ? metered : true;
    });
    await tester.pumpWidget(MaterialApp(
      home: Scaffold(body: SingleChildScrollView(child: child)),
    ));
  }

  const missing = ModelState(state: 'none');

  testWidgets('nothing is downloaded before the user agrees', (tester) async {
    metered = false;
    await pump(tester, const ModelCard(model: missing));
    await tester.tap(find.text('İndir'));
    await tester.pumpAndSettle();
    expect(find.textContaining('huggingface.co'), findsOneWidget);
    expect(find.textContaining('mobil veri'), findsNothing);
    expect(calls.map((c) => c.method), ['modelMetered']);
    await tester.tap(find.text('İndir').last);
    await tester.pumpAndSettle();
    expect(calls.last.method, 'modelLoad');
    expect(calls.last.arguments, {'mayCost': false});
  });

  testWidgets('mobile data is said and needs its own yes', (tester) async {
    metered = true;
    await pump(tester, const ModelCard(model: missing));
    await tester.tap(find.text('İndir'));
    await tester.pumpAndSettle();
    expect(find.textContaining('mobil veri'), findsOneWidget);
    await tester.tap(find.text('Yine de indir'));
    await tester.pumpAndSettle();
    expect(calls.last.arguments, {'mayCost': true});
  });

  testWidgets('the card goes away when it is not wanted', (tester) async {
    await pump(tester, const ModelCard(model: missing));
    await tester.tap(find.text('Şimdi değil'));
    expect(calls.single.method, 'modelHide');
    for (final gone in const [
      ModelState(),
      ModelState(state: 'unfit'),
      ModelState(state: 'none', hidden: true),
    ]) {
      await pump(tester, ModelCard(model: gone));
      expect(find.byType(FilledButton), findsNothing);
    }
  });

  testWidgets('shows how far it is and why it stopped', (tester) async {
    await pump(tester,
        const ModelTile(model: ModelState(state: 'loading', done: 120000000)));
    expect(find.text('120 / 507 MB indi'), findsOneWidget);
    await tester.tap(find.text('Duraklat'));
    expect(calls.single.method, 'modelStop');
    await pump(
        tester,
        const ModelTile(
            model: ModelState(state: 'paused', problem: 'metered', done: 1)));
    expect(find.textContaining('Wi-Fi gitti'), findsOneWidget);
    expect(find.text('Devam et'), findsOneWidget);
  });

  testWidgets('deleting asks first', (tester) async {
    await pump(tester, const ModelTile(model: ModelState()));
    await tester.tap(find.text('Sil'));
    await tester.pumpAndSettle();
    expect(calls, isEmpty);
    await tester.tap(find.text('Sil').last);
    await tester.pumpAndSettle();
    expect(calls.single.method, 'modelDelete');
  });
}
