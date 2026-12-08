#pragma once
#ifdef __clang__
// Прошивки пишутся под ESP32, где unsigned long — 32 бита; на 64-битном компьютере clang (macOS) считает
// «{.., millis() ..}» сужением и ошибкой. Для прошивок это не ошибка.
#pragma clang diagnostic ignored "-Wc++11-narrowing"
#endif
#include "host.h"
#define CONFIG_BT_ENABLED 1
#define CONFIG_BLUEDROID_ENABLED 1
#define CONFIG_BT_SPP_ENABLED 1
#define ESP_ARDUINO_VERSION_MAJOR 2
typedef int esp_err_t;
#define ESP_OK 0
#define ESP_FAIL -1
typedef void* SemaphoreHandle_t;
inline SemaphoreHandle_t xSemaphoreCreateMutex() { return (void*)1; }
inline int xSemaphoreTake(SemaphoreHandle_t, uint32_t) { return 1; }
inline int xSemaphoreGive(SemaphoreHandle_t) { return 1; }
typedef void (*TaskFunction_t)(void*);
inline int xTaskCreatePinnedToCore(TaskFunction_t, const char*, int, void*, int, void*, int) { return 1; }
inline void vTaskDelay(uint32_t) {}
#define pdMS_TO_TICKS(x) (x)
inline esp_err_t esp_task_wdt_init(int, bool) { return 0; }
inline esp_err_t esp_task_wdt_add(void*) { return 0; }
inline esp_err_t esp_task_wdt_reset() { return 0; }
extern int g_restarts;
struct HostESP { void restart() { g_restarts++; } uint32_t getFreeHeap() { return 120000; } uint32_t getMinFreeHeap() { return 90000; } uint32_t getMaxAllocHeap() { return 60000; } uint64_t getEfuseMac() { return 0x0102030405A6ull; } };
extern HostESP ESP;
enum { ESP_RST_UNKNOWN, ESP_RST_POWERON, ESP_RST_SW, ESP_RST_PANIC, ESP_RST_INT_WDT, ESP_RST_TASK_WDT, ESP_RST_WDT, ESP_RST_BROWNOUT, ESP_RST_DEEPSLEEP, ESP_RST_EXT, ESP_RST_SDIO };
typedef int esp_reset_reason_t;
inline void enableLoopWDT() {}
inline int esp_reset_reason() { return ESP_RST_POWERON; }
// --- LittleFS в памяти ---
#define FILE_READ "r"
#define FILE_APPEND "a"
#define FILE_WRITE "w"
extern std::map<std::string, std::string> g_fs; extern size_t g_fsTotal; extern bool g_fsFail;
struct File {
  std::string name; bool ok = false; size_t pos = 0; bool app = false;
  File() {} File(const std::string& n, bool a) : name(n), ok(true), app(a) {}
  operator bool() const { return ok; }
  size_t print(const String& s) { if (!ok || g_fsFail) return 0; g_fs[name] += s.s; return s.length(); }
  size_t print(const char* s) { return print(String(s)); }
  size_t print(char c) { return print(String(c)); }
  size_t size() { return g_fs[name].size(); }
  void close() { ok = false; }
  bool seek(size_t p) { pos = p; return true; }
  size_t position() { return pos; }
  int available() { return (int)(g_fs[name].size() > pos ? g_fs[name].size() - pos : 0); }
  String readStringUntil(char c) { auto& d = g_fs[name]; size_t e = d.find(c, pos); std::string r = d.substr(pos, e == std::string::npos ? std::string::npos : e - pos); pos = e == std::string::npos ? d.size() : e + 1; return String(r); }
};
struct HostFS {
  bool begin(bool = false, const char* = "", int = 10, const char* = "") { return true; }
  bool format() { g_fs.clear(); return true; }
  File open(const char* n, const char* m) { std::string mode(m); if (mode == "w") g_fs[n] = ""; else if (mode == "r" && !g_fs.count(n)) return File(); return File(n, mode == "a"); }
  bool exists(const char* n) { return g_fs.count(n) > 0; }
  bool remove(const char* n) { return g_fs.erase(n) > 0; }
  bool rename(const char* a, const char* b) { if (!g_fs.count(a)) return false; g_fs[b] = g_fs[a]; g_fs.erase(a); return true; }
  size_t usedBytes() { size_t n = 0; for (auto& [k, v] : g_fs) n += v.size(); return n; }
  size_t totalBytes() { return g_fsTotal; }
};
extern HostFS LittleFS;
// --- Bluetooth (на плате Б не используется при SENSOR_UART 1) ---
struct BTAddress { BTAddress() {} BTAddress(const String&) {} std::string toString() const { return "00:00:00:00:00:00"; } uint8_t* getNative() { static uint8_t m[6]; return m; } };
struct BTAdvertisedDevice { BTAddress getAddress() { return {}; } bool haveName() { return false; } std::string getName() { return ""; } bool haveRSSI() { return false; } int getRSSI() { return -100; } };
struct BTScanResults { int getCount() { return 0; } BTAdvertisedDevice* getDevice(int) { return nullptr; } };
struct BluetoothSerial {
  bool begin(const char*, bool = false) { return true; } void setPin(const char*, int = 0) {} void disableSSP() {}
  bool connect(const String&) { return false; } bool connect(uint8_t*) { return false; } bool connected() { return false; } bool disconnect() { return true; }
  BTScanResults* discover(int) { return nullptr; } void discoverClear() {} int available() { return 0; } int read() { return -1; }
  void print(const String&) {} size_t write(const uint8_t*, size_t n) { return n; }
};
typedef uint8_t esp_bd_addr_t[6];
inline int esp_bt_gap_get_bond_device_num() { return 0; }
inline esp_err_t esp_bt_gap_get_bond_device_list(int*, esp_bd_addr_t*) { return 0; }
inline esp_err_t esp_bt_gap_remove_bond_device(uint8_t*) { return 0; }
inline esp_err_t esp_bt_gap_set_qos(uint8_t, int) { return 0; }
enum { ESP_BT_CONTROLLER_STATUS_IDLE, ESP_BT_MODE_BLE, ESP_BT_MODE_CLASSIC_BT, ESP_BT_MODE_BTDM, ESP_PWR_LVL_N0, ESP_PWR_LVL_P3, ESP_PWR_LVL_P9 };
struct esp_bt_controller_config_t { int mode; };
#define BT_CONTROLLER_INIT_CONFIG_DEFAULT() esp_bt_controller_config_t{0}
inline int esp_bt_controller_get_status() { return 1; }
inline esp_err_t esp_bt_controller_mem_release(int) { return 0; }
inline esp_err_t esp_bt_controller_init(esp_bt_controller_config_t*) { return 0; }
inline esp_err_t esp_bt_controller_enable(int) { return 0; }
typedef int esp_power_level_t;
inline esp_err_t esp_bredr_tx_power_set(int, int) { return 0; }
inline esp_err_t esp_bredr_tx_power_get(esp_power_level_t* a, esp_power_level_t* b) { *a = 0; *b = 0; return 0; }
enum { ESP_COEX_PREFER_BT, ESP_COEX_PREFER_BALANCE, ESP_COEX_PREFER_WIFI };
inline esp_err_t esp_coex_preference_set(int) { return 0; }
// --- Wi-Fi и телефоны по TCP ---
struct IPAddress { uint32_t a = 0; IPAddress() {} IPAddress(uint32_t x) : a(x) {} IPAddress(int b0, int b1, int b2, int b3) : a(b0 | b1 << 8 | b2 << 16 | (uint32_t)b3 << 24) {}
  operator uint32_t() const { return a; } String toString() const { char b[20]; snprintf(b, 20, "%u.%u.%u.%u", a & 255, a >> 8 & 255, a >> 16 & 255, a >> 24); return String(b); } };
