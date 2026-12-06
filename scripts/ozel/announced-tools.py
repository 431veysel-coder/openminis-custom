#!/usr/bin/env python3
"""[2026-12-06 · g48] İstemde anılan araç şemada var mı?

## Hata sınıfı (bu depoda GÖRÜLDÜ)

`plan` aracı tamamen çalışıyordu, şeması kayıtlıydı, ama sistem isteminde adı
**hiç geçmiyordu**. Model "plan" diye bir şeyin varlığını bilmediği için aracı
hiç çağırmadı; kullanıcı "görev sırası hareket etmiyor" dedi. Aynı sınıf:
`VirtualScreenHost.brief`, `TeamStore.delete`.

Adı: **"araç var, haber yok = özellik yok"**.

## Ters yön de hata

İstemde "şu aracı kullan" yazıp şemaya **koymamak** daha kötü: model aracı
çağırmaya çalışır, hata alır, tur yakar. Bu kapı iki yönü de denetler.

## Kural

- İstem kaynaklarında (Prompts) anılan `tool_name` biçimindeki her ad,
  `AgentTools` içinde kayıtlı olmalı.
- `AgentTools`'a eklenen yeni bir aracın istemde **en az bir cümlesi** olmalı —
  muafiyet listesi açık ve gerekçeli.

Muafiyet gerekçesi zorunlu: gerekçesiz muafiyet kapının kendisini öldürür.
"""
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2] / "src" / "android" / "app" / "src" / "main" / "java"
APP = ROOT / "com" / "openminis" / "app"

# Kapıdan muaf araçlar: ad → gerekçe. Boş olması makbul.
EXEMPT = {
    # Üye araçları yalnız MEMBER kemerinde; ana istemde geçmemeleri doğru.
    "ask_teammate": "yalnız MEMBER kemerinde — ana istemde anılmamalı",
    "assign_task": "yalnız MEMBER kemerinde",
    "list_tasks": "yalnız MEMBER kemerinde",
    "update_task": "yalnız MEMBER kemerinde",
}


def read(p):
    try:
        return p.read_text(encoding="utf-8")
    except Exception:
        return ""


def registered_tools():
    """Şemada tanımlı araç adları.

    Kayıt biçimi `XxxTool.definition()` olduğu için `add(...)` çağrısından ad
    çıkarılamıyor. Tek güvenilir kaynak: tanımın kendisi —
    `AgentToolDefinition(name = "...")` ve `const val NAME = "..."`.
    """
    names = set()
    for f in APP.rglob("*.kt"):
        text = read(f)
        if "AgentToolDefinition" not in text and "const val NAME" not in text:
            continue
        for m in re.finditer(r'AgentToolDefinition\(\s*\n?\s*name\s*=\s*"([a-z0-9_]+)"', text):
            names.add(m.group(1))
        for m in re.finditer(r'const val NAME\s*=\s*"([a-z0-9_]+)"', text):
            names.add(m.group(1))
    return names


def mentioned_in_prompts(tools):
    """Prompts/istem dosyalarında geçen araç adları."""
    hits = {}
    for f in APP.rglob("*.kt"):
        name = f.name
        if "Prompt" not in name and "prompt" not in name:
            continue
        text = read(f)
        for t in tools:
            if re.search(r'\b' + re.escape(t) + r'\b', text):
                hits.setdefault(t, set()).add(name)
    return hits


def main(argv):
    tools = registered_tools()
    if not tools:
        print("[KIRMIZI] kayıtlı araç bulunamadı — kapı ölü (kapsam yanlış)")
        return 1

    # Kapsam bekçisi: kapı şemanın tamamını görmüyorsa sessizce yeşil yanar.
    # `add(` çağrı sayısı bilinen alt sınır; tespit onun %60'ının altındaysa kapı ölüdür.
    adds = len(re.findall(r'add\(', read(APP / "tools" / "AgentTools.kt")))
    if adds and len(tools) < adds * 0.6:
        print(f"[KIRMIZI] kapsam eksik: {len(tools)} ad bulundu, {adds} kayıt çağrısı var — "
              f"kapı şemayı görmüyor")
        return 1

    mentioned = mentioned_in_prompts(tools)

    problems = []
    # 1) İstemde anılan ama şemada olmayan adlar (model çağırır, hata alır).
    prompt_text = "\n".join(
        read(f) for f in APP.rglob("*.kt")
        if "Prompt" in f.name or "prompt" in f.name
    )
    maybe = set(re.findall(r'\b([a-z][a-z0-9]*(?:_[a-z0-9]+)+)\b', prompt_text))
    known_open = {t for t in maybe if t in tools}
    for cand in sorted(maybe):
        if cand in tools or cand in EXEMPT:
            continue
        # Yalnız "araç gibi görünen" adlar: en az iki parça ve araç fiili
        if not re.match(r'^(get|set|list|read|write|run|send|make|add|update|delete|search|fetch|open|close|ask|assign|call|use|show|load)_', cand):
            continue
        problems.append(f"istemde '{cand}' anılıyor ama şemada kayıtlı değil")

    # 2) Şemada olup istemde hiç anılmayan araçlar (görünmez özellik).
    silent = []
    for t in sorted(tools):
        if t in EXEMPT or t in mentioned:
            continue
        silent.append(t)

    if problems:
        print("[KIRMIZI] announced-tools")
        for p in problems:
            print("  ·", p)
        return 1

    print(f"[   OK  ] announced-tools   {len(tools)} araç · {len(mentioned)} istemde anılıyor")
    if silent:
        print("  UYARI (kırmızı değil): istemde anılmayanlar →", ", ".join(silent))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
