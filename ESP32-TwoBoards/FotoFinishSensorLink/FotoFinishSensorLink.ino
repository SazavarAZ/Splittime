// FotoFinishSensorLink — плата связи с датчиком (вторая плата моста «Фото-финиш»).
//
// Зачем: на одной плате ESP32 Wi-Fi (телефон) и Bluetooth (датчик HC-06) делят одну антенну,
// и под нагрузкой связь с датчиком рвалась (проверено 18–20.11.2026). Поэтому мост разделён:
//   • эта плата — ТОЛЬКО Bluetooth к датчику, Wi-Fi выключен совсем;
//   • плата FotoFinishBridgeWiFi — Wi-Fi для телефонов, журнал результатов, пульт.
//
// Соединение (три провода, крест-накрест):
//   GPIO17 (TX2) этой платы → GPIO16 (RX2) платы Wi-Fi
//   GPIO16 (RX2) этой платы ← GPIO17 (TX2) платы Wi-Fi
//   GND — GND
// Питание — каждой плате свой USB (или VIN–VIN от одного источника 5 В). Выводы 3V3 не соединять.
//
// Плата: обычный ESP32 (WROOM-32 / DevKit). S2, S3, C3, C6 не подходят: у них нет Bluetooth Classic.
// Arduino IDE: плата «ESP32 Dev Module», ядро esp32 2.0.17, Partition Scheme — «Huge APP (3MB No OTA/1MB SPIFFS)»:
// программа занимает ~1,5 МБ и в стандартную схему (1,25 МБ) не входит (проверено сборкой 28.11.2026).
//
// Обмен с платой Wi-Fi — строками, первая буква — пометка.
//   К нам:  S<команда датчику>      — передать датчику как есть
//           Cwant <1|0> <MAC|-> <имя|->  — к какому датчику подключаться (0 — не подключаться)
//           Cnow                    — попробовать подключиться прямо сейчас
//           Creset                  — перезапустить эту плату
//           Cscan                   — найти Bluetooth-устройства рядом
//   От нас: H<0|1|2>   — состояние раз в секунду: 0 ищу, 1 подключаюсь/ищу в эфире, 2 датчик на связи
//           S<строка>  — строка от датчика, целиком
//           B / D<MAC rssi имя> / N<сколько> — поиск: начат / устройство / закончен
//           E<текст> / O<текст> — ошибка и сообщение для приложения
//           R<причина> — плата включилась, причина перезагрузки
//           M<текст>   — запись в журнал (монитор порта платы Wi-Fi)
//
// Монитор порта этой платы (USB, 115200): видно всё, что происходит; строки «#…» и «?…» уходят датчику,
// «scan» — поиск, «mac 00:21:13:01:84:65» — задать датчик вручную (для проверки без второй платы).

#include <esp_arduino_version.h>
#include <esp_bt.h>
#include <esp_system.h>
#include <esp_task_wdt.h>
#include <BluetoothSerial.h>
#include <esp_gap_bt_api.h>
#include <Preferences.h>
#include <WiFi.h>

// 2.2 — 24.11.2026: датчик HC-06, который не передаёт имя, находится сам (если рядом он один, как на мосту
// из одной платы); найденный адрес запоминается — после обрыва подключаемся сразу по нему, без поиска.
// 2.3 — 24.11.2026: сторожевой таймер (зависшая плата перезапускается сама); нет связи с датчиком 10 минут —
// перезапуск (Bluetooth «глохнет»); уже найденный датчик ищется и по имени, и по адресу, а из двух
// выбирается прежний; Creset — перезапуск по команде моста.
// 2.4 — 28.11.2026: команда, пришедшая, когда связи с датчиком уже нет, не пропадает молча — плата Wi-Fi
// получает ошибку и передаёт её приложению; без цели плата не перезапускается через 10 минут.
static const char* FW_VERSION  = "2.4 от 28.11.2026";
static const unsigned long DEAF_MS = 600000;   // столько без связи с датчиком — перезапустить плату
static const char* DEFAULT_SENSOR_NAME = "HC-06";
static const char* LINK_NAME   = "FotoFinish-Link";
static const char* SENSOR_PIN  = "1234";     // PIN модуля HC-06
static const int   LED_PIN     = 2;          // встроенный светодиод DevKit
static const int   UART_RX_PIN = 16, UART_TX_PIN = 17;

BluetoothSerial SerialBT;
Preferences prefs;

