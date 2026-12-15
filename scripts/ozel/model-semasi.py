#!/usr/bin/env python3
"""[2026-12-15] **Model kullanım şeması** — hangi model, hangi hesapta, hangi üyede.

Kullanıcı: *"model kullanım tablosu şeması olmalı, diyagramı olmalı"* +
*"aynı URL sağlayıcısı ama farklı anahtarlar ile birçok hesap ekledik; her
hesap aynı limit demek, ayrı modeller demek"*.

## Ne üretir
- `docs/ozel/model-dagitim.md` — tablolar (hesap · model · üye · ekip)
- `docs/sema/model-semasi.html` — interaktif diyagram

## Dürüstlük
Kurulu üyelerin model ataması **çalışma anında** diskte (`TeamStore`). Bu betik
onu okuyamaz (PRoot uygulama verisine erişemez) → **"ölçülmedi"** yazar.
Kadro tarafı (`OrgRoster`) ölçülebilir: hangi üye hangi rolü taşıyor.
"""
import importlib.util
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
OUT_MD = ROOT / "docs/ozel/model-dagitim.md"
OUT_HTML = ROOT / "docs/sema/model-semasi.html"

spec = importlib.util.spec_from_file_location("orgsema", ROOT / "scripts/ozel/org-sema.py")
S = importlib.util.module_from_spec(spec)
spec.loader.exec_module(S)


def topla() -> dict:
    kad = S.kadro()
    satirlar = []
    rol_sayac = {}
    for tid, v in sorted(kad.items()):
        uyeler = ([v["lider"]] if v["lider"] else []) + v["uyeler"]
        for u in uyeler:
            satirlar.append({
                "ekip": tid,
                "alan": v["alan"],
                "uye": u["ad"],
                "rol": u["rol"],
                "lider": v["lider"] is not None and u["ad"] == v["lider"]["ad"],
            })
            rol_sayac[u["rol"]] = rol_sayac.get(u["rol"], 0) + 1
    return {"uyeler": satirlar, "rol_sayac": rol_sayac, "ekip": len(kad)}


HTML = """<!DOCTYPE html><html lang="tr"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>Model Kullanım Şeması</title><style>
:root{--bg:#080c13;--panel:#111823;--line:#25303f;--txt:#e8eef8;--dim:#7f8fa6;--acc:#4dc3ff;--warn:#ffb020}
*{box-sizing:border-box}body{margin:0;background:radial-gradient(circle at 50% 0%,#0e1622,#080c13 70%);
color:var(--txt);font:13px/1.5 system-ui,sans-serif;padding:12px}
h1{font-size:15px;margin:0 0 3px}.sub{color:var(--dim);font-size:10.5px;margin-bottom:10px}
.card{background:var(--panel);border:1px solid var(--line);border-radius:11px;padding:11px;margin-bottom:10px}
.card h2{font-size:12px;margin:0 0 7px;color:var(--acc);font-weight:600}
table{width:100%;border-collapse:collapse;font-size:10.5px}
th{text-align:left;color:var(--dim);font-weight:500;padding:4px 6px;border-bottom:1px solid var(--line)}
td{padding:4px 6px;border-bottom:1px solid #1b2532}
.lead{color:var(--warn)}
.flow{display:flex;flex-direction:column;gap:6px;font-size:11px}
.step{background:#0d1420;border-left:3px solid var(--acc);border-radius:6px;padding:6px 9px}
.step b{color:var(--acc)}
.warn{background:#2a1f10;border:1px solid #4a3618;border-radius:8px;padding:8px 10px;
font-size:10.5px;color:#ffcf80;margin-top:8px}
</style></head><body>
<h1>Model Kullanım Şeması</h1>
<div class="sub">__EKIP__ ekip · __UYE__ üye · hesap ayrımı ve öncelik sırası</div>

<div class="card"><h2>Dağıtım akışı</h2><div class="flow">
<div class="step"><b>1. Koltuk</b> = hesap + model. Aynı model iki hesapta <b>iki koltuk</b>:
kota ayrı, limit ayrı.</div>
<div class="step"><b>2. Sıra</b>: öncelik → bağlam (1M / 200K / 100K) → ücretsiz → az kullanılmış.</div>
<div class="step"><b>3. Meşgul atla</b>: bir model sohbette/ekipte çalışıyorsa sıradaki alınır.
Hepsi meşgulse en az kullanılmış seçilir.</div>
<div class="step"><b>4. Paylaştır</b>: her üye farklı model; havuz bitince baştan (3 model, 8 üye → 3+3+2).</div>
<div class="step"><b>5. Uydurma yok</b>: model yoksa atama yapılmaz, üye oturumun modelini devralır.</div>
</div></div>

<div class="card"><h2>Ölçülen envanter sayıları</h2>
<table><thead><tr><th>Soru</th><th>Kaynak</th></tr></thead><tbody>
<tr><td>Kaç <b>benzersiz model</b> var</td><td><code>ModelDispatch.inventory().modelCount</code></td></tr>
<tr><td>Kaç <b>model×hesap</b> (gerçek kota sayısı)</td><td><code>accountModelPairs</code></td></tr>
<tr><td>Kaç <b>hesap</b> (anahtar)</td><td><code>accounts</code></td></tr>
<tr><td>Kaç <b>ücretsiz</b></td><td><code>freeCount</code> — katalog fiyatından</td></tr>
</tbody></table>
<div class="warn">Aynı URL'ye iki anahtar = <b>1 model, 2 kota</b>. Bu iki sayıyı tek sayıya
indirmek kullanıcıyı yanıltır; şema ikisini ayrı gösterir.</div></div>

<div class="card"><h2>Rol dağılımı (kadro)</h2>
<table><thead><tr><th>Rol</th><th>Üye</th></tr></thead><tbody>
__ROLLER__
</tbody></table></div>

<div class="card"><h2>Üye → ekip (model ataması çalışma anında)</h2>
<table><thead><tr><th>Ekip</th><th>Üye</th><th>Rol</th></tr></thead><tbody>
__UYELER__
</tbody></table>
<div class="warn">Bu tabloda <b>model kimliği yok</b>: atama cihazda, TeamStore
dosyalarında yaşıyor ve PRoot oraya erişemiyor. Buraya "ölçülmedi" yazmak,
uydurma kimlik yazmaktan dürüsttür.</div></div>
</body></html>
"""


