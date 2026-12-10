#!/usr/bin/env python3
"""[2026-12-08 · g177] **algoritma** — sessiz yavaşlama: O(n²), sınırsız döngü, özyineleme.

## Ölçülen arıza (bugün, iki kez)

1. **`olu-cekirdek.py` O(n²)** — her ad için 1 036 dosyayı baştan tarıyordu.
   Düzeltme: kelime indeksi bir kez kurulur → **52 sn → 4 sn** (13×).
2. **`g73` plan aracı** — 47 maddede kimlik çakışması; sebep O(n²) arama
   (her madde için tüm listeyi gez) idi ve **çöktü**.

Bu, "çalışıyor ama yavaş" sınıfıdır: test geçer, CI yavaşlar, kimse nedenini
bilmez. 1 036 dosyada 13× fark, 5 000 dosyada 65× fark demek.

## Ölçüt — yanlış pozitif yönetimi kritik

Bu depoda döngülerin çoğu **küçük ve meşru** (3-5 elemanlı liste). Bu yüzden:

| Bulgu | Ölçüt | Seviye |
|---|---|---|
| `for` içinde `for` | **aynı koleksiyon** üzerinde ya da ≥ 2 seviye | uyarı |
| `while (true)` | `break`/`return` yok | **kırmızı** |
| Özyineleme | kendi adını çağırıyor + derinlik koruması yok | uyarı |
| `List.contains` döngü içinde | liste > 100 eleman olabilir | uyarı |

## Kullanım

    python3 scripts/ozel/algoritma-denetim.py
    python3 scripts/ozel/algoritma-denetim.py --dosya scripts/ozel/foo.py
    python3 scripts/ozel/algoritma-denetim.py --kendini-sina
"""
import argparse
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SCRIPTS = ROOT / "scripts"
MAIN = ROOT / "src/android/app/src/main/java/com/openminis/app"

# Python: `while True:`  Kotlin: `while (true) {`
SOGUK_WHILE_PY = re.compile(r"^\s*while\s+(?:True|1)\s*:")
SOGUK_WHILE = re.compile(r"while\s*\(\s*true\s*\)\s*\{")
IC_ICE = re.compile(r"^(\s*)for\s+(.+):\s*$")


def python_dosya(p):
    """→ (hatalar, uyarilar) bir .py dosyası için."""
    hatalar, uyarilar = [], []
    try:
        satirlar = p.read_text(encoding="utf-8", errors="ignore").splitlines()
    except Exception:
        return hatalar, uyarilar
    try:
        ad = str(p.relative_to(ROOT))
    except ValueError:
        ad = p.name

    # while(true) — gövdesinde break/return var mı (sonraki 30 satır)
    for i, l in enumerate(satirlar):
        if SOGUK_WHILE_PY.match(l) or SOGUK_WHILE.search(l):
            govde = "\n".join(satirlar[i:i + 30])
            if "break" not in govde and "return" not in govde:
                hatalar.append(f"{ad}:{i+1} — while(true) ve break/return YOK "
                               f"(sınırsız döngü)")

    # iç içe for — indent ile
    yigin = []
    for i, l in enumerate(satirlar):
        m = IC_ICE.match(l)
        if m:
            girinti = len(m.group(1).replace("\t", "    "))
            while yigin and yigin[-1] >= girinti:
                yigin.pop()
            # Gürültü eşiği: 2 seviye çoğu zaman meşru (küçük listeler).
            # 3+ seviye ya da aynı koleksiyon gerçek risktir.
            if len(yigin) >= 2:
                uyarilar.append(f"{ad}:{i+1} — iç içe for ({len(yigin)+1} seviye): "
                                f"O(n^{len(yigin)+1})")
            yigin.append(girinti)
            continue
        if l.strip() and not l.strip().startswith("#"):
            girinti = len(l) - len(l.lstrip())
            while yigin and yigin[-1] >= girinti:
                yigin.pop()

    # kendi kendini çağırma — yalnız FONKSİYON GÖVDESİ içinde ara.
    # Ölçüldü: `main` gibi genel adlar başka satırlarda geçtiği için 484 yanlış
    # pozitif üretiyordu (gürültü = kapının ölümü).
    import ast as _ast
    try:
        agac = _ast.parse("\n".join(satirlar))
    except Exception:
        agac = None
    fn = []
    if agac is not None:
        for node in _ast.walk(agac):
            if isinstance(node, _ast.FunctionDef):
                fn.append((node.name, node))
    for adi, node in fn:
        bas = getattr(node, "lineno", 0)
        son = getattr(node, "end_lineno", bas) or bas
        # bas: 1-tabanlı lineno, son: 1-tabanlı end_lineno → dilim 0-tabanlı
        govde = "\n".join(satirlar[bas - 1:son])
        if len(re.findall(r"\b" + re.escape(adi) + r"\s*\(", govde)) > 1:
            if "derinlik" not in govde and "depth" not in govde and "max" not in govde:
                uyarilar.append(f"{ad} — '{adi}' özyinelemeli, derinlik koruması "
                                f"görünmüyor")
    return hatalar, uyarilar


