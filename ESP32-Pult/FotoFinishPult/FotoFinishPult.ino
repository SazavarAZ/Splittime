/*
  FotoFinishPult — выносной стартовый пульт системы ФОТО-ФИНИШ (вариант 4).

  Что делает:
    • стартёр набирает номер спортсмена и ставит его в очередь (клавиша A);
    • автостарт: как только первый в очереди и от предыдущего старта прошёл интервал
      (по умолчанию 10 с, всем одинаковый или свой у номера — задаётся в приложении),
      пульт даёт отсчёт зуммером 5-4-3-2-1 и длинный сигнал «СТАРТ»;
      спортсмен уходит через калитку (режим датчика — калитка с фиксацией #o2 или без #o3, меню 7/8);
      без подключённого к мосту датчика отсчёт не начинается («НЕТ ДАТЧИКА»);
    • когда датчик присылает «Start», номер из очереди уходит «на трассу»,
      когда приходит «Fin» — результат тому, чей старт был «время заезда» назад (±2,5 с), иначе первому
      на трассе (2.2; номер в протоколе приложения другой — приложение поправляет экран пульта, «W»);
    • связь с мостом FotoBridge — по радио ESP-NOW (режим Long Range, до 200 м
      с внешними антеннами); мост пересылает команды датчику и строки датчика пульту,
      а события пульта — в приложение на iPhone (строки «@pult …»).

  Железо (см. документацию «Стартовый пульт, вариант 4»):
    ESP32-DevKitC-32UE, экран Newhaven NHD-3.12-25664UCY2 (SSD1322, 256×64, SPI),
    клавиатура Storm 7207-1610202 (матрица 4×4), кнопка-гриб СТАРТ (ZB4BZ101, 1 NO),
    зуммер через BC337, светодиоды ГОТОВ (GPIO21) и ОШИБКА (GPIO2) на крышке, аккумулятор 1S (Molicel P45B) с зарядкой Adafruit 4755.

  Arduino IDE:
    пакет плат «esp32» Espressif 2.0.17, плата «ESP32 Dev Module»;
    библиотека U8g2 (olikraus) — Library Manager → «U8g2».

  Клавиши:
    0–9  — набрать номер (до 3 цифр)       A — поставить номер в очередь
    *    — стереть цифру / убрать последний из очереди (экран «Очередь») / пауза автостарта
    #    — следующий экран                 D — меню
    B (держать 1 с) — сошёл (DNF): набранный номер или первый на трассе
    C (держать 2 с) — сброс датчика (#c), трасса очищается
    СТАРТ — продолжить после паузы или начать отсчёт сразу, не дожидаясь интервала.
*/

#include <WiFi.h>
#include <esp_now.h>
#include <esp_wifi.h>
#include <Preferences.h>
#include <SPI.h>
#include <U8g2lib.h>

// ---------- Настройки ----------
#define PULT_LR 1                         // 1 — радио в режиме Long Range (так же должен быть собран мост)
static const char* PULT_ID = "FFPULT1";
static const char* FW_VERSION = "2.3";          // версия прошивки пульта (экран, сервис, событие «V»)
static const char* FW_DATE    = "09.12.2026";
// 2.2 — 08.12.2026: после сброса (#c — «Сброс» на пульте или из приложения) датчик 2–3 с занят и отвергает команды
// (проверено на датчике 25.11.2026). Раньше пульт тут же слал следующему в очереди номер и «старт готов» — датчик мог
// их не принять, а спортсмен уходил без времени. Теперь 3 с после сброса отсчёт не начинается. Таймеры экрана,
// зуммера и подтверждения очистки — без сбоя при переполнении millis() (через 49 суток работы).
static const uint32_t RESET_SETTLE_MS = 3000;   // сколько датчик занят после сброса
static const uint32_t MATCH_TOL_MS = 2500;      // допуск «старт ↔ финиш − время заезда», как в приложении
static const uint16_t COUNT_SEC = 5;          // отсчёт зуммером перед стартом
static const uint16_t DEFAULT_SEC = 10;       // минимальный интервал от предыдущего старта, если не задан
static const float VBAT_WARN = 3.40f;         // предупреждение о разряде
static const float VBAT_OFF  = 3.30f;         // уход в сон (защита аккумулятора)

// ---------- Выводы ----------
static const uint8_t ROW_PINS[4] = {32, 33, 25, 26};
static const uint8_t COL_PINS[4] = {27, 14, 13, 4};
static const char KEYMAP[4][4] = {
  {'1', '2', '3', 'A'},
  {'4', '5', '6', 'B'},
  {'7', '8', '9', 'C'},
  {'*', '0', '#', 'D'}};
static const int PIN_START = 19;
static const int PIN_BUZZ  = 22;
static const int PIN_VBAT  = 34;   // делитель 100к/100к от VSYS
static const int PIN_CHG   = 35;   // CHG платы зарядки (низкий — идёт заряд), подтяжка 100к
static const int PIN_LED_OK = 21;   // зелёный ГОТОВ, через 330 Ом на GND
static const int PIN_LED_ERR = 2;   // красный ОШИБКА, через 330 Ом на GND
static const int PIN_CS = 5, PIN_DC = 17, PIN_RST = 16;   // SCLK 18, SDIN 23 — аппаратный SPI

void handleSensorLine(String line);
void handleAppCommand(String cmd);
void onMenuKey(char k);

U8G2_SSD1322_NHD_256X64_F_4W_HW_SPI oled(U8G2_R0, PIN_CS, PIN_DC, PIN_RST);
Preferences prefs;

// ---------- Данные гонки ----------
struct QItem { uint16_t bib; uint16_t sec; };
struct Run   { uint16_t bib; uint32_t t0; };
struct Res   { uint16_t bib; char txt[14]; };

static const int QMAX = 60, CMAX = 30, RMAX = 12, IMAX = 200;
QItem queueArr[QMAX]; int qn = 0;
Run course[CMAX];     int cn = 0;
// Сошли с пульта не первыми (последовательный старт): у датчика они ещё в очереди, а «#u» снимает только первого.
// «#u» за такого уходит, когда он станет первым у датчика — все, кто стартовал раньше, финишировали или сошли.
// Раньше «#u» уходил сразу: датчик снимал того, кто реально едет, и следующий финиш доставался не тому (аудит 09.12.2026).
Run ghost[CMAX];      int gn = 0;
Res results[RMAX];    int rn = 0;           // [0] — самый свежий
uint16_t ivBib[IMAX], ivSec[IMAX]; int ivn = 0;   // интервалы по номерам (из приложения)
uint16_t defaultSec = DEFAULT_SEC;

bool armed = false;            // датчику отправлено «Старт готов» для текущего стартующего
uint32_t armAt = 0;            // когда отправить «Старт готов» (#T) — через 0,8 с после номера (#n)
uint16_t armedFor = 0;         // кому послан номер (#n) последнего взвода
// Автостарт: номер в очереди + прошёл интервал от предыдущего старта → 5 с отсчёт зуммером → «СТАРТ»,
// затем спортсмен открывает калитку (датчик в режиме «калитка с фиксацией») → строка «Start».
enum CdState { CD_IDLE, CD_COUNT, CD_GATE };
CdState cdState = CD_IDLE;
uint32_t cdEnd = 0;            // конец отсчёта (millis)
uint32_t gateSince = 0;        // когда прозвучал «СТАРТ» и ждём калитку
uint32_t lastStartMs = 0;      // время последнего старта (строка датчика «Start»), 0 — стартов не было
uint32_t lastEnqueueMs = 0;
bool autoPaused = false;       // пауза автостарта (* при пустом вводе, продолжение — СТАРТ)
int lastBeepSec = -1;
String lastSplit;
String bestTxt;
uint32_t bestCs = 0xFFFFFFFF;

// ---------- Интерфейс ----------
enum Screen { SCR_START, SCR_QUEUE, SCR_RESULTS, SCR_SERVICE, SCR_COUNT };
int screen = SCR_START;
bool menuMode = false;
int menuEdit = 0;              // 1 — ввод интервала по умолчанию
uint32_t clearConfirmUntil = 0;
uint32_t settleUntil = 0;               // до этого момента после сброса датчик занят — номер и «старт готов» не шлём
char entry[4] = {0}; int entryLen = 0; uint32_t entryAt = 0;
String flashText; uint32_t flashUntil = 0; bool flashInverse = false;
uint8_t brightness = 3;        // 0..3
uint32_t buzzUntil = 0;
String lastKey = "-";          // последняя нажатая клавиша — для проверки на экране «Сервис»

// ---------- Питание ----------
float vbat = 4.0f; bool charging = false; uint32_t lowSince = 0;
String sensorVbat;

// ---------- Радио ----------
uint8_t bridgeMac[6]; bool haveBridge = false; uint8_t channel = 6;
bool bridgeOnline = false; uint32_t lastPong = 0, lastPing = 0, lastHello = 0, helloStart = 0;
bool sensorConnected = false, phoneConnected = false;
uint32_t sentOk = 0, sentFail = 0;
uint16_t txSeq = 1;
static const uint8_t BCAST[6] = {0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF};

struct RxPacket { uint8_t mac[6]; int len; uint8_t data[250]; };
QueueHandle_t rxQueue;

// Сообщения уходят строго по порядку: следующее — после подтверждения предыдущего
// (иначе запоздавший «S» придёт в приложение после «F» того же спортсмена).
struct Pending { bool used; uint16_t seq; uint32_t order; uint8_t len; uint8_t data[240]; uint8_t tries; uint32_t last; uint32_t born; };
static const int PMAX = 96;            // неподтверждённых сообщений; события ждут моста сколько угодно (было 32)
Pending pending[PMAX];
uint32_t txOrder = 0;
static const uint8_t MAX_TRIES = 40;   // ≈12 с повторов, потом — «НЕ ДОСТАВЛЕНО»
uint16_t seenSeq[24]; int seenPos = 0;

