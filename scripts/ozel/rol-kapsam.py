#!/usr/bin/env python3
"""rol-kapsam.py — şablon yuvaları gerçek role ve gerçek kemere çıkıyor mu?

## Neden var (2026-12-12)
Kullanıcının Team 2.0 paketi 8 şablon, 54 rol anahtarı getirdi. Bu projede
o anahtarların **49'u yok**. Doğrudan üyeye yazılsa iki sessiz arıza olurdu:

  1. `MemberToolBelt.rolePreset` bilinmeyen rolde `null` döner → çağıran
     genel kemere düşer: "güvenlik denetçisi" tam yetkiyle çalışır.
  2. Arayüz rol etiketini anahtardan üretir → kullanıcı `supply_chain_auditor`
     okur. Şartname bunu yasaklıyor: "sessizce başka role dönüşmez."

Bu sınıf **yerel derlemede görünmez**: `kapi.py kotlin` tip denetimi yapmıyor,
testler yalnız CI'da koşuyor. Burada, üç kaynak dosyayı karşılaştıran ucuz bir
denetim var.

## Neyi denetler
- `TeamTemplateCatalog` içindeki her `MemberSlot(...)` rol anahtarı
  `TeamRoles` kataloğunda **var olmalı** (yoksa ham anahtar görünür).
- Aynı anahtar `MemberToolBelt` kemer tablosunda **tanımlı olmalı**
  (yoksa izin sessizce genişler).
- Ters yön: `TeamRoleAlias` hedefleri de kataloğa çıkmalı.

## Kapsam bekçisi
`ASGARI_YUVA`'dan az yuva görülürse kapı KÖR sayılır (exit 2): ayrıştırma
bozulunca "0 ihlal" sessizce temiz görünürdü.

Çıkış: 0 temiz · 1 ihlal · 2 kör
"""
import os
import re
import sys

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
TEAM = "src/android/app/src/main/java/com/openminis/app/agent/team"
KATALOG = os.path.join(ROOT, TEAM, "TeamTemplateCatalog.kt")
ROLLER = os.path.join(ROOT, TEAM, "TeamRoles.kt")
KEMER = os.path.join(ROOT, TEAM, "MemberToolBelt.kt")
ALIAS = os.path.join(ROOT, TEAM, "TeamRoleAlias.kt")

ASGARI_YUVA = 40


def oku(yol: str) -> str:
    with open(yol, encoding="utf-8") as f:
        return f.read()


def slot_rolleri(metin: str) -> list[str]:
    """`MemberSlot("<id>", "<ad>", "<rol>", ...)` üçüncü alanı."""
    return [m.group(2) for m in re.finditer(
        r'MemberSlot\(\s*"([^"]*)"\s*,\s*"[^"]*"\s*,\s*"([^"]*)"', metin)]


def katalog_rolleri(metin: str) -> set[str]:
    return set(re.findall(r'Role\(\s*"([a-z_]+)"', metin))


def kemer_rolleri(metin: str) -> set[str]:
    # Yalnız ROLE_PRESETS bloğu: başka bir mapOf bloğundaki adları saymamalı.
    i = metin.find("ROLE_PRESETS")
    if i < 0:
        return set()
    j = metin.find("KNOWN_ROLES", i)
    blok = metin[i:j if j > 0 else len(metin)]
    return set(re.findall(r'^\s{8}"([a-z_]+)" to', blok, re.M))


def alias_hedefleri(metin: str) -> set[str]:
    return set(re.findall(r'"[a-z_0-9]+"\s+to\s+"([a-z_0-9]+)"', metin))


def denetle() -> int:
    for yol in (KATALOG, ROLLER, KEMER):
        if not os.path.exists(yol):
            print("rol-kapsam: dosya yok: %s (KÖR)" % os.path.relpath(yol, ROOT), file=sys.stderr)
            return 2

    slotlar = slot_rolleri(oku(KATALOG))
    if len(slotlar) < ASGARI_YUVA:
        print("rol-kapsam: KÖR — %d yuva bulundu (asgari %d). Ayrıştırma bozulmuş olabilir."
              % (len(slotlar), ASGARI_YUVA), file=sys.stderr)
        return 2

    roller = katalog_rolleri(oku(ROLLER))
    kemerler = kemer_rolleri(oku(KEMER))
    if not roller or not kemerler:
        print("rol-kapsam: KÖR — rol kataloğu (%d) veya kemer (%d) okunamadı."
              % (len(roller), len(kemerler)), file=sys.stderr)
        return 2

    kullanilan = sorted(set(slotlar))
    katalog_disi = [r for r in kullanilan if r not in roller]
    kemersiz = [r for r in kullanilan if r not in kemerler]

    alias_disi = []
    if os.path.exists(ALIAS):
        alias_disi = sorted(h for h in alias_hedefleri(oku(ALIAS)) if h not in roller)

    print("rol-kapsam: %d yuva, %d ayrı rol, katalogda %d rol, kemerde %d rol"
          % (len(slotlar), len(kullanilan), len(roller), len(kemerler)))

    hata = 0
    if katalog_disi:
        hata = 1
        print("KIRMIZI rol kataloğunda yok (%d) — TeamRoles'a gerçek rol ekle:" % len(katalog_disi))
        for r in katalog_disi:
            print("  - %s" % r)
    if kemersiz:
        hata = 1
        print("KIRMIZI kemer tanımlı değil (%d) — izin sessizce genel kemere düşer:" % len(kemersiz))
        for r in kemersiz:
            print("  - %s" % r)
    if alias_disi:
        hata = 1
        print("KIRMIZI çeviri hedefi katalogda yok (%d):" % len(alias_disi))
        for r in alias_disi:
            print("  - %s" % r)

    if not hata:
        print("rol-kapsam: temiz")
    return hata


def kendini_sina() -> int:
    """Ayrıştırıcılar gerçek biçimi görüyor mu — 4 senaryo."""
    gecen = 0
    toplam = 0

    toplam += 1
    gecen += slot_rolleri('MemberSlot("a", "Ad", "rol_x", "kod"),') == ["rol_x"]

    toplam += 1
    gecen += katalog_rolleri('Role("researcher", "Araştırmacı", "okur")') == {"researcher"}

    toplam += 1
    ornek = 'private val ROLE_PRESETS = mapOf(\n        "researcher" to setOf("x"),\n    )\n    val KNOWN_ROLES'
    gecen += kemer_rolleri(ornek) == {"researcher"}

    toplam += 1
    gecen += alias_hedefleri('"system_architect" to "engineer",') == {"engineer"}

    print("kendini-sina: %d/%d geçti" % (gecen, toplam))
    return 0 if gecen == toplam else 1


def main(argv: list[str]) -> int:
    if "--kendini-sina" in argv:
        return kendini_sina()
    return denetle()


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
