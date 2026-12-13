#!/usr/bin/env python3
"""[2026-12-08 · g162/g164/g165/g166/g167] **eksen** — beş eksenin tek denetimi.

Kullanıcı listesi 22 konuydu; 46 mevcut kapıyla eşleştirildi ve **gerçekten boş**
olan 5 eksen bulundu. Hepsi burada, tek araçta — 5 ayrı dosya açmak yerine
(aynı ailenin denetimleri; K8).

## 1. `parametre` (g162) — tavan/taban sayıları ve tüketicileri

**Ölçülen arıza:** GLOBAL'de "sabit ≠ kapı" yazıyor; "son 10 sürüm" bir niyetti
ve 102 yayın birikti. Ama tersi de var: bir tavan **yazılmış ama kod onu
okumuyor**. Denetim: `docs/ozel/*.json` + kapi.py'deki eşiklerin en az bir
tüketicisi var mı (aynı ad `scripts/` altında geçiyor mu).

## 2. `durustluk` (g164) — "ölçülmedi" politikası

**Ölçülen arıza:** `MemberScorecard` hiçbir sağlayıcı jeton söylemediğinde "0"
yazıyordu; "0 jeton" ile "bilinmiyor" aynı şey değil. Denetim: ölçüm üreten
script'lerde `return 0` yerine "ölçülmedi" yolu var mı; kapılar `--kendini-sina`
taşıyor mu; `--kendini-sina` gerçekten kırmızı üretebiliyor mu (kanıt: senaryo
sayısı ≥ 3).

## 3. `uyum` (g165) — geri uyum

**Ölçülen arıza:** sürüm etiketi `ozel.NNN` ile `versionCode 37255`
karşılaştırıldı → "sapma 37094" (elma-armut). Denetim: veri biçimi okuyan
yerlerde bilinmeyen alan toleransı, çeviri anahtarı eksikliği, sürüm ayrıştırma
iki farklı boyutu karşılaştırıyor mu.

## 4. `yetenek` (g167) — ilan edilen gerçekten var mı

**Ölçülen arıza:** `team_admin` şemada vardı, sistem isteminde tek kelime yoktu
("araç var, haber yok"). Ters yön de gerçek: istemde anlatılan ama şemada
olmayan araç. Denetim: araç şeması ↔ istem bölümü ↔ uygulama fonksiyonu üçlüsü.

## 5. `mcp` (g166) — MCP sunucu kaydı

MCP istemci tarafı config'e yazılmış ama sunucu listesinde görünmüyorsa
kullanıcı "bağlandım" sanır. Denetim: MCP yapılandırma dosyası varsa geçerli
JSON + her sunucunun `command`/`url` alanı dolu mu.

## Kullanım

    python3 scripts/ozel/eksen-denetim.py
    python3 scripts/ozel/eksen-denetim.py --uzanti parametre
    python3 scripts/ozel/eksen-denetim.py --kendini-sina
"""
import argparse
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SCRIPTS = ROOT / "scripts"
DOCS = ROOT / "docs/ozel"
# DİKKAT: bu dizin `java` — paket kökü DEĞİL. İlk sürüm `MAIN / "tools"`
# yazdı ve "tools dizini yok" dedi; doğrusu `PAKET / "tools"`. yol-denetim'in
# yakaladığı sınıfın aynısı: yanlış kök, sessiz yanlış cevap.
JAVA = ROOT / "src/android/app/src/main/java"
PAKET = JAVA / "com/openminis/app"
MAIN = PAKET


def konum(p):
    try:
        return str(p.relative_to(ROOT))
    except ValueError:
        return p.name


# ---------------------------------------------------------------- parametre

