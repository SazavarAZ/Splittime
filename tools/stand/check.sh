#!/bin/bash
# Проверка «СплитТайм SBL» одной командой — macOS (терминал Cursor или «Терминал») и Linux.
#
#   tools/stand/check.sh          быстро: ~5–15 минут
#   tools/stand/check.sh полно    подробно: ~30–90 минут
#
# Нужно: Xcode или Command Line Tools (clang++, swiftc, python3) — на Mac больше ничего ставить не надо.
# Проект не меняется: всё собранное — в tools/stand (fw/bin, glue/gen), временные файлы — во временной папке,
# она удаляется в конце. Подробный журнал — tools/stand/check-log.txt.
# Код выхода 0 — всё зелёное (кроме известных пределов, они перечислены в конце), иначе 1.

set -u
cd "$(dirname "$0")" || exit 1
ST=$(pwd)
MODE=${1:-быстро}
case "$MODE" in быстро|quick) Q=1 ;; полно|full) Q=0 ;; *) echo "режим: быстро или полно"; exit 2 ;; esac

CXX=${CXX:-$(command -v clang++ || command -v g++)}
SWIFTC=${SWIFTC:-$(command -v swiftc || echo /opt/swift/usr/bin/swiftc)}
LOG=$ST/check-log.txt; : > "$LOG"
TMP=$(mktemp -d); export TMPDIR=$TMP
trap 'rm -rf "$TMP"; [ "$(uname)" = Darwin ] && defaults delete splittime-stand >/dev/null 2>&1' EXIT
export ASAN_OPTIONS=detect_leaks=0 UBSAN_OPTIONS=print_stacktrace=1
SAN="-fsanitize=address,undefined -fno-omit-frame-pointer"
# Санитайзеры: на Mac их даёт clang из Xcode; на Linux у clang их библиотек может не быть — тогда g++.
SANCXX=""
for c in "$CXX" g++ clang++; do
  command -v "$c" >/dev/null 2>&1 || continue
  if echo 'int main(){return 0;}' | "$c" -x c++ $SAN -o "$TMP/san-test" - >/dev/null 2>&1; then SANCXX=$c; break; fi
done
NCPU=$( (sysctl -n hw.ncpu || nproc) 2>/dev/null || echo 2)

GREEN=0; REDS=(); KNOWN=()
say() { echo "$*" | tee -a "$LOG"; }
t0=$(date +%s)
el() { echo "$(( ($(date +%s) - t0) / 60 )) мин $(( ($(date +%s) - t0) % 60 )) с"; }

# Пройти шаг: имя, команда. Красный — код выхода не 0 или в выводе нарушение, «!!», ошибка санитайзера.
step() {
  local name="$1"; shift
  local out rc
  out=$("$@" 2>&1); rc=$?
  { echo "===== $name"; echo "$out"; } >> "$LOG"
  local bad
  # «[до правки]» — контрольный прогон старого поведения: красный там ожидаем.
  local known_here
  known_here=$(echo "$out" | grep -E '\[до правки\].*нарушений [1-9]' | sed -E 's/ +прогонов.*//; s/^ *//')
  [ -n "$known_here" ] && while IFS= read -r k; do KNOWN+=("$k"); done <<< "$known_here"
  bad=$(echo "$out" | grep -vF '[до правки]' | grep -E 'нарушений [1-9]|НАРУШЕНИЕ|ERROR: AddressSanitizer|runtime error:|СБОРКА НЕ УДАЛАСЬ' | head -3)
  if [ $rc -ne 0 ] && [ -z "$bad" ]; then bad="код выхода $rc"; fi
  if [ -n "$bad" ]; then REDS+=("$name: $(echo "$bad" | head -1 | cut -c1-160)"); say "  ✗ $name"; else GREEN=$((GREEN + 1)); say "  ✓ $name"; fi
}

# Сквозные прогоны: «!!» в известных пределах не красное (см. README стенда).
KNOWN_RE='датчик пропадает у моста|\[до правки\]|прыгают на час'
e2e() {
  local name="$1"; shift
  local out
  out=$(cd "$ST/glue" && ./splittime-stand "$@" 2>&1)
  { echo "===== $name"; echo "$out"; } >> "$LOG"
  local total red known
  total=$(echo "$out" | grep -cE '^(ok|!!) ')
  red=$(echo "$out" | grep -E '^!! ' | grep -vE "$KNOWN_RE")
  known=$(echo "$out" | grep -E '^!! ' | grep -E "$KNOWN_RE" | sed -E 's/^!! *//; s/ +финишей.*//; s/ +совпало.*//')
  [ -n "$known" ] && while IFS= read -r k; do KNOWN+=("$k"); done <<< "$known"
  if [ "$total" -eq 0 ]; then REDS+=("$name: прогон не дал результатов"); say "  ✗ $name"
  elif [ -n "$red" ]; then
    while IFS= read -r r; do REDS+=("$name: $(echo "$r" | cut -c4-200)"); done <<< "$red"
    say "  ✗ $name ($(echo "$red" | wc -l | tr -d ' ') из $total)"
    echo "$out" | grep -E '^  ' | head -6 | sed 's/^/      /' | tee -a "$LOG"
  else GREEN=$((GREEN + 1)); say "  ✓ $name ($total сценариев)"; fi
}

