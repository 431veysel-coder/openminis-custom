#!/usr/bin/env python3
"""[2026-12-06 · P3] **Toplu derleme teşhisi** — hangi bölüm, hangi dosya, hangi satır.

## Neden

Kullanıcının sözü: *"toplu işlemler derleme sırasında toplu hatalara neden
oluyor… hangi bölüm hata verdi, ne için verdi, hangi noktada sıkıntı var, bunları
görebilmek ve müdahale edebilmek çok mühim."*

Bugüne kadar her kırmızıda ben CI log'unu elle `rg` ile tarıyordum: 1) iş adını
bul, 2) log'u indir, 3) hata satırlarını çıkar. Beş hata varsa beş tur. Bu betik
üçünü tek komutta yapar ve hataları **bölüme göre gruplar**.

## Kullanım

    python3 scripts/ozel/build-teshis.py              # en son koşu
    python3 scripts/ozel/build-teshis.py --branch X   # dal
    python3 scripts/ozel/build-teshis.py --run 123    # belirli koşu
    python3 scripts/ozel/build-teshis.py --local build.log   # yerel log dosyası

Çıktı: bölüm başlıkları (Compile / Unit tests / Lint / APK / diğer), her hata için
`dosya:satır — mesaj`. Aynı hata iki kez sayılmaz.

## Kural

Bu betik **tanı** koyar, düzeltme yapmaz. Düzeltme tek turda toplu yapılır —
ama teşhis olmadan başlanmaz (kural 12).
"""
import argparse
import json
import os
import re
import subprocess
import sys
import urllib.request

REPO = "431veysel-coder/openminis-custom"
WF = "apk.yml"

# Bölüm adları: CI işi → Türkçe başlık
SECTION = {
    "Compile gate (fast)": "DERLEME",
    "Unit tests": "BİRİM TESTLERİ",
    "Android lint": "LINT",
    "Android APK (release)": "APK",
    "Preflight (fast gate)": "ÖN KONTROL",
    "Version gate (fast)": "SÜRÜM KAPISI",
    "Native dependencies": "NATIVE",
}

# Log'dan hata satırı çıkarma kalıpları
PATTERNS = [
    # Kotlin derleyici
    (re.compile(r'^\s*(?:\[\s*\d+\])?\s*e: file://(\S+?\.kts?):(\d+):(\d+)\s+(.*)$'), "compile"),
    # Test başarısızlığı
    (re.compile(r'^(?:.*?\s)?([\w.$]+Test) > (.+?) FAILED\s*$'), "test"),
    # Lint
    (re.compile(r'^\s*(\S+\.kt):(\d+):\s*(Error|Warning):\s*(.*)$'), "lint"),
    # Gradle genel
    (re.compile(r'^\s*(?:FAILURE|> Task :\S+) (.*FAILED.*)$'), "gradle"),
]


def gh(path):
    token = os.environ.get("GITHUB_TOKEN", "")
    req = urllib.request.Request(
        f"https://api.github.com/repos/{REPO}{path}",
        headers={"Authorization": f"Bearer {token}", "Accept": "application/vnd.github+json"},
    )
    with urllib.request.urlopen(req, timeout=60) as r:
        return json.load(r)


def latest_run(branch=None, run_id=None):
    if run_id:
        return gh(f"/actions/runs/{run_id}")
    q = f"?per_page=1" + (f"&branch={urllib.parse.quote(branch)}" if branch else "")
    runs = gh(f"/actions/workflows/{WF_FILE_ID}/runs{q}")["workflow_runs"]
    if not runs:
        sys.exit("koşu bulunamadı")
    return runs[0]


WF_FILE_ID = 415533293


def job_logs(run):
    out = {}
    for j in gh(f"/actions/runs/{run['id']}/jobs")["jobs"]:
        if j["conclusion"] not in ("failure", "cancelled"):
            continue
        url = f"https://api.github.com/repos/{REPO}/actions/jobs/{j['id']}/logs"
        # urllib Authorization'ı redirect'te taşımıyor (401 ölçüldü) -> curl -L.
        try:
            r = subprocess.run(
                ["curl", "-sL", "--max-time", "120", "-H",
                 f"Authorization: Bearer {os.environ.get('GITHUB_TOKEN','')}", url],
                capture_output=True, text=True, timeout=140,
            )
            out[j["name"]] = r.stdout or "__LOG_ALINAMADI__ boş yanıt"
        except Exception as e:
            out[j["name"]] = f"__LOG_ALINAMADI__ {e}"
    return out


