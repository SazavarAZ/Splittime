// Сервер мира для стенда приложения: мост + пульт + датчик + спортсмены; телефон — снаружи (stdin/stdout).
#include "world.h"
#include <iostream>
static std::string stamp(uint32_t ms) { char b[64]; uint32_t s = 36000 + ms / 1000; snprintf(b, 64, "26/12/08 %02u-%02u-%02u", s / 3600 % 24, s / 60 % 60, s % 60); return b; }
static int g_resFmt = 0;
static std::string fin(uint32_t cs) { if (g_resFmt) { char b[40]; snprintf(b, 40, "Res: %02u:%02u:%02u:%02u", cs / 360000, cs / 6000 % 60, cs / 100 % 60, cs % 100); return b; } char b[40]; snprintf(b, 40, "Fin: %02u-%02u-%02u-%02u", cs / 360000, cs / 6000 % 60, cs / 100 % 60, cs % 100); return b; }
struct Rider { int bib; uint32_t cross; uint32_t rtCs; bool dnf; bool started; bool finished; };
int main(int argc, char** argv) {
  uint64_t seed = argc > 1 ? atoll(argv[1]) : 1; rng.seed(seed);
  int stallP = argc > 2 ? atoi(argv[2]) : 0;      // 1/N за секунду: у телефона пропадает Wi-Fi
  int radioP = argc > 3 ? atoi(argv[3]) : 0;      // 1/N за секунду: пульт теряет связь с мостом
  int rebootP = argc > 4 ? atoi(argv[4]) : 0;     // 1/N за секунду: мост перезагружается
  int dnfP = argc > 5 ? atoi(argv[5]) : 0;        // 1/N: спортсмен сходит
  int rtMin = argc > 6 ? atoi(argv[6]) : 25, rtMax = argc > 7 ? atoi(argv[7]) : 75;   // время заезда, с
  int pultRebootP = argc > 8 ? atoi(argv[8]) : 0;  // 1/N за секунду: пульт перезагружается
  int sensorLossP = argc > 9 ? atoi(argv[9]) : 0;  // 1/N за секунду: плата датчика теряет датчик на 3–20 с
  uint32_t sensorBack = 0;
  int jitterP = argc > 10 ? atoi(argv[10]) : 0;   // 1/N за секунду: рывок Wi-Fi телефона 0,3–4 с (строки приходят пачкой)
  uint32_t jitterUntil = 0;
  int resFmt = argc > 11 ? atoi(argv[11]) : 0;     // 1 — датчик 3.3 пишет «Res: 00:00:31:48»
  int fixedRt = argc > 12 ? atoi(argv[12]) : 0;    // >0 — у всех одинаковое время заезда (сотые)
  int noPult = argc > 13 ? atoi(argv[13]) : 0;     // 1 — старты с телефона (#n, #T), пульта нет
  g_resFmt = resFmt;
  bootWorld(true, !noPult); phones.clear();
  Phone* ph = new Phone(); ph->pings = true; phones.push_back(ph); ph->connect(0x0204A8C0);
  std::vector<Rider> riders; std::map<int, uint32_t> gateAt; std::map<int, uint32_t> wentAt; size_t seenG = 0;
  uint32_t stallUntil = 0, radioUntil = 0, reconnectAt = 0; uint32_t lastSec = g_ms / 1000;
  std::string cmd; bool noNew = false; int called = 0;
  while (std::getline(std::cin, cmd)) {
    if (cmd.rfind("P ", 0) == 0) {
      // старт с телефона: судья вызывает спортсмена, чей номер нажал, — он и стоит в калитке, дошла команда до датчика или нет
      if (noPult && cmd.rfind("P #n", 0) == 0) called = atoi(cmd.c_str() + 4);
      if (ph->c && ph->c->open) ph->send(cmd.substr(2)); continue; }
    if (cmd == "Q") {
      for (auto& r : riders) printf("R %d %u %u %d %d %d\n", r.bib, r.cross, r.rtCs, r.dnf, r.started, r.finished);
      printf("E %u\n", g_ms); fflush(stdout); continue;
    }
    if (cmd == "H") { stallP = radioP = rebootP = pultRebootP = sensorLossP = jitterP = 0; jitterUntil = 1; sensorBack = 1; stallUntil = 1; radioUntil = 1; noNew = true; continue; }
    if (cmd.rfind("T ", 0) != 0) break;
    uint32_t end = g_ms + atoi(cmd.c_str() + 2);
    while ((int32_t)(end - g_ms) > 0) {
      tick();
      // спортсмены: сигнал СТАРТ пульта → через 0,3–2,5 с открывают калитку
      g_dev = &pd;
      // старт с телефона: датчик взвели (#T) — спортсмен уходит через 1–6 с
      static bool prevArmed = false;
      if (noPult && !noNew && SB.armed && !prevArmed && called > 0 && !gateAt.count(called) && !wentAt.count(called)) gateAt[called] = g_ms + 1000 + R(5000);
      prevArmed = SB.armed;
      // новый сигнал «СТАРТ» (переход отсчёт → ждём калитку) — спортсмен уходит один раз на сигнал
      static int prevCd = 0;
      if (!noNew && pfw::cdState == pfw::CD_GATE && prevCd != pfw::CD_GATE && pfw::qn > 0) gateAt[pfw::queueArr[0].bib] = g_ms + 300 + R(2200);
      prevCd = pfw::cdState;
      g_dev = &bd;
      for (auto it = gateAt.begin(); it != gateAt.end();) {
        if ((int32_t)(g_ms - it->second) >= 0) {
          Rider r{it->first, g_ms, (uint32_t)(fixedRt ? fixedRt : rtMin * 100 + R((rtMax - rtMin) * 100)), dnfP && R(dnfP) == 0, SB.armed && SB.linked, false};
          if (!SB.armed && getenv("WHY")) { fprintf(stderr, "№ %d ушёл без взвода t=%u радио %d мост_у_пульта %d датчик_у_пульта %d; датчику:", it->first, g_ms, airUp, (g_dev = &pd, pfw::bridgeOnline), pfw::sensorConnected); g_dev = &bd; for (size_t k = SB.cmds.size() > 5 ? SB.cmds.size() - 5 : 0; k < SB.cmds.size(); k++) fprintf(stderr, " %s", SB.cmds[k].c_str()); fprintf(stderr, "\n"); }
          if (SB.armed && SB.linked) { char b[80]; snprintf(b, 80, "Start %d: %s", SB.num, stamp(g_ms).c_str()); SB.line(b); SB.armed = false; }
          riders.push_back(r); wentAt[it->first] = g_ms; it = gateAt.erase(it);
        } else ++it;
      }
      for (auto& r : riders) if (r.started && !r.dnf && !r.finished && g_ms - r.cross >= r.rtCs * 10) { SB.line(fin(r.rtCs)); r.finished = true; }
      // помехи — раз в секунду
      if (g_ms / 1000 != lastSec) { lastSec = g_ms / 1000;
        if (stallP && !stallUntil && R(stallP) == 0 && ph->c) { stallUntil = g_ms + 5000 + R(40000); ph->c->writable = false; ph->pings = false; }
        if (radioP && !radioUntil && R(radioP) == 0) { radioUntil = g_ms + 3000 + R(30000); airUp = false; }
        if (pultRebootP && R(pultRebootP) == 0) { g_dev = &pd; uint32_t keep = g_ms; pfw::haveBridge = false; pfw::bridgeOnline = false; pfw::setup(); g_ms = keep; g_dev = &bd; }
        if (jitterP && !jitterUntil && !stallUntil && R(jitterP) == 0 && ph->c) { jitterUntil = g_ms + 300 + R(3700); ph->c->writable = false; }
        if (sensorLossP && !sensorBack && R(sensorLossP) == 0) { SB.linked = false; sensorBack = g_ms + 3000 + R(17000); }
        if (rebootP && R(rebootP) == 0) { g_dev = &bd; uint32_t keep = g_ms; bfw::setup(); g_ms = keep; if (ph->c) ph->c->open = false; }
      }
      if (jitterUntil && (int32_t)(g_ms - jitterUntil) >= 0) { jitterUntil = 0; if (ph->c && !stallUntil) ph->c->writable = true; }
      if (sensorBack && (int32_t)(g_ms - sensorBack) >= 0) { sensorBack = 0; SB.linked = true; }
      if (stallUntil && (int32_t)(g_ms - stallUntil) >= 0) { stallUntil = 0; if (ph->c) { ph->c->writable = true; ph->pings = true; } }
      if (radioUntil && (int32_t)(g_ms - radioUntil) >= 0) { radioUntil = 0; airUp = true; }
      // телефон: соединение закрыто — приложение подключается снова через 2 с
      if (ph->c && !ph->c->open && !reconnectAt) reconnectAt = g_ms + 2000;
      if (reconnectAt && (int32_t)(g_ms - reconnectAt) >= 0) { reconnectAt = 0; ph->pump(); for (; ph->read < ph->lines.size(); ph->read++) printf("L %s\n", ph->lines[ph->read].c_str());
        Phone* n = new Phone(); phones = {n}; ph = n; ph->connect(0x0204A8C0); printf("C\n"); }
    }
    for (; ph->read < ph->lines.size(); ph->read++) printf("L %s\n", ph->lines[ph->read].c_str());
    printf("E %u\n", g_ms); fflush(stdout);
  }
}