// Соединение телефона: стенд пишет во входной буфер и читает выходной.
struct HostConn { std::string in, out; bool open = true; uint32_t ip = 0; bool writable = true; };
extern std::vector<HostConn*> g_pendingConns;
struct WiFiClient {
  HostConn* c = nullptr;
  WiFiClient() {} WiFiClient(HostConn* x) : c(x) {}
  operator bool() const { return c != nullptr; }
  int fd() const { return c ? 3 : -1; }
  bool connected() { return c && c->open; }
  int available() { return c && c->open ? (int)c->in.size() : 0; }
  int read(uint8_t* b, int n) { if (!c) return -1; n = std::min<int>(n, c->in.size()); memcpy(b, c->in.data(), n); c->in.erase(0, n); return n; }
  int read() { uint8_t b; return read(&b, 1) == 1 ? b : -1; }
  size_t write(const uint8_t* d, size_t n) { if (!c || !c->open) return 0; c->out.append((const char*)d, n); return n; }
  size_t write(uint8_t b) { return write(&b, 1); }
  size_t print(const String& s) { return write((const uint8_t*)s.c_str(), s.length()); }
  void stop() { if (c) c->open = false; }
  void setNoDelay(bool) {}
  IPAddress remoteIP() { return IPAddress(c ? c->ip : 0); }
};
struct WiFiServer { WiFiServer(int, int = 4) {} void begin() {} void setNoDelay(bool) {}
  WiFiClient available() { if (g_pendingConns.empty()) return WiFiClient(); auto* c = g_pendingConns.front(); g_pendingConns.erase(g_pendingConns.begin()); return WiFiClient(c); } };
