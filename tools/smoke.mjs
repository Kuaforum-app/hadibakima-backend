// Uçtan uca duman testi: ÇALIŞAN backend'e (PostgreSQL dahil) gerçek HTTP istekleri atar.
//
//   node tools/smoke.mjs                      -> http://localhost:8080
//   node tools/smoke.mjs http://192.168.1.20:8080
//
// Mevcut verilere dokunmaz: her çalıştırmada kendi "Smoke Salon" işletmesini kurar (hizmet + 2 berber),
// bütün adımları onun üzerinde dener, sonunda randevuları iptal edip test işletmelerini pasife alır.
// Yönetici: admin@randevu.app / admin12345 (farklıysa ADMIN_EMAIL ve ADMIN_PASSWORD ortam değişkenleri).

const BASE = process.argv[2] ?? process.env.BASE_URL ?? 'http://localhost:8080';
let SLUG = null; // hazırlık adımında kurulan test işletmesi
const ADMIN_EMAIL = process.env.ADMIN_EMAIL ?? 'admin@randevu.app';
const ADMIN_PASSWORD = process.env.ADMIN_PASSWORD ?? 'admin12345';

let passed = 0;
let failed = 0;
const s = {}; // adımlar arası paylaşılan durum

const pad = (n) => String(n).padStart(2, '0');
const iso = (d) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
const hm = (t) => t.slice(0, 5);
const rnd = () => String(Math.floor(Math.random() * 1e9)).padStart(9, '0');
const newPhone = () => '05' + rnd(); // 11 hane, 05 ile başlar -> backend 10 haneye çevirir
const norm = (p) => p.replace(/\D/g, '').replace(/^0/, '');

// 1x1 saydam PNG
const PNG = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==', 'base64');

async function call(method, path, { token, body, form } = {}) {
  const headers = {};
  if (token) headers.Authorization = `Bearer ${token}`;
  let payload;
  if (form) payload = form;
  else if (body !== undefined) {
    headers['Content-Type'] = 'application/json';
    payload = JSON.stringify(body);
  }
  let res;
  try {
    res = await fetch(BASE + path, { method, headers, body: payload });
  } catch {
    console.error(`\nSunucuya ulaşılamadı: ${BASE}\nBackend çalışıyor mu? (.\\mvnw.cmd spring-boot:run)`);
    process.exit(2);
  }
  const ct = res.headers.get('content-type') ?? '';
  let data = null;
  if (ct.includes('json')) data = await res.json().catch(() => null);
  else if (ct.startsWith('image/')) data = Buffer.from(await res.arrayBuffer());
  else data = await res.text().catch(() => null);
  return { status: res.status, data, ct };
}

function expect(cond, msg) {
  if (!cond) throw new Error(msg);
}
function expectStatus(r, status, what) {
  expect(r.status === status, `${what}: ${status} bekleniyordu, ${r.status} geldi → ${JSON.stringify(r.data)?.slice(0, 300)}`);
}
function need(v, what) {
  if (v === undefined || v === null) throw new Error(`${what} yok (önceki adım başarısız oldu)`);
  return v;
}

async function step(name, fn) {
  try {
    const note = await fn();
    passed++;
    console.log(`  ✓ ${name}${note ? '  — ' + note : ''}`);
  } catch (e) {
    failed++;
    console.log(`  ✗ ${name}\n      ${e.message}`);
  }
}

async function login(email, password) {
  const r = await call('POST', '/api/auth/login', { body: { email, password } });
  expectStatus(r, 200, `giriş (${email})`);
  return r.data;
}

console.log(`\nDuman testi → ${BASE}\n`);

// ---------------------------------------------------------------- vitrin + giriş

const run = Date.now().toString(36);
const OWNER = { email: `smoke.sahip.${run}@test.com`, password: 'smoke-sahip-1' };
const MEHMET = { email: `smoke.mehmet.${run}@test.com`, password: 'smoke-mehmet-1' };

await step('Hazırlık: test işletmesi + hizmet + 2 berber', async () => {
  const reg = await call('POST', '/api/auth/register-business', {
    body: { businessName: `Smoke Salon ${run}`, fullName: 'Duman Ahmet', email: OWNER.email, password: OWNER.password, phoneNumber: newPhone() },
  });
  expectStatus(reg, 201, 'test işletmesi kaydı');
  SLUG = reg.data.businessSlug;
  s.owner = reg.data.accessToken;
  if (!reg.data.businessPublished) {
    // E-posta doğrulaması açıksa test kodu okuyamaz: yönetici sayfayı yayına alır
    const a = await login(ADMIN_EMAIL, ADMIN_PASSWORD);
    const list = await call('GET', '/api/admin/businesses', { token: a.accessToken });
    const biz = list.data.find((x) => x.slug === SLUG);
    expectStatus(await call('PATCH', `/api/admin/businesses/${biz.id}`, { token: a.accessToken, body: { published: true } }), 200, 'yayına alma');
  }
  const svc = await call('POST', '/api/owner/services', { token: s.owner, body: { name: 'Saç Kesimi', price: 300, durationMinutes: 30 } });
  expectStatus(svc, 201, 'hizmet ekleme');
  // Pazar kapalı (Mehmet her gün çalışır)
  expectStatus(await call('PUT', '/api/owner/business', { token: s.owner, body: { closedDays: [7] } }), 200, 'kapalı gün');
  const m = await call('POST', '/api/owner/staff', {
    token: s.owner,
    body: { fullName: 'Duman Mehmet', email: MEHMET.email, password: MEHMET.password, title: 'Berber', serviceIds: [svc.data.id] },
  });
  expectStatus(m, 201, 'berber ekleme');
  return `${SLUG}: 1 hizmet, 2 berber`;
});

