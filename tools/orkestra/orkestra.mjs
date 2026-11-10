#!/usr/bin/env node
/**
 * Orkestra — Claude (şef + test) için ucuz model işçileri: DeepSeek ve GLM.
 *
 *   node orkestra.mjs kur                 Masaüstündeki api dosyasından anahtarları alır, modelleri dener
 *   node orkestra.mjs calistir [id ...]   Bekleyen görevleri (gorevler/*.json) modellere gönderir
 *   node orkestra.mjs durum               Görev durumları ve toplam harcama
 *
 * Güvenlik: anahtarlar sadece %USERPROFILE%\.orkestra\anahtarlar.json içinde tutulur,
 * hiçbir zaman ekrana tam yazılmaz, git'e girmez. Modeller projeye DOĞRUDAN yazamaz:
 * çıktıları sonuclar/<id>/ altına düşer; şef inceleyip onaylarsa projeye alınır.
 * Bağımlılık yok (Node 18+ yerleşik fetch).
 */
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const KOK = path.dirname(fileURLToPath(import.meta.url));
const AYAR = JSON.parse(fs.readFileSync(path.join(KOK, 'modeller.json'), 'utf8'));
const EV = process.env.ORKESTRA_HOME || path.join(os.homedir(), '.orkestra');
const ANAHTAR_DOSYASI = path.join(EV, 'anahtarlar.json');
const SECIM_DOSYASI = path.join(EV, 'secimler.json');
const GOREV_DIR = path.join(KOK, 'gorevler');
const SONUC_DIR = path.join(KOK, 'sonuclar');
const MALIYET = path.join(SONUC_DIR, 'maliyet.jsonl');
const REPOLAR = process.env.ORKESTRA_REPOLAR ? JSON.parse(process.env.ORKESTRA_REPOLAR) : AYAR.repolar;

const renk = (k, s) => (process.stdout.isTTY ? `\x1b[${k}m${s}\x1b[0m` : s);
const ok = (s) => console.log(renk(32, '✔ ') + s);
const uyari = (s) => console.log(renk(33, '! ') + s);
const hata = (s) => console.log(renk(31, '✖ ') + s);
const maske = (k) => (k.length <= 10 ? '***' : `${k.slice(0, 4)}…${k.slice(-4)}`);

/* ---------------- anahtarlar ---------------- */

function apiDosyasiBul() {
  if (process.env.ORKESTRA_API_DOSYASI) return process.env.ORKESTRA_API_DOSYASI;
  const masaustleri = process.env.ORKESTRA_DESKTOP
    ? [process.env.ORKESTRA_DESKTOP]
    : ['Desktop', 'Masaüstü', path.join('OneDrive', 'Desktop'), path.join('OneDrive', 'Masaüstü')].map((d) => path.join(os.homedir(), d));
  for (const d of masaustleri) {
    if (!fs.existsSync(d)) continue;
    const aday = fs.readdirSync(d).filter((f) => /^api/i.test(f) && /(\.txt)?$/i.test(f) && fs.statSync(path.join(d, f)).isFile());
    aday.sort((a, b) => a.length - b.length);
    if (aday.length) return path.join(d, aday[0]);
  }
  return null;
}

/** Metinden anahtarları çıkarır: etiket varsa (deepseek/glm/zhipu/z.ai) onu, yoksa biçimi kullanır. */
export function anahtarlariAyikla(metin) {
  const sonuc = {};
  const satirlar = metin.split(/\r?\n/);
  let bekleyenEtiket = null;
  for (const satir of satirlar) {
    const kucuk = satir.toLowerCase();
    let etiket = null;
    if (/deep\s*seek/.test(kucuk)) etiket = 'deepseek';
    else if (/glm|zhipu|z\.ai|bigmodel|zai/.test(kucuk)) etiket = 'glm';
    else if (/nvidia|nvapi|nemotron|\bnim\b/.test(kucuk)) etiket = 'nvidia';
    const jetonlar = satir.match(/[A-Za-z0-9_\-]{20,}(?:\.[A-Za-z0-9_\-]{8,})?/g) || [];
    const anahtarlar = jetonlar.filter((j) => !/^(https?|deepseek|bigmodel)/i.test(j));
    if (!anahtarlar.length) {
      if (etiket) bekleyenEtiket = etiket; // etiket bir satırda, anahtar alt satırda olabilir
      continue;
    }
    for (const a of anahtarlar) {
      let tur = etiket || bekleyenEtiket;
      if (!tur) tur = a.startsWith('nvapi-') ? 'nvidia' : a.startsWith('sk-') ? 'deepseek' : a.includes('.') ? 'glm' : null;
      if (tur && !sonuc[tur]) sonuc[tur] = a;
    }
    bekleyenEtiket = null;
  }
  return sonuc;
}

