"""Test kalitesi denetimi — "her zaman yeşil" test sınıfı.

## Neden var (ölçüldü, 2026-11-29)

`src/test` altında 797 dosya ve **6 821** `@Test` var. Denetimde şu sınıf
bulundu: hiçbir iddiada bulunmayan, yalnız dosya yazan / ekrana basan
"tanılama testleri". Bunlar CI'da **yeşil satır** üretir ama hiçbir regresyonu
yakalayamaz — kırmızıya dönme imkânları yoktur. Ölçülen örnekler:

  · `ctx/CtxInvarianceTest`          `print readable outputs`  → yalnız .txt yazar
  · `ctx/RoboGraphicsProbeTest`      `probes`                  → yalnız basar
  · `imagerepro/ImageReproGateTest`  `P-a4 gate runs …`        → yalnız probe()
  · `provider/CodexEmptyResponseReproTest` → `assumeTrue`, varsayılan atlanır (meşru)

Ölçüm sırasında iki kez yanlış sayı üretildi (ayrıştırıcı hatası: `@Test fun`
aynı satırdayken sonraki fonksiyona kayma; string literal içindeki `}`
kapanış sanıldı). Bu yüzden burada ayrıştırma **chunk tabanlı** ve muhafazakâr:
şüphe varsa **sessiz kalır** (yanlış pozitif kapıyı susturur).

## Ne yapar

Her `@Test` bloğu için sırayla:
  1. Gövdede assert izi var mı? (`assert*`, `assertThat`, `expect(`, `verify(`,
     `fail(`, `.isEqualTo`, `rejected(`, `check(...)`) → temiz.
  2. Fonksiyon tek satırlık delege mi? (`= checkGroup("…")`) → temiz.
     Yalnız `@Test` ve `@Ignore` sayılmaz.
  3. `assumeTrue(` / `Assume.` ile koşullu atlanan test → temiz.
  4. Adı tanılama kalıbına uyuyor mu? (`print`, `probe`, `dump`, `benchmark`,
     `bisect`, `repro`) → **uyarı**, hata değil.
  5. Yukarıdakilerin hiçbiri değil ve gövde iddiasızsa → **ihlal**.

Muafiyet: dosyada `// kapi-test-muaf: <gerekçe>` varsa atlanır.
Gerekçe zorunlu (boş muafiyet yok).

## Kullanım

    python3 scripts/ozel/test-kalite.py            # denetle
    python3 scripts/ozel/test-kalite.py --kendini-sina   # 5 vaka, 5/5 beklenir

Çıkış kodu: 0 temiz/uyarı · 1 ihlal.
"""

from __future__ import annotations

import re
import sys
from pathlib import Path

_HERE = Path(__file__).resolve()
# scripts/ozel/ altından çalışır; /tmp gibi kısa yoldan denenirse geri düşer.
ROOT = (_HERE.parents[2] / "src" / "android" / "app" / "src"
        if len(_HERE.parents) > 2
        else Path("/var/minis/shared/mxrepo/src/android/app/src"))

ASSERT = re.compile(
    r"\bassert\w*\s*\(|assertThat\s*\(|assertThrows|assertFails|expect\s*\(|verify\s*\(|"
    r"\bfail\s*\(|\.isEqualTo|\.isTrue|\.isFalse|\brejected\s*\(|\bcheck\s*\(|"
    r"assertContentEquals|checkNotNull\s*\(|throw\s+AssertionError|AssertionError\s*\("
)
DELEGATE = re.compile(r"\)\s*=\s*\w+\s*\(")
ASSUME = re.compile(r"\bassumeTrue\s*\(|\bAssume\.")
DIAGNOSTIC = re.compile(r"print|probe|dump|benchmark|bisect|repro|timings?", re.I)
TEST_ANNOT = re.compile(r"(?m)^\s*@Test\b")
MUAF = re.compile(r"(?m)^\s*//\s*kapi-test-muaf:\s*(\S.*)$")


def _blocks(text: str) -> list[str]:
    """Her öğe bir @Test'in arkasındaki metin; sonraki @Test'te kesilir."""
    return TEST_ANNOT.split(text)[1:]


