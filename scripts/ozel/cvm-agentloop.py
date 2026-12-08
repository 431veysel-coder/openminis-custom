#!/usr/bin/env python3
"""[2026-12-07 · g105/2] `runAgentLoopBody`'yi (3 286 satır) uzantı fonksiyonuna taşı.

## Neden bu fonksiyon
Ölçüm: sınıf 20 453 satır, 301 fonksiyon, 346 private üye. Değişim eğrisi düz
(~40 satır/private üye) — yani hangi parçayı çıkarırsan aynı bedeli ödüyorsun.
**En büyük tek parça en iyi tek orandır:** 3 286 satır, 70 üye (46,9 satır/üye).

## Yöntem (güvenli sıra)
1. Fonksiyonun tam satır aralığını **süslü parantez dengesiyle** bul (tahmin yok).
2. Dokunduğu `private` üyeleri `internal`'a genişlet — uzantı fonksiyonu sınıfın
   private üyesini göremez, module-açık (`internal`) olanı görebilir.
3. İmzada kullanılan `private` iç tipleri de (`FallbackCandidate`) genişlet,
   yoksa Kotlin "internal exposes private type" der ve derleme kırılır.
4. Gövdeyi yeni dosyaya `internal suspend fun ChatViewModel.runAgentLoopBody(`
   olarak taşı. Çağrı yerleri değişmez: aynı paketteki uzantı, sınıf içinden
   düz adla çözülür.

## Geri alma
    git checkout -- src/android/app/src/main/java/com/openminis/app/ui/chat/
"""
import argparse
import re
import sys
from pathlib import Path

DIR = Path("/var/minis/shared/mxrepo/src/android/app/src/main/java/com/openminis/app/ui/chat")
SRC = DIR / "ChatViewModel.kt"
OUT = DIR / "ChatAgentLoopBody.kt"
TARGET = "runAgentLoopBody"

MEMBER = re.compile(
    r"^    (private|internal|public|protected)?\s*(?:@\w+ )?(?:lateinit )?(?:override )?"
    r"(?:val|var|fun)\s+(?:<[^>]+>\s+)?(\w+)"
)
NESTED = re.compile(r"^    (private)\s+((?:data |sealed |enum )?(?:class|object|interface))\s+(\w+)")