function anahtarAdlari(anahtarlar, saglayici) {
  const ad = AYAR.saglayicilar[saglayici].anahtar;
  return (Array.isArray(ad) ? ad : [ad]).filter((a) => anahtarlar[a]);
}

function anahtarlariOku() {
  if (!fs.existsSync(ANAHTAR_DOSYASI)) throw new Error('Önce kurulum: orkestra kur');
  return JSON.parse(fs.readFileSync(ANAHTAR_DOSYASI, 'utf8'));
}

/* ---------------- API çağrısı ---------------- */

function tabanlar(saglayici) {
  const env = process.env[`ORKESTRA_TABAN_${saglayici.toUpperCase()}`];
  return env ? [env] : AYAR.saglayicilar[saglayici].taban;
}

const bekle = (ms) => new Promise((r) => setTimeout(r, ms));

/**
 * Modele istek atar. Cevap AKIŞ (stream) olarak alınır: sunucu başlıkları hemen gönderir,
 * metin parça parça gelir. Böylece büyük dosya yazan modeller Node'un 300 sn'lik
 * "başlık bekleme" sınırına (UND_ERR_HEADERS_TIMEOUT) takılmaz.
 * Zaman aşımı iki türlü: bosta_sn boyunca hiç parça gelmezse, ya da toplam zaman_asimi_sn dolarsa.
 * Sağlayıcı akışı desteklemeyip düz JSON dönerse o da okunur.
 */
