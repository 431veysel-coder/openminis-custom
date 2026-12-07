#!/usr/bin/env python3
"""[2026-12-07 · g105/1] ChatViewModel'in SONUNDAKİ top-level bildirimleri ayır.

## Neden bu ilk adım
`ChatViewModel.kt` 22 318 satır. ama 20 564'ten sonrası **sınıfa ait değil**:
10 adet `internal` top-level data class / object. Kotlin'de top-level demek
"pakete ait" demek — başka dosyaya taşımak **davranış değiştirmez**, sadece
yer değiştirir. Bu yüzden en düşük riskli, en yüksek getirili ilk kesim.

## Yöntem
1. Sınıfın kapandığı satırı bul (süslü parantez dengesiyle, tahminle değil).
2. Kuyruğu bildirimlere böl: her bildirim + kendinden önceki yorum bloğu.
3. Bildirimleri dosyalara grupla (satır tavanı 800 — mimari kapısı).
4. Her yeni dosyaya **yalnız kullandığı** importları ver (kullanılmayan import
   da derlemeyi bozmaz ama gürültü üretir).
5. `ChatViewModel.kt`'i sınıfın kapanışında kes.

## Kullanım
    python3 scripts/ozel/cvm-bol.py --dry     # ne yapacağını yaz
    python3 scripts/ozel/cvm-bol.py           # uygula
"""
import argparse
import re
import sys
from pathlib import Path

SRC = Path("/var/minis/shared/mxrepo/src/android/app/src/main/java/com/openminis/app/ui/chat/ChatViewModel.kt")
PKG = "package com.openminis.app.ui.chat"

# Top-level `fun` de sayılır: `internal fun warmUpBudget(...)` kaçırılırsa
# dosya kesilirken SESSİZCE kaybolur ve derleme kırılır (ölçüldü, düzeltildi).
DECL = re.compile(
    r"^(?:internal |private |public )?(?:suspend )?(?:data |sealed )?"
    r"(?:class|object|interface|fun|val|var) \w+",
)

# Gruplama: mantıksal birlik + 800 satır tavanı
GROUPS = {
    "ChatPipelineTypes.kt": ["WarmUpTrim", "warmUpBudget", "SpeedEligibility"],
    "ChatPartsJson.kt": ["ChatPartsJson"],
    "ChatHistoryRebuild.kt": ["ChatHistoryRebuild"],
    "ChatAttachments.kt": ["PastedParts", "PreparedAttachments", "ChatAttachmentIngest"],
    "RequestContextBuilder.kt": ["RequestContextBuilder"],
    "ChatBrowserArtifacts.kt": ["BrowserArtifacts", "ToolResultWrap"],
}
HEADER = {
    "ChatPipelineTypes.kt": "İstek hattının küçük veri tipleri (ısınma budaması, hız uygunluğu).",
    "ChatPartsJson.kt": "Parça (contentParts) JSON serileştirmesi — DB ve istek gövdesi aynı biçimi kullansın.",
    "ChatHistoryRebuild.kt": "Saklanan satırlardan ajan geçmişini yeniden kurma.",
    "ChatAttachments.kt": "Yapıştırılan metin, ekler ve bunların isteğe dönüşmesi.",
    "RequestContextBuilder.kt": "İstek bağlamının kurulması (sistem istemi, geçmiş, araç şemaları).",
    "ChatBrowserArtifacts.kt": "Tarayıcı çıktılarının sohbete yazılması.",
}


def class_end(lines) -> int:
    """`class ChatViewModel(` bildiriminden başlayıp gövdenin kapandığı satırı bul."""
    start = next(i for i, l in enumerate(lines) if l.startswith("class ChatViewModel("))
    depth = 0
    seen = False
    for i in range(start, len(lines)):
        depth += lines[i].count("{") - lines[i].count("}")
        if "{" in lines[i]:
            seen = True
        if seen and depth == 0:
            return i
    raise SystemExit("sınıf kapanışı bulunamadı")


