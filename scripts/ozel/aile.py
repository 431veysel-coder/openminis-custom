#!/usr/bin/env python3
"""[2026-12-14] **Aile mimarisi — her kavramın bir evi, ailelerin akrabaları var.**

## Neden bu kapı

Kullanıcı: *"arıza sınıfları, eksik sınıfları, işlem sınıfları, ölçüm sınıfları…
gibi aileler de olmalı. Bu aile mimarisi benim öylece aklıma geldi, şimdi başka
aileler de olabilir. Aileler arası iletişim olabilir, akrabaları olabilir —
kapı ailesi, çözüm ailesi, eksen ailesi, şema ailesi gibi… ve bu ailelerin
hepsi birbiriyle ilişkili, bağlantılı olmalı."*

## Yöntem: tahmin değil, ölçüm

Aileler **dosya adı sonekinden** okunur. Önceki 12 aile 507 dosyayı
sınıflandıramadı; o 507'nin son kelime dağılımı ölçüldü:

| Ölçülen | Örnek | Doğru aile |
|---|---|---|
| `Handler` ×24 | `DeepLinkHandler` | **yonetim** |
| `Gate` ×6 | `EvidenceGate` | **kapi** |
| `Bridge` ×7 | `TeamAgentBridge` | **kopru** |
| `Engine` ×7 | `SpeechCliEngine` | **yonetim** |
| `Prefs` ×6 | `AutoCompactPrefs` | **ayar** |
| `Api` ×8 | `ModelsDevApi` | **ag** |
| `Entity` ×11 | `ChatSessionEntity` | **kayit** |

Yani yeni aileler **veriden** çıktı, kafadan değil: `kapi` · `kopru` ·
`yonetim` · `olay` · `ayar` · `ag` · `eksen` · `aktarim` · `kimlik` ·
`zaman` · `metin` · `guvenlik`.

## Akrabalık

Aileler bağımsız değil: `olcum` → `rapor`, `ariza` → `cozum`, `kapi` → `eksik`.
`AKRABALIK` tablosu bunu yazar; kapı **kırık akrabayı** (tanımlı ama uçta
dosya yok) kırmızı yakar.

## Çıktı

- `docs/ozel/aileler.json` — tam veri
- `docs/ozel/aileler.md` — tablolar
- `docs/sema/aile-semasi.html` — aile **grafiği**
"""
from __future__ import annotations

import json
import sys
from collections import Counter, defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
MAIN = ROOT / "src/android/app/src/main/java/com/openminis/app"
OUT_JSON = ROOT / "docs/ozel/aileler.json"
OUT_MD = ROOT / "docs/ozel/aileler.md"
OUT_HTML = ROOT / "docs/sema/aile-semasi.html"

