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
  'Seni tanıması': 'Getting to know you',
  'Tanıma defteri': 'Notebook',
  'Senin hakkında fark ettikleri': 'What it noticed about you',
  'Neleri görebilir': 'What it may see',
  'Her veri için ayrı izin': 'A separate choice for each kind of data',
  'Hepsi silinsin mi?': 'Delete everything?',
  'Defter, komut günlüğü ve gözlediğim her şey silinir, geri getirilemez. Öğrettiğin sözler kalır.':
      'The notebook, the diary of commands and everything I noticed will be deleted for good. The phrases you taught me stay.',
  'Hepsini sil': 'Delete all',
  'Senin hakkında fark ettiklerim. Hepsi yalnız bu telefonda durur. Yanlış olanı düzelt, istemediğini sil.':
      'What I noticed about you. All of it stays on this phone. Correct what is wrong and delete what you do not want.',
  'Henüz bir alışkanlık görmedim. Bir şeyi en az dört ayrı günde görmeden yazmam.':
      'I have not seen a habit yet. I write nothing down before I have seen it on at least four days.',
  'Seni tanımam için izin gerekiyor':
      'I need your permission to get to know you',
  'Neyi görebileceğimi tek tek sen seçersin. Mesajlarını, ekranını ve sesleri kaydetmem.':
      'You choose one by one what I may see. I never record your messages, your screen or sounds.',
  'İzinleri seç': 'Choose permissions',
  'Şu an düşünüyorum. Birkaç dakika sürebilir.':
      'I am thinking right now. This can take a few minutes.',
  'Henüz gece çalışmadım. Telefon şarjdayken ve kullanmadığında düşünürüm.':
      'I have not studied at night yet. I think while the phone is charging and not in use.',
  'Son düşünme': 'Last time',
  'Çalıştığım sözlerin': 'Your phrases I studied',
  'Sınav': 'Exam',
  'Yeni halim sınavı geçti, onu kullanıyorum.':
      'My new self passed the exam, I am using it.',
  'Yeni halim daha iyi olmadı, eskisiyle devam ediyorum.':
      'My new self was not better, I keep the old one.',
  'Gece okulu': 'Night school',
  'Şimdi düşün': 'Think now',
  'dk': 'min',
  'sn': 's',
  'Onayladın': 'Approved',
  'Bunu kendin yap': 'Do this by yourself',
  'Saati gelince sormadan yaparım': 'I do it at that time without asking',
  'Benim yapmam için yazma izni ver': 'Give me write access so I can do it',
  'Doğru': 'Right',
  'Artık değil': 'Not any more',
  'Yanlış': 'Wrong',
  'soriX\'e söylediklerin': 'What you tell soriX',
  'Komutların ve ne yaptığım. Bir hatayı düzeltmek ve seni anlamak için.':
      'Your commands and what I did. To correct a mistake and to understand you.',
  'Uygulama kullanımı': 'App usage',
  'Hangi uygulamayı saat kaçta açtığın. İçinde ne yaptığını görmem.':
      'Which app you open at what time. I do not see what you do in it.',
  'Parlaklık ve ses': 'Brightness and volume',
  'Ne zaman kısıp açtığın. Yazma izniyle, onayladığın alışkanlığı kendim yaparım.':
      'When you turn them up or down. With write access I do the habits you approved.',
  'Şarj ve kulaklık': 'Charger and headphones',
  'Ne zaman taktığın. "Kulaklık takınca müzik açıyorsun" diyebilmem için.':
      'When you plug them in. So I can say "you open music when you put on headphones".',
  'Rehber': 'Contacts',
  '"Annemi ara" dediğinde numarayı bulurum. Aramayı sen başlatırsın.':
      'When you say "Annemi ara" (call my mother) I find the number. You start the call.',
  'Takvim': 'Calendar',
  '"Yarın ne işim var" dediğinde okurum.':
      'I read it when you ask "Yarın ne işim var" (what do I have tomorrow).',
  'Bir adım daha': 'One more step',
  'Bu izni yalnız telefonun kendi sayfasından verebilirsin. Açılan listeden soriX-AAG\'yi seçip izni aç.':
      'Only a page of the phone itself can give this permission. Choose soriX-AAG in the list and turn it on.',
  'Sayfayı aç': 'Open the page',
  'Her veriyi ayrı ayrı açarsın. Kapattığın an o konuda topladıklarımı da silerim.':
      'You turn on each kind of data by itself. When you turn one off I also delete what I collected about it.',
  'Hiç kaydetmediklerim': 'What I never record',
  'Mesajların, ekranındaki yazılar, odadaki konuşmalar, bildirimlerin, şifrelerin ve konumun. Defter internete hiç gönderilmez.':
      'Your messages, the text on your screen, talk in the room, your notifications, passwords and location. The notebook is never sent to the internet.',
  'Oku': 'Read',
  'Oku ve yaz': 'Read and write',
  'Android izni eksik, vermek için dokun':
      'Android permission missing, tap to give it',
  'şimdi': 'now',
  'Anlaması':
      'Understanding',
  'Dil modeli: Qwen':
      'Language model: Qwen',
  'Yüklü. İnternetsiz çalışır.':
      'Installed. Works without the internet.',
  'Dolaylı sözlerini anlamam için, 507 MB':
      'So I understand what you say indirectly, 507 MB',
  'Bu telefonun işlemcisi modeli çalıştıramıyor':
      'The processor of this phone cannot run the model',
  'Dosya denetleniyor...':
      'Checking the file...',
  'Duraklatıldı':
      'Paused',
  'İndir':
      'Download',
  'Devam et':
      'Continue',
  'Duraklat':
      'Pause',
  'indi':
      'downloaded',
  'Telefonda yer yok. Yaklaşık 700 MB boş yer gerekiyor.':
      'Not enough space on the phone. About 700 MB must be free.',
  'Wi-Fi gitti, mobil veri harcamamak için durdum.':
      'Wi-Fi is gone. I stopped so that no mobile data is used.',
  'Bağlantı koptu. İnen kısım duruyor.':
      'The connection was lost. What has arrived is kept.',
  'Dosya şu an verilmiyor. Daha sonra yeniden dene.':
      'The file is not available right now. Try again later.',
  'Dosya bozuk indi ve silindi. Yeniden indir.':
      'The file arrived damaged and was deleted. Download it again.',
  'İndirme başlatılamadı':
      'The download could not start',
  'Qwen\'i indir':
      'Download Qwen',
  'Qwen, telefonun içinde çalışan küçük bir dil modeli. "Merdivenlerde ışık yanmıyor" gibi dolaylı sözleri onunla anlarım.\n\n507 MB iner ve o kadar yer kaplar. Bir kez iner, sonra internetsiz çalışır, güncellemede yeniden inmez.\n\nDosya huggingface.co adresinden gelir. Söylediklerin oraya gitmez.':
      'Qwen is a small language model that runs inside the phone. With it I understand indirect sentences such as "Merdivenlerde ışık yanmıyor" (the stairs are dark).\n\nIt downloads 507 MB and takes that much space. It comes once, then works without the internet, and updates do not fetch it again.\n\nThe file comes from huggingface.co. What you say is not sent there.',
  'Şu an mobil veri ya da sınırlı bir bağlantı kullanıyorsun.':
      'You are using mobile data or a limited connection right now.',
  'Yine de indir':
      'Download anyway',
  'Dolaylı sözlerini de anlayayım mı?':
      'Shall I understand indirect sentences too?',
  'Bunun için bir kez 507 MB indirmem gerekiyor.':
      'For that I have to download 507 MB once.',
  'Şimdi değil':
      'Not now',
  'Qwen silinsin mi?':
      'Delete Qwen?',
  '507 MB yer açılır. Öğrettiğin sözler kalır, ama dolaylı sözlerini anlayamam. Yeniden indirebilirsin.':
      'This frees 507 MB. The phrases you taught stay, but I will not understand indirect sentences. You can download it again.',
  'Bunun için Qwen gerekiyor. Ayarlar sayfasından indirebilirsin.':
      'This needs Qwen. You can download it in the settings.',
};
