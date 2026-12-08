#include "world.h"
int main() {
  // М8. Контракт: каждая служебная команда, которую строит приложение, мост знает (нет «неизвестная команда»).
  const char* app[] = {"@scan", "@loginfo", "@status", "@pult R", "@pult", "@bat", "@ping", "@help", "@ver", "@time 1797000000000",
    "@log 0", "@log 15", "@share http://192.168.4.2:8080/s?k=abc", "@operator force", "@operator allow", "@operator deny", "@diag",
    "@pult Z 10", "@pult I 7 25", "@pult Q 12", "@pult X 12", "@pult W 12 13", "@pult O 7:12 12:5", "@pult L r 1 2 3", "@pult L a 4 5",
    "@pult H 3", "@pult C", "@wifi", "@connect 00:21:13:01:84:65", "@forget", "@disconnect force", "@linkreset", "@setpass abcdef12", "@logclear force"};
  V.cur = "контракт: команды приложения → мост";
  forked([&] {
    bootWorld(); phones.clear(); Phone a; phones = {&a}; a.connect(0x0204A8C0); run(2500); a.send("@auth skiliberty"); run(1500);
    for (auto* c : app) { size_t m = a.lines.size(); a.send(c); run(1200);
      for (size_t i = m; i < a.lines.size(); i++) if (a.lines[i].find("неизвестн") != std::string::npos) V.bad(std::string(c) + " → " + a.lines[i]); }
  });
  for (auto& [k, v] : V.runs) printf("%-70s прогонов %4d  нарушений %d\n", k.c_str(), v, V.n[k]);
}
