// Клавиатура и меню пульта вслепую — с проверкой инвариантов после каждого действия (прогон 08.12.2026, «ещё 20»).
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
int main(int argc, char** argv) {
  rng.seed(argc > 1 ? atoll(argv[1]) : 7); int N = argc > 2 ? atoi(argv[2]) : 300;
  const char* keys = "0123456789ABCD*#";
  long acts = 0, starts = 0;
  for (int run = 0; run < N; run++) {
    boot(); step(2500);
    if (R(2)) { std::string l = "L a"; for (int i = 1; i <= 5 + R(30); i++) l += " " + std::to_string(i + R(3) * 100); B.app(l); step(300); }
    if (R(2)) { B.app("Z " + std::to_string(3 + R(20))); step(200); }
    for (int a = 0; a < 400; a++, acts++) {
      int k = R(20); const char* what = "?";
      if (k < 8) { what = "цифры и Enter"; int n = 1 + R(3); for (int i = 0; i < n; i++) key("0123456789"[R(10)]); key(R(4) ? 'A' : "BC#*"[R(4)]); }
      else if (k < 10) { what = "меню D + пункт"; key('D'); key("0123456789*#D"[R(13)]); if (R(3) == 0) key("0123456789A"[R(11)]); }
      else if (k < 12) { what = "случайная клавиша"; key(keys[R(16)], R(5) ? 60 : 1500 + R(2000)); }
      else if (k < 13) { what = "кнопка СТАРТ"; pressStartBtn(); }
      else if (k < 15) { what = "строка Start"; if (S.armed && R(4)) { char b[64]; snprintf(b, 64, "Start %d: 26/12/08 10-00-00", S.num); B.line(b); S.armed = false; starts++; } }
      else if (k < 16) { what = "строка Fin"; char b[40]; snprintf(b, 40, "Fin: 00-00-%02d-%02d", 10 + R(50), R(100)); B.line(b); }
      else if (k < 17) { what = "мост пропал/вернулся"; B.up = !B.up; }
      else if (k < 18) { what = "команда приложения"; const char* c[] = {"X 1", "X 2", "Q 7", "Q 8", "C", "O 1:5 2:7", "L r 4 5", "W", "R"}; B.app(c[R(9)]); }
      else if (k < 19) { what = "датчик занят"; B.line("@err busy"); }
      else { what = "долгая пауза"; step(2000 + R(9000)); }
      step(R(700));
      if (getenv("SC") && g_ms > (uint32_t)atoi(getenv("SC")) && g_ms < (uint32_t)atoi(getenv("SC")) + 15000) { int used = 0; for (int i = 0; i < PMAX; i++) used += pending[i].used; printf("      %s t=%u занято %d bridgeOnline=%d haveBridge=%d armedFor=%d SCF\n", what, g_ms, used, bridgeOnline, haveBridge, armedFor); }
      { char b[200]; snprintf(b, 200, "t=%u %s | cd=%d armed=%d armAt=%u q0=%d S.num=%d S.armed=%d up=%d fl=%s", g_ms, what, (int)cdState, armed, armAt, qn ? queueArr[0].bib : -1, S.num, S.armed, B.up, flashText.s.c_str()); hist.push_back(b); if (hist.size() > 60) hist.erase(hist.begin()); }
      inv(what);
    }
  }
  printf("клавиатура и меню: прогонов %d, действий %ld, стартов %ld, нарушений %d\n", N, acts, starts, bad);
  return bad ? 1 : 0;
}
