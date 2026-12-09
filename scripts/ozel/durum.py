#!/usr/bin/env python3
"""Durum defteri — sohbet özeti yerine MAKİNEDEN türetilen durum.

## Neden var

Ölçülen sorun (2026-12-05): konuşma özeti üç şeyi karıştırıyor —

  1. **Olgu** ("45 864 043 bayt", "CI koşusu 47504400801 yeşil") — bunlar
     makinede yazılı, özetlemek onları bozar: sayı unutulur, tarih karışır.
  2. **Yargı** ("bu riskli", "önce şu yapılmalı") — bunu yalnız model yazabilir.
  3. **Niyet** (kullanıcının cümlesi) — kırpılırsa iş anlamını kaybeder.

Özet üçünü tek metne sıkıştırınca olgu yargıya karışıyor ve "bitti" denen iş
kanıtsız kalıyor. Bu betik **olgu katmanını kaynaklardan yeniden üretir**;
model yalnız yargı dosyasını (`durum-yargi.json`) yazar.

## Çıktı

  DURUM.md     — insan/ajan okur, bölümlere ayrılmış, ≤ ~2 500 jeton hedefi
  DURUM.json   — makine okur (kapılar, ekran, denetim)

## Kural

Her satırın bir **kaynağı** var: `git:<sha>` · `dosya:satır` · `ci:<run>` ·
`test:<ad>` · `kapi:<ad>` · `defter:<id>`. Kaynağı olmayan iddia "kanıtsız"
işaretlenir ve kapı kırmızı yanar — bu depoda kapı ölçer, niyet değil.

KULLANIM
    python3 scripts/ozel/durum.py                 # üret + yaz
    python3 scripts/ozel/durum.py --check         # yalnız denetle (kapı)
    python3 scripts/ozel/durum.py --stdout        # yazmadan bas
    python3 scripts/ozel/durum.py --kendini-sina  # 8 kasıtlı vaka
"""
from __future__ import annotations

import argparse
import json
import re
import subprocess
import sys
from datetime import datetime, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SCHEMA = 1
OUT_MD = ROOT / "docs/ozel/DURUM.md"
OUT_JSON = ROOT / "docs/ozel/DURUM.json"
JUDGMENT = ROOT / "docs/ozel/durum-yargi.json"

# Bölüm sırası = önem sırası. Kırpma gerektiğinde sondan kesilir; ilk
# dörtlük (amaç, kısıt, bitti, sıradaki) hiç kesilmez.
SECTIONS = [
    "kimlik", "amac", "kisitlar", "bitti", "siradaki",
    "yapiliyor", "yapilmadi", "kontrol", "testler",
    "dosyalar", "kararlar", "yanlislar", "olcumler", "sorular", "riskler",
]

# Kırpma tavanı: bu sayının üstünde bölüm kısaltılır, ilk 4 bölüm asla.
MAX_LINES_PER_SECTION = 8

# Defterin jeton bütçesi. Aşarsa ALT sıradaki bölümler 3 satıra iner.
# 2 500 ≈ pencerenin %2'si (128k modelde); devralan ajan defteri okur,
# sohbetin tamamını değil — asıl kazanç burada.
MAX_TOKENS = 2500


