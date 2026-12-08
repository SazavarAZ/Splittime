# Мутационная проверка стенда пульта: портим прошивку в одном месте, смотрим, поймают ли прогоны.
import subprocess, sys, os
SRC=os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../../ESP32-Pult')+'/FotoFinishPult/FotoFinishPult.ino'
orig=open(SRC).read()
M=[
 ('финиш первому вместо ближнего по времени', 'if (bestD > MATCH_TOL_MS) idx = 0;', 'idx = 0;'),
 ('допуск финиша 25 мс вместо 2,5 с', 'MATCH_TOL_MS = 2500', 'MATCH_TOL_MS = 25'),
 ('#T сразу с #n (без 0,8 с)', 'armAt = millis() + 800;\n  }\n  cdState = CD_COUNT;', 'armAt = millis() + 1;\n  }\n  cdState = CD_COUNT;'),
 ('не убирать номер из очереди при старте', '      for (int j = i; j < qn - 1; j++) queueArr[j] = queueArr[j + 1];\n      qn--;\n      saveQueue();\n      break;', '      break;'),
 ('повторный старт номера задваивает трассу', '    for (int i = 0; i < cn; i++) if (course[i].bib == bib) {\n      for (int j = i; j < cn - 1; j++) course[j] = course[j + 1];\n      cn--;\n      break;\n    }', ''),
 ('после старта не сбрасывать взвод', '  armed = false;              // следующему', '  // armed = false;              // следующему'),
 ('H не отменяет отсчёт', 'void holdSensor(uint32_t ms) { cancelArming(', 'void holdSensor(uint32_t ms) { return; cancelArming('),
 ('@err моста не отменяет взвод', 'if (cdState != CD_IDLE || armAt || armed) cancelArming', 'if (false) cancelArming'),
 ('без проверки связи в отсчёте', 'if (!bridgeOnline && cdState == CD_COUNT) {', 'if (false && cdState == CD_COUNT) {'),
 ('СТАРТ без подтверждения взвода', 'if (left <= 0 && sensorCmdPending()) {', 'if (false) {'),
 ('убрали первого — взвод остаётся', 'void firstChanged() {\n  if (cdState == CD_COUNT || cdState == CD_GATE) cdState = CD_IDLE;\n  armAt = 0; armed = false;', 'void firstChanged() {\n  if (cdState == CD_COUNT || cdState == CD_GATE) cdState = CD_IDLE;'),
 ('O не убирает из очереди', 'if (b > 0 && queued) {', 'if (false) {'),
 ('события выбрасываются при переполнении', "if (kind == 'C') { if (cmd < 0", "if (true) { if (cmd < 0"),
 ('повтор сообщения не распознаётся', 'if (seenBefore(seq)) return;', ''),
 ('трасса не сохраняется', 'prefs.putString("course", s);', ''),
 ('интервал от старта не соблюдается', 'uint32_t ready = lastStartMs ? lastStartMs + (uint32_t)queueArr[0].sec * 1000 : 0;\n    uint32_t earliest', 'uint32_t ready = 0;\n    uint32_t earliest'),
 ('пустая O стирает трассу', "if (a.indexOf(':') < 0) return;", ''),
 ('W правит не тот результат', 'if (results[i].bib == was) {', 'if (results[i].bib != was) {'),
 ('меню 3 снова без номера', 'if (qn > 0 && !armed) {\n        char n[8];', 'if (false) {\n        char n[8];'),
 ('отмена взвода не сбрасывает взвод в паузе', '  if (cdState == CD_COUNT || cdState == CD_GATE) cdState = CD_IDLE;\n  armAt = 0; armed = false;   // и в паузе', '  if (cdState == CD_COUNT || cdState == CD_GATE) { cdState = CD_IDLE; armAt = 0; armed = false; }   // и в паузе'),
 ('ждём калитку не отменяется настройкой', 'if (cdState == CD_COUNT || cdState == CD_GATE) cdState = CD_IDLE;\n  armAt = 0; armed = false;   // и в паузе', 'if (cdState == CD_COUNT) cdState = CD_IDLE;\n  armAt = 0; armed = false;   // и в паузе'),
 ('очередь при загрузке с повторами', 'bool skip = b == 0;', 'bool skip = false;'),
 ('трасса при загрузке с повторами', 'if (b > 0 && !dup) course[cn++]', 'if (b > 0) course[cn++]'),
 ('старт при неподтверждённой команде ждёт вечно', 'if (-left > 3000) {', 'if (false) {'),
 ('очередь до 59 вместо 60', 'if (bib == 0 || qn >= QMAX) continue;', 'if (bib == 0 || qn >= QMAX - 1) continue;'),
 ('очередь пульта: Q на трассе принимается', '  for (int i = 0; i < cn; i++) if (course[i].bib == bib) { flash("" + String(bib) + " НА ТРАССЕ"); beep(200); return; }', ''),
 ('L: номер на трассе попадает в очередь', '    for (int i = 0; i < cn && !dup; i++) dup = course[i].bib == bib;\n    if (dup) continue;', '    if (dup) continue;'),
 ('сход снимает не того', 'for (int i = 0; i < cn; i++) if (course[i].bib == bib) idx = i;', 'for (int i = 0; i < cn; i++) if (course[i].bib != bib) idx = i;'),
]
only=sys.argv[1:] 
killed=0; tot=0
for name,a,b in M:
    if only and not any(o in name for o in only): continue
    if a not in orig: print('?? не найдено место:', name); continue
    tot+=1
    open(SRC,'w').write(orig.replace(a,b,1))
    try:
        subprocess.run('./mk.sh >/dev/null && g++ -std=c++17 -O1 -w -o mpt pt.cpp && g++ -std=c++17 -O1 -w -o mpt2 pt2.cpp && g++ -std=c++17 -O1 -w -o mtw2 tw2.cpp && g++ -std=c++17 -O1 -w -fpermissive -o mtw6 tw6.cpp', shell=True, check=True)
        out=subprocess.run('python3 ../tmo.py 600 ./mpt 41 15; python3 ../tmo.py 600 ./mpt2 41 12; python3 ../tmo.py 300 ./mtw2 5 12; python3 ../tmo.py 600 ./mtw6 5 3 nvs', shell=True, capture_output=True, text=True).stdout
        caught=[l for l in out.splitlines() if 'нарушений' in l and not l.rstrip().endswith('нарушений 0')]
        if caught: killed+=1; print('убит   ', name, '←', caught[0].split('прогонов')[0].strip())
        else: print('ВЫЖИЛ ', name)
    finally:
        open(SRC,'w').write(orig)
subprocess.run('./mk.sh >/dev/null', shell=True)
print(f'мутантов {tot}, убито {killed}')