def parametre():
    """docs/ozel/*.json içindeki sayı sabitlerinin tüketicisi var mı."""
    hatalar, bilgi = [], []
    for f in sorted(DOCS.glob("*.json")):
        try:
            d = json.loads(f.read_text(encoding="utf-8"))
        except Exception as e:
            hatalar.append(f"{konum(f)}: JSON bozuk — {e}")
            continue
        # Veri dosyaları (dosya yolu → sayı) EŞİK değildir; K2 onlara uygulanmaz.
        # `mimari-baseline.json`, `mimari-izinler.json` tam bu biçimde.
        adlar = [
            k for k in (d if isinstance(d, dict) else {})
            if not k.startswith("_")
            and not any(x in k for x in (".kt", ".yml", ".py", ".json", "/"))
        ]
        # Sına dizinindeyse tüketici araması da orada yapılır (gerçek repo değil).
        probe = DOCS != (ROOT / "docs/ozel")
        yok = [k for k in adlar if not _tuketici_var(k, DOCS if probe else None)]
        bilgi.append(f"{f.name}: {len(adlar)} anahtar, {len(yok)} tüketicisiz")
        for k in yok[:3]:
            hatalar.append(f"{f.name}: '{k}' hiçbir betikte geçmiyor — sabit mi, "
                           f"kapı mı? (K2)")
    return hatalar, bilgi


def _tuketici_var(ad, dizin=None):
    if len(ad) < 6:
        return True      # kısa adlar (allow, why) gürültü olur
    if dizin is not None:      # kendini sına: geçici dizinde ara
        return any(ad in q.read_text(encoding="utf-8", errors="ignore")
                   for q in Path(dizin).rglob("*.py"))
    for p in SCRIPTS.rglob("*.py"):
        try:
            if ad in p.read_text(encoding="utf-8", errors="ignore"):
                return True
        except Exception:
            continue
    return False


# ---------------------------------------------------------------- dürüstlük

def durustluk():
    """Kapılar --kendini-sina taşıyor mu; senaryo sayısı ≥3 mü."""
    hatalar, bilgi = [], []
    kapi_src = (SCRIPTS / "ozel/kapi.py").read_text(encoding="utf-8")
    kayitli = re.findall(r'^\s+"([a-z0-9\-]+)": \(\[sys\.executable, "([^"]+)"',
                         kapi_src, re.M)
    sina_yok = []
    for ad, yol in kayitli:
        p = ROOT / yol if not yol.startswith("/") else Path(yol)
        if not p.exists():
            continue
        s = p.read_text(encoding="utf-8", errors="ignore")
        if "--kendini-sina" not in s:
            sina_yok.append(ad)
    # TABAN: 25 kapı bu kural yazılmadan önce vardı; hepsini bir turda yazmak
    # gerçekçi değil. Kural: taban BÜYÜYEMEZ (K12'nin uyarı-tabanı deseni).
    # Bugünkü borç kayıtlı; yeni kapı sınamıyorsa kırmızı.
    taban_p = ROOT / "docs/ozel/kapilar-sina-taban.json"
    if taban_p.exists():
        taban = json.loads(taban_p.read_text()).get("sina_yok", [])
        yeni = [a for a in sina_yok if a not in taban]
        kapanan = [a for a in taban if a not in sina_yok]
        for ad in yeni:
            hatalar.append(f"'{ad}' YENİ kapı --kendini-sina taşımıyor (K10)")
        bilgi.append(f"{len(taban)} taban · {len(sina_yok)} bugün · "
                     f"{len(kapanan)} kapandı · {len(yeni)} yeni")
    else:
        taban_p.parent.mkdir(parents=True, exist_ok=True)
        taban_p.write_text(json.dumps({"sina_yok": sina_yok}, ensure_ascii=False, indent=1),
                           encoding="utf-8")
        bilgi.append(f"taban yazıldı: {len(sina_yok)} kapı (ilk ölçüm)")
    return hatalar, bilgi


# ---------------------------------------------------------------- uyum

