#!/usr/bin/env python3
"""katalog-denetim.py — cihaz kataloğu ile gerçek ekran ağacı aynı şeyi mi söylüyor?

## Neden var (2026-12-12)
Kullanıcı cihaz tarafı kataloğunu getirdi: 9 kategori, 30 bölüm, 85 kural,
"tek doğruluk kaynağı" iddiasıyla. Koda karşı ölçüldü: 85 kuralın 15'i VAR,
36'sı KISMI, 28'i YOK. Belge tek başına kaynak olamaz — **denetlenebilir** kısmı
kaynak olabilir. Bu kapı tam o kısmı tutuyor: katalogda bir bölüm var mı, o
bölümün ekranı kodda gerçekten duruyor mu, kodda katalog dışı ekran var mı.

## İki yönlü denetim (tek yön yetmez)
- **Kod → katalog**: `ui/` altındaki her `*Screen.kt` bir bölüme bağlı olmalı.
  Yeni ekran yazıp kataloğa yazmamak = kırmızı. ("kayıt dışı bölüm")
- **Katalog → kod**: `durum: var` diyen bir bölümün dosyaları diskte olmalı.
  Ekran silinip katalog güncellenmezse = kırmızı. ("hayalet bölüm")

`durum: yok` bölümler (Feed, Fikirler, Hedefler, Kütüphane, Rakip görselleştirme)
bilinerek boştur; kırmızı değil, bilgi olarak yazılır. Katalog bunları **niyet**
olarak taşır, kural olarak değil.

## Kapsam bekçisi
Ekran sayısı `ASGARI_EKRAN`'ın altındaysa kapı "kör" sayılır ve kırmızı yanar:
yol yanlışsa bulunan 0 dosya sessizce "temiz" görünürdü.

Çıkış: 0 temiz · 1 ihlal · 2 kör/bozuk kayıt · 3 ölçülmedi
"""
import glob
import json
import os
import sys

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
APP = os.path.join(ROOT, "src/android/app/src/main/java/com/openminis/app")
UI = os.path.join(APP, "ui")
KAYIT = os.path.join(ROOT, "docs/ozel/katalog.json")
ASGARI_EKRAN = 80

KATEGORILER = {
    "1": "Ana sohbet ve etkileşim",
    "2": "Ajan gözlemlenebilirliği",
    "3": "Navigasyon ve bilgi bölümleri",
    "4": "Ekip (çoklu ajan)",
    "5": "Sağlayıcı ve model yönetimi",
    "6": "Araçlar ve Linux ortamı",
    "7": "Görevler ve otomasyon",
    "8": "Dosya ve workspace",
    "9": "Ayarlar ve güvenlik",
}

# Bölüm kimliği -> (ad, kategori, durum)
BOLUMLER = [
    ("1.1", "Sohbet Ekranı", "1", "var"),
    ("1.2", "Mesaj Giriş Alanı", "1", "kismi"),
    ("1.3", "Akış ve Zaman Aşımı", "1", "var"),
    ("2.1", "Ajan Adımları Göstergesi", "2", "kismi"),
    ("2.2", "Araç Çipleri", "2", "var"),
    ("2.3", "Onay Kartları", "2", "kismi"),
    ("3.1", "Alt Navigasyon Çubuğu", "3", "kismi"),
    ("3.2", "Feed (Akış)", "3", "yok"),
    ("3.3", "Fikirler (Ideas)", "3", "yok"),
    ("3.4", "Hedefler (Goals)", "3", "yok"),
    ("3.5", "Kütüphane (Library)", "3", "yok"),
    ("4.1", "Ekip Genel", "4", "var"),
    ("4.2", "Rol Yönetimi", "4", "var"),
    ("4.3", "Rakip Rolü", "4", "kismi"),
    ("4.4", "Ekip Görselleştirmesi", "4", "var"),
    ("5.1", "Sağlayıcı Ayarları", "5", "var"),
    ("5.2", "Model Seçimi", "5", "var"),
    ("5.3", "Model Parametreleri", "5", "kismi"),
    ("6.1", "Linux Ortamı", "6", "var"),
    ("6.2", "Terminal / Kabuk", "6", "var"),
    ("6.3", "Dosya Araçları", "6", "kismi"),
    ("7.1", "Canlı Görevler Paneli", "7", "var"),
    ("7.2", "Görev Sonrası Temizlik", "7", "kismi"),
    ("7.3", "Hedef Ölçütleri", "7", "kismi"),
    ("8.1", "Workspace Yönetimi", "8", "var"),
    ("8.2", "Dosya Önizleme", "8", "var"),
    ("9.1", "Genel Ayarlar", "9", "var"),
    ("9.2", "Güvenlik ve İzinler", "9", "var"),
    ("9.3", "Yedekleme ve Dışa Aktarma", "9", "var"),
    ("9.4", "Sürüm ve Güncelleme", "9", "var"),
]

