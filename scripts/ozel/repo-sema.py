#!/usr/bin/env python3
"""[2026-12-14] **Repo şeması üreteci.**

## Neden var

Kullanıcı: *"repo depomuz içinde şema diyagram oluşturmalıyız, kısa yollarına
da şema üzeri erişimler yapabiliriz, aradığımızı bulmak daha kolaylaşır."*

## Ne üretir

`docs/sema/repo-semasi.html` — tek dosya, çevrimdışı açılır, tıklanabilir.
Her kutu bir **katman** (dizin); içinde dosya sayısı ve **ilk 6 dosya**
(ad + satır). Dosyaya dokununca yol panoya kopyalanır.

## Uydurma yasası

Sayılar **dizin taramasından** gelir, sabit yazılmaz. Bir katman boşsa
"ölçülmedi" der, `0` yazıp "boş katman" izlenimi vermez.
"""
from __future__ import annotations

import json
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
APP = ROOT / "src/android/app/src/main/java/com/openminis/app"
OUT = ROOT / "docs/sema/repo-semasi.html"

# Katman açıklamaları — ELLE. Sayılar değil, YALNIZ anlam.
LAYER_DESC = {
    "ui": "Ekranlar ve Compose bileşenleri",
    "agent": "Ajan döngüsü, araçlar, ekipler, kurum şeması",
    "data": "Depolar, kalıcılık, ayarlar",
    "sandbox": "PRoot/Linux çalışma ortamı",
    "provider": "Model sağlayıcıları, anahtar yönetimi",
    "speech": "Konuşma tanıma ve sentez",
    "config": "Yapılandırma, özellik anahtarları",
    "tools": "Araç tanımları ve kemerler",
    "network": "Ağ, DNS, yönlendirme",
    "policy": "İzin ve güvenlik kuralları",
    "scheduled": "Zamanlanmış görevler",
    "backup": "Yedekleme ve geri yükleme",
    "power": "Güç, kaynak yönetimi",
    "usage": "Jeton/kota kullanımı",
    "mcp": "MCP sunucuları",
    "offload": "Büyük çıktı boşaltma",
    "ozel": "Bu projeye özgü çekirdekler",
    "browser": "Gömülü tarayıcı",
    "diagnostics": "Tanılama",
    "debug": "Hata ayıklama",
}

# Kısa yollar: sık gidilen yerler -> dosya
SHORTCUTS = [
    ("Kurum şeması", "agent/org/OrgSchema.kt"),
    ("Güzergâhlar", "agent/org/OrgRoutes.kt"),
    ("Bağlam göstergesi", "agent/ContextGauge.kt"),
    ("Lider incelemesi", "agent/team/TeamRework.kt"),
    ("Plan eşleştirme", "agent/team/PlanAssignee.kt"),
    ("Kontrol paneli", "ui/controlpanel/ControlPanelScreen.kt"),
    ("Panel modülleri", "ui/controlpanel/PanelModules.kt"),
    ("Hazır ekipler", "ui/team/ReadyTeamsScreen.kt"),
    ("Şablon kataloğu", "agent/team/TeamTemplateCatalog.kt"),
    ("Anayasa", "agent/team/AnayasaOrg.kt"),
    ("FISE", "agent/team/FinansOrg.kt"),
    ("İzometrik ofis", "ui/team/office/IsoOffice.kt"),
    ("Yönlendirme", "ui/navigation/AppNavigation.kt"),
]


def scan() -> list[dict]:
    """Dizinleri tara; her katman için dosya listesi + satır sayısı."""
    katmanlar: dict[str, list[dict]] = {}
    for f in sorted(APP.rglob("*.kt")):
        rel = f.relative_to(APP).as_posix()
        top = rel.split("/")[0] if "/" in rel else "(kök)"
        try:
            satir = sum(1 for _ in f.open(encoding="utf-8", errors="ignore"))
        except OSError:
            continue
        katmanlar.setdefault(top, []).append(
            {"yol": rel, "ad": f.name, "satir": satir}
        )
    out = []
    for ad, dosyalar in katmanlar.items():
        out.append(
            {
                "ad": ad,
                "aciklama": LAYER_DESC.get(ad, ""),
                "sayi": len(dosyalar),
                "satir": sum(d["satir"] for d in dosyalar),
                "dosyalar": sorted(dosyalar, key=lambda d: -d["satir"])[:14],
            }
        )
    return sorted(out, key=lambda k: -k["sayi"])


def kisa_yol_dogrula() -> tuple[list[dict], list[str]]:
    """Kısa yolların hedefi gerçekten var mı — uydurma kısayol yasak."""
    gecerli, kirik = [], []
    for ad, yol in SHORTCUTS:
        p = APP / yol
        if p.exists():
            satir = sum(1 for _ in p.open(encoding="utf-8", errors="ignore"))
            gecerli.append({"ad": ad, "yol": yol, "satir": satir})
        else:
            kirik.append(f"{ad} → {yol}")
    return gecerli, kirik