bool   want = true;          // подключаться ли к датчику
String targetMac;            // по адресу…
String targetName;           // …или по имени (если адрес не задан)
String learnedMac;           // адрес, найденный по имени: дальше подключаемся по нему, без поиска
int    learnedFails = 0;     // неудач подряд по запомненному адресу — после трёх ищем заново
bool   connectNow = false;
bool   scanRequested = false;
int    state = 0;            // 0 ищу, 1 подключаюсь, 2 на связи
int    failsInRow = 0;
unsigned long lastAttempt = 0, lastBeat = 0, linkedAt = 0, settleUntil = 0;
unsigned long lastLinkedAt = 0;   // когда датчик последний раз был на связи (или не был нужен)

String uartIn, usbIn, sensorLine;
unsigned long sensorLineAt = 0;

// ---------- Вывод ----------
void out(char kind, const String& text) {
  Serial2.print(kind);
  Serial2.print(text);
  Serial2.print('\n');
}
void note(const String& text) {          // и в свой монитор порта, и в журнал платы Wi-Fi
  Serial.println(text);
  out('M', text);
}
void beat() {
  esp_task_wdt_reset();
  out('H', String(state));
  lastBeat = millis();
}
void setState(int s) {
  if (s == state) return;
  state = s;
  beat();
  digitalWrite(LED_PIN, s == 2 ? HIGH : LOW);
}

// ---------- Bluetooth ----------
bool linked() { return SerialBT.connected(); }

bool isMac(const String& s) {
  if (s.length() != 17) return false;
  for (int i = 0; i < 17; i++) {
    char c = s[i];
    if (i % 3 == 2) { if (c != ':') return false; }
    else if (!isxdigit((unsigned char)c)) return false;
  }
  return true;
}
void parseMac(const String& s, uint8_t o[6]) {
  for (int i = 0; i < 6; i++) o[i] = (uint8_t)strtoul(s.substring(i * 3, i * 3 + 2).c_str(), nullptr, 16);
}

// Старый ключ сопряжения датчик HC-06 не принимает — стираем, он сопрягается заново по PIN сам.
void forgetPairings() {
  int n = esp_bt_gap_get_bond_device_num();
  if (n <= 0) return;
  esp_bd_addr_t list[16];
  if (n > 16) n = 16;
  if (esp_bt_gap_get_bond_device_list(&n, list) != ESP_OK) return;
  for (int i = 0; i < n; i++) esp_bt_gap_remove_bond_device(list[i]);
  Serial.println("Bluetooth: стёрто сопряжений: " + String(n));
}

// Библиотека BluetoothSerial (ядро 2.0.17) после удачного подключения по адресу отказывается искать,
// пока не случится неудачная попытка подключения. Сбрасываем это попыткой к несуществующему адресу.
// Только когда датчик НЕ на связи: такая попытка рвёт живое соединение.
BTScanResults* discoverSafe(int ms) {
  if (linked() || (long)(settleUntil - millis()) > 0) return nullptr;
  BTScanResults* r = SerialBT.discover(ms);
  if (r || linked()) return r;
  uint8_t none[6] = {0x02, 0x00, 0x00, 0x00, 0x00, 0x01};
  beat();
  SerialBT.connect(none);
  beat();
  return SerialBT.discover(ms);
}

void runScan() {
  if (linked()) { out('E', "сначала отключите датчик (@disconnect), потом @scan"); return; }
  setState(1);
  out('B', "");
  Serial.println("Поиск устройств рядом, 10 с…");
  BTScanResults* res = discoverSafe(10000);
  int count = res ? res->getCount() : 0;
  for (int i = 0; i < count; i++) {
    BTAdvertisedDevice* d = res->getDevice(i);
    String mac = String(d->getAddress().toString().c_str());
    mac.toUpperCase();
    String name = d->haveName() ? String(d->getName().c_str()) : String("?");
    int rssi = d->haveRSSI() ? d->getRSSI() : -100;
    String line = mac + " " + String(rssi) + " " + name;
    out('D', line);
    Serial.println("  " + line);
  }
  SerialBT.discoverClear();
  out('N', String(count));
  Serial.println("Найдено: " + String(count));
  setState(0);
  lastAttempt = millis();
}

// Адрес похож на модуль HC-05/HC-06 (по первым байтам — производителю чипа). Тот же список, что у моста.
bool looksLikeHC0x(const String& mac) {
  static const char* prefixes[] = {"00:21:13", "98:D3:", "00:14:03", "00:18:E4", "00:18:91",
                                   "00:13:EF", "00:12:6F", "20:15:", "20:16:", "20:17:", "20:19:"};
  for (const char* p : prefixes) if (mac.startsWith(p)) return true;
  return false;
}

