#!/bin/sh
# Выпускает урезанные шрифты Material Symbols Rounded только со значками из SfSymbols.kt:
# контурный (FILL 0) и залитый (FILL 1, как ".fill" у SF Symbols). Google Fonts, лицензия Apache 2.0.
set -e
cd "$(dirname "$0")/.."
KT=app/src/main/java/ru/fotofinish/splittime/ui/SfSymbols.kt
NAMES=$(grep -oE 'to "[a-z0-9_]+"' "$KT" | cut -d'"' -f2 | sort -u | paste -sd, -)
fetch() { # $1 — заливка 0/1, $2 — файл
  CSS="https://fonts.googleapis.com/css2?family=Material+Symbols+Rounded:opsz,wght,FILL,GRAD@24,400,$1,0&icon_names=$NAMES"
  # Без браузерного User-Agent Google Fonts отдаёт TTF, а не WOFF2.
  URL=$(curl -fsS -A "Mozilla/4.0" "$CSS" | grep -oE 'https://[^)]+')
  curl -fsS -o "app/src/main/res/font/$2" "$URL"
  echo "$2: $(wc -c < "app/src/main/res/font/$2") байт"
}
fetch 0 material_symbols_rounded.ttf
fetch 1 material_symbols_rounded_filled.ttf
echo "значков: $(echo "$NAMES" | tr ',' '\n' | wc -l)"
