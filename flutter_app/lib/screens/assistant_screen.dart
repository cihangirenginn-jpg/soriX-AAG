import 'dart:async';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:permission_handler/permission_handler.dart';
import '../l10n.dart';
import '../services/assistant_service.dart';
import '../theme.dart';
import '../widgets/model_panel.dart';
import '../widgets/voice_mark.dart';
import 'notebook_screen.dart';
import 'settings_screen.dart';

/// Home screen: talk or type a Turkish command and see what the phone did.
class AssistantScreen extends StatefulWidget {
  const AssistantScreen({super.key});

  @override
  State<AssistantScreen> createState() => _AssistantScreenState();
}

class _AssistantScreenState extends State<AssistantScreen> {
  static const _examples = [
    'Feneri aç',
    'Feneri kapat',
    'Sesi yüzde elli yap',
    'Pil kaç',
    'Kamera aç',
    'Wifi kapat',
    'Ekran görüntüsü al',
    'Numaraları göster',
    'Beş dakika sayaç kur',
  ];

  final _input = TextEditingController();
  StreamSubscription<AssistantState>? _subscription;

  /// Shared with the settings page. A second listener on the channel would silence this one.
  final _live = ValueNotifier(const AssistantState());
  AssistantState get _state => _live.value;

  @override
  void initState() {
    super.initState();
    _subscription = AssistantService.states.listen((s) {
      if (!mounted) return;
      language = s.language;
      setState(() => _live.value = s);
      if (s.notebook) {
        AssistantService.notebookShown();
        if (!_notebookOpen) _openNotebook();
      }
    });
  }

  @override
  void dispose() {
    _subscription?.cancel();
    _input.dispose();
    _live.dispose();
    super.dispose();
  }

  bool _notebookOpen = false;

  Future<void> _openNotebook() async {
    _notebookOpen = true;
    await Navigator.of(context).push(
      MaterialPageRoute<void>(builder: (_) => NotebookScreen(state: _live)),
    );
    _notebookOpen = false;
  }

  void _message(String text) =>
      ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(text)));

  Future<void> _toggleListening() async {
    if (_state.isActive) {
      await AssistantService.stop();
      return;
    }
    final mic = await Permission.microphone.request();
    if (!mounted) return;
    if (!mic.isGranted) {
      _message(t('Dinleyebilmem için mikrofon izni gerekiyor.'));
      if (mic.isPermanentlyDenied) await openAppSettings();
      return;
    }
    // Optional: without it listening still works, only the notification is hidden.
    await Permission.notification.request();
    try {
      await AssistantService.start();
      // Android asks the user. Without it the phone may pause listening while it sleeps.
      if (!await Permission.ignoreBatteryOptimizations.isGranted) {
        await Permission.ignoreBatteryOptimizations.request();
      }
    } catch (e) {
      if (!mounted) return;
      _message('${t('Dinleme başlatılamadı')}: $e');
    }
  }

  void _send(String text) {
    if (text.trim().isEmpty) return;
    AssistantService.submit(text.trim());
    _input.clear();
    FocusScope.of(context).unfocus();
  }

  (String, String) get _status => switch (_state.voice) {
        _ when _state.chat == 'connecting' => (
            t('Gemini bağlanıyor...'),
            t('Konuşmaya devam edebilirsin')
          ),
        _ when _state.chat == 'working' => (
            t('İşlem yapıyor'),
            t('Bitince sonucu söyleyecek')
          ),
        _ when _state.speaking => (
            t('Gemini konuşuyor'),
            t('Bitince sıra sende')
          ),
        _ when _state.chat == 'live' && _state.isActive => (
            t('Gemini dinliyor'),
            t('Konuş, susarsan kendiliğinden kapanır')
          ),
        _ when _state.chat == 'live' => (
            t('Gemini bağlı'),
            t('Yazarak devam et')
          ),
        'loading' => (
            t('Hazırlanıyor...'),
            t('İlk açılışta birkaç saniye sürebilir')
          ),
        'error' => (t('Mikrofon açılamadı'), t('Tekrar denemek için dokun')),
        _ when _state.thinking => (
            t('Düşünüyorum'),
            t('Ne istediğini bulmaya çalışıyorum')
          ),
        'on' when _state.armed => (t('Seni dinliyorum'), t('Komutunu söyle')),
        'on' => (
            t('"Asistan" de'),
            _state.canChat
                ? t('Komut ver ya da soru sor')
                : t('Örnek: "Asistan, feneri aç"')
          ),
        _ => (t('Dinleme kapalı'), t('Başlatmak için dokun')),
      };

  @override
  Widget build(BuildContext context) {
    // On a short screen or above the keyboard the answers need the space more than the button.
    final small = MediaQuery.sizeOf(context).height -
            MediaQuery.viewInsetsOf(context).bottom <
        MediaQuery.textScalerOf(context).scale(660);
    return Scaffold(
      body: Column(
        children: [
          _Stage(
            state: _state,
            status: _status,
            small: small,
            onMic: _toggleListening,
            onSettings: () => Navigator.of(context).push(
              MaterialPageRoute(builder: (_) => SettingsScreen(state: _live)),
            ),
          ),
          if (_state.pending.isNotEmpty) _ConfirmCard(text: _state.pending),
          if (!small) ModelCard(model: _state.model),
          Expanded(child: _Log(state: _state)),
          SizedBox(
            height: 48,
            child: ListView.separated(
              scrollDirection: Axis.horizontal,
              padding: const EdgeInsets.symmetric(horizontal: 16),
              itemCount: _examples.length,
              separatorBuilder: (_, __) => const SizedBox(width: 8),
              itemBuilder: (_, i) => OutlinedButton(
                onPressed: () => _send(_examples[i]),
                // Commands are Turkish in every language, so say what they do.
                child: Text(language == 'tr'
                    ? _examples[i]
                    : '${_examples[i]} (${t(_examples[i])})'),
              ),
            ),
          ),
          SafeArea(
            top: false,
            child: Padding(
              padding: const EdgeInsets.fromLTRB(16, 12, 16, 12),
              child: TextField(
                controller: _input,
                textInputAction: TextInputAction.send,
                onSubmitted: _send,
                decoration: InputDecoration(
                  hintText: _state.canChat
                      ? t('Komut ya da soru yaz')
                      : t('Komut yaz'),
                  suffixIcon: IconButton(
                    tooltip: t('Gönder'),
                    icon: const Icon(Icons.arrow_upward),
                    onPressed: () => _send(_input.text),
                  ),
                ),
              ),
            ),
          ),
        ],
      ),
    );
  }
}

