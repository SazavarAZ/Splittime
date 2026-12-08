#!/bin/bash
# Пересобрать .cpp прошивок из текущих .ino проекта
cd "$(dirname "$0")"
ROOT="$(cd ../../.. && pwd)"; P=$ROOT/ESP32-Pult/FotoFinishPult/FotoFinishPult.ino
D=$ROOT/ESP32-TwoBoards/FotoFinishBridgeWiFi
python3 ino2cpp.py pult.cpp $P
python3 ino2cpp.py bridge.cpp $D/FotoFinishBridgeWiFi.ino $D/PultLink.ino
sed -i.bak 's/#include "host.h"/#include "bridge_host.h"/' bridge.cpp
sed -i.bak 's/return select(fd + 1, NULL, \&ws, NULL, \&tv) > 0 \&\& FD_ISSET(fd, \&ws);/(void)ws; (void)tv; return phones[i].client.c \&\& phones[i].client.c->writable;/' bridge.cpp
grep -q 'client.c->writable' bridge.cpp || echo "ВНИМАНИЕ: замена select не применилась"
rm -f bridge.cpp.bak
