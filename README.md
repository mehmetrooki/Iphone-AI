# Sesli Asistan (iPhone)

Sesinizle **arama yapan, mesaj hazırlayan, uygulama açan** ve **sizin konuşmanıza alışan** Türkçe bir asistan.
Tamamen ücretsizdir: App Store hesabı, abonelik, API anahtarı ya da bilgisayar gerekmez.

## Önce dürüst bir özet: neler mümkün, neler değil

Apple, iPhone'da uygulamaları birbirinden yalıtır. Bu, App Store'daki ücretli uygulamalar için de geçerlidir.

| İstek | Durum |
| --- | --- |
| Sesle arama başlatma | ✅ Yapıyor |
| Sesle SMS / WhatsApp / Telegram / e-posta yazma | ✅ Mesajı hazırlar; **son "Gönder" dokunuşu** sizde (isteğe bağlı kestirmeyle SMS'te o da kalkar) |
| Sesle uygulama açma, YouTube / Google / Spotify / Haritalar'da arama | ✅ Yapıyor |
| Peltek konuşmaya uyum | ✅ Ses eğitimi + düzeltmelerle öğrenir (aşağıda nasıl çalıştığı yazıyor) |
| Seçtiğim uygulama ve kişilerin bildirimlerini okuma | ⚠️ Hiçbir uygulama yapamaz; **iPhone'un kendi ayarıyla** ücretsiz yapılır (uygulamadaki **Bildirim** sekmesi adım adım anlatır) |
| Bütün uygulamaları otomatik tanıma | ❌ iPhone yüklü uygulama listesini vermez. 30'dan fazla yaygın uygulama hazır gelir, diğerlerini siz eklersiniz |
| Başka uygulamaların *içinde* işlem yapma (ör. Instagram'da beğenmek) | ❌ iPhone'da hiçbir uygulama yapamaz |
| Ekran kapalıyken / arka planda dinleme | ❌ Yalnızca uygulama açık ve ekrandayken dinler |

## Kurulum (yaklaşık 2 dakika)

### 1. Uygulamayı yayına alın (bir kez)

1. GitHub'da bu depoyu açın → **Settings → Pages**.
2. **Source**: *Deploy from a branch*. **Branch**: bu dalı seçin, klasör **/ (root)** → **Save**.
3. Bir iki dakika sonra adresiniz hazır olur: `https://<kullanıcı-adınız>.github.io/Iphone-AI/`

> GitHub Pages ücretsiz hesaplarda yalnızca **herkese açık (public)** depolarda çalışır.
> Depoda kişisel veri yoktur; kişileriniz yalnızca telefonunuzda saklanır.

### 2. iPhone'a ekleyin

1. iPhone'da **Safari** ile adresi açın.
2. **Paylaş** (kare ve yukarı ok) → **Ana Ekrana Ekle** → **Ekle**.
3. Mikrofona ilk dokunuşta çıkan izin sorularına **İzin Ver** deyin.

> **Mikrofon ana ekran simgesinden çalışmazsa:** iOS'un bazı sürümlerinde ses tanıma yalnızca Safari'nin içinde çalışır.
> O durumda simgeyi silip yeniden ekleyin ve ekleme ekranındaki **"Web Uygulaması Olarak Aç"** anahtarını kapatın
> (ya da adresi doğrudan Safari'de açıp yer imlerine ekleyin). Alttaki yazı kutusu ve klavyedeki mikrofon tuşu her durumda çalışır.

### 3. İlk kullanım

1. **Kişiler** → aramak / mesaj atmak istediğiniz kişileri ekleyin.
   Tüm rehber için: iPhone **Kişiler → Listeler → "Tüm Kişiler"e basılı tut → Dışa Aktar**, dosyayı kaydedin, uygulamada **Rehberden aktar (.vcf)** ile seçin.
2. **Ses Eğitimi** → 12 kısa cümleyi kendi doğal konuşmanızla okuyun.
3. **Asistan** → mikrofona dokunup konuşun.

## Söyleyebilecekleriniz

| Ne söylersiniz | Ne olur |
| --- | --- |
| "Annemi ara", "Ahmet Yılmaz'ı ara", "0555 123 45 67 ara" | Telefon araması |
| "Zeynep'i görüntülü ara" | FaceTime |
| "Ayşe'ye mesaj gönder, yarın geliyorum" | Mesajlar'da hazır mesaj |
| "WhatsApp'tan Ahmet'e yaz, neredesin" | WhatsApp'ta hazır mesaj |
| "Telegram'dan Burak'a geliyorum yaz" | Telegram'da hazır mesaj |
| "Zeynep'e e-posta gönder, rapor hazır" | Mail'de hazır e-posta |
| "Ayşe'ye mesaj yaz" → *"Ne yazayım?"* → mesajı söylersiniz | Adım adım |
| "Instagram'ı aç", "Fotoğrafları aç" | Uygulamayı açar |
| "YouTube'da kedi videoları ara", "Spotify'da Tarkan'ı çal", "internette hava durumu ara" | Arama |
| "Eczaneye yol tarifi ver", "Ankara'ya nasıl giderim" | Haritalar |
| "Saat kaç", "Bugün günlerden ne", "Yardım", "İptal" | Sesli yanıt |
| Kendi cümleniz (Ayarlar → Özel komutlar) | Bir Kestirme çalıştırır |

## “Loki” ile sesle çağırma (wake word)

Asistan sekmesindeki **“Loki” ile çağır** düğmesine bir kez dokunun. Artık mikrofona basmadan, sadece
**“Loki”** (ya da Ayarlar'dan değiştirdiğiniz kelime) deyip komutunuzu söyleyebilirsiniz:

- **“Loki, annemi ara”** → doğrudan yapar.
- Sadece **“Loki”** derseniz “Efendim?” diye sorar, sonra komutunuzu söylersiniz.

Peltek söyleyişlere toleranslıdır (“loti”, “noki” gibi duyulsa da tanır). Mikrofon sürekli açık kaldığı için
komutlar, her seferinde düğmeye basmaya göre **daha hızlı** yakalanır.

**Önemli sınır:** Bu yalnızca **uygulama açık ve ekrandayken** çalışır. iPhone, ekran kapandığında ya da başka
bir uygulamaya geçtiğinizde web uygulamalarının mikrofonunu kapatır — bu Apple'ın kuralıdır, aşılamaz. Yani
“ekran kapalıyken arka planda dinlesin” iPhone'da mümkün değil (bir bilgisayarda mümkün olurdu). Ekranın
kapanmaması için **Eller serbest** ayarı açıkken uygulama ekranı uyanık tutmaya çalışır.

## Daha iyi anlaması için

Sesi yazıya çeviren motor iPhone'un kendisidir; en zayıf halka budur. Doğruluğu artırmanın yolları:

1. **Ses Eğitimi** sekmesini tamamlayın ve yanlış anlaşılan cümlelerde **“Düzelt”**e dokunun — asistan sizin
   söyleyişinizi öğrenir.
2. Telefonunuzda varsa **Ayarlar → Erişilebilirlik → Siri → Atipik Konuşmayı Dinle**'yi açın; bu, iOS'un tanıma
   motorunu sizin konuşmanıza göre eğitir ve tüm uygulamaları etkiler.
3. **Akıllı yanıtlar (Gemini)** açıkken sorular zaten Gemini'ye gider; Gemini, biraz yanlış duyulmuş bir soruyu
   bile anlamda toparlar.

Daha da ileri bir doğruluk için sesin doğrudan Gemini'ye dinletildiği “akıllı tanıma” modu eklenebilir; bu daha
isabetli ama biraz daha yavaştır. İsterseniz sonraki adımda ekleyeb, gerçek telefonunuzda birlikte deneriz.

## Akıllı yanıtlar (Gemini) — Jarvis gibi

Varsayılan olarak asistan komutları (arama, mesaj, uygulama açma) telefonda, internetsiz ve ücretsiz çalışır.
İsterseniz, komut olmayan **her soruya** konuşarak cevap vermesi için Google Gemini'yi açabilirsiniz — tıpkı Jarvis gibi.

1. **Ayarlar → Akıllı yanıtlar (Gemini)** bölümüne gidin.
2. **Ücretsiz anahtar al**'a dokunup [aistudio.google.com/apikey](https://aistudio.google.com/apikey) adresinden
   ücretsiz bir API anahtarı oluşturun ve kutuya yapıştırın.
3. Artık "Yarın hava nasıl?", "Zeytinyağı neden faydalı?" gibi soruları da sorabilirsiniz.

- Anahtar ve sohbet **yalnızca telefonunuzda** saklanır; soru metniniz doğrudan Google'a gider (kişileriniz ve
  komutlarınız gönderilmez). Aradaki bir sunucumuz yoktur.
- Google ücretsiz kullanımda günlük bir sınır koyar; dolarsa bir süre sonra yeniden çalışır.
- Model adı zamanla değişebilir; uygulama uygun modeli Google'dan kendisi bulur, bir şey yapmanıza gerek yok.

Asistan emin değilse önce sorar ("Sezer aransın mı?"); "evet" ya da "hayır" demeniz yeterli.

## Peltek konuşmaya nasıl uyum sağlıyor?

Sesi yazıya çeviren kısım iPhone'un kendi motorudur ve değiştirilemez. Asistan onun **üstünde** öğrenir:

1. **Ses eğitimi:** Bildiği bir cümleyi okursunuz; motorun duyduğu ile cümlenin aslını harf harf karşılaştırır.
   Örneğin "sesli" yerine hep "tetli" duyuluyorsa, sizin için **t → s** karışmasını öğrenir.
2. **Eşleştirme:** Komut kelimelerini, kişi adlarını ve uygulama adlarını bu kişisel karışma tablosuyla arar.
   "Tezel'i ala" duyulsa bile rehberdeki "Sezer"i bulur ve "Sezer aransın mı?" diye sorar.
3. **Düzeltmeyle öğrenme:** Yanlış anlaşılan bir cümlenin altındaki **"Yanlış anlaşıldı mı? Düzelt"**e dokunup doğrusunu yazın;
   asistan o farktan da öğrenir. Aynı kelime iki kez aynı şekilde yanlış duyulmuşsa mesaj metinlerinde de otomatik düzeltir.

Yaygın peltek karışmaları (s↔t/f, z↔d, r↔l/y, ş/ç/j) eğitimden önce de hesaba katılır.

**Sınırı:** Komutlar ve adlar iyi düzelir; uzun serbest mesaj metinlerinin doğruluğu ise iPhone'un motoruna bağlıdır.
Bunu iyileştirmek için telefonunuzda varsa **Ayarlar → Erişilebilirlik → Siri → Atipik Konuşmayı Dinle**'yi açın.

## Bildirimleri okutma

Uygulamadaki **Bildirim** sekmesi adım adım anlatır. Özet:

- **Uygulama seçimi:** Ayarlar → Bildirimler → **Bildirimleri Seslendir** → listeden uygulamaları seçin.
  Kulaklıksız okuma için: Ayarlar → Erişilebilirlik → Siri → **Bildirimleri Hoparlörde Seslendir**.
- **Kişi seçimi:** Ayarlar → **Odak** → yeni bir odak → izin verilen **Kişiler** ve **Uygulamalar**'ı seçin.
- **Belirli kişiden SMS/iMessage:** Kestirmeler → Otomasyon → **Mesaj** → Gönderen → **Metni Seslendir**.

Menü adları iOS sürümüne göre biraz değişebilir; Ayarlar'ın üstündeki arama kutusunu kullanın.

## İsteğe bağlı: SMS'i dokunmadan gönderme

Kestirmeler uygulamasında şu kestirmeyi oluşturun (adı örneğin **Mesaj Gönder**):

1. **Metni Böl** → *Kestirme Girişi*, ayırıcı: *Yeni Satırlar*
2. **Listeden Öğe Al** → *İlk Öğe* (numara)
3. **Listeden Öğe Al** → *Son Öğe* (mesaj; girdi olarak 1. adımın sonucunu seçin)
4. **Mesaj Gönder** → mesaj: 3. adım, alıcı: 2. adım; ayrıntılarda **Çalışırken Göster** kapalı

Sonra uygulamada **Ayarlar → Mesajı dokunmadan gönderen kestirmenin adı** alanına aynı adı yazın.
Bu bölüm gerçek bir telefonda denenmedi; çalışmazsa alanı boşaltmanız yeterli.

## Gizlilik

- Kişiler, ses eğitimi ve ayarlar **yalnızca telefonunuzda** (Safari deposunda) durur. Sunucu yoktur, hesap yoktur.
- Ses tanıma ve seslendirme iPhone'un kendi özelliğidir; ses tanıma için Apple'ın dikte hizmeti kullanılabilir.
- Safari verilerini silerseniz kayıtlar gider: **Ayarlar → Verileriniz → Yedek al** ile yedekleyin.

## Bilinen sınırlar

- Bu sürüm masaüstü tarayıcıda, sahte bir ses tanıyıcıyla uçtan uca test edildi; **gerçek bir iPhone'da henüz denenmedi**.
- Safari bir uygulamayı açarken "Bu sayfayı … içinde aç?" diye sorabilir; bu Apple'ın güvenlik adımıdır.
- Uygulama otomatik açılmazsa yanıt balonundaki **▶ düğmesine** dokunun.
- Hazır uygulama listesindeki bazı açılış adresleri uygulama sürümüne göre değişmiş olabilir;
  çalışmayanı **Ayarlar → Uygulamalar**'dan doğru adresle ekleyebilirsiniz.

## Geliştirme

Derleme adımı ve bağımlılık yoktur; düz HTML / CSS / JavaScript.

```bash
npm start          # http://localhost:8080
npm test           # komut çözümleyici ve ses profili testleri
npm run test:e2e   # sahte tanıyıcıyla tarayıcı testi (Playwright gerekir)
```

| Dosya | Görevi |
| --- | --- |
| `js/nlu.js` | Türkçe komut çözümleyici |
| `js/fuzzy.js`, `js/profile.js` | Kişiye uyarlanan eşleştirme ve ses profili |
| `js/actions.js`, `js/apps.js` | Komutu açılacak adrese çevirme, uygulama listesi |
| `js/speech.js` | Ses tanıma ve seslendirme |
| `js/app.js` | Arayüz ve konuşma akışı |
