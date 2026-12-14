#!/usr/bin/env python3
"""[2026-12-15] **Kadro detay raporu** — her ekip, her üye, her araç, her ilişki.

Kullanıcı: *"her üye için ayrı ayrı, hangi üyenin görevleri nelerdir, araçlar
gereçler, aralarındaki ilişkiler"*.

Kaynak: `OrgRoster.kt` (+ `org-sema.py` ayrıştırıcısı). **Elle yazılmaz.**
Bir alan ayrıştırılamazsa "ölçülmedi" yazar, uydurulmaz.
"""
import importlib.util
import sys
from collections import defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "docs/ozel/kadro-detay.md"

spec = importlib.util.spec_from_file_location(
    "orgsema", ROOT / "scripts/ozel/org-sema.py"
)
S = importlib.util.module_from_spec(spec)
spec.loader.exec_module(S)


def main() -> int:
    kad = S.kadro()
    if len(kad) < 10:
        print(f"[KIRMIZI] kadro-detay  yalnız {len(kad)} ekip — ayrıştırma kör",
              file=sys.stderr)
        return 2

    tum_uye = []
    arac_sayac = defaultdict(int)
    for tid, v in sorted(kad.items()):
        uyeler = ([v["lider"]] if v["lider"] else []) + v["uyeler"]
        for u in uyeler:
            tum_uye.append((tid, u))
            for a in u["arac"]:
                arac_sayac[a] += 1

    alt_sayac = sum(len(u["alt"]) for _, u in tum_uye)
    satir = [
        "# Kadro detayı — her ekip, her üye, her araç",
        "",
        "> Üretilir: `scripts/ozel/kadro-detay.py`. Kaynak: `agent/org/OrgRoster.kt`.",
        f"> **{len(kad)} ekip · {len(tum_uye)} üye · {alt_sayac} alt ajan**",
        "",
        "## Araç kullanımı",
        "",
        "| Araç | Kaç üyede |",
        "|---|---|",
    ]
    for a, n in sorted(arac_sayac.items(), key=lambda x: -x[1]):
        satir.append(f"| `{a}` | {n} |")
    satir.append(f"| **toplam atama** | **{sum(arac_sayac.values())}** |")
    satir += ["", "## Ekipler", "", "| Ekip | Alan | Lider | Üye | Alt ajan |",
              "|---|---|---|---|---|"]
    for tid, v in sorted(kad.items()):
        uyeler = ([v["lider"]] if v["lider"] else []) + v["uyeler"]
        alt = sum(len(u["alt"]) for u in uyeler)
        lid = v["lider"]["ad"] if v["lider"] else "—"
        satir.append(f"| **{tid}** | {v['alan']} | {lid} | {len(uyeler)} | {alt} |")

    satir += ["", "---", "", "## Üye üye", ""]
    for tid, v in sorted(kad.items()):
        uyeler = ([v["lider"]] if v["lider"] else []) + v["uyeler"]
        satir += [f"### {tid} · {v['alan']} ({len(uyeler)} üye)", ""]
        if v["sinerji"]:
            satir += [f"Sinerji: {' · '.join(v['sinerji'])} "
                      "(çağrı planlayıcı üzerinden, doğrudan yetki değil)", ""]
        for i, u in enumerate(uyeler):
            etiket = "👑 lider" if i == 0 and v["lider"] else "üye"
            satir += [f"**{u['ad']}** — {etiket} · rol `{u['rol']}`", ""]
            if u["arac"]:
                satir.append(f"- araç: {', '.join('`' + a + '`' for a in u['arac'])}")
            else:
                satir.append("- araç: ölçülmedi")
            for r in u["kurallar"]:
                satir.append(f"- kural: {r}")
            for a in u.get("alt", []):
                # org-sema alt ajanı (ad, rol) çifti olarak verir.
                ad = a[0] if isinstance(a, (list, tuple)) else a
                rol = a[1] if isinstance(a, (list, tuple)) and len(a) > 1 else "?"
                satir.append(f"- ↳ alt ajan: **{ad}** (`{rol}`)")
            satir.append("")
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text("\n".join(satir) + "\n", encoding="utf-8")
    print(f"[   OK  ] kadro-detay  {len(kad)} ekip · {len(tum_uye)} üye · "
          f"{alt_sayac} alt ajan · {OUT.relative_to(ROOT)}")
    return 0


def kendini_sina() -> int:
    puan, toplam = 0, 2
    kad = S.kadro()
    if len(kad) >= 10:
        puan += 1
    if any(v["lider"] for v in kad.values()):
        puan += 1
    print(f"[   {'OK  ' if puan == toplam else 'KIRMIZI'}] kadro-detay --kendini-sina  {puan}/{toplam}")
    return 0 if puan == toplam else 1


if __name__ == "__main__":
    sys.exit(kendini_sina() if "--kendini-sina" in sys.argv else main())
