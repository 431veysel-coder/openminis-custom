#!/usr/bin/env python3
"""[2026-12-11 · p21/p22] **ortak** — iki ortak ve üye karşıtlığı gerçekten bağlı mı.

## Ölçülen arıza sınıfı

Bu depoda 5 kez tekrarladı: **kural yazılır, tüketicisi olmaz**.
`.22` sınıfı (`üreten var, kullanan yok`) bugün de canlı: `blockerHint` bir tur
boyunca 0 tüketiciyle durdu.

`CoLeaders` ve `Rivalry` yazıldı; bir sonraki turda biri `TeamLoop`'tan
çağrıyı silse, **derleme geçer**, kullanıcı ise "ikinci ortak çalışmıyor"
der. Bu kapı onu yakalar.

## Kural — beş denetim

1. `TeamLoop` → `coOrchestrator` alanı ve `CoLeaders.nextAction` çağrısı var.
2. `TeamLoop` → `CoLeadReviewed` olayı yayınlanıyor (görünürlük).
3. `AndroidTeamRuntime` → `coOrchestrator()` tanımlı ve `TeamLoop`'a geçiliyor.
4. `TeamStore` → `coOrchestrator*` ve `rivals` **hem yazılıyor hem okunuyor**
   (yaz-oku simetrisi; yalnız yazan alan kaydeder ama geri gelmez).
5. `TeamEditorScreen` → `rivals` düzenlenebilir (UI'da görünür).

## Kullanım

    python3 scripts/ozel/ortak-denetim.py
    python3 scripts/ozel/ortak-denetim.py --kendini-sina
"""
import argparse
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
T = ROOT / "src/android/app/src/main/java/com/openminis/app/agent/team"
D = ROOT / "src/android/app/src/main/java/com/openminis/app/data/team"
UI = ROOT / "src/android/app/src/main/java/com/openminis/app/ui/team"


def oku(p):
    return p.read_text(encoding="utf-8", errors="ignore") if p.exists() else ""


def kontrol(m=None):
    def g(ad, yol):
        if m is not None and ad in m:
            return m[ad]
        return oku(yol)

    loop = g("loop", T / "TeamLoop.kt")
    co = g("co", T / "CoLeaders.kt")
    riv = g("riv", T / "Rivalry.kt")
    rt = g("rt", T / "AndroidTeamRuntime.kt")
    store = g("store", D / "TeamStore.kt")
    ui = g("ui", UI / "TeamEditorScreen.kt")

    h, b = [], []

    # 1/2 — TeamLoop bağı
    if "coOrchestrator" not in loop:
        h.append("TeamLoop: coOrchestrator alanı yok — ikinci ortak hiç çağrılmıyor")
    elif "CoLeaders.nextAction" not in loop:
        h.append("TeamLoop: coOrchestrator alanı var ama CoLeaders KULLANILMIYOR "
                 "(.22 sınıfı)")
    else:
        b.append("TeamLoop → CoLeaders.nextAction")
    if "CoLeadReviewed" in loop:
        b.append("denetim olayı yayınlanıyor")
    else:
        h.append("TeamLoop: CoLeadReviewed olayı yok — denetim sessiz kalır")

    # 3 — runtime bağı
    if "fun coOrchestrator" in rt and "coOrchestrator =" in rt:
        b.append("AndroidTeamRuntime → ikinci model kuruluyor")
    else:
        h.append("AndroidTeamRuntime: coOrchestrator() kurulmuyor/geçilmiyor")

    # 4 — yaz/oku simetrisi
    for alan in ("coOrchestratorProviderInstanceId", "coOrchestratorModelId"):
        yaz = f'put("{alan}"' in store
        oku_ = f'optString("{alan}"' in store
        if not (yaz and oku_):
            h.append(f"TeamStore: {alan} yaz={yaz} oku={oku_} — simetri bozuk "
                     f"(kaydeder ama geri gelmez, ya da tersi)")
    if 'put("rivals"' in store and 'optJSONArray("rivals")' in store:
        b.append("rivals yaz+oku simetrik")
    else:
        h.append("TeamStore: rivals yaz/oku simetrisi bozuk")

    # 5 — UI
    if "rivalsText" in ui and "Rivalry.resolve" in ui:
        b.append("TeamEditorScreen: karşıt üyeler düzenlenebilir + uyarı gösteriliyor")
    else:
        h.append("TeamEditorScreen: karşıt üyeler düzenlenemiyor (kural görünmez)")

    # Çekirdek dosyalar duruyor mu
    for ad, icerik in (("CoLeaders", co), ("Rivalry", riv)):
        if not icerik:
            h.append(f"{ad}.kt yok")
    return h, b


def sina():
    ok = True
    tam = {
        "loop": "coOrchestrator\nCoLeaders.nextAction(x)\nCoLeadReviewed",
        "co": "object CoLeaders", "riv": "object Rivalry",
        "rt": "fun coOrchestrator()\n    coOrchestrator = runtime.coOrchestrator()",
        "store": 'put("coOrchestratorProviderInstanceId")\noptString("coOrchestratorProviderInstanceId")\n'
                 'put("coOrchestratorModelId")\noptString("coOrchestratorModelId")\n'
                 'put("rivals")\noptJSONArray("rivals")',
        "ui": "rivalsText\nRivalry.resolve",
    }
    h, _ = kontrol(tam)
    ok1 = not h
    print(f"  {'✓' if ok1 else '✗'} tam bağlı → yeşil  {h[:2]}")
    ok = ok and ok1

    kismi = dict(tam)
    kismi["loop"] = "coOrchestrator alanı var"   # CoLeaders yok
    h, _ = kontrol(kismi)
    ok2 = any(".22" in x for x in h)
    print(f"  {'✓' if ok2 else '✗'} alan var çağrı yok → kırmızı (.22)")
    ok = ok and ok2

    kismi = dict(tam)
    kismi["store"] = 'put("rivals")'   # okuma yok
    h, _ = kontrol(kismi)
    ok3 = any("simetri" in x for x in h)
    print(f"  {'✓' if ok3 else '✗'} yaz var oku yok → kırmızı")
    ok = ok and ok3

    kismi = dict(tam)
    kismi["ui"] = "hiçbir şey"
    h, _ = kontrol(kismi)
    ok4 = any("düzenlenemiyor" in x for x in h)
    print(f"  {'✓' if ok4 else '✗'} UI'da görünmüyor → kırmızı")
    ok = ok and ok4

    print(f"[{'OK' if ok else 'KIRMIZI'}] ortak-kendini-sina  4 senaryo")
    return 0 if ok else 1


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--kendini-sina", action="store_true", dest="s")
    a = ap.parse_args()
    if a.s:
        return sina()
    h, b = kontrol()
    for x in b:
        print(f"   {x}")
    for x in h:
        print(f"   - {x}")
    print(f"[{'KIRMIZI' if h else '   OK  '}] ortak  {len(h)} sorun")
    return 1 if h else 0


if __name__ == "__main__":
    sys.exit(main())
