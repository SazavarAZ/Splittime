#include <deque>
// Прогоны пульта: настоящая прошивка FotoFinishPult.ino на поддельном мосту.
#include "pultsim.h"
#include <sstream>
static std::vector<std::string> words(const std::string& s) { std::istringstream is(s); std::vector<std::string> w; std::string x; while (is >> x) w.push_back(x); return w; }
// Копия очереди и трассы на телефоне — как PultState.apply в приложении + собственные команды телефона.
struct Mirror {
  std::vector<int> queue; std::vector<int> course; size_t seen = 0;
  void sync() {
    for (; seen < B.events.size(); seen++) {
      auto w = words(B.events[seen]); if (w.empty()) continue;
      const std::string& k = w[0];
      if (k == "Q" && w.size() > 1) { int b = atoi(w[1].c_str()); if (std::find(queue.begin(), queue.end(), b) == queue.end()) queue.push_back(b); }
      else if (k == "X" && w.size() > 1) { int b = atoi(w[1].c_str()); queue.erase(std::remove(queue.begin(), queue.end(), b), queue.end()); }
      else if (k == "S" && w.size() > 1) { int b = atoi(w[1].c_str()); queue.erase(std::remove(queue.begin(), queue.end(), b), queue.end());
        course.erase(std::remove(course.begin(), course.end(), b), course.end()); course.push_back(b); }
      else if ((k == "F" || k == "N") && w.size() > 1) { int b = atoi(w[1].c_str()); auto it = std::find(course.begin(), course.end(), b); if (it != course.end()) course.erase(it); }
      else if (k == "R") queue.clear();
      else if (k == "C") course.clear();
      else if (k == "O" && w.size() > 1) { int b = atoi(w[1].c_str()); auto it = std::find(course.begin(), course.end(), b); if (it != course.end()) course.erase(it); }
      else if (k == "K") { course.clear(); for (size_t i = 1; i < w.size(); i++) course.push_back(atoi(w[i].c_str())); }
    }
  }
};
static std::vector<int> pq() { std::vector<int> v; for (int i = 0; i < qn; i++) v.push_back(queueArr[i].bib); return v; }
static std::vector<int> pc() { std::vector<int> v; for (int i = 0; i < cn; i++) v.push_back(course[i].bib); return v; }
static std::string str(const std::vector<int>& v) { std::string s; for (int x : v) s += std::to_string(x) + " "; return s; }
static char stampBuf[64];
static const char* startLine(int bib) { snprintf(stampBuf, 64, "Start %d: 26/12/08 10-%02d-%02d", bib, (g_ms / 60000) % 60, (g_ms / 1000) % 60); return stampBuf; }
static std::string finLine(double s) { int cs = (int)llround(s * 100); char b[40]; snprintf(b, 40, "Fin: %02d-%02d-%02d-%02d", cs / 360000, cs / 6000 % 60, cs / 100 % 60, cs % 100); return b; }
static void typeBib(int b) { std::string s = std::to_string(b); for (char c : s) key(c); }