// ================= Вспомогательное =================
void beep(uint16_t ms) { digitalWrite(PIN_BUZZ, HIGH); buzzUntil = millis() + ms; }

void flash(const String& t, uint16_t ms = 1800, bool inverse = false) {
  flashText = t; flashUntil = millis() + ms; flashInverse = inverse;
}

String fmtCountdown(int32_t ms) {          // 0:07, +0:03
  bool over = ms < 0;
  uint32_t s = (uint32_t)((over ? -ms : ms) + (over ? 0 : 999)) / 1000;
  char b[12];
  snprintf(b, sizeof(b), "%s%u:%02u", over ? "+" : "", (unsigned)(s / 60), (unsigned)(s % 60));
  return String(b);
}

String fmtElapsed(uint32_t ms) {            // 1:12.4
  uint32_t ds = ms / 100;
  char b[14];
  snprintf(b, sizeof(b), "%u:%02u.%u", (unsigned)(ds / 600), (unsigned)((ds / 10) % 60), (unsigned)(ds % 10));
  return String(b);
}

// «Fin: 00-00-45-31» → «0:45.31», сотые — в *cs
String fmtResult(String s, uint32_t* cs) {
  int p = s.indexOf(':');
  if (p >= 0) s = s.substring(p + 1);
  s.trim();
  int v[4] = {0, 0, 0, 0}, n = 0;
  String cur;
  for (unsigned i = 0; i <= s.length() && n < 4; i++) {
    char c = i < s.length() ? s[i] : '-';
    if (c >= '0' && c <= '9') cur += c;
    else if (cur.length()) { v[n++] = cur.toInt(); cur = ""; }
  }
  if (n < 4) { if (cs) *cs = 0xFFFFFFFF; return s.substring(0, 12); }
  if (cs) *cs = ((uint32_t)v[0] * 3600 + v[1] * 60 + v[2]) * 100 + v[3];
  char b[16];
  if (v[0] > 0) snprintf(b, sizeof(b), "%d:%02d:%02d.%02d", v[0], v[1], v[2], v[3]);
  else snprintf(b, sizeof(b), "%d:%02d.%02d", v[1], v[2], v[3]);
  return String(b);
}

uint16_t intervalFor(uint16_t bib) {
  for (int i = 0; i < ivn; i++) if (ivBib[i] == bib) return ivSec[i];
  return defaultSec;
}

void setInterval(uint16_t bib, uint16_t sec) {
  for (int i = 0; i < ivn; i++) if (ivBib[i] == bib) { ivSec[i] = sec; return; }
  if (ivn < IMAX) { ivBib[ivn] = bib; ivSec[ivn] = sec; ivn++; }
}

void saveIntervals() {
  String s;
  for (int i = 0; i < ivn; i++) { s += String(ivBib[i]) + ":" + String(ivSec[i]) + ";"; }
  prefs.putString("ivals", s);
  prefs.putUShort("defSec", defaultSec);
}

void loadIntervals() {
  defaultSec = prefs.getUShort("defSec", DEFAULT_SEC);
  String s = prefs.getString("ivals", "");
  ivn = 0;
  int start = 0;
  while (start < (int)s.length() && ivn < IMAX) {
    int semi = s.indexOf(';', start);
    if (semi < 0) break;
    String item = s.substring(start, semi);
    int c = item.indexOf(':');
    if (c > 0) { ivBib[ivn] = item.substring(0, c).toInt(); ivSec[ivn] = item.substring(c + 1).toInt(); ivn++; }
    start = semi + 1;
  }
}

void saveQueue() {
  String s;
  for (int i = 0; i < qn; i++) s += String(queueArr[i].bib) + ":" + String(queueArr[i].sec) + ";";
  prefs.putString("queue", s);
}

// «На трассе» переживает перезагрузку: номер и сколько секунд он уже на трассе («7:42;12:5;»).
// Время выключения пульта не считается — после связи приложение пришлёт точное «O».
uint32_t courseSavedAt = 0;

// Сохраняется в миллисекундах (2.3): порядок стартов сошедших не первыми и едущих должен пережить перезагрузку —
// с точностью до секунды два старта за одну секунду менялись местами, и «#u» уходил не вовремя (стенд 09.12.2026).
String runsToString(const Run* arr, int n, uint32_t now) {
  String s;
  for (int i = 0; i < n; i++) s += String(arr[i].bib) + ":" + String(now - arr[i].t0) + ";";
  return s;
}

// unit — во сколько миллисекунд единица сохранённого времени (1000 — старый формат «секунды»).
void runsFromString(const String& s, Run* arr, int& n, uint32_t now, uint32_t unit = 1) {
  n = 0;
  int start = 0;
  while (start < (int)s.length() && n < CMAX) {
    int semi = s.indexOf(';', start);
    if (semi < 0) break;
    String item = s.substring(start, semi);
    int c = item.indexOf(':');
    uint16_t b = (c > 0 ? item.substring(0, c) : item).toInt();
    uint32_t ago = c > 0 ? (uint32_t)strtoul(item.substring(c + 1).c_str(), nullptr, 10) : 0;
    bool dup = false;
    for (int i = 0; i < n && !dup; i++) dup = arr[i].bib == b;
    // Без обрезки: после перезагрузки millis() идёт с нуля, и обрезанные «к нулю» старты становились одинаковыми —
    // порядок едущих и сошедших не первыми терялся, и «#u» уходил не вовремя (проверяющий 09.12.2026). Время старта
    // «до нуля» переходит через 2^32; все сравнения — разностью в int32, показ millis()−t0 тоже верный.
    if (b > 0 && !dup) arr[n++] = {b, now - ago * unit};
    start = semi + 1;
  }
}

void saveCourse() {
  uint32_t now = millis();
  prefs.putString("course_ms", runsToString(course, cn, now));
  prefs.putString("ghost_ms", runsToString(ghost, gn, now));
  courseSavedAt = now;
}

void loadCourse() {
  uint32_t now = millis();
  if (prefs.isKey("course_ms")) runsFromString(prefs.getString("course_ms", ""), course, cn, now);
  else runsFromString(prefs.getString("course", ""), course, cn, now, 1000);   // сохранено прошивкой 2.2
  runsFromString(prefs.getString("ghost_ms", ""), ghost, gn, now);
}

// Сошедшие не первыми стали первыми у датчика (раньше них на трассе никого) — снять их и у датчика.
void dropGhosts() {
  bool changed = false;
  while (gn > 0) {
    int g = 0;
    for (int i = 1; i < gn; i++) if ((int32_t)(ghost[i].t0 - ghost[g].t0) < 0) g = i;
    bool earlier = false;
    for (int i = 0; i < cn && !earlier; i++) earlier = (int32_t)(course[i].t0 - ghost[g].t0) < 0;
    if (earlier) break;
    sendSensor("#u");
    for (int j = g; j < gn - 1; j++) ghost[j] = ghost[j + 1];
    gn--;
    changed = true;
  }
  if (changed) saveCourse();
}

// Пока кто-то на трассе — раз в 30 с обновить сохранённое время.
void courseSaveLoop() {
  if (cn > 0 && millis() - courseSavedAt > 30000UL) saveCourse();
}

void loadQueue() {
  String s = prefs.getString("queue", "");
  qn = 0;
  int start = 0;
  while (start < (int)s.length() && qn < QMAX) {
    int semi = s.indexOf(';', start);
    if (semi < 0) break;
    String item = s.substring(start, semi);
    int c = item.indexOf(':');
    uint16_t b = c > 0 ? item.substring(0, c).toInt() : 0;
    // Сохранённая очередь могла испортиться (сбой памяти): без нулей, без повторов и без тех, кто уже на трассе.
    bool skip = b == 0;
    for (int i = 0; i < qn && !skip; i++) skip = queueArr[i].bib == b;
    for (int i = 0; i < cn && !skip; i++) skip = course[i].bib == b;
    if (!skip) { queueArr[qn].bib = b; queueArr[qn].sec = item.substring(c + 1).toInt(); qn++; }
    start = semi + 1;
  }
}

// ================= Радио: ESP-NOW =================
void onRecv(const uint8_t* mac, const uint8_t* data, int len) {
  if (len <= 0 || len > 250) return;
  RxPacket p;
  memcpy(p.mac, mac, 6);
  p.len = len;
  memcpy(p.data, data, len);
  xQueueSend(rxQueue, &p, 0);
}

void onSent(const uint8_t* mac, esp_now_send_status_t st) {
  if (st == ESP_NOW_SEND_SUCCESS) sentOk++; else sentFail++;
}

void rawSend(const uint8_t* mac, const String& s) {
  esp_now_send(mac, (const uint8_t*)s.c_str(), s.length());
}

void addPeer(const uint8_t* mac) {
  if (esp_now_is_peer_exist(mac)) esp_now_del_peer(mac);
  esp_now_peer_info_t peer;
  memset(&peer, 0, sizeof(peer));
  memcpy(peer.peer_addr, mac, 6);
  peer.channel = 0;              // текущий канал
  peer.ifidx = WIFI_IF_STA;
  peer.encrypt = false;
  esp_now_add_peer(&peer);
}

void setChannel(uint8_t ch) {
  channel = ch;
  esp_wifi_set_channel(ch, WIFI_SECOND_CHAN_NONE);
}