await step('Kısa ad (slug) değiştirilemez: basılı QR bozulmasın', async () => {
  const r = await call('PUT', '/api/owner/business', { token: need(s.owner, 'sahip'), body: { slug: `baska-ad-${run}` } });
  expectStatus(r, 400, 'slug değiştirme');
  const same = await call('PUT', '/api/owner/business', { token: s.owner, body: { slug: SLUG } });
  expectStatus(same, 200, 'aynı slug ile güncelleme');
  expectStatus(await call('GET', `/api/public/businesses/${SLUG}`), 200, 'eski adres');
});

await step('Web ana sayfası işletme listesi; gün durumu sebebi', async () => {
  const list = await call('GET', '/api/public/businesses');
  expectStatus(list, 200, 'işletme listesi');
  const me = list.data.find((x) => x.slug === need(SLUG, 'test işletmesi'));
  expect(me && me.name, 'test işletmesi listede yok');
  expect(!('phoneNumber' in me) && !('email' in me), 'listede kişisel veri olmamalı');
  const svc = await call('GET', `/api/public/businesses/${SLUG}`);
  const days = await call('GET', `/api/public/businesses/${SLUG}/availability/days?serviceIds=${svc.data.services[0].id}&days=14`);
  expectStatus(days, 200, 'gün listesi');
  const sunday = days.data.find((d) => new Date(d.date + 'T00:00:00').getDay() === 0);
  expect(sunday && sunday.available === false && sunday.reason === 'CLOSED', `Pazar CLOSED bekleniyordu: ${JSON.stringify(sunday)}`);
  const bad = days.data.find((d) => d.available ? d.reason !== null : !['FULL', 'CLOSED', 'ENDED', 'UNAVAILABLE'].includes(d.reason));
  expect(!bad, `tutarsız gün: ${JSON.stringify(bad)}`);
  return `${list.data.length} işletme`;
});

await step('İşletme vitrini (herkese açık)', async () => {
  const r = await call('GET', `/api/public/businesses/${need(SLUG, 'test işletmesi')}`);
  expectStatus(r, 200, 'vitrin');
  expect(r.data.services.length >= 1, 'hizmet yok');
  expect(r.data.staff.length >= 2, 'en az 2 berber bekleniyordu');
  expect(r.data.bookingOpen === true, 'bookingOpen=false (abonelik bitmiş olabilir)');
  s.biz = r.data;
  s.service = r.data.services.find((x) => x.name === 'Saç Kesimi') ?? r.data.services[0];
  return `${r.data.name}: ${r.data.services.length} hizmet, ${r.data.staff.length} berber`;
});

await step('Giriş: sahip, berber, yanlış şifre', async () => {
  const o = await login(OWNER.email, OWNER.password);
  expect(o.role === 'OWNER', `rol OWNER bekleniyordu: ${o.role}`);
  const m = await login(MEHMET.email, MEHMET.password);
  expect(m.role === 'STAFF', `rol STAFF bekleniyordu: ${m.role}`);
  const bad = await call('POST', '/api/auth/login', { body: { email: OWNER.email, password: 'yanlis' } });
  expectStatus(bad, 401, 'yanlış şifre');
  s.owner = o.accessToken;
  s.mehmet = m.accessToken;
  s.mehmetId = m.staffId;
});

// ---------------------------------------------------------------- müsaitlik

await step('Müsait gün ve 30 dk\'lık saatler', async () => {
  const svc = need(s.service, 'hizmet').id;
  const from = new Date();
  from.setDate(from.getDate() + 3); // 2 saat iptal kuralına takılmamak için ileri bir gün
  const days = await call('GET', `/api/public/businesses/${SLUG}/availability/days?serviceIds=${svc}&from=${iso(from)}&days=14`);
  expectStatus(days, 200, 'gün listesi');
  // Pazar kapalı: Sal-Cmt (JS: 2..6) bir gün seç
  // İki berberin de boş olduğu saati olan ilk günü seç (önceki denemelerden kalan randevular olabilir)
  const candidates = days.data.filter((d) => d.available && [2, 3, 4, 5, 6].includes(new Date(d.date + 'T00:00:00').getDay()));
  expect(candidates.length > 0, 'önümüzdeki 2 haftada Sal-Cmt arası boş gün bulunamadı');
  let day = null;
  let slots = null;
  for (const d of candidates) {
    const r = await call('GET', `/api/public/businesses/${SLUG}/availability?serviceIds=${svc}&date=${d.date}`);
    expectStatus(r, 200, 'saat listesi');
    day = d;
    slots = r;
    if (r.data.some((x) => x.staffIds.length >= 2)) break;
  }
  expect(slots.data.length >= 4, `en az 4 saat bekleniyordu: ${slots.data.length}`);
  const off = slots.data.filter((x) => !['00', '30'].includes(x.time.slice(3, 5)));
  expect(off.length === 0, `saatler 30 dk aralıkta olmalı, bozuk: ${off.map((x) => x.time).join(', ')}`);
  s.date = day.date;
  s.slots = slots.data;
  return `${day.date}: ${slots.data.length} saat (${hm(slots.data[0].time)} – ${hm(slots.data.at(-1).time)})`;
});

