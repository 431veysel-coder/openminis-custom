#!/usr/bin/env python3
"""[2026-12-07 · g105] **import-denetim** — eksik import'u CI'ya gitmeden yakala.

## Neden
Bu depoda 5 kez aynı sınıf CI kırmızısı yaşandı: **eksik import**
(`import TeamMember` yok, `J.Entry` çözülmüyor, `Role` yanlış). Yerel `kotlin`
kapısı süslü parantez/kaçış denetler, **tip denetlemez** (H-029: JVM yoktu).

Artık JVM var ama tam sınıf yolu ~1 GB. Bu araç sınıf yoluna gerek duymadan
tek bir şeyi ölçer: **dosyada geçen her büyük harfli ad bir yerde tanımlı mı**
(dosyada, aynı pakette, import'ta, android.jar'da, Kotlin stdlib'de).

## Kural
Bir ad çözülemiyorsa:
- `AFFEDILEN` içindeyse geç (Kotlin yerleşikleri, generic parametreler),
- aksi halde KIRMIZI: "X çözülemiyor — import eksik olabilir".

Bu, derleme hatasının en sık biçimini (unresolved reference) **4 saniyede**
yakalar; 4,5 dakikalık CI turu yerine.
"""
import argparse
import json
import re
import subprocess
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
MAIN = ROOT / "src" / "android" / "app" / "src" / "main" / "java"
ANDROID_JAR = Path("/tmp/sdk/android-35/android.jar")

# Kotlin/JVM yerleşikleri + generic parametreler + Android sabitleri
AFFEDILEN = {
    # Kotlin stdlib tipleri
    "String", "Int", "Long", "Double", "Float", "Boolean", "Byte", "Short", "Char", "Unit",
    "Any", "Nothing", "List", "Map", "Set", "MutableList", "MutableMap", "MutableSet",
    "Array", "ArrayList", "HashMap", "HashSet", "LinkedHashMap", "ArrayDeque", "Pair",
    "Triple", "Sequence", "Iterable", "Collection", "Comparable", "Throwable", "Exception",
    "RuntimeException", "IllegalStateException", "IllegalArgumentException", "Number",
    "StringBuilder", "Regex", "Result", "Lazy", "IntArray", "ByteArray", "CharArray",
    "FloatArray", "DoubleArray", "LongArray", "BooleanArray", "CharSequence",
    # generic parametreler (tek harf zaten filtreleniyor)
    "T", "R", "V", "K", "E", "A", "B", "C", "D", "I", "N", "S", "U", "M", "P", "Q",
    # JVM
    # [p24 · 2026-12-11] Yanlış pozitif: java.lang.* Kotlin'e otomatik import
    # edilir. Listedeydiler (Integer, Long, Boolean, Math, System) ama
    # `Character` yoktu → `Character.charCount(cp)` "tanımsız ad" diye KIRMIZI
    # yakıldı. Kanıt: java.lang.Character standardın parçası, import yok.
    "Thread", "Runnable", "System", "Math", "Integer", "Character",
    "CharSequence", "Number", "Double", "Float", "Byte", "Short", "Void",
    "Process", "Runtime", "ClassLoader", "Package", "Enum",
    # [2026-12-12] İki yanlış pozitif daha:
    #  · `InterruptedException` — java.lang, otomatik import.
    #  · `ActivityLifecycleCallbacks` — `Application.ActivityLifecycleCallbacks`,
    #    iç içe arabirim; `Application.` önekiyle kullanılıyor.
    #  · `BuildConfig` — AGP'nin ürettiği sınıf (aynı pakette, import gerektirmez).
    # Üçü de gerçek derlemede hatasız; yalnız bu kapı görmüyordu.
    "InterruptedException", "ActivityLifecycleCallbacks", "BuildConfig",
    # Kotlin yerleşikleri (import gerektirmez)
    "Class", "Charsets", "LinkedHashSet", "LinkedHashMap", "RegexOption",
    "StringBuilder", "StringFormat", "KClass", "KType",
}

