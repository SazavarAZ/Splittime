#!/bin/bash
# Миры со старыми прошивками из истории git: мост 2.7/2.8 и пульт 2.1 (то, что может стоять на платах).
cd "$(dirname "$0")"; ROOT="$(cd ../../.. && pwd)"; mkdir -p old
g() { git -C "$ROOT" show "$1:$2"; }
g 0a23b2c ESP32-Pult/FotoFinishPult/FotoFinishPult.ino > old/p21.ino
g 0a23b2c ESP32-TwoBoards/FotoFinishBridgeWiFi/FotoFinishBridgeWiFi.ino > old/b27.ino; g 0a23b2c ESP32-TwoBoards/FotoFinishBridgeWiFi/PultLink.ino > old/b27link.ino
g d4f5fbc ESP32-TwoBoards/FotoFinishBridgeWiFi/FotoFinishBridgeWiFi.ino > old/b28.ino; g d4f5fbc ESP32-TwoBoards/FotoFinishBridgeWiFi/PultLink.ino > old/b28link.ino
python3 ino2cpp.py pult21.cpp old/p21.ino; python3 ino2cpp.py bridge27.cpp old/b27.ino old/b27link.ino; python3 ino2cpp.py bridge28.cpp old/b28.ino old/b28link.ino
for f in bridge27.cpp bridge28.cpp; do sed -i.bak 's/#include "host.h"/#include "bridge_host.h"/; s/return select(fd + 1, NULL, \&ws, NULL, \&tv) > 0 \&\& FD_ISSET(fd, \&ws);/(void)ws; (void)tv; return phones[i].client.c \&\& phones[i].client.c->writable;/' $f; rm -f $f.bak; done
./mk.sh
for v in "bridge27.cpp pult21.cpp s27_21" "bridge28.cpp pult21.cpp s28_21" "bridge27.cpp pult.cpp s27_22" "bridge.cpp pult21.cpp s29_21" "bridge.cpp pult.cpp srv"; do
  set -- $v; g++ -std=c++17 -O1 -w -DBRIDGE_SRC="\"$1\"" -DPULT_SRC="\"$2\"" -o $3 srv.cpp; done
echo "собрано: srv (новые), s27_21, s28_21, s27_22, s29_21 — запуск: cd ../glue && SRV=s27_21 ./run 6 8"
