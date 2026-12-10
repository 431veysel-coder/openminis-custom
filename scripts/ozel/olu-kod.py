#!/usr/bin/env python3
"""Ölü kod denetimi — tanımlı ama **üretimde hiç çağrılmayan** fonksiyonlar.

## Neden var (ölçülen sorun)

Bu depoda iki kez aynı sınıf hata çıktı:

  * `VirtualScreenHost.brief()` yazıldı, hiçbir yerden çağrılmadı — bir tur
    "ajan nerede çalıştığını biliyor" sanıldı.
  * `needsCapture` / `markCaptured*` bölme bütçesi düzeltmesi yapıldı, ama
    **yakalama hattı yok**; yani kural doğru, çağıran yok.

Her ikisinde de kapılar yeşildi. Sebep: kapılar *kodu* denetliyor, kodun
**bağlı olup olmadığını** denetlemiyor.

## Ne yapar

`src/main` içindeki her `fun` tanımını toplar, aynı ağaçta çağrı sayar.
Çağrısı sıfır olanları basar. Yalnız **bilgi** verir, kırmızı yapmaz: arayüz
uygulamaları (`override`), Compose `@Composable`'ları, `main()`, operatör
fonksiyonlar ve yansımayla çağrılanlar bu kuralın dışında kalır — bu yüzden
kesin hüküm veremez.

Kullanım:
    python3 scripts/ozel/olu-kod.py            # tüm ağaç
    python3 scripts/ozel/olu-kod.py --sadece-yeni   # son commit'te eklenenler
"""
from __future__ import annotations

import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
MAIN = ROOT / "src" / "android" / "app" / "src" / "main"

# Yansımayla/çerçeveyle çağrılan veya tanımı gereği çağrı gerektirmeyen adlar.
EXEMPT = {
    "main", "onCreate", "onDestroy", "onCleared", "onStart", "onStop", "onResume",
    "onPause", "onBind", "onUnbind", "onReceive", "onServiceConnected",
    "toString", "equals", "hashCode", "compareTo", "iterator", "invoke",
    "get", "set", "contains", "component1", "component2", "copy",
    "describeContents", "writeToParcel", "onSaveInstanceState",
}

FUN_RE = re.compile(
    r"^[ \t]*(?:@\w+(?:\([^)]*\))?\s*)*"
    r"(?:private\s+|internal\s+|public\s+|protected\s+|override\s+|suspend\s+|inline\s+|operator\s+|infix\s+)*"
    r"fun\s+(?:<[^>]+>\s*)?(?:[\w.]+\.)?(\w+)\s*\(",
    re.M,
)
PRIVATE_RE = re.compile(r"^[ \t]*private\s", re.M)


def strip_comments(text: str) -> str:
    """Yorumları siler — DİZGELERE VE KARAKTER SABİTLERİNE DOKUNMADAN.

    [H-036 · 2026-12-03] ESKİ HÂLİ GERÇEK KODU SİLİYORDU.

    Ölçüm (`PRootKernel.kt`): eski iki regex 1 188 satırlık dosyadan **379
    satır** yok etti. Sebep: `/*` bir DİZGE içinde de geçebilir
    (`"${'$'}prefix"/*)` bir shell case kalıbı) ya da bir satır yorumunun
    içinde (`// /* keys not in desired`). Regex bunu göremez, bir sonraki
    `*/`e kadar her şeyi siler — 120 satırlık gerçek kod dahil.

    Sonuç: o kod içindeki ÇAĞRILAR kayboldu, fonksiyonlar "ölü" göründü.
    Kapı 337 "ölü fonksiyon" diyordu; bir kısmı bu yüzden yanlış pozitifti
    (`installMountWriteGuards` gerçekte satır 391'de çağrılıyor).

    Bu, H-022'nin kardeşi: sayacı bozan şey yine bir DİZGE. Aynı ders — metin
    işleyen her araç, dizgeyi ve yorumu ayırt etmek zorunda.

    Artık tek geçişli durum makinesi: dizge/karakter sabiti/satır yorumu/blok
    yorumu ayrı ayrı izlenir.
    """
    cikti: list[str] = []
    i, n = 0, len(text)
    while i < n:
        c = text[i]
        # --- dizge: üç tırnak ve tek tırnak ---
        if text.startswith('"""', i):
            j = text.find('"""', i + 3)
            j = n if j < 0 else j + 3
            cikti.append(text[i:j])
            i = j
            continue
        if c == '"' or c == "'":
            tirnak = c
            j = i + 1
            while j < n:
                if text[j] == "\\":
                    j += 2
                    continue
                if text[j] == tirnak:
                    j += 1
                    break
                if text[j] == "\n":  # kapanmamış: satırda kes
                    break
                j += 1
            cikti.append(text[i:j])
            i = j
            continue
        # --- satır yorumu ---
        if text.startswith("//", i):
            # Satır sonuna kadar atla; `\n`in kendisi normal akışta eklenir
            # (burada da eklersek satır sayısı iki katına çıkar).
            j = text.find("\n", i)
            i = n if j < 0 else j
            continue
        # --- blok yorumu (iç içe destekli: Kotlin buna izin verir) ---
        if text.startswith("/*", i):
            derinlik, j = 1, i + 2
            while j < n and derinlik:
                if text.startswith("/*", j):
                    derinlik += 1
                    j += 2
                elif text.startswith("*/", j):
                    derinlik -= 1
                    j += 2
                else:
                    j += 1
            # Satır sayısını koru: tanım satır numaraları kaymasın.
            cikti.append("\n" * text.count("\n", i, j))
            i = j
            continue
        cikti.append(c)
        i += 1
    return "".join(cikti)