// ---------------------------------------------------------------- istek -> onay -> red

await step('Müşteri hesapsız randevu isteği gönderir → PENDING', async () => {
  const svc = need(s.service, 'hizmet').id;
  // İki berberin de boş olduğu ilk saat: biri onaylanınca "fark etmez" isteği hâlâ diğerine düşebilsin.
  // (Geliştirme veritabanında elle denenmiş randevular kalabilir; ilk saat dolu olabilir.)
  const both = need(s.slots, 'saatler').find((x) => x.staffIds.length >= 2);
  expect(both, 'iki berberin de boş olduğu bir saat bulunamadı');
  s.slotA = both.time;
  // "Fark etmez" isteğinde berberi sahip atar: onaylarken bu saatte boş olan ilk berber seçilecek
  s.staff1 = both.staffIds[0];
  s.phone1 = newPhone();
  const r = await call('POST', `/api/public/businesses/${SLUG}/appointments`, {
    body: {
      staffId: null,
      serviceIds: [svc],
      startTime: `${s.date}T${hm(s.slotA)}:00`,
      customerName: 'Duman Testi',
      customerPhone: s.phone1,
      note: 'smoke',
    },
  });
  expectStatus(r, 201, 'istek');
  expect(r.data.status === 'PENDING', `PENDING bekleniyordu: ${r.data.status}`);
  expect(r.data.manageToken, 'manageToken yok');
  expect(r.data.staffAssigned === false && r.data.staffName === null, `"fark etmez" isteğinde berber boş olmalı: ${r.data.staffName}`);
  s.req1 = r.data;
  return `berber: işletme seçecek, saat ${hm(s.slotA)}`;
});

await step('Berber panelinde istek görünür (süre önerisi 30\'un katı)', async () => {
  const r = await call('GET', `/api/panel/appointments?from=${s.date}&to=${s.date}`, { token: need(s.owner, 'sahip token') });
  expectStatus(r, 200, 'panel listesi');
  const a = r.data.find((x) => x.customerPhone === norm(need(s.phone1, 'telefon')));
  expect(a, 'gönderilen istek panelde yok');
  expect(a.status === 'PENDING', `PENDING bekleniyordu: ${a.status}`);
  expect(a.suggestedDurationMinutes >= 30 && a.suggestedDurationMinutes % 30 === 0, `öneri 30'un katı olmalı: ${a.suggestedDurationMinutes}`);
  expect(a.staffAssigned === false, 'istek "berber seçilmedi" olarak işaretli olmalı');
  s.id1 = a.id;
  return `id ${a.id}, öneri ${a.suggestedDurationMinutes} dk`;
});

await step('Sahip berberi atayıp süreyi belirler (60 dk) → CONFIRMED', async () => {
  const noStaff = await call('PATCH', `/api/panel/appointments/${need(s.id1, 'id')}/approve`, {
    token: s.owner,
    body: { durationMinutes: 60 },
  });
  expectStatus(noStaff, 400, 'berber seçmeden onay');
  const r = await call('PATCH', `/api/panel/appointments/${s.id1}/approve`, {
    token: s.owner,
    body: { durationMinutes: 60, staffId: need(s.staff1, 'berber') },
  });
  expectStatus(r, 200, 'onay');
  expect(r.data.status === 'CONFIRMED', `CONFIRMED bekleniyordu: ${r.data.status}`);
  const min = (new Date(r.data.endTime) - new Date(r.data.startTime)) / 60000;
  expect(min === 60, `süre 60 dk bekleniyordu: ${min}`);
  expect(r.data.staffId === s.staff1 && r.data.staffAssigned === true, 'seçilen berbere atanmalıydı');
  return `${r.data.staffName}, ${hm(r.data.startTime.slice(11))} – ${hm(r.data.endTime.slice(11))}`;
});

await step('Müşterinin randevu linki onayı gösterir', async () => {
  const r = await call('GET', `/api/public/appointments/${need(s.req1, 'istek').manageToken}`);
  expectStatus(r, 200, 'randevu linki');
  expect(r.data.status === 'CONFIRMED', `CONFIRMED bekleniyordu: ${r.data.status}`);
});

