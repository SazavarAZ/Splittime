#include "host.h"
uint32_t g_ms = 1000; static Dev g_defaultDev; Dev* g_dev = &g_defaultDev;
std::map<int,int>& g_devPin() { return g_dev->pin; }
std::function<int(int)>& g_devHook() { return g_dev->hook; }
HostSerial& g_devSer(int i) { return g_dev->ser[i]; }
std::map<std::string, std::map<std::string, std::string>>& g_devNvs() { return g_dev->nvs; }
esp_now_recv_cb_t& g_devRecv() { return g_dev->recv; }
std::function<void(const uint8_t*, const uint8_t*, size_t)>& g_devAir() { return g_dev->air; }
std::vector<std::string>& g_devScreen() { return g_dev->screen; }
std::vector<std::string> g_nvsErrors; HostWiFi WiFi_; int g_channel = 0; esp_now_send_cb_t g_sent;