// Адрес датчика по имени (когда адрес не задан). Пусто — не нашли.
// Многие HC-06 при поиске имя не передают. Если ищем стандартный «HC-06» и устройства с таким именем нет,
// берём модуль HC-0x без имени — но только если рядом он один: при двух датчиках (старт и финиш)
// по силе сигнала мост перескакивал бы с одного на другой.
String findByName(const String& name) {
  BTScanResults* res = discoverSafe(6000);
  int count = res ? res->getCount() : 0;
  String found, single;
  int unnamed = 0;
  bool known = false;          // рядом датчик, с которым уже работали, — он важнее одноимённых
  for (int i = 0; i < count && !known; i++) {
    BTAdvertisedDevice* d = res->getDevice(i);
    String mac = String(d->getAddress().toString().c_str());
    mac.toUpperCase();
    if (learnedMac.length() && mac == learnedMac) {
      known = true;
      found = mac;
    } else if (d->haveName()) {
      if (found.length() == 0 && name.equalsIgnoreCase(String(d->getName().c_str()))) found = mac;
    } else if (looksLikeHC0x(mac)) {
      unnamed++;
      single = mac;
    }
  }
  SerialBT.discoverClear();
  if (found.length() || !name.equalsIgnoreCase(DEFAULT_SENSOR_NAME)) return found;
  if (unnamed == 1) {
    out('O', "датчик без имени, рядом один HC-06: " + single);
    return single;
  }
  if (unnamed > 1 && failsInRow % 10 == 0)
    out('E', "рядом несколько датчиков HC-06 — выберите стартовый по адресу: «Найти датчики рядом»");
  return "";
}

void tryConnect() {
  setState(1);
  String mac = targetMac;
  bool viaLearned = false;
  if (mac.length() == 0 && learnedMac.length() && learnedFails < 3) {
    mac = learnedMac;             // датчик уже находили — сразу по адресу, без поиска на 6–12 с
    viaLearned = true;
  }
  if (mac.length() == 0 && targetName.length()) {
    mac = findByName(targetName);
    if (mac.length() == 0) {
      if (failsInRow == 0) note("Датчик с именем «" + targetName + "» рядом не найден — включите датчик или задайте адрес («Найти датчики рядом»)");
      failsInRow++;
      learnedFails = 0;        // поиск не помог — снова пробуем запомненный адрес (датчик мог включиться)
      lastAttempt = millis();
      setState(0);
      return;
    }
  }
  if (mac.length() == 0) { lastAttempt = millis(); setState(0); return; }
  uint8_t addr[6];
  parseMac(mac, addr);
  // Подключение молчит до 10 с, а перед ним мог идти поиск по имени (ещё до 16 с). Плата Wi-Fi ждёт пульс
  // не дольше 25 с — напоминаем о себе, иначе она решит, что эта плата не отвечает.
  beat();
  unsigned long t0 = millis();
  bool ok = SerialBT.connect(addr);
  float took = (millis() - t0) / 1000.0;
  lastAttempt = millis();
  if (ok && linked()) {
    failsInRow = 0;
    learnedFails = 0;
    if (targetMac.length() == 0 && mac != learnedMac) {
      learnedMac = mac;
      prefs.putString("lmac", mac);
    }
    linkedAt = millis();
    settleUntil = millis() + 3000;
    note("Датчик " + mac + ": подключён за " + String(took, 1) + " с");
    setState(2);
  } else {
    // Первую и каждую десятую неудачу пишем в журнал, чтобы не засорять его, пока датчик выключен.
    if (failsInRow % 10 == 0) note("Датчик " + mac + ": не ответил за " + String(took, 1) + " с (попытка " + String(failsInRow + 1) + ")");
    failsInRow++;
    if (viaLearned) learnedFails++;   // после трёх неудач по запомненному адресу снова ищем по имени
    setState(0);
  }
}

// ---------- Команды ----------
void saveTarget() {
  prefs.putBool("want", want);
  prefs.putString("mac", targetMac);
  prefs.putString("name", targetName);
}

