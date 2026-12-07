#!/usr/bin/env python3
"""Автотест моста на двух платах (плата Б по USB, плата А и датчик подключены).

Запуск:  python3 tools/bridge-test.py [/dev/cu.usbserial-110] [--minutes 3] [--quiet]
--quiet — без команд датчику (ночью: датчик пищит на каждую команду).

Что проверяет:
  1. Загрузка: версия «две платы», сеть SplitTimeSBL, пароль сети не печатается, журнал читается,
     плата А отвечает по проводу, датчик на связи.
  2. Служебные команды моста: @ver @diag @status @help @wifi @loginfo @bat @pult @ping.
  3. Правила: короткий пароль, @factory без force, @share, неизвестная команда.
  4. Датчик через обе платы (Б → провод → А → радио → датчик → обратно): #v, #e, ?z.
  5. Команда от платы Б к плате А: @linkreset — плата А перезапускается (sboots растёт) и возвращается.
  6. Перезагрузка моста: журнал не теряется.
  7. Устойчивость: N минут — память не утекает, обрывов нет, цикл не тормозит.
Ничего не меняет в настройках моста (пароль, сеть, журнал остаются как были).
"""
import re, sys, time
import serial

PORT = next((a for a in sys.argv[1:] if a.startswith("/dev/")), "/dev/cu.usbserial-110")
MINUTES = float(sys.argv[sys.argv.index("--minutes") + 1]) if "--minutes" in sys.argv else 3
QUIET = "--quiet" in sys.argv

results = []
def check(name, ok, detail=""):
    results.append((name, bool(ok), detail))
    print(("PASS " if ok else "FAIL ") + name + (f" — {detail}" if detail else ""), flush=True)

s = serial.Serial(PORT, 115200, timeout=0.2)

def read_for(sec):
    out, t = b"", time.time()
    while time.time() - t < sec:
        out += s.read(4096)
    return out.decode(errors="replace")

def cmd(c, wait=1.5):
    s.reset_input_buffer()
    s.write((c + "\r\n").encode())
    return read_for(wait)

def reset_board(wait=12):
    s.setDTR(False); s.setRTS(True); time.sleep(0.1); s.setRTS(False)
    return read_for(wait)

def diag():
    t = cmd("@diag")
    m = re.search(r"@ok diag (.*)", t)
    if not m: return {}
    words = m.group(1).split()
    d = {}
    for i in range(0, len(words) - 1):
        if re.fullmatch(r"[a-z]+", words[i]): d.setdefault(words[i], words[i + 1])
    return d

def num(v, default=-1):
    try: return int(str(v).split("/")[0])
    except Exception: return default

# 1. Загрузка
boot = reset_board(14)
check("загрузка: прошивка «две платы»", "две платы" in boot and "FotoFinishBridge" in boot)
check("загрузка: сеть SplitTimeSBL", "ap SplitTimeSBL" in boot, re.search(r"Wi-Fi: ap [^\n]*", boot).group(0) if "Wi-Fi: ap" in boot else "")
check("загрузка: пароль сети не печатается", "skiliberty" not in boot and "не показываю" in boot)
m = re.search(r"Журнал результатов: записей (\d+)", boot)
log_before = int(m.group(1)) if m else -1
check("загрузка: журнал читается", m is not None, f"записей {log_before}")
check("загрузка: плата А отвечает по проводу", "на проводе, отвечает" in boot)
check("загрузка: датчик на связи", "Датчик: на связи" in boot)

# 2. Служебные команды
check("@ver", "@ok ver" in cmd("@ver"))
d = diag()
check("@diag: две платы", d.get("boards") == "2", str(d))
check("@diag: провод к плате А (link 1)", d.get("link") == "1")
check("@diag: датчик (sensor 1)", d.get("sensor") == "1")
check("@diag: свободной памяти > 100 КБ", num(d.get("heap")) > 100_000, d.get("heap", ""))
check("@status", "@state" in cmd("@status"))
check("@help", "@help" in cmd("@help"))
check("@wifi", "@wifi ap SplitTimeSBL" in cmd("@wifi"))
check("@loginfo", re.search(r"@log", cmd("@loginfo")) is not None)
check("@bat", "@bat" in cmd("@bat"))
check("@pult", "@pult" in cmd("@pult"))
check("@ping", "@pong" in cmd("@ping"))