await step('Onaylı saat kapanır (aynı berbere ikinci istek → 409)', async () => {
  const r = await call('POST', `/api/public/businesses/${SLUG}/appointments`, {
    body: {
      staffId: need(s.staff1, 'berber'),
      serviceIds: [s.service.id],
      startTime: `${s.date}T${hm(s.slotA)}:00`,
      customerName: 'Duman Testi 2',
      customerPhone: newPhone(),
    },
  });
  expectStatus(r, 409, 'dolu saat');
});

await step('Bekleyen istek saati kapatmaz (o saatte başka boş berber varsa "fark etmez" isteği alınır)', async () => {
  s.phone2 = newPhone();
  const r = await call('POST', `/api/public/businesses/${SLUG}/appointments`, {
    body: {
      staffId: null,
      serviceIds: [s.service.id],
      startTime: `${s.date}T${hm(s.slotA)}:00`,
      customerName: 'Duman Testi 3',
      customerPhone: s.phone2,
    },
  });
  expectStatus(r, 201, 'ikinci istek');
  expect(r.data.staffAssigned === false, 'ikinci istek de sahibin atamasını beklemeli');
  s.req2 = r.data;
  return 'ikinci istek alındı, berberi sahip seçecek';
});

await step('Geçersiz onaylar reddedilir (20 dk → 400, çakışma → 409)', async () => {
  const list = await call('GET', `/api/panel/appointments?from=${s.date}&to=${s.date}`, { token: s.owner });
  const a = list.data.find((x) => x.customerPhone === norm(need(s.phone2, 'telefon 2')));
  expect(a, 'ikinci istek panelde yok');
  s.id2 = a.id;
  const short = await call('PATCH', `/api/panel/appointments/${a.id}/approve`, { token: s.owner, body: { durationMinutes: 20 } });
  expectStatus(short, 400, '20 dk');
  const clash = await call('PATCH', `/api/panel/appointments/${a.id}/approve`, {
    token: s.owner,
    body: { durationMinutes: 30, staffId: s.staff1 },
  });
  expectStatus(clash, 409, 'dolu berbere onay');
});

await step('Red: müşteri gerekçeyi linkinde görür', async () => {
  const r = await call('PATCH', `/api/panel/appointments/${need(s.id2, 'id2')}/reject`, {
    token: s.owner,
    body: { reason: 'Test: o saat dolu' },
  });
  expectStatus(r, 200, 'red');
  expect(r.data.status === 'REJECTED', `REJECTED bekleniyordu: ${r.data.status}`);
  const pub = await call('GET', `/api/public/appointments/${s.req2.manageToken}`);
  expect(pub.data.status === 'REJECTED' && pub.data.rejectReason === 'Test: o saat dolu', `müşteri tarafı: ${JSON.stringify(pub.data)}`);
});

// ---------------------------------------------------------------- taşıma, durum, müşteri iptali

await step('Taşıma: onaylı randevu başka saate alınır, müşteri linkinde yeni saat görünür', async () => {
  const id = need(s.id1, 'id1');
  const staff1 = need(s.staff1, 'berber');
  // Sondan başlayarak berberin boş olduğu, mevcut saatten farklı bir saat dene
  const candidates = [...need(s.slots, 'saatler')].reverse().filter((x) => x.staffIds.includes(staff1) && x.time !== s.slotA);
  for (const c of candidates) {
    const r = await call('PATCH', `/api/panel/appointments/${id}/reschedule`, {
      token: s.owner,
      body: { startTime: `${s.date}T${hm(c.time)}:00`, staffId: staff1 },
    });
    if (r.status === 409) continue;
    expectStatus(r, 200, 'taşıma');
    expect(hm(r.data.startTime.slice(11)) === hm(c.time), `yeni saat ${hm(c.time)} bekleniyordu: ${r.data.startTime}`);
    const min = (new Date(r.data.endTime) - new Date(r.data.startTime)) / 60000;
    expect(min === 60, `taşımada süre korunmalı (60): ${min}`);
    const pub = await call('GET', `/api/public/appointments/${s.req1.manageToken}`);
    expect(hm(pub.data.startTime.slice(11)) === hm(c.time), `müşteri linkinde yeni saat yok: ${pub.data.startTime}`);
    return `${hm(s.slotA)} → ${hm(c.time)}`;
  }
  throw new Error('taşıma için boş saat bulunamadı');
});

await step('Durum: saati gelmemiş randevu "tamamlandı/gelmedi" yapılamaz; geçersiz geçiş reddedilir', async () => {
  const id = need(s.id1, 'id1');
  const st = (status) => call('PATCH', `/api/panel/appointments/${id}/status`, { token: s.owner, body: { status } });
  // Duman testinin randevusu en az 3 gün ileride: henüz başlamadı (gerçek sunucuda saat sabitlenemez)
  expectStatus(await st('COMPLETED'), 400, 'gelecekteki randevuyu tamamlandı yapma');
  expectStatus(await st('NO_SHOW'), 400, 'gelecekteki randevuyu gelmedi yapma');
  expectStatus(await st('PENDING'), 400, 'CONFIRMED → PENDING');
  const pub = await call('GET', `/api/public/appointments/${s.req1.manageToken}`);
  expect(pub.data.status === 'CONFIRMED', `randevu onaylı kalmalı: ${pub.data.status}`);
});

