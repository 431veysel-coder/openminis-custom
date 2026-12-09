#!/usr/bin/env python3
"""[2026-12-08 · g151] **is-akisi** — GitHub iş akışlarının güvenlik ve geçerlilik denetimi.

## Ölçülen arıza

Repoda **11 iş akışı** var ve her biri `contents: write` ile doğrudan yayın
yapabilecek yetkiye sahip olabilir. Bir kez gerçekten oldu: `apk.yml`'in TAMAMI
`contents: write` taşıyordu — preflight, compile, test, native işleri yalnız kod
okuyan işlerdi ama yazma jetonu onlardaydı (37094 ile düzeltildi, yalnız yayın
işine verildi). Aynı sınıf hata sessizce geri gelebilir: tek satır yetki eklemek
yeter.

İkinci sınıf: **sabitlenmemiş action**. `uses: foo/bar@v2` yürüyen bir etikettir;
o etiketi kontrol eden kişi, kullanıcının kurduğu APK'yı yayınlayan kodu değiştirir.
Repoda bu yüzden `action-gh-release` SHA'ya sabitlenmiş ve yorumla gerekçelenmiş.

## Kural (4 denetim)

1. **YAML ayrıştırılır** — bozuk iş akışı GitHub'da "workflow invalid" olur ve
   sessizce hiç koşmaz (bu repoda bir kez oldu: tetik deseni `ozel/*` yerine
   `ozel-*` yazıldığı için 9 sürüm derlenmedi).
2. **`uses: …@<SHA>`** — üçüncü taraf action'lar 40 karakterlik SHA'ya sabit
   olmalı. `actions/*` ve `github/*` istisna (GitHub'ın kendi action'ları).
3. **Yazma yetkisi yalnız gerektiği yerde** — `contents: write` / `actions: write`
   taşıyan iş akışı, gerekçesini yorumda yazmalı (`[gNNN]` ya da "yayın"/"sil").
4. **`workflow_dispatch` varsa `timeout-minutes`** — asılı kalan koşu, runner
   dakikası yer (ücretsiz plan: 2 000 dk/ay, ölçülen tüketim 87 dk/100 koşu).

## Kullanım

    python3 scripts/ozel/is-akisi-denetim.py
    python3 scripts/ozel/is-akisi-denetim.py --kendini-sina
"""
import argparse
import re
import sys
from pathlib import Path

try:
    import yaml
except ImportError:
    yaml = None

ROOT = Path(__file__).resolve().parents[2]
WF = ROOT / ".github/workflows"

TRUSTED = ("actions/", "github/")
WRITE_SCOPES = ("contents: write", "actions: write", "packages: write",
                "pull-requests: write", "security-events: write")
GEREKCE = re.compile(r"(\[g\d+\]|yayın|yayin|sil|publish|prune|delete|budama)", re.I)
SHA = re.compile(r"@[0-9a-f]{40}$")


def varsayilan_dal_eksik(workflow_adlari):
    """Varsayılan dalda olmayan yeni workflow → HİÇ KAYITLI DEĞİL.

    Ölçülen arıza (2026-12-08): `release.yml` + `release-hygiene.yml` çalışma
    dalında vardı ama Actions listesinde yoktu; dispatch 404 döndü. GitHub
    `workflow_dispatch` için workflow'un VARSAYILAN DALDA bulunmasını istiyor.
    Yani dosyayı yazmak yetmiyor — K9'un iş akışı hâli.
    """
    import subprocess
    try:
        subprocess.run(["git", "-C", str(ROOT), "fetch", "origin", "main", "--depth=1"],
                       capture_output=True, timeout=60)
        out = subprocess.run(["git", "-C", str(ROOT), "ls-tree", "--name-only",
                              "origin/main", ".github/workflows/"],
                             capture_output=True, text=True, timeout=30).stdout
    except Exception:
        return []
    var = {Path(l.strip()).name for l in out.splitlines() if l.strip()}
    return [a for a in workflow_adlari if a not in var]