# Bazı bölümler ekran değil bileşendir (çip, onay kartı, içe gömülü panel).
# Onlar `bilesenler` ile tutulur ve yalnız "dosya diskte var mı" diye denetlenir;
# "kayıt dışı ekran" kuralı uygulanmaz (ekranları yok, çünkü ekran değiller).
# Yol, app/src/main/java/com/openminis/app/ köküne göre.
BILESENLER = {
    "1.2": ["ui/chat/ChatComposerWidgets.kt", "ui/chat/PastedTextBuffer.kt"],
    "1.3": ["provider/ResponseIdleTimeoutSetting.kt", "provider/StreamingClient.kt",
            "agent/PartialDropResume.kt"],
    "2.1": ["service/ToolOverlayController.kt"],
    "2.2": ["ui/chat/ToolFoldPlanner.kt", "ui/chat/ChatToolDetailUI.kt"],
    "2.3": ["ui/chat/ApprovalSheet.kt", "ozel/ApprovalSettings.kt"],
    "3.1": ["ui/navigation/AppNavigation.kt"],
    "4.3": ["agent/team/Rivalry.kt", "agent/team/MemberToolBelt.kt"],
}

# Dosya -> bölüm. Açık liste: yeni bir settings ekranı yazan buraya da yazmak
# zorunda. Varsayılan eşleme YOK — çünkü varsayılan, kapının dişini söker.
ESLEME = {
    "NewerDatabaseGuidanceScreen.kt": "9.4",
    "chat/ChatScreen.kt": "1.1",
    "chat/share/ChatSharePreviewScreen.kt": "9.3",
    "chat/share/ChatShareSelectionScreen.kt": "9.3",
    "editor/CodeEditorScreen.kt": "8.2",
    "onboarding/OnboardingScreen.kt": "5.1",
    "onboarding/OnboardingModelSelectionScreen.kt": "5.2",
    "preview/WebPreviewFullscreenScreen.kt": "8.2",
    "projects/ProjectDetailScreen.kt": "8.1",
    "projects/ProjectsScreen.kt": "8.1",
    "sandbox/ContainerDnsScreen.kt": "6.1",
    "sandbox/FileBrowserScreen.kt": "6.3",
    "sandbox/FilePreviewScreen.kt": "8.2",
    "sandbox/MirrorSettingsScreen.kt": "6.1",
    "sandbox/RootfsManagementScreen.kt": "6.1",
    "scheduled/ScheduledTaskEditScreen.kt": "7.1",
    "scheduled/ScheduledTaskRunsScreen.kt": "7.1",
    "scheduled/ScheduledTasksScreen.kt": "7.1",
    "sessions/SessionListScreen.kt": "1.1",
    "team/TaskHallScreen.kt": "4.1",
    "team/TeamBoardScreen.kt": "4.1",
    "team/TeamEditorScreen.kt": "4.2",
    "team/TeamsScreen.kt": "4.1",
    "team/office/OfficeScreen.kt": "4.4",
    "terminal/TerminalScreen.kt": "6.2",
    "settings/AboutScreen.kt": "9.4",
    "settings/VersionsScreen.kt": "9.4",
    "settings/ActionJournalScreen.kt": "9.1",
    "settings/AddCustomModelScreen.kt": "5.2",
    "settings/AddModelsToGroupScreen.kt": "5.2",
    "settings/AddProviderScreen.kt": "5.1",
    "settings/AgentScopeScreen.kt": "9.1",
    "settings/AgentToolsSettingsScreen.kt": "9.1",
    "settings/AppearanceScreen.kt": "9.1",
    "settings/BackgroundSettingsScreen.kt": "9.1",
    "settings/BudgetLimitsScreen.kt": "9.1",
    "settings/ConfigAuditDetailScreen.kt": "9.1",
    "settings/ConfigAuditScreen.kt": "9.1",
    "settings/ContextThresholdsScreen.kt": "1.1",
    "settings/DurumScreen.kt": "9.1",
    "settings/EnvironmentVariablesScreen.kt": "9.2",
    "settings/GitHubPanelScreen.kt": "9.1",
    "settings/GuestDistroScreen.kt": "6.1",
    "settings/HardwarePanelScreen.kt": "9.1",
    "settings/LifecycleHooksScreen.kt": "7.1",
    "settings/LiveTasksScreen.kt": "7.1",
    "settings/LogManagementScreen.kt": "9.1",
    "settings/LogcatPanelScreen.kt": "9.1",
    "settings/MCPIntegrationsScreen.kt": "9.1",
    "settings/MaintenancePathScreen.kt": "9.1",
    "settings/MemoryManagementScreen.kt": "1.1",
    "settings/MinisSkillsBrowserScreen.kt": "9.1",
    "settings/ModelEntryDetailScreen.kt": "5.3",
    "settings/ModelGroupDetailScreen.kt": "5.2",
    "settings/ModelGroupsScreen.kt": "5.2",
    "settings/ModelHealthScreen.kt": "5.1",
    "settings/MountDetailScreen.kt": "6.3",
    "settings/MountedFoldersScreen.kt": "6.3",
    "settings/NetworkSettingsScreen.kt": "9.1",
    "settings/NotesScreen.kt": "9.1",
    "settings/OffloadPermissionScreen.kt": "9.2",
    "settings/OzelFeaturesScreen.kt": "9.1",
    "settings/PermissionGrantsScreen.kt": "9.2",
    "settings/ProviderDetailScreen.kt": "5.1",
    "settings/ProviderListScreen.kt": "5.1",
    "settings/ReplayScreen.kt": "9.1",
    "settings/ResourceGovernorScreen.kt": "9.1",
    "settings/SettingsScreen.kt": "9.1",
    "settings/ShadowVoiceDetailScreen.kt": "9.1",
    "settings/SharedFolderDetailScreen.kt": "6.3",
    "settings/SharedFoldersScreen.kt": "6.3",
    "settings/ShizukuPermissionScreen.kt": "9.2",
    "settings/SkillsManagementScreen.kt": "9.1",
    "settings/SoulPromptEditorScreen.kt": "9.1",
    "settings/SoulSettingsScreen.kt": "9.1",
    "settings/StorageManagementScreen.kt": "8.1",
    "settings/SubAgentsScreen.kt": "4.1",
    "settings/SystemPermissionsScreen.kt": "9.2",
    "settings/ToolchainScreen.kt": "6.1",
    "settings/TranslationPacksScreen.kt": "9.1",
    "settings/TranslationSettingsScreen.kt": "9.1",
    "settings/UsageAttributionScreen.kt": "9.1",
    "settings/UsageStatsScreen.kt": "9.1",
    "settings/VirtualScreenSettingsScreen.kt": "9.1",
    "settings/backup/BackupAndRestoreScreen.kt": "9.3",
    "settings/backup/BackupDestinationBrowseScreen.kt": "9.3",
    "settings/backup/BackupHistoryDetailScreen.kt": "9.3",
    "settings/backup/RcloneDestinationsScreen.kt": "9.3",
    "settings/backup/RestoreBrowseScreen.kt": "9.3",
    "settings/backup/RestoreServersScreen.kt": "9.3",
}