say "СплитТайм: проверка на стенде, режим «$MODE» — $(date '+%d.%m.%Y %H:%M')"
say "Компьютер: $(uname -sm), ядер $NCPU"
for t in "$CXX" "$SWIFTC" python3; do
  if ! command -v "$t" >/dev/null 2>&1 && [ ! -x "$t" ]; then
    say "Нет $t. На Mac: установите Xcode или выполните «xcode-select --install»."; exit 2
  fi
done
say "C++: $("$CXX" --version 2>&1 | head -1)"
say "Swift: $("$SWIFTC" --version 2>&1 | grep -m1 -i 'swift')"

# ---------- 1. Прошивки пульта и моста (настоящие .ino) ----------
say ""; say "1. Сборка прошивок для стенда ($(el))"
( cd fw && ./mk.sh ) >> "$LOG" 2>&1 || { say "  ✗ перевод .ino в C++ не удался — см. check-log.txt"; exit 1; }
mkdir -p fw/bin
build() {  # имя файла, выход, флаги[, компилятор]
  ( cd fw && "${4:-$CXX}" -std=c++17 -O1 -w $3 -o "$2" "$1.cpp" ) >> "$LOG" 2>&1 || echo "$1" >> "$TMP/build-failed"
}
jobs_run=0
for t in pt pt2 tw tw2 tw4 tw5 tw6 kf kf2; do build $t bin/$t ""; done &
if [ -n "$SANCXX" ]; then
  build fz bin/fz-san "$SAN" "$SANCXX" &
  build tw3 bin/tw3-san "$SAN" "$SANCXX" &
else
  say "  (санитайзеры недоступны — мусор на входы пойдёт без них)"
  build fz bin/fz-san "" &
  build tw3 bin/tw3-san "" &
fi
build srv srv "" &
wait
if [ -s "$TMP/build-failed" ]; then say "  ✗ не собрались: $(tr '\n' ' ' < "$TMP/build-failed") — см. check-log.txt"; REDS+=("сборка прошивок: $(tr '\n' ' ' < "$TMP/build-failed")"); fi

say ""; say "2. Прошивки: сценарии, мусор на входы, клавиатура пульта ($(el))"
B="$ST/fw/bin"
if [ $Q = 1 ]; then n=1; else n=5; fi
step "пульт: очередь, взвод, финиш, обрывы, перезагрузки"     "$B/pt" 7 $((60 * n))
step "пульт: полная очередь радио, снятие взведённого"         "$B/pt2" 3 $((60 * n))
step "мост: журнал, роли, пароли"                              "$B/tw" 5 $((10 * n))
step "мост + пульт: команды телефона в отсчёт"                 "$B/tw2" 5 $((10 * n))
step "мост + пульт: мусор на всех входах (санитайзеры)"        "$B/tw3-san" 77 $((40 * n)) fuzz
step "контракт команд приложение → мост"                       "$B/tw4"
step "мост: смена файла журнала, подбор пароля"                "$B/tw5" 5 $((2 * n))
step "мост + пульт: испорченная память, 3 часа работы"         "$B/tw6" 5 $((2 * n))
step "пульт: мусор (санитайзеры)"                              "$B/fz-san" 3 $((100 * n))
step "пульт: клавиатура и меню вслепую"                        "$B/kf" 11 $((30 * n))
step "пульт: доставка стартов в приложение"                    "$B/kf2" 101 $((30 * n))
step "пульт: перезагрузки в любой момент"                      env REBOOT=1 NOGRACE=1 "$B/kf2" 102 $((30 * n))

# ---------- 2. Приложение: настоящие обработчики + мост + пульт ----------
say ""; say "3. Сборка обработчиков приложения (Swift, 1–3 мин) ($(el))"
if ( cd glue && ./build.sh e2e.swift ) >> "$LOG" 2>&1 && [ -x glue/run ]; then
  cp glue/run glue/splittime-stand
  say "  ✓ собрано"
  say ""; say "4. Сквозные тренировки: приложение + мост + пульт + датчик ($(el))"
  if [ $Q = 1 ]; then
    e2e "сценарии из списка"            4 6
    e2e "рой: смеси помех, пульт"       3 6 "рой П" 0 20
    e2e "рой: смеси помех, телефон"     3 6 "рой Т" 0 10
    e2e "метаморфная проверка"          2 5 "метаморф"
  else
    e2e "сценарии из списка"            8 10
    e2e "рой: смеси помех, пульт"       6 6 "рой П" 0 40
    e2e "рой: смеси помех, телефон"     6 6 "рой Т" 0 20
    e2e "метаморфная проверка"          4 5 "метаморф"
  fi
  rm -f glue/splittime-stand
else
  say "  ✗ сборка не удалась — первые ошибки:"; grep -m5 'error' "$LOG" | sed 's/^/      /' | tee -a /dev/null
  REDS+=("сборка обработчиков приложения (Swift)")
fi

# ---------- Итог ----------
say ""; say "ИТОГ за $(el): зелёных шагов $GREEN, красных ${#REDS[@]}"
if [ ${#KNOWN[@]} -gt 0 ]; then
  say "Известные пределы (не ошибки программы, ожидаемо красные):"
  printf '%s\n' "${KNOWN[@]}" | sort -u | sed 's/^/  • /' | tee -a "$LOG"
fi
if [ ${#REDS[@]} -gt 0 ]; then
  say "КРАСНОЕ — пришлите Claude этот список и файл tools/stand/check-log.txt:"
  printf '  • %s\n' "${REDS[@]}" | tee -a "$LOG"
  exit 1
fi
say "Всё зелёное."
exit 0