// Надёжная отправка: мост подтверждает каждое сообщение («K»+номер), без подтверждения — повтор.
// Очередь полна (мост долго недоступен): освободить место. Сначала — самую старую команду датчику (она всё равно
// устарела), потом — самое старое служебное событие (очередь, обратный отсчёт, версия). Старт, финиш, сход и
// сброс трассы (S, F, N, C) не выбрасываются никогда. Раньше при полной очереди пропадали новые старт и финиш
// (аудит «после обрыва», 08.12.2026).
int freePendingSlot() {
  int cmd = -1, minor = -1;
  for (int i = 0; i < PMAX; i++) {
    if (!pending[i].used) return i;
    if (pending[i].len < 7) continue;
    char kind = pending[i].data[5], ev = pending[i].data[6];
    if (kind == 'C') { if (cmd < 0 || pending[i].order < pending[cmd].order) cmd = i; }
    else if (kind == 'E' && ev != 'S' && ev != 'F' && ev != 'N' && ev != 'C') {
      if (minor < 0 || pending[i].order < pending[minor].order) minor = i;
    }
  }
  int victim = cmd >= 0 ? cmd : minor;
  if (victim >= 0) {
    // Выброшены номер или «Старт готов» — взвод для текущего стартующего не состоялся: autoStartLoop увидит
    // чужой «armedFor» и начнёт отсчёт заново, с новым #n. Раньше «Старт готов» вытеснял из полной очереди только что
    // поставленный номер, и датчик взводился с прежним номером (клавиатура вслепую, прогон 08.12.2026).
    if (pending[victim].data[5] == 'C' && pending[victim].len >= 8 && pending[victim].data[6] == '#' &&
        (pending[victim].data[7] == 'n' || pending[victim].data[7] == 'T')) armedFor = 0;
    pending[victim].used = false;
  }
  return victim;
}

bool sendReliable(const String& payload) {
  if (!haveBridge) return false;
  int i = freePendingSlot();
  if (i >= 0) {
    char head[6];
    snprintf(head, sizeof(head), "D%04X", txSeq);
    String msg = String(head) + payload;
    if (msg.length() > 240) msg = msg.substring(0, 240);
    pending[i].used = true;
    pending[i].seq = txSeq++;
    if (txSeq == 0) txSeq = 1;
    pending[i].order = txOrder++;
    pending[i].len = msg.length();
    memcpy(pending[i].data, msg.c_str(), msg.length());
    pending[i].tries = 0;
    pending[i].last = 0;
    pending[i].born = millis();
    resendLoop();   // если очередь была пуста — уходит сразу
    return true;
  }
  flash("ОЧЕРЕДЬ РАДИО ПОЛНА", 2000, true);   // только старты и финиши — 96 штук без моста
  beep(300);
  return false;   // мост долго не отвечает
}

// false — команда не ушла (моста нет): вызывающий не должен считать датчик взведённым.
bool sendSensor(const String& cmd) {
  if (!bridgeOnline) { flash("НЕТ СВЯЗИ С МОСТОМ", 2000, true); beep(400); return false; }
  return sendReliable("C" + cmd);
}

void sendEvent(const String& ev) { sendReliable("E" + ev); }

// Отправить (или повторить) самое старое неподтверждённое сообщение.
void resendLoop() {
  int oldest = -1;
  for (int i = 0; i < PMAX; i++)
    if (pending[i].used && (oldest < 0 || pending[i].order < pending[oldest].order)) oldest = i;
  if (oldest < 0) return;
  Pending& m = pending[oldest];
  uint32_t now = millis();
  // События (старт, финиш, сход — «E…») не выбрасываются: после ~12 с повторов пульт хранит их и
  // повторяет раз в 2 с, а когда мост снова на связи — отдаёт все по порядку. Раньше финиш пропадал.
  // Команды датчику («C…») устаревают: выполнить их через минуту было бы опасно — их выбрасываем.
  bool keep = m.len > 5 && m.data[5] == 'E';
  uint32_t gap = m.tries >= MAX_TRIES ? 2000 : 300;
  if (m.tries > 0 && now - m.last < gap) return;
  if (m.tries >= MAX_TRIES && !keep) {
    m.used = false;
    // Не дошли номер или «Старт готов» — датчик не взведён для того, кого ждёт отсчёт: следующий отсчёт
    // пошлёт их снова. Раньше «armed» оставался, и датчик записывал старт с прежним номером (клавиатура вслепую, 08.12.2026).
    if (m.len >= 8 && m.data[5] == 'C' && m.data[6] == '#' && (m.data[7] == 'n' || m.data[7] == 'T')) { armed = false; armAt = 0; armedFor = 0; }
    flash("НЕ ДОСТАВЛЕНО В ПРИЛОЖЕНИЕ", 2500, true);
    beep(400);
    return;
  }
  if (m.tries == MAX_TRIES && keep) { flash("НЕТ МОСТА - СОБЫТИЯ ХРАНЮ", 2500, true); beep(300); }
  if (m.tries < 250) m.tries++;
  m.last = now;
  // Старт («E» + «S …»): дописать, сколько десятых секунды назад он был. Пульт хранит события, пока моста нет,
  // и приложение брало момент прихода за момент старта — финиш не находил старт в окне 2,5 с (аудит 08.12.2026).
  // Мост отдаёт приложению первую дошедшую копию — в ней и верный возраст.
  if (m.len > 7 && m.len < 228 && m.data[5] == 'E' && m.data[6] == 'S' && m.data[7] == ' ') {
    uint8_t buf[240];
    memcpy(buf, m.data, m.len);
    int n = m.len + snprintf((char*)buf + m.len, sizeof(buf) - m.len, " a%lu", (unsigned long)((now - m.born) / 100UL));
    esp_now_send(bridgeMac, buf, n);
    return;
  }
  esp_now_send(bridgeMac, m.data, m.len);
}

// Есть неподтверждённая мостом команда датчику («C…»): номер или «Старт готов» ещё в пути.
bool sensorCmdPending() {
  for (int i = 0; i < PMAX; i++) if (pending[i].used && pending[i].len > 5 && pending[i].data[5] == 'C') return true;
  return false;
}

// Мост снова на связи — хранимые события отправить сразу и с обычными частыми повторами.
void kickPending() {
  for (int i = 0; i < PMAX; i++) if (pending[i].used) { pending[i].last = 0; if (pending[i].tries >= MAX_TRIES) pending[i].tries = 1; }
}

bool seenBefore(uint16_t seq) {
  if (seq == 0) return false;      // 0 не используется (пустые ячейки списка)
  for (int i = 0; i < 24; i++) if (seenSeq[i] == seq) return true;
  seenSeq[seenPos] = seq;
  seenPos = (seenPos + 1) % 24;
  return false;
}

void radioBegin() {
  WiFi.mode(WIFI_STA);
  WiFi.disconnect();
#if PULT_LR
  esp_wifi_set_protocol(WIFI_IF_STA, WIFI_PROTOCOL_11B | WIFI_PROTOCOL_11G | WIFI_PROTOCOL_11N | WIFI_PROTOCOL_LR);
#endif
  esp_wifi_set_max_tx_power(84);    // 21 дБм — максимум, модуль ограничит сам
  setChannel(channel);
  esp_now_init();
  // Передаём на обычной скорости 802.11b: её принимает мост и в своей сети (без Long Range — иначе
  // телефоны не видят сеть моста), и в сети роутера. Приём Long Range включён выше протоколом LR.
  esp_now_register_recv_cb(onRecv);
  esp_now_register_send_cb(onSent);
  addPeer(BCAST);
  if (haveBridge) addPeer(bridgeMac);
  helloStart = millis();
}

void forgetBridge() {
  haveBridge = false;
  bridgeOnline = false;
  prefs.remove("brMac");
  helloStart = millis();
}

// Поиск моста: «H» по широковещательному адресу; без ответа 3 с — следующий канал.
void helloLoop() {
  uint32_t now = millis();
  if (bridgeOnline) return;
  if (now - lastHello < 500) return;
  lastHello = now;
  // Мост не найден или молчит дольше 10 с (мог сменить канал: режим «своя сеть» / роутер) — перебираем каналы.
  if ((!haveBridge || now - lastPong > 10000) && now - helloStart > 3000) {
    helloStart = now;
    setChannel(channel >= 13 ? 1 : channel + 1);
  }
  rawSend(BCAST, String("H") + PULT_ID);
}

void handleRadioPacket(const RxPacket& p) {
  char type = (char)p.data[0];
  String body;
  for (int i = 1; i < p.len; i++) body += (char)p.data[i];

  if (type == 'h') {                              // ответ моста на «H»
    // Мост мог перезагрузиться — его номера сообщений начались заново.
    if (!bridgeOnline) { memset(seenSeq, 0, sizeof(seenSeq)); seenPos = 0; }
    if (!haveBridge || memcmp(bridgeMac, p.mac, 6) != 0) {
      memcpy(bridgeMac, p.mac, 6);
      haveBridge = true;
      addPeer(bridgeMac);
      prefs.putBytes("brMac", bridgeMac, 6);
      prefs.putUChar("ch", channel);
    }
    lastPong = millis();
    if (!bridgeOnline) {
      bridgeOnline = true; flash("МОСТ НАЙДЕН", 1200); kickPending(); sendEvent("R");
      sendEvent("V " + String(FW_VERSION) + " " + FW_DATE);   // версия пульта — в журнал приложения
    }
    return;
  }
  if (!haveBridge || memcmp(bridgeMac, p.mac, 6) != 0) return;   // чужие пакеты

  if (type == 'p') {                              // ответ на пинг: «датчик,телефон»
    lastPong = millis();
    sensorConnected = body.length() > 0 && body[0] == '1';
    phoneConnected = body.length() > 2 && body[2] == '1';
    if (!bridgeOnline) { bridgeOnline = true; kickPending(); sendEvent("R"); }
  } else if (type == 'K') {                       // подтверждение
    uint16_t seq = strtoul(body.c_str(), nullptr, 16);
    for (int i = 0; i < PMAX; i++) if (pending[i].used && pending[i].seq == seq) pending[i].used = false;
  } else if (type == 'D' && body.length() >= 5) { // данные: «D» + 4 hex + «L...» или «U...»
    uint16_t seq = strtoul(body.substring(0, 4).c_str(), nullptr, 16);
    char ack[6];
    snprintf(ack, sizeof(ack), "K%04X", seq);
    rawSend(bridgeMac, String(ack));
    if (seenBefore(seq)) return;
    String payload = body.substring(4);
    if (payload.length() == 0) return;
    char kind = payload[0];
    payload = payload.substring(1);
    if (kind == 'L') handleSensorLine(payload);
    else if (kind == 'U') handleAppCommand(payload);
  }
}

