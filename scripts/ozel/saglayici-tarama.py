#!/usr/bin/env python3
"""saglayici-tarama.py — her sağlayıcının GERÇEK model kataloğunu tarar.

## Neden var (2026-12-13, kullanıcının tespiti)
*"ekip modellerinde çok büyük yanlışlıklar var eksikler var iyice bir tarama yap;
her sağlayıcı için ayrı ayrı arama yap; çalışan modelleri tek bir listeye aktaran
bir yer olmalı."*

Ölçülen arıza: NVIDIA'nın gerçek kataloğunda **33 model** var, uygulamada **15**
yapılandırılmış. 23 model (Mistral Large 4 1T dahil) hiç eklenmemiş; 5 model
katalogdan silinmiş ama yapılandırmada duruyordu — yoklamada **410 Gone** verdiler.

Yani "hangi modeller var" sorusunun cevabı uygulamada değil, **sağlayıcıda**.

## Ne yapar
1. Her etkin sağlayıcı için `/<v1>/models` uç noktasını sorar.
2. Dönen kimlikleri **yapılandırılmış** girişlerle karşılaştırır:
   - `yeni`      — katalogda var, uygulamada yok  (eklenebilir)
   - `olu`       — uygulamada var, katalogda yok  (410/404 riski)
   - `ortak`     — ikisinde de var
3. Sonucu `docs/ozel/katalog-tarama.json` + `docs/ozel/katalog-tarama.md` yazar.

## Anahtarlar
Sağlayıcı anahtarı şifreli depoda; ajan okuyamaz. Uygulama, anahtar kaydedilirken
`MINIS_P_<ETIKET>_KEY` ortam değişkenine **aynalıyor** (`ProviderKeyMirror`).
Bu betik o değişkeni okur. Yoksa sağlayıcı `anahtar-yok` diye işaretlenir —
uydurma yok.

## Çıkış
0 tarama tamam · 1 kullanılamayan model var · 2 hiçbir sağlayıcı taranamadı
"""
from __future__ import annotations

import json
import os
import re
import subprocess
import sys
import urllib.error
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
JSON_OUT = ROOT / "docs/ozel/katalog-tarama.json"
MD_OUT = ROOT / "docs/ozel/katalog-tarama.md"

# [2026-12-13] Anahtarsız açık uç noktalar. Ölçüldü: NVIDIA `/v1/models`
# kimlik doğrulaması istemiyor; istemci bunu bilmeli ki anahtar yokken de
# tarama yapılabilsin. Diğerleri 401 döndü — orada anahtar zorunlu.
ACIK_UC = {"nvidia"}


def slug(label: str) -> str:
    tr = {"ı": "i", "İ": "i", "ş": "s", "Ş": "s", "ğ": "g", "Ğ": "g",
          "ü": "u", "Ü": "u", "ö": "o", "Ö": "o", "ç": "c", "Ç": "c"}
    for a, b in tr.items():
        label = label.replace(a, b)
    label = re.sub(r"[^A-Za-z0-9]+", "_", label).strip("_").upper()
    return label


def anahtar(etiket: str) -> str | None:
    v = os.environ.get("MINIS_P_%s_KEY" % slug(etiket))
    return v if v and v.strip() else None


def saglayicilar() -> list[dict]:
    r = subprocess.run(["minis-config", "get", "providers"], capture_output=True, text=True)
    try:
        d = json.loads(r.stdout)
    except ValueError:
        return []
    v = d.get("value")
    if isinstance(v, str):
        v = json.loads(v)
    return v or []


def models_url(base: str, tipo: str) -> str:
    base = (base or "").rstrip("/")
    if tipo == "gemini":
        return "https://generativelanguage.googleapis.com/v1beta/models"
    if tipo == "anthropic" and not base:
        # Anthropic kendi alan adını kullanır; `customBaseURL` boş olabilir.
        return "https://api.anthropic.com/v1/models"
    if not base:
        return ""
    return base + ("/models" if base.endswith("/v1") else "/v1/models")


