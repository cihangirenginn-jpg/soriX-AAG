import 'package:flutter/material.dart';
import 'package:permission_handler/permission_handler.dart';
import '../l10n.dart';
import '../services/assistant_service.dart';
import '../theme.dart';

/// Which of the user's data the assistant may use. Everything that watches is off at first.
class AccessScreen extends StatefulWidget {
  const AccessScreen({super.key});

  @override
  State<AccessScreen> createState() => _AccessScreenState();
}

class _AccessScreenState extends State<AccessScreen>
    with WidgetsBindingObserver {
  List<AccessRow>? _rows;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    _load();
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  /// The user may come back from the settings of the phone.
  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) _load();
  }

  Future<void> _load() async {
    final rows = await AssistantService.access();
    if (mounted) setState(() => _rows = rows);
  }

  static (IconData, String, String) _about(String id) => switch (id) {
        'komut' => (
            Icons.mic_none,
            t('soriX\'e söylediklerin'),
            t('Komutların ve ne yaptığım. Bir hatayı düzeltmek ve seni anlamak için.')
          ),
        'uygulama' => (
            Icons.apps,
            t('Uygulama kullanımı'),
            t('Hangi uygulamayı saat kaçta açtığın. İçinde ne yaptığını görmem.')
          ),
        'ayar' => (
            Icons.tune,
            t('Parlaklık ve ses'),
            t('Ne zaman kısıp açtığın. Yazma izniyle, onayladığın alışkanlığı kendim yaparım.')
          ),
        'sarj' => (
            Icons.headphones_outlined,
            t('Şarj ve kulaklık'),
            t('Ne zaman taktığın. "Kulaklık takınca müzik açıyorsun" diyebilmem için.')
          ),
        'rehber' => (
            Icons.person_outline,
            t('Rehber'),
            t('"Annemi ara" dediğinde numarayı bulurum. Aramayı sen başlatırsın.')
          ),
        _ => (
            Icons.event_outlined,
            t('Takvim'),
            t('"Yarın ne işim var" dediğinde okurum.')
          ),
      };

  Future<void> _set(AccessRow row, int level) async {
    var rows = await AssistantService.setAccess(row.id, level);
    if (!mounted) return;
    setState(() => _rows = rows);
    if (level == 0 || rows.firstWhere((r) => r.id == row.id).granted) return;
    await _grant(row.id);
  }

  Future<void> _grant(String id) async {
    switch (id) {
      case 'uygulama':
        final go = await showDialog<bool>(
          context: context,
          builder: (context) => AlertDialog(
            title: Text(t('Bir adım daha')),
            content: Text(t(
                'Bu izni yalnız telefonun kendi sayfasından verebilirsin. Açılan listeden soriX-AAG\'yi seçip izni aç.')),
            actions: [
              TextButton(
                onPressed: () => Navigator.of(context).pop(false),
                child: Text(t('Vazgeç')),
              ),
              FilledButton(
                onPressed: () => Navigator.of(context).pop(true),
                child: Text(t('Sayfayı aç')),
              ),
            ],
          ),
        );
        if (go == true) await AssistantService.usagePage();
      case 'rehber' || 'takvim':
        final status = await (id == 'rehber'
                ? Permission.contacts
                : Permission.calendarFullAccess)
            .request();
        if (status.isPermanentlyDenied) await openAppSettings();
    }
    await _load();
  }

  @override
  Widget build(BuildContext context) => Scaffold(
        appBar: AppBar(title: Text(t('Neleri görebilir'))),
        body: ListView(
          padding: const EdgeInsets.fromLTRB(16, 8, 16, 32),
          children: [
            Text(t(
                'Her veriyi ayrı ayrı açarsın. Kapattığın an o konuda topladıklarımı da silerim.')),
            const SizedBox(height: 8),
            for (final row in _rows ?? const <AccessRow>[]) _tile(row),
            const SizedBox(height: 16),
            Text(t('Hiç kaydetmediklerim'),
                style: Theme.of(context).textTheme.titleMedium),
            const SizedBox(height: 4),
            Text(t(
                'Mesajların, ekranındaki yazılar, odadaki konuşmalar, bildirimlerin, şifrelerin ve konumun. Defter internete hiç gönderilmez.')),
          ],
        ),
      );

  Widget _tile(AccessRow row) {
    final theme = Theme.of(context);
    final (icon, title, about) = _about(row.id);
    final names = [t('Kapalı'), t('Oku'), t('Oku ve yaz')];
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 12),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Icon(icon, color: theme.colorScheme.onSurfaceVariant),
              const SizedBox(width: 12),
              Expanded(child: Text(title, style: theme.textTheme.titleMedium)),
            ],
          ),
          const SizedBox(height: 4),
          Text(about,
              style: theme.textTheme.bodyMedium
                  ?.copyWith(color: theme.colorScheme.onSurfaceVariant)),
          const SizedBox(height: 8),
          SegmentedButton<int>(
            showSelectedIcon: false,
            segments: [
              for (var i = 0; i <= row.most; i++)
                ButtonSegment(value: i, label: Text(names[i])),
            ],
            selected: {row.level},
            onSelectionChanged: (s) => _set(row, s.first),
          ),
          if (row.level > 0 && !row.granted)
            TextButton.icon(
              onPressed: () => _grant(row.id),
              icon: Icon(Icons.warning_amber,
                  color: SorixColors.of(context).warn),
              label: Text(t('Android izni eksik, vermek için dokun')),
            ),
        ],
      ),
    );
  }
}