void pingLoop() {
  uint32_t now = millis();
  if (haveBridge && now - lastPing > 1000) {
    lastPing = now;
    char b[24];
    snprintf(b, sizeof(b), "P%d,%d", (int)(vbat * 1000), charging ? 1 : 0);
    rawSend(bridgeMac, String(b));
  }
  if (bridgeOnline && now - lastPong > 4000) {
    bridgeOnline = false;
    beep(300);
    flash("СВЯЗЬ С МОСТОМ ПОТЕРЯНА", 2500, true);
  }
}

// ================= Логика гонки =================
void enqueue(uint16_t bib) {
  if (bib == 0) return;
  for (int i = 0; i < qn; i++) if (queueArr[i].bib == bib) { flash("" + String(bib) + " УЖЕ В ОЧЕРЕДИ"); beep(200); return; }
  for (int i = 0; i < cn; i++) if (course[i].bib == bib) { flash("" + String(bib) + " НА ТРАССЕ"); beep(200); return; }
  if (qn >= QMAX) { flash("ОЧЕРЕДЬ ПОЛНА"); return; }
  uint16_t sec = intervalFor(bib);
  queueArr[qn++] = {bib, sec};
  lastEnqueueMs = millis();
  saveQueue();
  sendEvent("Q " + String(bib) + " " + String(sec));
  flash("" + String(bib) + " В ОЧЕРЕДИ - " + String(sec) + " С", 1200);
  beep(60);
}

// Стартовый список из приложения («L r|a 12 15 7 …», 2.2): r — заменить очередь, a — добавить в конец.
// Номера, уже стоящие в очереди или на трассе, пропускаются; очередь сохраняется один раз, а приложению по
// каждому добавленному номеру уходит «Q», как при наборе с клавиатуры. Заменить очередь во время отсчёта нельзя:
// стартовал бы не тот, кому идёт отсчёт.
void loadStartList(const String& a) {
  String rest = a;
  rest.trim();
  bool replace = rest.startsWith("r");
  if (!replace && !rest.startsWith("a")) return;
  if (replace && cdState != CD_IDLE) { flash("ИДЁТ ОТСЧЁТ - НЕ ЗАМЕНЁН", 2500, true); beep(300); return; }
  // Приложение при замене само очищает у себя копию очереди и потом спрашивает её («R»): по «X» на каждый
  // убранный номер очередь радио переполнилась бы.
  if (replace) qn = 0;
  int added = 0, pos = 1;
  while (pos < (int)rest.length()) {
    while (pos < (int)rest.length() && rest[pos] == ' ') pos++;
    int end = rest.indexOf(' ', pos);
    if (end < 0) end = rest.length();
    uint16_t bib = rest.substring(pos, end).toInt();
    pos = end + 1;
    if (bib == 0 || qn >= QMAX) continue;
    bool dup = false;
    for (int i = 0; i < qn && !dup; i++) dup = queueArr[i].bib == bib;
    for (int i = 0; i < cn && !dup; i++) dup = course[i].bib == bib;
    if (dup) continue;
    uint16_t sec = intervalFor(bib);
    queueArr[qn++] = {bib, sec};
    sendEvent("Q " + String(bib) + " " + String(sec));
    added++;
  }
  lastEnqueueMs = millis();
  saveQueue();
  flash("СПИСОК: +" + String(added) + ", В ОЧЕРЕДИ " + String(qn), 2500);
  beep(60);
}

void removeLastQueued() {
  if (qn == 0) return;
  uint16_t bib = queueArr[--qn].bib;
  saveQueue();
  sendEvent("X " + String(bib));
  flash("" + String(bib) + " УБРАН", 1200);
  if (qn == 0) firstChanged();
}

void removeFromQueue(uint16_t bib) {
  for (int i = 0; i < qn; i++) {
    if (queueArr[i].bib != bib) continue;
    for (int j = i; j < qn - 1; j++) queueArr[j] = queueArr[j + 1];
    qn--;
    saveQueue();
    if (i == 0) firstChanged();   // первый убран — отсчёт и взвод для следующего заново
    return;
  }
}

// Начать 5-секундный отсчёт для первого в очереди
bool sensorSettling() { return settleUntil && (int32_t)(settleUntil - millis()) > 0; }

// Датчик занят настройкой (режим, калитка, время) — ms не взводить старт. Начатый отсчёт, у которого «Старт готов»
// ещё не ушёл или ушёл до настройки, начнётся заново: настройка сбрасывает взвод (аудит 08.12.2026).
// Сигнал «СТАРТ» уже прозвучал (ждём калитку), а настройка сняла взвод — спортсмен ушёл бы без строки «Start».
// Поэтому и ожидание калитки отменяется: когда датчик освободится, тому же номеру — заново #n, «Старт готов» и отсчёт
// (стенд прошивки 08.12.2026: без этого при настройке датчика в окне «СТАРТ!» уходили без времени).
void cancelArming(uint32_t ms, const char* why) {
  uint32_t until = millis() + ms;
  if (!until) until = 1;
  if (!sensorSettling() || (int32_t)(until - settleUntil) > 0) settleUntil = until;
  if (cdState == CD_GATE) { flash(why, 3000, true); beep(400); }
  if (cdState == CD_COUNT || cdState == CD_GATE) cdState = CD_IDLE;
  armAt = 0; armed = false;   // и в паузе: настройка сняла взвод — после «СТАРТ» снова #n и «Старт готов»
}

// Первый в очереди сменился (убран, ушёл на трассу по «O»): взвод был для него — следующему свой #n и «Старт готов».
// Раньше признак «взведено» оставался, и следующий уходил с номером убранного в датчике (стенд прошивки 08.12.2026).
void firstChanged() {
  if (cdState == CD_COUNT || cdState == CD_GATE) cdState = CD_IDLE;
  armAt = 0; armed = false;
}
void holdSensor(uint32_t ms) { cancelArming(ms, "ДАТЧИК НАСТРАИВАЕТСЯ - ЖДИТЕ НОВЫЙ СИГНАЛ"); }

void beginCountdown() {
  if (sensorSettling()) return;   // датчик ещё занят после сброса — отсчёт начнёт autoStartLoop, когда освободится
  // Как в приложении: сначала номер стартующего (#n — его покажет датчик и запишет в «Start n»),
  // затем «Старт готов» (#T). #T — с задержкой, чтобы команды не пришли на датчик в обратном порядке.
  if (!armed && armAt == 0 && qn > 0) {
    char n[8];
    snprintf(n, sizeof(n), "#n%03u", (unsigned)queueArr[0].bib);
    if (!sendSensor(n)) return;   // номер не ушёл (моста нет) — отсчёт не начинаем, «Старт готов» не шлём
    armedFor = queueArr[0].bib;
    armAt = millis() + 800;
  }
  cdState = CD_COUNT;
  // Отсчёт — от момента, когда уйдёт «Старт готов» (#T): раньше первые 0,8 с отсчёта калитка ещё не была взведена.
  cdEnd = (armAt ? armAt : millis()) + (uint32_t)COUNT_SEC * 1000;
  lastBeepSec = -1;
}

// СТАРТ: продолжить после паузы / начать отсчёт сразу, не дожидаясь интервала
void pressStart() {
  if (qn == 0) { flash("ОЧЕРЕДЬ ПУСТА", 1500); beep(200); return; }
  if (!bridgeOnline) { flash("НЕТ СВЯЗИ С МОСТОМ", 2000, true); beep(400); return; }
  if (!sensorConnected) { flash("НЕТ ДАТЧИКА - СТАРТ НЕЛЬЗЯ", 2000, true); beep(400); return; }
  autoPaused = false;
  if (sensorSettling()) { flash("ДАТЧИК ЗАНЯТ - 3 С", 1500); return; }   // отсчёт начнётся сам, когда датчик освободится
  if (cdState == CD_IDLE) beginCountdown();
}

void pauseAuto() {
  autoPaused = true;
  if (cdState == CD_COUNT) cdState = CD_IDLE;
  flash("ПАУЗА - СТАРТ ПРОДОЛЖИТ", 1800, true);
  beep(150);
}

