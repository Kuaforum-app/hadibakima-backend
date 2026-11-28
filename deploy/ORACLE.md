# HadiBakıma — Oracle Cloud (Always Free) kurulumu

`KURULUM.md` genel rehberdir. Bu dosya Oracle'a özel farkları anlatır; 5. adımdan sonra `KURULUM.md`'ye dönülür.

Ücretsiz kota (Kasım 2026): Ampere A1 (ARM) **2 OCPU / 12 GB RAM**, 200 GB disk. Bölge: **Germany Central (Frankfurt)** (hesap açılırken seçilir, değişmez).
Docker imajlarımız (eclipse-temurin, postgres:17-alpine, caddy) ARM'de de çalışır; ek ayar gerekmez.

## 1. Sanal makineyi aç

Oracle paneli → ☰ → **Compute → Instances → Create instance**

- **Name:** `hadibakima`
- **Image and shape → Edit:**
  - Image: **Canonical Ubuntu 24.04** (Change image)
  - Shape: **Ampere → VM.Standard.A1.Flex**, **2 OCPU, 12 GB**
- **Networking:** "Create new virtual cloud network" + "Create new public subnet", **Assign a public IPv4 address = Yes**
- **Add SSH keys:** "Generate a key pair for me" → **Save private key** (dosyayı `C:\Users\<sen>\.ssh\hadibakima-oracle.key` olarak sakla; kaybedersen sunucuya giremezsin)
- **Boot volume:** "Specify a custom boot volume size" → **100 GB**
- **Create**. Durum "Running" olunca **Public IP address**'i not et.

"Out of capacity" hatası çıkarsa: biraz sonra tekrar dene, başka bir Availability Domain seç ya da önce 1 OCPU / 6 GB ile aç (sonradan büyütülebilir).

## 2. Portları aç (Oracle paneli)

Instance sayfası → **Primary VNIC → Subnet → Security → Default Security List → Add Ingress Rules**. Üç kural:

| Source CIDR | Protocol | Destination port |
|---|---|---|
| 0.0.0.0/0 | TCP | 80 |
| 0.0.0.0/0 | TCP | 443 |
| 0.0.0.0/0 | UDP | 443 |

(22/SSH kuralı zaten vardır.)

## 3. Windows'tan bağlan

PowerShell:

```powershell
icacls $env:USERPROFILE\.ssh\hadibakima-oracle.key /inheritance:r /grant:r "$($env:USERNAME):R"
ssh -i $env:USERPROFILE\.ssh\hadibakima-oracle.key ubuntu@SUNUCU_IP
```

Oracle'da kullanıcı adı `root` değil **`ubuntu`**'dur.

## 4. Sunucuyu hazırla (KURULUM.md 3. adımın yerine)

Oracle'ın Ubuntu imajı kendi iptables kurallarıyla gelir. **`ufw` kullanma**, kuralları böyle aç:

```bash
sudo apt update && sudo apt -y upgrade
sudo timedatectl set-timezone Europe/Istanbul
sudo iptables -I INPUT 6 -m state --state NEW -p tcp --dport 80 -j ACCEPT
sudo iptables -I INPUT 6 -m state --state NEW -p tcp --dport 443 -j ACCEPT
sudo iptables -I INPUT 6 -m state --state NEW -p udp --dport 443 -j ACCEPT
sudo netfilter-persistent save
curl -fsSL https://get.docker.com | sh
sudo usermod -aG docker ubuntu
exit
```

Tekrar bağlan (docker grubu ancak yeni oturumda geçerli olur).

## 5. Kodu GitHub'dan çek (depolar özel)

Sunucuda okuma izinli bir anahtar üret:

```bash
ssh-keygen -t ed25519 -C "oracle-hadibakima" -f ~/.ssh/id_ed25519 -N ""
cat ~/.ssh/id_ed25519.pub
```

Çıkan satırı GitHub'da **her iki depoya** ekle: depo → Settings → **Deploy keys → Add deploy key** ("Allow write access" İŞARETLEME).
Not: GitHub aynı anahtarın iki depoda deploy key olmasına izin vermez. İkinci depo için `-f ~/.ssh/id_web` ile ikinci anahtar üret ve `~/.ssh/config`'e ekle:

```
Host github-web
  HostName github.com
  IdentityFile ~/.ssh/id_web
```

```bash
cd ~
git clone git@github.com:Kuaforum-app/hadibakima-backend.git hadibakima-backend
git clone git@github-web:Kuaforum-app/hadibakima-web.git hadibakima-web
cd hadibakima-backend/deploy
```

Bundan sonra **KURULUM.md 5. adımdan** devam (SMTP, `.env`, `docker compose up -d --build`, yedek).

## Oracle'a özel `.env` notları

- `DOMAIN`: alan adı yoksa **yalnız geçici deneme** için `SUNUCU-IP-TIRELI.sslip.io` (örn. `130-61-10-20.sslip.io`) yazılabilir; Caddy buna da sertifika alır. QR, mobil uygulama ve mağaza için gerçek alan adı şart.
- `LEGAL_HOSTING_COUNTRY=Almanya` — sunucu yurt dışında: KVKK m.9 yurt dışı aktarım (bkz. KURULUM.md 2. adım). Avukata sor.

## Oracle riskleri

- **Boşta kalan makineyi geri alabilir:** 7 gün boyunca CPU, ağ ve bellek kullanımı %20'nin altındaysa Always Free makine "boşta" sayılır. Pilot dönemde trafik azsa risk var. Çözüm seçenekleri: hesabı Pay As You Go'ya yükseltmek (ücretsiz kota yine ücretsiz; önce Billing → Budgets ile 1 $ uyarısı kur), ya da makineyi bilerek meşgul tutan bir iş (önerilmez).
- **Yedek şart:** `yedekle.sh` + `rclone` ile sunucu dışına kopya (KURULUM.md 9. adım) Oracle'da isteğe bağlı değil, zorunlu say.
- Hesap Pay As You Go'ya yükseltilirse 2 OCPU / 12 GB'ı aşan her kaynak ücretlidir; makineyi büyütme.
