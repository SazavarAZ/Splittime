// Мир стенда: настоящая прошивка моста + настоящая прошивка пульта + модель платы датчика + телефоны по TCP.
#include "bridge_host.h"
#include "glob.cpp"
#include "bglob.cpp"
namespace bfw {
#ifndef BRIDGE_SRC
#define BRIDGE_SRC "bridge.cpp"
#endif
#include BRIDGE_SRC
}
namespace pfw {
#ifndef PULT_SRC
#define PULT_SRC "pult.cpp"
#endif
#include PULT_SRC
}
#include <random>
#include <set>
#include <sstream>
static std::mt19937_64 rng(1);
static int R(int n) { return (int)(rng() % (uint64_t)n); }
static double RD(double a, double b) { return a + (b - a) * (double)(rng() % 1000000) / 1e6; }
struct Viol { std::map<std::string, int> n, runs; std::string cur;
  void run() { runs[cur]++; }
  void bad(const std::string& m) { if (++n[cur] <= 3) printf("НАРУШЕНИЕ [%s]: %s\n", cur.c_str(), m.c_str()); } } V;
static std::vector<std::string> words(const std::string& s) { std::istringstream is(s); std::vector<std::string> w; std::string x; while (is >> x) w.push_back(x); return w; }

static Dev bd, pd;
static const uint8_t MAC_B[6] = {0xA6, 5, 4, 3, 2, 1}, MAC_P[6] = {0x24, 0xAA, 0xBB, 0xCC, 0xDD, 0x01};
struct Air { uint32_t at; bool toPult; std::string data; };
static std::deque<Air> air; static double airDrop = 0; static bool airUp = true; static bool pultOn = true;

// Модель платы датчика (плата А) и самого датчика: принимает «S<команда>», шлёт «H2» и «S<строка>».
struct SensorBoard {
  bool linked = true; int num = 0; bool armed = false; uint32_t busyUntil = 0; std::vector<std::string> cmds; uint32_t lastH = 0;
  void fromBridge(const std::string& frame) {
    if (frame.empty()) return;
    if (frame[0] == 'S') { std::string c = frame.substr(1); while (!c.empty() && (c.back() == '\r' || c.back() == '\n')) c.pop_back(); cmd(c); }
  }
  void cmd(const std::string& c) {
    if (!linked) return;
    cmds.push_back(c);
    if (c.rfind("#n", 0) == 0) num = atoi(c.c_str() + 2);
    else if (c == "#T") { if (!busyUntil || (int32_t)(g_ms - busyUntil) >= 0) armed = true; }
    else if (c == "#c") { armed = false; busyUntil = (g_ms + 3000) | 1; }
    else if (c == "#e" || c == "?z" || c == "#v" || c == "#u" || c == "#l") {}
    else if (c.size() >= 2 && c[0] == '#' && strchr("fahypoibw!jdt", c[1])) armed = false;
  }
  void toBridge(const std::string& frame) { g_dev = &bd; for (char ch : frame) Serial2.in.push_back(ch); Serial2.in.push_back('\n'); }
  void line(const std::string& l) { if (linked) toBridge("S" + l); }
  void tick() { if (g_ms - lastH > 1000) { lastH = g_ms; toBridge(linked ? "H2" : "H0"); } }
};
static SensorBoard SB;

struct Phone { HostConn* c = nullptr; std::string buf; std::vector<std::string> lines; size_t read = 0; uint32_t lastPing = 0; bool pings = true;
  void connect(uint32_t ip) { c = new HostConn(); c->ip = ip; g_pendingConns.push_back(c); }
  void send(const std::string& s) { if (c) c->in += s + "\r\n"; }
  void pump() { if (!c) return; if (pings && c->open && g_ms - lastPing > 5000) { lastPing = g_ms; c->in += "@ping\r\n"; } buf += c->out; c->out.clear(); size_t p; while ((p = buf.find('\n')) != std::string::npos) { std::string l = buf.substr(0, p); if (!l.empty() && l.back() == '\r') l.pop_back(); lines.push_back(l); buf.erase(0, p + 1); } }
  bool has(const std::string& pre, size_t from = 0) { for (size_t i = from; i < lines.size(); i++) if (lines[i].rfind(pre, 0) == 0) return true; return false; }
};

static void airSend(bool toPult, const uint8_t* d, size_t n) { if (!airUp || (airDrop > 0 && RD(0, 1) < airDrop)) return; air.push_back({g_ms + 2 + (uint32_t)R(6), toPult, std::string((const char*)d, n)}); }
static void bootWorld(bool wipe = true, bool withPult = true) {
  if (wipe) { bd = Dev(); pd = Dev(); g_fs.clear(); }
  air.clear(); g_pendingConns.clear(); SB = SensorBoard();
  g_dev = &bd; bd.air = [](const uint8_t*, const uint8_t* d, size_t n) { airSend(true, d, n); };
  g_dev = &pd; pd.air = [](const uint8_t*, const uint8_t* d, size_t n) { airSend(false, d, n); };
  pd.hook = [](int p) { if (p == pfw::PIN_CHG) return HIGH; auto it = g_dev->pin.find(p); return it == g_dev->pin.end() ? HIGH : it->second; };
  g_dev = &bd; bfw::setup();
  pultOn = withPult;
  if (withPult) { g_dev = &pd; pfw::qn = pfw::cn = pfw::rn = 0; pfw::haveBridge = false; pfw::bridgeOnline = false; pfw::setup(); }
  g_dev = &bd;
}
static std::vector<Phone*> phones;
static void tick() {
  // эфир
  while (!air.empty() && (int32_t)(g_ms - air.front().at) >= 0) {
    Air a = air.front(); air.pop_front();
    if (a.toPult) { if (!pultOn) continue; g_dev = &pd; if (pd.recv) pd.recv(MAC_B, (const uint8_t*)a.data.data(), (int)a.data.size()); }
    else { g_dev = &bd; if (bd.recv) bd.recv(MAC_P, (const uint8_t*)a.data.data(), (int)a.data.size()); }
  }
  g_dev = &bd; uint32_t t0 = g_ms; bfw::loop(); g_ms = t0;    // мост: delay(2) не двигает общие часы
  // плата датчика читает, что мост ей написал
  { std::string& o = bd.ser[2].out; size_t p; while ((p = o.find('\n')) != std::string::npos) { SB.fromBridge(o.substr(0, p)); o.erase(0, p + 1); } }
  SB.tick();
  if (pultOn) { g_dev = &pd; t0 = g_ms; pfw::loop(); g_ms = t0; }
  for (auto* p : phones) p->pump();
  g_dev = &bd; g_ms += 5;
}
static void run(uint32_t ms) { uint32_t end = g_ms + ms; while ((int32_t)(end - g_ms) > 0) tick(); }

#include <unistd.h>
#include <sys/wait.h>
// Каждый прогон — в отдельном процессе: у прошивок глобальные переменные, setup() их не обнуляет.
template <class F> static void forked(F fn) {
  fflush(stdout); int fd[2]; pipe(fd); pid_t pid = fork();
  if (pid == 0) { close(fd[0]); int n0 = V.n[V.cur]; fn(); int n = V.n[V.cur] - n0; write(fd[1], &n, sizeof n); fflush(stdout); _exit(0); }
  close(fd[1]); int n = 0; if (read(fd[0], &n, sizeof n) != sizeof n) { n = 1; printf("ПРОГОН УПАЛ [%s]\n", V.cur.c_str()); } close(fd[0]);
  int st; waitpid(pid, &st, 0); V.runs[V.cur]++; if (n) V.n[V.cur] += n;
}