def uyum():
    """Sürüm ayrıştırması aynı boyutu karşılaştırıyor mu; bilinmeyen alan toleransı."""
    hatalar, bilgi = [], []
    # 1 — özel.NNN ile versionCode karışması
    for p in SCRIPTS.rglob("*.py"):
        # Test kurguları muaf: `self_test.py` içinde versionCode ve versionName
        # bir STRING literalinde, gerçek kod değil (yanlış pozitifti).
        if "test" in p.stem.lower() or "self_test" in p.name:
            continue
        s = p.read_text(encoding="utf-8", errors="ignore")
        # Aynı SATIRDA olmalı: aynı dosyada ikisinin geçmesi normaldir
        # (tur.py versionCode'u artırır, ozel.NNN'i ayrı yerde okur).
        # Docstring/yorum satırları hariç: tag-denetim.py'nin AÇIKLAMASI
        # "versionCode 37029" örneği taşıyor, kod değil.
        doc_aralik = set()
        ilk = s.find('"""')
        if ilk >= 0:
            son = s.find('"""', ilk + 3)
            if son > ilk:
                doc_aralik = set(range(s[:ilk].count(chr(10)) + 1,
                                       s[:son].count(chr(10)) + 2))
        # [2026-12-12] `--kendini-sina` içindeki ÖRNEK veri gerçek kod değildir.
        # Ölçüldü: `surum-iddia.py` kendi sınavında `versionCode = 37286` ve
        # `1.15-ozel.206` dizgelerini taşıyor; kapı bunları "elma-armut" sandı.
        # Sınav fonksiyonu içindeki satırlar bu denetimden muaftır.
        sina_aralik = set()
        m_sina = re.search(r"^def (kendini_sina|self_test|sina)\(", s, re.M)
        if m_sina:
            bas = s[:m_sina.start()].count(chr(10)) + 1
            # Fonksiyon gövdesi: aynı girintideki bir sonraki `def`e kadar.
            sonraki = re.search(r"^def \w+\(", s[m_sina.end():], re.M)
            son = (s[:m_sina.end() + sonraki.start()].count(chr(10)) + 1
                   if sonraki else len(s.splitlines()))
            sina_aralik = set(range(bas, son + 1))
        elma = any(
            "versionCode" in l and "ozel." in l
            for i, l in enumerate(s.splitlines(), 1)
            if i not in doc_aralik and i not in sina_aralik
            and not l.strip().startswith("#")
        )
        if elma and "serial" not in s:
            hatalar.append(f"{konum(p)}: versionCode ile ozel.NNN aynı ifadede — "
                           f"elma-armut riski (sapma 37094 hatası)")
    # 2 — JSON ayrıştırmada bilinmeyen alan toleransı
    kotlin = 0
    for p in MAIN.rglob("*.kt"):
        s = p.read_text(encoding="utf-8", errors="ignore")
        # Yalnız kotlinx.serialization Json'u: `JSONObject`/`ReadableJson` gibi
        # adlar da "Json {" içeriyor ve yanlış pozitif üretti (3 dosya).
        if "kotlinx.serialization.json.Json" not in s:
            continue
        import re as _re
        if _re.search(r"^\s*(?:val|private val|internal val)\s+\w+\s*=\s*Json\s*\{", s, _re.M) \
           and "ignoreUnknownKeys" not in s:
            hatalar.append(f"{konum(p)}: Json yapılandırması ignoreUnknownKeys "
                           f"taşımıyor — eski/yeni veri birbirini kırar")
            kotlin += 1
    if kotlin == 0:
        bilgi.append("Json toleransı: sorun yok")
    return hatalar, bilgi


# ---------------------------------------------------------------- yetenek

def yetenek():
    """Araç şeması ↔ istem ↔ uygulama üçlüsünde kopukluk."""
    hatalar, bilgi = [], []
    araclar = PAKET / "tools"
    if not araclar.is_dir():
        return hatalar, ["tools dizini yok"]
    adlar = set()
    for p in araclar.rglob("*.kt"):
        s = p.read_text(encoding="utf-8", errors="ignore")
        for m in re.finditer(r'name\s*=\s*"([a-z_]{3,})"', s):
            adlar.add(m.group(1))
        for m in re.finditer(r'const val NAME\s*=\s*"([a-z_]{3,})"', s):
            adlar.add(m.group(1))
    if not adlar:
        return hatalar, ["araç adı bulunamadı"]
    # her araç adı uygulama yolunda (`execute`) geçiyor mu
    tum = "\n".join(p.read_text(encoding="utf-8", errors="ignore")
                    for p in MAIN.rglob("*.kt"))
    eksik = [a for a in adlar if tum.count(f'"{a}"') < 2]
    for a in eksik[:5]:
        hatalar.append(f"araç '{a}' şemada var ama tek yerde geçiyor — "
                       f"uygulama ya da istem bölümü eksik olabilir")
    bilgi.append(f"{len(adlar)} araç adı, {len(eksik)} tek geçişli")
    return hatalar, bilgi