export async function sohbet({ taban, anahtar, model, mesajlar, maxCikti = 4000, deneme: denemeSayisi }) {
  const { zaman_asimi_sn } = AYAR.sinirlar;
  const bosta_sn = AYAR.sinirlar.bosta_sn || 180;
  const yeniden_deneme = denemeSayisi || AYAR.sinirlar.yeniden_deneme;
  let kullanimIste = true;
  let sonHata;
  for (let deneme = 1; deneme <= yeniden_deneme; deneme++) {
    const ctrl = new AbortController();
    let neden = '';
    const toplam = setTimeout(() => { neden = 'toplam'; ctrl.abort(); }, zaman_asimi_sn * 1000);
    let bosta;
    const canli = () => {
      clearTimeout(bosta);
      bosta = setTimeout(() => { neden = 'bosta'; ctrl.abort(); }, bosta_sn * 1000);
    };
    canli();
    try {
      const govdeIstek = { model, messages: mesajlar, max_tokens: maxCikti, temperature: 0.2, stream: true };
      if (kullanimIste) govdeIstek.stream_options = { include_usage: true };
      const yanit = await fetch(`${taban.replace(/\/$/, '')}/chat/completions`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', Accept: 'text/event-stream', Authorization: `Bearer ${anahtar}` },
        body: JSON.stringify(govdeIstek),
        signal: ctrl.signal,
      });
      canli();
      if (yanit.status === 429 || yanit.status >= 500) {
        const govde = await yanit.text();
        sonHata = new Error(`HTTP ${yanit.status}: ${govde.slice(0, 200)}`);
        await bekle(2000 * deneme * deneme);
        continue;
      }
      if (!yanit.ok) {
        const govde = await yanit.text();
        // Bazı sağlayıcılar stream_options'ı tanımıyor: bir kez onsuz dene (deneme hakkı yemez)
        if (kullanimIste && yanit.status === 400 && /stream_options|include_usage/i.test(govde)) {
          kullanimIste = false;
          deneme--;
          continue;
        }
        const e = new Error(`HTTP ${yanit.status}: ${govde.slice(0, 300)}`);
        e.kalici = true;
        throw e;
      }

      const tur = yanit.headers.get('content-type') || '';
      if (!tur.includes('event-stream')) {
        // Akış desteklenmiyor: düz JSON
        const veri = JSON.parse(await yanit.text());
        return {
          metin: veri.choices?.[0]?.message?.content ?? '',
          dusunce: veri.choices?.[0]?.message?.reasoning_content ?? '',
          bitis: veri.choices?.[0]?.finish_reason,
          girdi: veri.usage?.prompt_tokens ?? 0,
          cikti: veri.usage?.completion_tokens ?? 0,
          onbellek: veri.usage?.prompt_cache_hit_tokens ?? veri.usage?.prompt_tokens_details?.cached_tokens ?? 0,
          model: veri.model || model,
        };
      }

      const cozucu = new TextDecoder();
      let tampon = '';
      let metin = '';
      let dusunce = '';
      let bitis;
      let kullanim;
      let gercekModel = model;
      let bitti = false;
      const satirIsle = (satir) => {
        satir = satir.trim();
        if (!satir.startsWith('data:')) return;
        const veri = satir.slice(5).trim();
        if (veri === '[DONE]') { bitti = true; return; }
        let p;
        try { p = JSON.parse(veri); } catch { return; }
        if (p.error) {
          const e = new Error(`Akış hatası: ${JSON.stringify(p.error).slice(0, 300)}`);
          throw e;
        }
        if (p.model) gercekModel = p.model;
        if (p.usage) kullanim = p.usage;
        const c = p.choices?.[0];
        if (c?.delta?.content) metin += c.delta.content;
        const d = c?.delta?.reasoning_content ?? c?.delta?.reasoning;
        if (d) dusunce += d;
        if (c?.finish_reason) bitis = c.finish_reason;
      };
      for await (const parca of yanit.body) {
        canli();
        tampon += cozucu.decode(parca, { stream: true });
        let i;
        while ((i = tampon.indexOf('\n')) >= 0) {
          satirIsle(tampon.slice(0, i));
          tampon = tampon.slice(i + 1);
        }
        if (bitti) break;
      }
      if (tampon) satirIsle(tampon);
      if (!metin && !bitis) throw new Error('Boş akış: model hiç metin göndermedi');
      return {
        metin,
        dusunce,
        bitis,
        girdi: kullanim?.prompt_tokens ?? 0,
        cikti: kullanim?.completion_tokens ?? 0,
        onbellek: kullanim?.prompt_cache_hit_tokens ?? kullanim?.prompt_tokens_details?.cached_tokens ?? 0,
        model: gercekModel,
      };
    } catch (e) {
      if (e.kalici) throw e;
      if (e.name === 'AbortError') {
        sonHata = new Error(neden === 'bosta' ? `Zaman aşımı: ${bosta_sn} sn boyunca modelden ses gelmedi` : `Zaman aşımı: toplam ${zaman_asimi_sn} sn doldu`);
      } else if (e.message?.startsWith('Akış hatası') || e.message?.startsWith('Boş akış')) {
        sonHata = e;
      } else {
        sonHata = new Error(`Bağlantı hatası: ${e.cause?.code || e.cause?.message || e.message}`);
      }
      await bekle(2000 * deneme);
    } finally {
      clearTimeout(toplam);
      clearTimeout(bosta);
    }
  }
  throw sonHata;
}

/* ---------------- kur ---------------- */

const listelenen = new Set();
async function modelleriListele(taban, anahtar, anahtarAdi = '') {
  if (listelenen.has(taban + anahtarAdi)) return;
  listelenen.add(taban + anahtarAdi);
  try {
    const r = await fetch(`${taban.replace(/\/$/, '')}/models`, { headers: { Authorization: `Bearer ${anahtar}` } });
    const v = await r.json();
    const idler = (v.data || []).map((x) => x.id);
    if (idler.length) console.log(`      "${anahtarAdi}" anahtarının görebildiği modeller: ${idler.join(', ')}`);
  } catch {
    /* liste alınamadıysa sessiz geç */
  }
}

