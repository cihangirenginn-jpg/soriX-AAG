import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import '../l10n.dart';
import '../services/assistant_service.dart';

/// Says what will happen and how much it costs before anything is downloaded.
Future<void> askForModel(BuildContext context) async {
  final metered = await AssistantService.modelMetered();
  if (!context.mounted) return;
  final go = await showDialog<bool>(
    context: context,
    builder: (context) => AlertDialog(
      title: Text(t('Qwen\'i indir')),
      content: SingleChildScrollView(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(t(
                'Qwen, telefonun içinde çalışan küçük bir dil modeli. "Merdivenlerde ışık yanmıyor" gibi dolaylı sözleri onunla anlarım.\n\n507 MB iner ve o kadar yer kaplar. Bir kez iner, sonra internetsiz çalışır, güncellemede yeniden inmez.\n\nDosya huggingface.co adresinden gelir. Söylediklerin oraya gitmez.')),
            if (metered) ...[
              const SizedBox(height: 16),
              Text(
                t('Şu an mobil veri ya da sınırlı bir bağlantı kullanıyorsun.'),
                style: const TextStyle(fontWeight: FontWeight.w600),
              ),
            ],
          ],
        ),
      ),
      actions: [
        TextButton(
          onPressed: () => Navigator.of(context).pop(false),
          child: Text(t('Vazgeç')),
        ),
        FilledButton(
          onPressed: () => Navigator.of(context).pop(true),
          child: Text(metered ? t('Yine de indir') : t('İndir')),
        ),
      ],
    ),
  );
  if (go != true) return;
  try {
    await AssistantService.loadModel(mayCost: metered);
  } on PlatformException {
    if (!context.mounted) return;
    ScaffoldMessenger.of(context)
        .showSnackBar(SnackBar(content: Text(t('İndirme başlatılamadı'))));
  }
}

Future<void> _delete(BuildContext context) async {
  final go = await showDialog<bool>(
    context: context,
    builder: (context) => AlertDialog(
      title: Text(t('Qwen silinsin mi?')),
      content: Text(t(
          '507 MB yer açılır. Öğrettiğin sözler kalır, ama dolaylı sözlerini anlayamam. Yeniden indirebilirsin.')),
      actions: [
        TextButton(
          onPressed: () => Navigator.of(context).pop(false),
          child: Text(t('Vazgeç')),
        ),
        FilledButton(
          onPressed: () => Navigator.of(context).pop(true),
          child: Text(t('Sil')),
        ),
      ],
    ),
  );
  if (go == true) await AssistantService.deleteModel();
}

String _about(ModelState m) {
  final mb = '${m.done ~/ 1000000} / ${m.size ~/ 1000000} MB';
  return switch (m.state) {
    'ready' => t('Yüklü. İnternetsiz çalışır.'),
    'unfit' => t('Bu telefonun işlemcisi modeli çalıştıramıyor'),
    'checking' => t('Dosya denetleniyor...'),
    'loading' => '$mb ${t('indi')}',
    _ => switch (m.problem) {
        'space' => t('Telefonda yer yok. Yaklaşık 700 MB boş yer gerekiyor.'),
        'metered' => t('Wi-Fi gitti, mobil veri harcamamak için durdum.'),
        'connection' => t('Bağlantı koptu. İnen kısım duruyor.'),
        'refused' => t('Dosya şu an verilmiyor. Daha sonra yeniden dene.'),
        'broken' => t('Dosya bozuk indi ve silindi. Yeniden indir.'),
        _ => m.state == 'paused'
            ? '${t('Duraklatıldı')}: $mb'
            : t('Dolaylı sözlerini anlamam için, 507 MB'),
      },
  };
}

/// The bar while something is on its way, and the button that fits.
class _Controls extends StatelessWidget {
  final ModelState model;
  final bool offer;

  const _Controls(this.model, {this.offer = false});

  @override
  Widget build(BuildContext context) => Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          if (model.busy || model.state == 'paused') ...[
            LinearProgressIndicator(
              value: model.state == 'checking' ? null : model.share,
            ),
            const SizedBox(height: 8),
          ],
          Wrap(
            spacing: 8,
            children: [
              if (model.state == 'loading')
                OutlinedButton(
                  onPressed: AssistantService.stopModel,
                  child: Text(t('Duraklat')),
                )
              else if (model.state == 'none' || model.state == 'paused')
                FilledButton(
                  onPressed: () => askForModel(context),
                  child: Text(
                      model.state == 'paused' ? t('Devam et') : t('İndir')),
                ),
              if (offer && !model.busy)
                TextButton(
                  onPressed: AssistantService.hideModel,
                  child: Text(t('Şimdi değil')),
                ),
              if (!offer && model.state == 'paused')
                TextButton(
                  onPressed: () => _delete(context),
                  child: Text(t('Sil')),
                ),
            ],
          ),
        ],
      );
}

/// In the settings.
class ModelTile extends StatelessWidget {
  final ModelState model;

  const ModelTile({super.key, required this.model});

  @override
  Widget build(BuildContext context) => Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          ListTile(
            leading: const Icon(Icons.psychology_outlined),
            title: Text(t('Dil modeli: Qwen')),
            subtitle: Text(_about(model)),
            trailing: model.ready
                ? TextButton(
                    onPressed: () => _delete(context),
                    child: Text(t('Sil')),
                  )
                : null,
          ),
          if (!model.ready && model.state != 'unfit')
            Padding(
              padding: const EdgeInsets.fromLTRB(56, 0, 16, 8),
              child: _Controls(model),
            ),
        ],
      );
}

/// On the home screen, until it is there or the user does not want it.
class ModelCard extends StatelessWidget {
  final ModelState model;

  const ModelCard({super.key, required this.model});

  @override
  Widget build(BuildContext context) {
    if (model.ready || model.state == 'unfit' || model.hidden && !model.busy) {
      return const SizedBox.shrink();
    }
    final theme = Theme.of(context);
    final fresh = model.state == 'none' && model.problem.isEmpty;
    return Container(
      width: double.infinity,
      margin: const EdgeInsets.fromLTRB(16, 16, 16, 0),
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: theme.colorScheme.surfaceContainer,
        borderRadius: BorderRadius.circular(20),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            fresh
                ? t('Dolaylı sözlerini de anlayayım mı?')
                : t('Dil modeli: Qwen'),
            style: theme.textTheme.titleMedium,
          ),
          const SizedBox(height: 4),
          Text(fresh
              ? t('Bunun için bir kez 507 MB indirmem gerekiyor.')
              : _about(model)),
          const SizedBox(height: 12),
          _Controls(model, offer: true),
        ],
      ),
    );
  }
}
