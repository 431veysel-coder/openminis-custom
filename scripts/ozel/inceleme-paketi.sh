#!/bin/sh
# [2026-12-15] İnceleme paketi — kullanıcı "tüm işlemleri yerelde inceleyebileceğim
# şekilde zip içinde paketle" dedi.
#
# Neden her şey değil: depo 257 MB (git 109 + kaynak 121). İncelemek için
# ikili varlıklar (iOS ikonları, jieba sözlüğü, models-dev kataloğu) gerekmiyor.
# Paket = kaynak kodu + üretilen belgeler + şemalar + kapılar.
set -e
cd /var/minis/shared/mxrepo
OUT=/var/minis/shared/incleme-paketi
rm -rf "$OUT"; mkdir -p "$OUT"

# 1. Kaynak: yalnız Kotlin (ikili varlık yok)
tar czf "$OUT/01-kaynak-kotlin.tar.gz" \
  --exclude='*/build/*' --exclude='*/assets/*' \
  src/android/app/src/main/java src/android/app/src/test

# 2. Kapılar + üreteçler
tar czf "$OUT/02-kapilar.tar.gz" scripts/ozel

# 3. Belgeler (tarama önbelleği hariç — 15 MB, türetilmiş)
tar czf "$OUT/03-belgeler.tar.gz" \
  --exclude='.tarama-onbellek.json' docs

# 4. Kök yapılandırma
tar czf "$OUT/04-yapilandirma.tar.gz" \
  .github/workflows build.gradle.kts settings.gradle.kts \
  gradle.properties README.md 2>/dev/null || true
[ -f src/android/app/build.gradle.kts ] && \
  tar czf "$OUT/05-app-gradle.tar.gz" src/android/app/build.gradle.kts

# 5. Manifest (nerede ne var)
{
  echo "# İnceleme paketi — ne var, nerede"
  echo
  echo "Üretildi: $(date '+%Y-%m-%d %H:%M')"
  echo "Sürüm: $(grep -m1 versionName src/android/app/build.gradle.kts | sed 's/.*"\(.*\)".*/\1/')"
  echo "Commit: $(git log --oneline -1)"
  echo
  echo "## Arşivler"
  for f in "$OUT"/*.tar.gz; do
    echo "- \`$(basename "$f")\` — $(du -h "$f" | cut -f1)"
  done
  echo
  echo "## Nereden başlanır"
  echo "1. \`03-belgeler\` → docs/ozel/kadro-detay.md (her üye, araç, kural)"
  echo "2. \`03-belgeler\` → docs/sema/kurum-semasi.html (tarayıcıda aç)"
  echo "3. \`03-belgeler\` → docs/sema/aile-semasi.html (24 aile, akrabalık)"
  echo "4. \`01-kaynak\` → agent/org/OrgRoster.kt (kadro tek kaynak)"
  echo "5. \`02-kapilar\` → aile.py · cakisma.py · org-sema.py"
} > "$OUT/00-MANIFEST.md"
echo "paket hazır: $OUT"