await step('Müşteri linkten iptal eder; ikinci iptal reddedilir', async () => {
  const r = await call('POST', `/api/public/businesses/${SLUG}/appointments`, {
    body: {
      staffId: null,
      serviceIds: [need(s.service, 'hizmet').id],
      startTime: `${s.date}T${hm(need(s.slotA, 'saat'))}:00`,
      customerName: 'Duman İptal',
      customerPhone: newPhone(),
    },
  });
  expectStatus(r, 201, 'iptal edilecek istek');
  const c1 = await call('POST', `/api/public/appointments/${r.data.manageToken}/cancel`);
  expectStatus(c1, 200, 'müşteri iptali');
  expect(c1.data.status === 'CANCELED', `CANCELED bekleniyordu: ${c1.data.status}`);
  const c2 = await call('POST', `/api/public/appointments/${r.data.manageToken}/cancel`);
  expectStatus(c2, 400, 'ikinci iptal');
  const bad = await call('GET', '/api/public/appointments/olmayan-anahtar-123');
  expect(bad.status === 404 || bad.status === 400, `geçersiz link 404/400 bekleniyordu: ${bad.status}`);
});

// ---------------------------------------------------------------- manuel randevu, saat kapatma, tablo

await step('Berber manuel randevu ekler (kendi müşterisi) — süre zorunlu', async () => {
  const mehmetId = need(s.mehmetId, 'Mehmet id');
  const none = await call('POST', '/api/panel/appointments', {
    token: s.mehmet,
    body: { serviceIds: [s.service.id], startTime: `${s.date}T${hm(s.slotA)}:00`, customerName: 'X' },
  });
  expectStatus(none, 400, 'süresiz manuel randevu');
  // Mehmet'in boş olduğu bir saati sondan başlayarak dene
  const candidates = [...s.slots].reverse().filter((x) => x.staffIds.includes(mehmetId));
  expect(candidates.length > 0, 'Mehmet için boş saat bulunamadı');
  for (const c of candidates) {
    const r = await call('POST', '/api/panel/appointments', {
      token: s.mehmet,
      body: { serviceIds: [s.service.id], startTime: `${s.date}T${hm(c.time)}:00`, customerName: 'Manuel Müşteri', durationMinutes: 45 },
    });
    if (r.status === 409) continue;
    expectStatus(r, 201, 'manuel randevu');
    expect(r.data.status === 'CONFIRMED' && r.data.source === 'MANUAL', `CONFIRMED/MANUAL bekleniyordu: ${r.data.status}/${r.data.source}`);
    s.manualId = r.data.id;
    return `${hm(c.time)}, 45 dk`;
  }
  throw new Error('manuel randevu için çakışmasız saat bulunamadı');
});

await step('Çalışan saati işletme saatinin dışına taşamaz', async () => {
  const t = need(s.mehmet, 'Mehmet');
  const out = await call('PUT', '/api/panel/me', { token: t, body: { workStartTime: '06:00:00', workEndTime: '23:00:00', useBusinessHours: false } });
  expectStatus(out, 400, 'işletme saati dışı');
  const me = await call('GET', '/api/panel/me', { token: t });
  expect(me.data.business.workStartTime && me.data.business.workEndTime, `panel/me işletme saatini vermeli: ${JSON.stringify(me.data.business)}`);
  const inside = await call('PUT', '/api/panel/me', { token: t, body: { workStartTime: '10:00:00', workEndTime: '18:00:00', useBusinessHours: false } });
  expectStatus(inside, 200, 'işletme saati içi');
  // Sonraki adımlar etkilenmesin: işletme saatine geri dön
  expectStatus(await call('PUT', '/api/panel/me', { token: t, body: { useBusinessHours: true } }), 200, 'işletme saatine dönüş');
});

await step('Saat kapatma: kapalı aralık müsait saatlerden düşer', async () => {
  const block = await call('POST', '/api/panel/blocks', {
    token: s.mehmet,
    body: { startTime: `${s.date}T13:00:00`, endTime: `${s.date}T14:00:00`, reason: 'Öğle arası' },
  });
  expectStatus(block, 201, 'saat kapatma');
  const slots = await call(
    'GET',
    `/api/public/businesses/${SLUG}/availability?serviceIds=${s.service.id}&date=${s.date}&staffId=${s.mehmetId}`,
  );
  const times = slots.data.map((x) => hm(x.time));
  expect(!times.includes('13:00') && !times.includes('13:30'), `13:00-14:00 kapalı olmalı: ${times.join(' ')}`);
  const del = await call('DELETE', `/api/panel/blocks/${block.data.id}`, { token: s.mehmet });
  expectStatus(del, 204, 'kapalı saati silme');
});

