import 'package:flutter/services.dart';

class AssistantLogEntry {
  final String text;
  final String reply;
  final bool ok;

  /// How it sounded, in syllables. Empty when it was typed or clear at once.
  final String syllables;

  const AssistantLogEntry(this.text, this.reply, this.ok,
      [this.syllables = '']);
}

/// Something the assistant noticed about its user.
class NotebookEntry {
  final String id;
  final String text;
  final bool right;

  /// It may be done without asking, and whether the user wants that.
  final bool canAlone;
  final bool alone;

  NotebookEntry.fromMap(Map<dynamic, dynamic> map)
      : id = map['id'] as String,
        text = map['text'] as String,
        right = map['right'] as bool? ?? false,
        canAlone = map['canAlone'] as bool? ?? false,
        alone = map['alone'] as bool? ?? false;
}

/// How the last night went. [exam] is the number of questions, 0 when nothing was trained.
class NightReport {
  final DateTime? at;
  final Duration took;
  final int lessons, exam, before, after;
  final bool better;

  NightReport.fromMap(Map<dynamic, dynamic> map)
      : at = map['an'] == null
            ? null
            : DateTime.fromMillisecondsSinceEpoch((map['an'] as num).toInt()),
        took = Duration(milliseconds: (map['sure'] as num? ?? 0).toInt()),
        lessons = (map['sozler'] as num? ?? 0).toInt(),
        exam = (map['sinav'] as num? ?? 0).toInt(),
        before = (map['eski'] as num? ?? 0).toInt(),
        after = (map['simdi'] as num? ?? 0).toInt(),
        better = map['yeni'] as bool? ?? false;
}

class Notebook {
  final List<NotebookEntry> entries;
  final int events;
  final bool watching, mayWrite, canThink;
  final NightReport report;

  Notebook.fromMap(Map<dynamic, dynamic> map)
      : entries = [
          for (final e in map['entries'] as List? ?? const [])
            NotebookEntry.fromMap(e as Map),
        ],
        events = (map['events'] as num? ?? 0).toInt(),
        watching = map['watching'] as bool? ?? false,
        mayWrite = map['mayWrite'] as bool? ?? false,
        canThink = map['canThink'] as bool? ?? false,
        report = NightReport.fromMap(map['report'] as Map? ?? const {});
}

/// One kind of data. [level] is 0 for off, 1 for reading and 2 for writing too.
class AccessRow {
  final String id;
  final int level, most;
  final bool granted;

  AccessRow.fromMap(Map<dynamic, dynamic> map)
      : id = map['id'] as String,
        level = map['level'] as int,
        most = map['most'] as int,
        granted = map['granted'] as bool;
}

/// The language model on the phone, or on its way there.
class ModelState {
  /// none, loading, checking, paused, ready, or unfit when this phone cannot run it.
  final String state;

  /// Why it stopped: space, metered, connection, refused, broken, or empty.
  final String problem;
  final int done, size;

  /// The user does not want to see the offer on the home screen.
  final bool hidden;

  const ModelState({
    this.state = 'ready',
    this.problem = '',
    this.done = 0,
    this.size = 507154688,
    this.hidden = false,
  });

  bool get ready => state == 'ready';
  bool get busy => state == 'loading' || state == 'checking';
  double get share => size == 0 ? 0 : done / size;

  factory ModelState.fromMap(Map<dynamic, dynamic>? map) => map == null
      ? const ModelState()
      : ModelState(
          state: map['state'] as String? ?? 'ready',
          problem: map['problem'] as String? ?? '',
          done: (map['done'] as num? ?? 0).toInt(),
          size: (map['size'] as num? ?? 507154688).toInt(),
          hidden: map['hidden'] as bool? ?? false,
        );
}

/// Snapshot of the native assistant. The logic lives in Kotlin so that it keeps
/// working when the Flutter UI is gone; this side only displays it.
class AssistantState {
  final String voice;
  final String root;
  final String partial;

