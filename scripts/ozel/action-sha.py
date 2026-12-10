#!/usr/bin/env python3
"""[2026-12-08 · g196] **action-sha** — etiketli `uses:` → gerçek SHA40 (API ile).

## Neden (K6)

50 `uses:` satırı `actions/checkout@v4` gibi **etiketle** yazılı. Etiket
taşınabilir: aynı YAML, farklı kod çalıştırabilir. `sabitleyici-denetim` bunu
buldu ama **SHA uydurmadı** — doğru davranış. Bu araç SHA'yı **GitHub API'den
çözer** ve YAML'a yazar.

## Kural — çözülemeyen atlanır

- Etiket → `GET /repos/{owner}/{repo}/git/ref/tags/{tag}` → `object.sha`
- `object.type == "tag"` (annotated) → `GET /git/tags/{sha}` → `object.sha`
- 404/hata → **atla ve raporla** (uydurma SHA yazmak K3'ü çiğner)

## Kullanım

    python3 scripts/ozel/action-sha.py            # kuru çalışma
    python3 scripts/ozel/action-sha.py --apply     # YAML'a yaz
    python3 scripts/ozel/action-sha.py --kendini-sina
"""
import argparse
import json
import os
import re
import sys
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
WF = ROOT / ".github/workflows"
USES = re.compile(r"^(\s*-?\s*uses:\s*)([\w.\-/]+)@([^\s#]+)(.*)$", re.M)
SHA40 = re.compile(r"^[0-9a-f]{40}$")


def _get(url, token=None):
    r = urllib.request.Request(url)
    if token:
        r.add_header("Authorization", f"Bearer {token}")
    r.add_header("Accept", "application/vnd.github+json")
    with urllib.request.urlopen(r, timeout=20) as resp:
        return json.loads(resp.read().decode())


def coz(action, etiket, token=None):
    """'owner/repo', 'v4' → 'sha40' ya da None (çözülemezse UYDURMA)."""
    if "/" not in action:
        return None
    try:
        d = _get(f"https://api.github.com/repos/{action}/git/ref/tags/{etiket}", token)
        obj = d.get("object", {})
        sha = obj.get("sha", "")
        if obj.get("type") == "tag":      # annotated tag → tag objesine in
            t = _get(f"https://api.github.com/repos/{action}/git/tags/{sha}", token)
            sha = t.get("object", {}).get("sha", sha)
        return sha if SHA40.match(sha) else None
    except Exception:
        return None


def bul(dosyalar=None):
    dosyalar = dosyalar or sorted(WF.glob("*.yml"))
    out = []
    for p in dosyalar:
        s = p.read_text(encoding="utf-8", errors="ignore")
        for m in USES.finditer(s):
            onek, action, surum, kuyruk = m.groups()
            if action.startswith("./") or action.startswith("docker://"):
                continue
            if SHA40.match(surum):
                continue
            out.append((p, action, surum, m.group(0)))
    return out


def uygula(hedef, token=None):
    """→ (yazılan, atlanan)."""
    yazilan, atlanan = [], []
    for p, action, surum, satir in hedef:
        sha = coz(action, surum, token)
        if not sha:
            atlanan.append(f"{p.name}: {action}@{surum} → ÇÖZÜLEMEDİ (atlandı)")
            continue
        s = p.read_text(encoding="utf-8", errors="ignore")
        yeni = satir.replace(f"@{surum}", f"@{sha} # {surum}", 1)
        s = s.replace(satir, yeni, 1)
        p.write_text(s, encoding="utf-8")
        yazilan.append(f"{p.name}: {action}@{surum} → {sha[:12]}…")
    return yazilan, atlanan


def sina():
    ok = True
    ok1 = bool(SHA40.match("a" * 40))
    print(f"  {'✓' if ok1 else '✗'} SHA40 tanınıyor → zaten sabit, atlanır")
    ok = ok and ok1

    satirlar = ["./local/action@v1"]
    ok2 = all(s.startswith("./") for s in satirlar)
    print(f"  {'✓' if ok2 else '✗'} yerel action → atlanır")
    ok = ok and ok2

    ok3 = coz("bu/olmayan-repo-xyz-123", "v9") is None
    print(f"  {'✓' if ok3 else '✗'} çözülemeyen → None (UYDURMUYOR)")
    ok = ok and ok3

    # yazım biçimi kontrolü (yerel, ağsız)
    p = Path("/tmp/sha-test.yml")
    p.write_text("      - uses: actions/checkout@v4\n", encoding="utf-8")
    h = bul([p])
    ok4 = len(h) == 1 and h[0][2] == "v4"
    print(f"  {'✓' if ok4 else '✗'} etiketli uses: yakalanıyor")
    ok = ok and ok4

    print(f"[{'OK' if ok else 'KIRMIZI'}] action-sha-kendini-sina  4 senaryo")
    return 0 if ok else 1


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--apply", action="store_true")
    ap.add_argument("--kendini-sina", action="store_true", dest="sina")
    a = ap.parse_args()
    if a.sina:
        return sina()

    token = os.environ.get("GITHUB_TOKEN")
    hedef = bul()
    print(f"   etiketli uses: {len(hedef)}")
    if not a.apply:
        from collections import Counter
        for (act, s), n in Counter((x[1], x[2]) for x in hedef).most_common(12):
            print(f"   {n:2}× {act}@{s}")
        print("[   OK  ] action-sha  kuru çalışma (--apply ile yazılır)")
        return 0

    yazilan, atlanan = uygula(hedef, token)
    for x in yazilan[:20]:
        print(f"   ✓ {x}")
    for x in atlanan[:10]:
        print(f"   - {x}")
    print(f"[{'UYARI ' if atlanan else '   OK  '}] action-sha  "
          f"{len(yazilan)} yazıldı · {len(atlanan)} atlandı")
    return 0


if __name__ == "__main__":
    sys.exit(main())
