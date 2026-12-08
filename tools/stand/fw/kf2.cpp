// Клавиатура и меню пульта вслепую — с проверкой инвариантов после каждого действия (прогон 08.12.2026, «ещё 20»).
// kf2: ещё перезагрузки пульта (очередь и трасса переживают их) и доставка старта: каждая строка «Start N»
// даёт приложению ровно одно событие «S N», когда мост снова на связи.
#include "pultsim.h"
static int bad = 0; static std::vector<std::string> hist; static std::map<std::string, int> kinds;
static void inv(const char* what) {
  auto fail = [&](const std::string& m) { if (kinds[m]++ < 2) { printf("НАРУШЕНИЕ после «%s»: %s (t=%u) датчик №%d, очередь:", what, m.c_str(), g_ms, S.num); for (int i = 0; i < qn && i < 5; i++) printf(" %d", queueArr[i].bib); printf("\n");
    if (getenv("H")) { for (size_t i = hist.size() > 30 ? hist.size() - 30 : 0; i < hist.size(); i++) printf("   %s\n", hist[i].c_str()); for (size_t i = S.cmds.size() > 12 ? S.cmds.size() - 12 : 0; i < S.cmds.size(); i++) printf("   датчику %s\n", S.cmds[i].c_str()); } } bad++; };
  if (qn < 0 || qn > QMAX) fail("очередь вне границ");
  if (cn < 0 || cn > CMAX) fail("трасса вне границ");
  if (rn < 0 || rn > RMAX) fail("результаты вне границ");
  if (ivn < 0 || ivn > IMAX) fail("интервалы вне границ");
  if (entryLen < 0 || entryLen >= (int)sizeof(entry)) fail("ввод вне границ");
  std::set<int> q, c;
  for (int i = 0; i < qn; i++) { if (queueArr[i].bib == 0) fail("номер 0 в очереди"); if (!q.insert(queueArr[i].bib).second) fail("номер дважды в очереди"); }
  for (int i = 0; i < cn; i++) { if (course[i].bib && !c.insert(course[i].bib).second) fail("номер дважды на трассе"); }   // 0 — старт без номера (взвод при пустой очереди)
  if (cdState != CD_IDLE && qn == 0) fail("отсчёт или «СТАРТ» при пустой очереди");
  // Главное: датчик взведён для того, кого пульт объявил «СТАРТ».
  if (cdState == CD_GATE && S.armed && qn > 0 && S.num != queueArr[0].bib) fail("датчик взведён на другой номер, чем объявлен");
  if (menuMode && cdState == CD_COUNT && false) fail("");
}
static void pultReboot() {   // как boot(false), но мост и датчик те же
  qn = cn = rn = ivn = 0; defaultSec = DEFAULT_SEC; armed = false; armAt = 0; armedFor = 0; cdState = CD_IDLE; cdEnd = gateSince = lastStartMs = lastEnqueueMs = 0;
  autoPaused = false; lastBeepSec = -1; lastSplit = ""; bestTxt = ""; bestCs = 0xFFFFFFFF; screen = SCR_START; menuMode = false; menuEdit = 0;
  clearConfirmUntil = settleUntil = 0; entryLen = 0; entry[0] = 0; flashText = ""; flashUntil = 0; buzzUntil = 0;
  haveBridge = false; bridgeOnline = false; lastPong = lastPing = lastHello = helloStart = 0; sensorConnected = phoneConnected = false;
  memset(pending, 0, sizeof(pending)); txOrder = 0; memset(seenSeq, 0, sizeof(seenSeq)); seenPos = 0;
  setup();
}
int main(int argc, char** argv) {
  rng.seed(argc > 1 ? atoll(argv[1]) : 7); int N = argc > 2 ? atoi(argv[2]) : 300;
  const char* keys = "0123456789ABCD*#";
  long acts = 0, starts = 0, reboots = 0, delivered = 0, lost = 0, full = 0; bool withReboot = getenv("REBOOT") != nullptr;
  for (int run = 0; run < N; run++) {
    boot(); step(2500);
    if (R(2)) { std::string l = "L a"; for (int i = 1; i <= 5 + R(30); i++) l += " " + std::to_string(i + R(3) * 100); B.app(l); step(300); }
    if (R(2)) { B.app("Z " + std::to_string(3 + R(20))); step(200); }
    std::map<int, int> want; int zeroStarts = 0; size_t ev0 = B.events.size(); bool rebooted = false, overflow = false;
    for (int a = 0; a < 400; a++, acts++) {
      int k = R(20); const char* what = "?";
      if (k < 8) { what = "цифры и Enter"; int n = 1 + R(3); for (int i = 0; i < n; i++) key("0123456789"[R(10)]); key(R(4) ? 'A' : "BC#*"[R(4)]); }
      else if (k < 10) { what = "меню D + пункт"; key('D'); key("0123456789*#D"[R(13)]); if (R(3) == 0) key("0123456789A"[R(11)]); }
      else if (k < 12) { what = "случайная клавиша"; key(keys[R(16)], R(5) ? 60 : 1500 + R(2000)); }
      else if (k < 13) { what = "кнопка СТАРТ"; pressStartBtn(); }
      else if (k < 15) { what = "строка Start"; if (S.armed && R(4)) { char b[64]; snprintf(b, 64, "Start %d: 26/12/08 10-00-00", S.num); B.line(b); S.armed = false; starts++; if (S.num > 0) want[S.num]++; else zeroStarts++; } }
      else if (k < 16) { what = "строка Fin"; char b[40]; snprintf(b, 40, "Fin: 00-00-%02d-%02d", 10 + R(50), R(100)); B.line(b); }
      else if (k < 17) { what = "мост пропал/вернулся"; B.up = !B.up; }
      else if (k < 18) { what = "команда приложения"; const char* c[] = {"X 1", "X 2", "Q 7", "Q 8", "C", "O 1:5 2:7", "L r 4 5", "W", "R"}; B.app(c[R(9)]); }
      else if (k < 19) { what = "датчик занят"; B.line("@err busy"); }
      else if (withReboot && R(3) == 0) { what = "перезагрузка пульта";
        // Сохраняется ли очередь и трасса: до и после перезагрузки — одно и то же.
        step(getenv("NOGRACE") ? 0 : 3000);   // NOGRACE — питание пропало в любой момент
        std::vector<int> q0; for (int i = 0; i < qn; i++) q0.push_back(queueArr[i].bib);
        std::set<int> c0; for (int i = 0; i < cn; i++) if (course[i].bib) c0.insert(course[i].bib);
        std::string nvsQ; for (auto& [ns, m] : g_nvs) if (m.count("queue")) nvsQ = m["queue"];
        pultReboot();
        std::string nvsQ2; for (auto& [ns, m] : g_nvs) if (m.count("queue")) nvsQ2 = m["queue"];
        if (getenv("H") && (int)std::count(nvsQ.begin(), nvsQ.end(), ';') != (int)q0.size()) printf("   в памяти до: %zu записей, после setup: %zu\n", (size_t)std::count(nvsQ.begin(), nvsQ.end(), ';'), (size_t)std::count(nvsQ2.begin(), nvsQ2.end(), ';'));
        // Сразу после включения — до того, как мост дошлёт отложенные команды приложения («L r …» заменит очередь законно).
        std::vector<int> q1; for (int i = 0; i < qn; i++) q1.push_back(queueArr[i].bib);
        std::set<int> c1; for (int i = 0; i < cn; i++) if (course[i].bib) c1.insert(course[i].bib);
        step(500); reboots++; rebooted = true;
        if (q0 != q1 && kinds["очередь после перезагрузки"]++ < 3) { printf("НАРУШЕНИЕ: очередь до перезагрузки %zu, после %zu (t=%u)\n", q0.size(), q1.size(), g_ms); bad++;
          if (getenv("H")) { for (size_t i = hist.size() > 8 ? hist.size() - 8 : 0; i < hist.size(); i++) printf("   %s\n", hist[i].c_str());
            std::set<int> a(q0.begin(), q0.end()), b(q1.begin(), q1.end()); for (int x : a) if (!b.count(x)) printf("   пропал № %d\n", x); for (int x : b) if (!a.count(x)) printf("   появился № %d\n", x); } }
        if (c0 != c1 && kinds["трасса после перезагрузки"]++ < 3) { printf("НАРУШЕНИЕ: трасса до перезагрузки %zu, после %zu (t=%u)\n", c0.size(), c1.size(), g_ms); bad++; }
      }
      else { what = "долгая пауза"; step(2000 + R(9000)); }
      step(R(700));
      if (getenv("SC") && g_ms > (uint32_t)atoi(getenv("SC")) && g_ms < (uint32_t)atoi(getenv("SC")) + 15000) { int used = 0; for (int i = 0; i < PMAX; i++) used += pending[i].used; printf("      %s t=%u занято %d bridgeOnline=%d haveBridge=%d armedFor=%d SCF\n", what, g_ms, used, bridgeOnline, haveBridge, armedFor); }
      { char b[200]; snprintf(b, 200, "t=%u %s | cd=%d armed=%d armAt=%u q0=%d S.num=%d S.armed=%d up=%d fl=%s", g_ms, what, (int)cdState, armed, armAt, qn ? queueArr[0].bib : -1, S.num, S.armed, B.up, flashText.s.c_str()); hist.push_back(b); if (hist.size() > 60) hist.erase(hist.begin()); }
      inv(what);
      for (auto& f : flashes) if (f.find("ОЧЕРЕДЬ РАДИО ПОЛНА") != std::string::npos) overflow = true; flashes.clear();
    }
    // Доставка: мост снова на связи — каждый «Start N» даёт ровно одно «S N» (без перезагрузок: неотправленное в памяти пульта
    // при перезагрузке теряется — это известный предел, его проверяем отдельно).
    B.up = true; step(30000);
    if (getenv("EV") && run == atoi(getenv("EV"))) { for (size_t i = ev0; i < B.events.size(); i++) printf("   событие %s\n", B.events[i].c_str()); }
    std::map<int, int> got; for (size_t i = ev0; i < B.events.size(); i++) if (B.events[i].rfind("S ", 0) == 0) got[atoi(B.events[i].c_str() + 2)]++;
    if (!rebooted && !overflow) { for (auto& [b, n] : want) { delivered += std::min(n, got[b]); if (got[b] < n) { lost += n - got[b]; if (kinds["старт не дошёл"]++ < 3) printf("НАРУШЕНИЕ: «Start %d» ×%d, событий «S» %d (прогон %d)\n", b, n, got[b], run); bad++; } }
      // «Start 0» (датчик без номера) пульт отдаёт первому в очереди — такие «S» лишними не считаем.
      int extra = 0; for (auto& [b, n] : got) if (n > want[b]) extra += n - want[b];
      if (extra > zeroStarts && kinds["лишнее S"]++ < 3) { printf("НАРУШЕНИЕ: лишних событий «S» %d, строк «Start 0» %d (прогон %d)\n", extra, zeroStarts, run); bad++; } }
    if (overflow) full++;
  }
  printf("клавиатура и меню%s: прогонов %d, действий %ld, стартов %ld, перезагрузок %ld, стартов доставлено %ld, потеряно %ld, прогонов с переполнением очереди радио %ld, нарушений %d\n", withReboot ? " + перезагрузки" : "", N, acts, starts, reboots, delivered, lost, full, bad);
  return bad ? 1 : 0;
}