AİLELER: dict[str, dict] = {
    "ariza": {
        "sonekler": ["Failure", "Error", "Recovery", "FailureLog"],
        "amac": "Bir şeyin **neden** bozulduğu: sınıf, sebep, geri dönüş yolu.",
        "degil": "arızayı yutan değil, adıyla yazan sınıf",
    },
    "eksik": {
        "sonekler": ["Gap", "Missing", "Coverage", "Uncovered", "Absence"],
        "amac": "Ölçülmüş **boşluk**: olmayan şey, sayısıyla.",
        "degil": "'38 ekranın testi yok' gibi ölçüm",
    },
    "kapi": {
        "sonekler": ["Gate", "Guard", "Detector", "Check", "Validator", "Verifier",
                     "Assertion"],
        "amac": "Ölçütü uygular: **geçti/kaldı** der, düzeltmez.",
        "degil": "kapı onarmaz — onarım `cozum` ailesinde",
    },
    "islem": {
        "sonekler": ["Action", "Op", "Operation", "Executor", "Runner", "Tool",
                     "Command"],
        "amac": "Bir işi **yapar**: yan etkisi olan tek adım.",
        "degil": "dosya yaz, istek at, kaydı sil",
    },
    "yonetim": {
        "sonekler": ["Handler", "Controller", "Coordinator", "Engine", "Runtime",
                     "Dispatcher", "Orchestrator", "Scheduler", "Supervisor"],
        "amac": "İşi **yürütür**: hangi adım ne zaman, kim sorumlu.",
        "degil": "işi kendisi yapmaz, adımları yürütür",
    },
    "olay": {
        "sonekler": ["Listener", "Receiver", "Callback", "Subscriber"],
        "amac": "Dışarıdan gelen **olayı karşılar** (tık, bildirim, yayın).",
        "degil": "olayı karşılamak ≠ işi yapmak; iş `islem`'e devredilir",
    },
    "olcum": {
        "sonekler": ["Probe", "Scan", "Measure", "Metrics", "Meter", "Gauge",
                     "Snapshot", "Inventory", "Tally", "Health", "Budget"],
        "amac": "Sayı üretir; üretemezse **null** döner, 0 değil.",
        "degil": "jpeg boyutu, boş RAM, model sayısı",
    },
    "durum": {
        "sonekler": ["State", "Status", "Registry", "Tracker", "Queue", "Session",
                     "Bucket", "Slot", "Pool"],
        "amac": "Şu anki hâli tutar; geçmişi değil.",
        "degil": "hangi oturum çalışıyor, hangi yuva dolu",
    },
    "rapor": {
        "sonekler": ["Report", "Summary", "Digest", "Score", "Staleness"],
        "amac": "Ölçümleri **insan okuyacağı** biçime çevirir.",
        "degil": "günlük özet, üye karnesi",
    },
    "kayit": {
        "sonekler": ["Store", "Ledger", "Repo", "Repository", "Cache",
                     "Catalog", "Presets", "Templates", "Roster", "Org",
                     "Entity", "Dao", "Database", "Collection", "Archive"],
        "amac": "Kalıcı/yarı kalıcı **veriyi** tutar, iş yapmaz.",
        "degil": "ekip tanımı, model kataloğu, kadro",
    },
    "log": {
        "sonekler": ["Log", "Logger", "History", "Timeline", "Journal", "Trace",
                     "Recorder"],
        "amac": "Zaman sırasıyla **olan biteni** yazar; karar vermez.",
        "degil": "iş bitiş kaydı, hata günlüğü",
    },
    "cozum": {
        "sonekler": ["Fix", "Repair", "Heal", "Rework", "Retry", "Recover",
                     "Remedy", "Resolver"],
        "amac": "Arızayı **onarır**; arızayı sınıflandırmak başka iş.",
        "degil": "bozuk kaydı at, planı yeniden yaz",
    },
    "kural": {
        "sonekler": ["Rule", "Rules", "Policy", "Limits", "Belt", "Roles",
                     "Contract", "Legal", "Anayasa", "Constitution"],
        "amac": "İzin/sınır tanımı — yaptırım değil, **ölçüt**.",
        "degil": "hangi rol hangi aracı kullanır, üst sınır kaç",
    },
    "plan": {
        "sonekler": ["Plan", "Planner", "Routes", "Order", "Assign", "Assignee",
                     "Waves", "Roadmap"],
        "amac": "Sırayı ve atamayı kurar; **yürütmez**.",
        "degil": "işi böl, kime gideceğini söyle",
    },
    "sema": {
        "sonekler": ["Schema", "Dto", "Codec", "Format", "Parser", "Serializer",
                     "Model", "Models", "Spec", "Shape"],
        "amac": "Verinin **şekli**; davranış taşımaz.",
        "degil": "şema düğümü, JSON ayrıştırıcı",
    },
    "kopru": {
        "sonekler": ["Bridge", "Adapter", "Binding", "Mapper", "Glue", "Methods",
                     "Rpc", "Connector", "Linker"],
        "amac": "İki katmanı **bağlar**; iki tarafın da dilini bilir.",
        "degil": "bağlanmamış çekirdek = `cakisma` kapısının konusu",
    },
    "ayar": {
        "sonekler": ["Prefs", "Settings", "Config", "Options", "Toggles",
                     "Configuration", "Properties"],
        "amac": "Kullanıcı/ortam **ayarını** tutar; davranışı değiştirir.",
        "degil": "ayar bir değerdir, ayar okumak `kayit`'tır",
    },
    "ag": {
        "sonekler": ["Api", "Client", "Router", "Endpoint", "Url", "Http",
                     "Request", "Response", "Socket", "Fetcher"],
        "amac": "Ağ üzerinden **konuşur**; yanıtı şemaya çevirir.",
        "degil": "istek atar, yanıtı ayrıştırır (`sema` ile ortak)",
    },
    "eksen": {
        "sonekler": ["Axis", "Layer", "Dimension", "Scope", "Lane", "Channel",
                     "Category"],
        "amac": "Sınıflandırmanın **ekseni**: hangi katman, hangi alan.",
        "degil": "eksen bir ölçüdür, sınıflandırma değil",
    },
    "aktarim": {
        "sonekler": ["Exporter", "Importer", "Converter", "Transfer",
                     "Migration", "Backup", "Restore"],
        "amac": "Veriyi bir yerden alıp **başka biçimde** yazar.",
        "degil": "kopyalar, kırpar, sürüm yükseltir",
    },
    "kimlik": {
        "sonekler": ["Identity", "Auth", "Token", "Credential", "OAuth",
                     "Login", "Account", "Secret"],
        "amac": "Kim olduğunu ve **yetkisini** bilir.",
        "degil": "anahtar saklar — değer sızdırmaz",
    },
    "zaman": {
        "sonekler": ["Clock", "Timer", "Deadline", "Ttl", "Watchdog", "Timeout",
                     "Interval", "Duration"],
        "amac": "Zamana bağlı **karar**: ne zaman başlar, ne zaman pes eder.",
        "degil": "süre ölçer — süre tahmin etmez",
    },
    "metin": {
        "sonekler": ["Prompt", "Text", "Label", "Template", "Message", "String",
                     "Writer", "Translator", "Sanitizer"],
        "amac": "İnsan/makine **metnini** üretir veya temizler.",
        "degil": "uygulama dili, i18n anahtarı",
    },
    "guvenlik": {
        "sonekler": ["Security", "Sandbox", "Redactor", "Cipher", "Hash",
                     "Signer", "Permission"],
        "amac": "Sınırı **korur**: ne sızar, ne yasak.",
        "degil": "parola saklamaz, sızdırmaz",
    },
}