def scan(paths=None):
    """→ (hatalar, bilgiler). Saf; dosya sistemi dışında girdi almaz."""
    paths = paths if paths is not None else sorted(WF.glob("*.yml"))
    hatalar, bilgi = [], []
    for p in paths:
        ad = p.name
        if yaml is None:
            hatalar.append(f"{ad}: PyYAML yok — ayrıştırılamadı")
            continue
        try:
            d = yaml.safe_load(p.read_text(encoding="utf-8"))
        except Exception as e:
            hatalar.append(f"{ad}: YAML BOZUK — {type(e).__name__}: {e}")
            continue
        if not isinstance(d, dict):
            hatalar.append(f"{ad}: kök sözlük değil")
            continue
        trig = d.get("on") if "on" in d else d.get(True)
        jobs = d.get("jobs") or {}
        if not isinstance(jobs, dict) or not jobs:
            hatalar.append(f"{ad}: iş yok")
            continue

        # 4 — dispatch varsa timeout
        if isinstance(trig, dict) and "workflow_dispatch" in trig:
            for jn, j in jobs.items():
                if isinstance(j, dict) and "timeout-minutes" not in j:
                    hatalar.append(f"{ad} · {jn}: workflow_dispatch işinde timeout-minutes yok")

        metin = p.read_text(encoding="utf-8")
        # 3 — yazma yetkisi gerekçeli mi
        for scope in WRITE_SCOPES:
            if scope in metin:
                # en yakın 12 satırda gerekçe ara
                lines = metin.splitlines()
                for i, l in enumerate(lines):
                    if scope in l:
                        ctx = "\n".join(lines[max(0, i - 12):i + 2])
                        if not GEREKCE.search(ctx):
                            hatalar.append(
                                f"{ad}: '{scope}' var ama gerekçe yorumu yok "
                                f"(satır {i + 1})")

        # 2 — action sabit mi
        for m in re.finditer(r"uses:\s*([^\s#]+)", metin):
            ref = m.group(1)
            if ref.startswith(TRUSTED) or ref.startswith("./"):
                continue
            if not SHA.search(ref):
                hatalar.append(f"{ad}: sabitlenmemiş action — {ref}")

        bilgi.append(f"{ad}: {len(jobs)} iş · ok")
    return hatalar, bilgi


def sina(tmp=None):
    """3 senaryo: bozuk YAML, sabitlenmemiş action, gerekçesiz write."""
    import tempfile
    d = Path(tmp or tempfile.mkdtemp())
    cases = {
        "bozuk": "on: push\njobs:\n  a: [\n",
        "sabitsiz": ("on: push\njobs:\n  a:\n    runs-on: ubuntu-latest\n"
                     "    steps:\n      - uses: foo/bar@v2\n"),
        "gerekcesiz": ("on: push\npermissions:\n  contents: write\njobs:\n  a:\n"
                       "    runs-on: ubuntu-latest\n    timeout-minutes: 5\n"
                       "    steps:\n      - run: echo\n"),
    }
    beklenen = {"bozuk": "YAML BOZUK", "sabitsiz": "sabitlenmemiş",
                "gerekcesiz": "gerekçe yorumu yok"}
    ok = True
    for ad, icerik in cases.items():
        p = d / f"{ad}.yml"
        p.write_text(icerik, encoding="utf-8")
        hatalar, _ = scan([p])
        bulundu = any(beklenen[ad] in h for h in hatalar)
        print(f"  {'✓' if bulundu else '✗'} {ad}")
        ok = ok and bulundu
    print(f"[{'OK' if ok else 'KIRMIZI'}] is-akisi-kendini-sina  3 senaryo")
    return 0 if ok else 1


def _logla_guvenlik(ozet, seviye):
    """[g195] Güvenlik bulgusu log'a düşer — 'guvenlik' kanalı."""
    import subprocess as _sp
    try:
        _sp.run([sys.executable, str(Path(__file__).with_name("log.py")), "yaz",
                 "--kanal", "guvenlik", "--ozet", ozet[:160], "--seviye", seviye],
                capture_output=True, timeout=15)
    except Exception:
        pass


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--kendini-sina", action="store_true", dest="sina")
    a = ap.parse_args()
    if a.sina:
        return sina()
    hatalar, bilgi = scan()
    eksik = varsayilan_dal_eksik([p.name for p in WF.glob("*.yml")])
    for e in eksik:
        bilgi.append(f"   ~ {e}: varsayilan dalda (main) YOK — dispatch 404 verir")
    for h in hatalar:
        print(f"   - {h}")
    _logla_guvenlik(f"{len(hatalar)} guvenlik sorunu, {len(bilgi)} is akisi",
                    "HATA" if hatalar else "OK")
    print(f"[{'KIRMIZI' if hatalar else '   OK  '}] is-akisi  "
          f"{len(bilgi)} iş akışı · {len(hatalar)} sorun")
    return 1 if hatalar else 0


if __name__ == "__main__":
    sys.exit(main())
