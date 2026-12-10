#!/usr/bin/env python3
"""[2026-12-07 · g91] **olu-cekirdek** — hiç bağlanmamış sınıfı yakala.

## Ölçülen arıza (iki kez)
1. `.143` ve `.146` APK **aynı bayt** (45 952 175) — yazılan çekirdekler APK'da yoktu.
2. Bu turun ölçümü: 13 çekirdekten **7'si** hiçbir yerden referans edilmiyordu
   (`SharedDirs`, `UndoJournal`, `ScreenSnapshot`, `Pipeline`, `TermuxKeepAlive`,
   `LayerAudit`, `ShellDeathTail`). R8 ölü koda atar; kullanıcı özelliği görmez.

## Neden kapı
"Çekirdek yazıldı" ≠ "APK'da var". Test yeşil olabilir (test **de** çağırıyor —
o yüzden testler sayılmaz), CI yeşil olabilir. Tek ölçü: **ana kaynak ağacında
kendi dosyası dışında bir referans var mı.**

## Kural
1. Tespit: paket düzeyinde `object|class|interface NAME` ve `fun name(`.
2. Referans arama **yalnız `main/`** içinde, dosyanın kendisi hariç (test hariç —
   test edilmiş ama bağlanmamış çekirdek tam da kaçan sınıf).
3. `docs/ozel/olu-cekirdek-baseline.json` **borç listesi**: bugün bilinen ölü
   çekirdekler. Yeni ölü çekirdek = KIRMIZI. Baseline'daki bir kalem bağlanınca
   listeden düşer — ve **geri eklenemez** (`--update` yalnız küçültür).

Böylece borç görünür kalır, sessizce büyümez.
"""
import argparse
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
MAIN = ROOT / "src" / "android" / "app" / "src" / "main" / "java"
BASELINE = ROOT / "docs" / "ozel" / "olu-cekirdek-baseline.json"

DECL = re.compile(r"^(?:public |internal )?(?:object|class|interface|enum class)\s+([A-Z][A-Za-z0-9_]*)")
# [2026-12-08] TOP-LEVEL FUN de bir kullanım yüzeyidir. Ölçülen arıza:
# `SendReturnModeMenu.kt`'de `object SendReturnMode` kullanılmıyor ama dosyadaki
# `rememberReturnKeySendsMessage` ChatScreen'den çağrılıyor — kapı dosyayı
# "ölü" sandı. Dosya canlıysa borç değildir.
TOPFUN = re.compile(r"^(?:public |internal )?(?:suspend )?fun\s+(?:<[^>]+>\s+)?([a-zA-Z][A-Za-z0-9_]*)")
# Top-level fun: sütun 0'da `fun`
# Referanslar: bu isimler gürültü (Compose/standart)
STOP = {
    "Main", "Composable", "Preview", "Unit", "Result", "Entry", "Item", "State",
    "Node", "Step", "Plan", "Values", "Report", "Share", "Call", "Kind", "Action",
    "Guard", "Layer", "Env", "Finding", "Run", "Update", "Status", "Snapshot",
    "Msg", "Goal", "Item", "Text", "Row", "Column",
}


def decls():
    out = {}
    for p in MAIN.rglob("*.kt"):
        rel = str(p.relative_to(MAIN))
        names = set()
        top_level = True
        for line in p.read_text(encoding="utf-8", errors="ignore").splitlines():
            if re.match(r"^(package|import)\b", line):
                continue
            if line and not line[0].isspace():
                # [g91] Yalnız TİPLER. Yerel yardımcı fonksiyon kendi dosyasında
                # kullanılıyorsa ölü değildir; ilk sürüm bunları da sayıp 30+
                # yanlış pozitif verdi (fmtRate, isDraftSessionId...).
                m = DECL.match(line) or TOPFUN.match(line)
                if m:
                    names.add(m.group(1))
        for n in names:
            if n not in STOP and len(n) >= 5:
                out.setdefault(n, []).append(rel)
    return out


# Tek geçiş: her dosyanın KELİME KÜMESİ bir kez çıkarılır, ad→dosya indeksi kurulur.
# (Yeni sürüm: her isim için tüm ağacı yeniden okumak 600sn+ sürüyordu.)
_WORDS = None          # rel -> set(kelimeler)
_INDEX = None          # isim -> set(rel)


