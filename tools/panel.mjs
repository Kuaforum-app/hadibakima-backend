// Geçici berber paneli (komut satırı). Mobil uygulama bitene kadar gelen randevu isteklerini
// görmek, süreyi belirleyip onaylamak veya reddetmek için.
//
//   node tools/panel.mjs liste                  bugünden itibaren 14 gün (onay bekleyenler üstte)
//   node tools/panel.mjs onayla <id> <dk>       süreyi belirleyip onayla (dk en az 30)
//   node tools/panel.mjs reddet <id> [gerekçe]  isteği reddet; gerekçe müşteriye gösterilir
//   node tools/panel.mjs tamamla <id>           randevu tamamlandı
//   node tools/panel.mjs iptal <id>             onaylı randevuyu iptal et
//
// Giriş: varsayılan owner@demo.com / 123456. Değiştirmek için ortam değişkenleri:
//   PANEL_EMAIL, PANEL_PASSWORD, BASE_URL (varsayılan http://localhost:8080)

const BASE = process.env.BASE_URL ?? 'http://localhost:8080';
const EMAIL = process.env.PANEL_EMAIL ?? 'owner@demo.com';
const PASSWORD = process.env.PANEL_PASSWORD ?? '123456';
const [cmd, ...args] = process.argv.slice(2);

const pad = (n) => String(n).padStart(2, '0');
const iso = (d) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
const DAYS = ['Paz', 'Pzt', 'Sal', 'Çar', 'Per', 'Cum', 'Cmt'];
const LABEL = {
  PENDING: 'ONAY BEKLİYOR',
  CONFIRMED: 'onaylı',
  COMPLETED: 'tamamlandı',
  CANCELED: 'iptal',
  REJECTED: 'reddedildi',
  NO_SHOW: 'gelmedi',
};

async function api(method, path, token, body) {
  let res;
  try {
    res = await fetch(BASE + path, {
      method,
      headers: { ...(token ? { Authorization: `Bearer ${token}` } : {}), ...(body ? { 'Content-Type': 'application/json' } : {}) },
      body: body ? JSON.stringify(body) : undefined,
    });
  } catch {
    console.error(`Sunucuya ulaşılamadı: ${BASE} — backend çalışıyor mu?`);
    process.exit(2);
  }
  const text = await res.text();
  let data = null;
  try {
    data = text ? JSON.parse(text) : null;
  } catch {
    data = text;
  }
  if (!res.ok) {
    console.error(`Hata ${res.status}: ${data?.message ?? text}`);
    process.exit(1);
  }
  return data;
}

function when(a) {
  const d = new Date(a.startTime);
  const end = a.endTime.slice(11, 16);
  const range = a.status === 'PENDING' ? `${a.startTime.slice(11, 16)}?` : `${a.startTime.slice(11, 16)}-${end}`;
  return `${pad(d.getDate())}.${pad(d.getMonth() + 1)} ${DAYS[d.getDay()]} ${range}`;
}

function show(list) {
  if (list.length === 0) return console.log('Randevu yok.');
  const order = { PENDING: 0, CONFIRMED: 1 };
  const sorted = [...list].sort(
    (a, b) => (order[a.status] ?? 2) - (order[b.status] ?? 2) || a.startTime.localeCompare(b.startTime),
  );
  console.log('');
  for (const a of sorted) {
    const services = a.services.map((x) => x.name).join(', ');
    const hint = a.status === 'PENDING' ? `  → öneri ${a.suggestedDurationMinutes} dk` : '';
    console.log(
      `#${String(a.id).padEnd(4)} ${when(a).padEnd(17)} ${LABEL[a.status].padEnd(13)} ${a.customerName} ${a.customerPhone ?? ''}\n` +
        `       ${services} · ${a.staffName} · ${a.totalPrice} ₺${hint}`,
    );
  }
  const pending = list.filter((a) => a.status === 'PENDING').length;
  console.log(`\n${list.length} randevu, ${pending} onay bekliyor.`);
  if (pending) console.log('Onaylamak için:  node tools/panel.mjs onayla <id> <dk>');
}

if (!cmd || cmd === 'yardim' || cmd === '--help') {
  console.log(
    'Kullanım:\n  node tools/panel.mjs liste\n  node tools/panel.mjs onayla <id> <dk>\n  node tools/panel.mjs reddet <id> [gerekçe]\n  node tools/panel.mjs tamamla <id>\n  node tools/panel.mjs iptal <id>',
  );
  process.exit(0);
}

const auth = await api('POST', '/api/auth/login', null, { email: EMAIL, password: PASSWORD });
const token = auth.accessToken;

if (cmd === 'liste') {
  const from = new Date();
  const to = new Date();
  to.setDate(to.getDate() + 14);
  show(await api('GET', `/api/panel/appointments?from=${iso(from)}&to=${iso(to)}`, token));
} else if (cmd === 'onayla') {
  const [id, min] = args;
  if (!id || !min) {
    console.error('Kullanım: onayla <id> <dk>');
    process.exit(1);
  }
  const a = await api('PATCH', `/api/panel/appointments/${id}/approve`, token, { durationMinutes: Number(min) });
  console.log(`Onaylandı: #${a.id} ${when(a)} (${a.durationMinutes} dk) — ${a.customerName}`);
} else if (cmd === 'reddet') {
  const [id, ...reason] = args;
  if (!id) {
    console.error('Kullanım: reddet <id> [gerekçe]');
    process.exit(1);
  }
  const a = await api('PATCH', `/api/panel/appointments/${id}/reject`, token, { reason: reason.join(' ') || undefined });
  console.log(`Reddedildi: #${a.id} ${a.customerName}`);
} else if (cmd === 'tamamla' || cmd === 'iptal') {
  const [id] = args;
  if (!id) {
    console.error(`Kullanım: ${cmd} <id>`);
    process.exit(1);
  }
  const status = cmd === 'tamamla' ? 'COMPLETED' : 'CANCELED';
  const a = await api('PATCH', `/api/panel/appointments/${id}/status`, token, { status });
  console.log(`#${a.id} ${a.customerName}: ${LABEL[a.status]}`);
} else {
  console.error(`Bilinmeyen komut: ${cmd} (liste | onayla | reddet | tamamla | iptal)`);
  process.exit(1);
}
