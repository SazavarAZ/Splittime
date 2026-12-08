// Заглушки Arduino/ESP32 для сборки прошивок на Linux (стенд проверки).
#pragma once
#ifdef __clang__
// Прошивки пишутся под ESP32, где unsigned long — 32 бита; на 64-битном компьютере clang (macOS) считает
// «{.., millis() ..}» сужением и ошибкой. Для прошивок это не ошибка.
#pragma clang diagnostic ignored "-Wc++11-narrowing"
#endif
#include <string>
#include <cstring>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cctype>
#include <cmath>
#include <map>
#include <vector>
#include <deque>
#include <functional>
#include <algorithm>
typedef bool boolean; typedef uint8_t byte;
#define HEX 16
#define DEC 10
class String {
public:
  std::string s;
  String() {}
  String(const char* c) : s(c ? c : "") {}
  String(const std::string& x) : s(x) {}
  String(char c) : s(1, c) {}
  String(int v, int base = 10) { char b[40]; if (base == 16) snprintf(b, 40, "%x", v); else snprintf(b, 40, "%d", v); s = b; }
  String(unsigned v, int base = 10) { char b[40]; if (base == 16) snprintf(b, 40, "%x", v); else snprintf(b, 40, "%u", v); s = b; }
  String(long v, int base = 10) { char b[40]; snprintf(b, 40, base == 16 ? "%lx" : "%ld", v); s = b; }
  String(unsigned long v, int base = 10) { char b[40]; snprintf(b, 40, base == 16 ? "%lx" : "%lu", v); s = b; }
  String(long long v) { s = std::to_string(v); }
  String(unsigned long long v) { s = std::to_string(v); }
  String(double v, int dec = 2) { char b[64]; snprintf(b, 64, "%.*f", dec, v); s = b; }
  String(float v, int dec = 2) : String((double)v, dec) {}
  const char* c_str() const { return s.c_str(); }
  unsigned length() const { return (unsigned)s.size(); }
  bool isEmpty() const { return s.empty(); }
  char operator[](unsigned i) const { return i < s.size() ? s[i] : 0; }
  char& operator[](unsigned i) { return s[i]; }
  char charAt(unsigned i) const { return (*this)[i]; }
  void setCharAt(unsigned i, char c) { if (i < s.size()) s[i] = c; }
  String substring(unsigned a) const { return a >= s.size() ? String() : String(s.substr(a)); }
  String substring(unsigned a, unsigned b) const { if (a > b) std::swap(a, b); if (a >= s.size()) return String(); return String(s.substr(a, std::min<size_t>(b, s.size()) - a)); }
  int indexOf(char c, unsigned from = 0) const { auto p = s.find(c, from); return p == std::string::npos ? -1 : (int)p; }
  int indexOf(const String& x, unsigned from = 0) const { auto p = s.find(x.s, from); return p == std::string::npos ? -1 : (int)p; }
  int indexOf(const char* x, unsigned from = 0) const { return indexOf(String(x), from); }
  int lastIndexOf(char c, int from = -1) const { auto p = s.rfind(c, from < 0 ? std::string::npos : (size_t)from); return p == std::string::npos ? -1 : (int)p; }
  int lastIndexOf(const String& x) const { auto p = s.rfind(x.s); return p == std::string::npos ? -1 : (int)p; }
  bool startsWith(const String& x) const { return s.compare(0, x.s.size(), x.s) == 0 && s.size() >= x.s.size(); }
  bool startsWith(const String& x, unsigned off) const { return off <= s.size() && s.compare(off, x.s.size(), x.s) == 0; }
  bool endsWith(const String& x) const { return s.size() >= x.s.size() && s.compare(s.size() - x.s.size(), x.s.size(), x.s) == 0; }
  bool equals(const String& x) const { return s == x.s; }
  bool equalsIgnoreCase(const String& x) const { if (s.size() != x.s.size()) return false; for (size_t i = 0; i < s.size(); i++) if (tolower((unsigned char)s[i]) != tolower((unsigned char)x.s[i])) return false; return true; }
  long toInt() const { const char* p = s.c_str(); while (*p == ' ') p++; return strtol(p, nullptr, 10); }
  float toFloat() const { return (float)atof(s.c_str()); }
  void toLowerCase() { for (auto& c : s) c = (char)tolower((unsigned char)c); }
  void toUpperCase() { for (auto& c : s) c = (char)toupper((unsigned char)c); }
  void trim() { size_t a = 0, b = s.size(); while (a < b && isspace((unsigned char)s[a])) a++; while (b > a && isspace((unsigned char)s[b - 1])) b--; s = s.substr(a, b - a); }
  void remove(unsigned i) { if (i < s.size()) s.erase(i); }
  void remove(unsigned i, unsigned n) { if (i < s.size()) s.erase(i, n); }
  void replace(const String& a, const String& b) { if (a.s.empty()) return; size_t p = 0; while ((p = s.find(a.s, p)) != std::string::npos) { s.replace(p, a.s.size(), b.s); p += b.s.size(); } }
  bool reserve(unsigned) { return true; }
  bool concat(const String& x) { s += x.s; return true; }
  void getBytes(unsigned char* buf, unsigned n, unsigned idx = 0) const { if (!n) return; size_t k = 0; for (size_t i = idx; i < s.size() && k + 1 < n; i++) buf[k++] = s[i]; buf[k] = 0; }
  void toCharArray(char* buf, unsigned n) const { getBytes((unsigned char*)buf, n); }
  String& operator+=(const String& x) { s += x.s; return *this; }
  String& operator+=(const char* x) { s += x; return *this; }
  String& operator+=(char c) { s += c; return *this; }
  String& operator+=(int v) { s += std::to_string(v); return *this; }
  String& operator+=(unsigned v) { s += std::to_string(v); return *this; }
  String& operator+=(long v) { s += std::to_string(v); return *this; }
  String& operator+=(unsigned long v) { s += std::to_string(v); return *this; }
  bool operator==(const String& x) const { return s == x.s; }
  bool operator!=(const String& x) const { return s != x.s; }
  bool operator==(const char* x) const { return s == x; }
  bool operator!=(const char* x) const { return s != x; }
  bool operator<(const String& x) const { return s < x.s; }
  operator bool() const { return true; }
};
inline String operator+(const String& a, const String& b) { return String(a.s + b.s); }
inline String operator+(const String& a, const char* b) { return String(a.s + b); }
// Массив char (поле структуры): clang (macOS) иначе считает «+» неоднозначным.
template <size_t N> inline String operator+(const String& a, const char (&b)[N]) { std::string r = a.s; r.append(b); return String(r); }
template <size_t N> inline String operator+(const String& a, char (&b)[N]) { std::string r = a.s; r.append(b); return String(r); }
inline String operator+(const char* a, const String& b) { return String(std::string(a) + b.s); }
inline String operator+(const String& a, char b) { return String(a.s + b); }
inline String operator+(const String& a, int b) { return a + String(b); }
inline String operator+(const String& a, unsigned b) { return a + String(b); }
inline String operator+(const String& a, long b) { return a + String(b); }
inline String operator+(const String& a, unsigned long b) { return a + String(b); }
inline String operator+(const String& a, double b) { return a + String(b); }


