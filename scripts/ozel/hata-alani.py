#!/usr/bin/env python3
"""Derleme hatasını ALANA bağla — "hangi özellik kırdı" sorusuna cevap.

## Neden var

Ölçülen durum (2026-12-04): CI'da Compile kırmızı olduğunda elimizde yalnız
şu vardı:

    e: .../ui/team/TeamEditorScreen.kt:715:1 Expecting a top level declaration

Bu satır *nerede* olduğunu söylüyor, *hangi işin* kırdığını söylemiyor.
Toplu (parti) entegrasyonda 10 özellik aynı derlemede birleşiyor; hata
çıktığında "hangisini geri alacağım" sorusu cevapsız kalıyor. Sonuç: ya hepsi
geri alınıyor ya da körlemesine düzeltme deneniyor.

## Ne yapar

1. CI günlüğündeki `e: file://…/<yol>/<Dosya>.kt:<satır>:<kolon> <mesaj>`
   satırlarını çıkarır.
2. Her dosyayı bir **alana** eşler (`ALANLAR`).
3. Alanı, o alana dokunan **son commit'lere** bağlar (`git log`).
4. Özet: alan → hata sayısı → son commit → dosyalar.

## Kullanım

    hata-alani.py --log /tmp/compile.log
    hata-alani.py --log /tmp/compile.log --json
    hata-alani.py --kendini-sina

## Sınır (dürüst)

Alan eşlemesi **yol tabanlı**. Bir hata başka alandaki bir imza değişikliğinden
kaynaklanıyorsa (`ChatViewModel` metodu silinmiş, `ui/team` çağırıyor) yol
yanıltır. Bu yüzden çıktı "alan" değil **"hata yeri"** der; son commit bağlantısı
yalnız **ipucu**dur, kanıt değil. Kök nedeni bulmak hâlâ insan/ajan işi —
ama artık nereye bakacağını söylüyor.
"""
from __future__ import annotations

import argparse
import json
import re
import subprocess
import sys
from pathlib import Path

#: Yol parçası → alan adı. Sıra anlamlı: ilk eşleşen kazanır.
ALANLAR: list[tuple[str, str]] = [
    ("agent/team/", "ekip-motoru"),
    ("ui/team/", "ekip-arayuz"),
    ("data/team/", "ekip-veri"),
    ("debug/", "headless-kosu"),
    ("ui/chat/", "sohbet"),
    ("agent/jobs/", "is-kuyrugu"),
    ("agent/", "ajan"),
    ("sandbox/", "kabuk"),
    ("service/", "servis"),
    ("data/", "veri"),
    ("ui/settings/", "ayarlar"),
    ("ui/navigation/", "gezinme"),
    ("ui/", "arayuz-diger"),
    ("scheduled/", "zamanlama"),
    ("tools/", "araclar"),
    ("res/", "kaynaklar"),
    ("test/", "test"),
]

#: `e: file:///.../Foo.kt:715:1 mesaj`
#: Ayrıca Java: `.../Foo.java:[715,1] error: mesaj`
KOTLIN = re.compile(r"^.*?\be: file://(?P<path>[^\s:]+\.kt):(?P<line>\d+):(?P<col>\d+)\s*(?P<msg>.*)$")
JAVA = re.compile(r"^.*?(?P<path>[^\s:]+\.java):\[(?P<line>\d+),(?P<col>\d+)\]\s*(?P<msg>.*)$")
#: Gradle'ın "what went wrong" başlığı; hata sayısı için.
SUMMARY = re.compile(r"^\s*(?P<n>\d+) errors?\b", re.IGNORECASE)


def alan_of(yol: str) -> str:
    """Yol → alan. Bilinmeyen yol `diger`."""
    for parca, ad in ALANLAR:
        if parca in yol:
            return ad
    return "diger"


def parse(log: str) -> list[dict]:
    out: list[dict] = []
    seen: set[tuple[str, int, str]] = set()
    for raw in log.splitlines():
        # CI günlükleri zaman damgasıyla gelir: `2026-12-04T22:53:03.6Z e: ...`
        line = re.sub(r"^\d{4}-\d\d-\d\dT[\d:.]+Z ", "", raw)
        m = KOTLIN.match(line) or JAVA.match(line)
        if not m:
            continue
        yol, ln, msg = m.group("path"), int(m.group("line")), m.group("msg").strip()
        key = (yol, ln, msg[:80])
        if key in seen:
            continue  # aynı hata iki kez basılıyor (gradle tekrar)
        seen.add(key)
        out.append({
            "dosya": yol,
            "kisa": yol.split("/src/")[-1] if "/src/" in yol else yol.rsplit("/", 1)[-1],
            "satir": ln,
            "kolon": int(m.group("col")),
            "mesaj": msg,
            "alan": alan_of(yol),
        })
    return out


def son_commitler(dosyalar: list[str], adet: int = 3) -> dict[str, list[str]]:
    """Her dosya için son [adet] commit (özet satırı). Git yoksa boş."""
    out: dict[str, list[str]] = {}
    for d in dosyalar:
        try:
            r = subprocess.run(
                ["git", "log", f"-{adet}", "--format=%h %s", "--", d],
                capture_output=True, text=True, timeout=20,
            )
            out[d] = [l for l in r.stdout.splitlines() if l.strip()]
        except Exception:
            out[d] = []
    return out


