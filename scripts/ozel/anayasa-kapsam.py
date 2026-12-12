#!/usr/bin/env python3
"""anayasa-kapsam.py — anayasa kadrosu gerçekten çalıştırılabilir mi?

## Neden var (2026-12-12)

Kullanıcının 180 üyeli "şirket anayasası" belgesi koda karşı ölçüldüğünde altı
mantık hatası çıktı (ayrıntı: `docs/ozel/uygulama-anayasasi.md`). Bu kapı o
altı sınıfın **hiçbirinin geri gelmemesini** sağlıyor: `AnayasaOrg` kataloğunu
`TeamRoles` ve `MemberToolBelt` kaynaklarıyla karşılaştırır.

## Denetlenen yedi kural

1. **Rol gerçek olmalı** — `TeamRoles.byKey` çözemezse kemer çözülemez ve üye
   tam kemer alır ("yalnızca kendi araçları" kuralı boşa düşer).
2. **Araç gerçek olmalı** — `MEMBER_ALLOWED` dışındaki ad `resolve()` içinde
   sessizce atılır; belgede 5 üye sıfır araca düşmüştü.
3. **Her postun en az bir `YAPMA:` maddesi** olmalı — belgenin en değerli alanı.
4. **Grup ≤ `HARD_MAX_PARALLEL`** — 36 dalgalık kadro koşu bütçesine sığmaz.
5. **Adlar eşsiz** — karne ve rapor satırları ada bağlı.
6. **Belge üreten post yazabilmeli** — 65 üye "rapor" üretiyordu, `file_write`'ı
   yoktu: kaydın yaşayacağı yer tanımsızdı.
7. **Kural sayısı ≤ `MAX_RULES`** — istem şişmesin.

## Kapsam bekçisi
`ASGARI_POST`'un altında post görülürse kapı KÖR sayılır (exit 2).

Çıkış: 0 temiz · 1 ihlal · 2 kör
"""
import os
import re
import sys

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
TEAM = "src/android/app/src/main/java/com/openminis/app/agent/team"
ANAYASA = os.path.join(ROOT, TEAM, "AnayasaOrg.kt")
ROLLER = os.path.join(ROOT, TEAM, "TeamRoles.kt")
KEMER = os.path.join(ROOT, TEAM, "MemberToolBelt.kt")
SPEC = os.path.join(ROOT, TEAM, "MemberSpec.kt")

ASGARI_POST = 20
BEKLENEN_POST = 24


def oku(y):
    with open(y, encoding="utf-8") as f:
        return f.read()


def postlar(metin):
    """(ad, rol, alan, grup, [araçlar], [olumlu kural], [yasak]) — `Post(` blokları."""
    sonuc = []
    for m in re.finditer(
            # Alan ve grup adında rakam olabilir ("grup1", "faz2"); ilk hâlde
            # `[a-z-]+` idi ve kendini-sına 3/6 düştü — ayrıştırıcı gerçek dosyada
            # çalışıp sınavda çalışmıyordu, yani sınav yanlış yeri ölçüyordu.
            r'Post\(\s*\n\s*"([^"]+)",\s*"([a-z_]+)",\s*"([a-z0-9-]+)",\s*\n'
            r'\s*listOf\(([^)]*)\),\s*\n\s*listOf\((.*?)\),\s*\n\s*"([a-z0-9-]+)"',
            metin, re.S):
        ad, rol, alan, araclar, kurallar, grup = m.groups()
        ara = re.findall(r'"([a-z_]+)"', araclar)
        yasak = re.findall(r'yapma\("([^"]+)"\)', kurallar)
        duz = re.findall(r'^\s*"([^"]+)",\s*$', kurallar, re.M)
        sonuc.append((ad, rol, alan, grup, ara, duz, yasak))
    return sonuc


def katalog_rolleri(metin):
    return set(re.findall(r'Role\(\s*"([a-z_]+)"', metin))


def izinli_araclar(metin):
    i = metin.find("MEMBER_ALLOWED")
    j = metin.find("MEMBER_DENIED", i)
    blok = metin[i:j if j > 0 else len(metin)]
    return set(re.findall(r'"([a-z_]+)"', blok))


def sabit(metin, ad, varsayilan=None):
    m = re.search(r"const val %s\s*=\s*(\d+)" % ad, metin)
    return int(m.group(1)) if m else varsayilan