def ekranlar(kok: str) -> list[str]:
    """ui/ altındaki *Screen.kt dosyaları, ui/'ye göre göreli yol."""
    bulunan = []
    for p in glob.glob(os.path.join(kok, "**", "*Screen.kt"), recursive=True):
        bulunan.append(os.path.relpath(p, kok).replace(os.sep, "/"))
    return sorted(bulunan)


def kayit_uret() -> int:
    dosyalar = ekranlar(UI)
    bolumler = []
    for bid, ad, kat, durum in BOLUMLER:
        bolumler.append({
            "id": bid,
            "ad": ad,
            "kategori": kat,
            "durum": durum,
            "tur": "bilesen" if bid in BILESENLER else "ekran",
            "ekranlar": sorted(d for d, b in ESLEME.items() if b == bid),
            "bilesenler": BILESENLER.get(bid, []),
        })
    kayit = {
        "surum": 1,
        "kaynak_belge": "docs/ozel/katalog/katalog-cihaz-v1.md",
        "uretim": "python3 scripts/ozel/katalog-denetim.py --uret",
        "aciklama": "Cihaz kataloğu bölümü -> ekran dosyası eşlemesi. durum: var|kismi|yok. Triyaj: docs/ozel/katalog/katalog-triyaj.md",
        "kategoriler": KATEGORILER,
        "bolumler": bolumler,
    }
    os.makedirs(os.path.dirname(KAYIT), exist_ok=True)
    with open(KAYIT, "w", encoding="utf-8") as f:
        json.dump(kayit, f, ensure_ascii=False, indent=2)
        f.write("\n")
    print("katalog.json yazıldı: %d bölüm, %d eşleme" % (len(bolumler), len(ESLEME)))
    return 0