def check_file(path: Path, root: Path) -> tuple[list[str], list[str]]:
    """(ihlaller, uyarılar)"""
    text = path.read_text(errors="ignore")
    if MUAF.search(text):
        return [], []
    problems: list[str] = []
    warnings: list[str] = []
    try:
        rel = path.relative_to(root)
    except ValueError:
        rel = path
    # dosyadaki iddia içeren yardımcılar (private fun ... { ... assert ... })
    helpers = set()
    for m in re.finditer(r"(?m)^\s*(?:private|internal)\s+fun\s+(\w+)", text):
        tail = text[m.end(): m.end() + 1500]
        if ASSERT.search(tail):
            helpers.add(m.group(1))
    for body in _blocks(text):
        head = body[:400]
        whole_body = "\n".join(body.splitlines()[:250])
        # gövdenin tamamı: iddia çoğu zaman 400 karakterden sonra gelir
        whole = "\n".join(body.splitlines()[:250])
        # 0. @Test(expected = ...) davranışı kendisi iddiadır
        if "expected" in head[:200]:
            continue
        # 1. assert izi
        if ASSERT.search(whole):
            continue
        # 2. tek satırlık delege
        first = body.strip().splitlines()[0] if body.strip() else ""
        if DELEGATE.search(first):
            continue
        # 2b. iddia içeren dosya-içi yardımcıya delege
        if helpers and any(re.search(r"\b" + h + r"\s*\(", whole_body) for h in helpers):
            continue
        # 2c. "patlamamalı" duman testi
        if re.search(r"should not throw|must not throw|patlamamal", whole, re.I):
            continue
        # 3. koşullu atlama
        if ASSUME.search(whole):
            continue
        # 4. tanılama kalıbı → uyarı, ihlal değil
        name = first.strip()[:120]
        if DIAGNOSTIC.search(name):
            warnings.append(f"{rel}: tanılama testi (iddia yok) {name}")
            continue
        # 5. ihlal
        problems.append(f"{rel}: @Test gövdesinde iddia yok → {name}")
    return problems, warnings


def kendini_sina() -> int:
    cases = [
        # (ad, içerik, beklenen: 'ihlal'|'temiz'|'uyari')
        ("düz assert", '@Test\nfun a() {\n    assertEquals(1, 1)\n}\n', "temiz"),
        ("assertsuz", '@Test\nfun a() {\n    val x = 1 + 1\n    x.toString()\n}\n', "ihlal"),
        ("delege", '@Test fun a() = checkGroup("x")\n', "temiz"),
        ("assumeTrue", '@Test\nfun a() {\n    assumeTrue(System.getenv("V") == "1")\n    go()\n}\n', "temiz"),
        ("tanılama adı", "@Test\nfun `print readable outputs`() {\n    write()\n}\n", "uyari"),
        ("muafiyet", "// kapi-test-muaf: tanılama aracı\n@Test\nfun a() { go() }\n", "temiz"),
    ]
    ok = 0
    for name, src, want in cases:
        p = Path("/tmp/_tk_case.kt")
        p.write_text(src)
        probs, warns = check_file(p, Path("/tmp"))
        got = "ihlal" if probs else ("uyari" if warns else "temiz")
        good = got == want
        ok += good
        print(f"  {'✓' if good else '✗'} {name}: {got} (beklenen {want})")
    print(f"kendini-sına {ok}/{len(cases)}")
    return 0 if ok == len(cases) else 1


def main(argv: list[str]) -> int:
    if "--kendini-sina" in argv:
        return kendini_sina()
    if not ROOT.is_dir():
        print(f"kaynak yok: {ROOT}")
        return 1
    total_p = total_w = 0
    for sub in ("test", "androidTest"):
        base = ROOT / sub
        if not base.is_dir():
            continue
        for path in sorted(base.rglob("*.kt")):
            probs, warns = check_file(path, ROOT)
            for p in probs:
                print(f"IHLAL  {p}")
            for w in warns:
                print(f"UYARI  {w}")
            total_p += len(probs)
            total_w += len(warns)
    print(f"\n{total_p} ihlal · {total_w} uyarı")
    return 1 if total_p else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
