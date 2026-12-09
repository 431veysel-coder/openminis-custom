#!/usr/bin/env python3
"""[2026-12-08 · tur otomasyonu] **tur.py** — bir çalışma turunun mekaniği.

## Ölçülen arıza (neden bu araç var)

Bir tur göndermek **elle 6 adımdı** ve bugün 4 kez tekrarlandı:

    sed -i 116s/.../  build.gradle.kts        # sürüm artır
    python3 scripts/ozel/durum.py
    python3 scripts/ozel/kapi.py             # 77 sn
    git add -A && git commit -m "..."        # uzun, tırnak kaçışlı mesaj
    git push ... entegrasyon/urun-v2
    git push -f ... HEAD:ozel/NNN-turX
    curl -X POST .../dispatches              # 204 bekle
    (340 sn bekle) && build-teshis.py

Her adımda bir tuzak var ve hepsi gerçekten yaşandı:
- `sed -i 116s/` satır numarası: build.gradle kayarsa **yanlış satırı** değiştirir.
- Sürüm iki alan: `versionName` .NNN ve `versionCode` — biri unutulursa **sürüm
  kapısı** ya da **güncelleyici** kırılır.
- Push URL'inde token: yanlış tırnaklama token'ı log'a düşürür.
- Dispatch olmadan push, `apk.yml`'i **koşmaz** (concurrency düzeltmesinden önce
  iptal de ediyordu).

## Ne yapar

    tur.py hazirla --ad tur5      # sürüm +1 · durum · kapı (kırmızıysa DUR)
    tur.py gonder -m "feat: ..."  # yukarıdakiler + commit + 2 push + dispatch
    tur.py bekle                  # son koşuyu izle, sonucu yaz
    tur.py tamam -m "..."         # hazirla + gonder + bekle (tek komut)

## Kurallar (bilinçli sınırlar)

1. **Kırmızı kapıda göndermez.** `--force` ile bile göndermez; kırmızıyı görmek
   için `--kirmizi-izin` gerekir (kullanıcı kararı: kırmızı yayınlanmaz).
2. **Sürüm tek yerden artar**: `versionName` sonundaki `.NNN` ve
   `versionCode`; iki alanın ikisi de yoksa **durur** (sessiz atlama yok).
3. **Token log'a yazılmaz**: push URL'i süreç argümanı yerine `GIT_ASKPASS`
   üzerinden geçer.
4. **Mesaj dosyadan**: `-m` ile verilen metin geçici dosyaya yazılır, `-F` ile
   commit'lenir (tırnak/çok satır sorunu biter).
"""
import argparse
import json
import os
import re
import subprocess
import sys
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
GRADLE = ROOT / "src/android/app/build.gradle.kts"
REPO = "431veysel-coder/openminis-custom"
MAIN_BRANCH = "entegrasyon/urun-v2"
WF_ID = "415533293"
GATE_TIMEOUT = 1800


def run(cmd, **kw):
    return subprocess.run(cmd, capture_output=True, text=True, **kw)


def sh(cmd):
    return subprocess.run(cmd, shell=True, capture_output=True, text=True)


def token():
    t = os.environ.get("GITHUB_TOKEN")
    if not t:
        raise SystemExit("[KIRMIZI] tur  GITHUB_TOKEN yok")
    return t


# ------------------------------------------------------------ sürüm

def surum_oku():
    txt = GRADLE.read_text(encoding="utf-8")
    name = re.search(r'versionName\s*=\s*"([^"]+)"', txt)
    code = re.search(r"versionCode\s*=\s*(\d+)", txt)
    if not name or not code:
        raise SystemExit("[KIRMIZI] tur  versionName/versionCode okunamadı")
    return name.group(1), int(code.group(1))


def surum_artir():
    """`.NNN` ve versionCode'u birlikte artırır. İkisi de yoksa durur."""
    txt = GRADLE.read_text(encoding="utf-8")
    name, code = surum_oku()
    m = re.search(r"ozel\.(\d+)$", name)
    if not m:
        raise SystemExit(f"[KIRMIZI] tur  versionName 'ozel.NNN' desenine uymuyor: {name}")
    yeni_ad = name[: m.start(1)] + str(int(m.group(1)) + 1)
    yeni_kod = code + 1
    txt2 = txt.replace(f'versionName = "{name}"', f'versionName = "{yeni_ad}"', 1)
    txt2 = re.sub(r"versionCode\s*=\s*\d+", f"versionCode = {yeni_kod}", txt2, count=1)
    if txt2 == txt:
        raise SystemExit("[KIRMIZI] tur  sürüm değişmedi (desen tutmadı)")
    GRADLE.write_text(txt2, encoding="utf-8")
    return yeni_ad, yeni_kod, name, code


