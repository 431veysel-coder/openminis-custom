#!/usr/bin/env python3
"""Sağlık puanı — depo tek sayıyla ne kadar sağlıklı, ve neden.

NEDEN VAR
    "Kaç test var", "kapılar yeşil mi", "APK ne kadar" sorularının her biri
    ayrı bir yerde cevaplanıyordu; "iyi miyiz" sorusunun cevabı yoktu. Tek
    sayı, tek başına bilgi değil — ama **parçaları yan yana koyunca** hangi
    parçanın zayıf olduğu görünüyor.

KURAL
    Her parça 0-100 arası ölçülen bir orandır; puan ağırlıklı ortalamadır.
    Ölçülemeyen parça **puanlamaya girmez**, listeye "ölçülmedi" diye yazılır.
    Ölçülmeyen şeyi 100 saymak, olmayan bir güveni rapora yazmak olurdu.

KULLANIM
    python3 scripts/ozel/saglik.py            # rapor
    python3 scripts/ozel/saglik.py --json     # makine okunur
"""
from __future__ import annotations

import argparse
import json
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
APP = ROOT / "src/android/app/src"
MAIN = APP / "main/java"
TEST = APP / "test/java"

# Ağırlıklar: bir sayıyı en çok "kullanıcıya yalan" riski taşıyan parça etkiler.
WEIGHTS = {
    "test_kapsami": 0.25,
    "kapi_kapsami": 0.25,
    "boyut_disiplini": 0.15,
    "dosya_boyutu": 0.15,
    "ceviri": 0.10,
    "isaretli_is": 0.10,
}


def rg_count(pattern: str, path: Path, flags: str = "") -> int:
    cmd = ["rg", "-c", pattern, str(path), "-g", "*.kt"] + ([flags] if flags else [])
    p = subprocess.run(cmd, capture_output=True, text=True)
    total = 0
    for line in (p.stdout or "").splitlines():
        _, _, n = line.rpartition(":")
        if n.isdigit():
            total += int(n)
    return total


def test_kapsami() -> dict:
    """Test dosyası olan kaynak dosya oranı + ham test sayısı."""
    main_files = {p.stem for p in MAIN.rglob("*.kt")}
    tested = set()
    for p in TEST.rglob("*.kt"):
        text = p.read_text(errors="ignore")
        for stem in main_files:
            if re.search(rf"\b{re.escape(stem)}\b", text):
                tested.add(stem)
    # Test edilen sınıf, test edilmiş sayılır; oranı ham tutuyoruz — "%68
    # sınıfın adı bir testte geçiyor" demek, "%68 kapsam" demek değildir.
    ratio = (len(tested) / len(main_files) * 100) if main_files else 0.0
    return {
        "olculen": round(ratio, 1),
        "kaynak_dosya": len(main_files),
        "testte_gecen": len(tested),
        "test_sayisi": rg_count("@Test", TEST),
        "not": "ad geçmesi ≠ davranış testi",
    }


def kapi_kapsami() -> dict:
    """kapi.py'de tanımlı kapılardan kaçı bir workflow'da geçiyor."""
    kapi = ROOT / "scripts/ozel/kapi.py"
    text = kapi.read_text(errors="ignore")
    names = set(re.findall(r'^\s*"([a-z0-9-]+)":', text, re.M))
    if not names:
        return {"olculen": None, "not": "kapi listesi okunamadı"}
    wf_text = "\n".join(p.read_text(errors="ignore") for p in (ROOT / ".github/workflows").glob("*.yml"))
    covered = {n for n in names if n in wf_text}
    return {
        "olculen": round(len(covered) / len(names) * 100, 1),
        "kapi": len(names),
        "ci_da": len(covered),
        "eksik": sorted(names - covered),
    }


