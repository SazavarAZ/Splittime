#!/bin/bash
# Стенд «обработчики приложения»: настоящий код wireResults + ядро приложения, Date() — виртуальное.
cd "$(dirname "$0")"; L=../lab; R=../../../FotoFinish
python3 gen.py >/dev/null || exit 1
awk '/^struct ResultsView/{exit} {print}' $R/Results.swift | grep -v "^import SwiftUI\|^import UIKit" > results_core.swift
awk '/^struct TimingSettingsSection/{exit} {print}' $R/Timing.swift | grep -v "^import SwiftUI" | sed '$d' > timing_core.swift
rm -f run; cp $1 main.swift
clang -c -O1 vclock.c -o vclock.o 2>/dev/null
/opt/swift/usr/bin/swiftc -swift-version 5 -O -o run main.swift $L/shim.swift $L/extra.swift bles_gen.swift $L/settingkey.swift stubs3.swift fake.swift glue_gen.swift \
  results_core.swift timing_core.swift $R/Protocol.swift $R/Commands.swift $R/RaceSession.swift vclock.o 2>&1 | grep -E "error" -A3 | head -40
test -x run || { echo "СБОРКА НЕ УДАЛАСЬ"; exit 1; }