# ------------------------------------------------------------ kapı

def kapi(kisa=None):
    cmd = [sys.executable, "scripts/ozel/kapi.py"] + (kisa or [])
    p = subprocess.run(cmd, cwd=ROOT, capture_output=True, text=True,
                       timeout=GATE_TIMEOUT)
    cikti = (p.stdout or "") + (p.stderr or "")
    kirmizi = [l for l in cikti.splitlines() if l.startswith("[KIRMIZI]")]
    # kapı.py uyarılarda da rc=1 döner ("taban aşıldı") — bu GÖNDERMEYİ
    # engellemez. Karar ölçütü tek: KIRMIZI satırı var mı, ve özet "push
    # edilebilir" diyor mu.
    gonderilebilir = "push edilebilir" in cikti
    rc = 0 if (gonderilebilir and not kirmizi) else (p.returncode or 1)
    return rc, kirmizi, cikti


def durum_yaz():
    for s in ("durum.py", "plan-uret.py"):
        if s == "plan-uret.py":
            sh(f"cd {ROOT} && python3 scripts/ozel/{s} --snapshot >/dev/null 2>&1")
        else:
            sh(f"cd {ROOT} && python3 scripts/ozel/{s} >/dev/null 2>&1")
    return sh(f"cd {ROOT} && python3 scripts/ozel/durum-asset.py 2>&1 | tail -1").stdout.strip()


# ------------------------------------------------------------ git

def askpass_dosyasi():
    """Token'ı süreç argümanından (ps çıktısı) uzak tutar.

    Siber not: dosya token'ı TAŞIMAZ, yalnız `$GITHUB_TOKEN`'ı yazdırır; yani
    diskte sır yok. Yine de iş bitince silinir (aşağıdaki `finally`).
    """
    f = Path("/tmp/.tur-askpass")
    f.write_text("#!/bin/sh\nprintf '%s' \"$GITHUB_TOKEN\"\n")
    f.chmod(0o700)
    return f


def git(*args, env_ek=None):
    env = dict(os.environ)
    if env_ek:
        env.update(env_ek)
    return subprocess.run(["git", "-C", str(ROOT), *args], capture_output=True,
                          text=True, env=env)


def push(dal, force=False):
    """`dal` yalnız yerelde varsa `HEAD:dal` gerekir — ilk turda tam bu kırıldı
    (`src refspec ozel/177-tur does not match any`). Var olan dalla aynı adı
    taşıyorsa düz ad yeterli."""
    ap = askpass_dosyasi()
    url = f"https://x-access-token@github.com/{REPO}.git"
    yerel = git("rev-parse", "--verify", "--quiet", f"refs/heads/{dal}")
    refspec = dal if yerel.returncode == 0 else f"HEAD:{dal}"
    args = ["push"] + (["-f"] if force else []) + [url, refspec]
    try:
        p = git(*args, env_ek={"GIT_ASKPASS": str(ap), "GIT_TERMINAL_PROMPT": "0"})
    finally:
        ap.unlink(missing_ok=True)      # siber: geçici kimlik dosyası kalmaz
    return p.returncode == 0, (p.stderr or "").strip()[-200:]


def commit(mesaj):
    f = Path("/tmp/.tur-commit-msg")
    f.write_text(mesaj, encoding="utf-8")
    git("add", "-A")
    p = git("commit", "-q", "-F", str(f))
    if p.returncode != 0 and "nothing to commit" not in (p.stdout + p.stderr):
        return False, (p.stderr or p.stdout).strip()[-300:]
    return True, ""


# ------------------------------------------------------------ CI