async function kur() {
  const dosya = apiDosyasiBul();
  if (!dosya) {
    hata('Masaüstünde "api" ile başlayan metin dosyası bulunamadı.');
    console.log('  ORKESTRA_API_DOSYASI=C:\\yol\\api.txt ile yolu verebilirsin.');
    process.exit(1);
  }
  const hamMetin = fs.readFileSync(dosya, 'utf8');
  const bulunan = anahtarlariAyikla(hamMetin);
  console.log(`Dosya: ${dosya}`);
  console.log('Dosyanın yapısı (uzun değerler gizli):');
  for (const s of hamMetin.split(/\r?\n/).slice(0, 30)) {
    if (!s.trim()) continue;
    console.log('   ' + s.replace(/[A-Za-z0-9_\-.]{16,}/g, (m) => `<${m.length} karakter, "${m.slice(0, 3)}…">`).slice(0, 140));
  }
  const bicim = (k) => `${k.length} karakter${k.startsWith('sk-') ? ', sk- ile başlıyor' : ''}${k.includes('.') ? ', nokta içeriyor' : ''}`;
  for (const t of ['deepseek', 'glm', 'nvidia']) {
    if (bulunan[t]) ok(`${t} anahtarı bulundu (${maske(bulunan[t])} · ${bicim(bulunan[t])})`);
    else uyari(`${t} anahtarı bulunamadı — dosyada "${t}: ANAHTAR" şeklinde yazabilirsin`);
  }
  if (!bulunan.deepseek && !bulunan.glm && !bulunan.nvidia) process.exit(1);

  fs.mkdirSync(EV, { recursive: true });
  fs.writeFileSync(ANAHTAR_DOSYASI, JSON.stringify(bulunan, null, 2), { mode: 0o600 });
  ok(`Anahtarlar kaydedildi: ${ANAHTAR_DOSYASI} (proje klasörlerinin dışında)`);

  const secim = {};
  const test = [{ role: 'user', content: 'Sadece "tamam" yaz.' }];
  for (const [ad, m] of Object.entries(AYAR.modeller)) {
    // Modelin etiketine uyan anahtar önce denenir (EVREN'de her anahtar kendi modeline açık olabilir)
    const adlar = anahtarAdlari(bulunan, m.saglayici).sort((a, b) => (ad.startsWith(b === 'deepseek' ? 'ds' : b) ? 1 : 0) - (ad.startsWith(a === 'deepseek' ? 'ds' : a) ? 1 : 0));
    if (!adlar.length) continue;
    let bulundu = false;
    const hatalar = [];
    dongu: for (const taban of tabanlar(m.saglayici)) {
      for (const anahtarAdi of adlar) {
        for (const model of m.aday) {
          try {
            const r = await sohbet({ taban, anahtar: bulunan[anahtarAdi], model, mesajlar: test, maxCikti: 10, deneme: 1 });
            secim[ad] = { taban, model: r.model || model, anahtar: anahtarAdi };
            ok(`${ad.padEnd(10)} → ${model} (${new URL(taban).host}, "${anahtarAdi}" anahtarı)`);
            bulundu = true;
            break dongu;
          } catch (e) {
            hatalar.push(`"${anahtarAdi}" anahtarı / ${model}: ${String(e.message).replace(/\s+/g, ' ').slice(0, 150)}`);
            if (/\b401\b/.test(e.message)) break; // anahtar bu adreste geçersiz → sonraki anahtar
          }
        }
      }
    }
    if (!bulundu) {
      uyari(`${ad.padEnd(10)} → erişim yok (anahtarların bu modele izni yok ya da model adı farklı)`);
      for (const h of [...new Set(hatalar)].slice(0, 2)) console.log(`      ${h}`);
      for (const a of adlar) await modelleriListele(tabanlar(m.saglayici)[0], bulunan[a], a);
    }
  }
  fs.writeFileSync(SECIM_DOSYASI, JSON.stringify(secim, null, 2));
  // Şefin okuyabilmesi için anahtarsız durum dosyası (proje içinde, git'e girmez)
  fs.mkdirSync(SONUC_DIR, { recursive: true });
  const durumModeller = Object.fromEntries(Object.keys(AYAR.modeller).map((ad) => [ad, secim[ad] ? `${secim[ad].model} @ ${new URL(secim[ad].taban).host}` : 'YOK']));
  fs.writeFileSync(path.join(SONUC_DIR, 'kurulum.json'), JSON.stringify({ zaman: new Date().toISOString(), anahtar: { deepseek: !!bulunan.deepseek, glm: !!bulunan.glm }, modeller: durumModeller }, null, 2));
  if (!Object.keys(secim).length) {
    hata('Hiçbir model yanıt vermedi. İnternet, bakiye ve anahtarları kontrol et.');
    process.exit(1);
  }
  ok('Kurulum tamam. Görevler gelince: orkestra calistir');
}