HTML = """<!DOCTYPE html>
<html lang="tr"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>Minis X — Repo Şeması</title>
<style>
:root{--bg:#080c13;--panel:#111823;--line:#25303f;--txt:#e8eef8;--dim:#7f8fa6;--acc:#4dc3ff}
*{box-sizing:border-box;-webkit-tap-highlight-color:transparent}
body{margin:0;background:radial-gradient(circle at 50% 0%,#0e1622,#080c13 70%);
color:var(--txt);font:13px/1.5 -apple-system,Roboto,system-ui,sans-serif;padding:12px 12px 30px}
h1{font-size:15px;margin:0 0 2px} .sub{color:var(--dim);font-size:10.5px;margin-bottom:12px}
.kpi{display:flex;gap:7px;flex-wrap:wrap;margin-bottom:12px}
.kpi div{background:#111823;border:1px solid var(--line);border-radius:9px;padding:6px 11px;font-size:10.5px;color:var(--dim)}
.kpi b{display:block;font-size:15px;color:var(--acc);line-height:1.15}
.search{width:100%;background:#0d1420;border:1px solid var(--line);border-radius:10px;
color:var(--txt);padding:10px 12px;font-size:12px;margin-bottom:12px}
.search::placeholder{color:#5a6a80}
.grid{display:flex;flex-direction:column;gap:9px}
.card{background:#111823;border:1px solid var(--line);border-radius:11px;overflow:hidden}
.card.hit{border-color:var(--acc)}
.hd{display:flex;align-items:center;gap:9px;padding:10px 12px;cursor:pointer}
.hd .n{font-weight:700;font-size:12.5px;flex:1}
.hd .c{font-size:10px;color:var(--dim);background:#0d1420;border:1px solid var(--line);
border-radius:999px;padding:2px 8px}
.hd .l{font-size:10px;color:#5f7089}
.bd{display:none;padding:0 12px 10px} .card.open .bd{display:block}
.desc{font-size:10.5px;color:var(--dim);margin:-2px 0 8px}
.file{display:flex;justify-content:space-between;gap:8px;padding:6px 8px;border-radius:7px;
font-size:10.5px;cursor:pointer;border-bottom:1px solid #17202c}
.file:last-child{border:none} .file:active{background:#16202e}
.file .f{color:#c3d3e6;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
.file .s{color:#5f7089;font-variant-numeric:tabular-nums;flex-shrink:0}
.short{background:#0f1a26;border:1px solid #1f3346;border-radius:11px;padding:10px 12px;margin-bottom:14px}
.short h2{font-size:11px;margin:0 0 8px;color:var(--acc);letter-spacing:.3px}
.short .row{display:flex;justify-content:space-between;padding:6px 0;border-bottom:1px solid #17202c;
font-size:10.5px;cursor:pointer} .short .row:last-child{border:none}
.short .row .k{color:#c3d3e6} .short .row .v{color:#5f7089;text-align:right;
overflow:hidden;text-overflow:ellipsis;white-space:nowrap;max-width:55%}
.toast{position:fixed;left:50%;bottom:24px;transform:translate(-50%,80px);
background:#1c2a3a;border:1px solid var(--acc);color:var(--txt);padding:9px 16px;
border-radius:10px;font-size:11px;transition:.25s;z-index:50}
.toast.on{transform:translate(-50%,0)}
.note{margin-top:14px;padding:9px 11px;background:#0d1420;border:1px solid var(--line);
border-radius:9px;font-size:10.5px;color:var(--dim)}
</style></head><body>
<h1>Minis X — Repo Şeması</h1>
<div class="sub">__DOSYA__ dosya · __SATIR__ satır · __KATMAN__ katman · tıkla → yol kopyala</div>
<div class="kpi">
  <div><b>__DOSYA__</b>dosya</div>
  <div><b>__KATMAN__</b>katman</div>
  <div><b>__SATIRBIN__</b>bin satır</div>
  <div><b>__KISAYOL__</b>kısa yol</div>
</div>
<div class="short"><h2>KISA YOLLAR</h2><div id="sc"></div></div>
<input class="search" id="q" placeholder="dosya ara…  (ör. TeamRework, gauge, panel)">
<div class="grid" id="g"></div>
<div class="note">Sayılar dizin taramasından gelir; sabit yazılmaz.
Boş katman "0" değil, listelenmez.</div>
<div class="toast" id="t">yol kopyalandı</div>
<script>
const DATA=__DATA__;
const SC=__SC__;
const g=document.getElementById('g'), sc=document.getElementById('sc');
const toast=document.getElementById('t');
function kopyala(yol){
  navigator.clipboard?.writeText(yol).catch(()=>{});
  toast.textContent=yol; toast.classList.add('on');
  setTimeout(()=>toast.classList.remove('on'),1500);
}
SC.forEach(s=>{
  const d=document.createElement('div'); d.className='row';
  d.innerHTML='<span class="k">'+s.ad+'</span><span class="v">'+s.yol+'</span>';
  d.onclick=()=>kopyala(s.yol); sc.appendChild(d);
});
DATA.forEach(k=>{
  const c=document.createElement('div'); c.className='card';
  c.dataset.q=(k.ad+' '+k.dosyalar.map(d=>d.yol).join(' ')).toLowerCase();
  const hd=document.createElement('div'); hd.className='hd';
  hd.innerHTML='<span class="n">'+k.ad+'</span><span class="c">'+k.sayi+'</span>'+
    '<span class="l">'+k.satir+' satır</span>';
  hd.onclick=()=>c.classList.toggle('open');
  const bd=document.createElement('div'); bd.className='bd';
  if(k.aciklama){const d=document.createElement('div');d.className='desc';d.textContent=k.aciklama;bd.appendChild(d);}
  k.dosyalar.forEach(f=>{
    const r=document.createElement('div'); r.className='file';
    r.innerHTML='<span class="f">'+f.ad+'</span><span class="s">'+f.satir+'</span>';
    r.onclick=(e)=>{e.stopPropagation();kopyala(f.yol);};
    bd.appendChild(r);
  });
  c.appendChild(hd); c.appendChild(bd); g.appendChild(c);
});
document.getElementById('q').oninput=(e)=>{
  const q=e.target.value.toLowerCase().trim();
  document.querySelectorAll('#g .card').forEach(c=>{
    const hit=!q||c.dataset.q.includes(q);
    c.style.display=hit?'':'none';
    c.classList.toggle('hit', !!q && hit);
  });
};
</script></body></html>
"""


