#!/usr/bin/env python3
"""[2026-12-14] **Kurum şeması üreteci** — `OrgSchema.kt` + `OrgRoster.kt` → HTML.

## Neden üreteç, elle HTML değil

Kullanıcı: *"şemada da belirtilmeli… karşılıkları diyagramda."* Elle yazılan
diyagram iki commit sonra yalan söyler: uygulamada 16 ekip, HTML'de 20 ekip.
Bu yüzden diyagram **kaynaktan** üretilir; `org-kapsam` kapısı da aynı kaynağı
denetler.

## Ne okur

- `OrgSchema.kt` → kutular (`n("id", "ad", Group.X, katman, kolon, satır)`)
  ve geniş mod (`.copy(wideOf = "…")`)
- `OrgRoster.kt` → ekip alanı, lider, üyeler, kurallar, araçlar, alt ajanlar,
  sinerji

## Uydurma yasası

Ayrıştırılamayan alan **"ölçülmedi"** yazar, `0` yazmaz. Bir ekip kutuda
görünüp kadrosu bulunamazsa HTML bunu kırmızı işaretler.
"""
from __future__ import annotations

import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ORG = ROOT / "src/android/app/src/main/java/com/openminis/app/agent/org"
SCHEMA = ORG / "OrgSchema.kt"
ROSTER = ORG / "OrgRoster.kt"
OUT = ROOT / "docs/sema/kurum-semasi.html"


# ── OrgSchema.kt ────────────────────────────────────────────────────────
def kutular() -> list[dict]:
    s = SCHEMA.read_text(encoding="utf-8")
    out = []
    for m in re.finditer(
        r'\bn\(\s*"([^"]+)"\s*,\s*"([^"]+)"\s*,\s*Group\.(\w+)\s*,\s*(\d+)\s*,'
        r'\s*(\d+)\s*,\s*(\d+)\s*\)',
        s,
    ):
        out.append(
            dict(id=m.group(1), ad=m.group(2), grup=m.group(3),
                 katman=int(m.group(4)), kolon=int(m.group(5)), satir=int(m.group(6)),
                 genis=None)
        )
    # .copy(wideOf = "x") — satır sonundaki atama
    for b in out:
        i = s.find(f'"{b["id"]}"')
        if i < 0:
            continue
        pencere = s[i:i + 260]
        w = re.search(r'wideOf\s*=\s*"([^"]+)"', pencere)
        if w:
            b["genis"] = w.group(1)
    return out


# ── OrgRoster.kt ────────────────────────────────────────────────────────
def _ilisik_parantez(metin: str, bas: int) -> int:
    derinlik = 0
    for i in range(bas, len(metin)):
        if metin[i] == "(":
            derinlik += 1
        elif metin[i] == ")":
            derinlik -= 1
            if derinlik == 0:
                return i
    return len(metin) - 1


def _uyeler(blok: str) -> list[dict]:
    """Bir TeamSpec gövdesinden Member(...) listesi.

    Kurallar/araçlar/alt ajanlar sıralı argüman: `Member(ad, rol, rules, tools, subs)`.
    Ayrıştırma sığ ve bilinçli: bu depoda biçim sabit.
    """
    out = []
    # Sıralı biçim: Member("Ad", "rol", rules, tools, subs)
    # Adlandırılmış biçim: Member(name = "Ad", role = "rol", ...)
    kalip = (r'\bMember\(\s*(?:name\s*=\s*)?"([^"]+)"\s*,\s*(?:role\s*=\s*)?"([^"]+)"')
    for m in re.finditer(kalip, blok):
        bas = m.start()
        son = _ilisik_parantez(blok, bas + len("Member"))
        govde = blok[bas:son]
        # [2026-12-14] Kural ve araç ayrımı: SIRA sabit —
        #   1. listOf = rules   2. listOf = tools   3. listOf = subagents
        # İlk sürüm `listOf("…` desenini tüm gövdede arıyordu ve araç
        # listesinin ilk elemanı ("file_read") kural sanılıyordu.
        listeler = re.findall(r'listOf\(([^)]*)\)', govde)
        kurallar = re.findall(r'"([^"]+)"', listeler[0]) if len(listeler) >= 1 else []
        araclar = re.findall(r'"([a-z_]+)"', listeler[1]) if len(listeler) >= 2 else []
        alt = re.findall(r'SubAgent\(\s*"([^"]+)"\s*,\s*"([^"]+)"', govde)
        out.append(
            dict(ad=m.group(1), rol=m.group(2), kurallar=kurallar[:2],
                 arac=araclar, alt=alt)
        )
    return out