/* ---------------- görevler ---------------- */

function gorevleriOku() {
  if (!fs.existsSync(GOREV_DIR)) return [];
  return fs
    .readdirSync(GOREV_DIR)
    .filter((f) => f.endsWith('.json'))
    .sort()
    .map((f) => {
      const yol = path.join(GOREV_DIR, f);
      return { yol, ...JSON.parse(fs.readFileSync(yol, 'utf8')) };
    });
}

function repoYolu(ref) {
  const m = /^(\w+):(.+)$/.exec(ref);
  if (!m || !REPOLAR[m[1]]) throw new Error(`Geçersiz yol "${ref}" — "backend:", "web:" ya da "app:" ile başlamalı`);
  const kok = path.resolve(REPOLAR[m[1]]);
  const tam = path.resolve(kok, m[2]);
  if (!tam.startsWith(kok)) throw new Error(`Repo dışına çıkan yol: ${ref}`);
  return { repo: m[1], goreli: m[2].replace(/\\/g, '/'), tam };
}

function baglamOlustur(liste = []) {
  const { baglam_dosya_max_kb, baglam_toplam_max_kb } = AYAR.sinirlar;
  let toplam = 0;
  const parcalar = [];
  for (const ref of liste) {
    const { tam } = repoYolu(ref);
    if (!fs.existsSync(tam)) {
      parcalar.push(`--- ${ref} (YOK — yeni dosya olacak)`);
      continue;
    }
    let icerik = fs.readFileSync(tam, 'utf8');
    if (icerik.length > baglam_dosya_max_kb * 1024) icerik = icerik.slice(0, baglam_dosya_max_kb * 1024) + '\n…(kesildi)';
    toplam += icerik.length;
    if (toplam > baglam_toplam_max_kb * 1024) throw new Error(`Bağlam ${baglam_toplam_max_kb} KB sınırını aşıyor; görevi böl`);
    parcalar.push(`--- ${ref}\n${icerik}`);
  }
  return parcalar.join('\n\n');
}

const SISTEM = `Sen deneyimli bir yazılım geliştiricisin ve bir ekipte çalışıyorsun. Görevi bir baş mühendis yazdı; çıktın otomatik testlerden ve kod incelemesinden geçecek.
Proje: kişisel bakım işletmeleri için QR'lı randevu sistemi. Backend: Spring Boot 3 / Java 17. Müşteri web: React 19 + Vite + TypeScript. İşletme uygulaması: Expo / React Native + TypeScript. Arayüz metinleri Türkçe.
KURALLAR:
1. Sadece istenen dosyaları değiştir/oluştur. İstenmeyen refactor, yorum temizliği, biçim değişikliği yapma.
2. Her dosyayı EKSİKSİZ yaz (kısaltma, "...", "aynı kalır" YOK).
3. Var olan stil, isimlendirme ve import yapısına uy. Yeni bağımlılık ekleme (görev izin vermedikçe).
4. Emin olmadığın bir şeyi uydurma; NOTLAR'a soru olarak yaz.
ÇIKTI BİÇİMİ (zorunlu):
Her dosya için:
=== DOSYA: <repo>:<yol> ===
<dosyanın tam içeriği>
=== SON ===
En sonda:
=== NOTLAR ===
<kısa açıklama, varsayımlar, açık sorular>
=== SON ===`;

