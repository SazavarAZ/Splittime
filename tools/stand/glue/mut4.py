# Раунд 4 мутаций: рой помех + второй оракул — мутант убит и тогда, когда пометок «Проверить» стало заметно больше. Мутационная проверка сквозного стенда: портим код приложения (ядро и обработчики) — ловит ли сквозная тренировка.
import subprocess, sys
import os; R=os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../../FotoFinish/')
M=[
 ('RaceSession.swift','допуск сверки 0,3 с вместо 2,5', 'static let matchTolerance: TimeInterval = 2.5', 'static let matchTolerance: TimeInterval = 0.3'),
 ('RaceSession.swift','повтор строки старта не узнаётся', 'guard !seenStarts.contains(where: { $0.line == key }) else { return false }', ''),
 ('FotoFinishApp.swift','строка старта с номером пульта не заводит спортсмена', '} else if !session.hasWaitingStarter, !session.gateArmedForNobody, let number', '} else if false, let number'),
 ('FotoFinishApp.swift','повтор финиша пульта не отсеивается', 'if seenPultFinishes.contains(where: { $0.key == key }) { return }', ''),
 ('FotoFinishApp.swift','старт из журнала не учитывается', 'if rec.isNew, let date = rec.date, journalStart(rec.text, date, rec.athlete) { return false }', 'if rec.isNew, rec.date != nil, false { return false }'),
 ('FotoFinishApp.swift','запоздавшая пачка не разбирается', 'let runTime, let late = session.lateFinisher(runTime: runTime, at: arrived) {', 'let runTime, false, let late = session.lateFinisher(runTime: runTime, at: arrived) {'),
 ('FotoFinishApp.swift','финишировавший не снимается с трассы', '                else { session.finished(fromQueue, at: saved.date) }\n            } else if !parallel', '                else { }\n            } else if !parallel'),
 ('FotoFinishApp.swift','слияние трассы пульта без проверки результата', 'results.items.prefix(200).contains { $0.athlete == bib && $0.date >= since }', 'false'),
 ('FotoFinishApp.swift','запись журнала не сверяется с живой', 'if results.attachBridgeSeq(rec.seq, text: rec.text, near: when) { return false }', ''),
 ('FotoFinishApp.swift','номер пульта вместо времени старта', 'if match.byTime, let phoneBib = match.bib {', 'if false, let phoneBib = match.bib {'),
 ('Timing.swift','журнал моста снова учит часы датчика', 'crossing(line: String, receivedAt: Date, learn: Bool = true) -> Date {', 'crossing(line: String, receivedAt: Date, learn _: Bool = true) -> Date { let learn = true;'),
 ('Timing.swift','нет восстановления после неверного сдвига', 'guard lateRun.count >= 2, spread >= Self.runSpread', 'guard false, spread >= Self.runSpread'),
 ('Timing.swift','опоздание строки старта не исправляется', 'if !learn { return late > Self.lateAfter ? expected : receivedAt }', 'if !learn || true { return receivedAt }'),
 ('Protocol.swift','отметка моста @ts не учитывается', 'guard let p = pending else { return 0 }', 'guard let p = pending, false else { return 0 }'),
 ('RaceSession.swift','поздние строки без нижней границы 30 с', ' && $0.at >= now.addingTimeInterval(-Self.lateLineMax)', ''),
]
import re
def flags(out): return sum(int(m.group(1))+int(m.group(2)) for m in re.finditer(r'с пометкой (\d+)\).*?чужой с пометкой (\d+)', out))
only=sys.argv[1:]; killed=0; tot=0
subprocess.run('./build.sh e2e.swift', shell=True, capture_output=True)
b0=''
for args in ['3 6 "рой П" 0 20', '3 6 "рой Т" 0 10', '6 6 "мост без отметок"']:
    b0+=subprocess.run(f'python3 ../tmo.py 900 ./run {args}', shell=True, capture_output=True, text=True).stdout
base=flags(b0); print('без мутаций: пометок', base, '; красных', sum(l.startswith('!!') for l in b0.splitlines()))
for f,name,a,b in M:
    if only and not any(o in name for o in only): continue
    src=open(R+f).read()
    if a not in src: print('?? не найдено:', name); continue
    tot+=1; open(R+f,'w').write(src.replace(a,b,1))
    try:
        r=subprocess.run('./build.sh e2e.swift', shell=True, capture_output=True, text=True)
        if 'СБОРКА НЕ УДАЛАСЬ' in r.stdout: print('не собрался:', name, r.stdout[:300]); continue
        out=''
        for args in ['3 6 "рой П" 0 20', '3 6 "рой Т" 0 10', '6 6 "мост без отметок"']:
            out+=subprocess.run(f'python3 ../tmo.py 900 ./run {args}', shell=True, capture_output=True, text=True).stdout
        bad=[l for l in out.splitlines() if l.startswith('!!')]
        fl=flags(out)
        if bad: killed+=1; print('убит   ', name, '←', bad[0][3:60])
        elif fl > base*1.15+5: killed+=1; print(f'убит    {name} ← пометок «Проверить» {fl} вместо {base} (качество хуже)')
        else: print(f'ВЫЖИЛ  {name} (пометок {fl}, без мутации {base})')
    finally: open(R+f,'w').write(src)
subprocess.run('./build.sh e2e.swift', shell=True, capture_output=True)
print(f'мутантов {tot}, убито {killed}')