// Автостарт и отсчёт: каждые 5 мс из loop()
void autoStartLoop() {
  // Первый в очереди сменился любым путём (список из приложения, «X», «O», клавиатура), а взвод был для прежнего —
  // следующему свой #n и «Старт готов». Раньше замена списка приложением оставляла взвод, и датчик записывал
  // старт с чужим номером (клавиатура вслепую, прогон 08.12.2026).
  if ((armed || armAt) && (qn == 0 || queueArr[0].bib != armedFor)) firstChanged();
  if (armAt && (int32_t)(millis() - armAt) >= 0) { armAt = 0; armed = sendSensor("#T"); }
  uint32_t now = millis();
  if (qn == 0) { if (cdState == CD_COUNT) cdState = CD_IDLE; return; }
  // Датчик отвалился от моста (или мост переключён на другой датчик) — отсчёт не начинаем, начатый
  // останавливаем: «СТАРТ» при невзведённой калитке отправил бы спортсмена без времени (06.12.2026).
  if (!sensorConnected && cdState == CD_COUNT) {
    cdState = CD_IDLE;
    flash("НЕТ ДАТЧИКА - ОТСЧЁТ ОСТАНОВЛЕН", 2500, true);
    beep(400);
    return;
  }
  // Пропала связь с мостом: номер и «Старт готов» могли не дойти до датчика — отсчёт не доводим до «СТАРТ»
  // (сквозной стенд 08.12.2026: при обрывах радио спортсмены уходили по сигналу без строки «Start»).
  if (!bridgeOnline && cdState == CD_COUNT) {
    cdState = CD_IDLE; armAt = 0; armed = false;
    flash("НЕТ СВЯЗИ С МОСТОМ - ОТСЧЁТ ОСТАНОВЛЕН", 2500, true);
    beep(400);
    return;
  }
  if (cdState == CD_IDLE) {
    if (autoPaused || !bridgeOnline || !sensorConnected || entryLen || sensorSettling()) return;
    uint32_t ready = lastStartMs ? lastStartMs + (uint32_t)queueArr[0].sec * 1000 : 0;
    uint32_t earliest = lastEnqueueMs + 1000;            // секунда, чтобы стартёр увидел номер
    if (ready > earliest) earliest = ready;
    if ((int32_t)(now - earliest) >= 0) beginCountdown();
  } else if (cdState == CD_COUNT) {
    int32_t left = (int32_t)(cdEnd - now);
    if (left <= 0 && sensorCmdPending()) {
      // Мост ещё не подтвердил номер или «Старт готов»: «СТАРТ» — только когда команда дошла. Ждём до 3 с,
      // потом — отсчёт заново (взвод мог не дойти до датчика).
      if (-left > 3000) { cdState = CD_IDLE; armAt = 0; armed = false; flash("СТАРТ ГОТОВ НЕ ДОШЁЛ - ПОВТОР", 2000, true); beep(400); }
      return;
    }
    if (left <= 0) {
      cdState = CD_GATE;
      gateSince = now;
      beep(700);                                         // «СТАРТ» — можно открывать калитку
      sendEvent("G " + String(queueArr[0].bib));
      return;
    }
    int sec = (left + 999) / 1000;
    if (sec != lastBeepSec) { lastBeepSec = sec; beep(90); }   // 5-4-3-2-1
  }
}

// Датчик пишет номер в самой строке старта: «Start 23: 26/11/18 07-42-11». Он надёжнее очереди
// пульта: старт мог дать телефон, а не пульт. Номера нет — берём первого из очереди.
void onSensorStart(const String& line) {
  bool early = cdState == CD_COUNT;
  uint16_t bib = 0;
  int colon = line.indexOf(':');
  if (colon > 5) {
    String num = line.substring(5, colon);
    num.trim();
    bool digits = num.length() > 0 && num.length() <= 3;
    for (unsigned i = 0; i < num.length(); i++) if (!isdigit((unsigned char)num[i])) digits = false;
    if (digits) bib = num.toInt();
  }
  if (bib) {
    // Убрать этот номер из очереди, где бы он ни стоял
    for (int i = 0; i < qn; i++) if (queueArr[i].bib == bib) {
      for (int j = i; j < qn - 1; j++) queueArr[j] = queueArr[j + 1];
      qn--;
      saveQueue();
      break;
    }
    // Повторный старт того же номера (в Classic датчик перезапускает секундомер) — не дублируем на трассе
    for (int i = 0; i < cn; i++) if (course[i].bib == bib) {
      for (int j = i; j < cn - 1; j++) course[j] = course[j + 1];
      cn--;
      break;
    }
  } else if (qn > 0) {
    bib = queueArr[0].bib;
    for (int j = 0; j < qn - 1; j++) queueArr[j] = queueArr[j + 1];
    qn--;
    saveQueue();
  }
  // Трасса пульта заполнена: раньше новый номер молча не попадал в список. Теперь убираем самого раннего
  // (скорее всего, его забыли снять), предупреждаем стартёра и сообщаем приложению («@pult O <номер>»).
  // Номер финиша всё равно считает телефон по времени старта.
  if (bib && cn >= CMAX) {
    uint16_t dropped = course[0].bib;
    for (int j = 0; j < cn - 1; j++) course[j] = course[j + 1];
    cn--;
    sendEvent("O " + String(dropped));
    flash("ТРАССА ПОЛНА: " + String(dropped) + " УБРАН", 3000, true);
    beep(400);
    dropGhosts();   // сошедшие не первыми могли стать первыми у датчика
  }
  if (cn < CMAX) course[cn++] = {bib, (uint32_t)millis()};
  saveCourse();
  lastStartMs = millis();
  cdState = CD_IDLE;
  armed = false;              // следующему стартующему — снова #n и «Старт готов»
  armAt = 0;
  if (bib) sendEvent("S " + String(bib) + (early ? " early" : ""));
  if (early) { flash("РАНО! УШЁЛ " + String(bib), 2500, true); beep(400); }
  else flash(bib ? "УШЁЛ " + String(bib) : String("СТАРТ БЕЗ НОМЕРА"), 2000, true);
}

void addResult(uint16_t bib, const String& txt) {
  for (int i = RMAX - 1; i > 0; i--) results[i] = results[i - 1];
  results[0].bib = bib;
  strncpy(results[0].txt, txt.c_str(), sizeof(results[0].txt) - 1);
  results[0].txt[sizeof(results[0].txt) - 1] = 0;
  if (rn < RMAX) rn++;
}

void onSensorFinish(const String& line) {
  uint32_t cs;
  String txt = fmtResult(line, &cs);
  uint16_t bib = 0;
  if (cn > 0) {
    // Как в приложении: финиш — тому, чей старт был «время заезда» назад (±2,5 с), иначе первому на трассе.
    // Раньше всегда первому — при обгоне или сошедшем без отметки экран пульта расходился с протоколом (аудит 08.12.2026).
    int idx = 0;
    if (cs != 0xFFFFFFFF) {
      uint32_t expected = millis() - cs * 10UL;
      uint32_t bestD = 0xFFFFFFFF;
      for (int i = 0; i < cn; i++) {
        int32_t d = (int32_t)(course[i].t0 - expected);
        uint32_t ad = d < 0 ? (uint32_t)(-d) : (uint32_t)d;
        if (ad < bestD) { bestD = ad; idx = i; }
      }
      if (bestD > MATCH_TOL_MS) idx = 0;
    }
    bib = course[idx].bib;
    for (int j = idx; j < cn - 1; j++) course[j] = course[j + 1];
    cn--;
    saveCourse();
    dropGhosts();
  }
  addResult(bib, txt);
  if (cs < bestCs) { bestCs = cs; bestTxt = "" + String(bib) + " " + txt; }
  sendEvent("F " + String(bib) + " " + txt);
  flash("ФИНИШ " + String(bib) + "  " + txt, 3000, true);
}

void markDnf() {
  uint16_t bib = 0;
  int idx = -1;
  if (entryLen > 0) {
    bib = atoi(entry);
    for (int i = 0; i < cn; i++) if (course[i].bib == bib) idx = i;
  } else if (cn > 0) {
    idx = 0;
  }
  if (idx < 0) {
    if (bib) { removeFromQueue(bib); sendEvent("X " + String(bib)); flash("" + String(bib) + " СНЯТ"); }
    else flash("НА ТРАССЕ НИКОГО");
    entryLen = 0; entry[0] = 0;
    return;
  }
  Run gone = course[idx];
  bib = gone.bib;
  for (int j = idx; j < cn - 1; j++) course[j] = course[j + 1];
  cn--;
  // Первым у датчика стоит тот, кто стартовал раньше всех среди едущих и сошедших не первыми.
  bool first = true;
  for (int i = 0; i < cn && first; i++) first = (int32_t)(course[i].t0 - gone.t0) >= 0;
  if (first) {
    sendSensor("#u");
    saveCourse();
    dropGhosts();
  } else {
    if (gn < CMAX) ghost[gn++] = gone;
    saveCourse();
  }
  addResult(bib, "DNF");
  sendEvent("N " + String(bib));
  flash("СОШЁЛ " + String(bib), 2000, true);
  entryLen = 0; entry[0] = 0;
}

void clearCourseState() {
  settleUntil = millis() + RESET_SETTLE_MS;   // приложение прислало «C» после своего #c — датчик занят
  if (!settleUntil) settleUntil = 1;
  cn = 0;
  gn = 0;
  saveCourse();
  armed = false;
  armAt = 0;
  cdState = CD_IDLE;
  lastStartMs = 0;
}

void resetCourse() {
  sendSensor("#c");
  settleUntil = millis() + RESET_SETTLE_MS;
  if (!settleUntil) settleUntil = 1;
  sendEvent("C");             // приложение тоже очищает «На трассе»
  cn = 0;
  gn = 0;
  saveCourse();
  armed = false;
  armAt = 0;
  cdState = CD_IDLE;
  lastStartMs = 0;
  flash("СБРОС ДАТЧИКА", 1500, true);
  beep(300);
}

