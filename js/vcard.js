// .vcf (vCard) dosyasından kişi okur. iPhone: Kişiler > Listeler > "Tüm Kişiler"e basılı tut > Dışa Aktar.

function decodeQP(value) {
  const bytes = [];
  const s = value.replace(/=\r?\n/g, '');
  for (let i = 0; i < s.length; i++) {
    if (s[i] === '=' && /^[0-9A-Fa-f]{2}$/.test(s.substr(i + 1, 2))) {
      bytes.push(parseInt(s.substr(i + 1, 2), 16)); i += 2;
    } else bytes.push(...new TextEncoder().encode(s[i]));
  }
  return new TextDecoder('utf-8').decode(new Uint8Array(bytes));
}

function unescapeValue(v) {
  return v.replace(/\\n/gi, ' ').replace(/\\([,;\\])/g, '$1').trim();
}

export function parseVCards(text) {
  const lines = String(text).replace(/\r\n/g, '\n').replace(/\n[ \t]/g, '').split('\n');
  const out = [];
  let cur = null;
  for (const line of lines) {
    const idx = line.indexOf(':');
    if (idx < 0) continue;
    const head = line.slice(0, idx).replace(/^item\d+\./i, '');
    let value = line.slice(idx + 1);
    const [prop, ...params] = head.split(';');
    const P = prop.toUpperCase();
    const paramText = params.join(';').toUpperCase();
    if (paramText.includes('QUOTED-PRINTABLE')) value = decodeQP(value);
    if (P === 'BEGIN' && value.toUpperCase() === 'VCARD') { cur = { name: '', n: '', phones: [], email: '' }; continue; }
    if (!cur) continue;
    if (P === 'END') {
      const name = cur.name || cur.n;
      const cell = cur.phones.find((p) => p.cell) || cur.phones[0];
      if (name && (cell || cur.email)) out.push({ name, phone: cell ? cell.number : '', email: cur.email, aliases: [] });
      cur = null;
    } else if (P === 'FN') cur.name = unescapeValue(value);
    else if (P === 'N') {
      const [last = '', first = '', middle = ''] = value.split(';').map(unescapeValue);
      cur.n = [first, middle, last].filter(Boolean).join(' ');
    } else if (P === 'TEL') {
      const number = value.replace(/[^\d+]/g, '');
      if (number) cur.phones.push({ number, cell: /CELL|MOBILE|IPHONE/.test(paramText) });
    } else if (P === 'EMAIL' && !cur.email) cur.email = value.trim();
  }
  return out;
}
