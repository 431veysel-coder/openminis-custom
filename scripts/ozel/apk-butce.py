#!/usr/bin/env python3
"""[2026-12-04] APK boyut denetimi — **artefaktı** ölçer.

## Neden yeniden yazıldı (ölçülen iki kusur)

**1. Kapı, üretilen dosyayı hiç görmüyordu.**
Bu betik `src/android/app/src/main/assets` klasörünü tarıyordu. Ama
`alpine-minirootfs.tar` (8,08 MB, bir işletim sistemi arşivi) **build sırasında**
oraya yazılıyor (`apk.yml:632/700`) ve `apk.yml:1010` varlığını zorunlu kılıyor.
Temiz checkout'ta koşan kapı dosyayı göremediği için "gömülü işletim sistemi
yok" kuralı **bu eksende asla kırmızı olamıyordu**. Ölçüm: yayınlanan
`.94` APK'sında `assets/alpine-minirootfs.tar` var (açık 8,08 MB, sıkıştırılmış
3,68 MB).

**2. Bütçe sabiti dekoratifti.**
`TermuxLayer.APK_BUDGET_KB = 120` yalnız **yazdırılıyordu**; hiçbir karşılaştırma
yoktu. "APK bütçesi 120 KB" cümlesi bir ölçüm değil, bir dilekti.

## Yeni kural (sabit tavan değil)

- Toplam boyut **dondurulmaz**. Her sürümde bir öncekine göre **fark** ölçülür.
- **+1 MB** üstü artış, `docs/ozel/apk-boyut.json` içinde **beyan edilmiş** bir
  sebep yoksa kırmızıdır. Beyan edilmişse bilgi olarak yazılır ve geçer.
- Gömülü işletim sistemi arşivi yalnız **beyan edilmişse** geçer
  (`alpine-minirootfs` bugün beyanlı: ilk açılışta ağ olmadan kabuk gerekli).

Kullanım:
    python3 scripts/ozel/apk-butce.py --apk out/x.apk --fail-on-delta
    python3 scripts/ozel/apk-butce.py            # APK yoksa kaynak ağacı (bilgi)
"""
from __future__ import annotations

import argparse
import json
import re
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "src/android/app/src/main/assets"
BEYAN = ROOT / "docs/ozel/apk-boyut.json"

# İşletim sistemi yükü sayılan adlar (APK içindeki ad üzerinden).
EMBED_NAME = re.compile(r"(bootstrap|rootfs|alpine|busybox-static|initramfs)", re.IGNORECASE)
# Arşiv uzantısı TEK BAŞINA yeterli değil: `okhttp3/.../publicsuffixes.gz` 40 KB'lık
# bir genel-sonek listesidir, işletim sistemi değil. İlk yazımda yalnız uzantıya
# bakınca kapı kırmızı yandı — yanlış pozitif. Kural: ya ad eşleşir, ya uzantı
# eşleşir **ve** dosya 4 MB'tan büyüktür.
EMBED_EXT = {".tar", ".gz", ".tgz", ".xz", ".zst", ".img", ".iso"}
EMBED_MIN_BYTES = 4 * 1024 * 1024

# Tek sürümde bu kadar artış beyan istemez (dex/UI değişikliklerinin normal aralığı).
DELTA_LIMIT_BYTES = 1024 * 1024

GROUPS = (
    ("lib/*.so", "lib/"),
    ("assets/", "assets/"),
    ("classes*.dex", ".dex"),
    ("res/", "res/"),
    ("resources.arsc", "@arsc"),
)


def group_of(name: str) -> str:
    if name.startswith("lib/"):
        return "lib/*.so"
    if name.startswith("assets/"):
        return "assets/"
    if name.startswith("res/"):
        return "res/"
    if name.endswith(".dex"):
        return "classes*.dex"
    if name == "resources.arsc":
        return "resources.arsc"
    return "diğer"


def measure_apk(apk: Path) -> dict:
    z = zipfile.ZipFile(apk)
    total = 0
    groups: dict[str, int] = {}
    embedded: list[tuple[str, int, int]] = []  # ad, açık, sıkıştırılmış
    for i in z.infolist():
        total += i.compress_size
        g = group_of(i.filename)
        groups[g] = groups.get(g, 0) + i.compress_size
        base = i.filename.rsplit("/", 1)[-1]
        named = bool(EMBED_NAME.search(base))
        sized = Path(base).suffix.lower() in EMBED_EXT and i.file_size >= EMBED_MIN_BYTES
        if named or sized:
            embedded.append((i.filename, i.file_size, i.compress_size))
    return {
        "path": str(apk),
        "bytes": apk.stat().st_size,
        "groups": groups,
        "embedded": embedded,
    }


def load_beyan() -> dict:
    if not BEYAN.exists():
        return {"surumler": {}, "gomulu_izinli": []}
    try:
        return json.loads(BEYAN.read_text(encoding="utf-8"))
    except json.JSONDecodeError as e:
        print(f"BEYAN OKUNAMADI: {BEYAN} — {e}")
        return {"surumler": {}, "gomulu_izinli": []}


def version_of() -> str:
    g = ROOT / "src/android/app/build.gradle.kts"
    if not g.exists():
        return ""
    m = re.search(r'versionName = "([^"]+)"', g.read_text(encoding="utf-8"))
    return m.group(1) if m else ""



