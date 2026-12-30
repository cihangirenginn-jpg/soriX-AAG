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

  const AssistantState({
    this.voice = 'off',
    this.root = 'unknown',
    this.partial = '',
    this.syllables = '',
    this.armed = false,
    this.thinking = false,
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
  static Future<void> setLanguage(String code) =>
      _channel.invokeMethod('setLanguage', {'code': code});
  static Future<void> checkRoot() => _channel.invokeMethod('checkRoot');
  static Future<void> submit(String text) =>
      _channel.invokeMethod('submit', {'text': text});
  static Future<void> confirm(bool accept) =>
      _channel.invokeMethod('confirm', {'accept': accept});
}