function gorevMesaji(g) {
  const satir = (b, l) => (l?.length ? `\n${b}:\n${l.map((x) => `- ${x}`).join('\n')}` : '');
  let m = `GÖREV ${g.id}: ${g.baslik}\n\n${g.aciklama}`;
  m += satir('Değiştirilecek/oluşturulacak dosyalar', g.cikti);
  m += satir('Kurallar', g.kurallar);
  m += satir('Kabul kriterleri (testler bunları kontrol edecek)', g.kabul);
  if (g.geri_bildirim?.length) m += `\n\nÖNCEKİ DENEMEDE BULUNAN HATALAR — bunları düzelt:\n${g.geri_bildirim.map((x) => `- ${x}`).join('\n')}`;
  const baglam = baglamOlustur(g.baglam);
  if (baglam) m += `\n\nBAĞLAM DOSYALARI:\n${baglam}`;
  return m;
}

export function ciktiAyikla(metin) {
  const dosyalar = [];
  const re = /=== DOSYA: ([^\n]+?) ===\r?\n([\s\S]*?)\r?\n=== SON ===/g;
  let m;
  while ((m = re.exec(metin))) {
    let icerik = m[2];
    const cit = /^```[\w-]*\r?\n([\s\S]*?)\r?\n```\s*$/.exec(icerik.trim()); // model kod çiti eklediyse soy
    if (cit) icerik = cit[1];
    dosyalar.push({ ref: m[1].trim(), icerik: icerik.endsWith('\n') ? icerik : icerik + '\n' });
  }
  const notlar = /=== NOTLAR ===\r?\n([\s\S]*?)(?:\r?\n=== SON ===|$)/.exec(metin)?.[1]?.trim() ?? '';
  return { dosyalar, notlar };
}

function maliyetHesapla(modelAdi, girdi, cikti, onbellek) {
  const f = AYAR.modeller[modelAdi]?.fiyat;
  if (!f || f.girdi == null || f.cikti == null) return null;
  return ((girdi - onbellek) * f.girdi + onbellek * f.girdi * 0.1 + cikti * f.cikti) / 1e6;
}