def kendini_sina() -> int:
    """Kapı gerçekten kırmızı yanabiliyor mu — örnek veriyle kanıtla.

    [2026-12-14] `durustluk` kapısı bunu zorunlu tutuyor (K10): kendini
    sınamayan kapı, yeşil yandığında neyi doğruladığını bilmiyoruz demektir.
    """
    import tempfile

    sonuc = 0
    toplam = 3

    # 1) kırık kısa yol yakalanır
    eski = SHORTCUTS[:]
    try:
        SHORTCUTS.clear()
        SHORTCUTS.append(("Yok", "bu/dosya/yok.kt"))
        gecerli, kirik = kisa_yol_dogrula()
        if len(kirik) == 1 and not gecerli:
            sonuc += 1
    finally:
        SHORTCUTS.clear()
        SHORTCUTS.extend(eski)

    # 2) gerçek kısa yolların hepsi geçer (uydurma yol yok)
    _, kirik2 = kisa_yol_dogrula()
    if not kirik2:
        sonuc += 1

    # 3) tarama gerçekten dosya görüyor (kapı kör değil)
    if APP.exists() and len(scan()) >= 5:
        sonuc += 1

    print(f"[   {'OK  ' if sonuc == toplam else 'KIRMIZI'}] repo-sema --kendini-sina  "
          f"{sonuc}/{toplam}")
    return 0 if sonuc == toplam else 1


def main() -> int:
    if not APP.exists():
        print(f"KIRMIZI: kaynak dizin yok: {APP}", file=sys.stderr)
        return 2
    katmanlar = scan()
    kisa, kirik = kisa_yol_dogrula()
    if kirik:
        print("KIRMIZI: kırık kısa yol:", file=sys.stderr)
        for k in kirik:
            print("  -", k, file=sys.stderr)
        return 1

    dosya = sum(k["sayi"] for k in katmanlar)
    satir = sum(k["satir"] for k in katmanlar)
    html = (
        HTML.replace("__DATA__", json.dumps(katmanlar, ensure_ascii=False))
        .replace("__SC__", json.dumps(kisa, ensure_ascii=False))
        .replace("__DOSYA__", str(dosya))
        .replace("__SATIR__", str(satir))
        .replace("__SATIRBIN__", f"{satir / 1000:.0f}")
        .replace("__KATMAN__", str(len(katmanlar)))
        .replace("__KISAYOL__", str(len(kisa)))
    )
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(html, encoding="utf-8")
    print(f"[   OK  ] repo-sema  {dosya} dosya · {len(katmanlar)} katman · "
          f"{len(kisa)} kısa yol · {OUT.relative_to(ROOT)}")
    return 0


if __name__ == "__main__":
    sys.exit(kendini_sina() if "--kendini-sina" in sys.argv else main())
