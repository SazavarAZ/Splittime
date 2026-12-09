// Стенд пульта: настоящая прошивка + поддельный мост + виртуальный датчик.
#include "glob.cpp"
#include "pult.cpp"
#include <random>
#include <set>
static std::mt19937_64 rng(1);
static int R(int n) { return (int)(rng() % (uint64_t)n); }
static double RD(double a, double b) { return a + (b - a) * (double)(rng() % 1000000) / 1e6; }
static const uint8_t BR[6] = {2, 2, 2, 2, 2, 2};

struct Viol { std::map<std::string, int> n, runs; std::string cur;
  void run() { runs[cur]++; }
  void bad(const std::string& m) { if (++n[cur] <= 3) printf("НАРУШЕНИЕ [%s]: %s\n", cur.c_str(), m.c_str()); } } V;

// Виртуальный датчик: #n — номер, #T — взвод, #c — сброс (занят 3 с), настройки снимают взвод.
struct Sensor {
  int num = 0; bool armed = false; uint32_t busyUntil = 0; std::vector<std::string> cmds;
  bool needArm = true;   // калитка: старт только во взведённом состоянии
  void cmd(const std::string& c) {
    cmds.push_back(c); if (getenv("SC") && g_ms > (uint32_t)atoi(getenv("SC")) && g_ms < (uint32_t)atoi(getenv("SC")) + 15000) printf("      датчик t=%u %s\n", g_ms, c.c_str());
    if (c.rfind("#n", 0) == 0) num = atoi(c.c_str() + 2);
    else if (c == "#T") { if (!busyUntil || (int32_t)(g_ms - busyUntil) >= 0) armed = true; }
    else if (c == "#c") { armed = false; busyUntil = (g_ms + 3000) | 1; }
    else if (c == "#u" || c == "#l") {}
    else armed = false;   // #o3, #f.., #a.. — настройка снимает взвод
  }
};

// Поддельный мост: отвечает на H и P, подтверждает D, раздаёт события, шлёт пульту строки и команды.
struct Bridge {
  bool up = true; double drop = 0; bool sensorOn = true, phoneOn = true; bool noAcks = false;
  std::vector<std::string> events;          // «E…» от пульта (уже без повторов), в порядке прихода
  std::set<uint16_t> seen; Sensor* sensor = nullptr;
  uint16_t seq = 100; std::map<uint16_t, std::string> unacked; std::map<uint16_t, uint32_t> sentAt;
  std::vector<std::pair<const uint8_t*, std::string>> inbox;   // пакеты пульта
  void toPult(const std::string& s) { if (!up || (drop > 0 && RD(0, 1) < drop)) return; g_recv(BR, (const uint8_t*)s.data(), (int)s.size()); }
  void send(char kind, const std::string& body) {
    char h[8]; snprintf(h, 8, "D%04X", seq); std::string m = std::string(h) + kind + body;
    unacked[seq] = m; sentAt[seq] = g_ms; seq++; toPult(m);
  }
  void line(const std::string& l) { send('L', l); }
  void app(const std::string& c) { send('U', c); }
  void onAir(const uint8_t* mac, const uint8_t* d, size_t n) {
    std::string s((const char*)d, n);
    if (getenv("SC") && g_ms > (uint32_t)atoi(getenv("SC")) && g_ms < (uint32_t)atoi(getenv("SC")) + 5000 && s[0] != 'P' && s[0] != 'H') printf("      эфир t=%u up=%d %s%s\n", g_ms, up, s.c_str(), s[0] == 'D' && s.size() >= 6 && seen.count((uint16_t)strtoul(s.substr(1, 4).c_str(), nullptr, 16)) ? " (повтор)" : "");
    if (!up || (drop > 0 && RD(0, 1) < drop)) return;
    if (s[0] == 'H') { toPult("h"); return; }
    if (s[0] == 'P') { toPult(std::string("p") + (sensorOn ? "1" : "0") + "," + (phoneOn ? "1" : "0")); return; }
    if (s[0] == 'K') { uint16_t q = (uint16_t)strtoul(s.c_str() + 1, nullptr, 16); unacked.erase(q); return; }
    if (s[0] == 'D' && s.size() >= 6) {
      uint16_t q = (uint16_t)strtoul(s.substr(1, 4).c_str(), nullptr, 16);
      char k[8]; snprintf(k, 8, "K%04X", q); if (!noAcks) toPult(k);
      if (seen.count(q)) return; seen.insert(q);
      char kind = s[5]; std::string body = s.substr(6);
      if (kind == 'E') events.push_back(body);
      else if (kind == 'C' && sensor) sensor->cmd(body);
    }
  }
  void tick() { for (auto& [q, m] : unacked) if (g_ms - sentAt[q] > 300) { sentAt[q] = g_ms; toPult(m); } }
};
static Bridge B; static Sensor S;
static int g_keyR = -1, g_keyC = -1; static bool g_startBtn = false;
static int readHook(int p) {
  if (p == PIN_START) return g_startBtn ? LOW : HIGH;
  if (g_keyR >= 0) for (int c = 0; c < 4; c++) if (p == COL_PINS[c]) return (c == g_keyC && g_pin[ROW_PINS[g_keyR]] == LOW) ? LOW : HIGH;
  if (p == PIN_CHG) return HIGH;
  auto it = g_pin.find(p); return it == g_pin.end() ? HIGH : it->second;
}

static void boot(bool wipe = true) {
  if (wipe) { g_nvs.clear(); }
  // сбросить глобальные переменные прошивки к начальным
  qn = cn = gn = rn = ivn = 0; defaultSec = DEFAULT_SEC; armed = false; armAt = 0; armedFor = 0; cdState = CD_IDLE; cdEnd = gateSince = lastStartMs = lastEnqueueMs = 0;
  autoPaused = false; lastBeepSec = -1; lastSplit = ""; bestTxt = ""; bestCs = 0xFFFFFFFF; screen = SCR_START; menuMode = false; menuEdit = 0;
  clearConfirmUntil = settleUntil = 0; entryLen = 0; entry[0] = 0; flashText = ""; flashUntil = 0; buzzUntil = 0;
  haveBridge = false; bridgeOnline = false; lastPong = lastPing = lastHello = helloStart = 0; sensorConnected = phoneConnected = false;
  memset(pending, 0, sizeof(pending)); txOrder = 0; memset(seenSeq, 0, sizeof(seenSeq)); seenPos = 0;
  B = Bridge(); S = Sensor(); B.sensor = &S; g_readHook = readHook;
  g_airOut = [](const uint8_t* m, const uint8_t* d, size_t n) { B.onAir(m, d, n); };
  setup();
}
static std::vector<std::string> flashes;
static void step(uint32_t ms) {
  uint32_t end = g_ms + ms;
  while ((int32_t)(end - g_ms) > 0) {
    std::string before = flashText.s; uint32_t fu = flashUntil;
    loop(); B.tick();
    if (flashText.s != before || flashUntil != fu) flashes.push_back(flashText.s);
  }
}
static void pressStartBtn() { g_startBtn = true; step(80); g_startBtn = false; step(80); }
static void key(char k, uint32_t hold = 60) {
  // клавиатура: найти строку/столбец
  int r = -1, c = -1; for (int i = 0; i < 4; i++) for (int j = 0; j < 4; j++) if (KEYMAP[i][j] == k) { r = i; c = j; }
  // scanKeys читает столбцы после опускания строки: эмулируем через digitalRead столбца при опущенной строке
  g_keyR = r; g_keyC = c; step(hold); g_keyR = g_keyC = -1; step(60);
}