def denetle(kok: str, kayit_yolu: str) -> int:
    if not os.path.isdir(kok):
        print("katalog: ekran kökü yok: %s (KÖR)" % kok, file=sys.stderr)
        return 2
    if not os.path.exists(kayit_yolu):
        print("katalog: kayıt yok — `--uret` ile oluştur", file=sys.stderr)
        return 2
    try:
        kayit = json.load(open(kayit_yolu, encoding="utf-8"))
        bolumler = kayit["bolumler"]
    except (ValueError, KeyError) as e:
        print("katalog: kayıt bozuk: %s" % e, file=sys.stderr)
        return 2

    diskte = set(ekranlar(kok))
    if len(diskte) < ASGARI_EKRAN:
        print("katalog: KÖR — %d ekran bulundu (asgari %d). Yol yanlış olabilir."
              % (len(diskte), ASGARI_EKRAN), file=sys.stderr)
        return 2

    kayitli: dict[str, str] = {}
    kayipsiz_bolum = []
    for b in bolumler:
        dosyalar = b.get("ekranlar") or []
        if b.get("durum") == "var" and not dosyalar and b.get("tur") != "bilesen":
            # `var` diyen bölümün ekranı yoksa katalog yalan söylüyor.
            kayipsiz_bolum.append(b["id"])
        for d in dosyalar:
            if d in kayitli:
                print("katalog: %s iki bölüme bağlı (%s, %s)"
                      % (d, kayitli[d], b["id"]), file=sys.stderr)
            kayitli[d] = b["id"]

    # Bileşen dosyaları gerçekten duruyor mu (ekran değil, yine de kayıt).
    eksik_bilesen = []
    for b in bolumler:
        for yol in b.get("bilesenler") or []:
            if not os.path.exists(os.path.join(APP, yol)):
                eksik_bilesen.append("%s -> %s" % (b["id"], yol))

    dis_kalan = sorted(diskte - set(kayitli))
    hayalet = sorted(set(kayitli) - diskte)

    print("katalog: %d ekran, %d bölüm (%d var, %d kismi, %d yok), %d eşleme"
          % (len(diskte), len(bolumler),
             sum(1 for b in bolumler if b.get("durum") == "var"),
             sum(1 for b in bolumler if b.get("durum") == "kismi"),
             sum(1 for b in bolumler if b.get("durum") == "yok"),
             len(kayitli)))

    hata = 0
    if dis_kalan:
        hata = 1
        print("KIRMIZI kayıt dışı ekran (%d) — docs/ozel/katalog.json'a bölüm yaz:"
              % len(dis_kalan))
        for d in dis_kalan:
            print("  - %s" % d)
    if hayalet:
        hata = 1
        print("KIRMIZI hayalet bölüm (%d) — dosya yok, kayıt güncellensin:" % len(hayalet))
        for d in hayalet:
            print("  - %s (bölüm %s)" % (d, kayitli[d]))
    if eksik_bilesen:
        hata = 1
        print("KIRMIZI bileşen dosyası yok (%d):" % len(eksik_bilesen))
        for e in eksik_bilesen:
            print("  - " + e)
    if kayipsiz_bolum:
        hata = 1
        print("KIRMIZI 'var' diyen bölümün ekranı yok: %s" % ", ".join(kayipsiz_bolum))

    yoklar = [b["id"] + " " + b["ad"] for b in bolumler if b.get("durum") == "yok"]
    if yoklar:
        print("bilgi — katalogda niyet, kodda yok: " + " · ".join(yoklar))

    if not hata:
        print("katalog: temiz")
    return hata


