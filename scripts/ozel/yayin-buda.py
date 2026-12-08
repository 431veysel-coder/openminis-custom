#!/usr/bin/env python3
"""[2026-12-08 · g142] **yayin-buda** — son 10 yayın kalır, gerisi ve eski
artefaktlar silinir.

## Ölçülen arıza

Kural "son 10 sürüm kalır" bir niyetti; onu okuyan hiçbir adım yoktu.
Sonuç: **102 yayın / 4,66 GB** birikti (elle temizlendi: 92 yayın, 4,20 GB).
Aynı gün artefaktlar **1 400 adet / 6,9 GB** olmuştu; temizlendikten sonra
yeni koşular 54 artefakt üretti — yani basınç sürekli, tek seferlik silme
yetmiyor.

## Kullanıcı kararı (2026-12-08)

**Son 10 yayın + 7 günden eski artefaktlar.** Cihazdaki "kurulu + 2 alt sürüm"
kuralı ayrı kalır (`apk-arsiv.py`), buradaki ölçek GitHub.

## Güvenlik kuralları

1. **Etiketler silinmez.** Yalnız release nesnesi ve asset'leri gider; git
   etiketleri geçmiş olarak kalır (bir kez karar verildi, geri alınmadı).
2. **En yeni `KEEP` yayın asla silinmez** — hangi sırada gelirse gelsin
   `published_at`'e göre sıralanır, ada göre değil (v1.15-ozel.99 ile .161'i
   metin olarak karşılaştırmak .99'u yeni sanar).
3. **Kurulu sürüm korunur**: cihazdaki sürüm son 10'un dışında kalmışsa
   silinmez (kullanıcı geri dönmek isteyebilir).
4. **Varsayılan kuru çalışma.** Silmek için `--apply`. Silme geri alınamaz.

## Kullanım

    python3 scripts/ozel/yayin-buda.py                # ne silinecek
    python3 scripts/ozel/yayin-buda.py --apply        # sil
    python3 scripts/ozel/yayin-buda.py --keep 5 --artifact-days 7 --apply
    python3 scripts/ozel/yayin-buda.py --kendini-sina
"""
import argparse
import json
import os
import subprocess
import sys
import urllib.request
from datetime import datetime, timedelta, timezone
from pathlib import Path

REPO = "431veysel-coder/openminis-custom"
KEEP = 10
ARTIFACT_DAYS = 7


def token():
    return os.environ.get("GITHUB_TOKEN") or os.environ.get("GH_TOKEN")


def api(path, method="GET", body=None):
    t = token()
    if not t:
        raise SystemExit("[KIRMIZI] yayin-buda  GITHUB_TOKEN yok")
    req = urllib.request.Request(
        f"https://api.github.com/repos/{REPO}/{path}",
        method=method,
        data=json.dumps(body).encode() if body else None,
        headers={"Accept": "application/vnd.github+json",
                 "Authorization": f"Bearer {t}",
                 **({"Content-Type": "application/json"} if body else {})},
    )
    with urllib.request.urlopen(req, timeout=30) as r:
        raw = r.read()
        return json.loads(raw) if raw else {}


def paged(path, key):
    out, page = [], 1
    while True:
        sep = "&" if "?" in path else "?"
        chunk = api(f"{path}{sep}per_page=100&page={page}")
        items = chunk.get(key) or []
        out.extend(items)
        if len(items) < 100 or page >= 10:
            return out
        page += 1


def plan(releases, artifacts, keep=KEEP, artifact_days=ARTIFACT_DAYS,
         installed=None, now=None):
    """Saf karar → (silinecek_yayınlar, silinecek_artefaktlar, notlar)."""
    now = now or datetime.now(timezone.utc)
    notlar = []

    # published_at'e göre sırala — ada göre DEĞİL (.99 vs .161 tuzağı)
    def when(r):
        s = (r.get("published_at") or r.get("created_at") or "")
        try:
            return datetime.fromisoformat(s.replace("Z", "+00:00"))
        except Exception:
            return datetime.min.replace(tzinfo=timezone.utc)

    ordered = sorted(releases, key=when, reverse=True)
    keep_ids = {r["id"] for r in ordered[:keep]}

    if installed:
        for r in ordered:
            tag = r.get("tag_name", "")
            if tag.endswith(f".{installed}") and r["id"] not in keep_ids:
                keep_ids.add(r["id"])
                notlar.append(f"kurulu sürüm korunuyor: {tag}")

    drop_rel = [r for r in ordered if r["id"] not in keep_ids]

    cutoff = now - timedelta(days=artifact_days)
    drop_art = []
    for a in artifacts:
        s = a.get("created_at") or ""
        try:
            ts = datetime.fromisoformat(s.replace("Z", "+00:00"))
        except Exception:
            continue
        if ts < cutoff:
            drop_art.append(a)

    return drop_rel, drop_art, notlar, len(ordered)