  /// What is being heard, in syllables: "fe·ne·ri  aç".
  final String syllables;
  final bool armed;

  /// The language model is working out what was meant.
  final bool thinking;

  /// The night school is at work.
  final bool night;

  /// The user came from the question of the morning and wants to see the notebook.
  final bool notebook;
  final String pending;

  /// Gemini conversation: off, connecting, live or working.
  final String chat;
  final bool speaking;
  final bool hasKey;

  /// Whether the assistant may read and use other apps.
  final bool screen;

  /// Whether this phone can take a picture of one app, and whether the user allows it.
  final bool canLook;
  final bool look;

  /// What the user asked the assistant to remember.
  final List<String> notes;

  /// Sentences the user taught it, and what each one does.
  final List<(String, String)> lessons;

  /// Nothing leaves the phone: no Gemini, even when there is a key.
  final bool localOnly;

  /// Whether answers are also spoken.
  final bool spoken;
  final List<AssistantLogEntry> log;

  /// Of the screens and notifications. The assistant itself listens and answers in Turkish.
  final String language;
  final ModelState model;

  const AssistantState({
    this.voice = 'off',
    this.root = 'unknown',
    this.partial = '',
    this.syllables = '',
    this.armed = false,
    this.thinking = false,
    this.night = false,
    this.notebook = false,
    this.pending = '',
    this.chat = 'off',
    this.speaking = false,
    this.hasKey = false,
    this.screen = false,
    this.canLook = false,
    this.look = false,
    this.notes = const [],
    this.lessons = const [],
    this.localOnly = false,
    this.spoken = false,
    this.log = const [],
    this.language = 'tr',
    this.model = const ModelState(),
  });

  bool get isListening => voice == 'on';
  bool get canChat => hasKey && !localOnly;
  bool get isChatting => chat != 'off';
  bool get isActive => voice == 'on' || voice == 'loading';

  factory AssistantState.fromMap(Map<dynamic, dynamic> map) => AssistantState(
        voice: map['voice'] as String? ?? 'off',
        root: map['root'] as String? ?? 'unknown',
        partial: map['partial'] as String? ?? '',
        syllables: map['syllables'] as String? ?? '',
        armed: map['armed'] as bool? ?? false,
        thinking: map['thinking'] as bool? ?? false,
        night: map['night'] as bool? ?? false,
        notebook: map['notebook'] as bool? ?? false,
        pending: map['pending'] as String? ?? '',
        chat: map['chat'] as String? ?? 'off',
        speaking: map['speaking'] as bool? ?? false,
        hasKey: map['hasKey'] as bool? ?? false,
        screen: map['screen'] as bool? ?? false,
        canLook: map['canLook'] as bool? ?? false,
        look: map['look'] as bool? ?? false,
        notes: [for (final n in map['notes'] as List? ?? const []) n as String],
        lessons: [
          for (final e in map['lessons'] as List? ?? const [])
            ((e as Map)['said'] as String? ?? '', e['means'] as String? ?? ''),
        ],
        localOnly: map['localOnly'] as bool? ?? false,
        spoken: map['spoken'] as bool? ?? false,
        language: map['language'] as String? ?? 'tr',
        model: ModelState.fromMap(map['model'] as Map?),
        log: [
          for (final e in map['log'] as List? ?? const [])
            AssistantLogEntry(
              (e as Map)['text'] as String? ?? '',
              e['reply'] as String? ?? '',
              e['ok'] as bool? ?? false,
              e['syllables'] as String? ?? '',
            ),
        ],
      );
}

class AssistantService {
  static const _channel = MethodChannel('com.nxg.openclawproot/assistant');
  static const _events = EventChannel('com.nxg.openclawproot/assistant_state');

  static Stream<AssistantState> get states => _events
      .receiveBroadcastStream()
      .map((e) => AssistantState.fromMap(e as Map));