void handleSensorLine(String line) {
  line.trim();
  if (line.length() == 0) return;
  String lc = line;
  lc.toLowerCase();
  if (lc.startsWith("start")) onSensorStart(line);
  else if (lc.startsWith("fin") || lc.startsWith("res")) onSensorFinish(line);   // прошивка датчика 3.3: «Res: …»
  else if (lc.startsWith("int") && line.indexOf(':') > 0) lastSplit = line;         // «Int 1: …» — отсечка
  else if (lc.startsWith("t") && line.indexOf(':') > 0 && isdigit((unsigned char)line[1])) lastSplit = line;
  else if (lc.indexOf("invalid") >= 0) { flash("ДАТЧИК ОТКАЗАЛ", 2500, true); beep(400); }
  else if (lc.startsWith("err")) { flash("ДАТЧИК: " + line, 2500, true); beep(400); }
  else if (lc.indexOf("vbat") >= 0) { int e = line.indexOf('='); sensorVbat = e >= 0 ? line.substring(e + 1) : line; sensorVbat.trim(); }
  else if (lc.startsWith("@err")) {
    flash(line.substring(5), 2500, true); beep(400);
    // Мост не передал датчику номер или «Старт готов» (канал занят телефоном, датчик не на связи): взвода нет —
    // отсчёт заново, когда канал освободится. Раньше отсчёт шёл дальше, и спортсмен уходил без «Start» или под чужим
    // номером (стенд прошивок 08.12.2026: 27 из 40 прогонов с командой телефона в отсчёт пульта).
    if (cdState != CD_IDLE || armAt || armed) cancelArming(1600, "ДАТЧИК ЗАНЯТ - ЖДИТЕ НОВЫЙ СИГНАЛ");
  }
}

// Команды из приложения через мост: I <номер> <сек>, D <сек>, Z <сек> (всем одинаковый), Q <номер>, X <номер>, C (сброс), R,
// O <номер>:<сек> … (кто на трассе), H <сек> (датчик настраивается — не взводить), W <был> <стал> (поправка номера финиша),
// L r|a <номера> (стартовый список: заменить очередь / добавить в конец)
void handleAppCommand(String cmd) {
  cmd.trim();
  if (cmd.length() == 0) return;
  char k = cmd[0];
  String a = cmd.substring(1);
  a.trim();
  int sp = a.indexOf(' ');
  if (k == 'I' && sp > 0) {
    uint16_t b = a.substring(0, sp).toInt(), sec = a.substring(sp + 1).toInt();
    setInterval(b, sec);
    for (int i = 0; i < qn; i++) if (queueArr[i].bib == b) queueArr[i].sec = sec;
    saveIntervals();
    saveQueue();
  } else if (k == 'D' || k == 'Z') {          // Z — всем одинаковый: сбросить интервалы по номерам
    defaultSec = a.toInt() > 0 ? a.toInt() : defaultSec;
    if (k == 'Z') ivn = 0;
    for (int i = 0; i < qn; i++) queueArr[i].sec = intervalFor(queueArr[i].bib);
    saveIntervals();
    saveQueue();
    flash((k == 'Z' ? "ВСЕМ " : "ПО УМОЛЧ. ") + String(defaultSec) + " С", 1500);
  } else if (k == 'Q') {
    enqueue(a.toInt());
  } else if (k == 'L') {      // «L r|a 12 15 7 …» — стартовый список из приложения (2.2)
    loadStartList(a);
  } else if (k == 'X') {
    removeFromQueue(a.toInt());
  } else if (k == 'C') {      // в приложении нажат «Сброс» (#c) — очистить трассу
    clearCourseState();
    flash("СБРОС ИЗ ПРИЛОЖЕНИЯ", 1500);
  } else if (k == 'W' && sp > 0) {   // «W <был> <стал>» — приложение поправило номер последнего финиша
    uint16_t was = a.substring(0, sp).toInt(), now = a.substring(sp + 1).toInt();
    // Только среди трёх последних: повтор того же «W» (пульт досылает события после обрыва) не трогает старые записи.
    for (int i = 0; i < rn && i < 3; i++) if (results[i].bib == was) {
      results[i].bib = now;
      String t = String(results[i].txt);
      if (bestTxt == String(was) + " " + t) bestTxt = String(now) + " " + t;
      if (i == 0) flash("ПОПРАВКА: ФИНИШ " + String(now), 2000);
      break;
    }
  } else if (k == 'H') {      // «H 3» — приложение настраивает датчик (режим, время): N секунд не взводить старт
    holdSensor((uint32_t)constrain(a.toInt() > 0 ? a.toInt() : 3, 1, 10) * 1000UL);
  } else if (k == 'R') {
    // Версию — и на запрос: телефон, подключившийся позже пульта, иначе её не знал и слал стартовый список
    // по одному номеру, как старому пульту (перекрёстный анализ 08.12.2026).
    sendEvent("V " + String(FW_VERSION) + " " + FW_DATE);
    for (int i = 0; i < qn; i++) sendEvent("Q " + String(queueArr[i].bib) + " " + String(queueArr[i].sec));
    // 2.2: и кто на трассе — «K 7:12 12:5» (сек с пересечения), по 20 в сообщении; пустая — «K».
    // Телефон добавит к себе тех, кого пропустил, и только потом пришлёт общий список (аудит 08.12.2026).
    uint32_t nowMs = millis();
    String line = "K";
    int inLine = 0;
    for (int i = 0; i < cn; i++) {
      line += " " + String(course[i].bib) + ":" + String((nowMs - course[i].t0) / 1000UL);
      if (++inLine == 20) { sendEvent(line); line = "K"; inLine = 0; }
    }
    if (inLine > 0 || cn == 0) sendEvent(line);
  } else if (k == 'O') {      // «O 7:12 12:5» — кто на трассе по данным приложения (после потери связи)
    // Пустой список не принимаем: трассу очищает только «Сброс» («C»). Раньше телефон, пропустивший старты,
    // пустой командой стирал трассу пульта (аудит «после обрыва», 08.12.2026).
    if (a.indexOf(':') < 0) return;
    // Кто уже был на трассе пульта — остаётся со своим точным временем старта (мс по часам пульта): приложение шлёт
    // целые секунды с отброшенной долей и задержкой доставки, и старт по «O» получался позже настоящего на ~1 с —
    // сошедший не первым, стартовавший чуть позже, оказывался «раньше всех», и «#u» снимал едущего (проверяющий 09.12.2026).
    Run before[CMAX]; int bn = cn;
    for (int i = 0; i < cn; i++) before[i] = course[i];
    cn = 0;
    uint32_t now = millis();
    int pos = 0;
    while (pos < (int)a.length() && cn < CMAX) {
      int end = a.indexOf(' ', pos);
      if (end < 0) end = a.length();
      String item = a.substring(pos, end);
      int colon = item.indexOf(':');
      if (colon > 0) {
        uint16_t b = item.substring(0, colon).toInt();
        uint32_t sec = item.substring(colon + 1).toInt();
        if (b > 0) {
          // Незнакомый пульту — со слов приложения; секунды там с отброшенной долей, поэтому +1 с: старт скорее раньше,
          // чем позже, и сошедший не первым не окажется «раньше» него. Без обрезки к нулю — см. runsFromString.
          uint32_t app0 = now - sec * 1000UL;
          uint32_t t0 = app0 - 1000UL;
          // Своё время — только если это тот же старт. Пульт без связи мог пропустить финиш и повторный старт этого
          // номера — тогда своё время старое на минуты (проверяющий 09.12.2026). Порог 45 с: после перезагрузки часы
          // пульта теряют время с последнего сохранения (до 30 с) — одинаково у едущих и сошедших не первыми, и их
          // порядок верен только со своим временем (3 с ломали порядок — стенд 09.12.2026).
          for (int i = 0; i < bn; i++) if (before[i].bib == b) {
            int32_t d = (int32_t)(before[i].t0 - app0);
            if (d >= -45000 && d <= 45000) t0 = before[i].t0;
            break;
          }
          course[cn++] = {b, t0};
        }
        // Он уже на трассе (строка «Start» до пульта не дошла, пока не было связи) — из очереди его убрать,
        // иначе пульт снова и снова давал бы ему «СТАРТ» (сквозной стенд 08.12.2026).
        bool queued = false;
        for (int q = 0; q < qn && !queued; q++) queued = queueArr[q].bib == b;
        if (b > 0 && queued) { removeFromQueue(b); sendEvent("X " + String(b)); }   // «X» — и копии очереди в приложении
      }
      pos = end + 1;
    }
    saveCourse();
    dropGhosts();   // сошедшие не первыми, стартовавшие раньше всех из списка приложения, — снять у датчика
  }
}

// ================= Клавиатура и кнопка =================
char scanKeys() {
  char found = 0;
  for (int r = 0; r < 4; r++) {
    digitalWrite(ROW_PINS[r], LOW);
    delayMicroseconds(30);
    for (int c = 0; c < 4; c++) if (digitalRead(COL_PINS[c]) == LOW) found = KEYMAP[r][c];
    digitalWrite(ROW_PINS[r], HIGH);
  }
  return found;
}

void onKey(char k) {
  entryAt = millis();
  if (menuMode) { onMenuKey(k); return; }
  if (k >= '0' && k <= '9') {
    if (entryLen < 3) { entry[entryLen++] = k; entry[entryLen] = 0; }
    beep(20);
  } else if (k == 'A') {
    if (entryLen) { enqueue(atoi(entry)); entryLen = 0; entry[0] = 0; }
  } else if (k == '*') {
    if (entryLen) { entry[--entryLen] = 0; }
    else if (screen == SCR_QUEUE) removeLastQueued();
    else if (cdState != CD_IDLE || !autoPaused) pauseAuto();
  } else if (k == '#') {
    screen = (screen + 1) % SCR_COUNT;
    beep(15);
  } else if (k == 'D') {
    menuMode = true; menuEdit = 0; entryLen = 0; entry[0] = 0;
  }
}

