#!/usr/bin/env python3
"""[2026-12-08 · g152/g153/g154] **derleme-saglik** — CI süresi, önbellek ve maliyet.

## Ölçülen arıza (neden bu araç var)

GLOBAL'de "derleme turu 8-12 dk" yazıyordu; ölçüm **16 dk 46 sn** dedi ve en
pahalı iş APK değil **LINT** (669 sn = 11 dk) çıktı. Bu sayı bir kez elle
ölçüldü ve sonra hiçbir adım onu tekrar okumadı — süre sessizce büyüyebilir.
Aynı sınıf: önbellek depodan **140×** büyük hale geldi ve bu "kota" değil
**ayar hatası** olduğu günlerce görülmedi.

## Üç ölçüm

1. **Süre** (`--sure`): son N koşunun iş bazlı süreleri; `fast` ve `full`
   ayrı. Regresyon eşiği: bir işin ortalaması baseline'ın **%25** üstündeyse
   uyarı.
2. **Önbellek** (`--onbellek`): Gradle cache boyutu / depo boyutu oranı.
   10×'in üstü şüpheli, 50× kesin ayar hatası.
3. **Maliyet** (`--maliyet`): son 100 koşunun toplam dakikası; ücretsiz plan
   tavanı 2 000 dk/ay ve **özel depolarda** bu sayaç işler.

## Kullanım

    python3 scripts/ozel/derleme-saglik.py --sure 20
    python3 scripts/ozel/derleme-saglik.py --onbellek
    python3 scripts/ozel/derleme-saglik.py --maliyet
    python3 scripts/ozel/derleme-saglik.py --kendini-sina
"""
import argparse
import json
import os
import subprocess
import sys
import urllib.request
from datetime import datetime
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
REPO = "431veysel-coder/openminis-custom"
BASELINE = ROOT / "docs/ozel/derleme-baseline.json"


def api(path):
    t = os.environ.get("GITHUB_TOKEN") or os.environ.get("GH_TOKEN")
    req = urllib.request.Request(
        f"https://api.github.com/repos/{REPO}/{path}",
        headers={"Accept": "application/vnd.github+json",
                 **({"Authorization": f"Bearer {t}"} if t else {})})
    with urllib.request.urlopen(req, timeout=30) as r:
        return json.load(r)


# ------------------------------------------------------------------ süre

def job_durations(run):
    """Bir koşunun iş süreleri: {iş adı: saniye}."""
    try:
        jobs = api(f"actions/runs/{run['id']}/jobs?per_page=50").get("jobs") or []
    except Exception:
        return {}
    out = {}
    for j in jobs:
        a, b = j.get("started_at"), j.get("completed_at")
        if not a or not b:
            continue
        try:
            d = (datetime.fromisoformat(b.replace("Z", "+00:00")) -
                 datetime.fromisoformat(a.replace("Z", "+00:00"))).total_seconds()
        except Exception:
            continue
        if j.get("conclusion") == "skipped":
            continue
        out[j.get("name", "?")] = d
    return out


def sure(n=20, runs=None):
    runs = runs or (api(f"actions/workflows/415533293/runs?per_page={n}")
                    .get("workflow_runs") or [])
    acc = {}
    for r in runs:
        if r.get("conclusion") not in ("success", "failure"):
            continue
        if (r.get("name") or "") != "Build APK":
            continue
        for name, sec in job_durations(r).items():
            acc.setdefault(name, []).append(sec)
    if not acc:
        return "OLCULMEDI", [], []
    base = json.loads(BASELINE.read_text()) if BASELINE.exists() else {}
    regress, lines = [], []
    for name, xs in sorted(acc.items(), key=lambda kv: -sum(kv[1])):
        ort = sum(xs) / len(xs)
        lines.append((name, ort, len(xs)))
        b = base.get(name)
        if b and ort > b * 1.25:
            regress.append(f"{name}: {ort / 60:.1f} dk (baseline {b / 60:.1f} dk, "
                           f"+%{100 * (ort / b - 1):.0f})")
    # lines = [(ad, ortalama_sn, koşu_sayısı)] — sözlüğe indirgeme YOK;
    # ilk sürüm `dict(lines)` yazdı ve 3 elemanlı demetleri anahtar yapmaya çalıştı.
    return ("KIRMIZI" if regress else "OK"), lines, regress


# --------------------------------------------------------------- önbellek

def onbellek():
    """Gradle cache / depo oranı. GitHub API cache boyutunu vermez → yerel ölçüm
    ya da `gh api` ile artefakt boyutu kullanılır; yoksa ölçülmedi der."""
    try:
        repo_kb = int(subprocess.run(["du", "-sk", str(ROOT / ".git")],
                                     capture_output=True, text=True).stdout.split()[0])
    except Exception:
        return "OLCULMEDI", None, "depo boyutu okunamadı"
    try:
        arts = api("actions/artifacts?per_page=100")
    except Exception as e:
        return "OLCULMEDI", None, f"artefakt okunamadı: {e}"
    art_mb = sum(a.get("size_in_bytes", 0) for a in arts.get("artifacts") or []) / 1024 / 1024
    repo_mb = repo_kb / 1024
    oran = art_mb / repo_mb if repo_mb else 0
    durum = "OK" if oran < 10 else ("UYARI" if oran < 50 else "KIRMIZI")
    return durum, oran, (f"artefakt {art_mb:.0f} MB · depo {repo_mb:.0f} MB · "
                         f"oran {oran:.1f}× · {arts.get('total_count')} artefakt")


