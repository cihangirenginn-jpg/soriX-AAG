import 'package:flutter/material.dart';
import '../l10n.dart';
import '../services/assistant_service.dart';
import '../theme.dart';
import '../widgets/model_panel.dart';
import 'access_screen.dart';
import 'notebook_screen.dart';

/// Everything that is set once and then left alone, away from the home screen.
class SettingsScreen extends StatefulWidget {
  final ValueNotifier<AssistantState> state;

  const SettingsScreen({super.key, required this.state});

  @override
  State<SettingsScreen> createState() => _SettingsScreenState();
}

class _SettingsScreenState extends State<SettingsScreen> {
  AssistantState get _state => widget.state.value;

  void _message(String text) =>
      ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(text)));

  Future<void> _open(Widget screen) => Navigator.of(context)
      .push(MaterialPageRoute<void>(builder: (_) => screen));

  Future<void> _editKey() async {
    final key = await showDialog<String>(
      context: context,
      builder: (_) => _KeyDialog(hasKey: _state.hasKey),
    );
    if (key == null) return;
    try {
      await AssistantService.setGeminiKey(key);
      if (mounted) {
        _message(key.isEmpty ? t('Anahtar silindi') : t('Anahtar kaydedildi'));
      }
    } catch (_) {
      if (mounted) _message(t('Anahtar kaydedilemedi'));
    }
  }

  Future<void> _showNotes() => showDialog<void>(
        context: context,
        builder: (_) => _NotesDialog(notes: _state.notes),
      );

  Future<void> _showLessons() => showDialog<void>(
        context: context,
        builder: (_) => _LessonsDialog(lessons: _state.lessons),
      );

  Future<void> _editScreenControl() async {
    var look = _state.look;
    final enable = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(t('Ekran kontrolü')),
        content: SingleChildScrollView(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              Text(
                t('Asistan açık uygulamayı okuyabilir, düğmelere dokunabilir, yazı yazabilir ve kaydırabilir. '
                    'Sesli komutlarında her şey telefonun içinde kalır.\n\n'
                    'Gemini açıksa sohbet sırasında ekrandaki yazılar Google\'a gider. Ücretsiz katmanda Google bunları '
                    'ürünlerini geliştirmek için kullanabilir. Özel mesajların açıkken kullanma.\n\n'
                    'Gönderme, silme ve satın alma gibi işlerde sana sorar. Şifre alanlarını okumaz, '
                    'banka uygulamalarını kullanmaz. "Durdur" düğmesi sohbeti hemen bitirir.'),
              ),
              if (_state.canLook && _state.screen)
                StatefulBuilder(
                  builder: (context, update) => SwitchListTile(
                    contentPadding: EdgeInsets.zero,
                    title: Text(t('Ekran görüntüsüne de bakabilsin')),
                    subtitle: Text(
                      t('Fotoğraf, harita ve simgeler için. Açık uygulamanın görüntüsü Google\'a gider.'),
                    ),
                    value: look,
                    onChanged: (value) {
                      update(() => look = value);
                      AssistantService.setLook(value);
                    },
                  ),
                ),
            ],
          ),
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.of(context).pop(),
            child: Text(_state.screen ? t('Tamam') : t('Vazgeç')),
          ),
          FilledButton(
            onPressed: () => Navigator.of(context).pop(!_state.screen),
            child: Text(_state.screen ? t('Kontrolü kapat') : t('Aç')),
          ),
        ],
      ),
    );
    if (enable == null) return;
    final done = await AssistantService.setScreenControl(enable);
    if (!mounted) return;
    _message(!done
        ? t('Listeden soriX-AAG ekran kontrolünü aç')
        : enable
            ? t('Ekran kontrolü açıldı')
            : t('Ekran kontrolü kapatıldı'));
  }

  @override
  Widget build(BuildContext context) => ValueListenableBuilder<AssistantState>(
        valueListenable: widget.state,
        builder: (context, state, _) => Scaffold(
          appBar: AppBar(title: Text(t('Ayarlar'))),
          body: ListView(
            padding: const EdgeInsets.only(bottom: 32),
            children: [
              _Heading(t('Genel')),
              ListTile(
                leading: const Icon(Icons.language),
                title: Text(t('Uygulama dili')),
                subtitle: Text(t('Komutlar ve sesli cevaplar Türkçe kalır')),
                trailing: DropdownButton<String>(
                  value: state.language,
                  underline: const SizedBox.shrink(),
                  items: [
                    for (final MapEntry(key: code, value: name)
                        in languages.entries)
                      DropdownMenuItem(value: code, child: Text(name)),
                  ],
                  onChanged: (code) {
                    if (code != null) AssistantService.setLanguage(code);
                  },
                ),
              ),
              _Heading(t('Ses')),
              SwitchListTile(
                secondary: const Icon(Icons.volume_up_outlined),
                title: Text(t('Sesli cevap')),
                subtitle: Text(t('Yaptığı işi söyler')),
                value: state.spoken,
                onChanged: AssistantService.setSpeaker,
              ),
              _Heading(t('Anlaması')),
              ModelTile(model: state.model),
              _Heading(t('Seni tanıması')),
              ListTile(
                leading: const Icon(Icons.menu_book_outlined),
                title: Text(t('Tanıma defteri')),
                subtitle: Text(t('Senin hakkında fark ettikleri')),
                onTap: () => _open(NotebookScreen(state: widget.state)),
              ),
              ListTile(
                leading: const Icon(Icons.visibility_outlined),
                title: Text(t('Neleri görebilir')),
                subtitle: Text(t('Her veri için ayrı izin')),
                onTap: () => _open(const AccessScreen()),
              ),
              _Heading(t('Telefon kontrolü')),
              ListTile(
                leading: const Icon(Icons.touch_app_outlined),
                title: Text(t('Ekran kontrolü')),
                subtitle:
                    Text(t('Uygulamaların içinde dokunur, yazar, kaydırır')),
                trailing: _Badge(
                    state.screen ? t('Açık') : t('Kapalı'), state.screen),
                onTap: _editScreenControl,
              ),
              ListTile(
                leading: const Icon(Icons.shield_outlined),
                title: Text(t('Root izni')),
                subtitle: Text(t('Wifi, parlaklık ve güç gibi işler için')),
                trailing: _Badge(
                  switch (state.root) {
                    'granted' => t('Root açık'),
                    'denied' => t('Root yok'),
                    _ => t('Denetle'),
                  },
                  state.root == 'granted',
                ),
                onTap: AssistantService.checkRoot,
              ),
              _Heading(t('İnternet ve gizlilik')),
              SwitchListTile(
                secondary: const Icon(Icons.phonelink_lock),
                title: Text(t('Yalnız telefonda çalış')),
                subtitle: Text(t('Gemini kapanır, sesin telefondan çıkmaz')),
                value: state.localOnly,
                onChanged: AssistantService.setLocalOnly,
              ),
              ListTile(
                leading: const Icon(Icons.key_outlined),
                title: Text(t('Gemini anahtarı')),
                subtitle: Text(t('Serbest sohbet için, isteğe bağlı')),
                trailing: _Badge(
                    state.hasKey ? t('Kayıtlı') : t('Yok'), state.hasKey),
                onTap: _editKey,
              ),
              ListTile(
                leading: const Icon(Icons.bookmark_outline),
                title: Text(t('Hafıza')),
                subtitle: Text(t('Hatırlamasını istediğin notlar')),
                trailing:
                    _Badge('${state.notes.length}', state.notes.isNotEmpty),
                onTap: _showNotes,
              ),
              ListTile(
                leading: const Icon(Icons.school_outlined),
                title: Text(t('Öğrendiği sözler')),
                subtitle: Text(t('Senin sözlerin ve yaptırdığı işler')),
                trailing:
                    _Badge('${state.lessons.length}', state.lessons.isNotEmpty),
                onTap: _showLessons,
              ),
            ],
          ),
        ),
      );
}