int main(int argc, char** argv) {
  uint64_t seed = argc > 1 ? atoll(argv[1]) : 7; rng.seed(seed);
  int N = argc > 2 ? atoi(argv[2]) : 150;

  // П1–П2. Копия очереди и трассы на телефоне совпадает с пультом после любых действий.
  V.cur = "пульт: копия очереди и трассы";
  for (int run = 0; run < N; run++) {
    V.run(); boot(); step(2500); Mirror M; B.app("R"); step(1500); M.sync();
    for (int a = 0; a < 40; a++) {
      int b = 1 + R(40);
      switch (R(12)) {
        case 0: typeBib(b); key('A'); break;
        case 1: B.app("Q " + std::to_string(b)); break;
        case 2: B.app("X " + std::to_string(b)); M.sync(); M.queue.erase(std::remove(M.queue.begin(), M.queue.end(), b), M.queue.end()); break;
        case 3: { std::string l = "L a"; for (int i = 0; i < 1 + R(8); i++) l += " " + std::to_string(1 + R(40)); B.app(l); break; }
        case 4: if (cdState == CD_IDLE) { std::string l = "L r"; for (int i = 0; i < R(8); i++) l += " " + std::to_string(1 + R(40)); step(300); M.sync(); if (cdState == CD_IDLE) { M.queue.clear(); B.app(l); } } break;
        case 5: if (qn) { int k = R(qn); B.line(startLine(queueArr[k].bib)); } break;
        case 6: B.line(startLine(b)); break;
        case 7: if (cn) B.line(finLine(RD(20, 60))); break;
        case 8: screen = SCR_QUEUE; key('*'); screen = SCR_START; break;
        case 9: typeBib(b); key('B', 1200); break;
        case 10: key('C', 2200); break;
        case 11: { std::string o = "O"; std::vector<int> l; for (int i = 0; i < R(5); i++) { int x = 1 + R(40); if (std::find(l.begin(), l.end(), x) == l.end()) { l.push_back(x); o += " " + std::to_string(x) + ":" + std::to_string(R(60)); } }
          step(400); M.sync(); B.app(o); if (!l.empty()) M.course = l; break; }
      }
      step(200 + R(1500));
    }
    step(3000); M.sync();
    if (M.queue != pq()) V.bad("очередь: телефон [" + str(M.queue) + "] пульт [" + str(pq()) + "]");
    if (M.course != pc()) V.bad("трасса: телефон [" + str(M.course) + "] пульт [" + str(pc()) + "]");
  }

  // П3. Финиш — тому, чей старт был «время заезда» назад (обгоны, сходы без отметки).
  V.cur = "пульт: финиш по времени старта";
  for (int run = 0; run < N; run++) {
    V.run(); boot(); step(2500);
    struct Rd { int bib; uint32_t start; double rt; bool dnf; };
    std::vector<Rd> rs; uint32_t t = g_ms;
    for (int i = 0; i < 6; i++) { t += 3000 + R(9000); rs.push_back({100 + i, t, std::round(RD(20, 70) * 100) / 100, R(6) == 0}); }
    struct Ev { uint32_t at; int kind; int idx; };
    std::vector<Ev> ev;
    for (int i = 0; i < (int)rs.size(); i++) { ev.push_back({rs[i].start, 0, i}); if (!rs[i].dnf) ev.push_back({rs[i].start + (uint32_t)(rs[i].rt * 1000) + 100 + R(400), 1, i}); }
    std::sort(ev.begin(), ev.end(), [](const Ev& a, const Ev& b) { return a.at < b.at; });
    std::map<std::string, int> truth;
    for (auto& e : ev) {
      if ((int32_t)(e.at - g_ms) > 0) step(e.at - g_ms);
      if (e.kind == 0) B.line(startLine(rs[e.idx].bib)); else { B.line(finLine(rs[e.idx].rt)); truth[finLine(rs[e.idx].rt).substr(5)] = rs[e.idx].bib; }
    }
    step(2000);
    for (auto& e : B.events) if (e[0] == 'F') {
      auto w = words(e); int got = atoi(w[1].c_str());
      // ищем, чей это результат: по времени «0:45.31» → сотые
      uint32_t cs = 0; fmtResult(String(("Fin: " + std::string("00-") + "00-00-00").c_str()), &cs);
      for (auto& r : rs) { std::string txt = fmtResult(String(finLine(r.rt).c_str()), nullptr).s; int same = 0; for (auto& o : rs) if (!o.dnf && fmtResult(String(finLine(o.rt).c_str()), nullptr).s == txt) same++;
        if (same == 1 && w.size() > 2 && w[2] == txt && !r.dnf) {
        // однозначно, если другие стартовали дальше допуска
        bool clear = true; for (auto& o : rs) if (o.bib != r.bib && std::abs((double)o.start - (double)r.start) < 2600 + 600) clear = false;
        if (clear && got != r.bib) V.bad("финиш " + txt + " пульт записал № " + std::to_string(got) + ", а ехал № " + std::to_string(r.bib)); } }
    }
  }

  // П4. Взвод калитки: к моменту, когда спортсмен по сигналу «СТАРТ» открывает калитку, датчик взведён и знает его номер —
  // даже если в это время приложение настраивает датчик (H), стартёр жмёт меню 3, датчик пропадает, трассу сбрасывают.
  for (int mode = 0; mode < 4; mode++) {
    const char* names[] = {"пульт: взвод без помех", "пульт+приложение: взвод + настройка датчика", "пульт: взвод + меню 3 «СТАРТ ГОТОВ»", "пульт: взвод + датчик пропадал"};
    V.cur = names[mode];
    for (int run = 0; run < N; run++) {
      V.run(); boot(); step(2500);
      B.app("Z 6"); step(300);
      std::string l = "L a"; for (int i = 0; i < 6; i++) l += " " + std::to_string(200 + i); B.app(l); step(500);
      size_t seenEv = 0; uint32_t crossAt = 0, lastG = 0; int crossBib = 0; int started = 0, noLine = 0, wrongNum = 0, blockedH = 0;
      uint32_t end = g_ms + 150000;
      while ((int32_t)(end - g_ms) > 0 && started < 6) {
        step(100);
        for (; seenEv < B.events.size(); seenEv++) { auto w = words(B.events[seenEv]); if (w[0] == "G") { crossBib = atoi(w[1].c_str()); crossAt = g_ms + 300 + R(2700); lastG = g_ms; } }
        if (crossAt && (int32_t)(g_ms - crossAt) >= 0) {
          crossAt = 0; started++;
          if (S.armed) { if (S.num != crossBib) wrongNum++; B.line(startLine(S.num)); S.armed = false; }
          else { noLine++; if (V.n[V.cur] < 3) printf("  [%s] № %d ушёл по сигналу СТАРТ, датчик не взведён (последние команды:", V.cur.c_str(), crossBib), [&]{ for (size_t i = S.cmds.size() > 6 ? S.cmds.size() - 6 : 0; i < S.cmds.size(); i++) printf(" %s", S.cmds[i].c_str()); printf(")\n"); }();
            // судья видит, что старта нет: убирает номер с пульта и ставит в конец
            B.app("X " + std::to_string(crossBib)); }
        }
        if (R(40) == 0) {
          if (mode == 1) { bool gate = false; for (size_t i = B.events.size(); i-- > 0;) { if (B.events[i][0] == 'S') break; if (B.events[i][0] == 'G') { gate = true; break; } }
            if (gate && g_ms - lastG < 10000) { blockedH++; } else { S.cmd("#o3"); B.app("H 3"); } }
          if (mode == 2) { key('D'); key('3'); }
          if (mode == 3) { B.sensorOn = false; step(4000 + R(4000)); B.sensorOn = true; }
        }
      }
      if (noLine) V.bad(std::to_string(noLine) + " из " + std::to_string(started) + " ушли без строки «Start»");
      if (wrongNum) V.bad(std::to_string(wrongNum) + " ушли под чужим номером в датчике");
    }
  }

  // П5. Радио пропадает: события S/F/N/C доходят до телефона все, по одному разу и по порядку.
  V.cur = "пульт: события после обрыва радио";
  for (int run = 0; run < N; run++) {
    V.run(); boot(); step(2500);
    std::vector<std::string> expect;
    for (int a = 0; a < 30; a++) {
      if (R(4) == 0) { B.up = !B.up; }
      int b = 300 + a;
      // старт / финиш / сход приходят на пульт от моста только когда связь есть — моделируем строки, которые пульт получил
      bool up = B.up; B.up = true;
      B.line(startLine(b)); step(50); expect.push_back("S " + std::to_string(b));
      if (R(3)) { B.line(finLine(0.05)); step(50); expect.push_back("F " + std::to_string(b)); }
      B.up = up;
      step(300 + R(5000));
    }
    B.up = true; step(30000);
    std::vector<std::string> got; for (auto& e : B.events) if (e[0] == 'S' || e[0] == 'F') { auto w = words(e); got.push_back(w[0] + " " + w[1]); }
    if (got != expect) { std::string a, b2; for (auto& x : expect) a += x + ","; for (auto& x : got) b2 += x + ","; V.bad("ждали " + a.substr(0, 120) + " получили " + b2.substr(0, 120)); }
  }
  // П6. Перезагрузка пульта: очередь и «на трассе» сохраняются, интервалы тоже.
  V.cur = "пульт: перезагрузка";
  for (int run = 0; run < N; run++) {
    V.run(); boot(); step(2500);
    B.app("I 7 25"); std::string l = "L a"; for (int i = 0; i < 1 + R(30); i++) l += " " + std::to_string(1 + R(300)); B.app(l); step(800);
    for (int i = 0; i < R(5); i++) { B.line(startLine(500 + i)); step(200); }
    auto q0 = pq(); auto c0 = pc(); uint16_t iv = intervalFor(7);
    step(R(60000));
    boot(false); step(2500);
    if (pq() != q0) V.bad("очередь [" + str(q0) + "] → [" + str(pq()) + "]");
    if (pc() != c0) V.bad("трасса [" + str(c0) + "] → [" + str(pc()) + "]");
    if (intervalFor(7) != iv) V.bad("интервал № 7 потерян");
  }
  // П7. Счётчик времени переполняется (49,7 суток работы): отсчёт, финиш по времени, «держать» — без сбоев.
  V.cur = "пульт: переход millis через 2^32";
  for (int run = 0; run < N; run++) {
    V.run(); g_ms = 0xFFFFFFFFu - 20000 - R(20000); boot(); step(2500);
    B.app("Z 5"); B.app("L a 1 2 3"); step(500);
    int starts = 0; size_t seenEv = 0; uint32_t crossAt = 0;
    for (int t = 0; t < 900 && starts < 3; t++) {
      step(100);
      for (; seenEv < B.events.size(); seenEv++) if (B.events[seenEv][0] == 'G') crossAt = g_ms + 500;
      if (crossAt && (int32_t)(g_ms - crossAt) >= 0) { crossAt = 0; if (S.armed) { B.line(startLine(S.num)); S.armed = false; starts++; } }
    }
    if (starts < 3) V.bad("за 90 с стартовали " + std::to_string(starts) + " из 3 (время пульта " + std::to_string(g_ms) + ")");
    if (cn) { B.line(finLine(1.0)); step(300); }
    g_ms = 1000;
  }
  // П7б. Сход по набранному номеру (последовательный старт, аудит 09.12.2026): датчик держит очередь стартовавших и по «#u»
  // снимает только первого. Перед каждым финишем первым у датчика должен стоять тот, кто реально финиширует
  // (первый из едущих — без обгонов). Раньше «#u» уходил сразу и за сошедшего не первым: датчик снимал едущего.
  V.cur = "пульт: сход по набранному номеру не первым";
  for (int run = 0; run < N; run++) {
    V.run(); boot(); step(2500);
    std::deque<int> sensorQ, alive; size_t ci = 0; int nextBib = 300; std::map<int, uint64_t> startAt;
    uint64_t shift = 0;   // настоящее время = g_ms + shift: после перезагрузки часы пульта идут с нуля, а у датчика — нет
    auto real = [&] { return (uint64_t)g_ms + shift; };
    auto pump = [&] { for (; ci < S.cmds.size(); ci++) if (S.cmds[ci] == "#u" && !sensorQ.empty()) sensorQ.pop_front(); };
    for (int k = 0; k < 60; k++) {
      int a = R(12);
      if (a < 4 && alive.size() < 8) {
        int b = nextBib++; startAt[b] = real(); B.line(startLine(b)); sensorQ.push_back(b); alive.push_back(b); step(300 + R(2000));
      } else if (a < 7 && !alive.empty()) {
        int i = R((int)alive.size()), b = alive[i];
        if (R(3)) { for (char c : std::to_string(b)) key(c); }        // набранный номер
        else { i = 0; b = alive[0]; }                                  // без номера — первый на трассе
        key('B', 1200); step(300); pump();
        alive.erase(alive.begin() + i);
      } else if (a == 10 && !alive.empty()) {
        // Приложение после обрыва присылает «O» — кто на трассе, целые секунды с отброшенной долей (как в приложении).
        std::string o = "O"; for (int b : alive) o += " " + std::to_string(b) + ":" + std::to_string((int)((real() - startAt[b]) / 1000));
        B.app(o); step(300); pump();
      } else if (a == 11) {
        // Пульт перезагрузился (часы ESP32 — с нуля), датчик — нет. Раньше стенд не обнулял часы и не видел, что старты
        // «обрезаются к нулю» и порядок едущих и сошедших теряется (проверяющий 09.12.2026).
        uint32_t fresh = 200 + R(3000); shift += (uint64_t)g_ms - fresh; g_ms = fresh;
        boot(false); ci = 0; step(2500); pump();
      } else if (!alive.empty()) {
        pump();
        if (sensorQ.empty() || sensorQ.front() != alive.front())
          V.bad("финиширует № " + std::to_string(alive.front()) + ", а первым у датчика " + (sensorQ.empty() ? std::string("никого") : "№ " + std::to_string(sensorQ.front())));
        B.line(finLine((real() - startAt[alive.front()]) / 1000.0)); if (!sensorQ.empty()) sensorQ.pop_front(); alive.pop_front(); step(300); pump();
      }
    }
  }
  // П8. Экран: все надписи помещаются в 256 точек (крупный шрифт 10 точек, мелкий 6).
  V.cur = "пульт: надписи помещаются";
  { V.run(); std::set<std::string> all(flashes.begin(), flashes.end());
    for (auto& f : all) { int n = U8G2_SSD1322_NHD_256X64_F_4W_HW_SPI::u8len(f.c_str()); if (n * 6 > 256) V.bad("не помещается даже мелким: «" + f + "» (" + std::to_string(n) + " знаков)"); }
    printf("  разных надписей проверено: %zu\n", all.size()); }
  for (auto& [k, v] : V.runs) printf("%-50s прогонов %4d  нарушений %d\n", k.c_str(), v, V.n[k]);
  printf("событий в последнем: %zu, очередь %d, трасса %d\n", B.events.size(), qn, cn);
}