def boyut_disiplini() -> dict:
    """Son APK artışı beyan edilmiş mi (apk-boyut.json defteri)."""
    path = ROOT / "docs/ozel/apk-boyut.json"
    try:
        data = json.loads(path.read_text())
    except Exception as e:  # noqa: BLE001 — defter yoksa puan yok
        return {"olculen": None, "not": f"defter okunamadı: {e}"}
    versions = data.get("surumler", {})
    if len(versions) < 2:
        return {"olculen": None, "not": "tek sürüm"}
    keys = list(versions)
    last, prev = keys[-1], keys[-2]
    delta = versions[last]["bytes"] - versions[prev]["bytes"]
    declared = "delta_neden" in versions[last] or abs(delta) <= 1_048_576
    return {
        "olculen": 100.0 if declared else 0.0,
        "son": last,
        "delta_bayt": delta,
        "beyan": bool("delta_neden" in versions[last]),
    }


def dosya_boyutu() -> dict:
    """En büyük kaynak dosya; 1000 satır üstü her 1000 satır puan düşürür."""
    biggest, biggest_lines = None, 0
    for p in MAIN.rglob("*.kt"):
        n = sum(1 for _ in p.open(errors="ignore"))
        if n > biggest_lines:
            biggest, biggest_lines = p, n
    if biggest is None:
        return {"olculen": None}
    score = max(0.0, 100.0 - max(0, biggest_lines - 1000) / 100)
    return {
        "olculen": round(score, 1),
        "dosya": biggest.name,
        "satir": biggest_lines,
        "not": "20000 satırlık sınıf test edilemez",
    }


def ceviri() -> dict:
    """values (EN) anahtarlarının values-tr'de bulunma oranı."""
    def keys(p: Path) -> set:
        return set(re.findall(r'<string name="([^"]+)"', p.read_text(errors="ignore")))

    en = keys(APP / "main/res/values/strings.xml")
    tr = keys(APP / "main/res/values-tr/strings.xml")
    if not en:
        return {"olculen": None}
    return {
        "olculen": round(len(en & tr) / len(en) * 100, 1),
        "en": len(en),
        "tr": len(en & tr),
        "not": "upstream'den devralınan eksikler taban sayılır",
    }


def isaretli_is() -> dict:
    """TODO/FIXME izlerinden sahipsiz olanlar (serpinti kapısıyla aynı ölçüt)."""
    try:
        p = subprocess.run(
            [sys.executable, "scripts/ozel/serpinti.py"],
            cwd=ROOT, capture_output=True, text=True, timeout=300,
        )
    except Exception as e:  # noqa: BLE001
        return {"olculen": None, "not": f"serpinti çalışmadı: {e}"}
    out = (p.stdout or "") + (p.stderr or "")
    sahipsiz = out.count("[SAHİPSİZ]")
    toplam = out.count("[")  # kaba değil: aşağıda yalnız SAHİPSİZ oranı
    return {
        "olculen": 100.0 if sahipsiz == 0 else max(0.0, 100.0 - sahipsiz * 10),
        "sahipsiz": sahipsiz,
        "not": f"sahipsiz iz sayısı {sahipsiz} ({toplam} etiket satırı)",
    }


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--json", action="store_true")
    args = ap.parse_args()

    parts = {
        "test_kapsami": test_kapsami(),
        "kapi_kapsami": kapi_kapsami(),
        "boyut_disiplini": boyut_disiplini(),
        "dosya_boyutu": dosya_boyutu(),
        "ceviri": ceviri(),
        "isaretli_is": isaretli_is(),
    }
    scored = {k: v for k, v in parts.items() if v.get("olculen") is not None}
    total_weight = sum(WEIGHTS[k] for k in scored)
    score = sum(WEIGHTS[k] * parts[k]["olculen"] for k in scored) / total_weight if total_weight else 0.0

    if args.json:
        print(json.dumps({"puan": round(score, 1), "parcalar": parts}, ensure_ascii=False, indent=1))
        return 0

    print(f"SAĞLIK PUANI: {score:.1f}/100  (ölçülen {len(scored)}/{len(parts)} parça)\n")
    for key in WEIGHTS:
        part = parts[key]
        val = part.get("olculen")
        bar = "—" if val is None else f"{val:5.1f}"
        print(f"  {key:<16} {bar}  " + (part.get("not", "") if val is None else ""))
        if val is not None and "eksik" in part and part["eksik"]:
            print(f"      CI'da yok: {', '.join(part['eksik'])}")
    print("\nÖlçülmeyen parça toplama girmez — 100 saymak olmayan güveni yazmak olurdu.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
