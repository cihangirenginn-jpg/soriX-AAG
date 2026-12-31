import 'package:flutter/material.dart';
import '../l10n.dart';
import '../services/assistant_service.dart';
import '../theme.dart';
import 'access_screen.dart';

/// What the assistant believes about its user. Every line can be approved, denied or deleted.
class NotebookScreen extends StatefulWidget {
  final ValueNotifier<AssistantState> state;

  const NotebookScreen({super.key, required this.state});

  @override
  State<NotebookScreen> createState() => _NotebookScreenState();
}

class _NotebookScreenState extends State<NotebookScreen> {
  Notebook? _book;
  bool _thinking = false;

  @override
  void initState() {
    super.initState();
    _thinking = widget.state.value.night;
    widget.state.addListener(_changed);
    _load(AssistantService.notebook());
  }

  @override
  void dispose() {
    widget.state.removeListener(_changed);
    super.dispose();
  }

  void _changed() {
    final now = widget.state.value.night;
    if (now == _thinking) return;
    setState(() => _thinking = now);
    if (!now) _load(AssistantService.notebook());
  }

  Future<void> _load(Future<Notebook> book) async {
    final loaded = await book;
    if (mounted) setState(() => _book = loaded);
  }

  Future<void> _openAccess() async {
    await Navigator.of(context).push(
      MaterialPageRoute<void>(builder: (_) => const AccessScreen()),
    );
    await _load(AssistantService.notebook());
  }

  Future<void> _clear() async {
    final sure = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(t('Hepsi silinsin mi?')),
        content: Text(t(
            'Defter, komut günlüğü ve gözlediğim her şey silinir, geri getirilemez. Öğrettiğin sözler kalır.')),
        actions: [
          TextButton(
            onPressed: () => Navigator.of(context).pop(false),
            child: Text(t('Vazgeç')),
          ),
          FilledButton(
            onPressed: () => Navigator.of(context).pop(true),
            child: Text(t('Hepsini sil')),
          ),
        ],
      ),
    );
    if (sure == true) await _load(AssistantService.clearNotebook());
  }

  @override
  Widget build(BuildContext context) {
    final book = _book;
    return Scaffold(
      appBar: AppBar(title: Text(t('Tanıma defteri'))),
      body: book == null
          ? const Center(child: CircularProgressIndicator())
          : ListView(
              padding: const EdgeInsets.fromLTRB(16, 8, 16, 32),
              children: [
                Text(t(
                    'Senin hakkında fark ettiklerim. Hepsi yalnız bu telefonda durur. Yanlış olanı düzelt, istemediğini sil.')),
                const SizedBox(height: 16),
                if (!book.watching) _permission(),
                for (final entry in book.entries)
                  _EntryCard(
                    entry: entry,
                    mayWrite: book.mayWrite,
                    onAnswer: (right) => _load(
                        AssistantService.answerEntry(entry.id, right: right)),
                    onAlone: (on) =>
                        _load(AssistantService.aloneEntry(entry.id, on: on)),
                    onAccess: _openAccess,
                  ),
                if (book.watching && book.entries.isEmpty)
                  _Panel(
                    child: Text(t(
                        'Henüz bir alışkanlık görmedim. Bir şeyi en az dört ayrı günde görmeden yazmam.')),
                  ),
                const SizedBox(height: 8),
                _night(book),
                const SizedBox(height: 16),
                OutlinedButton.icon(
                  onPressed: _openAccess,
                  icon: const Icon(Icons.visibility_outlined),
                  label: Text(t('Neleri görebilir')),
                ),
                const SizedBox(height: 8),
                TextButton.icon(
                  onPressed:
                      book.entries.isEmpty && book.events == 0 ? null : _clear,
                  icon: const Icon(Icons.delete_outline),
                  label: Text(t('Hepsini sil')),
                ),
              ],
            ),
    );
  }

  Widget _permission() => _Panel(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(t('Seni tanımam için izin gerekiyor'),
                style: Theme.of(context).textTheme.titleMedium),
            const SizedBox(height: 4),
            Text(t(
                'Neyi görebileceğimi tek tek sen seçersin. Mesajlarını, ekranını ve sesleri kaydetmem.')),
            const SizedBox(height: 12),
            FilledButton(
                onPressed: _openAccess, child: Text(t('İzinleri seç'))),
          ],
        ),
      );

  Widget _night(Notebook book) {
    final r = book.report;
    final lines = <String>[
      if (_thinking)
        t('Şu an düşünüyorum. Birkaç dakika sürebilir.')
      else if (r.at == null)
        t('Henüz gece çalışmadım. Telefon şarjdayken ve kullanmadığında düşünürüm.')
      else ...[
        '${t('Son düşünme')}: ${_when(r.at!)}, ${_long(r.took)}',
        if (r.lessons > 0) '${t('Çalıştığım sözlerin')}: ${r.lessons}',
        if (r.exam > 0)
          '${t('Sınav')}: ${r.before}/${r.exam}, ${t('şimdi')} ${r.after}/${r.exam}',
        if (r.exam > 0)
          r.better
              ? t('Yeni halim sınavı geçti, onu kullanıyorum.')
              : t('Yeni halim daha iyi olmadı, eskisiyle devam ediyorum.'),
      ],
    ];
    return _Panel(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(t('Gece okulu'), style: Theme.of(context).textTheme.titleMedium),
          const SizedBox(height: 4),
          for (final line in lines) Text(line),
          if (book.canThink) ...[
            const SizedBox(height: 12),
            OutlinedButton(
              onPressed: _thinking ? null : AssistantService.thinkNow,
              child: Text(t('Şimdi düşün')),
            ),
          ] else
            Text(t('Bunun için Qwen gerekiyor. Ayarlar sayfasından indirebilirsin.')),
        ],
      ),
    );
  }

  static String _two(int n) => n.toString().padLeft(2, '0');
  static String _when(DateTime at) =>
      '${_two(at.day)}.${_two(at.month)} ${_two(at.hour)}.${_two(at.minute)}';
  static String _long(Duration d) => d.inMinutes > 0
      ? '${d.inMinutes} ${t('dk')} ${d.inSeconds % 60} ${t('sn')}'
      : '${d.inSeconds} ${t('sn')}';
}