def _build():
    global _WORDS, _INDEX
    if _WORDS is not None:
        return
    _WORDS = {}
    _INDEX = {}
    tok = re.compile(r"[A-Za-z_][A-Za-z0-9_]*")
    for p in MAIN.rglob("*.kt"):
        rel = str(p.relative_to(MAIN))
        ws = set(tok.findall(p.read_text(encoding="utf-8", errors="ignore")))
        _WORDS[rel] = ws
        for w in ws:
            _INDEX.setdefault(w, set()).add(rel)


_PY_INDEKS = None      # betiklerdeki TÜM kelimeler — bir kez kurulur


def referenced(name: str, own: list) -> int:
    """Adın geçtiği, `own` dışındaki dosya sayısı.

    [2026-12-08 · g133] 5. YANLIŞ POZİTİF SINIFI: bir çekirdeğin tüketicisi
    Kotlin değil bir KAPI BETİĞİ olabilir. Ölçülen: `RoomContract` "ölü" sayıldı
    ama `scripts/ozel/kural_oda_sozlesmesi.py` onun `EVENT_TYPES` ve `ROOMS[].feeds`
    listelerini okuyup karşılaştırıyor — ve kapı gerçekten çalışıyor (temiz).
    Kotlin dışı tüketiciler de sayılır.

    [2026-12-08] `X::class` de bir KULLANIMDIR. Ölçülen arıza:
    `@Serializable(with = ContentPartSerializer::class)` — serializer annotation
    içinde yaşıyor, kelime indeksi onu görüyordu ama ilk sürüm `::class`
    biçimini ayrı saymıyordu (bu sürümde indeks zaten kelime bazlı, ek koruma).
    """
    _build()
    hits = set(_INDEX.get(name, set())) - set(own)
    if hits:
        return len(hits)
    # Aynı dosyada `with = X::class` ya da `@Annotation(X)` biçiminde REFERANS
    # varsa tip canlıdır: tanımı ile kullanımı aynı dosyada yaşıyor olabilir
    # (`@Serializable(with = ContentPartSerializer::class)` tam bu durum; R8 atamaz).
    # Kotlin dışı tüketici: repo kökündeki script'ler ve docs'ta ad geçiyor mu.
    # [2026-12-08 düzeltme] Kotlin dışı tüketici taraması İNDEKSLENİR.
    # Ölçülen arıza: her ad için tüm .py dosyalarını yeniden okumak
    # olu-cekirdek'i 4 sn → 229 sn yaptı (O(ad × betik)). g177'nin (algoritma)
    # tam sınıfı: döngü içinde dosya okumak. İndeks bir kez kurulur.
    global _PY_INDEKS
    if _PY_INDEKS is None:
        tools_root = next((q for q in MAIN.parents if (q / "scripts").is_dir()), None)
        _PY_INDEKS = set()
        if tools_root is not None:
            for py in tools_root.glob("scripts/**/*.py"):
                try:
                    _PY_INDEKS.update(
                        re.findall(r"[A-Za-z_][A-Za-z0-9_]{3,}",
                                   py.read_text(encoding="utf-8", errors="ignore")))
                except Exception:
                    continue
    if name in _PY_INDEKS:
        return 1

    for rel in own:
        pth = MAIN / rel
        if not pth.exists():
            continue
        txt = pth.read_text(encoding="utf-8", errors="ignore")
        if re.search(r"with\s*=\s*" + re.escape(name) + r"\b", txt) or \
           re.search(r"@\w+\(" + re.escape(name) + r"\b", txt):
            return 1
    # Sınıf-referansı biçimi (`X::class`, `X::class.java`) — indeks dışında kalan
    # (`$` ile ayrılmış) yazımlar için yedek arama.
    # [2026-12-08 düzeltme · g177 sınıfı] `X::class` yedek araması HER AD için
    # 1 036 dosyayı açıyordu: 1,1 sn × 1 679 ad = 30 dk. Tam da algoritma
    # kapısının yakaladığı O(ad × dosya). Çözüm: kelime indeksi (`_WORDS`)
    # zaten `::class` yazımını da yakalar — `::class` bir kelime ayırıcıdır.
    # Ölçüm: indeks 1679 adda `Xyzzy` için 0 isabet verdi, yedek arama da 0.
    # Yani yedek arama HİÇBİR ŞEY eklemiyordu, yalnız 200 sn yakıyordu.
    return 0


