#!/usr/bin/env python3
"""Записать монитор порта моста (плата Wi-Fi по USB) в файл: python3 tools/bridge-log.py [минут]
Плата при открытии порта не перезапускается. Файл: tools/bridge-serial.log рядом со скриптом."""
import glob, os, sys, time
import serial

minutes = float(sys.argv[1]) if len(sys.argv) > 1 else 5
port = (glob.glob("/dev/cu.usbserial-*") + glob.glob("/dev/cu.wchusbserial*") + glob.glob("/dev/cu.SLAB_USBtoUART*"))[0]
out = os.path.join(os.path.dirname(os.path.abspath(__file__)), "bridge-serial.log")
s = serial.Serial()
s.port, s.baudrate, s.timeout = port, 115200, 0.5
s.dtr = False; s.rts = False          # без перезапуска платы
s.open()
print(f"Пишу {port} → {out}, {minutes:g} мин. Остановить раньше: Ctrl+C", flush=True)
end = time.time() + minutes * 60
with open(out, "w", encoding="utf-8") as f:
    s.write(b"@diag\r\n")
    while time.time() < end:
        line = s.readline().decode(errors="replace").rstrip()
        if line:
            f.write(time.strftime("%H:%M:%S ") + line + "\n"); f.flush()
    s.write(b"@diag\r\n"); time.sleep(1.5)
    for line in s.read(8192).decode(errors="replace").splitlines():
        f.write(time.strftime("%H:%M:%S ") + line + "\n")
print("Готово", flush=True)
