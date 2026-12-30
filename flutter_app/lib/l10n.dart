/// Languages of the screens. The Turkish text in the code is the key, so a missing
/// translation shows Turkish instead of nothing. To add a language, add its name here,
/// a table below and its code to `Language.kt`. `flutter test` lists what is missing.
const languages = {'tr': 'Türkçe', 'en': 'English'};

/// Follows the setting that is stored on the native side.
String language = 'tr';

String t(String turkish) => translations[language]?[turkish] ?? turkish;

const translations = <String, Map<String, String>>{'en': _english};

const _english = {
  // What the example commands mean. The commands themselves stay Turkish.
  'Feneri aç': 'flashlight on',
  'Feneri kapat': 'flashlight off',
  'Sesi yüzde elli yap': 'volume to 50%',
  'Pil kaç': 'battery level',
  'Kamera aç': 'open camera',
  'Wifi kapat': 'Wi-Fi off',
  'Ekran görüntüsü al': 'take a screenshot',
  'Numaraları göster': 'number the buttons',
  'Beş dakika sayaç kur': 'five minute timer',
  // Home screen
  'Dinleyebilmem için mikrofon izni gerekiyor.':
      'I need the microphone permission to listen.',
  'Dinleme başlatılamadı': 'Could not start listening',
  'Gemini bağlanıyor...': 'Connecting to Gemini...',
  'Konuşmaya devam edebilirsin': 'You can keep talking',
  'İşlem yapıyor': 'Working on it',
  'Bitince sonucu söyleyecek': 'You will hear the result',
  'Gemini konuşuyor': 'Gemini is talking',
  'Bitince sıra sende': 'Your turn when it is done',
  'Gemini dinliyor': 'Gemini is listening',
  'Konuş, susarsan kendiliğinden kapanır': 'Talk, it closes when you are quiet',
  'Gemini bağlı': 'Gemini is connected',
  'Yazarak devam et': 'Go on by typing',
  'Hazırlanıyor...': 'Getting ready...',
  'İlk açılışta birkaç saniye sürebilir':
      'The first start can take a few seconds',
  'Mikrofon açılamadı': 'The microphone did not open',
  'Tekrar denemek için dokun': 'Tap to try again',
  'Düşünüyorum': 'Thinking',
  'Ne istediğini bulmaya çalışıyorum': 'Working out what you want',
  'Seni dinliyorum': 'Listening to you',
  'Komutunu söyle': 'Say your command in Turkish',
  '"Asistan" de': 'Say "Asistan"',
  'Komut ver ya da soru sor': 'Give a command or ask something',
  'Örnek: "Asistan, feneri aç"': 'Example: "Asistan, feneri aç" (light on)',
  'Dinleme kapalı': 'Not listening',
  'Başlatmak için dokun': 'Tap to start',
  'Komut ya da soru yaz': 'Type a command or question',
  'Komut yaz': 'Type a Turkish command',
  'Gönder': 'Send',
  'Ayarlar': 'Settings',
  'Sohbeti bitir': 'End the chat',
  '"Asistan" demeden konuş': 'Talk without saying "Asistan"',
  'Dinlemeyi durdur': 'Stop listening',
  'Dinlemeyi başlat': 'Start listening',
  'Komutlar telefonda çözülür.\nSorularında sesin, sohbet bitene kadar Google\'a gider.':
      'Commands are handled on the phone.\nFor questions your voice goes to Google until the chat ends.',
  'Yaptıklarım burada görünecek.\nSes telefonun içinde çözülür, internete gitmez.':
      'What I do will show up here.\nYour voice stays on the phone, nothing goes online.',
  'Yapıldı': 'Done',
  'Yapılamadı': 'Not done',
  'Duyduğum': 'Heard',
  'Emin misin?': 'Are you sure?',
  'Vazgeç': 'Cancel',
  'Evet, yap': 'Yes, do it',
  // Settings
  'Uygulama dili': 'App language',
  'Komutlar ve sesli cevaplar Türkçe kalır':
      'Commands and spoken answers stay Turkish',
  'Genel': 'General',
  'Ses': 'Voice',
  'Sesli cevap': 'Spoken answers',
  'Yaptığı işi söyler': 'Says what it did',
  'Telefon kontrolü': 'Phone control',
  'Ekran kontrolü': 'Screen control',
  'Uygulamaların içinde dokunur, yazar, kaydırır':
      'Taps, types and scrolls inside apps',
  'Açık': 'On',
  'Kapalı': 'Off',
  'Root izni': 'Root access',
  'Wifi, parlaklık ve güç gibi işler için': 'For Wi-Fi, brightness and power',
  'Root açık': 'Root on',
  'Root yok': 'No root',
  'Denetle': 'Check',
  'İnternet ve gizlilik': 'Internet and privacy',
  'Yalnız telefonda çalış': 'Work on the phone only',
  'Gemini kapanır, sesin telefondan çıkmaz':
      'Turns Gemini off, your voice never leaves the phone',
  'Gemini anahtarı': 'Gemini key',
  'Serbest sohbet için, isteğe bağlı': 'Optional, for free conversation',
  'Kayıtlı': 'Saved',
  'Yok': 'None',
  'Hafıza': 'Memory',
  'Hatırlamasını istediğin notlar': 'Notes you asked it to remember',
  'Öğrendiği sözler': 'Learned phrases',
  'Senin sözlerin ve yaptırdığı işler': 'Your phrases and what they do',
  'Anahtar silindi': 'Key deleted',
  'Anahtar kaydedildi': 'Key saved',
  'Anahtar kaydedilemedi': 'The key could not be saved',
  'Asistan açık uygulamayı okuyabilir, düğmelere dokunabilir, yazı yazabilir ve kaydırabilir. '
          'Sesli komutlarında her şey telefonun içinde kalır.\n\n'
          'Gemini açıksa sohbet sırasında ekrandaki yazılar Google\'a gider. Ücretsiz katmanda Google bunları '
          'ürünlerini geliştirmek için kullanabilir. Özel mesajların açıkken kullanma.\n\n'
          'Gönderme, silme ve satın alma gibi işlerde sana sorar. Şifre alanlarını okumaz, '
          'banka uygulamalarını kullanmaz. "Durdur" düğmesi sohbeti hemen bitirir.':
      'The assistant can read the open app, tap buttons, type and scroll. '
          'With voice commands everything stays on the phone.\n\n'
          'If Gemini is on, the text on the screen goes to Google during a chat. On the free tier Google may use it '
          'to improve its products. Do not use it while private messages are open.\n\n'
          'It asks you before sending, deleting or buying. It does not read password fields '
          'and does not use banking apps. The "Stop" button ends the chat at once.',
  'Ekran görüntüsüne de bakabilsin': 'May also look at screenshots',
  'Fotoğraf, harita ve simgeler için. Açık uygulamanın görüntüsü Google\'a gider.':
      'For photos, maps and icons. A picture of the open app goes to Google.',
  'Tamam': 'OK',
  'Kontrolü kapat': 'Turn control off',
  'Aç': 'Turn on',
  'Listeden soriX-AAG ekran kontrolünü aç':
      'Turn on soriX-AAG screen control in the list',
  'Ekran kontrolü açıldı': 'Screen control is on',
  'Ekran kontrolü kapatıldı': 'Screen control is off',
  'Anahtarı aistudio.google.com/apikey adresinden alabilirsin. '
          'Bu telefonda şifreli saklanır.\n\n'
          'Sohbet sırasında sesin Google\'a gider. Ücretsiz katmanda Google '
          'bunu ürünlerini geliştirmek için kullanabilir, özel bilgi söyleme.':
      'Get a key at aistudio.google.com/apikey. It is stored encrypted on this phone.\n\n'
          'During a chat your voice goes to Google. On the free tier Google may use it '
          'to improve its products, so do not say anything private.',
  'Yeni anahtar': 'New key',
  'Anahtar': 'Key',
  'Gizle': 'Hide',
  'Göster': 'Show',
  'Sil': 'Delete',
  'Kaydet': 'Save',
  'Kapat': 'Close',
  'Unut': 'Forget',
  'Henüz bir şey yok. "Asistan, yolumu göremiyorum deyince feneri aç" diyerek öğretebilirsin.':
      'Nothing yet. Teach it by saying "Asistan, yolumu göremiyorum deyince feneri aç" '
          '(when I say I cannot see my way, turn on the flashlight).',
  'Bunlar yalnız telefonda durur. Yanlış bir iş yaparsa "yanlış" de, bir daha yapmaz.':
      'These stay on the phone. If it does the wrong thing, say "yanlış" (wrong) and it will not do it again.',
  'Liste değişmiş, yeniden aç': 'The list has changed, open it again',
  'Henüz bir şey yok. "Asistan, çayı şekersiz içtiğimi hatırla" gibi söyleyebilirsin.':
      'Nothing yet. Say something like "Asistan, çayı şekersiz içtiğimi hatırla" '
          '(remember that I drink tea without sugar).',
  'Bu notlar telefonda durur ve her sohbetin başında Google\'a gider.':
      'These notes stay on the phone and go to Google at the start of every chat.',
};
