#!/usr/bin/env python3
# Переносимая замена «timeout» (на macOS её нет): python3 ../tmo.py СЕКУНДЫ команда...  Код 124 — время вышло.
import subprocess, sys
try: sys.exit(subprocess.run(sys.argv[2:], timeout=float(sys.argv[1])).returncode)
except subprocess.TimeoutExpired: sys.exit(124)