def denetle():
    for y in (ANAYASA, ROLLER, KEMER, SPEC):
        if not os.path.exists(y):
            print("anayasa-kapsam: dosya yok: %s (KÖR)" % os.path.relpath(y, ROOT), file=sys.stderr)
            return 2

    kayitlar = postlar(oku(ANAYASA))
    if len(kayitlar) < ASGARI_POST:
        print("anayasa-kapsam: KÖR — %d post bulundu (asgari %d). Ayrıştırma bozulmuş olabilir."
              % (len(kayitlar), ASGARI_POST), file=sys.stderr)
        return 2

    roller = katalog_rolleri(oku(ROLLER))
    izinli = izinli_araclar(oku(KEMER))
    max_rules = sabit(oku(SPEC), "MAX_RULES", 6)
    tavan = sabit(oku(ROLLER), "HARD_MAX_PARALLEL", 5)
    if not roller or not izinli:
        print("anayasa-kapsam: KÖR — rol (%d) veya kemer (%d) okunamadı."
              % (len(roller), len(izinli)), file=sys.stderr)
        return 2

    hata = []
    for ad, rol, alan, grup, ara, duz, yasak in kayitlar:
        if rol not in roller:
            hata.append("%s: rol '%s' TeamRoles kataloğunda yok" % (ad, rol))
        for a in ara:
            if a not in izinli:
                hata.append("%s: araç '%s' MEMBER_ALLOWED dışında (sessizce düşer)" % (ad, a))
        if not yasak:
            hata.append("%s: 'YAPMA:' maddesi yok (negatif kural zorunlu)" % ad)
        if not duz:
            hata.append("%s: olumlu kural yok (yalnız yasakla üye çalışmaz)" % ad)
        if len(duz) + len(yasak) > max_rules:
            hata.append("%s: %d kural > MAX_RULES %d" % (ad, len(duz) + len(yasak), max_rules))
        if alan == "belge" and not any(a in ("file_write", "file_edit") for a in ara):
            hata.append("%s: belge alanında ama yazma aracı yok (çıktı nereye?)" % ad)

    adlar = [k[0] for k in kayitlar]
    for a in sorted({a for a in adlar if adlar.count(a) > 1}):
        hata.append("ad tekrarı: %s" % a)

    gruplar = {}
    for ad, _, _, grup, *_ in kayitlar:
        gruplar.setdefault(grup, []).append(ad)
    for g, uyeler in sorted(gruplar.items()):
        if len(uyeler) > tavan:
            hata.append("grup '%s': %d üye > HARD_MAX_PARALLEL %d" % (g, len(uyeler), tavan))

    print("anayasa-kapsam: %d post · %d alan · %d grup · %d ayrı rol · %d izinli araç"
          % (len(kayitlar), len({k[2] for k in kayitlar}), len(gruplar),
             len({k[1] for k in kayitlar}), len(izinli)))
    print("               gruplar: " + ", ".join(
        "%s(%d)" % (g, len(u)) for g, u in sorted(gruplar.items())))

    if len(kayitlar) != BEKLENEN_POST:
        print("UYARI beklenen post %d, bulunan %d — belge güncellenmeli"
              % (BEKLENEN_POST, len(kayitlar)))

    if hata:
        print("KIRMIZI — %d ihlal:" % len(hata))
        for h in hata:
            print("  - " + h)
        return 1
    print("anayasa-kapsam: temiz")
    return 0


def kendini_sina():
    gecen = toplam = 0
    ornek = '''
        Post(
            "Deneme", "engineer", "yazilim",
            listOf("file_read", "file_write"),
            listOf(
                "Kural bir.",
                yapma("yasak bir"),
            ),
            "grup1", EvidenceRule.None, ReplyFormat.Lines,
        ),
'''
    p = postlar(ornek)
    toplam += 1
    gecen += int(len(p) == 1 and p[0][0] == "Deneme" and p[0][1] == "engineer")
    toplam += 1
    gecen += int(bool(p) and p[0][4] == ["file_read", "file_write"])
    toplam += 1
    gecen += int(bool(p) and p[0][5] == ["Kural bir."] and p[0][6] == ["yasak bir"])
    toplam += 1
    gecen += int(katalog_rolleri('Role("engineer", "Mühendis", "yazar")') == {"engineer"})
    toplam += 1
    gecen += int(izinli_araclar(
        'val MEMBER_ALLOWED: Set<String> = setOf(\n "file_read",\n "verify",\n)\n'
        'val MEMBER_DENIED: Set<String> = setOf("team_run")') == {"file_read", "verify"})
    toplam += 1
    gecen += int(sabit("const val MAX_RULES = 6", "MAX_RULES") == 6)
    print("kendini-sina: %d/%d geçti" % (gecen, toplam))
    return 0 if gecen == toplam else 1


def main(argv):
    if "--kendini-sina" in argv:
        return kendini_sina()
    return denetle()


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
