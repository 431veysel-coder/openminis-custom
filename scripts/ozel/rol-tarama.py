#!/usr/bin/env python3
"""rol-tarama.py — kodu ROLLERİNE göre ölçer (ölü/ diri ikilisinden öte).

## Neden var
"Ölü kod" tek bir arıza modudur. Ama her sembolün bir **rolü** vardır ve her
rolün kendine özgü arızası:

| Rol | Arızası |
|---|---|
| okuyucu | yazan yoksa hep boş okur |
| yazıcı | okuyan yoksa boşa yazar |
| silici | testi yoksa veri kaybettirir, geri dönüşü yok |
| önbellek | geçersiz kılan yoksa bayat veri servis eder |
| politika | uygulanmıyorsa ölü kural |
| geri bildirim | hata yutuluyorsa kullanıcı bilmez |
| yalan | yorum "her istek buradan geçer" der, geçmez |
| artık | refactor kalıntısı: eski yolun parçası |
| paralel | kilit yoksa yarış |
| detektör | kendisi sınanmıyor |

## Kural
Her bulgu **ölçülebilir** bir eşleşmedir; çıktı sayı + yol + satır.
Kırmızı yapmaz (bilgi) — ama sayı, iddiadan üstündür.
"""
from __future__ import annotations

import re
import sys
from collections import defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
MAIN = ROOT / "src/android/app/src/main/java"


def dosyalar():
    return list(MAIN.rglob("*.kt"))


def maskele(s: str) -> str:
    """Dizge/yorumları boşlukla maskele (uzunluk korunur) — H-036 dersi."""
    out = list(s)
    i, n = 0, len(s)
    while i < n:
        if s.startswith('"""', i):
            j = s.find('"""', i + 3)
            j = n if j < 0 else j + 3
            for k in range(i, j):
                if out[k] != "\n":
                    out[k] = " "
            i = j
            continue
        c = s[i]
        if c in '"\'':
            j = i + 1
            while j < n:
                if s[j] == "\\":
                    j += 2
                    continue
                if s[j] == c:
                    j += 1
                    break
                if s[j] == "\n":
                    break
                j += 1
            for k in range(i, j):
                if out[k] != "\n":
                    out[k] = " "
            i = j
            continue
        if s.startswith("//", i):
            j = s.find("\n", i)
            j = n if j < 0 else j
            for k in range(i, j):
                out[k] = " "
            i = j
            continue
        if s.startswith("/*", i):
            d, j = 1, i + 2
            while j < n and d:
                if s.startswith("/*", j):
                    d += 1
                    j += 2
                elif s.startswith("*/", j):
                    d -= 1
                    j += 2
                else:
                    j += 1
            for k in range(i, j):
                if out[k] != "\n":
                    out[k] = " "
            i = j
            continue
        i += 1
    return "".join(out)


OKUYUCU = re.compile(r"\bfun\s+(?:<[^>]*>\s*)?(read|get|load|fetch|query|list|find|has|is)\w*", re.I)
YAZICI = re.compile(r"\bfun\s+(?:<[^>]*>\s*)?(write|save|set|put|add|append|store|persist|insert|update)\w*", re.I)
SILICI = re.compile(r"\bfun\s+(?:<[^>]*>\s*)?(delete|remove|clear|purge|drop|wipe|reset|erase)\w*", re.I)
ARTIK = re.compile(r"\b(old|legacy|unused|deprecated|deprecate|temp|tmp|hack|workaround|v2|v3|former|previous|was)\w*\s*[(:]", re.I)
MUTLAK = re.compile(r"(every|all|only|always|never|nothing else|tek yol|her zaman|asla|yalnız)", re.I)


