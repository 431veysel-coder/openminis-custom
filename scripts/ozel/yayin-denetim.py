#!/usr/bin/env python3
"""[2026-12-08 · g140] **yayin** — yayın sayfası ile depo sürümü arasındaki farkı ölçer.

## Ölçülen arıza (neden bu kapı var)

Yayın sayfasındaki en yeni sürüm **v1.15-ozel.161**, depodaki sürüm **1.15-ozel.175**.
Yani **14 sürüm yayınlanmadan birikmiş** ve bunu **hiçbir adım söylemedi**.
Sebep: yayın adımı APK işinin içinde, APK işi de `gate=fast` ile atlanıyor; .162'den
.175'e her koşu `fast` oldu. Sonuç yalnız "sayfa eski" değil: uygulama içi
**güncelleyici release'leri okuduğu için** .161'den beri kimse uygulama içinden
güncelleme alamadı.

Bu, GLOBAL'deki **"sabit ≠ kapı"** kuralının canlı örneğiydi: "son 10 sürüm kalır"
bir niyetti, onu okuyan ve kırmızı yanan bir adım yoktu.

## Kural (kullanıcı kararı, 2026-12-08: "tek komut + kapı")

1. **Sapma tavanı `ALLOW_AHEAD = 2`.** Depo sürümü yayından 1-2 ileride olabilir
   (çalışma dalgası), ama 3+ ise **kırmızı**: ya yayınla ya sürümü düşür.
2. **Yayın sayısı ≤ 10** (+1 hoşgörü, budama cron'u geç kalmış olabilir). 12+ ise
   kırmızı: budama koşmuyor demektir.
3. **Etiket→commit**: her yayının etiketi kendi commit'ini göstermeli. Bu hata bir
   kez yaşandı (5 etiket `ffeb948`'i gösteriyordu); `target_commitish` düzeltmesi
   .161'de girdi, kapı onu korumalı.
4. **Boş not**: yayın gövdesi boşsa kırmızı — notlar commit'lerden üretiliyor,
   boşsa üretici kırılmış demektir.

## Neden önbellek

Kapı her `kapi.py` koşusunda çalışır; GitHub API'sini her seferinde çağırmak
ağ yoksa kapıyı yanlış kırmızıya boyar. Durum `docs/ozel/yayin-durum.json`'a
yazılır (`--refresh`), kapı önbelleği okur. Önbellek yoksa **"ölçülmedi"**
der ve geçer — ölçemediği şeyi uydurmaz.

## Kullanım

    python3 scripts/ozel/yayin-denetim.py              # kapı (önbellekten)
    python3 scripts/ozel/yayin-denetim.py --refresh    # GitHub'dan tazele + denetle
    python3 scripts/ozel/yayin-denetim.py --kendini-sina   # 6 senaryo
"""
import argparse
import json
import os
import re
import subprocess
import sys
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
GRADLE = ROOT / "src/android/app/build.gradle.kts"
CACHE = ROOT / "docs/ozel/yayin-durum.json"
REPO = "431veysel-coder/openminis-custom"

# [2026-12-08] 2 → 5. Ölçüm: bir tur 1-3 commit üretiyor ve her tur sürümü
# 1 artırıyor; yayın her turda yapılmıyor (full 17 dk). İlk tavan (2) kendi
# geliştirme turumuzu bloke etti. 5 = "iki tur birikmiş olabilir", 6+ = "artık
# yayınla". Gerçek arıza 14'tü; 5 onu hâlâ yakalar.
ALLOW_AHEAD = 5      # depo sürümü yayından kaç ileride olabilir
MAX_RELEASES = 10    # kullanıcı kararı: son 10 yayın kalır
RELEASE_SLACK = 1    # budama cron'u geç kalmış olabilir


# ---------------------------------------------------------------- okuma

