# Собрать для Linux: настоящие обработчики строк из FotoFinishApp.swift (wireResults) + статические функции BLEManager.
import re, sys
import os; R=os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../../FotoFinish/')
app=open(R+'FotoFinishApp.swift').read()
a=app.index('        // Живые финиши без номера журнала')
b=app.index('    }\n}\n\nstruct ContentView')
body=app[a:b]
def cut(body, start_marker):
    i=body.index(start_marker)
    # до парной закрывающей скобки замыкания
    j=body.index('{', i); d=0; k=j
    while True:
        if body[k]=='{': d+=1
        elif body[k]=='}':
            d-=1
            if d==0: break
        k+=1
    return body[:i]+body[k+1:]
for m in ['manager.onSharedTraining = {', 'manager.shareURLProvider = {', 'LiveServer.shared.onEdit = {']:
    body=cut(body, m)
open('glue_gen.swift','w').write('''import Foundation
// СГЕНЕРИРОВАНО из FotoFinishApp.swift (wireResults) — не править руками.
struct Glue {
    let ble: FakeLink; let results: ResultsStore; let session: RaceSession; let parallel: ParallelHeat
    init(ble: FakeLink, results: ResultsStore, session: RaceSession) { self.ble = ble; self.results = results; self.session = session; self.parallel = ParallelHeat() }
    func wire() {
        let manager = ble
        let store = results
        let race = session
        let lanes = parallel
'''+body+'''    }
}
''')
ble=open(R+'BLEManager.swift').read()
# статические функции и константы BLEManager, нужные стенду — копируются из исходника при каждой сборке
names=['pultQueueMax','pultListChunk','pultStartList','pultListCommands','pultCourseCommand','maskSecrets','setPasswordCommand','isSettingCommand','versionAtLeast','gateOpen','pultGateWindow','pultSettingsHold']
out=['import Foundation\n// СГЕНЕРИРОВАНО из BLEManager.swift\nextension BLEManager {\n']
for n in names:
    m=re.search(r'\n(    static (?:func|let) '+n+r'\b)', ble)
    if not m: print('нет', n); continue
    s=m.start(1); i=ble.index('\n', s)
    line=ble[s:i]
    if '{' in line and line.count('{')>line.count('}'):
        d=0; k=ble.index('{', s)
        while True:
            if ble[k]=='{': d+=1
            elif ble[k]=='}':
                d-=1
                if d==0: break
            k+=1
        out.append(ble[s:k+1]+'\n')
    else: out.append(line+'\n')
out.append('}\n')
open('bles_gen.swift','w').write(''.join(out))
print('ok')