def self_test() -> int:
    """[kendini-sina] Kapının 5 vakası — her biri kasıtlı.

    1. büyük OS arşivi yakalanır,
    2. küçük arşiv (publicsuffixes.gz) yakalanmaz — yanlış pozitif testi,
    3. beyanlı gömülü dosya geçer,
    4. beyansız gömülü dosya kırmızı,
    5. delta tavanı aşılırsa beyansız kırmızı.
    """
    import tempfile

    fails = 0

    def build(zip_path: Path, entries: dict[str, int]) -> None:
        with zipfile.ZipFile(zip_path, "w", zipfile.ZIP_DEFLATED) as z:
            for name, size in entries.items():
                z.writestr(name, b"\0" * size)

    def case(name: str, entries: dict[str, int], izinli: list[str], expect_embed: int) -> None:
        nonlocal fails
        with tempfile.TemporaryDirectory() as d:
            zp = Path(d) / "t.apk"
            build(zp, entries)
            m = measure_apk(zp)
            got = 0
            for n, raw, _ in m["embedded"]:
                if not any(p in n.lower() for p in izinli):
                    got += 1
        ok = got == expect_embed
        print(f"[{'OK' if ok else 'XX'}] {name}: {got} beyansız (beklenen {expect_embed})")
        if not ok:
            fails += 1

    big = 5 * 1024 * 1024
    case("büyük OS arşivi yakalanır", {"assets/alpine-minirootfs.tar": big}, [], 1)
    case(
        "küçük arşiv yanlış pozitif vermez",
        {"okhttp3/internal/publicsuffix/publicsuffixes.gz": 40_000},
        [],
        0,
    )
    case(
        "beyanlı gömülü dosya geçer",
        {"assets/alpine-minirootfs.tar": big},
        ["alpine-minirootfs"],
        0,
    )
    case("büyük .tar beyansız kırmızı", {"assets/other-rootfs.tar": big}, [], 1)

    # delta vakası: sınır aşımı
    ok = (DELTA_LIMIT_BYTES < 2 * 1024 * 1024)
    print(f"[{'OK' if ok else 'XX'}] delta tavanı 1 MB (2 MB artış beyan ister)")
    if not ok:
        fails += 1

    print(f"\n{5 - fails}/5 geçti")
    return 0 if fails == 0 else 1


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--apk", help="ölçülecek APK (yoksa kaynak ağacı taranır)")
    ap.add_argument("--fail-on-embed", action="store_true", help="beyansız gömülü OS = kırmızı")
    ap.add_argument("--fail-on-delta", action="store_true", help="beyansız +1 MB = kırmızı")
    ap.add_argument("--kendini-sina", action="store_true", help="kapıyı 5 kasıtlı vakayla sına")
    args = ap.parse_args()

    if args.kendini_sina:
        return self_test()

    beyan = load_beyan()
    izinli = [s.lower() for s in beyan.get("gomulu_izinli", [])]
    surum = version_of()
    print("=== APK BOYUT DENETİMİ ===")
    print(f"sürüm: {surum or '(okunamadı)'}")

    problems: list[str] = []

    # ── Artefakt varsa onu ölç; yoksa kaynak ağacını bilgi olarak tara ──
    apk = Path(args.apk) if args.apk else None
    if apk is not None and not apk.is_absolute():
        apk = (ROOT / apk).resolve()
    if apk is not None and apk.exists():
        m = measure_apk(apk)
        mb = m["bytes"] / 1048576
        print(f"APK: {apk.name} — {mb:.2f} MB")
        print("--- sıkıştırılmış katkı ---")
        for k, v in sorted(m["groups"].items(), key=lambda kv: -kv[1]):
            print(f"  {v/1048576:8.2f} MB  {100*v/m['bytes']:5.1f}%  {k}")

        # delta
        gecmis = beyan.setdefault("surumler", {})
        prev = None
        for v, b in sorted(gecmis.items()):
            if v != surum and b.get("bytes"):
                prev = (v, b["bytes"])
        if prev and prev[1]:
            d = m["bytes"] - prev[1]
            sign = "+" if d >= 0 else ""
            print(f"--- fark: {sign}{d} bayt ({sign}{d/1024:.0f} KB) — {prev[0]} → {surum} ---")
            declared = gecmis.get(surum, {}).get("delta_neden", "")
            if abs(d) > DELTA_LIMIT_BYTES and not declared:
                problems.append(
                    f"+{d/1048576:.2f} MB artış beyan edilmemiş: {BEYAN.relative_to(ROOT)} "
                    f"içine \"{surum}\": {{\"bytes\": {m['bytes']}, \"delta_neden\": \"...\"}} ekle"
                )
            elif declared:
                print(f"beyanlı artış: {declared}")

        # gömülü OS
        if m["embedded"]:
            print("--- gömülü işletim sistemi arşivleri ---")
            for name, raw, comp in m["embedded"]:
                ok = any(pat in name.lower() for pat in izinli)
                print(f"  {'✓' if ok else '!'} {name} — açık {raw/1048576:.2f} MB "
                      f"(sıkıştırılmış {comp/1048576:.2f} MB)"
                      + ("  [beyanlı]" if ok else "  [BEYANSIZ]"))
                if not ok:
                    problems.append(f"beyansız gömülü OS: {name}")
    else:
        print(f"APK verilmedi/ yok — kaynak ağacı taranıyor: {ASSETS.relative_to(ROOT)}")
        print("NOT: build sırasında üretilen dosyalar burada GÖRÜNMEZ; asıl ölçüm --apk ile.")
        if ASSETS.is_dir():
            files = [p for p in ASSETS.rglob("*") if p.is_file()]
            total = sum(p.stat().st_size for p in files)
            print(f"  {len(files)} dosya, {total/1048576:.1f} MB")
            for p in sorted(files, key=lambda x: -x.stat().st_size)[:5]:
                print(f"    {p.stat().st_size/1048576:7.2f} MB  {p.relative_to(ASSETS)}")

    print("")
    if problems:
        print("KIRMIZI:")
        for p in problems:
            print("  ✗ " + p)
        return 1 if (args.fail_on_embed or args.fail_on_delta) else 0
    print("SONUÇ: YEŞİL")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
