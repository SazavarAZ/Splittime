#include "world.h"
static std::string startLine(int bib) { char b[64]; snprintf(b, 64, "Start %d: 26/12/08 10-%02d-%02d", bib, (g_ms / 60000) % 60, (g_ms / 1000) % 60); return b; }
static std::string finLine(double s) { int cs = (int)llround(s * 100); char b[40]; snprintf(b, 40, "Fin: %02d-%02d-%02d-%02d", cs / 360000, cs / 6000 % 60, cs / 100 % 60, cs % 100); return b; }
// Приложение (как ведёт себя BLEManager): при подключении шлёт @auth сохранённым паролем один раз; отключили — через 2 с снова.
struct AppLink { Phone ph; uint32_t ip; std::string pw; uint32_t dropAt = 0; size_t seen = 0; bool rememberRejected = false; std::string rejected; int fails = 0;
  void start() { ph = Phone(); ph.connect(ip); phones.push_back(&ph); sentAuth = false; }
  bool sentAuth = false;
  void tick() {
    if (!ph.c) return;
    for (; seen < ph.lines.size(); seen++) { auto& l = ph.lines[seen];
      if (l == "@auth required" && !sentAuth) { sentAuth = true; if (!(rememberRejected && pw == rejected)) ph.send("@auth " + pw); }
      if (l == "@auth fail") { fails++; rejected = pw; } }
    if (!ph.c->open && !dropAt) dropAt = g_ms + 2000;
    if (dropAt && (int32_t)(g_ms - dropAt) >= 0) { dropAt = 0; phones.erase(std::remove(phones.begin(), phones.end(), &ph), phones.end()); start(); seen = 0; }
  }
};
static void runApps(std::vector<AppLink*> apps, uint32_t ms) { uint32_t end = g_ms + ms; while ((int32_t)(end - g_ms) > 0) { tick(); for (auto* a : apps) a->tick(); } }