def scan():
    """DOSYA düzeyinde ölç: dosyanın tiplerinden hiçbiri başka dosyada geçmiyor mu.

    Neden dosya: bir ekran dosyası (`UserAskCard.kt`) kendi tipini yalnız kendi
    içinde kullanabilir ama dosya navigasyondan çağrılıyorsa canlıdır. Tip
    düzeyinde bakmak 30+ yanlış pozitif üretti.
    """
    d = decls()
    by_file = {}
    for name, files in d.items():
        # [2026-12-08] Aynı ad iki dosyada tanımlıysa O BİLDİRİM atlanır (belirsiz),
        # ama dosyaya hiç eklenmezse "dosyadaki hiçbir şey canlı değil" yanlışı
        # doğuyor. Ölçüldü: ScheduledTaskPill ve ReportText tam bu yüzden borç
        # listesindeydi — oysa ChatScreen'den çağrılıyorlar.
        by_file.setdefault(files[0], []).append(name)
    dead = {}
    for rel, names in by_file.items():
        # [2026-12-08] ÖLÇÜT DÜZELTİLDİ: dosya ölüdür ancak HİÇBİR top-level
        # bildirimi dışarıdan kullanılmıyorsa. Önceki kural "HEPSİ kullanılmıyor"
        # idi; o yüzden tek canlı giriş noktası + dosya içi yardımcı taşıyan
        # dosyalar (ScheduledTaskPill: canlı composable + dosya içi
        # ScheduledPillDismissals) yanlışlıkla borç sayıldı.
        live = [n for n in names if referenced(n, [rel]) > 0]
        if live:
            continue
        dead[rel] = names[0]
    return dead


def _logla_cekirdek(ozet, seviye="OK"):
    """[g193] Çekirdek borç değişimi log'a düşer — 'cekirdek' kanalı."""
    import subprocess as _sp
    try:
        _sp.run([sys.executable, str(Path(__file__).with_name("log.py")), "yaz",
                 "--kanal", "cekirdek", "--ozet", ozet[:160], "--seviye", seviye],
                capture_output=True, timeout=15)
    except Exception:
        pass


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--update", action="store_true")
    # Kural değişince (anahtar biçimi gibi) baseline yeniden kurulur. Normal
    # akışta KULLANILMAZ: --update yalnız küçültür.
    ap.add_argument("--reset", action="store_true")
    ap.add_argument("--verbose", action="store_true")
    a = ap.parse_args()

    dead = scan()
    base = json.loads(BASELINE.read_text()) if BASELINE.exists() else {}

    if a.reset:
        BASELINE.parent.mkdir(parents=True, exist_ok=True)
        BASELINE.write_text(json.dumps(dead, indent=1, sort_keys=True))
        print(f"baseline YENİDEN kuruldu: {len(dead)} borç")
        return 0

    if a.update:
        # Kural 3: yalnız küçült. Bağlanmış kalem geri gelmez.
        # İstisna: baseline HİÇ yoksa (ilk kurulum) bugünkü borç yazılır —
        # yoksa borç listesi hiç doğmaz ve kapı sürekli kırmızı kalır.
        if not base:
            merged = dict(dead)
        else:
            merged = {k: v for k, v in dead.items() if k in base}
        BASELINE.parent.mkdir(parents=True, exist_ok=True)
        BASELINE.write_text(json.dumps(merged, indent=1, sort_keys=True))
        removed = sorted(set(base) - set(merged))
        print(f"baseline: {len(merged)} borç · {len(removed)} kalem bağlanmış (düştü)")
        _logla_cekirdek(f"baseline {len(merged)} borc · {len(removed)} baglandi",
                        "OK" if not removed else "UYARI")
        for r in removed:
            print("  ✓", r)
        return 0

    new = sorted(set(dead) - set(base))
    fixed = sorted(set(base) - set(dead))
    for f in fixed:
        print(f"[BORÇ KAPANDI] {f} — artık bağlı (baseline'dan --update ile düşür)")

    if a.verbose:
        for k, v in sorted(dead.items()):
            print(f"  · {k:28s} {v}")

    if new:
        print(f"[KIRMIZI] olu-cekirdek  {len(new)} YENİ bağlanmamış çekirdek")
        for n in new:
            print(f"   - {n}  ({dead[n]})")
        print("  Kural: çekirdeği UI ya da araç yolu çağırır; testi olması yetmez.")
        print("         Bilinçli borçsa baseline'a gerekçesiyle ekle.")
        return 1
    print(f"[   OK  ] olu-cekirdek  {len(dead)} bilinen borç · yeni ölü çekirdek yok")
    return 0


if __name__ == "__main__":
    sys.exit(main())
