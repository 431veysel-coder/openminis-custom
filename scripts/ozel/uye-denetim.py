#!/usr/bin/env python3
"""[2026-12-07 · g106] **uye-denetim** — yanlış üye/enum erişimini derlemeden yakala.

## Neden bu kapı var (ölçüm)
Bu turda **5 derleme kırmızı** yedi, hepsi aynı sınıftı:
- `.151` `Role.TOOL` yok (enum'da yalnız USER/ASSISTANT var)
- `.155` `J.Entry` — local val üzerinden nested class erişilmez
- `.154` `chip` iç içe aynı ad
- `.160` `Kind` referansı

`kotlinc` bunları yakalar ama **sınıf yolu** gerektirir (~1 GB bağımlılık).
Oysa hata sınıfı **derlemesiz** görülebilir: depoda TANIMLI bir tipin
`Tip.Uye` erişiminde `Uye` gerçekten var mı?

## Kural
1. Depoda tanımlı tipleri (enum/object/class/interface) ve **üyelerini** çıkar.
2. `Tip.Uye` biçimindeki kullanımları tara.
3. `Uye` o tipin gövdesinde yoksa → KIRMIZI (yanlış pozitif riski: uzantı
   fonksiyonlar, `companion`, import alias → bunlar `AFFEDILEN` ile geçilir).
4. Tip **başka dosyada** tanımlıysa ve üye orada yoksa da kırmızı.

Kapsam: yalnız `<repo tipi>.<BüyükHarfÜye>` — değişken/alan erişimi gürültüsü
(`item.Entry`) dışarıda kalır, çünkü orada tip bilgisi yok.
"""
import argparse
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
MAIN = ROOT / "src" / "android" / "app" / "src" / "main" / "java"
BASELINE = ROOT / "docs" / "ozel" / "uye-denetim-baseline.json"

# Tip bildirimleri
DECL = re.compile(r"^\s*(?:public |internal |private |protected )?(?:data |sealed |enum |abstract )*"
                  r"(?:class|object|interface)\s+([A-Z][A-Za-z0-9_]*)")
ENUM_ENTRY = re.compile(r"^\s{4,}([A-Z][A-Z0-9_]{1,})\s*[,(;]")
NESTED_CONST = re.compile(r"^\s+(?:const )?val ([A-Z][A-Z0-9_]{1,})\b")
FUN_IN = re.compile(r"^\s+(?:suspend )?fun ([a-z][A-Za-z0-9_]*)\(")
VAL_IN = re.compile(r"^\s+(?:override )?(?:const )?val ([a-z][A-Za-z0-9_]*)\b")
CLASS_IN = re.compile(r"^\s+(?:data |sealed |enum )*(?:class|object|interface)\s+([A-Z][A-Za-z0-9_]*)")
USAGE = re.compile(r"\b([A-Z][A-Za-z0-9_]*)\.([A-Z][A-Za-z0-9_]{1,})\b")

# Yanlış pozitif kaynakları: bilinçli olarak affedilir.
AFFEDILEN = {
    # JVM/Android sabitleri
    "Math.PI", "Integer.MAX_VALUE", "Build.VERSION",
}


ENUM_PKG: dict[str, str] = {}
# KAPALI dünya: enum tip adları. Bunlarda "depoda bir yerde var" kaçışı uygulanmaz.
ENUM_NAMES: set[str] = set()
# Aynı basit ad hem enum hem sınıf olarak tanımlıysa (`CheckResult`:
# ContextPolicy'de enum, UpdateChecker'da sealed class) kapalı-dünya kuralı
# uygulanmaz — tip çözülemez, yanlış pozitif üretir.
NON_ENUM_NAMES: set[str] = set()

# Yalnız birden fazla pakette tanımlı basit adlar — elle değil, ölçümle:
# aynı adı taşıyan enum sayısı >1 ise tip çözümü belirsizdir.
AMBIGUOUS: set[str] = set()