AKRABALIK: list[tuple[str, str, str]] = [
    ("olcum", "rapor", "ölçümü rapora çevirir"),
    ("log", "rapor", "geçmişi rapora verir"),
    ("olcum", "kapi", "kapının girdisi sayıdır"),
    ("kapi", "eksik", "kapı boşluğu sayar"),
    ("kapi", "ariza", "kapı kırmızısı arıza sınıfıdır"),
    ("ariza", "cozum", "arıza onarımı tetikler"),
    ("ariza", "log", "arızayı günlüğe yazar"),
    ("cozum", "islem", "onarım bir işlemdir"),
    ("plan", "yonetim", "plan yürütmeye devredilir"),
    ("yonetim", "islem", "yönetim adımı çalıştırır"),
    ("yonetim", "durum", "yönetim durumu günceller"),
    ("olay", "islem", "olay işleme dönüşür"),
    ("kural", "kapi", "kural kapının ölçütüdür"),
    ("kural", "plan", "kural planı sınırlar"),
    ("sema", "kayit", "veri şemasını kayıt kullanır"),
    ("sema", "ag", "ağ yanıtı şemaya çevirir"),
    ("kayit", "olcum", "ölçüm kayıttan okur"),
    ("durum", "olcum", "ölçüm durumu okur"),
    ("kimlik", "ag", "ağ kimlikle yetkilenir"),
    ("kimlik", "guvenlik", "kimlik güvenlik sınırında denetlenir"),
    ("guvenlik", "kapi", "güvenlik bir kapıdır"),
    ("guvenlik", "log", "güvenlik olayı günlüğe yazar"),
    ("zaman", "yonetim", "zaman yönetimi tetikler"),
    ("zaman", "ariza", "zaman aşımı arızadır"),
    ("ayar", "yonetim", "ayar yönetim davranışını değiştirir"),
    ("ayar", "kayit", "ayar diske kaydedilir"),
    ("aktarim", "kayit", "aktarım kaydı taşır"),
    ("aktarim", "sema", "aktarım şemayı okur"),
    ("metin", "sema", "metin ayrıştırılıp şemaya çevrilir"),
    ("metin", "log", "metin günlüğe yazılır"),
    ("eksen", "rapor", "eksen raporu gruplar"),
    ("kopru", "yonetim", "köprü yönetimi başlatır"),
    ("kopru", "kayit", "köprü kaydı okur"),
]

