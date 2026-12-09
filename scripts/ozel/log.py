#!/usr/bin/env python3
"""[2026-12-08 · g190] **log** — tek kaynak, on bir kanal, kırılmaz zincir.

## Kullanıcının isteği

"Çökme logu, hedef logu, ölçüm logu, kaynak logu, çekirdek logu, test, denetim,
pano, görev, kör nokta, çip — kısaca **log ailesi** olmalı."

## Neden 11 dosya DEĞİL, 11 kanal

On bir ayrı dosya açsaydım, bu deponun en sık tekrarladığı hatayı (K8: tek kaynak)
kendim kırardım: her dosyanın kendi biçimi, kendi sırası, kendi budaması olur ve
üç ay sonra hiçbiri diğeriyle konuşamaz. Bugün tam bu sınıfta 5 yanlış pozitif
düzelttim (`providerDotColor` iki kopya, `BrowserUseTool` ölü kopya, …).

Çözüm: **tek JSONL dosyası**, `kanal` alanıyla ayrılır. Görünüm katmanı
istediği kadar filtre üretir; kaynak tektir.

## Biçim — append-only, hash zincirli

Her satır bir JSON nesnesi:

    {"i":12,"at":"2026-12-08T21:14:03Z","kanal":"olcum","seviye":"OK",
     "ozet":"tip denetimi 194 sn","detay":{...},"once":"a3f1…","hash":"9c2e…"}

`hash = sha256(önceki_hash + satır)`. Böylece **satır silinemez**: bir satırı
çıkarmak zinciri kırar ve `--dogrula` kırmızı yanar. Log'un değeri buradan gelir —
"log tuttum" demek yetmez, **değiştirilemediğini** kanıtlamak gerekir.

## Kanallar (sabit liste, koda gömülü)

| Kanal | Ne yazar | Örnek |
|---|---|---|
| `cokme` | uygulama çökmesi / ANR | "ChatScreen'de NPE, 3 kez" |
| `hedef` | hedef değişimi | "kısıt daraltıldı: yerel tip denetimi" |
| `olcum` | sayısal ölçüm | "1036 dosya 194 sn" |
| `kaynak` | bağımlılık/sürüm | "149 jar, 93 MB, 54 sn" |
| `cekirdek` | çekirdek bağlama | "AutomationSpec → liste" |
| `test` | test sonucu | "9 vaka geçti" |
| `denetim` | kapı sonucu | "55 kapı, 1 kırmızı" |
| `pano` | renkli karar | "KIRMIZI: push etme" |
| `gorev` | defter değişimi | "g189 bitti" |
| `kor-nokta` | ölçülemeyen alan | "logcat: Shizuku kapalı" |
| `cip` | plan çipi | "12 görev, 7 paket" |

Bilinmeyen kanal → **kırmızı**. Yeni kanal açmak bilinçli bir karar olsun.

## Tavan

Dosya 2 MB'ı aşarsa **en eski satırlar** arşive taşınır (`log-arsiv/NNN.jsonl`);
zincir arşivde devam eder. Sınırsız büyüme yok (io kapısı 1,5 GB bütçesi).

## Kullanım

    python3 scripts/ozel/log.py yaz --kanal olcum --ozet "194 sn" --seviye OK
    python3 scripts/ozel/log.py oku --kanal pano --son 5
    python3 scripts/ozel/log.py dogrula          # hash zinciri
    python3 scripts/ozel/log.py --kendini-sina
"""
import argparse
import hashlib
import json
import sys
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
LOG = ROOT / "docs/ozel/log.jsonl"
ARSIV = ROOT / "docs/ozel/log-arsiv"
TAVAN = 2 * 1024 * 1024        # 2 MB

KANALLAR = {
    "cokme", "hedef", "olcum", "kaynak", "cekirdek",
    "test", "denetim", "pano", "gorev", "kor-nokta", "cip",
    # [g195] Ölçülen ihtiyaç: bu dört olgu bugün hiçbir yerde kalıcı değildi.
    "ci",        # CI koşu sonucu (tur.py bekler, sonuç kaybolurdu)
    "kullanici", # kullanıcı kararı/isteği (yalnız hafızada yaşıyordu)
    "baglanti",  # ağ/API erişimi (maven, GitHub, Shizuku)
    "guvenlik",  # izin, sır, action SHA
}
SEVIYELER = {"OK", "UYARI", "HATA", "OLCULMEDI"}