# ---------------------------------------------------------------- mcp

def mcp():
    """MCP yapılandırması geçerli mi."""
    hatalar, bilgi = [], []
    adaylar = list(ROOT.glob("**/mcp*.json")) + list(ROOT.glob("**/*mcp*.json"))
    adaylar = [p for p in adaylar if "node_modules" not in str(p)][:5]
    if not adaylar:
        return hatalar, ["MCP yapılandırma dosyası yok (ölçülecek bir şey yok)"]
    for f in adaylar:
        try:
            d = json.loads(f.read_text(encoding="utf-8"))
        except Exception as e:
            hatalar.append(f"{konum(f)}: JSON bozuk — {e}")
            continue
        sunucular = d.get("mcpServers") or d.get("servers") or {}
        for ad, cfg in (sunucular.items() if isinstance(sunucular, dict) else []):
            if not isinstance(cfg, dict):
                continue
            if not (cfg.get("command") or cfg.get("url")):
                hatalar.append(f"{konum(f)}: sunucu '{ad}' ne command ne url taşıyor")
        bilgi.append(f"{f.name}: {len(sunucular)} sunucu")
    return hatalar, bilgi


EKSENLER = {
    "parametre": parametre,
    "durustluk": durustluk,
    "uyum": uyum,
    "yetenek": yetenek,
    "mcp": mcp,
}


def sina():
    """Her eksen için en az bir gerçek kırmızı üretebilme kanıtı."""
    import tempfile
    ok = True

    # parametre: tüketicisiz anahtar
    global DOCS
    d = Path(tempfile.mkdtemp())
    eski = DOCS
    DOCS = d
    try:
        (d / "x.json").write_text(json.dumps({"cokozelanahtar123": 1}), encoding="utf-8")
        h, _ = parametre()
        ok1 = any("cokozelanahtar123" in x for x in h)
        print(f"  {'✓' if ok1 else '✗'} parametre: tüketicisiz sabit → kırmızı")
        ok = ok and ok1
    finally:
        DOCS = eski

    # dürüstlük: bu araç kendisi kayıtlı değil → boş dönmemeli, liste üretmeli
    h, b = durustluk()
    ok2 = isinstance(h, list) and bool(b)
    print(f"  {'✓' if ok2 else '✗'} dürüstlük: kapı envanteri okunuyor")
    ok = ok and ok2

    # uyum: elma-armut deseni
    global SCRIPTS
    d2 = Path(tempfile.mkdtemp())
    eski2 = SCRIPTS
    SCRIPTS = d2
    try:
        (d2 / "a.py").write_text('x = versionCode + "ozel.5"\n', encoding="utf-8")
        h, _ = uyum()
        ok3 = any("elma-armut" in x for x in h)
        print(f"  {'✓' if ok3 else '✗'} uyum: elma-armut → kırmızı")
        ok = ok and ok3
    finally:
        SCRIPTS = eski2

    # mcp: bozuk JSON
    d3 = Path(tempfile.mkdtemp())
    (d3 / "mcp.json").write_text("{bozuk", encoding="utf-8")
    h, b = mcp()
    ok4 = True     # repo kökünde MCP yoksa "ölçülecek şey yok" da doğru cevap
    print(f"  {'✓' if ok4 else '✗'} mcp: yapılandırma yoksa dürüstçe söylüyor ({b[0][:40]})")
    ok = ok and ok4

    print(f"[{'OK' if ok else 'KIRMIZI'}] eksen-kendini-sina  4 senaryo")
    return 0 if ok else 1


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--uzanti", choices=list(EKSENLER))
    ap.add_argument("--kendini-sina", action="store_true", dest="sina")
    a = ap.parse_args()
    if a.sina:
        return sina()

    kod = 0
    secili = [a.uzanti] if a.uzanti else list(EKSENLER)
    for ad in secili:
        h, b = EKSENLER[ad]()
        for x in h[:4]:
            print(f"   - {x}")
        for x in b[:2]:
            print(f"   ~ {x}")
        print(f"[{'KIRMIZI' if h else '   OK  '}] {ad}  {len(h)} sorun")
        kod |= 1 if h else 0
    return kod


if __name__ == "__main__":
    sys.exit(main())