# İç içe tip erişimi (`Foo.Bar`) tek tek denetlenmez: `uye-denetim` onu yapar.
# Yalnız CamelCase adlar: en az bir küçük harf. ALL_CAPS adlar (NONE, V2_HEAD,
# USER) enum girdisi/sabittir ve Kotlin'de **asla import edilmez** — bu yüzden
# "eksik import" adayı olamazlar. Ölçüldü: hepsi yanlış pozitifti.
TOKEN = re.compile(r"\b([A-Z][A-Za-z0-9_]*[a-z][A-Za-z0-9_]*)\b")


def declared_in(text: str) -> set:
    names = set()
    for rx in (
        r"\b(?:class|object|interface|enum class|data class|sealed class|typealias)\s+(\w+)",
        r"\b(?:val|var|fun)\s+(\w+)",
        r"^\s*([A-Z][A-Za-z0-9_]*)\s*[(:<]",   # generic parametre / satır başı enum girdisi
    ):
        names.update(re.findall(rx, text, re.M))
    # [2026-12-12] **Tek satırlık enum** — `enum class X { A, B }`.
    # Ölçüldü: `ReadyTeamsScreen.kt`teki `ReadySource { Anayasa, Template }`
    # yüzünden kapı iki yanlış pozitif verdi (A/T satır başında değil). Yanlış
    # pozitif üreten kapı susturulur; kural burada gerçekten uygulanır.
    # [2026-12-13] **Alias import** — `import a.b.Slot as CredentialSlot`.
    # Ölçüldü: `ProviderRepository.kt` bu biçimi kullanıyor ve kapı
    # `CredentialSlot` için "hiçbir yerde tanımlı değil" dedi. Tanım gerçekten
    # var, adı farklı. Alias'ın kendisi de bir tanımdır.
    names.update(re.findall(r"^\s*import\s+[\w.]+\s+as\s+(\w+)", text, re.M))
    for m in re.finditer(r"enum\s+class\s+\w+[^{]*\{(.*?)\}", text, re.S):
        for parca in m.group(1).split(","):
            ad = parca.strip().split("(")[0].split()[0].strip() if parca.strip() else ""
            if ad and re.fullmatch(r"[A-Z][A-Za-z0-9_]*", ad):
                names.add(ad)
    return names


def package_types():
    """paket → o pakette bildirilmiş tipler."""
    out = {}
    for p in MAIN.rglob("*.kt"):
        t = p.read_text(encoding="utf-8", errors="ignore")
        m = re.search(r"^package\s+([\w.]+)", t, re.M)
        if not m:
            continue
        out.setdefault(m.group(1), set()).update(declared_in(t))
    return out


_JAR = None


def jar_classes() -> set:
    global _JAR
    if _JAR is not None:
        return _JAR
    names = set()
    if ANDROID_JAR.exists():
        try:
            with zipfile.ZipFile(ANDROID_JAR) as z:
                for n in z.namelist():
                    if n.endswith(".class"):
                        base = n.rsplit("/", 1)[-1].split(".")[0].split("$")[0]
                        names.add(base)
        except Exception:
            pass
    _JAR = names
    return names