await step('Yönetim tabloları (berber + sahip)', async () => {
  const mine = await call('GET', `/api/panel/dashboard?date=${s.date}`, { token: s.mehmet });
  expectStatus(mine, 200, 'berber tablosu');
  const all = await call('GET', `/api/owner/dashboard?date=${s.date}`, { token: s.owner });
  expectStatus(all, 200, 'sahip tablosu');
  expect(Array.isArray(all.data.staffSummaries) && all.data.staffSummaries.length >= 2, 'berber özeti bekleniyordu');
  return `o gün ${all.data.todayCount} randevu, doluluk %${all.data.occupancyPercent}`;
});

await step('QR kod PNG üretir', async () => {
  const r = await call('GET', '/api/owner/qr?size=300', { token: s.owner });
  expectStatus(r, 200, 'QR');
  expect(r.ct.startsWith('image/png'), `image/png bekleniyordu: ${r.ct}`);
  expect(Buffer.isBuffer(r.data) && r.data.subarray(1, 4).toString() === 'PNG', 'geçerli PNG değil');
  return `${r.data.length} bayt`;
});

// ---------------------------------------------------------------- davet, oturum yenileme

const JOINER = { email: `smoke.davet.${run}@test.com`, password: 'smoke-davet-1' };

await step('Çalışan daveti: sahip kod üretir, çalışan katılır; kod tek kullanımlık', async () => {
  const inv = await call('POST', '/api/owner/invites', { token: need(s.owner, 'sahip'), body: { fullName: 'Duman Davetli' } });
  expectStatus(inv, 201, 'davet oluşturma');
  expect(inv.data.code, 'davet kodu yok');
  const info = await call('GET', `/api/auth/invites/${inv.data.displayCode ?? inv.data.code}`);
  expectStatus(info, 200, 'davet bilgisi');
  expect(info.data.businessName === s.biz.name, `işletme adı yanlış: ${info.data.businessName}`);
  const join = await call('POST', '/api/auth/join', {
    body: { code: inv.data.code, fullName: 'Duman Davetli', email: JOINER.email, password: JOINER.password },
  });
  expectStatus(join, 201, 'katılım');
  expect(join.data.role === 'STAFF', `rol STAFF bekleniyordu: ${join.data.role}`);
  expect(join.data.businessSlug === SLUG, `yanlış işletmeye bağlandı: ${join.data.businessSlug}`);
  const reuse = await call('GET', `/api/auth/invites/${inv.data.code}`);
  expectStatus(reuse, 404, 'kullanılmış kod');
  const pub = await call('GET', `/api/public/businesses/${SLUG}`);
  expect(pub.data.staff.length >= 3, `vitrinde 3 çalışan bekleniyordu: ${pub.data.staff.length}`);
  s.joiner = join.data.accessToken;
  return `kod ${inv.data.displayCode ?? inv.data.code}`;
});

await step('Oturum yenileme: yenileme jetonu yeni erişim jetonu verir; erişim jetonu yerine geçmez', async () => {
  const o = await login(OWNER.email, OWNER.password);
  expect(o.refreshToken, 'girişte yenileme jetonu yok');
  const r = await call('POST', '/api/auth/refresh', { body: { refreshToken: o.refreshToken } });
  expectStatus(r, 200, 'yenileme');
  expect(r.data.accessToken, 'yeni erişim jetonu yok');
  const use = await call('GET', `/api/panel/dashboard?date=${s.date}`, { token: r.data.accessToken });
  expectStatus(use, 200, 'yeni jetonla istek');
  const wrong = await call('POST', '/api/auth/refresh', { body: { refreshToken: o.accessToken } });
  expectStatus(wrong, 400, 'erişim jetonuyla yenileme');
  const junk = await call('GET', '/api/panel/dashboard', { token: 'bozuk.jeton.degeri' });
  expectStatus(junk, 401, 'bozuk jeton');
});

// ---------------------------------------------------------------- kendi kaydı, medya, yönetici

const stamp = Date.now().toString(36);
const email = `smoke.${stamp}@test.com`;