int main(int argc, char** argv) {
  rng.seed(argc > 1 ? atoll(argv[1]) : 5); int N = argc > 2 ? atoi(argv[2]) : 30;

  // М1. Владелец сменил пароль моста, у второго телефона (iPad финиша) — старый. Сможет ли оператор войти снова через 5 мин?
  for (int fix = 0; fix < 2; fix++) {
    V.cur = fix ? "мост+приложение: старый пароль у второго телефона (с исправлением)" : "[до правки] мост+приложение: старый пароль у второго телефона";
    for (int r = 0; r < N; r++) { uint64_t sd = rng(); forked([&] { rng.seed(sd);
      bootWorld(true, false); phones.clear();
      AppLink op{Phone(), 0x0204A8C0, "skiliberty"}, ipad{Phone(), 0x0304A8C0, "skiliberty"};
      op.rememberRejected = ipad.rememberRejected = fix;
      op.start(); runApps({&op}, 2000);
      op.ph.send("@setpass newpass123"); op.pw = "newpass123"; runApps({&op}, 2000);
      ipad.start(); runApps({&op, &ipad}, 3000);
      runApps({&op, &ipad}, 240000 + R(120000));
      // у оператора рвётся Wi-Fi (телефон в кармане)
      op.ph.c->open = false; runApps({&op, &ipad}, 6000);
      bool authed = false; for (auto& l : op.ph.lines) if (l == "@auth ok") authed = true;
      if (!authed) { std::string last; for (auto& l : op.ph.lines) last = l; V.bad("оператор не вошёл после обрыва: «" + last + "»; неверных паролей iPad: " + std::to_string(ipad.fails)); }
    }); }
  }

  // М2. Журнал моста: каждая строка датчика — в журнале ровно один раз; «@log N» после перезагрузки моста отдаёт всё, что после N.
  V.cur = "мост: журнал и @log после перезагрузки";
  for (int r = 0; r < N; r++) { uint64_t sd = rng(); forked([&] { rng.seed(sd);
    bootWorld(true, false); phones.clear();
    Phone ph; phones.push_back(&ph); ph.connect(0x0204A8C0); run(1500); ph.send("@auth skiliberty"); run(1500);
    std::vector<std::string> sent; int lines = 20 + R(60);
    for (int i = 0; i < lines; i++) {
      std::string l = R(2) ? startLine(100 + i) : finLine(20 + i * 0.37);
      SB.line(l); sent.push_back(l); run(50 + R(400));
      if (R(25) == 0) { bfw::serviceCmdAt = 0; g_dev = &bd; uint32_t keep = g_ms; bfw::setup(); g_ms = keep; phones.clear(); ph = Phone(); phones.push_back(&ph); ph.connect(0x0204A8C0); run(1500); ph.send("@auth skiliberty"); run(1000); }
    }
    run(1000); size_t from = ph.lines.size(); ph.send("@log 0"); run(8000);
    std::vector<std::string> recs; for (size_t i = from; i < ph.lines.size(); i++) if (ph.lines[i].rfind("@rec ", 0) == 0) { auto w = words(ph.lines[i]); std::string t; for (size_t k = 4; k < w.size(); k++) t += (k > 4 ? " " : "") + w[k]; recs.push_back(t); }
    if (recs != sent) V.bad("в журнале " + std::to_string(recs.size()) + " записей, строк датчика было " + std::to_string(sent.size()));
  }); }

  // М3. Два телефона: наблюдатель не шлёт команды датчику; оператор пропал — роль держится минуту; потом её берёт второй.
  V.cur = "мост: роли оператора и наблюдателя";
  for (int r = 0; r < N; r++) { uint64_t sd = rng(); forked([&] { rng.seed(sd);
    bootWorld(true, false); phones.clear();
    Phone a, b; phones = {&a, &b}; a.connect(0x0204A8C0); run(1500); a.send("@auth skiliberty"); run(1000);
    b.connect(0x0304A8C0); run(1500); b.send("@auth skiliberty"); run(1000);
    size_t n0 = SB.cmds.size(); b.send("#n077"); run(500);
    if (SB.cmds.size() != n0) V.bad("наблюдатель отправил команду датчику");
    if (!b.has("@err команды датчику только у оператора")) V.bad("наблюдателю не сказали, почему команда не ушла");
    a.c->open = false; run(3000);
    // третий телефон входит, пока роль ждёт прежнего оператора, — роль ему не достаётся
    Phone c; phones.push_back(&c); c.connect(0x0504A8C0); run(1500); c.send("@auth skiliberty"); run(1500);
    if (c.has("@ok operator")) V.bad("роль досталась телефону, вошедшему в минуту ожидания прежнего оператора");
    // прежний оператор вернулся (тот же адрес) — роль снова у него
    phones.erase(phones.begin()); Phone a2; phones.push_back(&a2); a2.connect(0x0204A8C0); run(1500); a2.send("@auth skiliberty"); run(1500);
    if (!a2.has("@ok operator")) V.bad("вернувшийся оператор не получил роль обратно");
    if (b.has("@ok operator") || c.has("@ok operator")) V.bad("роль ушла другому телефону");
  }); }

  // М4. Пароль владельца: по сети не задаётся; 5 неверных — блок 5 мин; @factory его не стирает; эхо USB без паролей.
  V.cur = "мост: системный пароль владельца";
  for (int r = 0; r < N; r++) { uint64_t sd = rng(); forked([&] { rng.seed(sd);
    bootWorld(true, false); phones.clear();
    g_dev = &bd; std::string adm = "Adm" + std::to_string(10000 + R(80000)) + "x"; for (char c : "@setadmin " + adm + "\n") Serial.in.push_back(c); run(500);
    Phone a; phones = {&a}; a.connect(0x0204A8C0); run(1500); a.send("@auth skiliberty"); run(1000);
    a.send("@setadmin hacker123"); run(300); if (!a.has("@err системный пароль задаётся только по USB")) V.bad("@setadmin по сети не отклонён");
    a.send("@setpass abcdefg1"); run(300); if (!a.has("@err") ) V.bad("@setpass без системного пароля прошёл");
    for (int i = 0; i < 5; i++) { a.send("@admin wrong" + std::to_string(i) + " @setpass abcdefg1"); run(200); }
    size_t m = a.lines.size(); a.send("@admin " + adm + " @setpass abcdefg1"); run(300);
    bool locked = false; for (size_t i = m; i < a.lines.size(); i++) if (a.lines[i].find("заблокирован") != std::string::npos) locked = true;
    if (!locked) V.bad("после 5 неверных системных паролей верный сразу прошёл");
    run(301000); m = a.lines.size(); a.send("@admin " + adm + " @setpass abcdefg1"); run(500);
    bool ok = false; for (size_t i = m; i < a.lines.size(); i++) if (a.lines[i].rfind("@ok пароль установлен", 0) == 0) ok = true;
    if (!ok) V.bad("через 5 мин верный системный пароль не принят");
    g_dev = &bd; std::string usb = bd.ser[0].out;
    if (usb.find(adm) != std::string::npos) V.bad("системный пароль виден в мониторе порта");
    if (usb.find("abcdefg1") != std::string::npos && usb.find("> @admin ****") == std::string::npos) V.bad("пароль моста виден в мониторе порта");
  }); }
  for (auto& [k, v] : V.runs) printf("%-70s прогонов %4d  нарушений %d\n", k.c_str(), v, V.n[k]);
}