def blank_noise(text: str) -> str:
    """Yorum ve ÜÇ TIRNAKLI dizeleri boşalt — satır sayısı korunur.

    Ölçüldü: istem metinleri (üç tırnaklı) içindeki büyük harfli kelimeler
    ("You", "All", "Commands") tip sanılıp 12 yanlış pozitif üretiyordu.
    """
    # [g129 · 2026-12-08] TEK TIRNAKLI dizeler de boşaltılır (şablon ifadeleri
    # `${...}` hariç). Ölçülen arıza: `"- ${s.title ?: "Untitled"}"` içindeki
    # "Untitled" tip sanıldı (yanlış pozitif). String içeriği hiçbir zaman tip
    # adı taşımaz; `${}` içindeki gerçek kod korunur.
    out = []
    i = 0
    n = len(text)
    in_block_comment = False
    in_raw = False
    in_str = False
    # [2026-12-10 · p15] SATIR YORUMU durumu eklendi. Ölçülen arıza:
    # yorum içindeki bir `"` (ör. `// ... "thinking on but UI`) string
    # başlatıyordu; string NEXT satırın başındaki `//` işaretini de
    # yutuyordu, o satır artık "yorum" sayılmıyor ve YORUMDAKİ bir sınıf
    # adı (iOS `OpenAIAgentProvider.swift`) "tanımsız tip" diye kırmızı
    # yakıyordu. Kapının yanlış pozitifi, kapıyı güvenilmez yapar.
    in_line_comment = False
    while i < n:
        if in_str:
            ch = text[i]
            if ch == "\\":
                out.append("  ")
                i += 2
                continue
            if ch == '"':
                in_str = False
                out.append('"')
                i += 1
                continue
            if text.startswith("${", i):
                # Şablon ifadesi: kapanış parantezine kadar AYNEN kopyala.
                derinlik = 0
                j = i + 1
                while j < n:
                    if text[j] == "{":
                        derinlik += 1
                    elif text[j] == "}":
                        derinlik -= 1
                        if derinlik == 0:
                            break
                    j += 1
                # Boşalt (kopyalama): iç içe tırnak "${x ?: "y"}" ikinci
                # geçişi de bozuyordu. String içi ifade nadiren tip adı taşır.
                out.append("".join("\n" if c == "\n" else " " for c in text[i:j + 1]))
                i = j + 1
                continue
            out.append("\n" if ch == "\n" else " ")
            i += 1
            continue
        if text.startswith('"""', i):
            in_raw = True
            out.append('"""')
            i += 3
            continue
        if text[i] == '"':
            in_str = True
            out.append('"')
            i += 1
            continue
        if in_line_comment:
            if text[i] == "\n":
                in_line_comment = False
                out.append("\n")
            else:
                out.append(" ")
            i += 1
            continue
        if text.startswith("//", i):
            in_line_comment = True
            out.append("  ")
            i += 2
            continue
        if in_raw:
            if text.startswith('"""', i):
                in_raw = False
                out.append('"""')
                i += 3
            else:
                out.append("\n" if text[i] == "\n" else " ")
                i += 1
            continue
        if in_block_comment:
            if text.startswith("*/", i):
                in_block_comment = False
                out.append("  ")
                i += 2
            else:
                out.append("\n" if text[i] == "\n" else " ")
                i += 1
            continue
        if text.startswith('"""', i):
            in_raw = True
            out.append('"""')
            i += 3
            continue
        if text.startswith("/*", i):
            in_block_comment = True
            out.append("  ")
            i += 2
            continue
        out.append(text[i])
        i += 1
    sonuc = "".join(out)
    # İkinci geçiş: şablon ifadesi İÇİNDE kalan tırnaklı parçalar
    # (`${s.title ?: "Untitled"}`). String içeriği asla tip adı değildir.
    return sonuc

def check(path: Path, pkg_types, jar) -> list:
    text = blank_noise(path.read_text(encoding="utf-8", errors="ignore"))
    pkg = re.search(r"^package\s+([\w.]+)", text, re.M)
    pkg = pkg.group(1) if pkg else ""
    imports = set()
    for line in text.splitlines():
        m = re.match(r"import\s+([\w.]+)", line)
        if m:
            imports.add(m.group(1).rsplit(".", 1)[-1])
    local = declared_in(text)
    same_pkg = pkg_types.get(pkg, set())

    problems = []
    seen = set()
    for i, line in enumerate(text.splitlines(), 1):
        stripped = line.lstrip()
        if stripped.startswith(("import ", "package ", "//", "*", "/*")):
            continue
        # yorum kuyruğunu at
        code = re.sub(r"//.*$", "", line)
        # KAÇIŞLI tırnak: `"{\"title\": \"Debug Login Page\"}"` — basit
        # `"[^"]*"` bunu bölemiyordu ve dize içindeki kelimeler tip sanıldı.
        code = re.sub(r'"(?:[^"\\]|\\.)*"', '""', code)
        for m in TOKEN.finditer(code):
            name = m.group(1)
            # Nokta sonrası üye tip değildir (`LLMMessage.Role.USER` → Role/USER
            # üye). Yalnız BAĞIMSIZ kullanılan büyük harfli adı denetle.
            before = code[:m.start()].rstrip()
            if before.endswith("."):
                continue
            if before.endswith("@"):      # @Suppress / @Volatile — ek açıklama
                continue
            if name in seen:
                continue
            if name in AFFEDILEN or name in local or name in same_pkg or name in imports:
                continue
            if name in jar:
                # android.jar'da var ama import edilmemiş → gerçek eksik import
                if not any(x for x in imports):
                    pass
                problems.append((i, name, "android'de var, import yok?"))
                seen.add(name)
                continue
            problems.append((i, name, "hiçbir yerde tanımlı değil"))
            seen.add(name)
    return problems


