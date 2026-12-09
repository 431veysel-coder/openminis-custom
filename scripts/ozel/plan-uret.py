#!/usr/bin/env python3
"""[2026-12-06 · g84] **Görev planını DEFTERDEN üret** — tek kaynak.

## Ölçülen uyuşmazlık (kullanıcının yakaladığı)

- Defter (`gorevler.json`): **36** açık görev.
- Görev sırası çipi: **31**.

Fark 5 değil 6'ydı çünkü planda altı çifti sessizce birleştirmiştim
(`g8+E6`, `g42+g60`, `g27+g31`, `g11+g12`, `g40+g41`, `g32+g33`) ve bunu
**deftere yazmamıştım**. Kullanıcı ekranda 31 görüp "36 olması lazım" dedi —
haklıydı. Bir görev planda birleşiyorsa defterde de birleşmeli; iki yerde
farklı sayı olması "hangi liste doğru" sorusunu doğurur.

## Kural

Plan **elle yazılmaz**, defterden **türetilir**:

    python3 scripts/ozel/plan-uret.py            # JSON çıktısı (plan set için)
    python3 scripts/ozel/plan-uret.py --check    # defter ↔ plan sayısı

Paketler `paket` alanından (yoksa `etiket[0]`'dan) gelir. Sıra: paket adı, sonra
görev kimliği (g4 < g13 < g40 …). Aynı görev iki kez görünmez.

## Neden JSON üretip `plan set`'e veriyoruz

`TaskPlan` cihazda yaşıyor; betik ona doğrudan yazamaz. Ama ürettiği ağacı
`plan set`'e vermek yeterli — ve **sayı kaynağı defter** olduğu için bir daha
kaymaz. `--snapshot` son üretilen ağacı dosyaya yazar; `--check` onu defterle
karşılaştırır ve fark varsa KIRMIZI yanar.
"""
import argparse
import json
import sys
from pathlib import Path

LEDGER = Path("/var/minis/shared/gorevler.json")
SNAPSHOT = Path(__file__).resolve().parents[2] / "docs" / "ozel" / "plan-snapshot.json"

# Paket sırası: önce ekip görünürlüğü (kullanıcının sorusu), sonra arayüz.
PAKET_ORDER = [
    "Paket 1 — Ekip görünürlüğü",
    "Paket 2 — Arayüz",
    "Paket 3 — Altyapı + kalite",
    "Paket 4 — Bağlam + düzen",
    "Paket 5 — Büyük işler",
    "Paket 0 — Yönlendirme çekirdeği",
]

# Etiket → paket. Eşleşmeyen görev "Paket 0"a düşer (sahipsiz kalmaz).
TAG_TO_PAKET = {
    "ekip": "Paket 1 — Ekip görünürlüğü",
    "ui": "Paket 2 — Arayüz",
    "mimari": "Paket 3 — Altyapı + kalite",
    "kapi": "Paket 3 — Altyapı + kalite",
    "kalite": "Paket 3 — Altyapı + kalite",
    "ortam": "Paket 3 — Altyapı + kalite",
    "sandbox": "Paket 3 — Altyapı + kalite",
    "baglam": "Paket 4 — Bağlam + düzen",
    "sohbet": "Paket 4 — Bağlam + düzen",
    "plan": "Paket 4 — Bağlam + düzen",
    "arastirma": "Paket 5 — Büyük işler",
    "yonlendirme": "Paket 0 — Yönlendirme çekirdeği",
}


def load_open():
    data = json.loads(LEDGER.read_text(encoding="utf-8"))
    return [t for t in data if t.get("durum") != "bitti"]


def paket_of(task):
    """Görevin paketi: açık `paket` alanı > etiket eşlemesi > Paket 0."""
    if task.get("paket"):
        return task["paket"]
    for tag in task.get("etiket", []):
        if tag in TAG_TO_PAKET:
            return TAG_TO_PAKET[tag]
    return "Paket 0 — Yönlendirme çekirdeği"


def sort_key(task):
    gid = task.get("id", "g999")
    num = "".join(c for c in gid if c.isdigit())
    return (int(num) if num.isdigit() else 999, gid)