def enums():
    """Yalnız `enum class` → girdiler. En yüksek kesinlik: girdi listesi kapalı.

    Neden yalnız enum: 313 yanlış pozitifin çoğu iç içe tip / miras / uzantı
    kaynaklıydı (Alignment.Bottom, AgentContentPart.Text). Enum'da girdi listesi
    KAPALI olduğu için "yok" demek güvenli — ve `Role.TOOL` tam bu sınıftı.
    """
    out: dict[str, set[str]] = {}
    ENUM_PKG.clear()
    rx = re.compile(r"^\s*(?:public |internal |private |protected )?enum class (\w+)")

    for p in MAIN.rglob("*.kt"):
        lines = p.read_text(encoding="utf-8", errors="ignore").splitlines()
        # Aynı adın sınıf/arayüz bildirimlerini de topla (çakışma tespiti).
        for ln in lines:
            m2 = re.match(r"^\s*(?:public |internal |private |protected )?"
                          r"(?:data |sealed |abstract |open )*"
                          r"(?:class|interface)\s+([A-Z][A-Za-z0-9_]*)", ln)
            if m2:
                NON_ENUM_NAMES.add(m2.group(1))
        pkg = ""
        for ln in lines[:5]:
            mm = re.match(r"package\s+([\w.]+)", ln)
            if mm:
                pkg = mm.group(1)
                break
        cur = None
        for line in lines:
            m = rx.match(line)
            if m:
                cur = m.group(1)
                out.setdefault(cur, set())
                ENUM_PKG.setdefault(cur, pkg)
                ENUM_NAMES.add(cur)
                # TEK SATIRLIK enum: `enum class Action { A, B, C }` — ilk sürüm
                # bunları hiç görmüyordu (224 yanlış pozitifin ana kaynağı).
                if "{" in line:
                    body = line.split("{", 1)[1].split("}")[0]
                    for e in re.findall(r"\b([A-Z][A-Za-z0-9_]{1,})\b", body):
                        out[cur].add(e)
                    if "}" in line:
                        cur = None
                continue
            if cur is None:
                continue
            if re.match(r"^}", line):
                cur = None
                continue
            bare = line.strip()
            if not bare or bare.startswith(("//", "*", "/*")) or "fun " in bare or "val " in bare:
                continue
            # GİRDİ SATIRI: birden çok girdi tek satırda olabilir
            # (`NONE, V2_ANCHOR_UNRESOLVED, ...`). İlk sürüm yalnız ilkini
            # görüyordu → 26 yanlış pozitif.
            if re.match(r"^[A-Z][A-Za-z0-9_]*\s*[(,;{]", bare) or re.match(r"^[A-Z][A-Za-z0-9_]*$", bare):
                for tok in re.findall(r"\b([A-Z][A-Za-z0-9_]{1,})\b", bare.split("=")[0]):
                    out[cur].add(tok)
    return out


def declarations():
    """tip → {üyeler} ; aynı ad iki dosyada varsa birleştirilir."""
    types: dict[str, set[str]] = {}
    for p in MAIN.rglob("*.kt"):
        text = p.read_text(encoding="utf-8", errors="ignore")
        cur = None
        depth = 0
        for line in text.splitlines():
            m = DECL.match(line)
            if m:
                cur = m.group(1)
                types.setdefault(cur, set())
                depth = line.count("{") - line.count("}")
                continue
            if cur is None:
                continue
            for rx in (ENUM_ENTRY, NESTED_CONST, FUN_IN, VAL_IN, CLASS_IN):
                m = rx.match(line)
                if m:
                    types[cur].add(m.group(1))
                    break
            depth += line.count("{") - line.count("}")
            if depth <= 0 and line.strip().endswith("}"):
                cur = None
    return types


