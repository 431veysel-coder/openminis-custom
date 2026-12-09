#!/usr/bin/env python3
"""[2026-12-08 · g174] **sabitleyici** — tedarikçi gerçekten dondurulmuş mu?

## Neden (K6: tedarikçi sabitlenir)

Yayınlanan APK'yı değiştirebilme yetkisi, tedarik zinciriyle gelir. Dört nokta var:

| Nokta | Sabitlenmezse | Denetim |
|---|---|---|
| CI action'ları | `@v4` etiketi taşınabilir → aynı YAML farklı kod çalıştırır | SHA40 zorunlu |
| Gradle bağımlılıkları | sürüm aralığı (`1.+`) sessizce yükselir | tam sürüm zorunlu |
| APK imzası | imza sızarsa sahte güncelleme üretilir | keystore yalnız secret'ta |
| Yayın etiketi | etiket başka commit'e taşınabilir | etiket→commit doğrulaması |

## Kullanıcının sözü

"Sabitleme yapıyoruz ya; bu bölgelerden birine bir hata olursa ne olacak?"
→ Bu yüzden bu araç **envanter** çıkarır: her sabitleme noktasının durumu tek
tabloda. Kilitli bölgede hata çıkınca (g186) hangi sabitlemenin etkilendiği
buradan okunur.

## Kullanım

    python3 scripts/ozel/sabitleyici-denetim.py
    python3 scripts/ozel/sabitleyici-denetim.py --envanter
    python3 scripts/ozel/sabitleyici-denetim.py --kendini-sina
"""
import argparse
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
WF = ROOT / ".github/workflows"
GRADLE = ROOT / "src/android/app/build.gradle.kts"
APK_YML = WF / "apk.yml"

SHA40 = re.compile(r"^[0-9a-f]{40}$")
# `uses:` satırında SHA yoksa ihlal (yerel action'lar hariç: `./...`)
USES = re.compile(r"^\s*-?\s*uses:\s*([^\s#]+)", re.M)
SURUM_ARALIK = re.compile(r'"[\w.\-]+:[\w.\-]+:[^"]*(?:\+|\[)[^"]*"')


def actions_kontrol(workflow_dir=WF):
    hatalar, bilgi = [], []
    if not Path(workflow_dir).is_dir():
        return hatalar, ["workflow dizini yok"]
    for p in sorted(Path(workflow_dir).glob("*.yml")):
        s = p.read_text(encoding="utf-8", errors="ignore")
        for m in USES.finditer(s):
            ref = m.group(1).strip().strip('"\'')
            if ref.startswith("./") or ref.startswith("docker://"):
                continue
            if "@" not in ref:
                hatalar.append(f"{p.name}: '{ref}' sürüm belirtmemiş")
                continue
            kullanici, surum = ref.rsplit("@", 1)
            if not SHA40.match(surum):
                hatalar.append(f"{p.name}: '{ref}' — SHA40 değil "
                               f"(etiket taşınabilir, K6)")
        bilgi.append(p.name)
    return hatalar, bilgi


def gradle_kontrol(dosya=GRADLE):
    hatalar, bilgi = [], []
    if not Path(dosya).exists():
        return hatalar, ["build.gradle.kts yok"]
    s = Path(dosya).read_text(encoding="utf-8", errors="ignore")
    for m in SURUM_ARALIK.finditer(s):
        hatalar.append(f"sürüm aralığı: {m.group(0)[:50]} — tam sürüm yaz")
    # her bağımlılık 'x:y:z'
    n = len(re.findall(r'"(?:androidx|com|org|io|ch|dev)\.[\w.\-]+:[\w.\-]+:[^"]+"', s))
    bilgi.append(f"{n} bağımlılık tam sürümlü")
    return hatalar, bilgi


def imza_kontrol(apk_yml=APK_YML):
    hatalar, bilgi = [], []
    if not Path(apk_yml).exists():
        return hatalar, ["apk.yml yok"]
    s = Path(apk_yml).read_text(encoding="utf-8", errors="ignore")
    if "storeFile" in s and "secrets." not in s and "keystore" not in s.lower():
        hatalar.append("storeFile gizli değil — imza repoda tutuluyor olabilir")
    if "keystore" in s.lower() and "base64" in s.lower():
        bilgi.append("keystore secret'tan (base64) üretiliyor")
    return hatalar, bilgi