def blank_noise(text: str) -> str:
    out, i, n = [], 0, len(text)
    in_block = in_raw = in_line = False
    while i < n:
        if in_raw:
            if text.startswith('"""', i):
                in_raw = False; out.append('"""'); i += 3
            else:
                out.append("\n" if text[i] == "\n" else " "); i += 1
            continue
        if in_block:
            if text.startswith("*/", i):
                in_block = False; out.append("  "); i += 2
            else:
                out.append("\n" if text[i] == "\n" else " "); i += 1
            continue
        if in_line:
            if text[i] == "\n":
                in_line = False; out.append("\n")
            else:
                out.append(" ")
            i += 1
            continue
        if text.startswith('"""', i):
            in_raw = True; out.append('"""'); i += 3; continue
        if text.startswith("/*", i):
            in_block = True; out.append("  "); i += 2; continue
        if text.startswith("//", i):
            in_line = True; out.append("  "); i += 2; continue
        out.append(text[i]); i += 1
    return re.sub(r'"(?:[^"\\]|\\.)*"', '""', "".join(out))


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--dry", action="store_true")
    a = ap.parse_args()

    raw = SRC.read_text(encoding="utf-8")
    rl = raw.splitlines()
    code = blank_noise(raw).splitlines()

    # fonksiyon aralığı
    start = next(i for i, l in enumerate(rl) if l.strip().startswith(f"private suspend fun {TARGET}("))
    depth, seen, end = 0, False, None
    for i in range(start, len(rl)):
        depth += rl[i].count("{") - rl[i].count("}")
        if "{" in rl[i]:
            seen = True
        if seen and depth == 0:
            end = i
            break
    if end is None:
        raise SystemExit("fonksiyon sonu bulunamadı")
    body = rl[start:end + 1]
    print(f"{TARGET}: satır {start + 1}-{end + 1} ({len(body)} satır)")

    # sınıf gövdesi + private yüzey
    cstart = next(i for i, l in enumerate(rl) if l.startswith("class ChatViewModel("))
    members, nested = {}, {}
    for l in rl[cstart:]:
        m = MEMBER.match(l)
        if m and m.group(1) == "private":
            members[m.group(2)] = "member"
        m = NESTED.match(l)
        if m:
            nested[m.group(3)] = m.group(2)
    print(f"private üye: {len(members)} · private iç tip: {len(nested)}")

    code_body = "\n".join(code[start:end + 1])
    touched = sorted(n for n in members if re.search(r"\b" + re.escape(n) + r"\b", code_body))
    touched += sorted(n for n in nested if re.search(r"\b" + re.escape(n) + r"\b", code_body))
    print(f"dokunduğu private bildirim: {len(touched)}")
    print("  " + ", ".join(touched[:14]) + (" …" if len(touched) > 14 else ""))

    if a.dry:
        print("\nkuru koşu")
        return 0

    # 1a) KAPALI AÇIK: genişletilecek üyenin TİPİ private iç tipse, adı gövdede
    # geçmese de genişletilmeli — yoksa Kotlin "internal exposes private type"
    # der ve derleme kırılır. (İlk sürüm yalnız gövdedeki adlara bakıyordu.)
    decl_lines = [l for l in rl if MEMBER.match(l) and MEMBER.match(l).group(2) in touched]
    for l in decl_lines:
        for n in nested:
            if re.search(r"\b" + re.escape(n) + r"\b", l) and n not in touched:
                touched.append(n)
    print(f"imzadan eklenen iç tip: {[n for n in touched if n in nested]}")

    # 1) görünürlük genişlet
    widened = 0
    for i, l in enumerate(rl):
        changed = False
        m = MEMBER.match(l)
        if m and m.group(1) == "private" and m.group(2) in touched:
            l = l.replace("    private ", "    internal ", 1)
            changed = True
        m = NESTED.match(l)
        if m and m.group(3) in touched:
            l = l.replace("    private ", "    internal ", 1)
            changed = True
        if changed:
            rl[i] = l
            widened += 1
    print(f"görünürlük genişletildi: {widened} satır")

    # 2) yeni dosya
    head_imports = [l for l in rl[:cstart] if l.startswith("import ")]
    fn_body = "\n".join(rl[start:end + 1])
    fn_body = fn_body.replace(
        f"    private suspend fun {TARGET}(",
        f"internal suspend fun ChatViewModel.{TARGET}(", 1,
    )
    # uzantı gövdesi 4 boşluk girintiliydi; sınıf dışında 0'dan başlar
    fn_body = "\n".join(
        line[4:] if line.startswith("    ") else line for line in fn_body.splitlines()
    )
    keep = []
    for imp in head_imports:
        simple = imp[len("import "):].strip().rsplit(".", 1)[-1]
        if re.search(r"\b" + re.escape(simple) + r"\b", "\n".join(rl[start:end + 1])):
            keep.append(imp)
    head = (
        "package com.openminis.app.ui.chat\n\n"
        + "\n".join(keep)
        + "\n\n/**\n"
        + " * `ChatViewModel` ajan döngüsünün gövdesi — 2026-12-07 (g105/2) ayrıldı.\n"
        + " *\n"
        + " * ## Neden uzantı fonksiyonu\n"
        + f" * Dosya 20 453 satırdı; bu fonksiyon tek başına {len(body)} satır (%16).\n"
        + " * Ölçüm: sınıfın 301 fonksiyonu 346 private üyeye bağlı, değişim eğrisi düz\n"
        + " * (~40 satır/üye). En büyük tek parça en iyi oranı veriyordu.\n"
        + " *\n"
        + " * ## Görünürlük\n"
        + f" * Uzantı, sınıfın private üyesini göremez; taşınan fonksiyonun dokunduğu\n"
        + f" * {widened} bildirim `private` → `internal` yapıldı. `internal` modül içidir:\n"
        + " * uygulama dışına açılan bir API yüzeyi doğmadı.\n"
        + " *\n"
        + " * ## Çağrı\n"
        + " * Aynı pakette olduğu için çağrı yerleri değişmedi (`runAgentLoopBody(...)`).\n"
        + " */\n"
    )
    OUT.write_text(head + fn_body + "\n", encoding="utf-8")
    print(f"yazıldı: {OUT.name} ({OUT.stat().st_size} bayt)")

    # 3) kaynaktan çıkar
    del rl[start:end + 1]
    SRC.write_text("\n".join(rl) + "\n", encoding="utf-8")
    print(f"ChatViewModel.kt: {len(raw.splitlines())} → {len(rl)} satır")
    return 0


if __name__ == "__main__":
    sys.exit(main())