GEREKCELI_BOS = {
    "eksik": "boşluk ölçümü `nerede-yasar.py` + `cakisma.py` + `katalog-denetim.py` "
             "kapılarında yaşıyor — Kotlin'de ikinci liste iki kaynak olurdu.",
}

BILESENLER = {
    "ui": "ekran/bileşen",
    "agent": "ajan çekirdeği",
    "provider": "sağlayıcı katmanı",
    "data": "veri katmanı",
    "service": "servis katmanı",
    "power": "güç/kaynak",
    "network": "ağ",
    "backup": "yedek",
    "security": "güvenlik",
}


def dosyalar() -> list[Path]:
    return sorted(MAIN.rglob("*.kt"))


def aile_bul(ad: str) -> str | None:
    for aile, tanim in AİLELER.items():
        for s in tanim["sonekler"]:
            if ad.endswith(s) and len(ad) > len(s):
                return aile
    return None


def topla() -> dict:
    sayac: Counter[str] = Counter()
    uyeler: dict[str, list[str]] = defaultdict(list)
    sinifsiz: list[str] = []
    bilesen: Counter[str] = Counter()

    for p in dosyalar():
        ad = p.stem
        goreli = p.relative_to(MAIN).as_posix()
        ilk = goreli.split("/")[0] if "/" in goreli else "(kok)"
        if ilk in BILESENLER:
            bilesen[ilk] += 1
        aile = aile_bul(ad)
        if aile is None:
            if ilk != "ui":
                sinifsiz.append(goreli)
        else:
            sayac[aile] += 1
            uyeler[aile].append(goreli)

    kirik = []
    for a, b, _ in AKRABALIK:
        if a not in AİLELER or b not in AİLELER:
            kirik.append(f"{a}→{b}: tanımsız aile")
        elif (sayac[a] == 0 and a not in GEREKCELI_BOS) or \
             (sayac[b] == 0 and b not in GEREKCELI_BOS):
            # Gerekçeli boş aile (kavram kapıda yaşıyor) kırık sayılmaz —
            # ama gerekçesi yazılı olmak zorunda, sessiz istisna yok.
            kirik.append(f"{a}→{b}: uçta dosya yok ({sayac[a]}/{sayac[b]})")

    akraba: dict[str, list[tuple[str, str]]] = defaultdict(list)
    for a, b, iliski in AKRABALIK:
        akraba[a].append((b, f"→ {iliski}"))
        akraba[b].append((a, f"← {iliski}"))

    return {
        "dosya_sayisi": len(dosyalar()),
        "aileler": {
            a: {"adet": sayac[a], "amac": AİLELER[a]["amac"],
                "degil": AİLELER[a]["degil"], "uyeler": sorted(uyeler[a]),
                "akraba": akraba[a]}
            for a in AİLELER
        },
        "bos_aileler": [a for a in AİLELER if sayac[a] == 0 and a not in GEREKCELI_BOS],
        "bos_gerekceli": {a: g for a, g in GEREKCELI_BOS.items() if sayac[a] == 0},
        "kirik_akraba": kirik,
        "siniflandirilmamis_sayisi": len(sinifsiz),
        "siniflandirilmamis": sinifsiz,
        "bilesenler": dict(bilesen),
        "akraba_sayisi": len(AKRABALIK),
    }