def estimate_tokens(text: str) -> int:
    """`ContextSizeMeter` ile aynı kural (harf/4.5, rakam/2, ascii*0.35, CJK*1)."""
    letters = digits = ascii_other = non_ascii = 0
    for ch in text:
        cp = ord(ch)
        if cp >= 128:
            non_ascii += 1
        elif ch.isalpha():
            letters += 1
        elif ch.isdigit():
            digits += 1
        else:
            ascii_other += 1
    return int(-(-(letters / 4.5 + digits / 2.0 + ascii_other * 0.35 + non_ascii) // 1))


def run(cmd: list[str], cwd: Path | None = None) -> str:
    try:
        p = subprocess.run(cmd, cwd=cwd or ROOT, capture_output=True, text=True, timeout=120)
        return (p.stdout or "").strip()
    except Exception:  # noqa: BLE001 — durum üretimi asla çökmemeli
        return ""


# ── Kaynaklar ───────────────────────────────────────────────────────────────


def git_facts() -> dict:
    head = run(["git", "log", "-1", "--format=%h|%s|%ad", "--date=short"]).split("|")
    branch = run(["git", "rev-parse", "--abbrev-ref", "HEAD"])
    count = run(["git", "rev-list", "--count", "HEAD"])
    dirty = run(["git", "status", "--porcelain"])
    return {
        "dal": branch or "?",
        "head": head[0] if head and head[0] else "?",
        "head_ozet": head[1] if len(head) > 1 else "",
        "head_tarih": head[2] if len(head) > 2 else "",
        "commit": count or "?",
        "kirli": bool(dirty),
        "kirli_dosya": len([l for l in dirty.splitlines() if l.strip()]),
    }


def version_facts() -> dict:
    text = ""
    gradle = ROOT / "src/android/app/build.gradle.kts"
    if gradle.exists():
        text = gradle.read_text(errors="ignore")
    name = re.search(r'versionName\s*=\s*"([^"]+)"', text)
    code = re.search(r"versionCode\s*=\s*(\d+)", text)
    return {"surum": name.group(1) if name else "?", "kod": code.group(1) if code else "?"}


def size_facts() -> dict:
    path = ROOT / "docs/ozel/apk-boyut.json"
    try:
        data = json.loads(path.read_text())
    except Exception:  # noqa: BLE001
        return {"olculen": None}
    versions = data.get("surumler", {})
    if not versions:
        return {"olculen": None}
    last = list(versions)[-1]
    return {"son": last, "bayt": versions[last].get("bytes"), "kayit": len(versions)}


def test_facts() -> dict:
    out = run(["rg", "-c", "@Test", str(ROOT / "src/android/app/src/test"), "-g", "*.kt"])
    total = 0
    for line in out.splitlines():
        _, _, n = line.rpartition(":")
        if n.isdigit():
            total += int(n)
    files = run(["rg", "--files", str(ROOT / "src/android/app/src/test"), "-g", "*.kt"])
    return {"test": total, "dosya": len([l for l in files.splitlines() if l.strip()])}


def task_facts() -> list[dict]:
    """Görev defteri — varsa. Bu betik /var/minis dışında da çalışmalı: yoksa boş."""
    path = Path("/var/minis/shared/gorevler.json")
    if not path.exists():
        return []
    try:
        data = json.loads(path.read_text())
    except Exception:  # noqa: BLE001
        return []
    out = []
    for t in data:
        out.append(
            {
                "id": t.get("id", "?"),
                "baslik": t.get("baslik", "")[:90],
                "durum": t.get("durum", "?"),
                "kanit": (t.get("kanit") or "").strip(),
                "not": (t.get("not") or "").strip()[:120],
            }
        )
    return out


def judgment() -> dict:
    """Yargı dosyası — modelin yazdığı tek katman. Yoksa boş, uydurma yok."""
    if not JUDGMENT.exists():
        return {}
    try:
        return json.loads(JUDGMENT.read_text())
    except Exception:  # noqa: BLE001
        return {}


# ── Durum nesnesi ───────────────────────────────────────────────────────────


def build() -> dict:
    g = git_facts()
    v = version_facts()
    s = size_facts()
    t = test_facts()
    tasks = task_facts()
    j = judgment()

    done, open_, doing, dropped = [], [], [], []
    for task in tasks:
        item = {
            "id": task["id"],
            "baslik": task["baslik"],
            "kaynak": f"defter:{task['id']}",
            "kanit": task["kanit"],
        }
        if task["durum"] == "bitti":
            done.append(item)
        elif task["durum"] in ("yapiliyor",):
            doing.append(item)
        elif task["durum"] in ("acik", "bekliyor"):
            open_.append(item)
        elif task["durum"] == "dustu":
            dropped.append({**item, "neden": task["not"]})

    return {
        "sema": SCHEMA,
        "uretim": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "kimlik": {
            "surum": v["surum"],
            "versionCode": v["kod"],
            "dal": g["dal"],
            "head": g["head"],
            "commit_sayisi": g["commit"],
            "kirli": g["kirli"],
            "kirli_dosya": g["kirli_dosya"],
            "apk_bayt": s.get("bayt"),
            "apk_surum": s.get("son"),
            "test": t["test"],
            "test_dosya": t["dosya"],
        },
        "amac": j.get("amac", []),
        "kisitlar": j.get("kisitlar", []),
        "bitti": done + j.get("bitti_ek", []),
        "siradaki": j.get("siradaki", []) + [
            {"baslik": o["baslik"], "kaynak": o["kaynak"], "neden": "defterde açık"}
            for o in open_
        ],
        "yapiliyor": doing,
        "yapilmadi": dropped + j.get("yapilmadi", []),
        "kontrol": j.get("kontrol", []),
        "testler": j.get("testler", []),
        "dosyalar": j.get("dosyalar", []),
        "kararlar": j.get("kararlar", []),
        "yanlislar": j.get("yanlislar", []),
        "olcumler": j.get("olcumler", []),
        "sorular": j.get("sorular", []),
        "riskler": j.get("riskler", []),
    }


# ── Denetim ─────────────────────────────────────────────────────────────────


def check(state: dict) -> list[str]:
    """Sema denetimi. Dönen liste boşsa defter geçerli."""
    problems: list[str] = []
    if state.get("sema") != SCHEMA:
        problems.append(f"sema {state.get('sema')} ≠ {SCHEMA}")
    if not state.get("amac"):
        problems.append("amac boş: defter ne için var, yazılmamış")
    if not state.get("kisitlar"):
        problems.append("kisitlar boş: kaybolması zarar veren bölüm boş bırakılamaz")

    # Her 'bitti' kanıt ister. Kanıtsız bitti = yalan riski.
    for item in state.get("bitti", []):
        if not (item.get("kanit") or "").strip():
            problems.append(f"kanıtsız bitti: {item.get('baslik', '?')[:60]}")
        if not (item.get("kaynak") or "").strip() and not (item.get("kanit") or "").strip():
            problems.append(f"kaynaksız bitti: {item.get('baslik', '?')[:60]}")

    # Kontrol/test satırları sonuç taşımalı: "baktım" demek sonuç değil.
    for key in ("kontrol", "testler"):
        for item in state.get(key, []):
            if not (item.get("sonuc") or "").strip():
                problems.append(f"{key}: sonuçsuz satır: {item.get('ne', '?')[:50]}")

    # Sayı iddiaları kaynak taşımalı.
    for item in state.get("olcumler", []):
        if not (item.get("kaynak") or "").strip():
            problems.append(f"ölçüm kaynaksız: {item.get('ne', '?')[:50]}")

    # Kimlik alanları boş olamaz.
    for key in ("surum", "dal", "head"):
        if not str(state.get("kimlik", {}).get(key, "")).strip():
            problems.append(f"kimlik.{key} boş")
    return problems


# ── Yazım ───────────────────────────────────────────────────────────────────


def _bullets(items: list, render) -> list[str]:
    if not items:
        return ["_(yok)_"]
    lines = [render(i) for i in items]
    if len(lines) > MAX_LINES_PER_SECTION:
        rest = len(lines) - MAX_LINES_PER_SECTION
        lines = lines[:MAX_LINES_PER_SECTION] + [f"_(+{rest} satır daha — DURUM.json'da)_"]
    return lines


def render(state: dict) -> str:
    k = state["kimlik"]
    out: list[str] = []
    out.append(f"# DURUM — {k['surum']} (build {k['versionCode']})")
    out.append("")
    out.append(
        f"> Üretildi: {state['uretim']} · dal `{k['dal']}` @ `{k['head']}` "
        f"({k['commit_sayisi']} commit) · {k['test']} test · APK {k['apk_bayt']} bayt"
    )
    out.append("> **Makineden üretildi.** Elle düzenlenmez; yargı `durum-yargi.json`'da.")
    out.append("")

    out.append("## Amaç")
    out += _bullets(state["amac"], lambda s: f"- {s}")
    out.append("")

    out.append("## Kısıtlar (kaybolursa zarar)")
    out += _bullets(state["kisitlar"], lambda s: f"- {s}")
    out.append("")

    out.append("## Bitti (kanıtlı)")
    out += _bullets(
        state["bitti"],
        lambda i: f"- {i['baslik'][:72]} — `{(i.get('kanit') or 'KANITSIZ')[:64]}`",
    )
    out.append("")

    out.append("## Sıradaki")
    out += _bullets(state["siradaki"], lambda i: f"- {i['baslik'][:80]}  · _({i.get('neden', '')})_")
    out.append("")

    out.append("## Yapılıyor")
    out += _bullets(state["yapiliyor"], lambda i: f"- {i['baslik'][:80]}")
    out.append("")

    out.append("## Yapılmadı / ertelendi")
    out += _bullets(state["yapilmadi"], lambda i: f"- {i['baslik'][:80]} — {i.get('neden', '')}")
    out.append("")

    out.append("## Kontrol edilenler")
    out += _bullets(state["kontrol"], lambda i: f"- {i.get('ne', '?')} → **{i.get('sonuc', '?')}** ({i.get('kaynak', '')})")
    out.append("")

    out.append("## Test edilenler")
    out += _bullets(state["testler"], lambda i: f"- {i.get('ne', '?')} → {i.get('sonuc', '?')} ({i.get('kaynak', '')})")
    out.append("")

    out.append("## Dosyalar (yol aynen)")
    out += _bullets(state["dosyalar"], lambda i: f"- `{i.get('yol', '?')}` — {i.get('ne', '')}")
    out.append("")

    out.append("## Kararlar")
    out += _bullets(state["kararlar"], lambda i: f"- {i.get('karar', '?')} — _neden:_ {i.get('neden', '')}")
    out.append("")

    out.append("## Yanlış varsayımlar (denendi, olmadı)")
    out += _bullets(state["yanlislar"], lambda i: f"- {i.get('denendi', '?')} → {i.get('sonuc', '')}")
    out.append("")

    out.append("## Ölçümler")
    out += _bullets(state["olcumler"], lambda i: f"- {i.get('ne', '?')}: {i.get('deger', '?')} ({i.get('kaynak', '')})")
    out.append("")

    out.append("## Açık sorular (kullanıcıya)")
    out += _bullets(state["sorular"], lambda s: f"- {s}" if isinstance(s, str) else f"- {s.get('soru', '?')}")
    out.append("")

    out.append("## Riskler")
    out += _bullets(state["riskler"], lambda s: f"- {s}" if isinstance(s, str) else f"- {s.get('risk', '?')}")
    out.append("")

    # Bütçe: aşarsa **alttaki** bölümleri 3 satıra indir. Üstteki dördü
    # (amaç, kısıt, bitti, sıradaki) hiç kırpılmaz — devralan ajan önce onları
    # okur. Kırpma kararı jeton tahminine göre verilir, satır sayısına göre
    # değil: kısa satırlı bir bölüm uzun satırlıdan ucuzdur.
    if estimate_tokens("\n".join(out)) <= MAX_TOKENS:
        return "\n".join(out)

    # Riskler de korunur: devralan ajanın ilk sorusu "neye dikkat edeyim".
    keep = {
        "## Amaç", "## Kısıtlar (kaybolursa zarar)", "## Bitti (kanıtlı)",
        "## Sıradaki", "## Riskler",
    }
    sections: list[tuple[str, list[str]]] = []
    for line in out:
        if line.startswith("## "):
            sections.append((line, []))
        elif sections:
            sections[-1][1].append(line)

    lines: list[str] = []
    for title, body in sections:
        candidate = lines + [title] + body
        if title in keep or estimate_tokens("\n".join(candidate)) <= MAX_TOKENS:
            lines = candidate
        else:
            short = [b for b in body if b.strip() and not b.startswith("_")][:3]
            room = lines + [title] + short
            if estimate_tokens("\n".join(room)) <= MAX_TOKENS:
                lines = room
    text = "\n".join(lines)
    return text + "\n_(bütçe için kısaltıldı — tamamı DURUM.json'da)_"


# ── Kendini sına ────────────────────────────────────────────────────────────


def selftest() -> int:
    cases = 0
    fails: list[str] = []

    def expect(cond: bool, label: str) -> None:
        nonlocal cases
        cases += 1
        if not cond:
            fails.append(label)

    base = {
        "sema": SCHEMA,
        "amac": ["test"],
        "kisitlar": ["k"],
        "kimlik": {
            "surum": "1", "dal": "d", "head": "h", "versionCode": "1",
            "commit_sayisi": "1", "test": 1, "apk_bayt": 1,
        },
        "bitti": [], "siradaki": [], "yapiliyor": [], "yapilmadi": [],
        "kontrol": [], "testler": [], "dosyalar": [], "kararlar": [],
        "yanlislar": [], "olcumler": [], "sorular": [], "riskler": [],
        "uretim": "x",
    }
    expect(check(base) == [], "temiz defter geçmeli")

    expect("kanıtsız bitti" in " ".join(check({**base, "bitti": [{"baslik": "x", "kanit": ""}]})), "kanıtsız bitti yakalanmalı")
    expect(check({**base, "bitti": [{"baslik": "x", "kanit": "ci:1"}]}) == [], "kanıtlı bitti geçmeli")
    expect("sonuçsuz" in " ".join(check({**base, "kontrol": [{"ne": "x"}]})), "sonuçsuz kontrol yakalanmalı")
    expect("kaynaksız" in " ".join(check({**base, "olcumler": [{"ne": "x", "deger": "1"}]})), "kaynaksız ölçüm yakalanmalı")
    expect("amac boş" in " ".join(check({**base, "amac": []})), "boş amaç yakalanmalı")
    expect("kisitlar boş" in " ".join(check({**base, "kisitlar": []})), "boş kısıt yakalanmalı")
    expect("sema" in " ".join(check({**base, "sema": 99})), "şema uyuşmazlığı yakalanmalı")

    # Render: bölüm başlıkları ve kırpma.
    text = render({**base, "bitti": [{"baslik": f"i{n}", "kanit": "c"} for n in range(30)]})
    expect("## Bitti (kanıtlı)" in text, "bitti başlığı yazılmalı")
    expect("satır daha" in text, "uzun bölüm kırpılmalı")

    print(f"self-test: {cases - len(fails)}/{cases} geçti")
    for f in fails:
        print("  KIRMIZI:", f)
    return 0 if not fails else 1


def _logla_hedef(amac, kisit, sirada):
    """[g193] Hedef/kısıt yazıldığında log'a düşer — 'hedef' kanalı."""
    import subprocess as _sp
    try:
        _sp.run([sys.executable, str(Path(__file__).with_name("log.py")), "yaz",
                 "--kanal", "hedef",
                 "--ozet", f"amac {len(amac)} · kisit {len(kisit)} · sirada {sirada}",
                 "--seviye", "OK"], capture_output=True, timeout=15)
    except Exception:
        pass


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--check", action="store_true")
    ap.add_argument("--stdout", action="store_true")
    ap.add_argument("--kendini-sina", action="store_true")
    args = ap.parse_args()

    if args.kendini_sina:
        return selftest()

    state = build()
    problems = check(state)
    text = render(state)

    if args.stdout:
        print(text)
        return 0 if not problems else 1

    if args.check:
        if problems:
            print(f"durum: {len(problems)} sorun")
            for p in problems[:20]:
                print("  -", p)
            return 1
        print(f"durum: geçerli ({len(state['bitti'])} bitti, {len(state['siradaki'])} sıradaki)")
        return 0

    _logla_hedef(
        state.get("amac") or [], state.get("kisitlar") or [],
        len(state.get("siradaki") or []))
    OUT_MD.parent.mkdir(parents=True, exist_ok=True)
    OUT_MD.write_text(text)
    OUT_JSON.write_text(json.dumps(state, ensure_ascii=False, indent=1))
    print(f"yazıldı: {OUT_MD.relative_to(ROOT)} · {OUT_JSON.relative_to(ROOT)}")
    if problems:
        print(f"UYARI: {len(problems)} sorun (kapı kırmızı yanar)")
        for p in problems[:10]:
            print("  -", p)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