# 3. Правила (ничего не меняют)
check("@setpass: короткий пароль отклонён", "не короче" in cmd("@setpass abc"))
check("@factory без force — отказ", "@err" in cmd("@factory"))
check("@share: адрес принят", "@ok shared" in cmd("@share http://192.168.4.99:8080/session.json?k=test"))
check("@share: не http — отказ", "@err" in cmd("@share ftp://x"))
check("@share: снят", "@ok shared" in cmd("@share"))
check("неизвестная команда — ошибка", "@err" in cmd("@nosuchcommand"))

# 4. Датчик через обе платы
if QUIET:
    print("SKIP датчик: тихий режим (--quiet)")
else:
    v = cmd("#v", 4)
    check("датчик: версия (#v) через провод Б→А и радио", re.search(r"ver\s*=", v, re.I) is not None, v.strip().splitlines()[-1] if v.strip() else "нет ответа")
    e = cmd("#e", 4)
    check("датчик: заряд (#e)", re.search(r"vbat|\d\.\d\d", e, re.I) is not None, e.strip().splitlines()[-1] if e.strip() else "нет ответа")
    z = cmd("?z", 4)
    check("датчик: настройки (?z)", "z:" in z.lower() or "ver=" in z.lower(), z.strip().splitlines()[-1][:80] if z.strip() else "нет ответа")

# 5. Команда от платы Б к плате А
before = num(diag().get("sboots"), 0)
lr = cmd("@linkreset", 2)
check("@linkreset принят", "перезапускается" in lr or "@ok" in lr, lr.strip().splitlines()[-1] if lr.strip() else "")
back, after = False, before
for _ in range(20):
    time.sleep(1.5)
    dd = diag()
    after = num(dd.get("sboots"), before)
    if dd.get("link") == "1" and after > before:
        back = True
        break
check("плата А перезапустилась по команде с платы Б (sboots растёт)", after > before, f"sboots {before} → {after}")
check("плата А вернулась на связь после перезапуска", back)

# 6. Перезагрузка моста: журнал цел
boot2 = reset_board(14)
m2 = re.search(r"Журнал результатов: записей (\d+)", boot2)
check("перезагрузка: журнал не потерян", m2 is not None and int(m2.group(1)) >= log_before,
      f"{log_before} → {m2.group(1) if m2 else '?'}")

# 7. Устойчивость
heaps, drops, loopmax, sboots0 = [], [], [], None
end = time.time() + MINUTES * 60
while time.time() < end:
    dd = diag()
    if dd:
        heaps.append(num(dd.get("heap"))); drops.append(num(dd.get("drops"), 0)); loopmax.append(num(dd.get("loopmax"), 0))
        sboots0 = sboots0 if sboots0 is not None else num(dd.get("sboots"), 0)
        last_sboots = num(dd.get("sboots"), 0)
    time.sleep(20)
if heaps:
    check(f"устойчивость {MINUTES:g} мин: память не утекает", min(heaps) > max(heaps) - 20_000, f"{min(heaps)}–{max(heaps)}")
    check(f"устойчивость: обрывов датчика нет", max(drops) == 0, f"drops {max(drops)}")
    check(f"устойчивость: цикл не тормозит (loopmax < 250 мс)", max(loopmax) < 250, f"max {max(loopmax)} мс")
    check(f"устойчивость: плата А не перезапускалась сама", last_sboots == sboots0, f"sboots {sboots0} → {last_sboots}")
else:
    check("устойчивость: @diag отвечает", False)

ok = sum(1 for _, o, _ in results if o)
print(f"\nИТОГ: {ok} из {len(results)} проверок прошли")
sys.exit(0 if ok == len(results) else 1)