def yaz_md(r: dict) -> None:
    s = [
        "# Aileler — her kavramın bir evi, ailelerin akrabaları",
        "",
        "> Üretilir: `scripts/ozel/aile.py`. Elle düzenlenmez.",
        f"> {r['dosya_sayisi']} dosya · {len(AİLELER)} aile · "
        f"{r['akraba_sayisi']} akrabalık bağı",
        "",
        "Bir dosyanın ailesi **adının sonundan** okunur. Tanınmayan ad",
        "`sınıflandırılmamış` listesine düşer — tahmin edilmez.",
        "",
        "## Aile tablosu",
        "",
        "| Aile | Dosya | Ne yapar | Ne değildir |",
        "|---|---|---|---|",
    ]
    for a in AİLELER:
        n = r["aileler"][a]["adet"]
        isaret = "⚠️" if n == 0 else ""
        s.append(f"| **{a}** {isaret} | {n} | {AİLELER[a]['amac']} | {AİLELER[a]['degil']} |")

    s += ["", "## Akrabalık", "", "| Aile | Akrabaları |", "|---|---|"]
    for a in AİLELER:
        ak = r["aileler"][a]["akraba"]
        if not ak:
            s.append(f"| **{a}** | — |")
            continue
        metin = "; ".join(f"**{b}** {y}" for b, y in ak[:6])
        if len(ak) > 6:
            metin += f"; +{len(ak) - 6}"
        s.append(f"| **{a}** | {metin} |")

    s += ["", "## Boş aileler", ""]
    if r["bos_gerekceli"]:
        for a, g in r["bos_gerekceli"].items():
            s.append(f"- **{a}** — boş ama **gerekçeli**: {g}")
        s.append("")
    if r["bos_aileler"]:
        s.append("Gerçekten boş (ev yok):")
        for a in r["bos_aileler"]:
            s.append(f"- **{a}** — {AİLELER[a]['amac']}")
    else:
        s.append("Yok: her ailenin en az bir dosyası var.")

    s += ["", "## Kırık akrabalık", ""]
    if r["kirik_akraba"]:
        for k in r["kirik_akraba"]:
            s.append(f"- ⚠️ {k}")
    else:
        s.append("Yok: her bağın iki ucunda da dosya var.")

    s += ["", "## Bileşenler", "", "| Bileşen | Dosya | Ne |", "|---|---|---|"]
    for b, aciklama in BILESENLER.items():
        s.append(f"| `{b}` | {r['bilesenler'].get(b, 0)} | {aciklama} |")

    s += ["", f"## Sınıflandırılmamış ({r['siniflandirilmamis_sayisi']})", ""]
    if r["siniflandirilmamis"]:
        s.append("Adı hiçbir aileye uymayan dosyalar (`ui/` hariç — o ayrı eksen):")
        s.append("")
        for x in r["siniflandirilmamis"][:40]:
            s.append(f"- `{x}`")
        if len(r["siniflandirilmamis"]) > 40:
            s.append(f"- … ve {len(r['siniflandirilmamis']) - 40} tane daha")
    OUT_MD.write_text("\n".join(s) + "\n", encoding="utf-8")