class _Heading extends StatelessWidget {
  final String text;

  const _Heading(this.text);

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Padding(
      padding: const EdgeInsets.fromLTRB(16, 24, 16, 4),
      child: Text(
        text,
        style: theme.textTheme.titleSmall
            ?.copyWith(color: theme.colorScheme.primary),
      ),
    );
  }
}

class _Badge extends StatelessWidget {
  final String text;
  final bool good;

  const _Badge(this.text, this.good);

  @override
  Widget build(BuildContext context) => Text(
        text,
        style: Theme.of(context).textTheme.labelLarge?.copyWith(
              color: good
                  ? SorixColors.of(context).good
                  : Theme.of(context).colorScheme.onSurfaceVariant,
            ),
      );
}

class _KeyDialog extends StatefulWidget {
  final bool hasKey;

  const _KeyDialog({required this.hasKey});

  @override
  State<_KeyDialog> createState() => _KeyDialogState();
}

class _KeyDialogState extends State<_KeyDialog> {
  final _controller = TextEditingController();
  bool _visible = false;

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  void _save() {
    final key = _controller.text.trim();
    if (key.isNotEmpty) Navigator.of(context).pop(key);
  }

  @override
  Widget build(BuildContext context) {
    return AlertDialog(
      title: Text(t('Gemini anahtarı')),
      content: SingleChildScrollView(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              t('Anahtarı aistudio.google.com/apikey adresinden alabilirsin. '
                  'Bu telefonda şifreli saklanır.\n\n'
                  'Sohbet sırasında sesin Google\'a gider. Ücretsiz katmanda Google '
                  'bunu ürünlerini geliştirmek için kullanabilir, özel bilgi söyleme.'),
            ),
            const SizedBox(height: 16),
            TextField(
              controller: _controller,
              autofocus: true,
              obscureText: !_visible,
              enableSuggestions: false,
              autocorrect: false,
              onSubmitted: (_) => _save(),
              decoration: InputDecoration(
                labelText: widget.hasKey ? t('Yeni anahtar') : t('Anahtar'),
                suffixIcon: IconButton(
                  tooltip: _visible ? t('Gizle') : t('Göster'),
                  icon:
                      Icon(_visible ? Icons.visibility_off : Icons.visibility),
                  onPressed: () => setState(() => _visible = !_visible),
                ),
              ),
            ),
          ],
        ),
      ),
      actions: [
        if (widget.hasKey)
          TextButton(
            onPressed: () => Navigator.of(context).pop(''),
            child: Text(t('Sil')),
          ),
        TextButton(
          onPressed: () => Navigator.of(context).pop(),
          child: Text(t('Vazgeç')),
        ),
        FilledButton(onPressed: _save, child: Text(t('Kaydet'))),
      ],
    );
  }
}