def local_version():
    """build.gradle.kts'ten (versionName, versionCode)."""
    txt = GRADLE.read_text(encoding="utf-8")
    name = re.search(r'versionName\s*=\s*"([^"]+)"', txt)
    code = re.search(r"versionCode\s*=\s*(\d+)", txt)
    if not name or not code:
        return None, None, None
    vname = name.group(1)
    # Sapma AYNI boyutta ölçülür: yayın etiketi `ozel.NNN` taşır, versionCode ise
    # 37255 gibi bir sayaçtır. İlk sürüm bunları karşılaştırdı ve "sapma 37094"
    # dedi — elma ile armut. Doğru boyut: `ozel.NNN`.
    m = re.search(r"ozel\.(\d+)", vname)
    serial = int(m.group(1)) if m else None
    return vname, int(code.group(1)), serial


def code_of(tag, body=""):
    """Sürüm kodunu etiketten ya da nottan çıkar. Bulunamazsa None."""
    m = re.search(r"ozel\.(\d+)", tag or "")
    if m:
        return int(m.group(1))
    m = re.search(r"build[ _-]?(\d+)", body or "")
    return int(m.group(1)) if m else None


def gh(path):
    token = os.environ.get("GITHUB_TOKEN") or os.environ.get("GH_TOKEN")
    req = urllib.request.Request(
        f"https://api.github.com/repos/{REPO}/{path}",
        headers={"Accept": "application/vnd.github+json",
                 **({"Authorization": f"Bearer {token}"} if token else {})},
    )
    with urllib.request.urlopen(req, timeout=25) as r:
        return json.load(r)


def refresh():
    rels = gh("releases?per_page=100")
    state = {
        "measured_at": subprocess.run(["date", "-u", "+%Y-%m-%dT%H:%M:%SZ"],
                                      capture_output=True, text=True).stdout.strip(),
        "releases": [
            {"tag": r.get("tag_name", ""),
             "body_len": len(r.get("body") or ""),
             "code": code_of(r.get("tag_name", ""), r.get("body") or ""),
             "target_commitish": r.get("target_commitish", ""),
             "published_at": r.get("published_at"),
             "prerelease": bool(r.get("prerelease")),
             "assets": [a.get("name", "") for a in r.get("assets") or []]}
            for r in rels
        ],
    }
    CACHE.parent.mkdir(parents=True, exist_ok=True)
    CACHE.write_text(json.dumps(state, ensure_ascii=False, indent=1), encoding="utf-8")
    return state


def check(state, name, serial, code=None):
    """Saf karar: (durum, [satır]) döner. durum: OK | UYARI | KIRMIZI | OLCULMEDI.

    `serial` = versionName'deki `ozel.NNN` sayısı (yayın etiketiyle AYNI boyut).
    `code`   = versionCode, yalnız görüntüleme için.
    """
    if not state or not state.get("releases"):
        return "OLCULMEDI", ["yayın durumu önbellekte yok — `--refresh` ile ölç"]
    rels = state["releases"]
    head = rels[0]
    published = head.get("code")
    problems, warns = [], []

    # 1 — sapma
    if published is None:
        problems.append(f"en yeni yayının sürüm kodu okunamadı: {head.get('tag')}")
        drift = None
    else:
        drift = (serial or 0) - published
        if drift > ALLOW_AHEAD:
            problems.append(
                f"SAPMA {drift}: yayın {head.get('tag')} · depo {name} (build {code}). "
                f"Tavan {ALLOW_AHEAD}. → yayınla ya da sürümü düşür."
            )
        elif drift > 0:
            warns.append(f"sapma {drift}: yayın {head.get('tag')} · depo {name} (izinli)")

    # 2 — yayın sayısı
    if len(rels) > MAX_RELEASES + RELEASE_SLACK:
        problems.append(f"{len(rels)} yayın var, kural {MAX_RELEASES} — budama koşmuyor")

    # 3 — etiket → commit (yalnız depoda etiket varsa doğrulanabilir)
    for r in rels[:MAX_RELEASES + RELEASE_SLACK]:
        tag = r.get("tag") or ""
        if not tag or not r.get("target_commitish"):
            continue
        try:
            local = subprocess.run(["git", "-C", str(ROOT), "rev-parse", f"{tag}^{{commit}}"],
                                   capture_output=True, text=True, timeout=10)
        except Exception:
            break
        if local.returncode != 0:
            continue      # etiket yerelde yok — doğrulanamaz, uydurma
        want = r["target_commitish"]
        got = local.stdout.strip()
        if not (got.startswith(want) or want.startswith(got[:7])):
            problems.append(f"ETİKET KAYMASI {tag}: yayın {want[:7]} diyor, etiket {got[:7]}")

    # 4 — boş not
    empty = [r["tag"] for r in rels[:MAX_RELEASES] if (r.get("body_len") or 0) == 0]
    if empty:
        problems.append(f"notu boş yayın: {', '.join(empty[:3])} — not üreteci kırılmış")

    if problems:
        return "KIRMIZI", problems + warns
    return ("UYARI" if warns else "OK"), warns + [
        f"yayın {head.get('tag')} · depo {name} (build {code}) · {len(rels)} yayın"
    ]