def build():
    tasks = load_open()
    groups = {}
    for t in tasks:
        groups.setdefault(paket_of(t), []).append(t)

    ordered = [p for p in PAKET_ORDER if p in groups]
    ordered += sorted(p for p in groups if p not in PAKET_ORDER)

    roots = []
    for p in ordered:
        children = []
        for t in sorted(groups[p], key=sort_key):
            gid = t.get("id", "?")
            # Başlıktaki yinelenen kimlik önekini at ("g32 g32 ..." olmasın).
            title = t.get("baslik", "").strip()
            if title.startswith(gid + " "):
                title = title[len(gid) + 1:]
            children.append({
                "title": f"{gid} {title}",
                "kind": "main",
            })
        roots.append({"title": f"{p} ({len(children)})", "kind": "main", "children": children})
    return roots, len(tasks)


def check():
    """Defter ↔ son üretilen ağaç karşılaştırması."""
    tasks = load_open()
    if not SNAPSHOT.exists():
        print(f"[KIRMIZI] sayi-denetim: snapshot yok ({SNAPSHOT.name}) — "
              f"plan-uret.py --snapshot çalıştır")
        return 1
    snap = json.loads(SNAPSHOT.read_text(encoding="utf-8"))
    snap_ids = set()
    for root in snap.get("roots", []):
        for ch in root.get("children", []):
            snap_ids.add(ch["title"].split(" ")[0])
    ledger_ids = {t.get("id") for t in tasks}
    eksik = sorted(ledger_ids - snap_ids)
    fazla = sorted(snap_ids - ledger_ids)
    if eksik or fazla:
        print(f"[KIRMIZI] sayi-denetim: defter {len(ledger_ids)} · plan {len(snap_ids)}")
        if eksik:
            print("  planda YOK:", ", ".join(eksik))
        if fazla:
            print("  defterde YOK:", ", ".join(fazla))
        print("  Kural: birleştirme yapılacaksa DEFTERDE de yapılır; plan türetilir.")
        return 1
    print(f"[   OK  ] sayi-denetim   {len(ledger_ids)} görev · defter = plan")
    return 0


def _logla_cip(n, paket):
    """[g193] Plan çipinin şekli log'a düşer — 'cip' kanalının üreticisi."""
    import subprocess as _sp
    try:
        _sp.run([sys.executable, str(Path(__file__).with_name("log.py")), "yaz",
                 "--kanal", "cip", "--ozet", f"{n} gorev · {paket} paket",
                 "--seviye", "OK"], capture_output=True, timeout=15)
    except Exception:
        pass


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--check", action="store_true")
    ap.add_argument("--snapshot", action="store_true", help="üretilen ağacı dosyaya yaz")
    ap.add_argument("--pretty", action="store_true")
    # [g188] --plan: plan ARACINA verilecek biçim. Elle yazmayı bitirir.
    ap.add_argument("--plan", action="store_true",
                    help="plan aracı için JSON (tur sonunda kopyala-yapıştır)")
    a = ap.parse_args()

    if a.check:
        return check()

    roots, n = build()
    payload = {"roots": roots, "count": n}
    if a.snapshot:
        SNAPSHOT.parent.mkdir(parents=True, exist_ok=True)
        SNAPSHOT.write_text(json.dumps(payload, ensure_ascii=False, indent=1), encoding="utf-8")
        print(f"snapshot yazıldı: {SNAPSHOT} · {n} görev · {len(roots)} paket", file=sys.stderr)
        _logla_cip(n, len(roots))
    if a.plan:
        # Plan çipi biçimi: her paket bir "main" düğüm, işler çocuk.
        # Durum/kanıt taşımaz — çip yalnız sıra gösterir; gerçek kaynak defter.
        # roots ZATEN plan biçiminde ({title, children}) — dönüşüm gerekmez.
        print(json.dumps(roots, ensure_ascii=False, indent=1))
        print(f"\n-- {n} gorev · {len(roots)} paket · plan aracina ver", file=sys.stderr)
        return 0
    print(json.dumps(roots, ensure_ascii=False, indent=1 if a.pretty else None))
    return 0


if __name__ == "__main__":
    sys.exit(main())