class _Panel extends StatelessWidget {
  final Widget child;

  const _Panel({required this.child});

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return Padding(
      padding: const EdgeInsets.only(bottom: 12),
      child: Material(
        color: scheme.surfaceContainer,
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(16),
          side: BorderSide(color: scheme.outlineVariant),
        ),
        child: SizedBox(
          width: double.infinity,
          child: Padding(padding: const EdgeInsets.all(16), child: child),
        ),
      ),
    );
  }
}

class _EntryCard extends StatelessWidget {
  final NotebookEntry entry;
  final bool mayWrite;
  final ValueChanged<bool> onAnswer;
  final ValueChanged<bool> onAlone;
  final VoidCallback onAccess;

  const _EntryCard({
    required this.entry,
    required this.mayWrite,
    required this.onAnswer,
    required this.onAlone,
    required this.onAccess,
  });

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return _Panel(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Expanded(
                child: Text(entry.text, style: theme.textTheme.bodyLarge),
              ),
              if (entry.right) ...[
                const SizedBox(width: 8),
                Text(
                  t('Onayladın'),
                  style: theme.textTheme.labelLarge
                      ?.copyWith(color: SorixColors.of(context).good),
                ),
              ],
            ],
          ),
          if (entry.right && entry.canAlone)
            mayWrite
                ? SwitchListTile(
                    contentPadding: EdgeInsets.zero,
                    title: Text(t('Bunu kendin yap')),
                    subtitle: Text(t('Saati gelince sormadan yaparım')),
                    value: entry.alone,
                    onChanged: onAlone,
                  )
                : TextButton(
                    onPressed: onAccess,
                    child: Text(t('Benim yapmam için yazma izni ver')),
                  ),
          const SizedBox(height: 8),
          Wrap(
            spacing: 8,
            children: [
              if (!entry.right)
                FilledButton(
                  onPressed: () => onAnswer(true),
                  child: Text(t('Doğru')),
                ),
              OutlinedButton(
                onPressed: () => onAnswer(false),
                child: Text(entry.right ? t('Artık değil') : t('Yanlış')),
              ),
            ],
          ),
        ],
      ),
    );
  }
}