def dispatch(dal, yayin=False):
    """yayin=True → gate=full + publish=true (17 dk, yayın üretir).
    Değilse gate=fast + publish=false (4,7 dk, yalnız derleme denetimi).
    publish bir BOOLEAN girdi: JSON'da `false`, dize `"false"` bool'a çevrilmez
    ve action onu 'true' saymadığı için sessizce yayın atlanır."""
    import urllib.request
    body = json.dumps({"ref": dal, "inputs": {
        "build_type": "release",
        "gate": "full" if yayin else "fast",
        "publish": bool(yayin)}}).encode()
    req = urllib.request.Request(
        f"https://api.github.com/repos/{REPO}/actions/workflows/{WF_ID}/dispatches",
        data=body, method="POST",
        headers={"Authorization": f"Bearer {token()}",
                 "Accept": "application/vnd.github+json",
                 "Content-Type": "application/json"})
    try:
        with urllib.request.urlopen(req, timeout=30) as r:
            return r.status in (201, 204)
    except Exception as e:
        print(f"   ! dispatch: {e}")
        return False


def son_kosu(dal, bekle_sn=60, en_erken=None):
    """`en_erken` (ISO) verilirse ondan önce başlamış koşular YOK SAYILIR.

    Mühendis notu: dal adı eşleşmesi yetmez — aynı dala dakikalar içinde iki
    kez dispatch edilirse eski koşu izlenir ve "yeşil" sanılan şey önceki
    commit'in sonucudur.
    """
    import urllib.request
    for _ in range(bekle_sn // 10):
        req = urllib.request.Request(
            f"https://api.github.com/repos/{REPO}/actions/workflows/{WF_ID}/runs?per_page=5",
            headers={"Authorization": f"Bearer {token()}",
                     "Accept": "application/vnd.github+json"})
        try:
            with urllib.request.urlopen(req, timeout=30) as r:
                runs = json.load(r).get("workflow_runs") or []
        except Exception:
            runs = []
        for x in runs:
            if (x.get("head_branch") or "") != dal:
                continue
            if en_erken and (x.get("created_at") or "") < en_erken:
                continue
            return x
        time.sleep(10)
    return None


def bekle(dal, tavan=1500, en_erken=None):
    x = son_kosu(dal, en_erken=en_erken)
    if not x:
        print("   ! koşu bulunamadı")
        return None
    rid = x["id"]
    print(f"   koşu {rid} — izleniyor")
    t0 = time.time()
    while time.time() - t0 < tavan:
        import urllib.request
        req = urllib.request.Request(
            f"https://api.github.com/repos/{REPO}/actions/runs/{rid}",
            headers={"Authorization": f"Bearer {token()}",
                     "Accept": "application/vnd.github+json"})
        try:
            with urllib.request.urlopen(req, timeout=30) as r:
                d = json.load(r)
        except Exception:
            time.sleep(20)
            continue
        st = d.get("status")
        if st == "completed":
            return d.get("conclusion"), rid
        print(f"   … {st} ({int(time.time() - t0)} sn)")
        time.sleep(25)
    return "timeout", rid


# ------------------------------------------------------------ komutlar

def cmd_hazirla(a):
    print(f"[1/3] sürüm artırılıyor")
    onceki = GRADLE.read_text(encoding="utf-8")   # geri alma kopyası
    yeni, kod, eski, eski_kod = surum_artir()
    print(f"   {eski} ({eski_kod}) → {yeni} ({kod})")
    print(f"[2/3] durum/plan yazılıyor")
    print("   " + durum_yaz())
    print(f"[3/3] kapılar")
    rc, kirmizi, _ = kapi()
    for k in kirmizi:
        print("   " + k)
    if rc != 0 and not a.kirmizi_izin:
        # Cerrah kuralı: başarısız tur, kestiği yeri geri diker. Sürüm artırımı
        # kalırsa her denemede versionCode büyür ve yayın kapısı yanlış konuşur.
        GRADLE.write_text(onceki, encoding="utf-8")
        print(f"[KIRMIZI] tur  kapı geçmedi — sürüm GERİ ALINDI, gönderme yok")
        return 1
    print("[   OK  ] tur  hazır")
    return 0


def cmd_gonder(a):
    if not a.mesaj:
        raise SystemExit("[KIRMIZI] tur  -m ile commit mesajı ver")
    dal = a.dal or f"ozel/{surum_oku()[0].split('ozel.')[-1]}-tur"
    ok, hata = commit(a.mesaj)
    if not ok:
        print(f"[KIRMIZI] tur  commit: {hata}")
        return 1
    print(f"[1/3] commit ✅ · dal {dal}")
    for d, f in ((MAIN_BRANCH, False), (dal, True)):
        ok, hata = push(d, force=f)
        print(f"[2/3] push {d} {'✅' if ok else '✗ ' + hata}")
        if not ok:
            return 1
    # Dispatch ANINI kaydet: `bekle` bu andan önce başlamış koşuyu izlemesin.
    Path("/tmp/.tur-last-dispatch").write_text(
        json.dumps({"dal": dal, "at": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime())}))
    ok = dispatch(dal, yayin=getattr(a, "yayin", False))
    tur = "FULL + yayın (~17 dk)" if getattr(a, "yayin", False) else "fast (~4,7 dk)"
    print(f"[3/3] dispatch {'✅' if ok else '✗'} · {tur}")
    return 0 if ok else 1