void onMenuKey(char k) {
  if (menuEdit == 1) {                       // ввод интервала по умолчанию
    if (k >= '0' && k <= '9' && entryLen < 3) { entry[entryLen++] = k; entry[entryLen] = 0; }
    else if (k == '*' && entryLen) entry[--entryLen] = 0;
    else if (k == 'A' && entryLen) {
      int v = atoi(entry);
      if (v >= 1) {
        defaultSec = v; ivn = 0;                       // с пульта — всем одинаковый
        for (int i = 0; i < qn; i++) queueArr[i].sec = v;
        saveIntervals(); saveQueue();
        flash("ВСЕМ " + String(v) + " С", 1500);
      }
      entryLen = 0; entry[0] = 0; menuEdit = 0; menuMode = false;
    } else if (k == 'D') { menuEdit = 0; entryLen = 0; entry[0] = 0; }
    return;
  }
  switch (k) {
    case '1': menuEdit = 1; entryLen = 0; entry[0] = 0; break;
    case '2': sendSensor("#l"); flash("ЛАЗЕР: НАСТРОЙКА", 1500); menuMode = false; break;
    case '3':
      if (sensorSettling()) { flash("ДАТЧИК ЗАНЯТ - 3 С", 1500); menuMode = false; break; }
      // Сначала номер первого в очереди: иначе датчик записал бы «Start» с прежним номером, а следующий отсчёт
      // счёл бы датчик уже взведённым и номер не послал (стенд прошивки 08.12.2026). #T — через 0,8 с, как в отсчёте.
      // Команда не ушла (моста нет) — «#T» следом не шлём и «СТАРТ ГОТОВ» не пишем: на экране осталось бы
      // «СТАРТ ГОТОВ» поверх «НЕТ СВЯЗИ С МОСТОМ», а через 0,8 с, когда мост вернётся, датчик взвёлся бы
      // с прежним номером (клавиатура вслепую, прогон 08.12.2026).
      {
        bool sent;
        if (qn > 0 && !armed) {
          char n[8];
          snprintf(n, sizeof(n), "#n%03u", (unsigned)queueArr[0].bib);
          sent = sendSensor(n);
          if (sent) { armedFor = queueArr[0].bib; armAt = millis() + 800; }
        } else if (qn > 0) sent = sendSensor("#T");
        // Очередь пуста — взвод ни для кого: «armed» не ставим. Иначе номер, набранный следом, ушёл бы на отсчёт
        // без «#n» (пульт считал бы датчик уже взведённым для него), и датчик записал бы старт с прежним номером.
        else sent = sendSensor("#T");
        if (sent) flash("СТАРТ ГОТОВ", 1500);
      }
      menuMode = false; break;
    case '4': brightness = (brightness + 1) % 4; oled.setContrast(40 + brightness * 70); prefs.putUChar("bright", brightness); break;
    case '5':
      if (clearConfirmUntil && (int32_t)(clearConfirmUntil - millis()) > 0) {
        while (qn) removeLastQueued();
        cdState = CD_IDLE; menuMode = false; flash("ОЧЕРЕДЬ ОЧИЩЕНА", 1500);
      } else { clearConfirmUntil = millis() + 3000; flash("НАЖМИТЕ 5 ЕЩЁ РАЗ", 3000); }
      break;
    case '6': forgetBridge(); flash("ИЩУ МОСТ...", 2000); menuMode = false; break;
    case '7': sendSensor("#o3"); holdSensor(RESET_SETTLE_MS); flash("КАЛИТКА БЕЗ ФИКСАЦИИ", 2000); menuMode = false; break;
    case '8': sendSensor("#o2"); holdSensor(RESET_SETTLE_MS); flash("КАЛИТКА С ФИКСАЦИЕЙ", 2000); menuMode = false; break;
    case '*': case 'D': case '#': menuMode = false; break;
  }
}

void keypadLoop() {
  static char stable = 0, last = 0;
  static uint32_t changedAt = 0, pressedAt = 0;
  static bool holdFired = false;
  char k = scanKeys();
  uint32_t now = millis();
  if (k != last) { last = k; changedAt = now; }
  if (now - changedAt < 30 || k == stable) {
    // удержание B и C
    if (stable && !holdFired && !menuMode) {
      if (stable == 'B' && now - pressedAt > 1000) { holdFired = true; markDnf(); }
      if (stable == 'C' && now - pressedAt > 2000) { holdFired = true; resetCourse(); }
    }
    return;
  }
  stable = k;
  if (k) {
    lastKey = String(k);
    pressedAt = now;
    holdFired = false;
    if (k == 'B' || k == 'C') { if (menuMode) onKey(k); else beep(15); }
    else onKey(k);
  }
}

void startButtonLoop() {
  static bool lastState = true;
  static uint32_t changedAt = 0;
  bool s = digitalRead(PIN_START);
  if (s != lastState && millis() - changedAt > 40) {
    changedAt = millis();
    lastState = s;
    if (!s) { lastKey = "СТАРТ"; pressStart(); }
  }
}

// ================= Питание =================
void powerLoop() {
  static uint32_t last = 0;
  if (millis() - last < 1000) return;
  last = millis();
  uint32_t mv = 0;
  for (int i = 0; i < 8; i++) mv += analogReadMilliVolts(PIN_VBAT);
  vbat = mv / 8 * 2 / 1000.0f;
  charging = digitalRead(PIN_CHG) == LOW;
  if (vbat < VBAT_OFF && !charging) {
    if (!lowSince) lowSince = millis();
    if (millis() - lowSince > 10000) {
      oled.clearBuffer();
      oled.setFont(u8g2_font_10x20_t_cyrillic);
      oled.drawUTF8(20, 40, "АККУМУЛЯТОР РАЗРЯЖЕН");
      oled.sendBuffer();
      delay(4000);
      oled.setPowerSave(1);
      esp_deep_sleep_start();     // выход — выключить и включить тумблер после зарядки
    }
  } else lowSince = 0;
}

// ================= Светодиоды =================
// ГОТОВ: горит, раз в 2 с моргает — мост и датчик на связи; мигает — мост есть, датчика нет; не горит — моста нет.
// ОШИБКА: горит — нет связи с мостом; мигает — пора заряжать.
void ledLoop() {
  uint32_t now = millis();
  bool ok = bridgeOnline && (sensorConnected ? now % 2000 >= 100 : now % 1000 < 500);
  bool err = !bridgeOnline || (vbat < VBAT_WARN && !charging && now % 1000 < 500);
  digitalWrite(PIN_LED_OK, ok);
  digitalWrite(PIN_LED_ERR, err);
}

// ================= Экран =================
void drawStatusColumn(int x) {
  oled.setFont(u8g2_font_6x13_t_cyrillic);
  oled.drawVLine(x - 4, 0, 64);
  oled.drawUTF8(x, 11, ("ТРАССА " + String(cn)).c_str());
  if (rn) oled.drawUTF8(x, 25, (String(results[0].bib) + " " + results[0].txt).c_str());
  if (qn > 1) oled.drawUTF8(x, 39, ("СЛЕД " + String(queueArr[1].bib)).c_str());
  char b[24];
  snprintf(b, sizeof(b), "%s %.1fВ", bridgeOnline ? (sensorConnected ? "ОК" : "ДАТЧ?") : "НЕТ", vbat);
  if (vbat < VBAT_WARN && (millis() / 500) % 2) snprintf(b, sizeof(b), "ЗАРЯДИТЬ!");
  if (charging) snprintf(b, sizeof(b), "ЗАРЯД %.1fВ", vbat);
  oled.drawUTF8(x, 62, b);
}

void drawStart() {
  oled.setFont(u8g2_font_6x13_t_cyrillic);
  if (entryLen) {
    oled.drawUTF8(0, 11, "НОВЫЙ НОМЕР");
    oled.setFont(u8g2_font_logisoso32_tn);
    String e = String(entry) + ((millis() / 400) % 2 ? "-" : "");
    oled.drawStr(0, 52, e.c_str());
    oled.setFont(u8g2_font_6x13_t_cyrillic);
    oled.drawUTF8(0, 63, ("A — В ОЧЕРЕДЬ - " + String(intervalFor(atoi(entry))) + " С").c_str());
  } else if (qn == 0) {
    oled.drawUTF8(0, 11, "ОЧЕРЕДЬ ПУСТА");
    oled.setFont(u8g2_font_10x20_t_cyrillic);
    oled.drawUTF8(0, 44, "НАБЕРИТЕ НОМЕР");
  } else {
    uint32_t now = millis();
    oled.setFont(u8g2_font_6x13_t_cyrillic);
    String head, big2;
    if (cdState == CD_COUNT) { head = "ОТСЧЁТ"; big2 = String((int)(((int32_t)(cdEnd - now) + 999) / 1000)); }
    else if (cdState == CD_GATE) { head = "СТАРТ! ОТКРЫВАЙТЕ КАЛИТКУ"; big2 = fmtCountdown(-(int32_t)(now - gateSince)); }
    else if (autoPaused) head = "ПАУЗА - НАЖМИТЕ СТАРТ";
    else if (!bridgeOnline) head = "НЕТ СВЯЗИ С МОСТОМ";
    else if (!sensorConnected) head = "НЕТ ДАТЧИКА - ЖДУ";
    else {
      uint32_t ready = lastStartMs ? lastStartMs + (uint32_t)queueArr[0].sec * 1000 : 0;
      head = "СЛЕДУЮЩИЙ";
      if ((int32_t)(ready - now) > 0) big2 = fmtCountdown((int32_t)(ready - now));
    }
    oled.drawUTF8(0, 11, head.c_str());
    oled.setFont(u8g2_font_logisoso32_tn);
    oled.drawStr(0, 52, String(queueArr[0].bib).c_str());
    if (big2.length()) {
      int w = oled.getStrWidth(big2.c_str());
      oled.drawStr(176 - w, 52, big2.c_str());
    }
    if (cdState == CD_GATE && (now / 300) % 2) oled.drawFrame(0, 14, 178, 50);
  }
  drawStatusColumn(182);
}