def rapor(hatalar: list[dict], with_git: bool) -> str:
    if not hatalar:
        return "✓ derleme hatası bulunamadı"

    by_area: dict[str, list[dict]] = {}
    for h in hatalar:
        by_area.setdefault(h["alan"], []).append(h)

    b = [f"=== DERLEME HATASI: {len(hatalar)} hata · {len(by_area)} alan ==="]
    for alan, hs in sorted(by_area.items(), key=lambda kv: -len(kv[1])):
        b.append("")
        b.append(f"▶ {alan}  ({len(hs)} hata)")
        dosyalar = []
        for h in hs[:8]:
            b.append(f"    {h['kisa']}:{h['satir']}:{h['kolon']}  {h['mesaj'][:110]}")
            if h["dosya"] not in dosyalar:
                dosyalar.append(h["dosya"])
        if len(hs) > 8:
            b.append(f"    … +{len(hs) - 8} hata")
        if with_git:
            git = son_commitler(dosyalar[:3])
            for d in dosyalar[:3]:
                cs = git.get(d) or []
                if cs:
                    b.append(f"    son commit ({d.rsplit('/', 1)[-1]}):")
                    for c in cs:
                        b.append(f"      {c[:100]}")
    b.append("")
    b.append("NOT: alan = hata YERİ. Kök neden başka alanda olabilir "
             "(imza değişikliği çağıranı kırar); son commit ipucudur, kanıt değil.")
    return "\n".join(b)


# ── kendini sına ───────────────────────────────────────────────────────────

FIXTURE = """\
2026-12-04T22:53:03.6Z e: file:///home/runner/work/x/x/src/android/app/src/main/java/com/openminis/app/ui/team/TeamEditorScreen.kt:715:1 Expecting a top level declaration
2026-12-04T22:53:03.6Z e: file:///home/runner/work/x/x/src/android/app/src/main/java/com/openminis/app/ui/team/TeamEditorScreen.kt:715:4 Expecting a top level declaration
2026-12-04T22:53:04.1Z e: file:///home/runner/work/x/x/src/android/app/src/main/java/com/openminis/app/agent/team/CouncilLoop.kt:99:22 Unresolved reference: teamRules
2026-12-04T22:53:05.0Z e: file:///home/runner/work/x/x/src/android/app/src/main/java/com/openminis/app/ui/chat/ChatViewModel.kt:5570:13 Expecting member declaration
2026-12-04T22:53:06.0Z /home/runner/work/x/x/src/android/app/src/main/java/com/openminis/app/sandbox/FsSpace.java:[12,5] error: cannot find symbol
2026-12-04T22:53:07.0Z BUILD FAILED
"""


def kendini_sina() -> int:
    """5 vakayla sınar. Kırmızıysa rapor güvenilmez."""
    ok = True

    def chk(ad: str, kosul: bool, ek: str = "") -> None:
        nonlocal ok
        if not kosul:
            ok = False
        print(("  ✓ " if kosul else "  ✗ ") + ad + (f" — {ek}" if ek and not kosul else ""))

    hs = parse(FIXTURE)
    # 3 Kotlin (715 iki kez basılıyor ama TEK hata) + 1 Kotlin + 1 Java = 4
    chk("4 gerçek hata bulundu", len(hs) == 4, f"{len(hs)}")

    # ÖLÇÜLEN GEREKÇE: gerçek CI günlüğünde aynı satır 715 kolon 1/4/5/19 için
    # dört satır basılıyor ama tek hata var. Kolonları ayrı saymak, "4 kat
    # hata" diye raporlamak olurdu; kullanıcı sayıya bakıp gereksiz panik yapar.
    chk("aynı satırın kolonları TEK hata sayıldı",
        len([h for h in hs if "TeamEditorScreen" in h["dosya"]]) == 1,
        str(len([h for h in hs if 'TeamEditorScreen' in h['dosya']])))

    chk("ui/team → ekip-arayuz", alan_of("/a/ui/team/TeamEditorScreen.kt") == "ekip-arayuz")
    chk("agent/team → ekip-motoru (ui/team'dan önce)", alan_of("/a/agent/team/CouncilLoop.kt") == "ekip-motoru")
    chk("bilinmeyen yol → diger", alan_of("/a/baska/yer/X.kt") == "diger")

    r = rapor(hs, with_git=False)
    chk("rapor alan adını yazıyor", "▶ ekip-arayuz" in r)
    chk("rapor Kafka/Java hatasını da alıyor", "kabuk" in r)
    chk("rapor 'kanıt değil' uyarısını taşıyor", "kanıt değil" in r)

    chk("boş günlük ✓ döner", rapor([], False).startswith("✓"))

    print("\nSONUÇ: " + ("YEŞİL" if ok else "KIRMIZI"))
    return 0 if ok else 1


def main() -> int:
    p = argparse.ArgumentParser(description="Derleme hatasını alana bağla")
    p.add_argument("--log", help="CI günlük dosyası (yoksa stdin)")
    p.add_argument("--json", action="store_true")
    p.add_argument("--no-git", action="store_true", help="git ipucunu atla")
    p.add_argument("--kendini-sina", action="store_true")
    a = p.parse_args()

    if a.kendini_sina:
        return kendini_sina()

    text = Path(a.log).read_text(errors="replace") if a.log else sys.stdin.read()
    hs = parse(text)
    if a.json:
        print(json.dumps({"toplam": len(hs), "hatalar": hs}, ensure_ascii=False, indent=1))
    else:
        print(rapor(hs, with_git=not a.no_git))
    return 0 if not hs else 2


if __name__ == "__main__":
    raise SystemExit(main())