def production_files() -> list[Path]:
    return [p for p in MAIN.rglob("*.kt")]


def scan(files: list[Path]) -> list[tuple[str, str, int]]:
    """(dosya, fonksiyon, satır) — çağrısı olmayanlar.

    Tek geçiş: metin bir kez taranır, `ad(` geçişleri sayılır. Ada göre
    döngü kurmak (N ad × N dosya) bu depoda 300 saniyeyi aşıyordu.
    """
    texts = {p: p.read_text(errors="ignore") for p in files}
    defs: list[tuple[Path, str, int]] = []

    for p, text in texts.items():
        lines = text.splitlines()
        for m in FUN_RE.finditer(text):
            name = m.group(1)
            line_no = text[: m.start()].count("\n") + 1
            # @Composable/@Preview bir ÖNCEKİ satırda olabilir; yalnız tanım
            # satırına bakmak onları "ölü" sayıyordu.
            window = "\n".join(lines[max(0, line_no - 4): line_no])
            line = lines[line_no - 1] if line_no - 1 < len(lines) else ""
            if name in EXEMPT or "@Composable" in window or name.startswith("component"):
                continue
            # `override` arayüzü uygular; çağrı oradan gelir.
            if re.search(r"\boverride\b", line):
                continue
            defs.append((p, name, line_no))

    # Çağrı sayımı: tüm metinde `ad(` — tanım satırları dahil; bir tanım
    # kendini saydırırsa sayı 1 olur ve "çağrılıyor" görünür. Bunu önlemek
    # için tanım satırlarını önce maskele.
    # Çağrı sayımı üç biçimi de tanır:
    #   ad(...)            — normal çağrı
    #   ::ad               — metod referansı (`vm::saveExportTo`)
    #   ad { ... }         — trailing lambda (`vm.previewOrphanCleanup { }`)
    # İlk sürüm yalnız birincisini sayıyordu; ikisi "ölü" görünüyordu ve
    # taban 250'ye şişti. Şişkin bir sayı, sayının kendisini işe yaramaz yapar.
    counts: dict[str, int] = {}
    for p, text in texts.items():
        cleaned = strip_comments(text)
        masked = FUN_RE.sub(lambda m: m.group(0).replace("fun ", "fun _def_", 1), cleaned)
        for m in re.finditer(r"(\b(\w+)\s*\()|(::(\w+)\b)|(\b(\w+)\s*\{)", masked):
            name = m.group(2) or m.group(4) or m.group(6)
            if not name:
                continue
            counts[name] = counts.get(name, 0) + 1

    hits: dict[str, int] = {}
    for _, name, _ in defs:
        hits[name] = hits.get(name, 0) + 1

    out = []
    for p, name, line_no in defs:
        # Ada göre çok tanım varsa çağrı sayımı belirsiz: atla.
        if hits.get(name, 0) > 1:
            continue
        if counts.get(name, 0) == 0:
            out.append((str(p.relative_to(ROOT)), name, line_no))
    return sorted(out)


PRIVATE_SABIT = re.compile(
    r"^\s*(?:private|internal)\s+(?:const\s+)?val\s+(?:([A-Z][A-Z0-9_]{2,})|([a-z]\w{3,}))\s*[:=]",
    re.M)