def scan(types: dict[str, set[str]]):
    problems = []
    tok = re.compile(r"[A-Za-z_][A-Za-z0-9_]*")
    for p in MAIN.rglob("*.kt"):
        rel = str(p.relative_to(MAIN))
        text_lines = p.read_text(encoding="utf-8", errors="ignore").splitlines()
        file_pkg = ""
        for ln in text_lines[:5]:
            mm = re.match(r"package\s+([\w.]+)", ln)
            if mm:
                file_pkg = mm.group(1)
                break
        # Açık import: basit ad → TAM YOL. `import androidx...Alignment` ile
        # depodaki `Alignment` aynı basit ada sahip; basit adla eşleştirmek
        # yanlış pozitif üretiyordu, tam yolla eşleştiriyoruz.
        imp = {}
        for x in text_lines[:120]:
            m = re.match(r"import\s+([\w.]+)", x)
            if m:
                imp[m.group(1).rsplit(".", 1)[-1]] = m.group(1)
        for i, line in enumerate(text_lines, 1):
            imports_type = True
            if line.lstrip().startswith(("//", "*", "/*", "import ")):
                continue
            for m in USAGE.finditer(line):
                typ, member = m.group(1), m.group(2)
                if f"{typ}.{member}" in AFFEDILEN:
                    continue
                if typ not in types:
                    continue          # depo tipi değil — bu kapının konusu değil
                # PAKET EŞLEŞMESİ: `Alignment` gibi ad çakışmaları (androidx vs
                # depo) yanlış pozitif üretiyordu. Yalnız aynı pakette ya da
                # açıkça import edilmiş tip denetlenir.
                ep = ENUM_PKG.get(typ, "")
                # Açık import KAZANIR: dosya `androidx...Alignment` import
                # ediyorsa aynı paketteki depo tipi değil, o kullanılıyor.
                if typ in imp and imp[typ] != f"{ep}.{typ}":
                    continue
                if ep and ep != file_pkg and imp.get(typ) != f"{ep}.{typ}":
                    continue
                # Aynı basit ada sahip BİRDEN FAZLA enum varsa (ör. androidx
                # `Alignment` ile depodaki `Alignment`) tip çözülemez → atla.
                # Çözümsüz ada dayanan kapı, yanlış pozitif üretir.
                if sum(1 for t, p_ in ENUM_PKG.items() if t == typ) > 1:
                    # Belirsiz: yalnız dosya bu tipi AÇIKÇA import ediyorsa denetle.
                    if imp.get(typ) != f"{ep}.{typ}":
                        continue
                if member in types[typ]:
                    continue
                # Sınıf gövdesinden miras/companion olabilir: aynı üye BAŞKA
                # tipte de tanımlıysa (ör. ortak enum) yanlış pozitif sayma.
                if any(member in v for v in types.values()):
                    continue
                # İç içe tip bildirimi (`AgentContentPart.Text` bir nested class):
                # tek düzeyli ayrıştırıcı bunu kaçırıyordu → 1341 yanlış pozitif.
                #
                # [2026-12-13 · ÖLÇÜLDÜ, KAPI ÖLMÜŞTÜ] Bu kaçış **depo geneliydi**:
                # herhangi bir dosyada `Table` diye bir ad varsa `ReplyFormat.Table`
                # kabul ediliyordu. Oysa **enum'un girdi listesi KAPALIDIR** — enum'a
                # başka dosyadan girdi eklenemez, yalnız uzantı fonksiyonu eklenir.
                # Sonuç: `ReplyFormat.Table` (var olmayan üye) kapıdan geçti, ancak
                # CI'da derleyici yakaladı. Kanıt: `_declared_names()` içinde 'Table'
                # True dönüyordu.
                #
                # Düzeltme: enum için kaçış YOK; sınıf/arayüz için dosya kapsamlı.
                if typ not in ENUM_NAMES or typ in NON_ENUM_NAMES:
                    if member in _declared_names():
                        continue
                # Tipin kendi içinde tanımı (dosya düzeyinde `fun X.y()` uzantısı)
                if re.search(r"fun\s+" + typ + r"\." + member, _all_text(), re.S):
                    continue
                problems.append((rel, i, typ, member, line.strip()[:90]))
    return problems


_DECLARED = None


def _declared_names() -> set:
    """Depoda bir yerde BİLDİRİLMİŞ her ad (iç içe tip, enum girdisi, fun, val)."""
    global _DECLARED
    if _DECLARED is None:
        names = set()
        rx = re.compile(
            r"\b(?:class|object|interface|fun|val|var)\s+([A-Za-z][A-Za-z0-9_]*)"
        )
        entry = re.compile(r"^\s{4,}([A-Z][A-Z0-9_]{1,})\s*[,(;]", re.M)
        for p in MAIN.rglob("*.kt"):
            t = p.read_text(encoding="utf-8", errors="ignore")
            names.update(rx.findall(t))
            names.update(entry.findall(t))
        _DECLARED = names
    return _DECLARED


_ALL = None


def _all_text() -> str:
    global _ALL
    if _ALL is None:
        _ALL = "\n".join(p.read_text(encoding="utf-8", errors="ignore") for p in MAIN.rglob("*.kt"))
    return _ALL


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--update", action="store_true")
    ap.add_argument("--verbose", action="store_true")
    a = ap.parse_args()

    types = enums()
    probs = scan(types)
    keys = sorted({f"{t}.{m}" for _, _, t, m, _ in probs})
    base = json.loads(BASELINE.read_text()) if BASELINE.exists() else ({} if a.update else {})

    if a.update:
        BASELINE.parent.mkdir(parents=True, exist_ok=True)
        BASELINE.write_text(json.dumps({"known": keys}, indent=1))
        print(f"baseline: {len(keys)} bilinen yanlış üye")
        return 0

    known = set(base.get("known", []))
    new = [k for k in keys if k not in known]
    fixed = sorted(known - set(keys))
    for f in fixed:
        print(f"[BORÇ KAPANDI] {f}")

    if a.verbose:
        for rel, ln, t, mbr, txt in probs:
            print(f"  {rel}:{ln}  {t}.{mbr}   | {txt}")

    if new:
        print(f"[KIRMIZI] uye-denetim  {len(new)} bilinmeyen üye erişimi")
        for k in new[:15]:
            hit = next(x for x in probs if f"{x[2]}.{x[3]}" == k)
            print(f"   - {k}  ({hit[0]}:{hit[1]})")
        print("  Kural: depoda tanımlı bir tipin üyesi kullanılıyorsa üye GERÇEKTEN var olmalı.")
        return 1
    print(f"[   OK  ] uye-denetim  {len(types)} tip · {len(known)} bilinen · yeni yok")
    return 0


if __name__ == "__main__":
    sys.exit(main())
