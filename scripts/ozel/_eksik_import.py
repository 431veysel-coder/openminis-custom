"""Eksik import denetimi — derleyicinin "Unresolved reference" sınıfı.

## Neden var (ölçüldü)

`1.15-ozel.57` ve `.58` turlarında **üç CI turu** yalnız eksik import yüzünden
boşa gitti:

  · `.57`  `StopConfirmDialog` (silme aralığı hatası, ayrı sınıf)
  · `.58`  `Box` / `Spacer` → `Unresolved reference 'Box'`
  · `.58b` `AndroidManifest`/`formatElapsed` benzeri küçük eksikler

Yerel kapılar `kotlin-hizli` **kullanılmayan** importu görüyordu, **eksik**
importu görmüyordu. Eksik import bir sözdizimi hatası değil, bir **ad
çözümleme** hatası; ayrıştırıcı olmadan da yakalanabilir: kullanılan simge
tabloda tanımlıysa ve dosyada tanımı/importu yoksa, derleyici de bulamaz.

## Ne yapar

Sabit bir tablo: yaygın Compose/Android simgesi → beklenen import yolu.
Tablo bilerek **küçük ve kesin**: yalnız bu projede gerçekten kullanılan ve
adı başka bir yerde tanımlı olmayan simgeler. Yanlış pozitif, kapıyı susturur.

Muafiyet: dosya `// kapi-import-muaf:` satırı içeriyorsa atlanır.
"""

from __future__ import annotations

import re
from pathlib import Path

# simge -> zorunlu import (import satırı bu yolu içermeli)
REQUIRED: dict[str, str] = {
    # layout
    "Box": "androidx.compose.foundation.layout.Box",
    "Spacer": "androidx.compose.foundation.layout.Spacer",
    "Surface": "androidx.compose.material3.Surface",
    "PaddingValues": "androidx.compose.foundation.layout.PaddingValues",
    "BorderStroke": "androidx.compose.foundation.BorderStroke",
    "CircleShape": "androidx.compose.foundation.shape.CircleShape",
    "BoxWithConstraints": "androidx.compose.foundation.layout.BoxWithConstraints",
    # lazy/grid
    "LazyVerticalGrid": "androidx.compose.foundation.lazy.grid.LazyVerticalGrid",
    "GridCells": "androidx.compose.foundation.lazy.grid.GridCells",
    "GridItemSpan": "androidx.compose.foundation.lazy.grid.GridItemSpan",
    # graphics
    "alpha": "androidx.compose.ui.draw.alpha",
    "Color": "androidx.compose.ui.graphics.Color",
    "Alignment": "androidx.compose.ui.Alignment",
}

# `X(` ya da `X {` ya da `X.` biçiminde geçiyorsa kullanılıyor demektir.
def _used(text: str, name: str) -> bool:
    return re.search(r"(?<![\w.])" + re.escape(name) + r"\s*[({.]", text) is not None


def _imported(text: str, fq: str) -> bool:
    leaf = fq.rsplit(".", 1)[-1]
    for line in text.splitlines():
        s = line.strip()
        if not s.startswith("import "):
            continue
        path = s[len("import "):].strip()
        if path == fq or path.startswith(fq + " as "):
            return True
        # aynı paketten yıldız importu da yeter
        if path.endswith(".*") and fq.startswith(path[:-2] + "."):
            return True
        # `X.Y.Z` importu `Z` diye değil, dosyada tanımlı olabilir — aşağıdaki
        # "dosyada tanımlı mı" kontrolü bunu karşılar.
        if path.rsplit(".", 1)[-1] == leaf and path.startswith("androidx.compose"):
            return True
    return False


def _declared(text: str, name: str) -> bool:
    """Simge bu dosyada tanımlı mı (yerel class/fun/val)?"""
    pats = [
        rf"\b(?:fun|class|object|val|var|interface)\s+{re.escape(name)}\b",
        rf"\btypealias\s+{re.escape(name)}\b",
    ]
    return any(re.search(p, text) for p in pats)


def check_file(path: Path, problems: list[str], root: Path) -> None:
    text = path.read_text(errors="ignore")
    if "kapi-import-muaf:" in text:
        return
    # Yalnız Compose UI dosyaları: `androidx.compose` importu olanlar.
    if "import androidx.compose" not in text:
        return
    for name, fq in REQUIRED.items():
        if not _used(text, name):
            continue
        if _declared(text, name):
            continue
        if _imported(text, fq):
            continue
        try:
            rel = path.relative_to(root)
        except ValueError:
            rel = path
        problems.append(f"{rel}: eksik import {name} ({fq})")


# ── KDoc link tuzagi ────────────────────────────────────────────────────────
# Kotlin KDoc icindeki `[...]` bir LINK'tir. Icerikte `.` varsa (ornek
# `[F0.5]`) ayristirici "Closing bracket expected" der ve TUM dosya derlenmez.
# 2026-11-28'de iki CI turu yalniz bunun icin gitti (ModelGroupsScreen,
# ModelHealthTest). Kapi bunu yakalar: yalniz `.` iceren ve bilinen bir tur
# etiketi olmayan koseli ifadeler.
import re as _re

_BAD_LINK = _re.compile(r"\[[A-Za-z0-9_]+\.[A-Za-z0-9_.]+\]")

# [K-016 · 2026-11-30] Gecerli referans != tuzak.
# Kural `[...]` icinde `.` goren her seyi kirmizi yapiyordu; `[StopSummary.hasBackground]`
# gibi **dogru** bir KDoc linki de bu kaliba uyuyor ve ChatViewModel'e dokunan her
# commit 24 sahte hata aliyordu (olculdu: K-016). Tuzak olan `[F0.5]`: noktayla
# ayrilan parca bir TANIMLAYICI degil ("5"). Kural artik bunu ayirir.
_VALID_REF = _re.compile(r"^[A-Za-z_]\w*$")


def _is_real_link(content: str) -> bool:
    """KDoc icerigi gercek bir referans mi (o zaman tuzak degil)?"""
    parts = [p for p in content.split(".") if p]
    return bool(parts) and all(_VALID_REF.match(p) is not None for p in parts)


def check_kdoc_links(path: Path, problems: list[str], root: Path) -> None:
    text = path.read_text(errors="ignore")
    for m in _BAD_LINK.finditer(text):
        # Gecerli referanslari atla: onlar derlenir, kapi borc odetmemeli.
        inner = m.group(0)[1:-1]
        if ".." in inner:
            continue  # `[insertIdx..]` bir aralik, KDoc linki degil
        if _is_real_link(inner):
            continue
        # Yalniz YORUM satirlarinda anlamli: dizi indekslemesi `a[i]` bu kalipla
        # eslesmiyor (icinde nokta yok), ama `map[1.0]` gibi bir sey olabilir —
        # o yuzden satirin yorum oldugunu dogruluyoruz.
        line_start = text.rfind("\n", 0, m.start()) + 1
        line = text[line_start:text.find("\n", m.start()) if "\n" in text[m.start():] else len(text)]
        stripped = line.lstrip()
        if not (stripped.startswith("*") or stripped.startswith("/*") or stripped.startswith("//")):
            continue
        try:
            rel = path.relative_to(root)
        except ValueError:
            rel = path
        problems.append(
            f"{rel}: KDoc linki ayristirmayi bozar {m.group(0)} — koseli parantezi kaldir",
        )