HTML = """<!DOCTYPE html><html lang="tr"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>Aile Şeması</title><style>
:root{--bg:#080c13;--panel:#111823;--line:#25303f;--txt:#e8eef8;--dim:#7f8fa6;--acc:#4dc3ff}
*{box-sizing:border-box}body{margin:0;background:radial-gradient(circle at 50% 0%,#0e1622,#080c13 70%);
color:var(--txt);font:13px/1.5 system-ui,sans-serif;padding:12px}
h1{font-size:15px;margin:0 0 3px}.sub{color:var(--dim);font-size:10.5px;margin-bottom:10px}
.bar{display:flex;gap:6px;flex-wrap:wrap;margin-bottom:10px}
.chip{background:var(--panel);border:1px solid var(--line);border-radius:999px;
padding:5px 11px;font-size:10.5px;color:var(--dim)}
.chip b{color:var(--acc)}
svg{width:100%;height:auto;display:block}
.box{cursor:pointer}
.b{fill:#111823;stroke:#2b3d55;stroke-width:1.2}
.t{fill:var(--txt);font-size:10px;font-weight:600;pointer-events:none}
.n{fill:var(--dim);font-size:8.5px;pointer-events:none}
.e{stroke:#4dc3ff;stroke-opacity:.26;stroke-width:1.1;fill:none}
.panel{position:fixed;left:0;right:0;bottom:0;background:#0d1420;border-top:1px solid var(--line);
border-radius:16px 16px 0 0;padding:14px 16px 24px;transform:translateY(102%);
transition:transform .26s cubic-bezier(.3,1.2,.5,1);max-height:68vh;overflow-y:auto;z-index:20}
.panel.open{transform:translateY(0)}
.ph{display:flex;align-items:center;gap:9px;margin-bottom:6px}
.ph .ti{font-size:14px;font-weight:700;flex:1}
.x{background:#1a2433;border:none;color:var(--dim);width:29px;height:29px;border-radius:9px;font-size:15px}
.row{display:flex;justify-content:space-between;gap:10px;font-size:11px;padding:6px 0;
border-bottom:1px solid #1b2532}.row .k{color:var(--dim)}
.hint{margin-top:10px;padding:9px 11px;background:#0d1420;border:1px solid var(--line);
border-radius:9px;font-size:10.5px;color:var(--dim)}
</style></head><body>
<h1>Aile Şeması</h1><div class="sub">__DOSYA__ dosya · __N__ aile · __AKR__ akrabalık bağı</div>
<div class="bar">__CHIPS__</div>
<svg id="svg" viewBox="0 0 900 640"></svg>
<div class="hint">Bir aileye dokun — amacı, ne olmadığı, akrabaları ve üye dosyaları açılır.
Çizgiler akrabalık; ok yönü <b>besleme</b> yönüdür.</div>
<div class="panel" id="panel">
<div class="ph"><span class="ti" id="pTitle">—</span><button class="x" id="pClose">✕</button></div>
<div id="pBody"></div></div>
<script>
const A=__AILELER__; const AK=__AKRABALIK__;
const NAMES=Object.keys(A);
const svg=document.getElementById("svg");
const NS="http://www.w3.org/2000/svg";
const el=(n,a)=>{const e=document.createElementNS(NS,n);for(const k in a)e.setAttribute(k,a[k]);return e;};
const CX=450, CY=300, R=255;
const pos={};
NAMES.forEach((k,i)=>{
  const halka = i<13 ? 1 : 2;
  const n = halka===1?13:NAMES.length-13, idx = halka===1? i : i-13;
  const ang = (idx/n)*Math.PI*2 - Math.PI/2 + (halka===2?Math.PI/n:0);
  const r = halka===1?R:R*0.55;
  pos[k]={x:CX+Math.cos(ang)*r, y:CY+Math.sin(ang)*r};
});
AK.forEach(([a,b])=>{
  if(!pos[a]||!pos[b]) return;
  const p1=pos[a], p2=pos[b];
  svg.appendChild(el("path",{class:"e",d:`M ${p1.x} ${p1.y} L ${p2.x} ${p2.y}`}));
});
NAMES.forEach(k=>{
  const p=pos[k], n=A[k].adet;
  const g=el("g",{class:"box"});
  const w=Math.max(64, 24+k.length*6.2), h=30;
  g.appendChild(el("rect",{x:p.x-w/2,y:p.y-h/2,width:w,height:h,class:"b",rx:8,
    "stroke-opacity": n===0? "0.3":"1"}));
  const t=el("text",{x:p.x,y:p.y-1,class:"t","text-anchor":"middle"}); t.textContent=k;
  const c=el("text",{x:p.x,y:p.y+10,class:"n","text-anchor":"middle"}); c.textContent=n;
  g.appendChild(t); g.appendChild(c);
  g.addEventListener("click",()=>ac(k));
  svg.appendChild(g);
});
function ac(k){
  document.getElementById("pTitle").textContent=k+" · "+A[k].adet+" dosya";
  const b=document.getElementById("pBody"); b.innerHTML="";
  const row=(a2,b2)=>{const d=document.createElement("div");d.className="row";
    d.innerHTML='<span class="k">'+a2+'</span><span>'+b2+'</span>';b.appendChild(d);};
  row("ne yapar", A[k].amac);
  row("ne değildir", A[k].degil);
  row("akraba ("+A[k].akraba.length+")",
      A[k].akraba.length? A[k].akraba.map(x=>x[0]+" "+x[1]).join("<br>") : "—");
  if(A[k].uyeler.length){
    const d=document.createElement("div");d.style.marginTop="8px";d.style.fontSize="10.5px";
    d.style.color="#9fb3c9";
    d.innerHTML="<b>üyeler:</b><br>"+A[k].uyeler.slice(0,12).join("<br>")+
      (A[k].uyeler.length>12? "<br>… +"+(A[k].uyeler.length-12):"");
    b.appendChild(d);
  }
  document.getElementById("panel").classList.add("open");
}
document.getElementById("pClose").onclick=()=>document.getElementById("panel").classList.remove("open");
</script></body></html>
"""