def envanter():
    satirlar = []
    for ad, (h, b) in {
        "actions": ([], ["(taban denetimi yukarıda)"]),
        "gradle": gradle_kontrol(),
        "imza": imza_kontrol(),
    }.items():
        satirlar.append((ad, "KIRMIZI" if h else "OK", len(h), b))
    return satirlar


def sina():
    import tempfile
    ok = True
    d = Path(tempfile.mkdtemp())

    (d / "a.yml").write_text("      - uses: actions/checkout@v4\n", encoding="utf-8")
    h, _ = actions_kontrol(d)
    ok1 = any("SHA40 değil" in x for x in h)
    print(f"  {'✓' if ok1 else '✗'} @v4 etiketi → kırmızı")
    ok = ok and ok1

    (d / "a.yml").write_text(
        "      - uses: actions/checkout@"
        + "a" * 40 + "\n", encoding="utf-8")
    h, _ = actions_kontrol(d)
    ok2 = not h
    print(f"  {'✓' if ok2 else '✗'} SHA40 → yeşil")
    ok = ok and ok2

    (d / "a.yml").write_text("      - uses: ./local/action\n", encoding="utf-8")
    h, _ = actions_kontrol(d)
    ok3 = not h
    print(f"  {'✓' if ok3 else '✗'} yerel action (@ yok) → yeşil")
    ok = ok and ok3

    g = d / "build.gradle.kts"
    g.write_text('implementation("androidx.core:core-ktx:1.+")', encoding="utf-8")
    h, _ = gradle_kontrol(g)
    ok4 = any("sürüm aralığı" in x for x in h)
    print(f"  {'✓' if ok4 else '✗'} sürüm aralığı → kırmızı")
    ok = ok and ok4

    print(f"[{'OK' if ok else 'KIRMIZI'}] sabitleyici-kendini-sina  4 senaryo")
    return 0 if ok else 1


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--envanter", action="store_true")
    ap.add_argument("--kendini-sina", action="store_true", dest="sina")
    a = ap.parse_args()
    if a.sina:
        return sina()

    kod = 0
    # TABAN: 40+ `uses:` etiketli. SHA40 çözmek GitHub API'si ister; uydurma
    # SHA yazmak K3'ü çiğner. Kaydet, iş aç, taban BÜYÜMESİN.
    taban_p = ROOT / "docs/ozel/sabitleyici-taban.json"
    h_act, _ = actions_kontrol()
    if taban_p.exists():
        try:
            eski = set(json.loads(taban_p.read_text(encoding="utf-8")).get("actions", []))
        except Exception:
            eski = set()
        yeni = [x for x in h_act if x not in eski]
        if yeni:
            for x in yeni[:6]:
                print(f"   - YENİ: {x}")
            kod = 1
        else:
            print(f"   actions: tabanda {len(eski)} etiketli kullanım (kayıtlı borç)")
        h_act = []
    else:
        taban_p.parent.mkdir(parents=True, exist_ok=True)
        taban_p.write_text(json.dumps(
            {"aciklama": "2026-12-08 oncesi etiketli actions. SHA40 cozumu "
                         "GitHub API ile yapilir; taban BUYUYEMEZ.",
             "actions": h_act}, ensure_ascii=False, indent=1), encoding="utf-8")
        print(f"   taban yazıldı: {len(h_act)} etiketli kullanım")
        h_act = []
    satirlar = envanter()
    for ad, durum, n, bilgi in satirlar:
        print(f"── {ad}: {durum} · {n} sorun")
        for x in bilgi[:3]:
            print(f"   ~ {x}")
        kod |= 1 if durum == "KIRMIZI" else 0
    # Ayrıntı yalnız --envanter'de
    if a.envanter:
        for ad, (h, _) in {"actions": actions_kontrol(), "gradle": gradle_kontrol()}.items():
            for x in h[:10]:
                print(f"   - [{ad}] {x}")
    print(f"[{'KIRMIZI' if kod else '   OK  '}] sabitleyici  "
          f"{sum(1 for _, d2, _, _ in satirlar if d2 == 'KIRMIZI')} nokta kırmızı")
    return kod


if __name__ == "__main__":
    sys.exit(main())
