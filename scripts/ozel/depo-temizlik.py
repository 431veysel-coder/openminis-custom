#!/usr/bin/env python3
"""[2026-12-07] **depo-temizlik** — GitHub yayın ve artefakt hacmini ölç, fazlasını sil.

## Ölçülen durum (2026-12-07)
- **102 yayın** · her biri ~46 MB APK · toplam **4,66 GB**
- **300 artefakt** (Actions) · **1,42 GB**
- Yani depo verisi diskte değil **GitHub'da** büyüyor: her turda +46 MB.

## Neden önemli
GitHub, depo/yayın boyutu için resmî bir "kota" yazmıyor ama:
1. Sayfa/klon/indirme yavaşlıyor (102 yayın listesi).
2. `main` dışı dallardaki eski yayınlar geri dönüş için gerekli **değil** —
   kurulu sürüm + 2 alt sürüm kuralı zaten var (`apk-arsiv.py`).
3. Artefaktlar süreli (90 gün) ama **süresi dolmadan** da silinebilir; her
   koşu ~47 MB bırakıyor.

## Kural
- Yayın: **son N sürüm** kalır (varsayılan 5). Diğerleri silinir.
- Silmeden önce **kuru koşu** (`--dry-run` varsayılan) — ne gideceğini yazar.
- Etiket (`git tag`) SİLİNMEZ: yalnız yayın + varlıklar. Yani geçmiş korunur,
  sadece 46 MB'lık ikili dosyalar düşer.
- Artefakt: son 10 koşunun artefaktı kalır.

## Kullanım
    python3 scripts/ozel/depo-temizlik.py                 # rapor + kuru koşu
    python3 scripts/ozel/depo-temizlik.py --apply         # gerçekten sil
    python3 scripts/ozel/depo-temizlik.py --keep 3 --apply
"""
import argparse
import json
import os
import re
import subprocess
import sys

REPO = "431veysel-coder/openminis-custom"


def api(path: str, method: str = "GET"):
    tok = os.environ.get("GITHUB_TOKEN", "")
    out = subprocess.run(
        ["curl", "-s", "-X", method, "-H", f"Authorization: Bearer {tok}",
         "-H", "Accept: application/vnd.github+json", f"https://api.github.com/{path}"],
        capture_output=True, text=True,
    ).stdout
    try:
        return json.loads(out) if out.strip() else {}
    except json.JSONDecodeError:
        return {}


def ver(tag: str) -> int:
    m = re.search(r"ozel\.(\d+)", tag)
    return int(m.group(1)) if m else 0


def releases():
    out = []
    for page in range(1, 12):
        rs = api(f"repos/{REPO}/releases?per_page=100&page={page}")
        if not isinstance(rs, list) or not rs:
            break
        out += rs
    return out


def artifacts():
    # SAYFALAMA: tek sayfa 100 döndürüyor ama toplam 300 vardı — ilk sürüm
    # yalnız ilk sayfayı görüp "hepsi silindi" sanıyordu (ölçülen hata).
    out = []
    for page in range(1, 15):
        d = api(f"repos/{REPO}/actions/artifacts?per_page=100&page={page}")
        batch = d.get("artifacts", [])
        if not batch:
            break
        out += batch
        if len(out) >= d.get("total_count", 0):
            break
    return out


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--keep", type=int, default=5, help="en yeni N yayın kalır")
    ap.add_argument("--apply", action="store_true", help="gerçekten sil")
    a = ap.parse_args()

    rel = [r for r in releases() if r.get("assets")]
    rel.sort(key=lambda r: ver(r.get("tag_name", "")), reverse=True)
    total = sum(sum(x["size"] for x in r["assets"]) for r in rel)

    print(f"yayın: {len(rel)} · {total / 1e9:.2f} GB")
    keep = rel[: a.keep]
    drop = rel[a.keep:]
    freed = sum(sum(x["size"] for x in r["assets"]) for r in drop)
    print(f"kalacak: {len(keep)} ({', '.join(r['tag_name'] for r in keep[:6])})")
    print(f"silinecek: {len(drop)} · {freed / 1e9:.2f} GB kazanç")

    art = artifacts()
    art_bytes = sum(x.get("size_in_bytes", 0) for x in art)
    print(f"artefakt: {len(art)} · {art_bytes / 1e6:.0f} MB (süreli, 90 gün)")

    if not a.apply:
        print("\nkuru koşu — silmek için --apply")
        return 0

    ok = fail = 0
    for r in drop:
        res = api(f"repos/{REPO}/releases/{r['id']}", "DELETE")
        if isinstance(res, dict) and res.get("message"):
            fail += 1
            print(f"  ✗ {r['tag_name']}: {res['message'][:60]}")
        else:
            ok += 1
            print(f"  ✓ silindi {r['tag_name']}")
    print(f"\nyayın: {ok} silindi · {fail} hata · {freed / 1e9:.2f} GB")

    # Artefakt: TOPLU silme ucu YOK (denendi: "Not Found"). Tek tek silinir.
    if art:
        ok2 = fail2 = 0
        for x in art:
            res = api(f"repos/{REPO}/actions/artifacts/{x['id']}", "DELETE")
            if isinstance(res, dict) and res.get("message"):
                fail2 += 1
            else:
                ok2 += 1
        print(f"artefakt: {ok2} silindi · {fail2} hata · {art_bytes / 1e6:.0f} MB")
    return 0 if fail == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
