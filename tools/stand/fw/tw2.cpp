#include "world.h"
static std::string startLine(int bib) { char b[64]; snprintf(b, 64, "Start %d: 26/12/08 10-%02d-%02d", bib, (g_ms / 60000) % 60, (g_ms / 1000) % 60); return b; }
int main(int argc, char** argv) {
  rng.seed(argc > 1 ? atoll(argv[1]) : 5); int N = argc > 2 ? atoi(argv[2]) : 30;
  // М5. Пульт ведёт старты, телефон-оператор в это время шлёт датчику команду, занимающую канал (ручной #c, #u, #n).
  // Мост отказывает пульту «датчик занят телефоном». Уходит ли спортсмен по сигналу СТАРТ без взвода или под чужим номером?
  V.cur = "мост+пульт: команда телефона в отсчёт пульта";
  for (int r = 0; r < N; r++) { uint64_t sd = rng(); forked([&] { rng.seed(sd);
    bootWorld(); phones.clear(); Phone ph; phones.push_back(&ph); ph.connect(0x0204A8C0); run(2500); ph.send("@auth skiliberty"); run(1500);
    ph.send("@pult Z 7"); std::string l = "@pult L a"; for (int i = 0; i < 6; i++) l += " " + std::to_string(40 + i); ph.send(l); run(1000);
    size_t seen = 0; uint32_t crossAt = 0; int bib = 0, started = 0, bad = 0, wrong = 0;
    for (int t = 0; t < 2000 && started < 6; t++) {
      run(100);
      for (; seen < ph.lines.size(); seen++) { auto w = words(ph.lines[seen]); if (w.size() > 2 && w[0] == "@pult" && w[1] == "G") { bib = atoi(w[2].c_str()); crossAt = g_ms + 300 + R(2700); } }
      if (crossAt && (int32_t)(g_ms - crossAt) >= 0) { crossAt = 0; started++;
        if (!SB.armed) { bad++; ph.send("@pult X " + std::to_string(bib)); }
        else { if (SB.num != bib) wrong++; SB.line(startLine(SB.num)); SB.armed = false; } }
      if (R(60) == 0) ph.send(R(2) ? "#u" : "#e");   // #u занимает канал, #e — разовый запрос
    }
    if (bad) V.bad(std::to_string(bad) + " из " + std::to_string(started) + " ушли по сигналу СТАРТ без взвода датчика");
    if (wrong) V.bad(std::to_string(wrong) + " ушли под чужим номером в датчике");
  }); }
  for (auto& [k, v] : V.runs) printf("%-70s прогонов %4d  нарушений %d\n", k.c_str(), v, V.n[k]);
}
