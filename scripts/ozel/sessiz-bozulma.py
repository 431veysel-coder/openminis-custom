#!/usr/bin/env python3
"""[2026-12-08 · g150] **sessiz-bozulma** — haftalık tek sayfa sağlık özeti.

## Ölçülen arıza (neden bu araç var)

Yayın sayfası **14 sürüm geride** kaldı ve bunu kimse görmedi — ne ben, ne sen,
ne tek bir kapı. Olay tek değil: önbellek depodan **140×** büyüdü, `upstream-tests`
iş akışı **elle kapatılmış** halde kaldı, 2 zamanlanmış görev `enabled:false`
olarak doğdu ve hiç açılmadı.

Ortak sınıf: **hiçbir şey kırılmıyor, sadece yavaşça eskimeye başlıyor.** Kırmızı
yanan bir kapı yok çünkü eşik yok; olan şey bir sayının sessizce geri kalması.

## Kural: her satır TEK BAKIŞTA karar verilebilir olmalı

Özet 4 satırı geçerse okunmaz. Her satır: **ölçüm · eşik · DURUM**. "SORUN VAR"
başlığı en üstte, çünkü kimse tabloyu okumuyor — başlığı okuyor.

## Kullanım

    python3 scripts/ozel/sessiz-bozulma.py            # insan okur
    python3 scripts/ozel/sessiz-bozulma.py --markdown # CI özeti
    python3 scripts/ozel/sessiz-bozulma.py --kendini-sina
"""
import argparse
import json
import os
import subprocess
import sys
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
REPO = "431veysel-coder/openminis-custom"


def api(path):
    t = os.environ.get("GITHUB_TOKEN") or os.environ.get("GH_TOKEN")
    req = urllib.request.Request(
        f"https://api.github.com/repos/{REPO}/{path}",
        headers={"Accept": "application/vnd.github+json",
                 **({"Authorization": f"Bearer {t}"} if t else {})})
    with urllib.request.urlopen(req, timeout=25) as r:
        return json.load(r)


def calistir(*args):
    p = subprocess.run([sys.executable, *args], cwd=ROOT, capture_output=True,
                       text=True, timeout=300)
    return p.returncode, (p.stdout or "") + (p.stderr or "")


def satirlar():
    """Her satır: (ad, ölçüm, eşik, durum). durum: OK | UYARI | KIRMIZI | --"""
    out = []

    # 1 — yayın sapması (en pahalı sessiz bozulma: güncelleyici kör kalır)
    rc, txt = calistir("scripts/ozel/yayin-denetim.py", "--json")
    try:
        d = json.loads(txt.strip().splitlines()[-1])
        sapma = None
        for l in d.get("satirlar", []):
            if l.startswith("SAPMA"):
                sapma = int(l.split()[1].rstrip(":"))
        out.append(("yayın sapması", f"{sapma if sapma is not None else 0} sürüm",
                    "≤2", d["durum"]))
    except Exception:
        out.append(("yayın sapması", "ölçülmedi", "≤2", "--"))

    # 2 — iş akışı sağlığı
    rc, txt = calistir("scripts/ozel/is-akisi-denetim.py")
    sorun = txt.count("\n   - ")
    out.append(("iş akışı", f"{sorun} sorun", "0", "OK" if sorun == 0 else "KIRMIZI"))

    # 3 — derleme süresi regresyonu
    rc, txt = calistir("scripts/ozel/derleme-saglik.py", "--sure", "10")
    out.append(("derleme süresi", "baseline içinde" if rc == 0 else "regresyon",
                "≤%25", "OK" if rc == 0 else "KIRMIZI"))

    # 4 — devre dışı kalan iş akışları (sessiz kapanma sınıfı)
    try:
        wf = api("actions/workflows")["workflows"]
        kapali = [w["name"] for w in wf if w["state"] != "active"]
        out.append(("kapalı iş akışı", f"{len(kapali)}" + (f": {kapali[0]}" if kapali else ""),
                    "0", "OK" if not kapali else "UYARI"))
    except Exception:
        out.append(("kapalı iş akışı", "ölçülmedi", "0", "--"))

    return out


def markdown(rows):
    sorun = [r for r in rows if r[3] in ("KIRMIZI", "UYARI", "--")]
    bas = "## SORUN VAR" if sorun else "## Her şey yerinde"
    lines = [bas, ""]
    if sorun:
        for ad, olcum, esik, durum in sorun:
            lines.append(f"- **{ad}**: {olcum} (eşik {esik}) — {durum}")
        lines.append("")
    lines.append("| ölçüm | değer | eşik | durum |")
    lines.append("|---|---|---|---|")
    for ad, olcum, esik, durum in rows:
        lines.append(f"| {ad} | {olcum} | {esik} | {durum} |")
    return "\n".join(lines)


def sina():
    """3 senaryo: sorun varsa başlık kırmızı, temizse yeşil, ölçülmedi ayrı."""
    ok = True
    md = markdown([("x", "1", "0", "KIRMIZI"), ("y", "1", "0", "OK")])
    ok1 = md.startswith("## SORUN VAR")
    print(f"  {'✓' if ok1 else '✗'} kırmızı satır → 'SORUN VAR' başlığı")
    ok = ok and ok1

    md = markdown([("x", "1", "0", "OK")])
    ok2 = md.startswith("## Her şey yerinde")
    print(f"  {'✓' if ok2 else '✗'} temiz → yeşil başlık")
    ok = ok and ok2

    md = markdown([("x", "1", "0", "--")])
    ok3 = "ölçülmedi" in md or md.startswith("## SORUN VAR")
    print(f"  {'✓' if ok3 else '✗'} ölçülmedi → başlıkta görünür (sessizce kaybolmaz)")
    ok = ok and ok3
    print(f"[{'OK' if ok else 'KIRMIZI'}] sessiz-bozulma-kendini-sina  3 senaryo")
    return 0 if ok else 1


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--markdown", action="store_true")
    ap.add_argument("--kendini-sina", action="store_true", dest="sina")
    a = ap.parse_args()
    if a.sina:
        return sina()
    rows = satirlar()
    if a.markdown:
        print(markdown(rows))
    else:
        for ad, olcum, esik, durum in rows:
            print(f"   {durum:7} {ad:20} {olcum} (eşik {esik})")
    return 1 if any(r[3] == "KIRMIZI" for r in rows) else 0


if __name__ == "__main__":
    sys.exit(main())