#define WL_CONNECTED 3
typedef int wifi_interface_t;
typedef int wifi_mode_t;
struct HostWiFiFull : HostWiFi {
  int status() { return WL_CONNECTED; } bool softAP(const char*, const char* = nullptr, int = 1, int = 0, int = 4) { return true; }
  bool softAPdisconnect(bool = false) { return true; } IPAddress softAPIP() { return IPAddress(192, 168, 4, 1); } IPAddress localIP() { return IPAddress(192, 168, 1, 50); }
  void setTxPower(int) {} void setSleep(bool) {} void setHostname(const char*) {} void setAutoReconnect(bool) {} void persistent(bool) {}
  void begin(const char*, const char*) {} template <class F> void onEvent(F) {} bool softAPConfig(IPAddress, IPAddress, IPAddress) { return true; }
};
#undef WiFi
#define WiFi WiFiF
extern HostWiFiFull WiFiF;
#define WIFI_POWER_19_5dBm 78
enum arduino_event_id_t { ARDUINO_EVENT_WIFI_AP_PROBEREQRECVED, ARDUINO_EVENT_WIFI_AP_STACONNECTED, ARDUINO_EVENT_WIFI_AP_STADISCONNECTED, ARDUINO_EVENT_WIFI_AP_STAIPASSIGNED };
struct ip4_t { uint32_t addr; };
union arduino_event_info_t { struct { uint8_t mac[6]; } wifi_ap_staconnected; struct { uint8_t mac[6]; } wifi_ap_stadisconnected; struct { ip4_t ip; } wifi_ap_staipassigned; };
struct wifi_sta_info_t { uint8_t mac[6]; };
struct wifi_sta_list_t { wifi_sta_info_t sta[10]; int num = 0; };
struct esp_netif_sta_info_t { uint8_t mac[6]; ip4_t ip; };
struct esp_netif_sta_list_t { esp_netif_sta_info_t sta[10]; int num = 0; };
inline esp_err_t esp_wifi_ap_get_sta_list(wifi_sta_list_t* l) { l->num = 0; return 0; }
inline esp_err_t esp_netif_get_sta_list(const wifi_sta_list_t*, esp_netif_sta_list_t* l) { l->num = 0; return 0; }
inline esp_err_t esp_wifi_ap_get_sta_aid(const uint8_t*, uint16_t* a) { *a = 0; return 0; }
inline esp_err_t esp_wifi_deauth_sta(uint16_t) { return 0; }
struct wifi_ap_config_t { int beacon_interval; int channel; int max_connection; };
union wifi_config_t { wifi_ap_config_t ap; };
inline esp_err_t esp_wifi_get_config(int, wifi_config_t*) { return 0; }
inline esp_err_t esp_wifi_set_config(int, wifi_config_t*) { return 0; }
inline esp_err_t esp_wifi_stop() { return 0; }
inline esp_err_t esp_wifi_start() { return 0; }
inline esp_err_t esp_wifi_set_event_mask(uint32_t) { return 0; }
inline esp_err_t esp_wifi_config_espnow_rate(int, int) { return 0; }
#define WIFI_PHY_RATE_1M_L 0
#define WIFI_PHY_RATE_LORA_500K 1
#define WIFI_OFF 0
#define WIFI_EVENT_MASK_AP_PROBEREQRECVED 0
#define WIFI_EVENT_MASK_ALL 0
#define WIFI_EVENT_MASK_NONE 0
struct HostMDNS { bool begin(const char*) { return true; } void addService(const char*, const char*, int) {} };
extern HostMDNS MDNS;
