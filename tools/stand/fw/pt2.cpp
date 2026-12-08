#include "pultsim.h"
#include <sstream>
static std::vector<std::string> words(const std::string& s) { std::istringstream is(s); std::vector<std::string> w; std::string x; while (is >> x) w.push_back(x); return w; }
static int pfwState() { return cdState; }
static void typeBib(int b) { std::string s = std::to_string(b); for (char c : s) key(c); }
static char sb[64]; static const char* startLine(int bib) { snprintf(sb, 64, "Start %d: 26/12/08 10-00-00", bib); return sb; }
int main(int argc, char** argv) {
  rng.seed(argc > 1 ? atoll(argv[1]) : 3); int N = argc > 2 ? atoi(argv[2]) : 100;
  // П10. Первого в очереди убирают после того, как ему ушли #n и «Старт готов» (судья снял, приложение «X», пауза + настройка),
  // или пульт получает «O» (кто на трассе) с этим номером: следующему — свой #n и свой взвод.
  const char* names[] = {"пульт: убрали взведённого первого (X из приложения)", "пульт: убрали взведённого первого (B на пульте)",
                         "пульт: пауза, настройка датчика, продолжение", "пульт: «O» с номером первого в очереди"};
  for (int mode = 0; mode < 4; mode++) { V.cur = names[mode];
    for (int r = 0; r < N; r++) { V.run(); boot(); step(2500); B.app("Z 6"); B.app("L a 61 62 63 64"); step(400);
      // ждём, пока первому уйдут #n и #T
      for (int i = 0; i < 300 && !S.armed; i++) step(50);
      step(R(3000));
      if (mode == 0) B.app("X 61");
      if (mode == 1) { key('6'); key('1'); key('B', 1200); }
      if (mode == 2) { key('*'); step(500); S.cmd("#o3"); B.app("H 3"); step(4000 + R(3000)); pressStartBtn(); }
      if (mode == 3) B.app("O 61:2");
      size_t seen = 0; int crossBib = 0; uint32_t crossAt = 0; int checked = 0;
      for (int i = 0; i < 1200 && checked < 2; i++) { step(50);
        for (; seen < B.events.size(); seen++) { auto w = words(B.events[seen]); if (w[0] == "G") { crossBib = atoi(w[1].c_str()); crossAt = g_ms + 500; } }
        if (crossAt && (int32_t)(g_ms - crossAt) >= 0) { crossAt = 0; checked++;
          if (mode != 2 && crossBib == 61) V.bad("сигнал СТАРТ убранному № 61");
          if (!S.armed) V.bad("№ " + std::to_string(crossBib) + ": датчик не взведён");
          else if (S.num != crossBib) V.bad("№ " + std::to_string(crossBib) + " уходит, а в датчике номер " + std::to_string(S.num));
          if (S.armed) { B.line(startLine(S.num)); S.armed = false; } }
      }
    } }

  // П11–П18: места, которые мутационная проверка нашла непокрытыми.
  V.cur = "пульт: повторный старт номера — одна запись на трассе";
  for (int r = 0; r < N; r++) { V.run(); boot(); step(2500); B.line(startLine(5)); step(300); B.line(startLine(5)); step(300); if (cn != 1) V.bad("на трассе " + std::to_string(cn)); }
  V.cur = "пульт: повтор пакета моста не выполняется дважды";
  for (int r = 0; r < N; r++) { V.run(); boot(); step(2500); B.drop = 0;
    std::string m = "D7777UL a 81 82"; g_recv(BR, (const uint8_t*)m.data(), m.size()); step(50); g_recv(BR, (const uint8_t*)m.data(), m.size()); step(300);
    std::string w = "D7778UW 81 90"; B.line(startLine(81)); step(200); B.line("Fin: 00-00-31-00"); step(200);
    std::string w2 = "D7779UZ 9"; g_recv(BR, (const uint8_t*)w2.data(), w2.size()); step(50);
    B.line(startLine(83)); step(200); B.line(startLine(84)); step(200);
    std::string f = "D7780LFin: 00-00-00-40"; g_recv(BR, (const uint8_t*)f.data(), f.size()); step(30); g_recv(BR, (const uint8_t*)f.data(), f.size()); step(300);
    int fs = 0; for (auto& e : B.events) if (e.rfind("F ", 0) == 0) fs++;
    if (fs != 2) V.bad("повтор строки финиша дал " + std::to_string(fs - 1) + " финиш(а) вместо одного");
    int qs = 0; for (auto& e : B.events) if (e.rfind("Q 81", 0) == 0) qs++;
    if (qs != 1) V.bad("номер 81 поставлен в очередь " + std::to_string(qs) + " раз"); }
  V.cur = "пульт: интервал от предыдущего старта соблюдается";
  for (int r = 0; r < N; r++) { V.run(); boot(); step(2500); int sec = 6 + R(20); B.app("Z " + std::to_string(sec)); B.app("L a 91 92"); step(300);
    size_t seen = 0; uint32_t startAt = 0;
    for (int i = 0; i < 2000; i++) { step(50);
      for (; seen < B.events.size(); seen++) { auto w = words(B.events[seen]);
        if (w[0] == "G" && w[1] == "91") { B.line(startLine(91)); S.armed = false; startAt = g_ms; }
        if (w[0] == "G" && w[1] == "92") { if (g_ms - startAt < (uint32_t)sec * 1000) V.bad("сигнал № 92 через " + std::to_string((g_ms - startAt) / 1000) + " с при интервале " + std::to_string(sec)); i = 99999; } } } }
  V.cur = "пульт: пустое «O» не стирает трассу";
  for (int r = 0; r < N; r++) { V.run(); boot(); step(2500); B.line(startLine(7)); step(300); B.app("O"); step(300); B.app("O  "); step(300); if (cn != 1) V.bad("трасса стёрта пустым O"); }
  V.cur = "пульт: «W» правит последний финиш с этим номером";
  for (int r = 0; r < N; r++) { V.run(); boot(); step(2500); B.line(startLine(11)); step(200); B.line(startLine(12)); step(200);
    B.line("Fin: 00-00-00-40"); step(200); B.app("W 11 12"); step(300);
    if (rn < 1 || results[0].bib != 12) V.bad("последний финиш не поправлен на № 12"); }
  V.cur = "пульт: «@err» моста — взвод заново";
  for (int r = 0; r < N; r++) { V.run(); boot(); step(2500); B.app("Z 6"); B.app("L a 31 32"); step(400);
    for (int i = 0; i < 200 && !S.armed; i++) step(50);
    S.armed = false; B.line("@err датчик занят другим телефоном — подождите"); size_t ncmd = S.cmds.size(); step(9000);
    bool rearmed = false; for (size_t i = ncmd; i < S.cmds.size(); i++) if (S.cmds[i] == "#T") rearmed = true;
    if (!rearmed) V.bad("после отказа моста «Старт готов» не повторён"); }
  V.cur = "пульт: нет связи с мостом — сигнала СТАРТ нет";
  for (int r = 0; r < N; r++) { V.run(); boot(); step(2500); B.app("Z 6"); B.app("L a 41"); step(400);
    for (int i = 0; i < 200 && S.cmds.empty(); i++) step(20);
    B.up = false; size_t ev = B.events.size(); step(15000); B.up = true; step(200);
    if (pfwState() == CD_GATE) V.bad("сигнал СТАРТ без связи с мостом"); (void)ev; }
  V.cur = "пульт: старт и финиш не выбрасываются при полной очереди радио";
  for (int r = 0; r < N; r++) { V.run(); boot(); step(2500); B.up = false; step(5000);
    for (int i = 0; i < 70; i++) { B.up = true; B.line(startLine(100 + i)); B.up = false; step(30); typeBib(200 + i % 50); key('A'); }
    B.up = true; step(60000); std::set<std::string> u; for (auto& e : B.events) if (e[0] == 'S') { std::string k = e; size_t a = k.find(" a"); if (a != std::string::npos) k.erase(a); u.insert(k); } int s = (int)u.size();   // «a<десятые>» — возраст старта, не номер
    if (s != 70) V.bad("дошло стартов " + std::to_string(s) + " из 70"); }

  V.cur = "пульт: настройка в окне «СТАРТ!» без защиты приложения — отсчёт заново";
  for (int r = 0; r < N; r++) { V.run(); boot(); step(2500); B.app("Z 6"); B.app("L a 71 72"); step(300);
    for (int i = 0; i < 400 && cdState != CD_GATE; i++) step(25);
    S.cmd("#o3"); B.app("H 3"); step(200);
    if (cdState == CD_GATE) V.bad("после настройки пульт всё ещё ждёт калитку");
    size_t n0 = S.cmds.size(); step(12000); bool n = false, t = false; for (size_t i = n0; i < S.cmds.size(); i++) { n |= S.cmds[i] == "#n071"; t |= n && S.cmds[i] == "#T"; }
    if (!t) V.bad("номер и «Старт готов» не повторены"); }
  V.cur = "пульт: мост не подтверждает «Старт готов» — сигнала СТАРТ нет";
  for (int r = 0; r < N; r++) { V.run(); boot(); step(2500); B.app("Z 6"); B.app("L a 73"); step(300); B.noAcks = true; size_t e0 = B.events.size();
    step(15000); bool g = false; for (size_t i = e0; i < B.events.size(); i++) g |= B.events[i][0] == 'G';
    if (g) V.bad("сигнал СТАРТ без подтверждения команд"); B.noAcks = false; }
  V.cur = "пульт: в очереди ровно 60";
  for (int r = 0; r < N; r++) { V.run(); boot(); step(2500); std::string l = "L a"; for (int i = 1; i <= 75; i++) l += " " + std::to_string(i); B.app(l); step(500);
    if (qn != 60) V.bad("в очереди " + std::to_string(qn)); }
  V.cur = "пульт: «B» с номером снимает именно его";
  for (int r = 0; r < N; r++) { V.run(); boot(); step(2500); B.line(startLine(21)); step(200); B.line(startLine(22)); step(200); B.line(startLine(23)); step(200);
    key('2'); key('2'); key('B', 1200); step(300); bool has22 = false; for (int i = 0; i < cn; i++) has22 |= course[i].bib == 22;
    if (has22 || cn != 2) V.bad("снят не тот: на трассе " + std::to_string(cn)); }
  for (auto& [k, v] : V.runs) printf("%-60s прогонов %4d  нарушений %d\n", k.c_str(), v, V.n[k]);
}