def yaz_html(r: dict) -> None:
    chips = "".join(
        f'<div class="chip"><b>{r["aileler"][a]["adet"]}</b> {a}</div>' for a in AİLELER
    )
    html = (
        HTML.replace("__DOSYA__", str(r["dosya_sayisi"]))
        .replace("__N__", str(len(AİLELER)))
        .replace("__AKR__", str(r["akraba_sayisi"]))
        .replace("__CHIPS__", chips)
        .replace("__AILELER__", json.dumps(r["aileler"], ensure_ascii=False))
        .replace("__AKRABALIK__", json.dumps(AKRABALIK, ensure_ascii=False))
    )
    OUT_HTML.parent.mkdir(parents=True, exist_ok=True)
    OUT_HTML.write_text(html, encoding="utf-8")


def main() -> int:
    if not MAIN.exists():
        print(f"[KIRMIZI] aile  kaynak ağacı yok: {MAIN}", file=sys.stderr)
        return 2
    r = topla()
    OUT_JSON.parent.mkdir(parents=True, exist_ok=True)
    OUT_JSON.write_text(json.dumps(r, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    yaz_md(r)
    yaz_html(r)

    print(f"aile: {len(AİLELER)} aile · {r['akraba_sayisi']} akrabalık · "
          f"{len(r['bos_aileler'])} boş · {len(r['kirik_akraba'])} kırık · "
          f"{r['siniflandirilmamis_sayisi']} sınıflandırılmamış / {r['dosya_sayisi']} dosya")
    for a in AİLELER:
        n = r["aileler"][a]["adet"]
        # Gerekçeli boş aile ✗ değil ○ — kırmızı sayılmaz, ama görünür.
        isaret = "✓" if n else ("○" if a in GEREKCELI_BOS else "✗")
        print(f"  {isaret} {a:11s} {n:3d}  akraba={len(r['aileler'][a]['akraba'])}")
    if r["bos_aileler"]:
        print("\n  BOŞ:", ", ".join(r["bos_aileler"]))
    if r["kirik_akraba"]:
        print("\n  KIRIK AKRABALIK:")
        for k in r["kirik_akraba"]:
            print("    -", k)
    return 0


def kendini_sina() -> int:
    puan, toplam = 0, 5
    if aile_bul("PlanAssignee") == "plan":
        puan += 1
    if aile_bul("ModelHealthProbe") == "olcum":
        puan += 1
    if aile_bul("TeamRework") == "cozum":
        puan += 1
    if aile_bul("TeamAgentBridge") == "kopru":
        puan += 1
    if aile_bul("ZzqqFoo") is None:
        puan += 1
    print(f"[   {'OK  ' if puan == toplam else 'KIRMIZI'}] aile --kendini-sina  {puan}/{toplam}")
    return 0 if puan == toplam else 1


if __name__ == "__main__":
    sys.exit(kendini_sina() if "--kendini-sina" in sys.argv else main())