def tara():
    bulgu = defaultdict(list)
    metinler = {}
    for p in dosyalar():
        try:
            metinler[p] = p.read_text(encoding="utf-8", errors="ignore")
        except OSError:
            continue
    tum = "\n".join(metinler.values())
    ham_tum = tum  # maskelemesiz: kimlik sayımı için
    maskeli = {p: maskele(t) for p, t in metinler.items()}
    maskeli_tum = "\n".join(maskeli.values())

    for p, m in maskeli.items():
        ad = p.name
        satirlar = m.split("\n")
        ham = metinler[p].split("\n")
        for i, l in enumerate(satirlar, 1):
            # --- silici testi var mı ---
            ms = SILICI.search(l)
            if ms and "fun " in l:
                ad_f = re.search(r"fun\s+(\w+)", l)
                if ad_f:
                    test = (ROOT / "src/android/app/src/test").rglob("*.kt")
                    var = any(ad_f.group(1) in t.read_text(encoding="utf-8", errors="ignore")
                              for t in test)
                    if not var:
                        bulgu["silici-testi-yok"].append((p, i, ad_f.group(1)))
            # --- artık ---
            ma = ARTIK.search(l)
            if ma and ("fun " in l or "val " in l or "var " in l):
                bulgu["artik"].append((p, i, l.strip()[:70]))
            # --- geri bildirim: runCatching gövdesinde log yok ---
            if "runCatching" in l:
                blok = "\n".join(satirlar[i - 1:i + 4])
                if not re.search(r"(Log\.|AppLogger|\.error|\.warning|emit|throw)", blok):
                    bulgu["sessiz-yutma"].append((p, i, l.strip()[:60]))
            # --- politika: const val kullanılmıyor ---
            mc = re.search(r"\bconst\s+val\s+(\w+)", l)
            if mc:
                ad_c = mc.group(1)
                # [KALİBRASYON 2026-12-03] Sayım HAM metinde yapılır: sabit
                # adları çoğu kez log/dizge içinde geçer ("CODING_API_BASE"
                # gibi), maskeleme onları siler ve kural yanlış pozitif üretir.
                # Ölçüm: maskeli sayımda 3 vakanın 2'si yanlış pozitifti.
                if ham_tum.count(ad_c) <= 1:
                    bulgu["politika-kullanilmiyor"].append((p, i, ad_c))
            # --- yalan: mutlak iddia + hemen altında çağrısı olmayan fon ---
            if l.strip().startswith(("//", "*", "/*")) and MUTLAK.search(l):
                for j in range(i, min(i + 12, len(ham))):
                    mf = re.search(r"fun\s+(\w+)", satirlar[j])
                    if mf:
                        ad_f = mf.group(1)
                        if maskeli_tum.count(ad_f) <= 1:  # yalnız tanım
                            bulgu["yalan-iddia"].append((p, j + 1, ad_f, l.strip()[:60]))
                        break
            # --- paralel: @Volatile var mı / paylaşılan mutable ---
            if re.search(r"\bvar\s+\w+\s*[:=]", l) and "companion object" in "\n".join(satirlar[max(0, i - 30):i]):
                bulgu["paralel-paylasim"].append((p, i, l.strip()[:60]))

    # --- önbellek: geçersiz kılma var mı ---
    for p, m in maskeli.items():
        if re.search(r"\bcache|Cache\b", m):
            if not re.search(r"\b(invalidate|clearCache|evict|purgeCache|dropCache)\w*", m):
                bulgu["onbellek-gecersiz-yok"].append((p, 0, p.name))
    return bulgu


def main() -> int:
    b = tara()
    toplam = sum(len(v) for v in b.values())
    print("ROL TARAMASI — %d bulgu" % toplam)
    sira = ["yalan-iddia", "silici-testi-yok", "onbellek-gecersiz-yok", "sessiz-yutma",
            "politika-kullanilmiyor", "artik", "paralel-paylasim"]
    for k in sira:
        v = b.get(k) or []
        if not v:
            continue
        print("\n[%s] %d" % (k, len(v)))
        for x in v[:6]:
            p = x[0]
            try:
                yol = str(Path(p).relative_to(ROOT))
            except ValueError:
                yol = str(p)
            print("  · %s:%s  %s" % (yol, x[1], x[2]))
    for k, v in b.items():
        if k not in sira and v:
            print("\n[%s] %d" % (k, len(v)))
    return 0


if __name__ == "__main__":
    sys.exit(main())