void control(const String& c) {
  if (c == "now") { connectNow = true; return; }
  if (c == "reset") { note("Перезапуск по команде моста"); delay(200); ESP.restart(); }
  if (c == "scan") { scanRequested = true; return; }
  if (c.startsWith("want ")) {
    // want <1|0> <MAC|-> <имя|->
    int a = c.indexOf(' ', 5);
    if (a < 0) return;
    int b = c.indexOf(' ', a + 1);
    bool w = c.substring(5, a) == "1";
    String m = b < 0 ? c.substring(a + 1) : c.substring(a + 1, b);
    String n = b < 0 ? String("-") : c.substring(b + 1);
    m.trim(); n.trim();
    if (m == "-") m = "";
    if (n == "-") n = "";
    m.toUpperCase();
    if (m.length() && !isMac(m)) return;          // испорченная строка — не трогаем цель
    bool targetChanged = m != targetMac || n != targetName;
    if (w == want && !targetChanged) return;
    want = w; targetMac = m; targetName = n;
    if (targetChanged) { learnedMac = ""; learnedFails = 0; prefs.remove("lmac"); }   // новая цель — старый адрес не подходит
    saveTarget();
    Serial.println(String("Цель: ") + (want ? "" : "(пауза) ") + (m.length() ? m : (n.length() ? "имя " + n : String("не задана"))));
    if (linked() && (!want || targetChanged)) {
      SerialBT.disconnect();
      note("Датчик: отключён по команде");
    }
    failsInRow = 0;
    if (want) connectNow = true;
  }
}

void toSensor(const String& line) {
  if (!linked()) {
    // Связь только что оборвалась, а плата Wi-Fi ещё не знает (состояние уходит раз в секунду).
    // Раньше команда (например, СТАРТ) молча пропадала — приложение не получало ни «Ok», ни отказа.
    out('E', "датчик не на связи — команда не передана: " + line);
    Serial.println("датчик не на связи, команда не передана: " + line);
    return;
  }
  SerialBT.print(line + "\r\n");
}

void uartLine(const String& f) {
  if (f.length() == 0) return;
  char k = f[0];
  String p = f.substring(1);
  if (k == 'S') { toSensor(p); Serial.println("> " + p); }
  else if (k == 'C') control(p);
}

void usbLine(String l) {
  l.trim();
  if (l.length() == 0) return;
  if (l[0] == '#' || l[0] == '?') {
    if (linked()) { toSensor(l); Serial.println("> " + l); }
    else Serial.println("датчик не на связи");
  } else if (l == "scan") {
    scanRequested = true;
  } else if (l.startsWith("mac ")) {
    String m = l.substring(4); m.trim(); m.toUpperCase();
    if (isMac(m)) control("want 1 " + m + " -");
    else Serial.println("адрес вида 00:21:13:01:84:65");
  } else if (l == "status") {
    Serial.println(String("Состояние ") + state + ", цель " + (targetMac.length() ? targetMac : targetName) +
                   (want ? "" : " (пауза)") + ", память " + String(ESP.getFreeHeap()) +
                   (state == 2 ? ", на связи " + String((millis() - linkedAt) / 1000) + " с" : String("")));
  } else {
    Serial.println("команды: #… / ?… — датчику, scan, mac <адрес>, status");
  }
}

void sensorLineDone() {
  out('S', sensorLine);
  Serial.println(sensorLine);
  sensorLine = "";
}

// ---------- Запуск и цикл ----------
// Те же слова, что у моста в @diag.
const char* resetReasonText() {
  switch (esp_reset_reason()) {
    case ESP_RST_POWERON:   return "питание";
    case ESP_RST_SW:        return "команда";
    case ESP_RST_PANIC:     return "сбой";
    case ESP_RST_INT_WDT:
    case ESP_RST_TASK_WDT:
    case ESP_RST_WDT:       return "зависание";
    case ESP_RST_BROWNOUT:  return "просадка_питания";
    default:                return "неизвестно";
  }
}

