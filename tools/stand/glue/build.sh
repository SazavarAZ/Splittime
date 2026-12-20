#!/bin/bash
# Стенд «обработчики приложения»: настоящий код wireResults + ядро приложения, Date() — виртуальное.
# Работает на Linux и macOS (Xcode или Command Line Tools). ./build.sh e2e.swift → ./run
cd "$(dirname "$0")"; L=../lab; R=../../../FotoFinish
SWIFTC=${SWIFTC:-$(command -v swiftc || echo /opt/swift/usr/bin/swiftc)}
python3 gen.py >/dev/null || exit 1
rm -rf gen; mkdir gen
awk '/^struct ResultsView/{exit} {print}' $R/Results.swift | grep -v "^import SwiftUI\|^import UIKit" > gen/results_core.swift
awk '/^struct TimingSettingsSection/{exit} {print}' $R/Timing.swift | grep -v "^import SwiftUI" | sed '$d' > gen/timing_core.swift
cp $R/Protocol.swift $R/Commands.swift $R/RaceSession.swift $L/shim.swift $L/extra.swift $L/settingkey.swift \
   bles_gen.swift stubs3.swift fake.swift glue_gen.swift gen/
cp "$1" gen/main.swift
# Судейские правила без экранов (калитка, «не в зачёт», дорожки) — из RaceJudgement.swift до «Проверки луча».
awk '/^final class BeamCheck/{exit} {print}' $R/RaceJudgement.swift | grep -v '^import SwiftUI\|^import AudioToolbox' > gen/judgement_core.swift
# Виртуальные часы: каждое «Date()» (текущий момент) — vnow(); остальные конструкторы Date не трогаются.
python3 - <<'PY'
import glob, re
for f in glob.glob('gen/*.swift'):
    s = open(f, encoding='utf-8').read()
    open(f, 'w', encoding='utf-8').write(re.sub(r'\bDate\(\)', 'vnow()', s))
PY
cp vtime.swift gen/
rm -f run
"$SWIFTC" -swift-version 5 -O -o run gen/*.swift 2>&1 | grep -E "error" -A3 | head -40
test -x run || { echo "СБОРКА НЕ УДАЛАСЬ"; exit 1; }