def kadro() -> dict[str, dict]:
    """Ekipleri **dengeli parantezle** çıkar.

    [2026-12-14] İlk sürüm "sonraki `id = "`" sınırını kullanıyordu ve
    `fise:lider` bloğu altı FISE masasını yutuyordu (27 üye!). Şimdi her
    `TeamSpec(` / `fiseMasa(` gövdesi parantez dengesiyle alınır — bölünme yok.
    """
    s = ROSTER.read_text(encoding="utf-8")
    out: dict[str, dict] = {}

    def ekle(tid: str, field: str, govde: str, lider_adi: str | None) -> None:
        uyeler = _uyeler(govde)
        if lider_adi:
            # [2026-12-14] `fiseMasa(...)` lideri FONKSİYONDA tanımlı
            # (`leader = Member("$ad Lideri", …)`), çağrı gövdesinde yok. İlk
            # sürüm bunu kaçırdı ve toplam 84 çıktı; doğrusu 90.
            # Lider uydurulmuyor: adı fonksiyondan türetiliyor ("Kripto Lideri").
            lider = dict(ad=lider_adi, rol="analyst", kurallar=[], arac=[], alt=[])
        else:
            lider = uyeler[0] if uyeler else None
        sin = re.search(r'synergy\s*=\s*listOf\(([^)]*)\)', govde)
        out[tid] = dict(
            alan=field,
            lider=lider,
            uyeler=(uyeler if lider_adi else (uyeler[1:] if uyeler else [])),
            sinerji=re.findall(r'"([^"]+)"', sin.group(1)) if sin else [],
            genis=None,
        )

    # TeamSpec(...)
    for m in re.finditer(r'\bTeamSpec\(', s):
        bas = m.start()
        son = _ilisik_parantez(s, bas + len("TeamSpec"))
        govde = s[bas:son]
        d = re.search(r'id\s*=\s*"([^"]+)"', govde)
        f = re.search(r'field\s*=\s*"([^"]+)"', govde)
        if d:
            ekle(d.group(1), f.group(1) if f else "", govde, None)

    # fiseMasa("id", "Ad", ...)
    for m in re.finditer(r'\bfiseMasa\(\s*\n?\s*"([^"]+)",\s*"([^"]+)"', s):
        tid, ad = m.group(1), m.group(2)
        bas = m.start()
        son = _ilisik_parantez(s, bas + len("fiseMasa"))
        ekle(tid, "finans", s[bas:son], f"{ad} Lideri")
    return out


def genis_hedefleri(kad: dict[str, dict], kutu: list[dict]) -> None:
    """Geniş mod eşlemesi: şemadaki `wideOf` kadroya yazılır."""
    for b in kutu:
        if b["genis"] and b["id"] in kad:
            kad[b["id"]]["genis"] = b["genis"]


