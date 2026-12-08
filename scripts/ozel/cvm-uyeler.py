#!/usr/bin/env python3
"""[2026-12-07 · g105/2] Bir sınıfın fonksiyonlarını "özel duruma dokunma"ya göre ölç.

## Soru
`ChatViewModel` 20 564 satır. Hangi fonksiyonlar sınıfın **private** üyelerine
hiç dokunmuyor? Onlar `ChatViewModel.xxx()` uzantısına taşınabilir: uzantı
fonksiyonu sınıfın private üyesini göremez, ama kendi parametreleriyle çalışan
bir fonksiyon zaten görmek zorunda değildir.

## Yöntem
1. Sınıf gövdesindeki tüm `private val/var/fun` adlarını çıkar (durum yüzeyi).
2. Her fonksiyonun gövdesini kes.
3. Gövdede geçen özel adları bul (yorum/dize temizlenmiş metinde, kelime sınırı).
4. `temiz` = hiç private üyeye dokunmuyor → taşınabilir.
5. Kümeler: yalnız kendi private yardımcılarına dokunanlar birlikte taşınır.

## Kullanım
    python3 scripts/ozel/cvm-uyeler.py [--dosya YOL] [--ozet]
"""
import argparse
import re
import sys
from pathlib import Path

DEFAULT = Path("/var/minis/shared/mxrepo/src/android/app/src/main/java/com/openminis/app/ui/chat/ChatViewModel.kt")

FUN = re.compile(r"^    (?:private |internal |public |protected )?(?:suspend )?(?:override )?fun (?:<[^>]+> )?(\w+)")
STATE = re.compile(r"^    (?:private |internal |public |protected )?(?:@\w+ )?(?:lateinit )?(?:var|val) (\w+)")
PFUN = re.compile(r"^    private (?:suspend )?fun (?:<[^>]+> )?(\w+)")


def blank_noise(text: str) -> str:
    out = []
    i, n = 0, len(text)
    in_block = in_raw = in_line = False
    while i < n:
        if in_raw:
            if text.startswith('"""', i):
                in_raw = False
                out.append('"""')
                i += 3
            else:
                out.append("\n" if text[i] == "\n" else " ")
                i += 1
            continue
        if in_block:
            if text.startswith("*/", i):
                in_block = False
                out.append("  ")
                i += 2
            else:
                out.append("\n" if text[i] == "\n" else " ")
                i += 1
            continue
        if in_line:
            if text[i] == "\n":
                in_line = False
                out.append("\n")
            else:
                out.append(" ")
            i += 1
            continue
        if text.startswith('"""', i):
            in_raw = True
            out.append('"""')
            i += 3
            continue
        if text.startswith("/*", i):
            in_block = True
            out.append("  ")
            i += 2
            continue
        if text.startswith("//", i):
            in_line = True
            out.append("  ")
            i += 2
            continue
        out.append(text[i])
        i += 1
    s = "".join(out)
    return re.sub(r'"(?:[^"\\]|\\.)*"', '""', s)


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--dosya", default=str(DEFAULT))
    ap.add_argument("--ozet", action="store_true")
    a = ap.parse_args()

    raw = Path(a.dosya).read_text(encoding="utf-8")
    code = blank_noise(raw)
    lines = code.splitlines()
    raw_lines = raw.splitlines()

    start = next(i for i, l in enumerate(raw_lines) if l.startswith("class ChatViewModel("))
    depth = 0
    seen = False
    end = len(lines)
    for i in range(start, len(raw_lines)):
        depth += raw_lines[i].count("{") - raw_lines[i].count("}")
        if "{" in raw_lines[i]:
            seen = True
        if seen and depth == 0:
            end = i
            break

    body_lines = lines[start:end]
    state = set()
    private_funs = set()
    for l in body_lines:
        m = STATE.match(l)
        if m:
            state.add(m.group(1))
        m = PFUN.match(l)
        if m:
            private_funs.add(m.group(1))
    surface = state | private_funs
    print(f"sınıf: {start + 1}-{end + 1} ({end - start - 1} satır) · "
          f"private yüzey: {len(state)} durum + {len(private_funs)} fun = {len(surface)}")

    starts = [(i, m.group(1)) for i, l in enumerate(body_lines) if (m := FUN.match(l))]
    fns = []
    for k, (i, name) in enumerate(starts):
        j = starts[k + 1][0] if k + 1 < len(starts) else len(body_lines)
        text = "\n".join(body_lines[i:j])
        touched = {n for n in surface if re.search(r"\b" + re.escape(n) + r"\b", text)}
        fns.append({"name": name, "start": i + start + 1, "end": j + start,
                    "lines": j - i, "private": touched})

    clean = [f for f in fns if not f["private"]]
    by_name = {f["name"]: f for f in fns}
    print(f"\nfonksiyon: {len(fns)} · özel duruma DOKUNMAYAN: {len(clean)}")
    cl = sorted(clean, key=lambda f: -f["lines"])
    print("en büyük temiz 15:")
    for f in cl[:15]:
        print(f"  {f['lines']:5d}  {f['name']}  ({f['start']}-{f['end']})")
    print(f"toplam temiz satır: {sum(f['lines'] for f in clean)}")

    if a.ozet:
        return 0

    def closure(names):
        out = set(names)
        changed = True
        while changed:
            changed = False
            for n in list(out):
                f = by_name.get(n)
                if not f:
                    continue
                for p in f["private"]:
                    if p in private_funs and p not in out:
                        out.add(p)
                        changed = True
        return out

    groups = []
    used = set()
    for f in cl:
        if f["name"] in used:
            continue
        g = closure({f["name"]})
        if len(g) > 1:
            used |= g
            groups.append((sum(by_name[x]["lines"] for x in g if x in by_name), sorted(g)))
    groups.sort(reverse=True)
    print(f"\n birden fazla uyeli kumeler: {len(groups)} · en buyuk 5:")
    for sz, g in groups[:5]:
        print(f"  {sz:5d} satır · {len(g)} üye · {', '.join(g[:6])}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