async function gorevCalistir(g, anahtarlar, secimler) {
  // Görevde model yazmıyorsa ya da o model kurulu değilse varsayılana düş
  if ((!g.model || !secimler[g.model]) && AYAR.varsayilan && secimler[AYAR.varsayilan]) {
    if (g.model && g.model !== AYAR.varsayilan) uyari(`${g.id}: "${g.model}" kurulu değil → ${AYAR.varsayilan} ile çalışıyor`);
    g = { ...g, model: AYAR.varsayilan };
  }
  const s = secimler[g.model];
  if (!s) throw new Error(`"${g.model}" modeli kurulu değil (kur çıktısına bak). Seçenekler: ${Object.keys(secimler).join(', ')}`);
  const m = AYAR.modeller[g.model];
  const anahtar = anahtarlar[s.anahtar] ?? anahtarlar[anahtarAdlari(anahtarlar, m.saglayici)[0]];
  const deneme = (g.deneme || 0) + 1;
  const hedef = path.join(SONUC_DIR, g.id, `deneme-${deneme}`);
  fs.mkdirSync(hedef, { recursive: true });

  const mesaj = gorevMesaji(g);
  fs.writeFileSync(path.join(hedef, 'istek.md'), mesaj);
  const t0 = Date.now();
  const r = await sohbet({ taban: s.taban, anahtar, model: s.model, mesajlar: [{ role: 'system', content: SISTEM }, { role: 'user', content: mesaj }], maxCikti: g.max_cikti || m.max_cikti });
  fs.writeFileSync(path.join(hedef, 'yanit.md'), r.metin);
  if (r.dusunce) fs.writeFileSync(path.join(hedef, 'dusunce.md'), r.dusunce);

  const { dosyalar, notlar } = ciktiAyikla(r.metin);
  const izinli = new Set((g.cikti || []).map((x) => x.replace(/\\/g, '/')));
  const sorunlar = [];
  for (const d of dosyalar) {
    if (izinli.size && !izinli.has(d.ref)) {
      sorunlar.push(`İstenmeyen dosya atlandı: ${d.ref}`);
      continue;
    }
    let yer;
    try {
      yer = repoYolu(d.ref);
    } catch (e) {
      sorunlar.push(`Geçersiz yol reddedildi: ${d.ref}`);
      continue;
    }
    const yaz = path.join(hedef, 'dosyalar', yer.repo, yer.goreli);
    fs.mkdirSync(path.dirname(yaz), { recursive: true });
    fs.writeFileSync(yaz, d.icerik);
  }
  for (const beklenen of izinli) if (!dosyalar.some((d) => d.ref === beklenen)) sorunlar.push(`Beklenen dosya gelmedi: ${beklenen}`);
  if (!r.metin && r.dusunce) sorunlar.push(`Model bütün çıktıyı düşünmeye harcadı, kod yazmadı (dusunce.md, ${r.dusunce.length} karakter) — başka modele ver`);
  if (r.bitis === 'length') sorunlar.push('Yanıt uzunluk sınırında kesildi — görevi böl ya da max_cikti artır');
  if (/\.\.\.\s*$|\/\/ ?\.\.\.|aynı kalır|rest of (the )?code/im.test(dosyalar.map((d) => d.icerik).join('\n'))) sorunlar.push('Dosyada kısaltma işareti var ("..." / "aynı kalır") — eksik içerik olabilir');

  const maliyet = maliyetHesapla(g.model, r.girdi, r.cikti, r.onbellek);
  const ozet = {
    id: g.id, deneme, model: r.model, sure_sn: Math.round((Date.now() - t0) / 1000),
    girdi: r.girdi, cikti: r.cikti, onbellek: r.onbellek, maliyet_usd: maliyet,
    dosyalar: dosyalar.map((d) => d.ref), sorunlar, notlar, zaman: new Date().toISOString(),
  };
  fs.writeFileSync(path.join(hedef, 'ozet.json'), JSON.stringify(ozet, null, 2));
  fs.appendFileSync(MALIYET, JSON.stringify({ id: g.id, deneme, model: g.model, girdi: r.girdi, cikti: r.cikti, maliyet_usd: maliyet, zaman: ozet.zaman }) + '\n');

  const guncel = { ...g, deneme, durum: sorunlar.length ? 'sorunlu' : 'incelemede', son_sonuc: path.relative(KOK, hedef).replace(/\\/g, '/') };
  delete guncel.yol;
  fs.writeFileSync(g.yol, JSON.stringify(guncel, null, 2));
  return ozet;
}

async function calistir(idler) {
  const anahtarlar = anahtarlariOku();
  const secimler = fs.existsSync(SECIM_DOSYASI) ? JSON.parse(fs.readFileSync(SECIM_DOSYASI, 'utf8')) : {};
  fs.mkdirSync(SONUC_DIR, { recursive: true });
  const hepsi = gorevleriOku();
  const secilen = idler.length ? hepsi.filter((g) => idler.includes(g.id)) : hepsi.filter((g) => g.durum === 'bekliyor' || g.durum === 'tekrar');
  if (!secilen.length) {
    uyari('Çalıştırılacak görev yok (durumu "bekliyor" ya da "tekrar" olan).');
    return;
  }
  // Bağımlılık sırası: once alanı olanlar, bağımlı oldukları görev 'onaylandi' olmadan çalışmaz
  const onayli = new Set(hepsi.filter((g) => g.durum === 'onaylandi').map((g) => g.id));
  for (const g of secilen) {
    const eksik = (g.once || []).filter((x) => !onayli.has(x));
    if (eksik.length) {
      uyari(`${g.id} atlandı: önce ${eksik.join(', ')} onaylanmalı`);
      continue;
    }
    process.stdout.write(`→ ${g.id} [${g.model}] ${g.baslik} … `);
    try {
      const o = await gorevCalistir(g, anahtarlar, secimler);
      const para = o.maliyet_usd == null ? '' : ` · $${o.maliyet_usd.toFixed(4)}`;
      console.log(`${o.sure_sn}s · ${o.girdi}+${o.cikti} token${para}`);
      if (o.sorunlar.length) o.sorunlar.forEach((x) => uyari(`  ${x}`));
      else ok(`  ${o.dosyalar.length} dosya → sonuclar/${g.id}/deneme-${o.deneme}`);
    } catch (e) {
      console.log('');
      hata(`  ${e.message}`);
      const guncel = { ...g, durum: 'hata', hata: e.message };
      delete guncel.yol;
      fs.writeFileSync(g.yol, JSON.stringify(guncel, null, 2));
    }
  }
  console.log('\nBitti. Claude\'a "orkestra bitti" yaz; sonuçları inceleyip test edecek.');
}