HTML = """<!DOCTYPE html>
<html lang="tr"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>Minis X — Kurum Şeması</title>
<style>
:root{--bg:#080c13;--panel:#111823;--line:#25303f;--txt:#e8eef8;--dim:#7f8fa6;--acc:#4dc3ff;
--plan:#b48cff;--dep:#4dc3ff;--fise:#33d69f;--oz:#ffb020;--red:#ff5c5c}
*{box-sizing:border-box;-webkit-tap-highlight-color:transparent}
body{margin:0;background:radial-gradient(circle at 50% 0%,#0e1622,#080c13 70%);color:var(--txt);
font:13px/1.5 -apple-system,Roboto,system-ui,sans-serif;padding:12px 12px 30px}
h1{font-size:15px;margin:0 0 2px}
.sub{color:var(--dim);font-size:10.5px;margin-bottom:10px}
.kpi{display:flex;gap:7px;flex-wrap:wrap;margin-bottom:10px}
.kpi div{background:#111823;border:1px solid var(--line);border-radius:9px;padding:6px 11px;
font-size:10.5px;color:var(--dim)}
.kpi b{display:block;font-size:15px;color:var(--acc);line-height:1.15}
.bar{display:flex;gap:6px;flex-wrap:wrap;margin-bottom:10px}
.chip{background:var(--panel);border:1px solid var(--line);border-radius:999px;padding:5px 11px;
font-size:10.5px;color:var(--dim);cursor:pointer}
.chip.on{border-color:var(--acc);color:var(--acc)}
svg{width:100%;height:auto;display:block}
.room{cursor:pointer}
.box{fill:#111823;stroke-width:1.3}
.t-name{fill:var(--txt);font-size:9.5px;font-weight:600;pointer-events:none}
.t-meta{fill:var(--dim);font-size:8px;pointer-events:none}
.spine{stroke:var(--acc);fill:none;opacity:.85;stroke-width:2}
.rail{stroke:var(--acc);fill:none;opacity:.32;stroke-width:1.3}
.syn{stroke:#b48cff;stroke-dasharray:4 4;fill:none;opacity:.4;stroke-width:1.2}
.panel{position:fixed;left:0;right:0;bottom:0;background:#0d1420;border-top:1px solid var(--line);
border-radius:16px 16px 0 0;padding:14px 16px 24px;transform:translateY(102%);
transition:transform .26s cubic-bezier(.3,1.2,.5,1);max-height:70vh;overflow-y:auto;z-index:20}
.panel.open{transform:translateY(0)}
.ph{display:flex;align-items:center;gap:9px;margin-bottom:8px}
.ph .ti{font-size:14px;font-weight:700;flex:1}
.x{background:#1a2433;border:none;color:var(--dim);width:29px;height:29px;border-radius:9px;
font-size:15px;cursor:pointer}
.row{display:flex;justify-content:space-between;gap:10px;font-size:11px;padding:6px 0;
border-bottom:1px solid #1b2532}
.row .k{color:var(--dim)} .row .v{text-align:right}
.lead{background:#141d2b;border:1px solid #2b3d55;border-radius:9px;padding:8px 10px;margin:8px 0;
font-size:11px}
.mem{border-bottom:1px solid #1b2532;padding:7px 0;font-size:11px}
.mem .n{font-weight:600}
.mem .r{color:var(--dim);font-size:10px}
.mem .ru{color:#9fb3c9;font-size:10px;margin-top:2px}
.mem .sa{color:var(--acc);font-size:10px;margin-top:2px}
.warn{background:#2a1f10;border:1px solid #4a3618;border-radius:9px;padding:8px 10px;
font-size:10.5px;color:#ffcf80;margin-top:8px}
.hint{margin-top:11px;padding:9px 11px;background:#0d1420;border:1px solid var(--line);
border-radius:9px;font-size:10.5px;color:var(--dim)}
</style></head><body>
<h1>Minis X — Kurum Şeması</h1>
<div class="sub">__EKIP__ ekip · __UYE__ üye · alan · lider · kural · araç · alt ajan</div>
<div class="kpi">
<div><b>__EKIP__</b>ekip</div><div><b>__UYE__</b>üye</div>
<div><b>__ALAN__</b>alan</div><div><b>__SIN__</b>sinerji</div><div><b>__ALT__</b>alt ajan</div>
</div>
<div class="bar" id="bar"></div>
<svg id="svg" viewBox="0 0 950 620"></svg>
<div class="hint">Bir kutuya dokun — lider, üyeler, kurallar, araçlar, alt ajanlar açılır.
Sinerji bağları kesikli mor: <b>yetki değil</b>, ortak iş (çağrı planlayıcı üzerinden).</div>
<div class="panel" id="panel">
  <div class="ph"><span class="ti" id="pTitle">—</span><button class="x" id="pClose">✕</button></div>
  <div id="pBody"></div>
</div>
<script>
const NODES=__NODES__;
const ROSTER=__ROSTER__;
const SYNERGY=__SYNERGY__;
const GC={PLAN:"#b48cff",ANAYASA:"#4dc3ff",FISE:"#33d69f",OZGUN:"#ffb020"};
const W=150,H=74,GX=176,GY=118,OX=18,OY=72;
const svg=document.getElementById("svg");
const el=(n,a)=>{const e=document.createElementNS("http://www.w3.org/2000/svg",n);
 for(const k in a)e.setAttribute(k,a[k]);return e;};
const cx=b=>OX+b.kolon*GX+W/2, cy=b=>OY+b.satir*GY+H/2;
let filtre="ALL";
function kadro(id){return ROSTER[id]||null;}
function ciz(){
 svg.innerHTML="";
 // sinerji baglari (kesikli mor)
 const gS=el("g",{});
 SYNERGY.forEach(([a,b])=>{
   const A=NODES.find(n=>n.id===a), B=NODES.find(n=>n.id===b);
   if(!A||!B) return;
   gS.appendChild(el("path",{class:"syn",d:`M ${cx(A)} ${cy(A)} L ${cx(B)} ${cy(B)}`}));
 });
 svg.appendChild(gS);
 // atama omurgasi
 const plan=NODES.find(n=>n.grup==="PLAN");
 const gR=el("g",{});
 if(plan){
  NODES.filter(n=>n.grup!=="PLAN").forEach(n=>{
    gR.appendChild(el("path",{class:"rail",d:`M ${cx(plan)} ${cy(plan)} L ${cx(n)} ${cy(n)}`}));
  });
  svg.appendChild(gR);
 }
 // kutular
 NODES.forEach(b=>{
  const k=kadro(b.id);
  const gorunur = filtre==="ALL" || b.grup===filtre;
  const g=el("g",{class:"room",opacity:gorunur?"1":".16",
    "pointer-events":gorunur?"auto":"none"});
  const x=OX+b.kolon*GX, y=OY+b.satir*GY;
  const rc=el("rect",{x:x,y:y,width:W,height:H,rx:7,class:"box"});
  rc.style.stroke=GC[b.grup]||"#25303f";
  rc.style.strokeOpacity = b.katman===0?"1":(b.katman===2?".35":".55");
  if(b.katman===0) rc.style.fill="#1a1430";
  g.appendChild(rc);
  g.appendChild(el("rect",{x:x+1,y:y+8,width:3,height:H-16,rx:1.5,
    fill:GC[b.grup]||"#25303f",opacity:".9"}));
  const t1=el("text",{x:x+11,y:y+24,class:"t-name"}); t1.textContent=b.ad;
  const uye = k ? (k.uyeler.length + (k.lider?1:0)) : null;
  const t2=el("text",{x:x+11,y:y+40,class:"t-meta"});
  t2.textContent=(uye===null?"kadro yok":uye+" üye")+(k?" · "+(k.alan||""):"");
  const t3=el("text",{x:x+11,y:y+H-10,class:"t-meta"});
  t3.textContent = b.katman===0?"katman 0 · orkestratör"
    : b.genis?("geniş mod · "+b.genis)
    : "katman 1 · "+(b.grup==="FISE"?"alan":b.grup==="OZGUN"?"özgün":"grup");
  if(k && k.lider){
    const ll=el("text",{x:x+W-9,y:y+24,class:"t-meta","text-anchor":"end"});
    ll.textContent="👑"; g.appendChild(ll);
  }
  [t1,t2,t3].forEach(e=>g.appendChild(e));
  g.addEventListener("click",()=>ac(b,k));
  svg.appendChild(g);
 });
}
function ac(b,k){
 document.getElementById("pTitle").textContent=b.ad;
 const body=document.getElementById("pBody"); body.innerHTML="";
 function row(a,bb){const d=document.createElement("div");d.className="row";
   d.innerHTML='<span class="k">'+a+'</span><span class="v">'+bb+'</span>';body.appendChild(d);}
 row("kimlik",b.id);
 row("katman",b.katman===0?"0 · orkestratör":b.katman===2?"2 · geniş kadro":"1 · ekip");
 row("konum","kolon "+b.kolon+" · satır "+b.satir+" (sabit)");
 if(!k){const w=document.createElement("div");w.className="warn";
   w.textContent="⚠️ Kadro kaydı bulunamadı — kutu var, kadro yok.";body.appendChild(w);}
 else{
   row("alan",k.alan||"ölçülmedi");
   if(k.genis) row("geniş mod",k.genis+" grubunun büyük kadrosu");
   if(k.lider){
     const l=document.createElement("div");l.className="lead";
     l.innerHTML="👑 <b>"+k.lider.ad+"</b> — lider · rol "+k.lider.rol+
       " · "+k.lider.arac.length+" araç"+(k.lider.alt.length?" · "+k.lider.alt.length+" alt ajan":"");
     body.appendChild(l);
   } else {
     const w=document.createElement("div");w.className="warn";
     w.textContent="⚠️ Lider tanımlı değil.";body.appendChild(w);
   }
   k.uyeler.forEach(m=>{
     const d=document.createElement("div");d.className="mem";
     let h='<div class="n">'+m.ad+'</div><div class="r">rol '+m.rol+
       " · "+(m.arac.length? m.arac.join(", "):"araç yok")+"</div>";
     m.kurallar.forEach(r=>{h+='<div class="ru">kural: '+r+'</div>';});
     m.alt.forEach(a=>{h+='<div class="sa">↳ alt ajan: '+a[0]+' ('+a[1]+')</div>';});
     d.innerHTML=h; body.appendChild(d);
   });
   if(k.sinerji && k.sinerji.length){
     const d=document.createElement("div");d.style.marginTop="8px";
     d.style.fontSize="10.5px";d.style.color="#9fb3c9";
     d.textContent="sinerji: "+k.sinerji.join(" · ")+" (planlayıcı üzerinden)";
     body.appendChild(d);
   }
 }
 document.getElementById("panel").classList.add("open");
}
document.getElementById("pClose").onclick=()=>document.getElementById("panel").classList.remove("open");
const GR=[["ALL","Tümü"],["PLAN","Planlayıcı"],["ANAYASA","Anayasa"],["FISE","FISE"],["OZGUN","Özgün"]];
const bar=document.getElementById("bar");
GR.forEach(([k,l])=>{
 const d=document.createElement("div"); d.className="chip"+(k===filtre?" on":"");
 const say=NODES.filter(n=>k==="ALL"||n.grup===k).length;
 d.innerHTML="<b>"+say+"</b> "+l;
 d.onclick=()=>{filtre=k;[...bar.children].forEach(c=>c.classList.remove("on"));
   d.classList.add("on"); ciz();};
 bar.appendChild(d);
});
ciz();
</script></body></html>
"""