void setup() {
  Serial.begin(115200);
  pinMode(LED_PIN, OUTPUT);
  digitalWrite(LED_PIN, LOW);
  WiFi.mode(WIFI_OFF);                       // Wi-Fi этой плате не нужен — эфир целиком для Bluetooth

  Serial2.setRxBufferSize(2048);
  Serial2.begin(115200, SERIAL_8N1, UART_RX_PIN, UART_TX_PIN);

  prefs.begin("link", false);
  want = prefs.getBool("want", true);
  targetMac = prefs.getString("mac", "");
  targetName = prefs.getString("name", "");
  if (targetMac.length() == 0) learnedMac = prefs.getString("lmac", "");

  // BLE не нужен: отдаём его память и включаем только Classic Bluetooth.
  if (esp_bt_controller_get_status() == ESP_BT_CONTROLLER_STATUS_IDLE) {
    esp_bt_controller_mem_release(ESP_BT_MODE_BLE);
    esp_bt_controller_config_t cfg = BT_CONTROLLER_INIT_CONFIG_DEFAULT();
    cfg.mode = ESP_BT_MODE_CLASSIC_BT;
    if (esp_bt_controller_init(&cfg) == ESP_OK) esp_bt_controller_enable(ESP_BT_MODE_CLASSIC_BT);
  }
#if ESP_ARDUINO_VERSION_MAJOR >= 3
  SerialBT.disableSSP();
  SerialBT.setPin(SENSOR_PIN, strlen(SENSOR_PIN));
  SerialBT.begin(LINK_NAME, true);
#else
  SerialBT.begin(LINK_NAME, true);
  SerialBT.setPin(SENSOR_PIN);
#endif
  esp_bredr_tx_power_set(ESP_PWR_LVL_N0, ESP_PWR_LVL_P9);
  forgetPairings();

  Serial.println();
  Serial.println(String("FotoFinishSensorLink ") + FW_VERSION + " запущен. Цель: " +
                 (targetMac.length() ? targetMac : (targetName.length() ? "имя " + targetName : String("не задана — жду плату Wi-Fi"))));
  out('M', String("плата связи с датчиком запущена, прошивка ") + FW_VERSION);
  out('R', resetReasonText());
  Serial.println(String("Причина перезагрузки: ") + resetReasonText());
  // Цикл не отзывается 60 с — перезапуск. Одно подключение занимает до 30 с, поиск — до 20 с,
  // между ними плата отмечается (beat).
  esp_task_wdt_init(60, true);
  enableLoopWDT();
  beat();
  connectNow = true;
}

void loop() {
  // 1. От платы Wi-Fi
  int budget = 600;
  while (Serial2.available() && budget-- > 0) {
    char ch = (char)Serial2.read();
    if (ch == '\n') { uartLine(uartIn); uartIn = ""; }
    else if (ch != '\r') { uartIn += ch; if (uartIn.length() > 480) uartIn = ""; }
  }
  // 2. Из монитора порта
  while (Serial.available()) {
    char ch = (char)Serial.read();
    if (ch == '\n' || ch == '\r') { usbLine(usbIn); usbIn = ""; }
    else { usbIn += ch; if (usbIn.length() > 200) usbIn = ""; }
  }
  // 3. От датчика — только целыми строками
  budget = 256;
  while (SerialBT.available() && budget-- > 0) {
    char ch = (char)SerialBT.read();
    if (ch == '\r' || ch == '\n') {
      if (sensorLine.length()) sensorLineDone();
    } else {
      if (ch == '\t') ch = ' ';            // табуляция — это пробел, а не мусор
      if ((unsigned char)ch >= 0x20) sensorLine += ch;
      if (sensorLine.length() >= 400) sensorLineDone();
    }
    sensorLineAt = millis();
  }
  if (sensorLine.length() && millis() - sensorLineAt > 600) sensorLineDone();   // датчик не прислал перевод строки

  // 4. Состояние связи
  bool l = linked();
  if (state == 2 && !l) {
    note("Датчик: связь потеряна через " + String((millis() - linkedAt) / 1000.0, 1) + " с");
    setState(0);
    if (want) connectNow = true;             // обрыв — сразу пробуем снова, по адресу, без поиска
  } else if (state != 2 && l) {
    linkedAt = millis();
    setState(2);
  }
  if (!want && l) SerialBT.disconnect();
  // Без цели (плата Wi-Fi ещё не сказала, к какому датчику) ждать некого — это не «глухой» Bluetooth.
  // Раньше после 10 минут такого ожидания плата перезапускалась сразу, как только цель приходила.
  if (l || !want || (targetMac.length() == 0 && targetName.length() == 0)) lastLinkedAt = millis();

  // 5. Поиск и подключение (блокируют цикл на несколько секунд — плата Wi-Fi об этом знает)
  if (scanRequested) {
    scanRequested = false;
    runScan();
  }
  bool hasTarget = targetMac.length() || targetName.length();
  unsigned long retryMs = failsInRow < 5 ? 3000 : 8000;
  if (want && hasTarget && !linked() && (long)(settleUntil - millis()) <= 0 &&
      (connectNow || millis() - lastAttempt > retryMs)) {
    connectNow = false;
    tryConnect();
  }
  connectNow = false;
  // Долго нет связи: Bluetooth платы мог «оглохнуть» (поиск идёт, но никого не находит). Перезапуск — 2 с.
  if (linked()) lastLinkedAt = millis();
  if (want && hasTarget && !scanRequested && millis() - lastLinkedAt > DEAF_MS) {
    note("Датчик не на связи 10 минут — перезапускаю Bluetooth этой платы");
    delay(200);
    ESP.restart();
  }

  // 6. Пульс для платы Wi-Fi
  if (millis() - lastBeat > 1000) beat();
  delay(2);
}