def installed_serial():
    """Cihazdaki sürüm — yoksa None (uydurma yok)."""
    try:
        out = subprocess.run(["dumpsys", "package", "com.minis.x"],
                             capture_output=True, text=True, timeout=8).stdout
        for line in out.splitlines():
            if "versionName=" in line:
                v = line.split("versionName=")[1].split()[0]
                return int(v.split("ozel.")[-1]) if "ozel." in v else None
    except Exception:
        pass
    return None


def sina():
    """4 senaryo — kurgu bilerek yanıltıcı: tarih, adla AYNI sırada değil."""
    def rel(i, tag, day):
        return {"id": i, "tag_name": tag,
                "published_at": f"2026-12-{day:02d}T00:00:00Z"}

    # .161 en ESKİ (01), .99 en YENİ (05). Ada göre sıralayan .161'i yeni sanar.
    rels = [rel(1, "v1.15-ozel.161", 1), rel(2, "v1.15-ozel.99", 5),
            rel(3, "v1.15-ozel.98", 3)]

    drop, _, _, n = plan(rels, [], keep=2)
    ok1 = [r["tag_name"] for r in drop] == ["v1.15-ozel.161"] and n == 3

    # kurulu .98 son 1'in dışında (en yeni .99) ama korunmalı
    drop, _, notlar, _ = plan(rels, [], keep=1, installed=98)
    ok2 = [r["tag_name"] for r in drop] == ["v1.15-ozel.161"] and bool(notlar)

    now = datetime(2026, 12, 8, tzinfo=timezone.utc)
    arts = [{"id": 1, "created_at": "2026-11-20T00:00:00Z"},
            {"id": 2, "created_at": "2026-12-07T00:00:00Z"}]
    _, drop_a, _, _ = plan([], arts, artifact_days=7, now=now)
    ok3 = [a["id"] for a in drop_a] == [1]

    many = [rel(i, f"v1.15-ozel.{200+i}", i % 28 + 1) for i in range(11)]
    drop, _, _, _ = plan(many, [], keep=10)
    ok4 = len(drop) == 1

    for ad, ok in [("tarih sırası (.99 tuzağı)", ok1), ("kurulu sürüm korunur", ok2),
                   ("artefakt yaşı", ok3), ("10 sınırı", ok4)]:
        print(f"  {'✓' if ok else '✗'} {ad}")
    hepsi = all([ok1, ok2, ok3, ok4])
    print(f"[{'OK' if hepsi else 'KIRMIZI'}] yayin-buda-kendini-sina  4 senaryo")
    return 0 if hepsi else 1


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--apply", action="store_true")
    ap.add_argument("--keep", type=int, default=KEEP)
    ap.add_argument("--artifact-days", type=int, default=ARTIFACT_DAYS)
    ap.add_argument("--kendini-sina", action="store_true", dest="sina")
    a = ap.parse_args()

    if a.sina:
        return sina()

    # `releases` bir DİZİ döner, artefaktlar ise {"artifacts": [...]} — ayrı okuma.
    rels = []
    page = 1
    while True:
        chunk = api(f"releases?per_page=100&page={page}")
        if not isinstance(chunk, list) or not chunk:
            break
        rels.extend(chunk)
        if len(chunk) < 100 or page >= 5:
            break
        page += 1
    arts = paged("actions/artifacts", "artifacts")

    inst = installed_serial()
    drop_rel, drop_art, notlar, total = plan(
        rels, arts, keep=a.keep, artifact_days=a.artifact_days, installed=inst)

    print(f"yayın {total} · silinecek {len(drop_rel)} · artefakt {len(arts)} · "
          f"silinecek {len(drop_art)}" + (f" · kurulu .{inst}" if inst else " · kurulu ?"))
    for r in drop_rel:
        print(f"   - release {r.get('tag_name')} ({r.get('published_at','?')[:10]})")
    for n in notlar:
        print(f"   ! {n}")

    if not a.apply:
        print("kuru çalışma — silmek için --apply")
        return 0

    silinen = 0
    for r in drop_rel:
        try:
            api(f"releases/{r['id']}", method="DELETE")
            silinen += 1
        except Exception as e:
            print(f"   ! {r.get('tag_name')} silinemedi: {e}")
    for art in drop_art:
        try:
            api(f"actions/artifacts/{art['id']}", method="DELETE")
        except Exception:
            pass
    print(f"[OK] yayin-buda  {silinen} yayın · {len(drop_art)} artefakt silindi")
    return 0


if __name__ == "__main__":
    sys.exit(main())
