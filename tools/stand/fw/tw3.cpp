#include "world.h"
static std::string junk(int n) { const char* al = "0123456789 :;-#@ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefgrstxyz\t\x01\xff\xd0\x9f"; std::string s; for (int i = 0; i < n; i++) s += al[R(strlen(al))]; return s; }
static std::string startLine(int bib) { char b[64]; snprintf(b, 64, "Start %d: 26/12/08 10-%02d-%02d", bib, (g_ms / 60000) % 60, (g_ms / 1000) % 60); return b; }
int main(int argc, char** argv) {
  rng.seed(argc > 1 ? atoll(argv[1]) : 5); int N = argc > 2 ? atoi(argv[2]) : 20; const char* only = argc > 3 ? argv[3] : "";
  // М6. Мусор всем входам моста сразу (телефоны, плата датчика, эфир, USB) — без выхода за память (санитайзеры).
  const char* cmds[] = {"@auth ", "@setpass ", "@admin ", "@operator ", "@log ", "@loginfo", "@logclear ", "@pult ", "@pult L a ", "@pult O ", "@connect ", "@wifi ", "@time ", "@share ", "@factory ", "@t ", "@diag", "@ver", "@scan", "#n", "#", "?z", ""};
  if (!*only || !strcmp(only, "fuzz")) { V.cur = "мост+пульт: мусор на всех входах";
  for (int r = 0; r < N; r++) { uint64_t sd = rng(); forked([&] { rng.seed(sd);
    bootWorld(); phones.clear(); Phone a, b; phones = {&a, &b}; a.connect(0x0204A8C0); b.connect(0x0304A8C0); run(2000); a.send("@auth skiliberty"); b.send("@auth skiliberty"); run(1000);
    for (int k = 0; k < 400; k++) {
      switch (R(7)) {
        case 0: (R(2) ? a : b).send(std::string(cmds[R(23)]) + junk(R(300))); break;
        case 1: SB.toBridge(std::string(1, "SHBDNEOMRX"[R(10)]) + junk(R(500))); break;
        case 2: { std::string p = junk(1 + R(250)); g_dev = &bd; if (bd.recv) bd.recv(MAC_P, (const uint8_t*)p.data(), (int)p.size()); break; }
        case 3: { std::string p = "D" + junk(4) + (R(2) ? "C" : "E") + junk(R(240)); g_dev = &bd; if (bd.recv) bd.recv(MAC_P, (const uint8_t*)p.data(), (int)p.size()); break; }
        case 4: { g_dev = &bd; std::string u = std::string(cmds[R(23)]) + junk(R(300)) + "\n"; for (char c : u) Serial.in.push_back(c); break; }
        case 5: SB.line(R(2) ? startLine(R(1000)) : "Fin: " + junk(R(40))); break;
        case 6: if (a.c) a.c->writable = R(3) != 0; break;
      }
      run(R(300));
    }
  }); } }
  // М7. Телефон перестал принимать (вышел из зоны): мост копит его строки, потом отключает; вернувшись, телефон
  // догружает журнал с последнего номера — ни одна строка датчика не теряется и не задваивается.
  if (!*only || !strcmp(only, "stall")) { V.cur = "мост: телефон не принимает — догрузка из журнала";
  for (int r = 0; r < N; r++) { uint64_t sd = rng(); forked([&] { rng.seed(sd);
    bootWorld(true, false); phones.clear(); Phone a; phones = {&a}; a.connect(0x0204A8C0); run(1500); a.send("@auth skiliberty"); run(1000);
    std::vector<std::string> sent; std::set<std::string> got; int lastSeq = 0;
    auto harvest = [&](Phone& p) { for (auto& l : p.lines) { if (l.rfind("Start", 0) == 0) got.insert(l);
        if (l.rfind("@logged ", 0) == 0) { int s = atoi(l.c_str() + 8); if (s > lastSeq) lastSeq = s; }
        if (l.rfind("@rec ", 0) == 0) { auto w = words(l); int s = atoi(w[1].c_str()); if (s > lastSeq) lastSeq = s; std::string t; for (size_t k = 4; k < w.size(); k++) t += (k > 4 ? " " : "") + w[k]; got.insert(t); } } };
    Phone* cur = &a; std::vector<Phone*> all = {&a};
    for (int i = 0; i < 60; i++) {
      std::string l = startLine(100 + i); SB.line(l); sent.push_back(l); run(200 + R(1500));
      if (R(15) == 0) { cur->c->writable = false; cur->pings = false; run(15000 + R(40000)); harvest(*cur);
        Phone* n = new Phone(); all.push_back(n); phones = {n}; n->connect(0x0204A8C0); run(1500); n->send("@auth skiliberty"); run(1000);
        n->send("@log " + std::to_string(lastSeq)); run(5000); cur = n; }
    }
    run(3000); for (auto* p : all) harvest(*p);
    int miss = 0; for (auto& s : sent) if (!got.count(s)) miss++;
    if (miss) V.bad("телефон не получил " + std::to_string(miss) + " из " + std::to_string(sent.size()) + " строк старта");
  }); } }
  for (auto& [k, v] : V.runs) printf("%-70s прогонов %4d  нарушений %d\n", k.c_str(), v, V.n[k]);
}