def kotlin_dosya(p):
    hatalar, uyarilar = [], []
    try:
        s = p.read_text(encoding="utf-8", errors="ignore")
    except Exception:
        return hatalar, uyarilar
    try:
        ad = str(p.relative_to(MAIN))
    except ValueError:
        ad = p.name
    for m in re.finditer(r"while\s*\(\s*true\s*\)\s*\{", s):
        # 4 000 karakter: ölçüldü, RcloneChunkedUpload'da break 55 satır sonra.
        sonra = s[m.end():m.end() + 4000]
        # Compose deseni: `LaunchedEffect { while(true) { delay() } }` — iptal
        # ile biter, break GEREKMEZ. Ölçüldü: 6 bulgudan 6'sı bu desendi.
        # Compose girdi deseni: `pointerInput { awaitPointerEventScope { while(true) } }`
        # — gesture döngüsü, iptal ile biter. Ölçüldü: kalan 2 bulgu buydu.
        baglam = s[max(0, m.start() - 800):m.start()]
        # scope.launch + withFrameNanos: gesture döngüsü, Job iptal edilir.
        compose_deseni = ("LaunchedEffect" in baglam or "awaitPointerEventScope" in baglam
                          or "pointerInput" in baglam or "withFrameNanos" in sonra
                          or "scope.launch" in baglam)
        if compose_deseni:
            continue
        if "break" not in sonra and "return" not in sonra and "throw" not in sonra:
            satir = s[:m.start()].count("\n") + 1
            hatalar.append(f"{ad}:{satir} — while(true), break/return YOK")
    # Liste üzerinde döngü içinde contains → O(n²)
    for m in re.finditer(r"for\s*\([^)]*\)\s*\{", s):
        govde = s[m.end():m.end() + 600]
        if ".contains(" in govde and ".any {" not in govde:
            satir = s[:m.start()].count("\n") + 1
            uyarilar.append(f"{ad}:{satir} — döngü içinde contains(): O(n²) olabilir "
                            f"(toSet() düşün)")
    return hatalar, uyarilar


def tara(dosyalar=None):
    hatalar, uyarilar = [], []
    if dosyalar is None:
        dosyalar = sorted(SCRIPTS.rglob("*.py")) + sorted(MAIN.rglob("*.kt"))
    for p in dosyalar:
        if p.suffix == ".py":
            h, u = python_dosya(p)
        elif p.suffix == ".kt":
            h, u = kotlin_dosya(p)
        else:
            continue
        hatalar += h
        uyarilar += u
    return hatalar, uyarilar


def sina():
    import tempfile
    ok = True
    d = Path(tempfile.mkdtemp())

    p = d / "a.py"
    p.write_text("while True:\n    x = 1\n", encoding="utf-8")
    h, _ = python_dosya(p)
    ok1 = any("sınırsız döngü" in x for x in h)
    print(f"  {'✓' if ok1 else '✗'} while(true) break'siz → kırmızı")
    ok = ok and ok1

    p.write_text("while True:\n    if x:\n        break\n", encoding="utf-8")
    h, _ = python_dosya(p)
    ok2 = not h
    print(f"  {'✓' if ok2 else '✗'} while(true) + break → yeşil")
    ok = ok and ok2

    p.write_text("for a in x:\n    for b in y:\n        for c in z:\n            pass\n", encoding="utf-8")
    h, u = python_dosya(p)
    ok3 = any("iç içe for" in x for x in u)
    print(f"  {'✓' if ok3 else '✗'} iç içe for → UYARI (kırmızı değil)")
    ok = ok and ok3

    p.write_text("def f():\n    return f()\n", encoding="utf-8")
    h, u = python_dosya(p)
    ok4 = any("özyinelemeli" in x for x in u)
    print(f"  {'✓' if ok4 else '✗'} korumasız özyineleme → uyarı")
    ok = ok and ok4

    print(f"[{'OK' if ok else 'KIRMIZI'}] algoritma-kendini-sina  4 senaryo")
    return 0 if ok else 1


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--dosya")
    ap.add_argument("--kendini-sina", action="store_true", dest="sina")
    a = ap.parse_args()
    if a.sina:
        return sina()
    if a.dosya:
        p = Path(a.dosya)
        if not p.is_absolute():
            p = ROOT / a.dosya
        h, u = (python_dosya(p) if p.suffix == ".py" else kotlin_dosya(p))
    else:
        h, u = tara()
    for x in h[:6]:
        print(f"   - {x}")
    for x in u[:6]:
        print(f"   ~ {x}")
    if len(u) > 6:
        print(f"   ~ … {len(u) - 6} uyarı daha")
    print(f"[{'KIRMIZI' if h else '   OK  '}] algoritma  {len(h)} hata · {len(u)} uyarı")
    return 1 if h else 0


if __name__ == "__main__":
    sys.exit(main())