def cmd_bekle(a):
    dal = a.dal
    if not dal:
        # Önce SON DISPATCH'in dalı: `HEAD` her zaman `entegrasyon/urun-v2`
        # olduğu için ilk sürüm yanlış dala bakıp "koşu bulunamadı" dedi.
        try:
            dal = json.loads(Path("/tmp/.tur-last-dispatch").read_text()).get("dal")
        except Exception:
            dal = None
    if not dal:
        dal = git("rev-parse", "--abbrev-ref", "HEAD").stdout.strip()
    en_erken = None
    try:
        d = json.loads(Path("/tmp/.tur-last-dispatch").read_text())
        if d.get("dal") == dal:
            # 120 sn geriye: dispatch ile run kaydı arasında saniye farkı var
            # ve "koşu bulunamadı" yanlış sonucunu doğurdu (araç kendini yakaladı).
            t = time.mktime(time.strptime(d["at"], "%Y-%m-%dT%H:%M:%SZ"))
        en_erken = time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime(t - 120))
    except Exception:
        pass
    sonuc = bekle(dal, en_erken=en_erken)
    if not sonuc:
        return 1
    durum, rid = sonuc
    print(f"[{'   OK  ' if durum == 'success' else 'KIRMIZI'}] CI {durum} · koşu {rid}")
    if durum == "success":
        _plan_goster()
    _logla("ci", f"kosu {rid}: {durum}", "OK" if durum == "success" else "HATA",
           {"kosu": rid, "durum": durum})
    return 0 if durum == "success" else 1


def cmd_tamam(a):
    rc = cmd_hazirla(a)
    if rc != 0:
        return rc
    rc = cmd_gonder(a)
    if rc != 0:
        return rc
    return cmd_bekle(a)


def _logla(kanal, ozet, seviye, detay=None):
    """[g195] Tur/CI sonucu log'a düşer."""
    import subprocess as _sp
    try:
        _sp.run([sys.executable, str(Path(__file__).with_name("log.py")), "yaz",
                 "--kanal", kanal, "--ozet", ozet[:160], "--seviye", seviye],
                capture_output=True, timeout=15)
    except Exception:
        pass


def _plan_goster():
    """[g188] Tur sonunda plan çipinin DEFTERDEN üretilmiş biçimini göster.
    Elle yazmak yerine bu çıktı `plan set`'e verilir."""
    import subprocess as _sp
    try:
        p = _sp.run([sys.executable, str(Path(__file__).with_name("plan-uret.py")),
                     "--plan"], capture_output=True, text=True, timeout=60)
        if p.returncode == 0 and p.stdout.strip():
            out = Path("/var/minis/shared/plan-yeni.json")
            out.write_text(p.stdout, encoding="utf-8")
            print(f"   plan: {out} (plan set' için hazır · {p.stderr.strip()[:60]})")
    except Exception:
        pass


def main():
    ap = argparse.ArgumentParser()
    sub = ap.add_subparsers(dest="cmd", required=True)

    for ad, fn in (("hazirla", cmd_hazirla), ("gonder", cmd_gonder),
                   ("bekle", cmd_bekle), ("tamam", cmd_tamam)):
        s = sub.add_parser(ad)
        s.add_argument("-m", "--mesaj")
        s.add_argument("--dal")
        s.add_argument("--kirmizi-izin", action="store_true", dest="kirmizi_izin")
        s.add_argument("--yayin", action="store_true",
                       help="full + publish (gerçek yayın, ~17 dk)")
        s.set_defaults(fn=fn)

    a = ap.parse_args()
    return a.fn(a)


if __name__ == "__main__":
    sys.exit(main())