def kendini_sina() -> int:
    """4 kasıtlı vaka: eşleşen, kayıt dışı, hayalet, boş bölüm."""
    import tempfile
    gecen = 0
    toplam = 0
    with tempfile.TemporaryDirectory() as td:
        kok = os.path.join(td, "ui")
        os.makedirs(os.path.join(kok, "chat"))
        for ad in ("A", "B", "C"):
            open(os.path.join(kok, "chat", ad + "Screen.kt"), "w").close()
        kayit_yolu = os.path.join(td, "katalog.json")

        def yaz(bolumler):
            json.dump({"bolumler": bolumler}, open(kayit_yolu, "w"), ensure_ascii=False)

        eski = globals()["ASGARI_EKRAN"]
        globals()["ASGARI_EKRAN"] = 1
        try:
            # 1) tam eşleme -> 0
            toplam += 1
            yaz([{"id": "1.1", "durum": "var",
                  "ekranlar": ["chat/AScreen.kt", "chat/BScreen.kt", "chat/CScreen.kt"]}])
            gecen += (denetle(kok, kayit_yolu) == 0)
            # 2) kayıt dışı ekran -> 1
            toplam += 1
            yaz([{"id": "1.1", "durum": "var", "ekranlar": ["chat/AScreen.kt"]}])
            gecen += (denetle(kok, kayit_yolu) == 1)
            # 3) hayalet dosya -> 1
            toplam += 1
            yaz([{"id": "1.1", "durum": "var",
                  "ekranlar": ["chat/AScreen.kt", "chat/BScreen.kt", "chat/CScreen.kt",
                               "chat/YokScreen.kt"]}])
            gecen += (denetle(kok, kayit_yolu) == 1)
            # 4) 'var' ama ekransız -> 1
            toplam += 1
            yaz([{"id": "1.1", "durum": "var",
                  "ekranlar": ["chat/AScreen.kt", "chat/BScreen.kt", "chat/CScreen.kt"]},
                 {"id": "3.2", "durum": "var", "ekranlar": []}])
            gecen += (denetle(kok, kayit_yolu) == 1)
            # 5) kör eşik -> 2
            toplam += 1
            globals()["ASGARI_EKRAN"] = 50
            yaz([{"id": "1.1", "durum": "var",
                  "ekranlar": ["chat/AScreen.kt", "chat/BScreen.kt", "chat/CScreen.kt"]}])
            gecen += (denetle(kok, kayit_yolu) == 2)
        finally:
            globals()["ASGARI_EKRAN"] = eski
    print("kendini-sina: %d/%d geçti" % (gecen, toplam))
    return 0 if gecen == toplam else 1


def main(argv: list[str]) -> int:
    if "--kendini-sina" in argv:
        return kendini_sina()
    if "--uret" in argv:
        return kayit_uret()
    return denetle(UI, KAYIT)


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