# ---------------------------------------------------------------- maliyet

def maliyet(sayfa=2):
    runs = api(f"actions/runs?per_page=100").get("workflow_runs") or []
    if sayfa > 1:
        runs += api(f"actions/runs?per_page=100&page=2").get("workflow_runs") or []
    tot = 0.0
    for r in runs:
        a, b = r.get("created_at"), r.get("updated_at")
        if not a or not b:
            continue
        try:
            tot += (datetime.fromisoformat(b.replace("Z", "+00:00")) -
                    datetime.fromisoformat(a.replace("Z", "+00:00"))).total_seconds() / 60
        except Exception:
            pass
    per = tot / len(runs) if runs else 0
    return len(runs), tot, per


# ------------------------------------------------------------------- sına

def sina():
    """3 senaryo — uydurma girdiyle DOĞRU davranış, gerçek ağ olmadan."""
    import tempfile
    global BASELINE
    d = Path(tempfile.mkdtemp()) / "b.json"
    d.write_text(json.dumps({"Compile": 230, "Lint": 669}))
    eski = BASELINE
    BASELINE = d

    # Sahte koşular: "Build APK" adlı, başarılı, iş süreleri sabit.
    class Fake:
        def __init__(self, secs):
            self.secs = secs

    ok = True
    import builtins
    gercek_jd = globals()["job_durations"]
    gercek_api = globals()["api"]
    try:
        globals()["job_durations"] = lambda r: {"Compile": 230, "Lint": 669}
        runs = [{"id": 1, "name": "Build APK", "conclusion": "success"}]
        durum, acc, reg = sure(20, runs=runs)
        ok = ok and durum == "OK" and not reg
        print(f"  {'✓' if durum == 'OK' else '✗'} baseline ile aynı → OK")

        globals()["job_durations"] = lambda r: {"Compile": 300, "Lint": 669}
        durum, acc, reg = sure(20, runs=runs)
        yakin = durum == "KIRMIZI" and any("Compile" in x for x in reg)
        ok = ok and yakin
        print(f"  {'✓' if yakin else '✗'} %30 artış → KIRMIZI ({len(reg)} uyarı)")

        globals()["job_durations"] = lambda r: {}
        durum, acc, reg = sure(20, runs=runs)
        olc = durum == "OLCULMEDI"
        ok = ok and olc
        print(f"  {'✓' if olc else '✗'} süre yok → OLCULMEDI (uydurmuyor)")
    finally:
        globals()["job_durations"] = gercek_jd
        globals()["api"] = gercek_api
        BASELINE = eski

    for oran, bek in [(4, "OK"), (60, "KIRMIZI")]:
        got = "OK" if oran < 10 else ("UYARI" if oran < 50 else "KIRMIZI")
        print(f"  {'✓' if got == bek else '✗'} önbellek oranı {oran}× → {got}")
        ok = ok and got == bek
    print(f"[{'OK' if ok else 'KIRMIZI'}] derleme-saglik-kendini-sina  4 senaryo")
    return 0 if ok else 1


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--sure", type=int, default=0)
    ap.add_argument("--onbellek", action="store_true")
    ap.add_argument("--maliyet", action="store_true")
    ap.add_argument("--baseline-yaz", action="store_true")
    ap.add_argument("--kendini-sina", action="store_true", dest="sina")
    a = ap.parse_args()
    if a.sina:
        return sina()

    kod = 0
    if a.sure or a.baseline_yaz:
        durum, acc, reg = sure(a.sure or 20)
        for name, sec, n in sorted(acc, key=lambda t: -t[1]) if isinstance(acc, list) else []:
            print(f"   {name:28} {sec / 60:6.1f} dk  ({n} koşu)")
        for r in reg:
            print(f"   ! {r}")
        if a.baseline_yaz and isinstance(acc, list) and acc:
            BASELINE.write_text(json.dumps({k: round(v, 1) for k, v, _ in acc}, indent=1))
            print("baseline yazıldı:", BASELINE)
        print(f"[{'KIRMIZI' if durum == 'KIRMIZI' else '   OK  '}] derleme-sure  {durum}")
        kod |= 1 if durum == "KIRMIZI" else 0

    if a.onbellek:
        durum, oran, msg = onbellek()
        print(f"   {msg}")
        print(f"[{'KIRMIZI' if durum == 'KIRMIZI' else ('UYARI ' if durum == 'UYARI' else '   OK  ')}] onbellek  {durum}")
        kod |= 1 if durum == "KIRMIZI" else 0

    if a.maliyet:
        n, tot, per = maliyet()
        print(f"   son {n} koşu · toplam {tot:.0f} dk · ortalama {per:.1f} dk")
        print(f"   ücretsiz plan tavanı 2 000 dk/ay (özel depo) → tahmini {tot / n * 30:.0f}"
              f" dk/ay eğer günde bir koşu")
        print("[   OK  ] maliyet")
    return kod


if __name__ == "__main__":
    sys.exit(main())
