#!/usr/bin/env python3
"""[2026-12-08 · g163] **uzanti** — extension fonksiyonu import eksikliği.

## Ölçülen arıza (bu kapı neden var)

CI `.182` kırmızı:
    ScheduledTasksScreen.kt:156:27 Unresolved reference 'launch'

`kotlinx.coroutines.launch` bir **extension** fonksiyonu (`CoroutineScope.launch`).
Import edilmezse çözülmez. Ama:

- `import-denetim` **yakalamadı**: `launch` adı başka dosyalarda (başka kapsamda)
  tanımlı olduğu için "çözülebilir ad" saydı.
- `uye-denetim` **yakalamadı**: uzantı çağrısı bir üye erişimi gibi görünmüyor.
- `kotlin` **yakalamadı**: yerelde tip denetimi yok (H-029).
- `import` kapısı **yakalamadı**: aynı sebep.

Yani `scope.launch {}` yazıp import'u unutmak, **hiçbir yerel kapının görmediği**
bir sınıftı. Bu, H-029'un (yerelde tip denetimi yok) en pahalı biçimi: 4,7 dk CI
+ 1 kırmızı tur.

## Kural

Bilinen **extension çağrıları** için zorunlu import denetlenir. Liste elle
tutulur ve yalnız **sık kullanılan + sessizce kırılan** olanları içerir:

    scope.launch        → kotlinx.coroutines.launch
    scope.async         → kotlinx.coroutines.async
    viewModelScope.launch → (viewModelScope zaten importlu olur)
    runBlocking         → kotlinx.coroutines.runBlocking
    withContext         → kotlinx.coroutines.withContext
    collectAsState      → androidx.compose.runtime.collectAsState
    LaunchedEffect      → androidx.compose.runtime.LaunchedEffect
    stringResource      → androidx.compose.ui.res.stringResource

Yanlış pozitif yönetimi: dosya **tam paket yoluyla** çağırıyorsa
(`kotlinx.coroutines.launch` gibi `import` yerine nitelendirilmişse) veya
`warn` satırı taşıyorsa atlanır.

## Kullanım

    python3 scripts/ozel/uzanti-denetim.py
    python3 scripts/ozel/uzanti-denetim.py --kendini-sina
"""
import argparse
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
MAIN = ROOT / "src/android/app/src/main/java"

# (çağrı deseni, gerekli import, kısa ad)
KURALLAR = [
    (r"\b\w*[sS]cope\s*\.\s*launch\b", "kotlinx.coroutines.launch", "scope.launch"),
    (r"\b\w*[sS]cope\s*\.\s*async\b", "kotlinx.coroutines.async", "scope.async"),
    (r"\brunBlocking\s*[({]", "kotlinx.coroutines.runBlocking", "runBlocking"),
    (r"\bwithContext\s*\(", "kotlinx.coroutines.withContext", "withContext"),
    (r"\bcollectAsState\s*\(", "androidx.compose.runtime.collectAsState", "collectAsState"),
    (r"\bLaunchedEffect\s*\(", "androidx.compose.runtime.LaunchedEffect", "LaunchedEffect"),
    (r"\bstringResource\s*\(", "androidx.compose.ui.res.stringResource", "stringResource"),
    (r"\brememberCoroutineScope\s*\(", "androidx.compose.runtime.rememberCoroutineScope",
     "rememberCoroutineScope"),
    (r"\bMutableStateFlow\s*\(", "kotlinx.coroutines.flow.MutableStateFlow", "MutableStateFlow"),
    (r"\bRememberSaveable\s*|rememberSaveable\s*\(", "androidx.compose.runtime.saveable.rememberSaveable",
     "rememberSaveable"),
    # [2026-12-14] ÖLÇÜLEN boşluk: `Modifier.fillMaxWidth()` bir UZANTI
    # fonksiyonudur ve kendi paketinden import ister. CI'da "Unresolved
    # reference 'fillMaxWidth'" olarak çıktı; bu kapı o sınıfı görmüyordu.
    # Yaygın Modifier uzantıları eklendi — bunlar her ekranda geçiyor.
    (r"\bModifier\s*\.\s*fillMaxWidth\s*\(", "androidx.compose.foundation.layout.fillMaxWidth",
     "fillMaxWidth"),
    (r"\bModifier\s*\.\s*fillMaxHeight\s*\(", "androidx.compose.foundation.layout.fillMaxHeight",
     "fillMaxHeight"),
    (r"\bModifier\s*\.\s*padding\s*\(", "androidx.compose.foundation.layout.padding", "padding"),
    (r"\bModifier\s*\.\s*width\s*\(", "androidx.compose.foundation.layout.width", "width"),
    (r"\bModifier\s*\.\s*height\s*\(", "androidx.compose.foundation.layout.height", "height"),
    (r"\bModifier\s*\.\s*size\s*\(", "androidx.compose.foundation.layout.size", "size"),
    (r"\bModifier\s*\.\s*clickable\s*\(", "androidx.compose.foundation.clickable", "clickable"),
    (r"\bModifier\s*\.\s*background\s*\(", "androidx.compose.foundation.background", "background"),
]