  static Future<void> start() => _channel.invokeMethod('start');
  static Future<void> stop() => _channel.invokeMethod('stop');
  static Future<void> arm() => _channel.invokeMethod('arm');
  static Future<void> endChat() => _channel.invokeMethod('endChat');

  /// Stored encrypted on the phone. An empty value deletes it.
  static Future<void> setGeminiKey(String key) =>
      _channel.invokeMethod('setGeminiKey', {'key': key});

  /// False when the user still has to enable it on the system settings page.
  static Future<bool> setScreenControl(bool enabled) async =>
      await _channel
          .invokeMethod<bool>('setScreenControl', {'enabled': enabled}) ??
      false;

  /// Pictures of the screen go to Google only after this separate permission.
  static Future<void> setLook(bool enabled) =>
      _channel.invokeMethod('setLook', {'enabled': enabled});

  static Future<void> setLocalOnly(bool enabled) =>
      _channel.invokeMethod('setLocalOnly', {'enabled': enabled});

  static Future<void> setSpeaker(bool enabled) =>
      _channel.invokeMethod('setSpeaker', {'enabled': enabled});

  /// Deletes note number [no], counted from 1. False when the list has changed meanwhile.
  static Future<bool> forget(int no, String note) async =>
      await _channel.invokeMethod<bool>('forget', {'no': no, 'note': note}) ??
      false;

  /// Forgets a learned sentence. False when it was already gone.
  static Future<bool> unlearn(String said) async =>
      await _channel.invokeMethod<bool>('unlearn', {'said': said}) ?? false;

  static Future<Notebook> _notebook(String method, [Object? arguments]) async =>
      Notebook.fromMap(await _channel.invokeMethod<Map<dynamic, dynamic>>(
              method, arguments) ??
          const {});
  static Future<Notebook> notebook() => _notebook('notebook');
  static Future<Notebook> answerEntry(String id, {required bool right}) =>
      _notebook('answerEntry', {'id': id, 'right': right});
  static Future<Notebook> aloneEntry(String id, {required bool on}) =>
      _notebook('aloneEntry', {'id': id, 'on': on});
  static Future<Notebook> clearNotebook() => _notebook('clearNotebook');
  static Future<void> notebookShown() => _channel.invokeMethod('notebookShown');
  static Future<void> thinkNow() => _channel.invokeMethod('thinkNow');

  static Future<List<AccessRow>> _rows(String method,
          [Object? arguments]) async =>
      [
        for (final e
            in await _channel.invokeMethod<List<dynamic>>(method, arguments) ??
                const [])
          AccessRow.fromMap(e as Map),
      ];
  static Future<List<AccessRow>> access() => _rows('access');
  static Future<List<AccessRow>> setAccess(String id, int level) =>
      _rows('setAccess', {'id': id, 'level': level});

  /// Opens the page where Android asks for access to the usage of apps.
  static Future<void> usagePage() => _channel.invokeMethod('usagePage');

  static Future<void> setLanguage(String code) =>
      _channel.invokeMethod('setLanguage', {'code': code});

  /// Whether the connection costs money, as far as Android knows.
  static Future<bool> modelMetered() async =>
      await _channel.invokeMethod<bool>('modelMetered') ?? false;
  static Future<void> loadModel({required bool mayCost}) =>
      _channel.invokeMethod('modelLoad', {'mayCost': mayCost});
  static Future<void> stopModel() => _channel.invokeMethod('modelStop');
  static Future<void> deleteModel() => _channel.invokeMethod('modelDelete');
  static Future<void> hideModel() => _channel.invokeMethod('modelHide');

  static Future<void> checkRoot() => _channel.invokeMethod('checkRoot');
  static Future<void> submit(String text) =>
      _channel.invokeMethod('submit', {'text': text});
  static Future<void> confirm(bool accept) =>
      _channel.invokeMethod('confirm', {'accept': accept});
}