void drawQueue() {
  oled.setFont(u8g2_font_6x13_t_cyrillic);
  oled.drawUTF8(0, 11, ("ОЧЕРЕДЬ " + String(qn)).c_str());
  oled.drawUTF8(132, 11, ("НА ТРАССЕ " + String(cn)).c_str());
  oled.drawHLine(0, 14, 256);
  oled.drawVLine(127, 14, 50);
  for (int i = 0; i < 4 && i < qn; i++) {
    int y = 27 + i * 12;
    oled.drawUTF8(0, y, ((i == 0 ? "> " : "  ") + String(queueArr[i].bib)).c_str());
    String t = "+" + String(queueArr[i].sec) + "с";
    if (i == 0 && cdState == CD_COUNT) t = "ОТСЧЁТ";
    if (i == 0 && cdState == CD_GATE) t = "СТАРТ!";
    oled.drawUTF8(120 - oled.getUTF8Width(t.c_str()), y, t.c_str());
  }
  for (int i = 0; i < 4 && i < cn; i++) {
    int y = 27 + i * 12;
    oled.drawUTF8(132, y, String(course[i].bib).c_str());
    String t = fmtElapsed(millis() - course[i].t0);
    oled.drawUTF8(254 - oled.getUTF8Width(t.c_str()), y, t.c_str());
  }
}

void drawResults() {
  oled.setFont(u8g2_font_6x13_t_cyrillic);
  oled.drawUTF8(0, 11, "РЕЗУЛЬТАТЫ");
  if (bestTxt.length()) oled.drawUTF8(110, 11, ("ЛУЧШ " + bestTxt).c_str());
  oled.drawHLine(0, 14, 256);
  for (int i = 0; i < 8 && i < rn; i++) {
    int x = i < 4 ? 0 : 132, y = 27 + (i % 4) * 12;
    oled.drawUTF8(x, y, String(results[i].bib).c_str());
    oled.drawUTF8(x + 120 - oled.getUTF8Width(results[i].txt), y, results[i].txt);
  }
  if (rn == 0) oled.drawUTF8(0, 40, "ПОКА НЕТ ФИНИШЕЙ");
}

void drawService() {
  oled.setFont(u8g2_font_6x13_t_cyrillic);
  char b[80];                     // кириллица — по два байта на букву
  uint32_t total = sentOk + sentFail;
  snprintf(b, sizeof(b), "МОСТ: %s  КАНАЛ %u  ДОСТАВЛЕНО %u%%", bridgeOnline ? "ОК" : "НЕТ", channel,
           total ? (unsigned)(sentOk * 100 / total) : 0);
  oled.drawUTF8(0, 11, b);
  snprintf(b, sizeof(b), "ДАТЧИК: %s   ТЕЛЕФОН: %s", sensorConnected ? "ПОДКЛЮЧЁН" : "НЕТ", phoneConnected ? "ДА" : "НЕТ");
  oled.drawUTF8(0, 25, b);
  snprintf(b, sizeof(b), "ПУЛЬТ %.2fВ %s   ДАТЧИК %s", vbat, charging ? "ЗАРЯД" : "", sensorVbat.length() ? sensorVbat.c_str() : "?");
  oled.drawUTF8(0, 39, b);
  snprintf(b, sizeof(b), "ИНТЕРВАЛ %u С  НОМЕРОВ %d  КЛ %s  v%s", defaultSec, ivn, lastKey.c_str(), FW_VERSION);
  oled.drawUTF8(0, 53, b);
  if (lastSplit.length()) oled.drawUTF8(0, 64, lastSplit.c_str());
}

void drawMenu() {
  oled.setFont(u8g2_font_6x13_t_cyrillic);
  if (menuEdit == 1) {
    oled.drawUTF8(0, 11, "ИНТЕРВАЛ ВСЕМ, С (ОТ ПРЕДЫД. СТАРТА)");
    oled.setFont(u8g2_font_logisoso32_tn);
    oled.drawStr(0, 52, entryLen ? entry : String(defaultSec).c_str());
    oled.setFont(u8g2_font_6x13_t_cyrillic);
    oled.drawUTF8(0, 63, "A — СОХРАНИТЬ  D — НАЗАД");
    return;
  }
  oled.drawUTF8(0, 11, "МЕНЮ");
  oled.drawUTF8(0, 25, "1 ИНТЕРВАЛ ВСЕМ");
  oled.drawUTF8(0, 38, "2 ЛАЗЕР (#l)");
  oled.drawUTF8(0, 51, "3 СТАРТ ГОТОВ (#T)");
  oled.drawUTF8(132, 25, "4 ЯРКОСТЬ");
  oled.drawUTF8(132, 38, "5 ОЧИСТИТЬ ОЧЕРЕДЬ");
  oled.drawUTF8(132, 51, "6 ИСКАТЬ МОСТ");
  oled.drawUTF8(132, 64, "7 КАЛ.БЕЗ Ф. 8 С Ф.");
  oled.drawUTF8(0, 64, "* — ВЫХОД");
}

void drawFlash() {
  if (flashInverse) { oled.drawBox(0, 0, 256, 64); oled.setDrawColor(0); }
  oled.setFont(u8g2_font_10x20_t_cyrillic);
  int w = oled.getUTF8Width(flashText.c_str());
  // Длиннее 25 знаков крупный шрифт не помещается («НЕТ ДАТЧИКА - ОТСЧЁТ ОСТАНОВЛЕН» обрезалось) — мельче.
  if (w > 256) { oled.setFont(u8g2_font_6x13_t_cyrillic); w = oled.getUTF8Width(flashText.c_str()); }
  oled.drawUTF8(w < 256 ? (256 - w) / 2 : 0, 40, flashText.c_str());
  oled.setDrawColor(1);
}

void render() {
  static uint32_t last = 0;
  if (millis() - last < 100) return;
  last = millis();
  oled.clearBuffer();
  if (flashUntil && (int32_t)(flashUntil - millis()) > 0) drawFlash();
  else if (menuMode) drawMenu();
  else if (screen == SCR_START) drawStart();
  else if (screen == SCR_QUEUE) drawQueue();
  else if (screen == SCR_RESULTS) drawResults();
  else drawService();
  oled.sendBuffer();
}

// ================= setup / loop =================
void setup() {
  Serial.begin(115200);
  for (int i = 0; i < 4; i++) { pinMode(ROW_PINS[i], OUTPUT); digitalWrite(ROW_PINS[i], HIGH); pinMode(COL_PINS[i], INPUT_PULLUP); }
  pinMode(PIN_START, INPUT_PULLUP);
  pinMode(PIN_BUZZ, OUTPUT);
  digitalWrite(PIN_BUZZ, LOW);
  pinMode(PIN_CHG, INPUT);
  pinMode(PIN_LED_OK, OUTPUT);
  pinMode(PIN_LED_ERR, OUTPUT);
  digitalWrite(PIN_LED_OK, HIGH);    // проверка ламп: при включении горят оба
  digitalWrite(PIN_LED_ERR, HIGH);
  analogSetPinAttenuation(PIN_VBAT, ADC_11db);

  prefs.begin("pult", false);
  // Номера сообщений — со случайного: после перезагрузки пульта мост не примет их за повторы.
  txSeq = (uint16_t)(esp_random() & 0xFFFF);
  if (txSeq == 0) txSeq = 1;
  if (prefs.getBytesLength("brMac") == 6) { prefs.getBytes("brMac", bridgeMac, 6); haveBridge = true; }
  channel = prefs.getUChar("ch", 6);
  brightness = prefs.getUChar("bright", 3);
  loadIntervals();
  loadCourse();   // сначала трасса: из очереди при загрузке отсеиваются те, кто уже на ней
  loadQueue();

  oled.begin();
  oled.enableUTF8Print();
  oled.setContrast(40 + brightness * 70);
  oled.clearBuffer();
  oled.setFont(u8g2_font_10x20_t_cyrillic);
  oled.drawUTF8(30, 30, "ФОТО-ФИНИШ - СТАРТ");
  oled.setFont(u8g2_font_6x13_t_cyrillic);
  oled.drawUTF8(30, 52, (String("поиск моста...   v") + FW_VERSION).c_str());
  oled.sendBuffer();

  rxQueue = xQueueCreate(24, sizeof(RxPacket));
  radioBegin();
}

void loop() {
  RxPacket p;
  while (xQueueReceive(rxQueue, &p, 0) == pdTRUE) handleRadioPacket(p);
  helloLoop();
  pingLoop();
  resendLoop();
  keypadLoop();
  startButtonLoop();
  autoStartLoop();
  courseSaveLoop();
  powerLoop();
  ledLoop();
  if (entryLen && millis() - entryAt > 15000) { entryLen = 0; entry[0] = 0; }
  if (buzzUntil && (int32_t)(millis() - buzzUntil) > 0) { digitalWrite(PIN_BUZZ, LOW); buzzUntil = 0; }
  render();
  delay(5);
}