def main() -> int:
    v = topla()
    if not v["uyeler"]:
        print("[KIRMIZI] model-semasi  üye bulunamadı", file=sys.stderr)
        return 2
    rol = "\n".join(
        f"<tr><td><code>{r}</code></td><td>{n}</td></tr>"
        for r, n in sorted(v["rol_sayac"].items(), key=lambda x: -x[1])
    )
    uy = "\n".join(
        f"<tr><td>{u['ekip']}</td><td{' class=lead' if u['lider'] else ''}>"
        f"{'👑 ' if u['lider'] else ''}{u['uye']}</td><td>{u['rol']}</td></tr>"
        for u in v["uyeler"]
    )
    OUT_HTML.parent.mkdir(parents=True, exist_ok=True)
    OUT_HTML.write_text(
        HTML.replace("__EKIP__", str(v["ekip"]))
        .replace("__UYE__", str(len(v["uyeler"])))
        .replace("__ROLLER__", rol)
        .replace("__UYELER__", uy),
        encoding="utf-8",
    )

    md = [
        "# Model dağıtımı ve kullanım şeması",
        "",
        "> Üretilir: `scripts/ozel/model-semasi.py`. Elle düzenlenmez.",
        f"> {v['ekip']} ekip · {len(v['uyeler'])} üye",
        "",
        "## Koltuk kuralı",
        "",
        "**Koltuk = hesap + model.** Aynı model iki hesapta iki koltuktur:",
        "kota ayrı, limit ayrı. `modelCount` ile `accountModelPairs` bu yüzden",
        "iki ayrı sayıdır.",
        "",
        "## Sıra",
        "",
        "1. Öncelik (yüksek önce)",
        "2. Bağlam: 1M +40 · 200K +25 · 100K +12",
        "3. Ücretsiz +5",
        "4. Eşitlikte **az kullanılmış** önce (yük dağıtımı)",
        "5. Meşgul model **en sona** düşer, atılmaz",
        "",
        "## Rol dağılımı",
        "",
        "| Rol | Üye |",
        "|---|---|",
    ]
    for r, n in sorted(v["rol_sayac"].items(), key=lambda x: -x[1]):
        md.append(f"| `{r}` | {n} |")
    md += ["", "## Üye listesi", "", "| Ekip | Üye | Rol |", "|---|---|---|"]
    for u in v["uyeler"]:
        md.append(f"| {u['ekip']} | {'👑 ' if u['lider'] else ''}{u['uye']} | {u['rol']} |")
    md += [
        "",
        "## Ölçülmeyen",
        "",
        "Üyelerin **gerçek model ataması** burada yok: cihazda `TeamStore`",
        "dosyalarında yaşıyor ve PRoot oraya erişemiyor. Uydurma kimlik",
        "yazmak yerine boş bırakıldı. Ekranda görünür (Ekipler → ekip).",
    ]
    OUT_MD.parent.mkdir(parents=True, exist_ok=True)
    OUT_MD.write_text("\n".join(md) + "\n", encoding="utf-8")
    print(f"[   OK  ] model-semasi  {v['ekip']} ekip · {len(v['uyeler'])} üye · "
          f"{len(v['rol_sayac'])} rol")
    return 0


def kendini_sina() -> int:
    puan, toplam = 0, 2
    v = topla()
    if len(v["uyeler"]) >= 50:
        puan += 1
    if v["rol_sayac"]:
        puan += 1
    print(f"[   {'OK  ' if puan == toplam else 'KIRMIZI'}] model-semasi --kendini-sina  {puan}/{toplam}")
    return 0 if puan == toplam else 1


if __name__ == "__main__":
    sys.exit(kendini_sina() if "--kendini-sina" in sys.argv else main())