await step('İşletme uygulamadan kendi kaydolur (deneme süresiyle)', async () => {
  const body = { businessName: `Smoke ${stamp}`, fullName: 'Duman Sahibi', email, password: 'smoke-sifre-1', phoneNumber: newPhone() };
  const r = await call('POST', '/api/auth/register-business', { body });
  expectStatus(r, 201, 'kayıt');
  expect(r.data.role === 'OWNER' && r.data.trial === true, `OWNER + trial bekleniyordu: ${r.data.role}/${r.data.trial}`);
  expect(r.data.subscriptionActive === true, 'abonelik aktif olmalı');
  const again = await call('POST', '/api/auth/register-business', { body });
  expectStatus(again, 409, 'aynı e-postayla ikinci kayıt');
  s.newOwner = r.data.accessToken;
  s.newSlug = r.data.businessSlug;
  if (r.data.emailVerified) {
    // E-posta doğrulaması kapalı (varsayılan): sayfa hemen yayında
    expect(r.data.businessPublished === true, 'doğrulama kapalıyken sayfa yayında olmalı');
    const open = await call('GET', `/api/public/businesses/${r.data.businessSlug}`);
    expectStatus(open, 200, 'yeni işletmenin sayfası');
    return `slug: ${r.data.businessSlug}, deneme bitişi ${r.data.subscriptionEndsAt}, e-posta doğrulaması kapalı`;
  }
  expect(r.data.businessPublished === false, 'doğrulanmamış kayıt yayında olmamalı');
  // E-posta doğrulanmadan müşteri sayfası kapalı
  const hidden = await call('GET', `/api/public/businesses/${r.data.businessSlug}`);
  expectStatus(hidden, 404, 'doğrulanmamış işletmenin sayfası');
  // Duman testi e-postadaki kodu okuyamaz: yönetici sayfayı elle yayına alır
  const a = await login(ADMIN_EMAIL, ADMIN_PASSWORD);
  const list = await call('GET', '/api/admin/businesses', { token: a.accessToken });
  const biz = list.data.find((b) => b.slug === r.data.businessSlug);
  const pub = await call('PATCH', `/api/admin/businesses/${biz.id}`, { token: a.accessToken, body: { published: true } });
  expectStatus(pub, 200, 'yönetici yayına alma');
  return `slug: ${r.data.businessSlug}, deneme bitişi ${r.data.subscriptionEndsAt}, doğrulama kodu sunucu günlüğünde`;
});

await step('Fotoğraf yükleme: herkese açık sayfada görünür; HTML yüklenemez', async () => {
  const form = new FormData();
  form.append('files', new Blob([PNG], { type: 'image/png' }), 'dukkan.png');
  const up = await call('POST', '/api/owner/business/media', { token: need(s.newOwner, 'yeni sahip'), form });
  expectStatus(up, 200, 'yükleme');
  expect(up.data.galleryImages.length === 1, 'galeride 1 fotoğraf bekleniyordu');
  const url = up.data.galleryImages[0];
  const file = await call('GET', url);
  expectStatus(file, 200, `dosya erişimi (${url})`);
  const pub = await call('GET', `/api/public/businesses/${s.newSlug}`);
  expect(pub.data.galleryImages.includes(url), 'herkese açık sayfada fotoğraf yok');
  const bad = new FormData();
  bad.append('files', new Blob(['<script>'], { type: 'text/html' }), 'x.html');
  const html = await call('POST', '/api/owner/business/media', { token: s.newOwner, form: bad });
  expectStatus(html, 400, 'HTML yükleme');
  s.mediaUrl = url;
  return url;
});

await step('Kiracı izolasyonu: başka işletmenin sahibi bu randevuyu göremez ve değiştiremez', async () => {
  const other = need(s.newOwner, 'ikinci işletme sahibi');
  const id = need(s.id1, 'id1');
  const list = await call('GET', `/api/panel/appointments?from=${s.date}&to=${s.date}`, { token: other });
  expectStatus(list, 200, 'ikinci işletmenin listesi');
  expect(!list.data.some((x) => x.id === id), 'başka işletmenin randevusu listede görünüyor');
  const change = await call('PATCH', `/api/panel/appointments/${id}/status`, { token: other, body: { status: 'CANCELED' } });
  expect(change.status === 404 || change.status === 403, `404/403 bekleniyordu: ${change.status}`);
  const move = await call('PATCH', `/api/panel/appointments/${id}/reschedule`, {
    token: other, body: { startTime: `${s.date}T${hm(s.slotA)}:00`, staffId: null },
  });
  expect(move.status === 404 || move.status === 403, `taşıma 404/403 bekleniyordu: ${move.status}`);
  const mine = await call('GET', `/api/public/appointments/${s.req1.manageToken}`);
  expect(mine.data.status === 'CONFIRMED', `randevu bozulmamalıydı: ${mine.data.status}`);
});