function durum() {
  const gorevler = gorevleriOku();
  if (!gorevler.length) console.log('Görev yok.');
  for (const g of gorevler) console.log(`${(g.durum || '?').padEnd(11)} ${g.id.padEnd(14)} [${g.model}] ${g.baslik}${g.deneme ? ` (deneme ${g.deneme})` : ''}`);
  if (fs.existsSync(MALIYET)) {
    const satirlar = fs.readFileSync(MALIYET, 'utf8').trim().split('\n').filter(Boolean).map((l) => JSON.parse(l));
    const top = satirlar.reduce((a, s) => ({ g: a.g + s.girdi, c: a.c + s.cikti, u: a.u + (s.maliyet_usd || 0) }), { g: 0, c: 0, u: 0 });
    console.log(`\nToplam: ${satirlar.length} çağrı · ${top.g.toLocaleString('tr-TR')} girdi + ${top.c.toLocaleString('tr-TR')} çıktı token · ≈ $${top.u.toFixed(4)} (fiyatı bilinen modeller)`);
  }
}

/**
 * Nöbetçi: açık kaldığı sürece görev klasörünü izler; çalıştırılabilir görev belirince
 * kendiliğinden çalıştırır. Böylece her görev için orkestra.bat'a basmak gerekmez.
 * Durumunu nobetci-durum.txt dosyasına yazar (şef oradan canlı olup olmadığını görür).
 */
async function izle() {
  const durumDosyasi = path.join(path.dirname(fileURLToPath(import.meta.url)), 'nobetci-durum.txt');
  const yaz = (m) => fs.writeFileSync(durumDosyasi, `${new Date().toISOString()} ${m}\n`);
  console.log('Nöbetçi açık: yeni görev gelince kendiliğinden çalıştırılır. Kapatmak için bu pencereyi kapat.');
  for (;;) {
    let hazir = [];
    try {
      const hepsi = gorevleriOku();
      const onayli = new Set(hepsi.filter((g) => g.durum === 'onaylandi').map((g) => g.id));
      hazir = hepsi.filter((g) => (g.durum === 'bekliyor' || g.durum === 'tekrar') && (g.once || []).every((x) => onayli.has(x))).map((g) => g.id);
    } catch (e) {
      // Şef dosyayı yazarken yarım JSON okunabilir; bir sonraki turda düzelir
      yaz(`okuma hatasi: ${e.message}`);
    }
    if (hazir.length) {
      yaz(`calisiyor: ${hazir.join(', ')}`);
      try {
        await calistir(hazir);
      } catch (e) {
        hata(e.message);
      }
      yaz(`bitti: ${hazir.join(', ')}`);
    } else {
      yaz('bekliyor');
    }
    await new Promise((r) => setTimeout(r, 15000));
  }
}

/* ---------------- giriş ---------------- */

const [komut, ...arg] = process.argv.slice(2);
const calisan = process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url);
if (calisan) {
  // Çift tıklamada (argümansız): kurulum yoksa kur, varsa bekleyen görevleri çalıştır
  const varsayilan = komut ? komut : fs.existsSync(ANAHTAR_DOSYASI) ? 'calistir' : 'kur';
  const islem = { kur, calistir: () => calistir(arg), durum, izle }[varsayilan];
  if (!islem) {
    console.log('Kullanım: orkestra kur | orkestra calistir [görev-id ...] | orkestra durum | orkestra izle');
    process.exit(1);
  }
  Promise.resolve(islem()).catch((e) => {
    hata(e.message);
    process.exit(1);
  });
}
