// Çözümlenen komutu, iPhone'un açabileceği bir bağlantıya çevirir.

const enc = encodeURIComponent;

/** Türkiye biçimindeki numarayı uluslararası rakam dizisine çevirir: "0555 123 45 67" -> "905551234567" */
export function phoneIntl(phone, countryCode = '90') {
  const raw = String(phone || '').trim();
  const digits = raw.replace(/\D/g, '');
  if (!digits) return '';
  if (raw.startsWith('+')) return digits;
  if (digits.startsWith('00')) return digits.slice(2);
  if (digits.length === 11 && digits.startsWith('0')) return countryCode + digits.slice(1);
  if (digits.length === 10) return countryCode + digits;
  return digits;
}

/** tel: bağlantısı için numara (kısa numaralar — 112, 444.. — olduğu gibi kalır). */
export function dialable(phone, countryCode = '90') {
  const digits = String(phone || '').replace(/\D/g, '');
  if (digits.length < 10) return digits;
  return '+' + phoneIntl(phone, countryCode);
}

const SEARCH = {
  google: (q) => 'https://www.google.com/search?q=' + enc(q),
  youtube: (q) => 'https://www.youtube.com/results?search_query=' + enc(q),
  spotify: (q) => 'spotify:search:' + enc(q),
  maps: (q) => 'maps://?q=' + enc(q),
  appstore: (q) => 'itms-apps://search.itunes.apple.com/WebObjects/MZSearch.woa/wa/search?media=software&term=' + enc(q),
  wikipedia: (q) => 'https://tr.wikipedia.org/wiki/Special:Search?search=' + enc(q),
};
const PLATFORM_NAMES = {
  google: 'Google', youtube: 'YouTube', spotify: 'Spotify', maps: 'Haritalar', appstore: 'App Store', wikipedia: 'Vikipedi',
};
const PLATFORM_HOME = {
  google: 'https://www.google.com.tr/', youtube: 'youtube://', spotify: 'spotify://', maps: 'maps://',
  appstore: 'itms-apps://', wikipedia: 'https://tr.wikipedia.org/',
};

export function shortcutUrl(name, input) {
  let url = 'shortcuts://run-shortcut?name=' + enc(name);
  if (input) url += '&input=text&text=' + enc(input);
  return url;
}

/**
 * Dönen: { url, title, say } veya { error }
 *  title: düğmede görünen yazı, say: sesli yanıt
 */
export function buildAction(r, settings = {}) {
  const cc = settings.countryCode || '90';
  const c = r.contact;
  switch (r.intent) {
    case 'call': {
      const phone = r.number || (c && c.phone);
      const who = c ? c.name : r.number;
      if (!phone) return { error: `${who || 'Bu kişi'} için kayıtlı telefon numarası yok.` };
      if (r.channel === 'whatsapp') {
        return {
          url: 'whatsapp://send?phone=' + phoneIntl(phone, cc),
          title: `WhatsApp: ${who}`,
          say: `WhatsApp araması doğrudan başlatılamıyor. ${who} sohbetini açıyorum, arama tuşuna basın.`,
        };
      }
      if (r.video) {
        return { url: 'facetime://' + dialable(phone, cc), title: `Görüntülü ara: ${who}`, say: `${who} görüntülü aranıyor.` };
      }
      return { url: 'tel:' + dialable(phone, cc), title: `Ara: ${who}`, say: `${who} aranıyor.` };
    }
    case 'message': {
      if (!c || !c.phone) return { error: `${c ? c.name : 'Bu kişi'} için kayıtlı telefon numarası yok.` };
      const intl = phoneIntl(c.phone, cc);
      if (r.channel === 'whatsapp') {
        return {
          url: `whatsapp://send?phone=${intl}&text=${enc(r.body)}`,
          title: `WhatsApp mesajı: ${c.name}`,
          say: `${c.name} için WhatsApp mesajı hazır. Gönder tuşuna basın.`,
        };
      }
      if (r.channel === 'telegram') {
        return {
          url: `tg://resolve?phone=${intl}&text=${enc(r.body)}`,
          title: `Telegram mesajı: ${c.name}`,
          say: `${c.name} için Telegram mesajı hazır. Gönder tuşuna basın.`,
        };
      }
      if (settings.smsShortcut) {
        return {
          url: shortcutUrl(settings.smsShortcut, dialable(c.phone, cc) + '\n' + r.body),
          title: `Mesajı gönder: ${c.name}`,
          say: `${c.name} kişisine mesaj gönderiliyor.`,
        };
      }
      return {
        url: `sms:${dialable(c.phone, cc)}&body=${enc(r.body)}`,
        title: `Mesaj: ${c.name}`,
        say: `${c.name} için mesaj hazır. Gönder tuşuna basın.`,
      };
    }
    case 'email': {
      if (!c || !c.email) return { error: `${c ? c.name : 'Bu kişi'} için kayıtlı e-posta adresi yok.` };
      return {
        url: `mailto:${c.email}?body=${enc(r.body)}`,
        title: `E-posta: ${c.name}`,
        say: `${c.name} için e-posta hazır. Gönder tuşuna basın.`,
      };
    }
    case 'open':
      if (!r.app) return { error: `"${r.name}" uygulamasını tanımıyorum. Ayarlar bölümünden ekleyebilirsiniz.` };
      return { url: r.app.url, title: `Aç: ${r.app.name}`, say: `${r.app.name} açılıyor.` };
    case 'shortcut':
      return { url: shortcutUrl(r.name, r.input), title: `Kestirme: ${r.name}`, say: `${r.name} kestirmesi çalıştırılıyor.` };
    case 'custom': {
      const cmd = r.command;
      if (cmd.type === 'shortcut') {
        return { url: shortcutUrl(cmd.target, r.input), title: `Kestirme: ${cmd.target}`, say: `${cmd.phrase} çalıştırılıyor.` };
      }
      return { url: cmd.target.replace('{metin}', enc(r.input || '')), title: cmd.phrase, say: `${cmd.phrase} açılıyor.` };
    }
    case 'search': {
      const name = PLATFORM_NAMES[r.platform];
      if (!r.query) return { url: PLATFORM_HOME[r.platform], title: `Aç: ${name}`, say: `${name} açılıyor.` };
      return { url: SEARCH[r.platform](r.query), title: `${name}: ${r.query}`, say: `${name} üzerinde aranıyor: ${r.query}.` };
    }
    case 'directions':
      if (!r.destination) return { error: 'Nereye gitmek istediğinizi anlayamadım.' };
      return {
        url: 'maps://?daddr=' + enc(r.destination) + '&dirflg=d',
        title: `Yol tarifi: ${r.destination}`,
        say: `${r.destination} için yol tarifi açılıyor.`,
      };
    default:
      return { error: 'Bu komut için yapılacak bir işlem yok.' };
  }
}