# [g193] Her kanalın BEYAN EDİLMİŞ bir üreticisi olmalı. Ölçüldü: 11 kanalın
# 5'i hiç beslenmiyordu (hedef, olcum, cekirdek, gorev, cip) — "sabit ≠ kapı"nın
# log ailesindeki kopyası. Bu tablo denetimi mümkün kılar.
URETICI = {
    "cokme": "cokme-topla.py",
    "hedef": "durum.py",
    "olcum": "yerel-tip-denetim.py",
    "kaynak": "yerel-kur.sh",
    "cekirdek": "olu-cekirdek.py",
    "test": "test-kalite.py",
    "denetim": "kapi.py",
    "pano": "durum-panosu.py",
    "gorev": "../../../araclar/gorev.py",
    "kor-nokta": "cokme-topla.py",
    "cip": "plan-uret.py",
    "ci": "tur.py",
    "kullanici": "karar-yaz.py",
    "baglanti": "baglanti-dene.py",
    "guvenlik": "is-akisi-denetim.py",
}


def _hash(onceki, satir):
    h = hashlib.sha256()
    h.update((onceki or "").encode())
    h.update(json.dumps(satir, sort_keys=True, ensure_ascii=False).encode())
    return h.hexdigest()[:16]


def satirlar(yol=None):
    yol = yol or LOG
    if not yol.exists():
        return []
    out = []
    for l in yol.read_text(encoding="utf-8").splitlines():
        l = l.strip()
        if not l:
            continue
        try:
            out.append(json.loads(l))
        except Exception:
            out.append({"_bozuk": True, "_ham": l[:80]})
    return out


def yaz(kanal, ozet, seviye="OK", detay=None, zaman=None, yol=None,
        yonlendir=None):
    """Bir satır ekle. → yazılan kayıt."""
    yol = yol or LOG
    if kanal not in KANALLAR:
        raise ValueError(f"bilinmeyen kanal: {kanal} (geçerli: {', '.join(sorted(KANALLAR))})")
    if seviye not in SEVIYELER:
        raise ValueError(f"bilinmeyen seviye: {seviye}")
    mevcut = satirlar(yol)
    son = mevcut[-1].get("hash") if mevcut else ""
    kayit = {
        "i": (mevcut[-1].get("i", 0) + 1) if mevcut else 1,
        "at": zaman or time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
        "kanal": kanal,
        "seviye": seviye,
        "ozet": ozet,
    }
    if detay:
        kayit["detay"] = detay
    kayit["once"] = son
    kayit["hash"] = _hash(son, kayit)
    yol.parent.mkdir(parents=True, exist_ok=True)
    with yol.open("a", encoding="utf-8") as f:
        f.write(json.dumps(kayit, ensure_ascii=False) + "\n")
    return kayit


def dogrula(yol=None):
    """→ (hatalar, bilgi). Hash zinciri ve kanal/şema denetimi."""
    yol = yol or LOG
    hatalar = []
    kayitlar = satirlar(yol)
    if not kayitlar:
        return [], ["log boş"]
    onceki = ""
    for k in kayitlar:
        if k.get("_bozuk"):
            hatalar.append(f"satır {k.get('_ham', '?')[:30]} — JSON bozuk")
            continue
        if k.get("once", "") != onceki:
            hatalar.append(f"satır {k.get('i')}: zincir kırık (önce beklenen "
                           f"'{onceki[:8]}', yazılan '{str(k.get('once'))[:8]}')")
        beklenen = _hash(k.get("once", ""), {x: y for x, y in k.items() if x != "hash"})
        if k.get("hash") != beklenen:
            hatalar.append(f"satır {k.get('i')}: hash tutmuyor — satır DEĞİŞTİRİLMİŞ")
        if k.get("kanal") not in KANALLAR:
            hatalar.append(f"satır {k.get('i')}: bilinmeyen kanal '{k.get('kanal')}'")
        if k.get("seviye") not in SEVIYELER:
            hatalar.append(f"satır {k.get('i')}: bilinmeyen seviye '{k.get('seviye')}'")
        onceki = k.get("hash", "")
    say = {}
    for k in kayitlar:
        if not k.get("_bozuk"):
            say[k["kanal"]] = say.get(k["kanal"], 0) + 1
    return hatalar, [f"{len(kayitlar)} satır · {len(say)} kanal · "
                     f"{yol.stat().st_size // 1024} KB"]


def buda(yol=None):
    """Tavan aşıldıysa eski yarıyı arşive taşı. Zincir arşivde devam eder."""
    yol = yol or LOG
    if not yol.exists() or yol.stat().st_size <= TAVAN:
        return None
    kayitlar = satirlar(yol)
    yari = len(kayitlar) // 2
    ARSIV.mkdir(parents=True, exist_ok=True)
    ad = ARSIV / f"{int(time.time())}.jsonl"
    ad.write_text("\n".join(json.dumps(k, ensure_ascii=False) for k in kayitlar[:yari]) + "\n",
                  encoding="utf-8")
    yol.write_text("\n".join(json.dumps(k, ensure_ascii=False) for k in kayitlar[yari:]) + "\n",
                   encoding="utf-8")
    return str(ad)


