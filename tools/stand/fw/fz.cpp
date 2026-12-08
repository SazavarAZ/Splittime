// Мусор в эфире и в командах: прошивка пульта не должна выходить за массивы (сборка с санитайзерами).
#include "pultsim.h"
static std::string junk(int n) { const char* al = "0123456789 :;-#@ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefgrstxyz\x01\xff\xd0\x9f"; std::string s; for (int i = 0; i < n; i++) s += al[R(strlen(al))]; return s; }
int main(int argc, char** argv) {
  rng.seed(argc > 1 ? atoll(argv[1]) : 3); int N = argc > 2 ? atoi(argv[2]) : 200;
  const char* heads[] = {"I", "D", "Z", "Q", "L r", "L a", "X", "C", "W", "H", "R", "O", "K", ""};
  const char* lines[] = {"Start", "Fin:", "Res:", "Int 1:", "t1:", "invalid", "err", "vbat=", "@err ", "Num 5 Fin:", ""};
  for (int run = 0; run < N; run++) {
    boot(); step(2500);
    for (int a = 0; a < 300; a++) {
      switch (R(6)) {
        case 0: B.app(std::string(heads[R(14)]) + " " + junk(R(260))); break;
        case 1: B.line(std::string(lines[R(11)]) + junk(R(260))); break;
        case 2: { std::string p = junk(1 + R(250)); g_recv(BR, (const uint8_t*)p.data(), (int)p.size()); break; }
        case 3: { std::string p = "D" + junk(4) + (R(2) ? "U" : "L") + junk(R(245)); g_recv(BR, (const uint8_t*)p.data(), (int)p.size()); break; }
        case 4: key("0123456789ABCD*#"[R(16)], R(3) ? 60 : 2500); break;
        case 5: { std::string o = "O"; for (int i = 0; i < R(80); i++) o += " " + std::to_string(R(70000)) + ":" + std::to_string(R(5000000)); B.app(o); break; }
      }
      step(R(400));
    }
  }
  printf("мусор: прогонов %d по 300 действий — без выхода за память\n", N);
}
