#include "world.h"
static std::string junk(int n) { const char* al = "0123456789:;- abcAZ\xd0\x9f\xff"; std::string s; for (int i = 0; i < n; i++) s += al[R(strlen(al))]; return s; }
static std::string startLine(int b) { char x[64]; snprintf(x, 64, "Start %d: 26/12/08 10-%02d-%02d", b, (g_ms / 60000) % 60, (g_ms / 1000) % 60); return x; }
static void pultInvariants(const char* where) {
  g_dev = &pd;
  if (pfw::qn < 0 || pfw::qn > pfw::QMAX) V.bad(std::string(where) + ": очередь " + std::to_string(pfw::qn));
  if (pfw::cn < 0 || pfw::cn > pfw::CMAX) V.bad(std::string(where) + ": трасса " + std::to_string(pfw::cn));
  for (int i = 0; i < pfw::qn; i++) { for (int j = i + 1; j < pfw::qn; j++) if (pfw::queueArr[i].bib == pfw::queueArr[j].bib) V.bad(std::string(where) + ": номер дважды в очереди");
    for (int k = 0; k < pfw::cn; k++) if (pfw::course[k].bib == pfw::queueArr[i].bib) V.bad(std::string(where) + ": № " + std::to_string(pfw::queueArr[i].bib) + " и в очереди, и на трассе"); }
  if (pfw::cdState != pfw::CD_IDLE && pfw::qn == 0) V.bad(std::string(where) + ": отсчёт при пустой очереди");
  g_dev = &bd;
}
int main(int argc, char** argv) {
  rng.seed(argc > 1 ? atoll(argv[1]) : 5); int N = argc > 2 ? atoi(argv[2]) : 6;
  // М13. Пульт: случайные действия телефона, клавиатуры и датчика — инварианты на КАЖДОМ шаге.
  if (argc > 3 && std::string(argv[3]) == "nvs") goto nvs;
  if (argc > 3) goto soak;
  V.cur = "пульт: инварианты на каждом шаге (очередь, трасса, отсчёт)";
  for (int r = 0; r < N; r++) { uint64_t sd = rng(); forked([&] { rng.seed(sd);
    bootWorld(); phones.clear(); Phone a; phones = {&a}; a.connect(0x0204A8C0); run(2500); a.send("@auth skiliberty"); run(1500);
    for (int k = 0; k < 600; k++) {
      int b = 1 + R(70);
      switch (R(9)) {
        case 0: a.send("@pult Q " + std::to_string(b)); break;
        case 1: a.send("@pult X " + std::to_string(b)); break;
        case 2: { std::string l = std::string("@pult L ") + (R(3) ? "a" : "r"); for (int i = 0; i < R(30); i++) l += " " + std::to_string(1 + R(70)); a.send(l); break; }
        case 3: SB.line(startLine(b)); break;
        case 4: SB.line(startLine(SB.num)); break;
        case 5: SB.line("Fin: 00-00-" + std::to_string(10 + R(80)) + "-" + std::to_string(10 + R(89))); break;
        case 6: { std::string o = "@pult O"; for (int i = 0; i < R(6); i++) o += " " + std::to_string(1 + R(70)) + ":" + std::to_string(R(90)); a.send(o); break; }
        case 7: a.send(R(2) ? "@pult H 3" : "@pult W " + std::to_string(b) + " " + std::to_string(1 + R(70))); break;
        case 8: if (R(4) == 0) { airUp = !airUp; } else a.send("@pult C"); break;
      }
      for (int t = 0; t < 10; t++) { run(5 + R(60)); pultInvariants("шаг"); }
    }
  }); }
  soak:
  // М14. Три часа работы: очереди и буферы не растут без предела, номера журнала идут подряд.
  V.cur = "мост+пульт: три часа работы без утечек";
  forked([&] {
    bootWorld(); phones.clear(); Phone a; phones = {&a}; a.connect(0x0204A8C0); run(2500); a.send("@auth skiliberty"); run(1500);
    a.send("@pult Z 6"); size_t maxTxq = 0; int maxPend = 0, lines = 0; std::vector<std::string> sentL;
    for (int min = 0; min < 180; min++) {
      std::string l = "@pult L a"; for (int i = 0; i < 4; i++) l += " " + std::to_string(1 + (min * 4 + i) % 200); a.send(l);
      for (int s = 0; s < 60; s++) { run(1000); if (R(8) == 0) { std::string f = "Fin: 00-00-" + std::to_string(20 + R(60)) + "-" + std::to_string(10 + R(89)); SB.line(f); sentL.push_back(f); lines++; }
        if (R(6) == 0 && SB.armed) { sentL.push_back(startLine(SB.num)); SB.line(sentL.back()); SB.armed = false; lines++; } }
      g_dev = &bd; for (auto& p : bfw::phones) maxTxq = std::max<size_t>(maxTxq, p.txq.length());
      g_dev = &pd; int pend = 0; for (auto& p : pfw::pending) pend += p.used; maxPend = std::max(maxPend, pend); g_dev = &bd;
      if (a.lines.size() > 400000) a.lines.erase(a.lines.begin(), a.lines.begin() + 300000);
    }
    { std::string all = g_fs["/log.old"] + g_fs["/log.txt"]; int miss = 0; size_t pos = 0;
      for (auto& l : sentL) { size_t q = all.find(";" + l + "\n", pos); if (q == std::string::npos) { if (miss++ < 3) { printf("  нет в журнале: «%s» (до него %zu)\n", l.c_str(), pos); size_t a0 = pos > 300 ? pos - 300 : 0; printf("---журнал рядом---\n%s\n---\n", all.substr(a0, 600).c_str()); g_dev = &bd; printf("USB рядом: %s\n", bd.ser[0].out.size() > 0 ? "" : "пусто"); } } else pos = q; } }
    run(3000); g_dev = &bd; if ((int)bfw::logSeq != lines) V.bad("в журнале " + std::to_string(bfw::logSeq) + " записей, строк " + std::to_string(lines));
    if (maxTxq > 4096) V.bad("очередь телефона в мосту " + std::to_string(maxTxq));
    if (maxPend > 20) V.bad("у пульта висело неподтверждённых " + std::to_string(maxPend));
    printf("  3 ч: строк датчика %d, журнал %u, max очередь телефону %zu Б, max неподтверждённых у пульта %d\n", lines, bfw::logSeq, maxTxq, maxPend);
  });
  if (argc > 3) goto out;
  nvs:
  // М15. Испорченная память настроек (NVS) у пульта и моста: включение без падения (санитайзеры).
  V.cur = "мост+пульт: испорченная память настроек";
  for (int r = 0; r < N * 4; r++) { uint64_t sd = rng(); forked([&] { rng.seed(sd);
    bd = Dev(); pd = Dev(); g_fs.clear();
    const char* pk[] = {"queue", "course", "course_ms", "ghost_ms", "ivals"}; for (auto* k : pk) pd.nvs["pult"][k] = junk(R(600));
    pd.nvs["pult"]["brMac"] = junk(R(9)); pd.nvs["pult"]["defSec"] = junk(3); pd.nvs["pult"]["ch"] = junk(2);
    const char* bk[] = {"pass", "admin", "mac", "name", "lmac", "appass", "stassid", "stapass"}; for (auto* k : bk) bd.nvs["bridge"][k] = junk(R(80));
    bd.nvs["bridge"]["pultmac"] = junk(R(9)); g_fs["/log.txt"] = junk(R(3000)); g_fs["/log.old"] = junk(R(3000));
    bootWorld(false); Phone a; phones = {&a}; a.connect(0x0204A8C0); run(3000); a.send("@log 0"); run(3000);
    pultInvariants("после включения");
  }); }
  out:
  for (auto& [k, v] : V.runs) printf("%-62s прогонов %4d  нарушений %d\n", k.c_str(), v, V.n[k]);
}