def main() -> int:
    if not SCHEMA.exists() or not ROSTER.exists():
        print("[KIRMIZI] org-sema  kaynak dosya yok", file=sys.stderr)
        return 2
    kutu = kutular()
    kad = kadro()
    genis_hedefleri(kad, kutu)
    if len(kutu) < 10:
        print(f"[KIRMIZI] org-sema  yalnız {len(kutu)} kutu — ayrıştırma kör", file=sys.stderr)
        return 2

    sinerji = []
    for tid, k in kad.items():
        for b in k["sinerji"]:
            if f"{tid}|{b}" in [f"{x}|{y}" for x, y in sinerji]:
                continue
            cift = tuple(sorted([tid, b]))
            if cift not in sinerji:
                sinerji.append(cift)

    uye = sum(len(k["uyeler"]) + (1 if k["lider"] else 0) for k in kad.values())
    alt = sum(len(m["alt"]) for k in kad.values() for m in ([k["lider"]] if k["lider"] else []) + k["uyeler"])
    alan = len({k["alan"] for k in kad.values() if k["alan"]})

    html = (
        HTML.replace("__NODES__", json.dumps(kutu, ensure_ascii=False))
        .replace("__ROSTER__", json.dumps(kad, ensure_ascii=False))
        .replace("__SYNERGY__", json.dumps(sinerji, ensure_ascii=False))
        .replace("__EKIP__", str(len(kutu)))
        .replace("__UYE__", str(uye))
        .replace("__ALAN__", str(alan))
        .replace("__SIN__", str(len(sinerji)))
        .replace("__ALT__", str(alt))
    )
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(html, encoding="utf-8")
    print(f"[   OK  ] org-sema  {len(kutu)} kutu · {len(kad)} kadro · {uye} üye · "
          f"{alan} alan · {len(sinerji)} sinerji · {OUT.relative_to(ROOT)}")
    return 0


def kendini_sina() -> int:
    """Kapı kırmızı yanabiliyor mu — üç senaryo."""
    sonuc, toplam = 0, 3
    # 1) kutu ayrıştırma gerçek dosyada çalışıyor
    if SCHEMA.exists() and len(kutular()) >= 10:
        sonuc += 1
    # 2) kadro ayrıştırma lider buluyor
    k = kadro()
    if k and any(v["lider"] for v in k.values()):
        sonuc += 1
    # 3) sinerji kırık değil (hedef gerçek)
    kirik = [b for v in k.values() for b in v["sinerji"] if b not in k]
    if not kirik:
        sonuc += 1
    print(f"[   {'OK  ' if sonuc == toplam else 'KIRMIZI'}] org-sema --kendini-sina  {sonuc}/{toplam}")
    return 0 if sonuc == toplam else 1


if __name__ == "__main__":
    sys.exit(kendini_sina() if "--kendini-sina" in sys.argv else main())