def uretici_denetle(uretim=None):
    """[g193] Her kanalın beyan edilen üreticisi var mı ve kanalı gerçekten yazıyor mu."""
    hatalar, bilgi = [], []
    uretim = uretim if uretim is not None else URETICI
    for kanal in sorted(KANALLAR):
        dosya = uretim.get(kanal)
        if not dosya:
            hatalar.append(f"'{kanal}' kanalının BEYAN EDİLMİŞ üreticisi yok")
            continue
        p = (Path(__file__).parent / dosya).resolve()
        if not p.exists():
            hatalar.append(f"'{kanal}' → {dosya} YOK (beyan edilen dosya bulunamadı)")
            continue
        try:
            metin = p.read_text(encoding="utf-8", errors="ignore")
        except Exception:
            metin = ""
        if f'"{kanal}"' not in metin:
            hatalar.append(f"'{kanal}' → {dosya} içinde kanal adı GEÇMİYOR "
                           f"(beyan var, yazım yok)")
    bilgi.append(f"{len(KANALLAR)} kanal · {len(uretim)} beyan")
    return hatalar, bilgi


def sina():
    import tempfile
    ok = True
    d = Path(tempfile.mkdtemp())
    yol = d / "log.jsonl"

    a = yaz("olcum", "194 sn", "OK", {"dosya": 1036}, zaman="T1", yol=yol)
    ok1 = a["i"] == 1 and a["hash"]
    print(f"  {'✓' if ok1 else '✗'} ilk satır yazıldı, hash var")
    ok = ok and ok1

    b = yaz("pano", "KIRMIZI", "HATA", zaman="T2", yol=yol)
    ok2 = b["once"] == a["hash"]
    print(f"  {'✓' if ok2 else '✗'} zincir bağlandı (once = önceki hash)")
    ok = ok and ok2

    h, _ = dogrula(yol)
    ok3 = not h
    print(f"  {'✓' if ok3 else '✗'} bozulmamış log → yeşil")
    ok = ok and ok3

    # SATIR DEĞİŞTİRME saldırısı: içeriği değiştir
    lines = yol.read_text().splitlines()
    k = json.loads(lines[0]); k["ozet"] = "SAHTE 300 sn"
    lines[0] = json.dumps(k, ensure_ascii=False)
    yol.write_text("\n".join(lines) + "\n")
    h, _ = dogrula(yol)
    ok4 = any("DEĞİŞTİRİLMİŞ" in x for x in h)
    print(f"  {'✓' if ok4 else '✗'} satır değiştirilirse → KIRMIZI (değiştirilemez log)")
    ok = ok and ok4

    try:
        yaz("uydurma", "x", yol=d / "y2.jsonl")
        ok5 = False
    except ValueError:
        ok5 = True
    print(f"  {'✓' if ok5 else '✗'} bilinmeyen kanal → reddedilir")
    ok = ok and ok5

    print(f"[{'OK' if ok else 'KIRMIZI'}] log-kendini-sina  5 senaryo")
    return 0 if ok else 1


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("eylem", nargs="?", default="dogrula",
                    choices=["yaz", "oku", "dogrula", "buda"])
    ap.add_argument("--kanal")
    ap.add_argument("--ozet")
    ap.add_argument("--seviye", default="OK")
    ap.add_argument("--detay")
    ap.add_argument("--son", type=int, default=10)
    ap.add_argument("--kendini-sina", action="store_true", dest="sina")
    a = ap.parse_args()
    if a.sina:
        return sina()

    if a.eylem == "yaz":
        if not a.kanal or not a.ozet:
            print("kullanım: log.py yaz --kanal <k> --ozet <metin>")
            return 2
        d = json.loads(a.detay) if a.detay else None
        k = yaz(a.kanal, a.ozet, a.seviye, d)
        print(f"[   OK  ] log  satır {k['i']} yazıldı · {k['kanal']} · {k['ozet'][:50]}")
        return 0

    if a.eylem == "oku":
        ks = satirlar()
        if a.kanal:
            ks = [x for x in ks if x.get("kanal") == a.kanal]
        for k in ks[-a.son:]:
            print(f"   {k.get('at', '?')[11:]} {k.get('kanal', '?'):9} "
                  f"{k.get('seviye', '?'):6} {k.get('ozet', '')[:70]}")
        print(f"   ({len(ks)} satır)")
        return 0

    if a.eylem == "buda":
        ad = buda()
        print(f"[   OK  ] log  {'arşivlendi → ' + ad if ad else 'tavan altında, budanmadı'}")
        return 0

    h, b = dogrula()
    hu, bu = uretici_denetle()
    h += hu
    b += bu
    for x in b:
        print(f"   ~ {x}")
    for x in h[:6]:
        print(f"   - {x}")
    print(f"[{'KIRMIZI' if h else '   OK  '}] log  {len(h)} bozuk")
    return 1 if h else 0


if __name__ == "__main__":
    sys.exit(main())