await step('Küçük resim: yüklenen fotoğrafın küçüğü üretilir, olmayan dosya 404', async () => {
  const url = need(s.mediaUrl, 'yüklenen fotoğraf');
  const thumb = url.replace(/^\/uploads\//, '/thumbs/');
  const r = await call('GET', thumb);
  expectStatus(r, 200, `küçük resim (${thumb})`);
  expect(r.ct.startsWith('image/'), `resim bekleniyordu: ${r.ct}`);
  const missing = await call('GET', thumb.replace(/[^/]+$/, '00000000-0000-0000-0000-000000000000.png'));
  expectStatus(missing, 404, 'olmayan dosya');
  return thumb;
});

await step('Yönetici: listeler, ödemeyi işler (1 yıl uzat), test işletmesini pasife alır', async () => {
  const a = await login(ADMIN_EMAIL, ADMIN_PASSWORD);
  expect(a.role === 'ADMIN', `rol ADMIN bekleniyordu: ${a.role}`);
  const list = await call('GET', '/api/admin/businesses', { token: a.accessToken });
  expectStatus(list, 200, 'işletme listesi');
  const biz = list.data.find((b) => b.slug === need(s.newSlug, 'slug'));
  expect(biz && biz.trial === true, 'yeni işletme deneme olarak listelenmeli');
  const ext = await call('PATCH', `/api/admin/businesses/${biz.id}`, { token: a.accessToken, body: { extendYears: 1 } });
  expectStatus(ext, 200, 'uzatma');
  expect(ext.data.trial === false, 'uzatınca deneme bitmeli');
  const off = await call('PATCH', `/api/admin/businesses/${biz.id}`, { token: a.accessToken, body: { active: false } });
  expectStatus(off, 200, 'pasife alma');
  const forbidden = await call('GET', '/api/admin/businesses', { token: s.owner });
  expectStatus(forbidden, 403, 'sahibin yönetici ucuna erişimi');
  return `${list.data.length} işletme, bitiş ${ext.data.subscriptionEndsAt}`;
});

// ---------------------------------------------------------------- hesap silme, abonelik bitişi

await step('Hesap silme: yanlış şifre reddedilir, silinen çalışan giriş yapamaz', async () => {
  const t = need(s.joiner, 'davetli çalışan');
  const bad = await call('POST', '/api/panel/me/delete-account', { token: t, body: { password: 'yanlis-sifre' } });
  expectStatus(bad, 400, 'yanlış şifreyle silme');
  const ok = await call('POST', '/api/panel/me/delete-account', { token: t, body: { password: JOINER.password } });
  expectStatus(ok, 204, 'hesap silme');
  const again = await call('POST', '/api/auth/login', { body: { email: JOINER.email, password: JOINER.password } });
  expectStatus(again, 401, 'silinen hesapla giriş');
  const old = await call('GET', `/api/panel/dashboard?date=${s.date}`, { token: t });
  expect(old.status === 401 || old.status === 403, `eski jeton geçersiz olmalı: ${old.status}`);
});

await step('Abonelik biterse müşteri randevu isteği gönderemez; uzatınca açılır', async () => {
  const a = await login(ADMIN_EMAIL, ADMIN_PASSWORD);
  const list = await call('GET', '/api/admin/businesses', { token: a.accessToken });
  const biz = list.data.find((x) => x.slug === need(SLUG, 'test işletmesi'));
  const yesterday = iso(new Date(Date.now() - 86400000));
  expectStatus(await call('PATCH', `/api/admin/businesses/${biz.id}`, { token: a.accessToken, body: { endsAt: yesterday } }), 200, 'bitişi düne çekme');
  const pub = await call('GET', `/api/public/businesses/${SLUG}`);
  expect(pub.status === 200 && pub.data.bookingOpen === false, `bookingOpen=false bekleniyordu: ${pub.status}/${pub.data?.bookingOpen}`);
  const r = await call('POST', `/api/public/businesses/${SLUG}/appointments`, {
    body: { staffId: null, serviceIds: [s.service.id], startTime: `${s.date}T${hm(s.slotA)}:00`, customerName: 'Duman Süre', customerPhone: newPhone() },
  });
  expectStatus(r, 403, 'süresi bitmiş işletmeye istek');
  expectStatus(await call('PATCH', `/api/admin/businesses/${biz.id}`, { token: a.accessToken, body: { extendYears: 1 } }), 200, 'yeniden uzatma');
  const back = await call('GET', `/api/public/businesses/${SLUG}`);
  expect(back.data.bookingOpen === true, 'uzatınca yeniden açılmalı');
});

// ---------------------------------------------------------------- temizlik

await step('Temizlik: test randevuları iptal edilir, test işletmeleri pasife alınır', async () => {
  if (s.req1) {
    const r = await call('POST', `/api/public/appointments/${s.req1.manageToken}/cancel`);
    expectStatus(r, 200, 'müşteri iptali');
    expect(r.data.status === 'CANCELED', `CANCELED bekleniyordu: ${r.data.status}`);
  }
  if (s.manualId) {
    const r = await call('PATCH', `/api/panel/appointments/${s.manualId}/status`, { token: s.mehmet, body: { status: 'CANCELED' } });
    expectStatus(r, 200, 'manuel randevu iptali');
  }
  if (SLUG) {
    // Test işletmesi müşteri tarafında görünmesin
    const a = await login(ADMIN_EMAIL, ADMIN_PASSWORD);
    const list = await call('GET', '/api/admin/businesses', { token: a.accessToken });
    const biz = list.data.find((x) => x.slug === SLUG);
    if (biz) expectStatus(await call('PATCH', `/api/admin/businesses/${biz.id}`, { token: a.accessToken, body: { active: false } }), 200, 'test işletmesini pasife alma');
  }
});

console.log(`\n${failed === 0 ? 'HEPSİ GEÇTİ' : 'BAŞARISIZ ADIM VAR'}: ${passed} geçti, ${failed} başarısız\n`);
process.exit(failed === 0 ? 0 : 1);