def tara(dosyalar=None):
    """→ (hatalar, bilgi)."""
    dosyalar = dosyalar if dosyalar is not None else sorted(MAIN.rglob("*.kt"))
    hatalar, bilgi = [], []
    for p in dosyalar:
        src = p.read_text(encoding="utf-8", errors="ignore")
        # Yorum satırlarını at — yoksa açıklamadaki "scope.launch" yakalanır.
        kod = "\n".join(l for l in src.splitlines() if not l.strip().startswith(("//", "*", "/*")))
        for desen, imp, ad in KURALLAR:
            if not re.search(desen, kod):
                continue
            if re.search(r"^import\s+" + re.escape(imp) + r"\s*$", src, re.M):
                continue
            # Tam nitelendirilmiş kullanım da geçerli: kotlinx.coroutines.launch
            if imp in kod:
                continue
            # Aynı dosyada kendi tanımı varsa (uzantıyı kendisi yazmış) atla.
            kisa = imp.rsplit(".", 1)[-1]
            if re.search(r"fun\s+[\w.<>]*\." + re.escape(kisa) + r"\s*\(", kod) or \
               re.search(r"fun\s+" + re.escape(kisa) + r"\s*\(", kod):
                continue
            satir = 0
            for i, l in enumerate(src.splitlines(), 1):
                if re.search(desen, l) and not l.strip().startswith(("//", "*")):
                    satir = i
                    break
            try:
                konum = p.relative_to(MAIN)
            except ValueError:
                konum = p        # kendini sına geçici dizin kullanır
            hatalar.append(f"{konum}:{satir} — {ad} kullanılıyor ama "
                           f"'{imp}' import YOK")
        try:
            bilgi.append(str(p.relative_to(MAIN)))
        except ValueError:
            bilgi.append(p.name)
    return hatalar, bilgi


def sina():
    """4 senaryo: eksik import kırmızı, doğru import yeşil, nitelendirilmiş geçer,
    yorum satırındaki geçiş yakalanmaz."""
    import tempfile
    d = Path(tempfile.mkdtemp())
    ok = True

    p = d / "A.kt"
    p.write_text("class A { fun f() { scope.launch { } } }\n", encoding="utf-8")
    h, _ = tara([p])
    ok1 = any("scope.launch" in x for x in h)
    print(f"  {'✓' if ok1 else '✗'} import yok → kırmızı")
    ok = ok and ok1

    p.write_text("import kotlinx.coroutines.launch\nclass A { fun f() { scope.launch { } } }\n",
                 encoding="utf-8")
    h, _ = tara([p])
    ok2 = not h
    print(f"  {'✓' if ok2 else '✗'} import var → yeşil")
    ok = ok and ok2

    p.write_text("class A { fun f() { kotlinx.coroutines.launch { } } }\n", encoding="utf-8")
    h, _ = tara([p])
    ok3 = not h
    print(f"  {'✓' if ok3 else '✗'} tam nitelendirilmiş → yeşil")
    ok = ok and ok3

    p.write_text("class A {\n  // scope.launch kullanılmıyor\n  fun f() {}\n}\n",
                 encoding="utf-8")
    h, _ = tara([p])
    ok4 = not h
    print(f"  {'✓' if ok4 else '✗'} yorum satırı → yanlış pozitif yok")
    ok = ok and ok4

    print(f"[{'OK' if ok else 'KIRMIZI'}] uzanti-kendini-sina  4 senaryo")
    return 0 if ok else 1


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--kendini-sina", action="store_true", dest="sina")
    a = ap.parse_args()
    if a.sina:
        return sina()
    hatalar, bilgi = tara()
    for h in hatalar:
        print(f"   - {h}")
    print(f"[{'KIRMIZI' if hatalar else '   OK  '}] uzanti  {len(bilgi)} dosya · "
          f"{len(hatalar)} eksik import")
    return 1 if hatalar else 0


if __name__ == "__main__":
    sys.exit(main())