/// The green field at the top. The mark is the microphone button.
class _Stage extends StatelessWidget {
  final AssistantState state;
  final (String, String) status;
  final bool small;
  final VoidCallback onMic;
  final VoidCallback onSettings;

  const _Stage({
    required this.state,
    required this.status,
    required this.small,
    required this.onMic,
    required this.onSettings,
  });

  @override
  Widget build(BuildContext context) {
    final colors = SorixColors.of(context);
    final text = Theme.of(context).textTheme;
    final (title, hint) = status;
    final button = TextButton.styleFrom(
      foregroundColor: colors.live,
      minimumSize: const Size(0, 48),
    );
    // The stage is dark in both themes, so the clock and battery have to be light.
    return AnnotatedRegion<SystemUiOverlayStyle>(
      value: SystemUiOverlayStyle.light.copyWith(
        statusBarColor: Colors.transparent,
        systemNavigationBarColor: Theme.of(context).colorScheme.surface,
        systemNavigationBarIconBrightness:
            Theme.of(context).brightness == Brightness.dark
                ? Brightness.light
                : Brightness.dark,
      ),
      child: Material(
        color: colors.stage,
        borderRadius: const BorderRadius.vertical(bottom: Radius.circular(36)),
        child: SafeArea(
          bottom: false,
          child: Padding(
            padding: EdgeInsets.fromLTRB(20, 4, 8, small ? 12 : 20),
            child: Column(
              children: [
                Row(
                  children: [
                    if (small)
                      Padding(
                        padding: const EdgeInsets.only(right: 12),
                        child: _MicButton(state: state, size: 52, onTap: onMic),
                      ),
                    Expanded(
                      child: Text(
                        'soriX-AAG',
                        style: text.titleLarge?.copyWith(
                          color: colors.onStage,
                          fontWeight: FontWeight.w700,
                        ),
                      ),
                    ),
                    IconButton(
                      tooltip: t('Ayarlar'),
                      color: colors.onStage,
                      icon: const Icon(Icons.tune),
                      onPressed: onSettings,
                    ),
                  ],
                ),
                if (!small)
                  Padding(
                    padding: const EdgeInsets.only(right: 12, top: 4),
                    child: _MicButton(state: state, size: 172, onTap: onMic),
                  ),
                Padding(
                  padding: EdgeInsets.only(right: 12, top: small ? 0 : 18),
                  child: Column(
                    children: [
                      Text(
                        title,
                        textAlign: TextAlign.center,
                        style: text.headlineSmall?.copyWith(
                          color: colors.onStage,
                          fontWeight: FontWeight.w600,
                        ),
                      ),
                      const SizedBox(height: 4),
                      if (state.syllables.isEmpty)
                        Text(
                          hint,
                          textAlign: TextAlign.center,
                          maxLines: 2,
                          overflow: TextOverflow.ellipsis,
                          style: text.bodyLarge
                              ?.copyWith(color: colors.onStageMuted),
                        )
                      else
                        // The way it sounded, so a wrong word can be traced to a syllable.
                        Text(
                          state.syllables,
                          textAlign: TextAlign.center,
                          maxLines: 2,
                          overflow: TextOverflow.ellipsis,
                          semanticsLabel: state.syllables.replaceAll('·', ''),
                          style: text.titleMedium?.copyWith(color: colors.live),
                        ),
                      if (state.isChatting)
                        TextButton(
                          style: button,
                          onPressed: AssistantService.endChat,
                          child: Text(t('Sohbeti bitir')),
                        )
                      else if (state.isListening && !state.armed)
                        TextButton(
                          style: button,
                          onPressed: AssistantService.arm,
                          child: Text(t('"Asistan" demeden konuş')),
                        ),
                    ],
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

class _MicButton extends StatelessWidget {
  final AssistantState state;
  final double size;
  final VoidCallback onTap;

  const _MicButton(
      {required this.state, required this.size, required this.onTap});

  @override
  Widget build(BuildContext context) {
    final colors = SorixColors.of(context);
    final awake = state.armed || state.isChatting;
    return Semantics(
      button: true,
      label: state.isActive ? t('Dinlemeyi durdur') : t('Dinlemeyi başlat'),
      child: Material(
        color: awake
            ? colors.live
            : colors.onStage.withAlpha(state.isListening ? 30 : 14),
        shape: const CircleBorder(),
        child: InkWell(
          customBorder: const CircleBorder(),
          onTap: onTap,
          child: SizedBox.square(
            dimension: size,
            child: Center(
              child: state.voice == 'loading'
                  ? CircularProgressIndicator(color: colors.live)
                  : VoiceMark(
                      size: size * 0.54,
                      open: state.isListening || awake ? 1 : 0,
                      color: awake
                          ? colors.stage
                          : state.isListening
                              ? colors.onStage
                              : colors.onStageMuted,
                      centre: awake ? colors.stage : colors.live,
                    ),
            ),
          ),
        ),
      ),
    );
  }
}

/// What was understood and what the phone did, newest first.
class _Log extends StatelessWidget {
  final AssistantState state;

  const _Log({required this.state});

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colors = SorixColors.of(context);
    final muted = theme.textTheme.bodyMedium
        ?.copyWith(color: theme.colorScheme.onSurfaceVariant);
    if (state.log.isEmpty) {
      return Center(
        child: SingleChildScrollView(
          padding: const EdgeInsets.all(24),
          child: Text(
            state.canChat
                ? t('Komutlar telefonda çözülür.\nSorularında sesin, sohbet bitene kadar Google\'a gider.')
                : t('Yaptıklarım burada görünecek.\nSes telefonun içinde çözülür, internete gitmez.'),
            textAlign: TextAlign.center,
            style: muted,
          ),
        ),
      );
    }
    return ListView.separated(
      padding: const EdgeInsets.fromLTRB(20, 16, 20, 16),
      itemCount: state.log.length,
      separatorBuilder: (_, __) => const Divider(height: 25),
      itemBuilder: (_, i) {
        final e = state.log[i];
        return Row(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Icon(
              e.ok ? Icons.check : Icons.question_mark,
              size: 20,
              color: e.ok ? colors.good : colors.warn,
              semanticLabel: e.ok ? t('Yapıldı') : t('Yapılamadı'),
            ),
            const SizedBox(width: 14),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(e.reply, style: theme.textTheme.bodyLarge),
                  if (e.text.isNotEmpty) Text(e.text, style: muted),
                  if (e.syllables.isNotEmpty)
                    Text('${t('Duyduğum')}: ${e.syllables}', style: muted),
                ],
              ),
            ),
          ],
        );
      },
    );
  }
}

class _ConfirmCard extends StatelessWidget {
  final String text;

  const _ConfirmCard({required this.text});

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Container(
      width: double.infinity,
      margin: const EdgeInsets.fromLTRB(16, 16, 16, 0),
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: theme.colorScheme.surfaceContainer,
        borderRadius: BorderRadius.circular(20),
        border: Border.all(color: theme.colorScheme.primary, width: 2),
      ),
      child: Column(
        children: [
          Text(
            '${t('Emin misin?')} "$text"',
            textAlign: TextAlign.center,
            style: theme.textTheme.bodyLarge,
          ),
          const SizedBox(height: 12),
          Row(
            children: [
              Expanded(
                child: OutlinedButton(
                  onPressed: () => AssistantService.confirm(false),
                  child: Text(t('Vazgeç')),
                ),
              ),
              const SizedBox(width: 12),
              Expanded(
                child: FilledButton(
                  onPressed: () => AssistantService.confirm(true),
                  child: Text(t('Evet, yap')),
                ),
              ),
            ],
          ),
        ],
      ),
    );
  }
}