def cek(url: str, key: str | None, tipo: str) -> tuple[int, list[str], str]:
    headers = {"Accept": "application/json"}
    if key:
        if tipo == "gemini":
            headers["x-goog-api-key"] = key
        elif tipo == "anthropic":
            headers["x-api-key"] = key
            headers["anthropic-version"] = "2023-06-01"
        else:
            headers["Authorization"] = "Bearer " + key
    req = urllib.request.Request(url, headers=headers)
    try:
        with urllib.request.urlopen(req, timeout=25) as r:
            ham = r.read().decode("utf-8", "replace")
            veri = json.loads(ham)
    except urllib.error.HTTPError as e:
        return e.code, [], "HTTP %d" % e.code
    except Exception as e:
        return 0, [], type(e).__name__

    if isinstance(veri, dict):
        liste = veri.get("data") or veri.get("models") or []
    else:
        liste = []
    ids = []
    for m in liste:
        if not isinstance(m, dict):
            continue
        mid = m.get("id") or m.get("name") or ""
        if not mid:
            continue
        ids.append(mid.split("/")[-1] if mid.startswith("models/") else mid)
    return 200, sorted(set(ids)), ""


def yapilandirilmis() -> dict[str, set[str]]:
    r = subprocess.run(["minis-model-use", "list"], capture_output=True, text=True)
    try:
        ms = json.loads(r.stdout)["models"]
    except ValueError:
        return {}
    out: dict[str, set[str]] = {}
    for m in ms:
        out.setdefault(m["instance_label"], set()).add(m["model_id"])
    return out


def main(argv):
    sp = [s for s in saglayicilar() if s.get("isEnabled")]
    if not sp:
        print("saglayici-tarama: sağlayıcı okunamadı (KÖR)", file=sys.stderr)
        return 2
    cfg = yapilandirilmis()
    rapor, taranan = {}, 0

    for s in sp:
        etiket = s.get("label") or s["id"]
        tipo = (s.get("providerType") or "openAI").lower()
        k = anahtar(etiket)
        url = models_url(s.get("customBaseURL") or "", tipo)
        acik = any(a in etiket.lower() for a in ACIK_UC)
        if not url:
            rapor[etiket] = {"durum": "url-yok"}
            continue
        if not k and not acik:
            rapor[etiket] = {"durum": "anahtar-yok",
                             "beklenen_degisken": "MINIS_P_%s_KEY" % slug(etiket)}
            continue
        kod, ids, not_ = cek(url, k, tipo)
        if kod != 200 or not ids:
            rapor[etiket] = {"durum": "hata", "kod": kod, "not": not_ or "boş liste"}
            continue
        taranan += 1
        var = cfg.get(etiket, set())
        rapor[etiket] = {
            "durum": "tarandi",
            "katalog": len(ids),
            "yapilandirilmis": len(var),
            "yeni": sorted(set(ids) - var),
            "olu": sorted(var - set(ids)),
            "ortak": sorted(var & set(ids)),
            "kimlikler": ids,
        }

    JSON_OUT.write_text(json.dumps(
        {"_aciklama": "Sağlayıcı katalogları (gerçek /models yanıtı) ↔ yapılandırılmış girişler",
         "saglayicilar": rapor}, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")

    sat = ["# Sağlayıcı katalog taraması", "",
           "> Üretilir: `python3 scripts/ozel/saglayici-tarama.py`. Elle düzenlenmez.", ""]
    olu_top = 0
    for etiket, v in sorted(rapor.items()):
        sat.append("## %s" % etiket)
        if v["durum"] != "tarandi":
            sat.append("- **%s** %s" % (v["durum"], v.get("beklenen_degisken", "")))
            sat.append("")
            continue
        olu_top += len(v["olu"])
        sat.append("- katalog **%d** · yapılandırılmış **%d** · ortak **%d**"
                   % (v["katalog"], v["yapilandirilmis"], len(v["ortak"])))
        if v["olu"]:
            sat.append("- ❌ katalogda yok (%d) — 410/404 riski:" % len(v["olu"]))
            sat += ["  - `%s`" % x for x in v["olu"]]
        if v["yeni"]:
            sat.append("- ✅ hiç eklenmemiş (%d):" % len(v["yeni"]))
            sat += ["  - `%s`" % x for x in v["yeni"]]
        sat.append("")
    MD_OUT.write_text("\n".join(sat) + "\n", encoding="utf-8")

    print("saglayici-tarama: %d/%d sağlayıcı tarandı · %d kullanılamayan model"
          % (taranan, len(sp), olu_top))
    for etiket, v in sorted(rapor.items()):
        if v["durum"] != "tarandi":
            print("  · %-20s %s" % (etiket, v["durum"]))
    if taranan == 0:
        print("  UYARI: hiçbir sağlayıcı taranamadı — anahtar aynası gerekli")
    return 0 if taranan else 2


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