typedef void (*esp_now_recv_cb_t)(const uint8_t*, const uint8_t*, int);
enum esp_now_send_status_t { ESP_NOW_SEND_SUCCESS = 0, ESP_NOW_SEND_FAIL };
typedef void (*esp_now_send_cb_t)(const uint8_t*, esp_now_send_status_t);
struct HostSerial;
struct Dev;
extern Dev* g_dev;
// --- Время: управляет стенд ---
extern uint32_t g_ms;
inline uint32_t millis() { return g_ms; }
inline uint32_t micros() { return g_ms * 1000u; }
inline void delay(uint32_t ms) { g_ms += ms; }
inline void delayMicroseconds(uint32_t) {}
inline void yield() {}
template <class T, class L, class H> T constrain(T x, L a, H b) { return x < a ? a : (x > b ? b : x); }
using std::min; using std::max;
// --- Выводы ---
#define HIGH 1
#define LOW 0
#define INPUT 0
#define OUTPUT 1
#define INPUT_PULLUP 2
#define ADC_11db 3
#define g_pin (g_devPin())
std::map<int,int>& g_devPin();
inline void pinMode(int, int) {}
inline void digitalWrite(int p, int v) { g_pin[p] = v; }
#define g_readHook (g_devHook())
std::function<int(int)>& g_devHook();
inline int digitalRead(int p) { if (g_readHook) return g_readHook(p); auto it = g_pin.find(p); return it == g_pin.end() ? HIGH : it->second; }
inline int analogRead(int) { return 2000; }
inline uint32_t analogReadMilliVolts(int) { return 2000; }
inline void analogSetPinAttenuation(int, int) {}
inline uint32_t esp_random() { static uint32_t x = 0x9E3779B9u; x ^= x << 13; x ^= x >> 17; x ^= x << 5; return x + g_ms * 2654435761u; }
inline void esp_deep_sleep_start() {}
inline long random(long a, long b) { return a + (rand() % (b - a)); }
inline long random(long b) { return rand() % b; }
// --- Serial ---
struct HostSerial {
  std::string out; std::deque<char> in;
  void begin(long) {} void begin(long, int, int, int) {} void setRxBufferSize(int) {} void setTimeout(int) {}
  int available() { return (int)in.size(); }
  int read() { if (in.empty()) return -1; char c = in.front(); in.pop_front(); return (unsigned char)c; }
  size_t write(uint8_t c) { out += (char)c; return 1; }
  size_t write(const uint8_t* b, size_t n) { out.append((const char*)b, n); return n; }
  void print(const String& s) { out += s.s; } void println(const String& s = String()) { out += s.s + "\n"; }
  void print(const char* s) { out += s; } void println(const char* s) { out += s; out += "\n"; }
  void print(int v) { out += std::to_string(v); } void println(int v) { out += std::to_string(v) + "\n"; }
  void printf(const char* f, ...) {}
  void flush() {}
  operator bool() const { return true; }
};
#define Serial (g_devSer(0))
#define Serial1 (g_devSer(1))
#define Serial2 (g_devSer(2))
HostSerial& g_devSer(int);
#define SERIAL_8N1 0
// --- Preferences (память NVS): ключи до 15 знаков, как на ESP32 ---
#define g_nvs (g_devNvs())
std::map<std::string, std::map<std::string, std::string>>& g_devNvs();
extern std::vector<std::string> g_nvsErrors;
class Preferences {
  std::string ns;
  bool chk(const char* k) { if (strlen(k) > 15) { g_nvsErrors.push_back(std::string("ключ длиннее 15: ") + k); return false; } return true; }
public:
  bool begin(const char* n, bool = false) { ns = n; if (strlen(n) > 15) g_nvsErrors.push_back("имя раздела длиннее 15"); return true; }
  void end() {}
  bool clear() { g_nvs[ns].clear(); return true; }
  bool remove(const char* k) { g_nvs[ns].erase(k); return true; }
  bool isKey(const char* k) { return g_nvs[ns].count(k); }
  size_t putString(const char* k, const String& v) { if (!chk(k)) return 0; if (v.length() > 3900) g_nvsErrors.push_back(std::string("строка NVS длиннее 3900: ") + k); g_nvs[ns][k] = v.s; return v.length(); }
  String getString(const char* k, const String& d = String()) { auto& m = g_nvs[ns]; auto it = m.find(k); return it == m.end() ? d : String(it->second); }
  size_t putBytes(const char* k, const void* b, size_t n) { if (!chk(k)) return 0; g_nvs[ns][k] = std::string((const char*)b, n); return n; }
  size_t getBytesLength(const char* k) { auto& m = g_nvs[ns]; auto it = m.find(k); return it == m.end() ? 0 : it->second.size(); }
  size_t getBytes(const char* k, void* b, size_t n) { auto& m = g_nvs[ns]; auto it = m.find(k); if (it == m.end()) return 0; size_t c = std::min(n, it->second.size()); memcpy(b, it->second.data(), c); return c; }
#define NUMPUT(T, P, G) size_t P(const char* k, T v) { if (!chk(k)) return 0; g_nvs[ns][k] = std::to_string((long long)v); return sizeof(T); } \
  T G(const char* k, T d = 0) { auto& m = g_nvs[ns]; auto it = m.find(k); return it == m.end() ? d : (T)atoll(it->second.c_str()); }
  NUMPUT(uint8_t, putUChar, getUChar) NUMPUT(uint16_t, putUShort, getUShort) NUMPUT(int16_t, putShort, getShort)
  NUMPUT(uint32_t, putUInt, getUInt) NUMPUT(int32_t, putInt, getInt) NUMPUT(bool, putBool, getBool)
  NUMPUT(unsigned long, putULong, getULong) NUMPUT(long, putLong, getLong)
};
// --- FreeRTOS очередь ---
typedef void* QueueHandle_t;
struct HostQueue { size_t item; std::deque<std::vector<uint8_t>> q; size_t cap; };
inline QueueHandle_t xQueueCreate(int n, size_t item) { auto* h = new HostQueue{item, {}, (size_t)n}; return h; }
inline int xQueueSend(QueueHandle_t h, const void* p, int) { auto* q = (HostQueue*)h; if (q->q.size() >= q->cap) return 0; q->q.emplace_back((const uint8_t*)p, (const uint8_t*)p + q->item); return 1; }
inline int xQueueReceive(QueueHandle_t h, void* p, int) { auto* q = (HostQueue*)h; if (q->q.empty()) return 0; memcpy(p, q->q.front().data(), q->item); q->q.pop_front(); return 1; }
#define pdTRUE 1
#define portMAX_DELAY 0xffffffff
// --- Wi-Fi и ESP-NOW ---
#define WIFI_STA 1
#define WIFI_AP 2
#define WIFI_AP_STA 3
#define WIFI_IF_STA 0
#define WIFI_IF_AP 1
#define WIFI_SECOND_CHAN_NONE 0
#define WIFI_PROTOCOL_11B 1
#define WIFI_PROTOCOL_11G 2
#define WIFI_PROTOCOL_11N 4
#define WIFI_PROTOCOL_LR 8
struct HostWiFi { void mode(int) {} void disconnect(bool = false) {} String macAddress() { return "AA:BB:CC:DD:EE:01"; } };
extern HostWiFi WiFi_;
#ifndef WiFi
#define WiFi WiFi_
#endif
inline int esp_wifi_set_protocol(int, int) { return 0; }
inline int esp_wifi_set_max_tx_power(int) { return 0; }
extern int g_channel;
inline int esp_wifi_set_channel(int c, int) { g_channel = c; return 0; }
struct esp_now_peer_info_t { uint8_t peer_addr[6]; uint8_t channel; int ifidx; bool encrypt; };
#define g_recv (g_devRecv())
esp_now_recv_cb_t& g_devRecv();
#define g_airOut (g_devAir())
std::function<void(const uint8_t*, const uint8_t*, size_t)>& g_devAir();
extern esp_now_send_cb_t g_sent;
inline int esp_now_init() { return 0; }
inline int esp_now_register_recv_cb(esp_now_recv_cb_t c) { g_recv = c; return 0; }
inline int esp_now_register_send_cb(esp_now_send_cb_t c) { g_sent = c; return 0; }
inline bool esp_now_is_peer_exist(const uint8_t*) { return false; }
inline int esp_now_del_peer(const uint8_t*) { return 0; }
inline int esp_now_add_peer(const esp_now_peer_info_t*) { return 0; }
inline int esp_now_send(const uint8_t* mac, const uint8_t* d, size_t n) { if (g_airOut) g_airOut(mac, d, n); return 0; }
// --- Экран: запоминаем надписи ---
struct HostFont { int w; };
#define g_screen (g_devScreen())
std::vector<std::string>& g_devScreen();
struct U8G2_SSD1322_NHD_256X64_F_4W_HW_SPI {
  int font = 0;
  U8G2_SSD1322_NHD_256X64_F_4W_HW_SPI(int, int, int, int) {}
  void begin() {} void enableUTF8Print() {} void clearBuffer() { g_screen.clear(); } void sendBuffer() {}
  void setFont(const HostFont* f) { font_w = f->w; } void setDrawColor(int) {} void setContrast(int) {} void setPowerSave(int) {}
  void drawStr(int, int, const char* t) { g_screen.push_back(t); } void drawUTF8(int, int, const char* t) { g_screen.push_back(t); }
  void drawBox(int, int, int, int) {} void drawFrame(int, int, int, int) {} void drawHLine(int, int, int) {} void drawVLine(int, int, int) {}
  static int u8len(const char* t) { int n = 0; for (; *t; t++) if (((unsigned char)*t & 0xC0) != 0x80) n++; return n; }
  int getStrWidth(const char* t) { return u8len(t) * font_w; } int getUTF8Width(const char* t) { return u8len(t) * (font_w); }
  int font_w = 10;
};
#define U8G2_R0 0
static const HostFont u8g2_font_6x13_t_cyrillic_v{6}, u8g2_font_10x20_t_cyrillic_v{10}, u8g2_font_logisoso32_tn_v{20};
#define u8g2_font_6x13_t_cyrillic (&u8g2_font_6x13_t_cyrillic_v)
#define u8g2_font_10x20_t_cyrillic (&u8g2_font_10x20_t_cyrillic_v)
#define u8g2_font_logisoso32_tn (&u8g2_font_logisoso32_tn_v)

struct Dev {
  std::map<int,int> pin; std::function<int(int)> hook; HostSerial ser[3];
  std::map<std::string, std::map<std::string, std::string>> nvs; esp_now_recv_cb_t recv = nullptr;
  std::function<void(const uint8_t*, const uint8_t*, size_t)> air; std::vector<std::string> screen;
};