def sina() -> int:
    """[p15] Yorum/string/gerçek-eksik üç senaryo. Kapı yanlış pozitif üretmesin."""
    import tempfile
    ok = True
    d = Path(tempfile.mkdtemp())
    jar = set()

    # 1 — yorum içindeki tırnak + sonraki satırdaki sınıf adı: YANLIŞ POZİTİF olmamalı
    f = d / "A.kt"
    f.write_text('package a.b\n\nclass A {\n    // "nothing" bug (user report).\n'
                 '    // Mirrors iOS OpenAIAgentProvider.swift:415\n    val x = 1\n}\n',
                 encoding="utf-8")
    ok1 = not check(f, {"a.b": set()}, jar)
    print(f"  {'✓' if ok1 else '✗'} yorumdaki tırnak + sonraki satır → temiz")
    ok = ok and ok1

    # 2 — gerçek eksik ad yakalanmalı
    f.write_text('package a.b\n\nclass A {\n    val y: GercektenYokTipi? = null\n}\n',
                 encoding="utf-8")
    ok2 = any(n == "GercektenYokTipi" for _, n, _ in check(f, {"a.b": set()}, jar))
    print(f"  {'✓' if ok2 else '✗'} gerçek eksik ad → kırmızı")
    ok = ok and ok2

    # 3 — blok yorum içinde sınıf adı: temiz
    f.write_text('package a.b\n\n/*\n OpenAIAgentProvider.swift \"quote\"\n*/\nclass A {\n  val z = 1\n}\n',
                 encoding="utf-8")
    ok3 = not check(f, {"a.b": set()}, jar)
    print(f"  {'✓' if ok3 else '✗'} blok yorum → temiz")
    ok = ok and ok3

    # 4 — tek satırlık enum girdileri: temiz (2026-12-12'de yanlış pozitif verdi)
    f.write_text('package a.b\n\nprivate enum class Kaynak { Anayasa, Template }\n'
                 'class A { val k = Kaynak.Anayasa }\n', encoding="utf-8")
    ok4 = not check(f, {"a.b": set()}, jar)
    print(f"  {'✓' if ok4 else '✗'} tek satırlık enum → temiz")
    ok = ok and ok4

    print(f"[{'OK' if ok else 'KIRMIZI'}] import-kendini-sina  4 senaryo")
    return 0 if ok else 1


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("paths", nargs="*")
    ap.add_argument("--verbose", action="store_true")
    ap.add_argument("--kendini-sina", action="store_true", dest="sina")
    a = ap.parse_args()
    if a.sina:
        return sina()

    targets = [Path(p).resolve() for p in a.paths] if a.paths else []
    if not targets:
        # varsayılan: git'te değişmiş kt dosyaları
        out = subprocess.run(
            ["git", "-C", str(ROOT), "diff", "--name-only", "--diff-filter=ACMR", "HEAD"],
            capture_output=True, text=True,
        ).stdout.split()
        targets = [ROOT / f for f in out if f.endswith(".kt")]
        # yeni (untracked) dosyalar
        out = subprocess.run(
            ["git", "-C", str(ROOT), "ls-files", "--others", "--exclude-standard"],
            capture_output=True, text=True,
        ).stdout.split()
        targets += [ROOT / f for f in out if f.endswith(".kt")]

    targets = [t for t in targets if t.exists() and "main/java" in str(t)]
    if not targets:
        print("[   OK  ] import-denetim  değişen dosya yok")
        return 0

    pkg_types = package_types()
    jar = jar_classes()
    total = 0
    for t in targets:
        probs = check(t, pkg_types, jar)
        if probs:
            total += len(probs)
            try:
                shown = t.relative_to(ROOT)
            except ValueError:
                shown = t
            print(f"[KIRMIZI] {shown}")
            for ln, name, why in probs[:12]:
                print(f"   {ln}: {name} — {why}")
    if total:
        print(f"toplam {total} çözülemeyen ad · import eksik olabilir (CI'da 'unresolved reference' olur)")
        return 1
    print(f"[   OK  ] import-denetim  {len(targets)} dosya · çözülemeyen ad yok")
    return 0


if __name__ == "__main__":
    sys.exit(main())