def parse(text):
    """(tür, dosya, satır, mesaj) listesi — tekrarsız."""
    found = []
    seen = set()
    for raw in text.splitlines():
        line = raw.strip()
        # Zaman damgası önekini at
        line = re.sub(r'^\d{4}-\d{2}-\d{2}T[\d:.]+Z\s*', "", line)
        for rx, kind in PATTERNS:
            m = rx.match(line)
            if not m:
                continue
            if kind == "compile":
                path, ln, _col, msg = m.groups()
                key = (kind, path, ln, msg[:80])
                if key in seen:
                    break
                seen.add(key)
                found.append((kind, path.split("/src/")[-1], ln, msg))
            elif kind == "test":
                cls, name = m.groups()
                key = ("test", cls, name)
                if key in seen:
                    break
                seen.add(key)
                found.append((kind, cls, "", name))
            elif kind == "lint":
                path, ln, sev, msg = m.groups()
                key = ("lint", path, ln, msg[:60])
                if key in seen:
                    break
                seen.add(key)
                found.append((kind, path, ln, f"{sev}: {msg}"))
            else:
                key = ("gradle", m.group(1)[:80])
                if key in seen:
                    break
                seen.add(key)
                found.append((kind, "", "", m.group(1)))
            break
    return found


def classify(job_name):
    for k, v in SECTION.items():
        if k in job_name:
            return v
    return job_name.upper()


def report(run, logs):
    print(f"KOŞU {run['id']} · {run.get('head_branch','?')} · {run.get('conclusion','?')}")
    print(f"https://github.com/{REPO}/actions/runs/{run['id']}")
    print()
    total = 0
    groups = {}
    for job, text in logs.items():
        if text.startswith("__LOG_ALINAMADI__"):
            print(f"!! {job}: {text}")
            continue
        items = parse(text)
        if items:
            groups[classify(job)] = items
            total += len(items)

    if not groups:
        print("Hata satırı çıkarılamadı — log'u elle aç.")
        return 1

    order = ["DERLEME", "BİRİM TESTLERİ", "LINT", "APK", "ÖN KONTROL", "SÜRÜM KAPISI", "NATIVE"]
    keys = [k for k in order if k in groups] + [k for k in groups if k not in order]
    # Dosya bazında grupla: eksik bir import 40 satır hatası üretiyor; asıl
    # müdahale noktası DOSYA, tek tek satırlar değil.
    for k in keys:
        items = groups[k]
        by_file = {}
        for kind, a, b, msg in items:
            by_file.setdefault(a or "(dosyasız)", []).append((b, msg))
        print(f"── {k} ({len(items)} hata, {len(by_file)} dosya)")
        for f, hits in sorted(by_file.items(), key=lambda kv: -len(kv[1])):
            lines = sorted({h[0] for h in hits if h[0]}, key=lambda x: int(x) if x.isdigit() else 0)
            first = hits[0][1]
            span = f"satır {', '.join(lines[:4])}" if lines else ""
            print(f"   ▸ {f} — {len(hits)} hata{(' · ' + span) if span else ''}")
            print(f"      kök aday: {first[:130]}")
        print()
    print(f"TOPLAM {total} hata · {len(groups)} bölüm")
    print("Kural: hepsini TEK turda düzelt, sonra tek derleme (kural 11-12).")
    return 0


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--branch")
    ap.add_argument("--run", type=int)
    ap.add_argument("--local", help="yerel log dosyası")
    a = ap.parse_args()

    if a.local:
        text = open(a.local, encoding="utf-8", errors="replace").read()
        items = parse(text)
        if not items:
            print("Hata satırı yok — log temiz görünüyor.")
            return 0
        for kind, x, y, msg in items:
            loc = f"{x}:{y}" if y else x
            print(f"· {loc} — {msg[:150]}")
        print(f"TOPLAM {len(items)}")
        return 0

    run = latest_run(a.branch, a.run)
    if run.get("conclusion") == "success":
        print(f"KOŞU {run['id']} ({run.get('head_branch')}) YEŞİL — teşhis gerekmiyor.")
        return 0
    if run.get("status") != "completed":
        print(f"KOŞU {run['id']} henüz {run.get('status')} — bitmesini bekle.")
        return 2
    return report(run, job_logs(run))


if __name__ == "__main__":
    import urllib.parse  # noqa: E402
    sys.exit(main())