class _LessonsDialog extends StatefulWidget {
  final List<(String, String)> lessons;

  const _LessonsDialog({required this.lessons});

  @override
  State<_LessonsDialog> createState() => _LessonsDialogState();
}

class _LessonsDialogState extends State<_LessonsDialog> {
  late final _lessons = [...widget.lessons];

  Future<void> _delete((String, String) lesson) async {
    await AssistantService.unlearn(lesson.$1);
    if (mounted) setState(() => _lessons.remove(lesson));
  }

  @override
  Widget build(BuildContext context) => AlertDialog(
        title: Text(t('Öğrendiği sözler')),
        content: SizedBox(
          width: double.maxFinite,
          child: ListView(
            shrinkWrap: true,
            children: [
              Text(
                _lessons.isEmpty
                    ? t('Henüz bir şey yok. "Asistan, yolumu göremiyorum deyince feneri aç" diyerek öğretebilirsin.')
                    : t('Bunlar yalnız telefonda durur. Yanlış bir iş yaparsa "yanlış" de, bir daha yapmaz.'),
              ),
              for (final lesson in _lessons)
                ListTile(
                  contentPadding: EdgeInsets.zero,
                  title: Text(lesson.$1),
                  subtitle: Text(lesson.$2),
                  trailing: IconButton(
                    tooltip: t('Unut'),
                    icon: const Icon(Icons.delete_outline),
                    onPressed: () => _delete(lesson),
                  ),
                ),
            ],
          ),
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.of(context).pop(),
            child: Text(t('Kapat')),
          ),
        ],
      );
}

class _NotesDialog extends StatefulWidget {
  final List<String> notes;

  const _NotesDialog({required this.notes});

  @override
  State<_NotesDialog> createState() => _NotesDialogState();
}

class _NotesDialogState extends State<_NotesDialog> {
  late final List<String> _notes = [...widget.notes];

  Future<void> _delete(int index) async {
    final done = await AssistantService.forget(index + 1, _notes[index]);
    if (!mounted) return;
    if (done) {
      setState(() => _notes.removeAt(index));
    } else {
      Navigator.of(context).pop();
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text(t('Liste değişmiş, yeniden aç'))),
      );
    }
  }

  @override
  Widget build(BuildContext context) => AlertDialog(
        title: Text(t('Hafıza')),
        content: SizedBox(
          width: double.maxFinite,
          child: ListView(
            shrinkWrap: true,
            children: [
              Text(
                _notes.isEmpty
                    ? t('Henüz bir şey yok. "Asistan, çayı şekersiz içtiğimi hatırla" gibi söyleyebilirsin.')
                    : t('Bu notlar telefonda durur ve her sohbetin başında Google\'a gider.'),
              ),
              for (final (i, note) in _notes.indexed)
                ListTile(
                  contentPadding: EdgeInsets.zero,
                  title: Text(note),
                  trailing: IconButton(
                    tooltip: t('Sil'),
                    icon: const Icon(Icons.delete_outline),
                    onPressed: () => _delete(i),
                  ),
                ),
            ],
          ),
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.of(context).pop(),
            child: Text(t('Kapat')),
          ),
        ],
      );
}
