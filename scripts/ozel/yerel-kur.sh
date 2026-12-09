#!/bin/sh
# [g189 · 2026-12-08] Yerel tip denetimi kurulumu — BİR KEZ, sonra kalıcı.
#
# Neden: H-029 (yerelde tip denetimi yok) her turda 1-2 kırmızı CI yakıyor.
# Ölçüm: bu kurulumdan sonra 1 036 dosya 194 sn'de denetleniyor; CI 282 sn.
#
# Kalıcı yerleşim (oturumlar arası korunur):
#   /var/minis/shared/yerel-derleme/
#     android.jar   26 MB   — Android SDK 35 platform jar
#     jars/         93 MB   — 149 sınıf yolu jar'ı (AAR'lardan çıkarılmış)
#     cp.txt                — hazır sınıf yolu
#     resolver/             — Gradle çözücü proje (yeniden indirmek için)
#     stub/                 — R.kt + BuildConfig.kt (üretilir)
#
# SÜRE: ölçüldü 12-15 dk (çoğu Gradle). Sonrasında 0 sn (tekrar indirme yok).
set -e
Y=/var/minis/shared/yerel-derleme
echo "== 1/4 dizinler"
mkdir -p "$Y/jars" "$Y/stub/com/openminis/app"

echo "== 2/4 android.jar"
if [ ! -f "$Y/android.jar" ]; then
  # Android platform jar'ı maven'de YOK; SDK 35'ten kopyalanmalı.
  # Cihazda genelde /tmp/sdk/android-35/android.jar (bu oturumda oradaydı)
  for k in /tmp/sdk/android-35/android.jar "$HOME/Android/Sdk/platforms/android-35/android.jar"; do
    [ -s "$k" ] && cp "$k" "$Y/android.jar" && break
  done
fi
[ -s "$Y/android.jar" ] || echo "UYARI: android.jar yok — SDK 35 platform jar'ı elle kopyala"

echo "== 3/4 bağımlılıklar (Gradle, tek seferlik)"
if [ ! -f "$Y/cp.txt" ]; then
  cd "$Y/resolver"
  gradle -q --no-daemon --console=plain kopyala
  for f in build/deps/*.aar; do
    b=$(basename "$f" .aar)
    unzip -o -q "$f" classes.jar -d /tmp/yar 2>/dev/null && mv /tmp/yar/classes.jar "$Y/jars/$b.jar" || true
  done
  cp build/deps/*.jar "$Y/jars/" 2>/dev/null || true
  CP="$Y/android.jar"
  for j in "$Y"/jars/*.jar; do CP="$CP:$j"; done
  printf '%s' "$CP" > "$Y/cp.txt"
fi

echo "== 4/4 taban"
cd /var/minis/shared/mxrepo
python3 scripts/ozel/yerel-tip-denetim.py --taban

echo "== 5/5 log"
cd /var/minis/shared/mxrepo
python3 scripts/ozel/log.py yaz --kanal "kaynak" \
  --ozet "kurulum: android.jar + $(ls "$Y/jars" 2>/dev/null | wc -l) jar, $(du -sh "$Y" 2>/dev/null | cut -f1)" \
  --seviye OK || true

echo "BITTI. Kullanım: python3 scripts/ozel/yerel-tip-denetim.py"
echo "Kotlin değişmediyse 0 sn'de atlar; değiştiyse ~195 sn."