def scan_private_sabitler(files: list[Path]) -> list[tuple[str, str, int]]:
    """[g178 · 2026-12-08] Kullanılmayan `private const val` / `private val`.

    Neden `olu-kod.py`'nin İÇİNDE: aynı işi yapan ikinci araç açmak K8'i
    kırardı (bu depoda 5 kez yanlış pozitif bu yüzden çıktı).

    Ölçüt bilinçli olarak DAR:
      - yalnız `private`/`internal` (`public` API olabilir, silinemez)
      - ad >= 4 karakter (kısa `x`, `i` gürültü)
      - büyük harf sabitler (A-Z_) ya da camelCase ikisi de sayılır
      - BÜYÜK HARFLİ adlar için yalnız tanım dosyasında arama yapılır
        (global sabit adı başka dosyada da geçebilir → yanlış pozitif olurdu)
    """
    texts = {p: p.read_text(errors="ignore") for p in files}
    out = []
    for p, text in texts.items():
        temiz = strip_comments(text)
        for m in PRIVATE_SABIT.finditer(temiz):
            ad = m.group(1) or m.group(2)
            if not ad or len(ad) < 4:
                continue
            satir = temiz[: m.start()].count("\n") + 1
            # Tanım satırını maskele, kalan geçişleri say.
            kalan = temiz[:m.start()] + " " * (m.end() - m.start()) + temiz[m.end():]
            if len(re.findall(r"\b" + re.escape(ad) + r"\b", kalan)) == 0:
                out.append((str(p.relative_to(ROOT)), ad, satir))
    return sorted(out)


def new_in_last_commit(files: list[Path]) -> list[Path]:
    try:
        out = subprocess.run(
            ["git", "-C", str(ROOT), "diff", "--name-only", "HEAD~1", "HEAD"],
            capture_output=True, text=True, timeout=30,
        ).stdout.split()
    except Exception:  # noqa: BLE001
        return files
    keep = [ROOT / f for f in out if f.endswith(".kt") and (ROOT / f).exists()]
    return keep or files


def kendini_sina() -> int:
    """[H-036] strip_comments GERCEK KODU silmemeli.

    Kasitli vakalar — hepsi gecmiste bir kez yanlis sayi uretti:
      · dizge icinde blok-yorum acilisi
      · satir yorumu icinde blok-yorum acilisi
      · ic ice blok yorumu
      · satir sayisi korunmali (tanim satir numaralari kaymasin)
    """
    acilis = "/" + "*"
    kapanis = "*" + "/"
    vakalar = [
        # GERÇEK vaka (H-036): `/*` DİZGE içinde, arada çağrı, `*/` ise ÇOK
        # SONRA gerçek bir yorumda. Naif regex aradaki her şeyi siler.
        (
            'val a = "${prefix}' + acilis + ')"' + chr(10)
            + "sonra()" + chr(10)
            + acilis + " gercek yorum " + kapanis + chr(10),
            "dizge icindeki acilis sonraki kapanisa kadar siliyor",
        ),
        ("val a = 1 // " + acilis + " sahte" + chr(10) + "sonra()", "satir yorumu icinde acilis"),
        (acilis + " dis " + acilis + " ic " + kapanis + " hala " + kapanis + chr(10) + "sonra()", "ic ice blok"),
        ('val s = "' + acilis * 3 + ' uc tirnak ' + kapanis + '"' + chr(10) + "sonra()", "uc tirnakli dizge"),
    ]
    hata = 0
    for girdi, ad in vakalar:
        if "sonra" not in strip_comments(girdi):
            print("  x %s: kod silindi" % ad)
            hata += 1
    d = "a" + chr(10) + "b" + chr(10) + acilis + " x" + chr(10) + "y " + kapanis + chr(10) + "c" + chr(10)
    if strip_comments(d).count(chr(10)) != d.count(chr(10)):
        print("  x satir sayisi degisti")
        hata += 1
    toplam = len(vakalar) + 1
    print("olu-kod kendini-sina: %d/%d" % (toplam - hata, toplam))
    return 0 if hata == 0 else 1


def main() -> int:
    if "--kendini-sina" in sys.argv:
        return kendini_sina()
    files = new_in_last_commit(production_files()) if "--sadece-yeni" in sys.argv else production_files()
    rows = scan(files)
    sabitler = scan_private_sabitler(files)          # [g178] genişletme
    if not rows and not sabitler:
        print(f"olu-kod: {len(files)} dosyada çağrısız fonksiyon yok")
        return 0
    print(f"olu-kod: {len(rows)} fonksiyonun üretimde çağrısı yok (bilgi, kapı değil)")
    print("  not: metod referansı (::ad), trailing lambda (ad { }) ve @Composable sayılır")
    for path, name, line in rows:
        print(f"  · {path}:{line}  {name}()")
    if sabitler:
        print(f"olu-kod: {len(sabitler)} private sabit/değer kullanılmıyor")
        for path, name, line in sabitler[:30]:
            print(f"  · {path}:{line}  {name}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
