#include "world.h"
static std::string startLine(int i) { char b[64]; snprintf(b, 64, "Start %d: 26/12/08 10-%02d-%02d", i % 999 + 1, (i / 60) % 60, i % 60); return b; }
int main(int argc, char** argv) {
  rng.seed(argc > 1 ? atoll(argv[1]) : 5); int N = argc > 2 ? atoi(argv[2]) : 6;
  // М9. Журнал переполняется (256 КБ → «старый» файл): @log после перезапуска отдаёт все записи из обоих файлов, по разу.
  V.cur = "мост: журнал через смену файла (256 КБ)";
  for (int r = 0; r < N; r++) { uint64_t sd = rng(); forked([&] { rng.seed(sd);
    bootWorld(true, false); phones.clear(); Phone a; phones = {&a}; a.connect(0x0204A8C0); run(1500); a.send("@auth skiliberty"); run(1000);
    int n = 5200 + R(600);   // строк ~ 50 байт → больше 256 КБ
    for (int i = 0; i < n; i++) { SB.line(startLine(i)); if (i % 50 == 0) run(30); }
    run(2000); size_t from = a.lines.size(); a.send("@log " + std::to_string(n - 300)); run(20000);
    int recs = 0, last = 0, order = 1; for (size_t i = from; i < a.lines.size(); i++) if (a.lines[i].rfind("@rec ", 0) == 0) { int s = atoi(a.lines[i].c_str() + 5); if (s <= last) order = 0; last = s; recs++; }
    if (recs != 300 || !order) V.bad("после смены файла выгружено " + std::to_string(recs) + " из 300" + (order ? "" : ", не по порядку"));
  }); }
  // М10. Восемь телефонов, девятый: неавторизованного вытесняют, авторизованных — никогда.
  V.cur = "мост: девятый телефон";
  for (int r = 0; r < N; r++) { uint64_t sd = rng(); forked([&] { rng.seed(sd);
    bootWorld(true, false); phones.clear(); std::vector<Phone*> ps;
    for (int i = 0; i < 8; i++) { auto* p = new Phone(); ps.push_back(p); phones.push_back(p); p->connect(0x0204A8C0 + (i << 24)); run(300); if (i != 3) p->send("@auth skiliberty"); run(300); }
    auto* p9 = new Phone(); phones.push_back(p9); p9->connect(0x0A04A8C0); run(1500); p9->send("@auth skiliberty"); run(1500);
    if (!p9->has("@auth ok")) V.bad("девятый не вошёл, хотя был телефон без пароля");
    for (int i = 0; i < 8; i++) if (i != 3 && !ps[i]->c->open) V.bad("вытеснен телефон с паролем № " + std::to_string(i));
    auto* p10 = new Phone(); phones.push_back(p10); p10->connect(0x0B04A8C0); run(1500);
    if (!p10->has("@err к мосту уже подключено")) V.bad("десятому не сказали, что мест нет");
  }); }
  // М11. Чужой телефон подбирает пароль: вошедший оператор продолжает работать, блок растёт 30 с → 1 → 2 мин.
  V.cur = "мост: подбор пароля не мешает вошедшему";
  for (int r = 0; r < N; r++) { uint64_t sd = rng(); forked([&] { rng.seed(sd);
    bootWorld(true, false); phones.clear(); Phone op, bad; phones = {&op, &bad}; op.connect(0x0204A8C0); run(1000); op.send("@auth skiliberty"); run(1000);
    bad.connect(0x0304A8C0); run(1000);
    for (int i = 0; i < 25; i++) { bad.send("@auth guess" + std::to_string(i)); run(300); }
    size_t m = op.lines.size(); SB.line("Fin: 00-00-31-00"); run(500);
    bool got = false; for (size_t i = m; i < op.lines.size(); i++) if (op.lines[i] == "Fin: 00-00-31-00") got = true;
    if (!got) V.bad("оператор не получил финиш во время подбора пароля");
    bool locked = false; for (auto& l : bad.lines) if (l.find("заблокирован") != std::string::npos || l.find("подождите") != std::string::npos) locked = true;
    if (!locked) V.bad("подбор пароля не заблокирован");
  }); }
  // М12. Пароль моста: короче 6 — отказ, пустой по сети — отказ, по USB — снимается.
  V.cur = "мост: правила пароля";
  forked([&] {
    bootWorld(true, false); phones.clear(); Phone a; phones = {&a}; a.connect(0x0204A8C0); run(1000); a.send("@auth skiliberty"); run(1000);
    a.send("@setpass abc12"); run(300); if (!a.has("@err пароль моста не короче")) V.bad("короткий пароль принят");
    a.send("@setpass"); run(300); if (!a.has("@err снять пароль можно только по USB")) V.bad("пароль снят по сети");
    g_dev = &bd; for (char c : std::string("@setpass\n")) Serial.in.push_back(c); run(300);
    if (bd.ser[0].out.find("@ok пароль снят") == std::string::npos) V.bad("по USB пароль не снят");
  });
  for (auto& [k, v] : V.runs) printf("%-60s прогонов %4d  нарушений %d\n", k.c_str(), v, V.n[k]);
}