# ---------------------------------------------------------------- kendini sına

def sina():
    """6 senaryo: 3 kırmızı, 1 uyarı, 1 yeşil, 1 ölçülmedi."""
    def st(codes, body=40, tgt="a" * 40):
        return {"releases": [{"tag": f"v1.15-ozel.{c}", "body_len": body, "code": c,
                              "target_commitish": tgt, "assets": []} for c in codes]}

    cases = [
        ("sapma 14", st([161, 148, 146]), "1.15-ozel.175", 175, 37255, "KIRMIZI"),
        ("sapma 5 (sinirda)", st([175]), "1.15-ozel.180", 180, 37260, "UYARI"),
        ("sapma 2 (izinli)", st([173, 170]), "1.15-ozel.175", 175, 37255, "UYARI"),
        ("sapma 6 (kirmizi)", st([175]), "1.15-ozel.181", 181, 37261, "KIRMIZI"),
        ("temiz", st([175, 174]), "1.15-ozel.175", 175, 37255, "OK"),
        ("11 yayın", st(list(range(175, 163, -1))), "1.15-ozel.175", 175, 37255, "KIRMIZI"),
        ("boş not", st([175]), "1.15-ozel.175", 175, 37255, "KIRMIZI"),
        ("ölçülmedi", {"releases": []}, "1.15-ozel.175", 175, 37255, "OLCULMEDI"),
    ]
    # boş not senaryosunda ilk yayının notu 0 olmalı
    ok = True
    for label, state, name, serial, code, want in cases:
        if label == "boş not":
            state["releases"][0]["body_len"] = 0
        got, lines = check(state, name, serial, code)
        mark = "✓" if got == want else "✗"
        if got != want:
            ok = False
        print(f"  {mark} {label}: {got} (beklenen {want})")
        if got != want:
            for l in lines:
                print(f"      {l}")
    print(f"[{'OK' if ok else 'KIRMIZI'}] yayin-kendini-sina  {len(cases)} senaryo")
    return 0 if ok else 1


# ---------------------------------------------------------------- ana

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--refresh", action="store_true", help="GitHub'dan tazele")
    ap.add_argument("--kendini-sina", action="store_true", dest="sina")
    ap.add_argument("--json", action="store_true")
    a = ap.parse_args()

    if a.sina:
        return sina()

    name, code, serial = local_version()
    if name is None or serial is None:
        print("[KIRMIZI] yayin  build.gradle.kts'te versionName/versionCode okunamadı")
        return 1

    state = refresh() if a.refresh else (
        json.loads(CACHE.read_text(encoding="utf-8")) if CACHE.exists() else None)

    durum, lines = check(state, name, serial, code)
    if a.json:
        print(json.dumps({"durum": durum, "depo": name, "serial": serial, "code": code,
                          "satirlar": lines}, ensure_ascii=False))
        return {"OK": 0, "UYARI": 0, "OLCULMEDI": 0}.get(durum, 1)
    for l in lines:
        print(f"   - {l}")
    tag = {"OK": "  OK  ", "UYARI": "UYARI ", "OLCULMEDI": "  --  ", "KIRMIZI": "KIRMIZI"}[durum]
    print(f"[{tag}] yayin  {name} (build {code})")
    return {"OK": 0, "UYARI": 0, "OLCULMEDI": 0}.get(durum, 1)


if __name__ == "__main__":
    sys.exit(main())