def split_tail(lines, start: int):
    """Kuyruğu (bildirim + önceki yorum bloğu) parçalarına ayır."""
    chunks = []
    i = start
    while i < len(lines):
        if not lines[i].strip():
            i += 1
            continue
        # yorum bloğunu topla
        doc_start = i
        while i < len(lines) and (lines[i].strip().startswith(("/*", "*", "//")) or not lines[i].strip()):
            i += 1
        if i >= len(lines):
            break
        if not DECL.match(lines[i]):
            i += 1
            continue
        name = re.search(r"(?:class|object|interface|fun|val|var)\s+(\w+)", lines[i]).group(1)
        # TEK SATIRLIK bildirim: `data class X(val a: A, val b: B)` — gövde yok.
        # İlk sürüm bunu atlıyordu ve bir sonraki nesneyi yutuyordu (ölçüldü:
        # SpeedEligibility, ChatPartsJson'u yuttu).
        if "{" not in lines[i] and lines[i].count("(") == lines[i].count(")"):
            chunks.append((name, lines[doc_start:i + 1]))
            i += 1
            continue
        # gövde sonu
        depth = 0
        seen = False
        end = i
        for j in range(i, len(lines)):
            depth += lines[j].count("{") - lines[j].count("}")
            if "{" in lines[j]:
                seen = True
            if seen and depth == 0:
                end = j
                break
            if not seen and j > i and depth == 0 and lines[j].rstrip().endswith(")"):
                end = j
                break
        chunks.append((name, lines[doc_start:end + 1]))
        i = end + 1
    return chunks


def imports_for(body: str, all_imports) -> list:
    """Bildirimin kullandığı importları seç — basit ad eşleşmesi."""
    keep = []
    for imp in all_imports:
        simple = imp.rsplit(".", 1)[-1]
        # `Template` (alias) ya da düz ad
        target = simple.split(" as ")[-1].strip()
        if re.search(r"\b" + re.escape(target) + r"\b", body):
            keep.append(imp)
    return keep


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--dry", action="store_true")
    a = ap.parse_args()

    text = SRC.read_text(encoding="utf-8")
    lines = text.splitlines()

    ce = class_end(lines)
    print(f"ChatViewModel sınıfı: 1-{ce + 1} ({ce + 1} satır)")
    print(f"kuyruk: {ce + 2}-{len(lines)} ({len(lines) - ce - 1} satır)")

    all_imports = [l[len("import "):].strip() for l in lines if l.startswith("import ")]
    chunks = split_tail(lines, ce + 1)
    print(f"top-level bildirim: {len(chunks)} → " + ", ".join(n for n, _ in chunks))

    by_name = {n: b for n, b in chunks}
    planned = []
    for fname, names in GROUPS.items():
        missing = [n for n in names if n not in by_name]
        if missing:
            raise SystemExit(f"bildirim bulunamadı: {missing}")
        body = "\n\n".join("\n".join(by_name[n]) for n in names)
        nlines = body.count("\n") + 1
        if nlines > 790:
            raise SystemExit(f"{fname} {nlines} satır — tavan 800, grubu böl")
        planned.append((fname, names, body, nlines))
        print(f"  {fname}: {nlines} satır ← {', '.join(names)}")

    leftover = [n for n in by_name if not any(n in names for _, names, _, _ in planned)]
    if leftover:
        raise SystemExit(f"gruba atanmamış bildirim: {leftover}")

    if a.dry:
        print("\nkuru koşu — uygulamak için --dry kaldır")
        return 0

    for fname, names, body, _ in planned:
        imps = sorted(set(imports_for(body, all_imports)))
        head = (
            f"{PKG}\n\n"
            + "\n".join(f"import {i}" for i in imps)
            + "\n\n/**\n"
            + f" * ChatViewModel.kt'ten ayrıldı (g105, 2026-12-07).\n"
            + f" * {HEADER[fname]}\n"
            + " *\n"
            + " * Bu bildirimler zaten `internal` top-level'dı: sınıfla özel durum\n"
            + " * paylaşmıyorlardı, yalnız aynı dosyada duruyorlardı. Taşımak\n"
            + " * davranış değiştirmez — 22k satırlık dosyadan 1 750 satır çıktı.\n"
            + " */\n"
        )
        out = SRC.parent / fname
        out.write_text(head + body + "\n", encoding="utf-8")
        print(f"yazıldı: {fname} ({out.stat().st_size} bayt, {len(imps)} import)")

    # ChatViewModel'i sınıf kapanışında kes
    SRC.write_text("\n".join(lines[: ce + 1]) + "\n", encoding="utf-8")
    print(f"ChatViewModel.kt: {len(lines)} → {ce + 1} satır")
    return 0


if __name__ == "__main__":
    sys.exit(main())
