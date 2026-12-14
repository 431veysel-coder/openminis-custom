#!/usr/bin/env python3
"""ci-izle.py — CI koşusunu **ilk kırmızı işte** durdurup döner.

## Neden var (2026-12-13, kullanıcının şikâyeti)
*"derlemede de hata var sen 9 dakika gibi bir süre sayıyordun ama dosya daha yeni
hata verdi — bunun çözümü nedir? hata verdiği gibi fark etmen."*

Ölçüm: `Compile gate` işi **2 dk 40 sn**'de kırmızı oldu; tüm koşu **4 dk 26 sn**'de
bitti. Ben **9 dakika** uyudum. Yani hata, benim öğrendiğimden 6 dakika önce
biliniyordu. Kayıp, beklemenin kör olması: sabit `sleep` ne kadar sürerse sürsün
hatanın ne zaman geleceğini bilmiyor.

## Çözüm
Sabit uyku yok. Bu betik koşuyu **20 saniyede bir** yoklar ve **iş bazında**
bakar: ilk kırmızı iş biter bitmez `--log` ile hatayı basıp çıkar. Tüm koşunun
bitmesini beklemez — kalan işler zaten o hatadan sonra koşmaz.

## Kullanım
    python3 scripts/ozel/ci-izle.py            # son koşuyu izle
    python3 scripts/ozel/ci-izle.py 49140309223
    python3 scripts/ozel/ci-izle.py --log      # yalnız kırmızının logunu bas

Çıkış: 0 yeşil · 1 kırmızı (log basıldı) · 2 koşu bulunamadı
"""
from __future__ import annotations

import json
import os
import subprocess
import sys
import time

ARALIK_S = 20
UST_SINIR_S = 1800


def gh(*args: str) -> str:
    env = dict(os.environ, GH_TOKEN=os.environ.get("GITHUB_TOKEN", ""))
    r = subprocess.run(["gh", *args], capture_output=True, text=True, env=env)
    return r.stdout


def son_kosu() -> str | None:
    out = gh("run", "list", "--workflow=apk.yml", "--limit", "1",
             "--json", "databaseId", "-q", ".[0].databaseId")
    return out.strip() or None


def durum(run_id: str) -> tuple[str, str, list[dict]]:
    out = gh("run", "view", run_id, "--json", "status,conclusion,jobs")
    try:
        d = json.loads(out)
    except ValueError:
        return "?", "?", []
    return d.get("status", "?"), d.get("conclusion") or "-", d.get("jobs") or []


def kirmizi_iskont(run_id: str, ad: str) -> None:
    """Kırmızı işin logunu bas — ham API, son 40 satır, `e: file` süzgeçli."""
    jid = ""
    _, _, jobs = durum(run_id)
    for j in jobs:
        if j.get("name") == ad:
            jid = str(j.get("databaseId", ""))
    if not jid:
        return
    env = dict(os.environ, GH_TOKEN=os.environ.get("GITHUB_TOKEN", ""))
    r = subprocess.run(
        ["gh", "api", "repos/%s/actions/jobs/%s/logs" % (os.environ.get("REPO", ""), jid)],
        capture_output=True, text=True, env=env,
    )
    satirlar = [s for s in (r.stdout or "").splitlines()
                if "e: file" in s or "error:" in s or "What went wrong" in s]
    print("\n--- HATA SATIRLARI (%s) ---" % ad)
    for s in satirlar[:12]:
        # Zaman damgasını at: `2026-12-13T17:29:04.7710242Z e: file://...`
        print("  " + s.split("Z ", 1)[-1][:220])
    if not satirlar:
        print("  (log alınamadı — REPO ortam değişkeni gerekli)")


def main(argv: list[str]) -> int:
    run_id = next((a for a in argv if a.isdigit()), None) or son_kosu()
    if not run_id:
        print("ci-izle: koşu bulunamadı", file=sys.stderr)
        return 2
    print("ci-izle: koşu %s izleniyor (20 sn aralık)" % run_id)
    bas = time.time()
    gorulen: dict[str, str] = {}
    while time.time() - bas < UST_SINIR_S:
        st, son, jobs = durum(run_id)
        for j in jobs:
            ad = j.get("name", "?")
            js, jc = j.get("status", "?"), j.get("conclusion") or "-"
            if gorulen.get(ad) != jc:
                gorulen[ad] = jc
                sn = int(time.time() - bas)
                # [2026-12-14] `cancelled` bir HATA değil: elle/otomatik iptal.
                # Ölçüldü: kendi koşum iptal edilince izleyici "KIRMIZI" dedi,
                # oysa işler `success` idi. Yanlış pozitif üreten araç susturulur.
                if jc not in ("-", "success", "skipped", "cancelled", "neutral"):
                    print("  [%3ds] ✗ %-34s %s" % (sn, ad, jc))
                    kirmizi_iskont(run_id, ad)
                    print("\nci-izle: KIRMIZI — %.1f dk. Kalan işler zaten koşmaz."
                          % ((time.time() - bas) / 60))
                    return 1
                if js == "completed":
                    print("  [%3ds] ✓ %-34s %s" % (sn, ad, jc))
        if st == "completed":
            iyi = son == "success"
            print("\nci-izle: %s — %.1f dk" % ("YEŞİL" if iyi else "KIRMIZI", (time.time() - bas) / 60))
            return 0 if iyi else 1
        time.sleep(ARALIK_S)
    print("ci-izle: süre sınırı (%d dk) — koşu hâlâ sürüyor" % (UST_SINIR_S // 60))
    return 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
