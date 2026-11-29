# Sesli Asistan — Android

iPhone'da mümkün olmayan özellikleri (seçtiğiniz uygulamaların bildirimlerini okuma, arka planda
"Loki" ile dinleme) gerçekten yapan native Android uygulaması. Ücretsizdir; APK'yı kurarsınız.

## APK nasıl indirilir

1. GitHub'da bu deponun **Actions** sekmesine girin.
2. En üstteki **Android APK** çalışmasını açın (yeşil tik).
3. Alttaki **Artifacts** bölümünden **SesliAsistan-debug-apk**'yı indirin (telefonunuzun tarayıcısından da olur).
4. Zip'ten çıkan `app-debug.apk`'yı telefonda açın. "Bilinmeyen kaynak" uyarısında bu tarayıcıya/dosya
   yöneticisine izin verip kurun.

## İlk kurulum (telefonda)

1. Uygulamayı açın; mikrofon, telefon, SMS ve rehber izinlerini verin.
2. **Ayarlar → Bildirim erişimi ver** → listeden "Sesli Asistan"a izin verin.
3. **Ayarlar → Okunacak uygulamalar**: WhatsApp, Mesajlar gibi okunmasını istediklerinizi seçin.
   İsterseniz "Yalnızca şu kişiler" kutusuna isim yazın (ör. Ahmet, Ayşe).
4. **Ayarlar → Pil optimizasyonundan çıkar**: "Loki" arka planda kesintisiz dinlesin diye.
5. İsterseniz **Ses Eğitimi** cümlelerini okuyun ve **Gemini anahtarı** ekleyin (akıllı yanıtlar için).

## Özellikler

- **Bildirim okuma:** Seçtiğiniz uygulamaların (ve istenirse yalnızca seçtiğiniz kişilerin) bildirimlerini sesli okur.
- **"Loki" ile çağırma:** Asistan ekranında düğmeyle açılır; arka planda/ekran kapalıyken de dinler.
- **Arama / mesaj:** "Annemi ara", "Ayşe'ye mesaj gönder…" — SMS'i doğrudan gönderir, WhatsApp sohbetini hazırlar.
- **Uygulama açma, arama:** "Instagram'ı aç", "YouTube'da … ara".
- **Peltek uyumu:** Ses eğitimi ve kişiselleşen bulanık eşleştirme.
- **Akıllı yanıtlar:** Gemini ile her soruya cevap (kendi ücretsiz anahtarınızla).

Veriler yalnızca telefonda tutulur. Bu bir hata ayıklama (debug) APK'sıdır; Play Store'a gerek yoktur.
