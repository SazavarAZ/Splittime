/*
  FotoFinishBridge — мост «iPhone ⇄ датчик фото-финиша (HC-06, Bluetooth Classic)».

  ESP32 подключается к модулю HC-06 датчика как обычный телефон (PIN 1234).
  С телефоном мост связан двумя способами сразу (каждый можно выключить ниже, LINK_WIFI / LINK_BLE):
    • Wi-Fi (по умолчанию, максимальная дальность): мост раздаёт сеть «SplitTimeSBL»
      или подключается к вашему роутеру / уличной точке доступа; приложение подключается
      к нему по TCP, порт 8888 (адрес 192.168.4.1 или имя fotofinish.local);
    • Bluetooth LE: мост виден как BLE-устройство «FotoFinish-Bridge» (Nordic UART).
  Все байты пересылаются в обе стороны без изменений.

  Плата:   ESP32 Dev Module (ESP32-WROOM-32, «ESP32 DevKit V1»).
           НЕ подходят ESP32-S2 / S3 / C3 / C6 — у них нет Bluetooth Classic.
  Arduino: пакет плат «esp32» от Espressif, версия 2.0.17 (в 3.x не работает подключение к HC-06 по PIN).
           Tools → Partition Scheme → «Huge APP (3MB No OTA/1MB SPIFFS)».

  Служебные команды моста (начинаются с '@', на датчик не пересылаются):
    @scan              — найти Bluetooth-устройства рядом (≈10 с)
    @connect <MAC>     — подключаться к датчику с этим адресом (запоминается)
    @connect <имя>     — подключаться по имени, например @connect HC-06
    @disconnect        — отключиться от датчика
    @status            — текущее состояние
    @linkreset         — перезапустить плату датчика (вариант на двух платах)
    @forget            — забыть датчик (вернуться к подключению по имени HC-06)
    @auth <пароль>     — войти, если на мосту установлен пароль
    @setpass <пароль>  — сменить пароль моста (оператор, не короче 6; снять — только по USB). Заводской: skiliberty
    @setadmin <пароль> — только по USB: системный пароль владельца (не короче 8); «@setadmin» без пароля — снять.
                         Пока он задан, по сети @setpass, @factory и смена сети (@wifi sta|ap|appass|single)
                         проходят только так: @admin <системный пароль> <команда>. 5 неверных — 5 мин блок.
                         @factory системный пароль не стирает.
    @help              — список команд
    @ver               — версия прошивки («@ok ver 2.9 08.12.2026 две платы»)
    @diag              — сводка для разбора неполадок: версия, время работы, причина последней перезагрузки,
                         память, обрывы связи с датчиком, журнал (можно набрать в терминале приложения)
    @operator [force]  — стать оператором (при нескольких телефонах команды датчику шлёт только он)
    @factory force     — сбросить настройки моста (пароли, сеть, датчик); журнал результатов остаётся
    @ping              — проверка связи (ответ «@pong»)
    @wifi              — режим Wi-Fi и адрес моста
    @wifi sta <сеть>;<пароль> — подключаться к роутеру / точке доступа (мост перезагрузится)
    @wifi ap           — снова раздавать свою сеть (мост перезагрузится)
    @wifi appass <пароль> — пароль своей сети, не короче 8 символов (мост перезагрузится)
    @wifi single on|off — одно устройство в сети моста (только для моста на одной плате)
    @pult              — состояние выносного пульта («@pult online 3950mV» / offline / none)
    @pult <команда>    — передать пульту: I <номер> <сек> (интервал номера), D <сек> (по умолчанию),
                         Q <номер> (в очередь), X <номер> (убрать), R (прислать очередь)
                         События пульта приходят строками «@pult Q|X|S|F|N …», «@pult cmd #T» и т. п.

  Журнал результатов (во флеш-памяти платы, переживает выключение питания):
    каждая строка от датчика записывается с номером, временем и номером спортсмена,
    даже когда телефон не подключён. Ответы на служебные команды (#e, #v, дата…) не пишутся.
    @time <мс>         — время телефона (Unix, миллисекунды); приложение передаёт его само
    @log <номер>       — выгрузить записи после этого номера: строки «@rec …», затем «@log done N последний»
    @loginfo           — «@loginfo последний_номер занято_байт всего_байт адрес_платы»
    @logclear          — очистить журнал
    После записи строки, пришедшей при подключённом телефоне, мост сообщает «@logged <номер> <строка>».

  Подключение к датчику и поиск выполняются в отдельной задаче FreeRTOS,
  поэтому мост отвечает на команды iPhone, даже пока ищет датчик.
  Найдя датчик по имени, мост запоминает его адрес и дальше подключается сразу по нему
  (поиск в эфире идёт, только если по адресу не удалось 3 раза подряд).

  Монитор порта (115200 бод): те же команды «@…» работают и по USB-кабелю без пароля,
  например @status, @scan, @wifi; команды «#…» уходят на датчик.
*/

// ---------- Как связываться с телефоном ----------
// Wi-Fi (максимальная дальность, до восьми телефонов, выносной пульт) и Bluetooth LE (один телефон)
// работают одновременно. Выключить способ — поставить 0.
#define LINK_WIFI 1
// Мост на двух платах (20.11.2026). На одной плате ESP32 Wi-Fi с телефоном и Bluetooth с датчиком
// делят одну антенну, и под нагрузкой связь с датчиком рвалась. Здесь ЭТА плата держит только Wi-Fi,
// журнал и пульт, а датчик — вторая плата (скетч FotoFinishSensorLink), с ней три провода:
//   GPIO17 этой платы → GPIO16 второй,  GPIO16 этой ← GPIO17 второй,  GND — GND.
// 0 — прежний режим «всё на одной плате».
#define SENSOR_UART 1
static const int UART_RX_PIN = 16, UART_TX_PIN = 17;
#define LINK_BLE  0  // 1 ломает SoftAP на ESP32 вместе с Classic BT к датчику
#if !LINK_WIFI && !LINK_BLE
#error "Включите хотя бы один способ связи с телефоном: LINK_WIFI или LINK_BLE"
#endif

#include <esp_arduino_version.h>
#include <esp_system.h>
#include <esp_task_wdt.h>
#include <esp_bt.h>
#include <BluetoothSerial.h>
#include <esp_gap_bt_api.h>
#include <Preferences.h>
#include <LittleFS.h>
#if LINK_WIFI
#include <WiFi.h>
#include <ESPmDNS.h>
#include <esp_wifi.h>
#include <esp_coexist.h>
#include <esp_netif_sta_list.h>
#include <lwip/sockets.h>
#endif
#if LINK_BLE
#include <BLEDevice.h>
#include <BLEServer.h>
#include <BLEUtils.h>
#include <BLE2902.h>
#endif

#if !defined(CONFIG_BT_ENABLED) || !defined(CONFIG_BLUEDROID_ENABLED)
#error "Bluetooth не включён. Выберите плату ESP32 Dev Module."
#endif
#if !defined(CONFIG_BT_SPP_ENABLED)
#error "Нет Bluetooth Classic (SPP). Нужен оригинальный ESP32 (WROOM-32 / DevKit), а не S2/S3/C3/C6."
#endif

// ---------- Версия прошивки ----------
// Видна в мониторе порта при включении и по командам @ver и @diag (их можно набрать в терминале приложения).
// 2.1 — проверка 21.11.2026: мост не ждёт «зависший» телефон, повторное подключение того же телефона
// не отнимает у него роль оператора, поиск датчика не откладывается бесконечно, служебные пробы — только по USB.
// 2.2 — 21.11.2026: адрес телефона запоминается при подключении. Раньше мост читал его у уже оборванного
// соединения и не узнавал вернувшегося оператора — тот минуту числился «наблюдателем» (при нескольких
// телефонах команды датчику от него не принимались, пока не нажмут «Стать оператором»).
// 2.3 — 21.11.2026: датчик, которого нет больше трёх минут, ищем раз в две минуты (было — раз в 40 с):
// на время каждого поиска сеть Wi-Fi моста «глохла», и телефон не всегда её видел.
// 2.4 — 24.11.2026: мост работает только со своим пультом (запоминается при первом знакомстве; сменить —
// @pult pair, забыть — @pult forget): чужой пульт рядом больше не перехватывает мост. @setpass больше не
// отключает все телефоны: задавший пароль остаётся на связи, остальным даётся 15 с на ввод нового.
// 2.5 — 24.11.2026 (две платы): до восьми телефонов сразу (было три); журнал выгружается нескольким телефонам
// одновременно; сторожевой таймер — зависшая плата перезапускается сама; @linkreset перезапускает плату датчика;
// светодиоды на корпусе (МОСТ, ДАТЧИК, ОШИБКА).
// 2.6 — 28.11.2026: при двух и более телефонах команды для всех (@disconnect, @connect, @forget, @scan,
// @logclear, @linkreset) — только от оператора, «force» от наблюдателя больше не проходит; строки датчика
// «Num … St: … Fin: …» пишутся в журнал всегда.
// 2.7 — 05.12.2026: оператор отключился и за минуту не вернулся — роль оператора переходит к первому телефону
// на связи (operatorHoldTick); раньше роль оставалась пустой до перезапуска моста.
// 2.8 — 08.12.2026: перед каждой строкой датчика — «@ts <мс>» (время прихода на мост): приложение учитывает,
// на сколько строка опоздала по пути к телефону. Стресс-симуляция приложения: в последовательном старте при
// стартах через 3–6 с и рывках Wi-Fi финиш чужому номеру — с 20 % до 0,6 % (без пометки «проверить» — 0,2 %,
// вместе с пометкой опоздавшей строки в приложении от 08.12.2026).
// 2.9 — 08.12.2026: системный пароль владельца (@setadmin, только по USB). Пока он задан, сменить пароль моста,
// сбросить мост и сменить его сеть по Wi-Fi или Bluetooth можно только с ним (@admin <пароль> <команда>):
// раньше любой оператор, знающий пароль моста, мог сбросить мост к заводскому паролю skiliberty.
static const char* FW_VERSION = "2.9";
static const char* FW_DATE    = "08.12.2026";

// ---------- Настройки ----------
static const char* BRIDGE_NAME         = "FotoFinish-Bridge"; // имя, которое увидит iPhone
static const char* SENSOR_PIN          = "1234";              // PIN модуля HC-06
static const char* DEFAULT_SENSOR_NAME = "HC-06";             // имя модуля по умолчанию
static const int   LED_PIN             = 2;                   // встроенный светодиод DevKit
static const unsigned long RETRY_MS    = 9000;                // пауза между попытками подключения
// Пока датчик не найден, каждый поиск на ~4 с занимает радио, и сеть Wi-Fi моста в это время «глохнет»:
// телефон не видит её в списке, а подключённый может потерять. Поэтому часто (раз в полминуты) ищем только
// первые три минуты после включения моста, потери датчика или команды из приложения; дальше, если рядом
// есть телефоны, — раз в две минуты. Кнопка «Переподключить датчик» в приложении ищет сразу.
static const unsigned long SEARCH_EAGER_MS = 180000;
static const unsigned long SEARCH_CALM_MS  = 120000;
static const unsigned long AUTH_TIMEOUT_MS = 15000;           // время на ввод пароля после подключения

// Wi-Fi (если LINK_WIFI 1)
static const char* WIFI_AP_SSID  = "SplitTimeSBL";           // имя сети, которую раздаёт мост
static const char* WIFI_AP_PASS  = "skiliberty";             // пароль сети (не короче 8 символов)
static const char* BRIDGE_PASS_DEFAULT = "skiliberty";        // пароль моста (@auth) из коробки и после @factory
static const int   BRIDGE_PASS_MIN = 6;                       // @setpass короче — отказ
static const int   WIFI_CHANNEL  = 6;                        // канал 1, 6 или 11 — выберите самый свободный
static const char* WIFI_STA_SSID = "";                       // сеть роутера; пусто — мост раздаёт свою сеть
static const char* WIFI_STA_PASS = "";
static const uint16_t TCP_PORT   = 8888;
static const unsigned long PHONE_SILENCE_MS = 45000;         // телефон молчит дольше — считаем, что связь пропала
                                                             // (с запасом: пока мост ищет датчик, эфир занят по несколько секунд)

// Nordic UART Service
#define SERVICE_UUID "6E400001-B5A3-F393-E0A9-E50E24DCCA9E"
#define RX_UUID      "6E400002-B5A3-F393-E0A9-E50E24DCCA9E" // iPhone → мост
#define TX_UUID      "6E400003-B5A3-F393-E0A9-E50E24DCCA9E" // мост → iPhone

// Светодиоды на крышке корпуса: вывод → 330 Ом → светодиод → GND. Не стоят — ничего не меняется.
static const int PIN_LED_OK = 25, PIN_LED_SENSOR = 26, PIN_LED_ERR = 27;   // зелёный, зелёный, красный
static const int BAT_WARN_MV = 3500;                                       // ниже — «пора заряжать»
// Заряд аккумулятора моста (@bat): GPIO делителя от аккумулятора, -1 — делителя нет («@bat none»).
static const int   BAT_PIN     = 34;     // только вход АЦП1: 32–39; без делителя мост ответит «@bat none»
static const float BAT_DIVIDER = 2.0f;   // делитель 100к/100к
static const int   CHG_PIN     = 35;     // вывод CHG платы зарядки (низкий — идёт заряд), -1 — нет

BluetoothSerial SerialBT;
Preferences prefs;
unsigned long loopLast = 0, loopMaxGap = 0, loopMaxAt = 0;

// Телефоны по Wi-Fi: на двух платах — до восьми сразу, на одной — до трёх (там Wi-Fi делит антенну с датчиком).
// Восемь — предел адресов, которые раздаёт мост (DHCP в ядре 2.0.17: 8 устройств). Любое другое устройство
// в сети моста (телефон родителя, планшет) занимает одно из этих мест. Датчик Classic SPP — РОВНО ОДИН (HC-06 не умеет два).
// Результаты датчика получают все с паролем; ответ на @-команду — только запросившему.
// Опасные команды (@disconnect/@connect/@forget/@logclear/@wifi…) при 2+ телефонах — только с « force».
#if LINK_WIFI
static const int WIFI_PHONES = SENSOR_UART ? 8 : 3;
static const int AP_STATIONS = SENSOR_UART ? WIFI_PHONES : 4;   // сколько устройств пускаем в сеть моста
#else
static const int WIFI_PHONES = 0;
#endif
#if LINK_BLE
static const int BLE_SLOT = WIFI_PHONES;
static const int MAX_PHONES = WIFI_PHONES + 1;
#else
static const int BLE_SLOT = -1;
static const int MAX_PHONES = WIFI_PHONES;
#endif
struct Phone {
  volatile bool on = false;
  volatile bool authed = false;        // ввёл пароль (или пароль не задан)
  String line;                         // команда, которая ещё собирается
  unsigned long lastRx = 0, connectedAt = 0;
  volatile bool greet = false;         // поприветствовать (состояние, «нужен пароль»)
#if LINK_WIFI
  WiFiClient client;
  // Адрес телефона запоминаем при подключении: у оборванного соединения его уже не узнать (remoteIP()
  // возвращает случайное число), а по адресу мост узнаёт вернувшегося оператора и хозяина сети.
  uint32_t ip = 0;
  // Телефон не успевает принимать (вышел из зоны, связь плохая): строки для него ждут здесь, а не
  // останавливают главный цикл — иначе, пока мост ждёт телефон, он не читает датчик и не слышит пульт.
  String txq;
  unsigned long txqSince = 0;          // с какого момента очередь не уходит
  volatile bool stalled = false;       // так и не принял — отключить (делает wifiLoop), подключится заново
#endif
};
Phone phones[MAX_PHONES];
int curPhone = -1;                     // чью команду сейчас выполняем (-1 — USB)

void sendLine(const String& s);
void sendTo(int i, const String& s);
void reply(const String& s);
void sppWrite(const String& s);
void refreshOperator();
void broadcastPhones();
bool isOperator(int phone);
bool operatorOnly(const char* what);
// Неверные пароли — общий счётчик на весь мост (аудит: на слот было 3 × 5 попыток каждые 30 с).
int authFails = 0;
int authLockLevel = 0;
unsigned long authLockUntil = 0;
// Системный пароль владельца (2.9): задаётся только по USB, хранится в памяти платы, @factory его не стирает.
String adminPass;
bool adminSet = false;
bool adminCommand = false;        // сейчас выполняется команда, пришедшая с верным системным паролем
int adminFails = 0;
unsigned long adminLockUntil = 0;
static const int ADMIN_PASS_MIN = 8;
bool ownerOnly(const char* what);

#if LINK_WIFI
WiFiServer tcpServer(TCP_PORT, AP_STATIONS);   // очередь входа: все телефоны возвращаются разом
bool wifiStation = false;          // подключены к роутеру (иначе раздаём свою сеть)
String staSsid, staPass, apPass;
#endif
#if LINK_BLE
BLEServer* bleServer = nullptr;
BLECharacteristic* txChar = nullptr;
#endif

volatile bool bleNeedsAdvertise = false;
volatile bool passwordSet = false;
volatile bool inboxOverflow = false;
String password;

struct Packet {
  uint16_t len;
  uint8_t data[240];
};
QueueHandle_t inbox;
SemaphoreHandle_t txMutex;       // отправка уведомлений на iPhone из двух задач
SemaphoreHandle_t targetMutex;   // targetMac / targetName
SemaphoreHandle_t sppMutex;      // запись в SerialBT (телефон / пульт / USB) — без гонок при 2–3 клиентах
static const int SENSOR_OWNER_NONE = -99;
static const int SENSOR_OWNER_PULT = -2;
static const int SENSOR_OWNER_USB = -3;
int lastSensorPhone = SENSOR_OWNER_NONE;  // ≥0 телефон, -2 пульт, -3 USB, -99 никто
unsigned long lastSensorCmdAt = 0;
static const unsigned long SENSOR_CMD_LOCK_MS = 1500;  // второй источник (#) в окне — отказ, не обе команды
// Оператор отключился (пауза Wi-Fi на подключение датчика, телефон в кармане): минуту держим роль
// за его адресом — другой телефон, переподключившись первым, её не перехватит.
uint32_t operatorLostIp = 0;
unsigned long operatorLostAt = 0;
static const unsigned long OPERATOR_HOLD_MS = 60000;
int operatorPhone = -1;          // индекс «оператора»: только он шлёт #-команды при 2+ телефонах
int opRequestFrom = -1;          // кто просит роль оператора (ждём ответа нынешнего оператора)
// Адрес текущей тренировки на телефоне оператора (сессия тренера с ключом) — его получает каждый
// новый телефон после пароля, чтобы сразу «Смотреть текущую тренировку».
String shareUrl;
unsigned long opRequestAt = 0;
                                 // при отключении оператора роль минуту ждёт его, потом — см. operatorHoldTick

// Канал команд датчику сейчас занят другим источником? owner: индекс телефона / -2 пульт / -3 USB.
bool sensorChannelBusy(int owner, String* errOut) {
  if (lastSensorPhone != SENSOR_OWNER_NONE && lastSensorPhone != owner &&
      millis() - lastSensorCmdAt < SENSOR_CMD_LOCK_MS) {
    if (errOut) {
      if (lastSensorPhone == SENSOR_OWNER_PULT) *errOut = "@err датчик занят пультом — подождите";
      else if (lastSensorPhone == SENSOR_OWNER_USB) *errOut = "@err датчик занят (USB) — подождите";
      else *errOut = "@err датчик занят другим телефоном — подождите";
    }
    return true;
  }
  return false;
}

// Занять канал команд датчику (команды забега: номер, старт, сброс, режим).
// Разовые запросы (заряд #e, версия, настройки ?z, дата и время) канал НЕ занимают — см. handlePhoneLine:
// иначе опрос заряда из приложения на 1,5 с закрывал датчик от пульта, и «СТАРТ» с пульта получал отказ.
bool takeSensorChannel(int owner, String* errOut) {
  if (sensorChannelBusy(owner, errOut)) return false;
  lastSensorPhone = owner;
  lastSensorCmdAt = millis();
  return true;
}

bool anyPhone() { for (auto& p : phones) if (p.on) return true; return false; }
bool anyAuthed() { for (auto& p : phones) if (p.on && p.authed) return true; return false; }
int phoneCount() { int n = 0; for (auto& p : phones) if (p.on) n++; return n; }
int authedCount() { int n = 0; for (auto& p : phones) if (p.on && p.authed) n++; return n; }

// Ответ только запросившему телефону (или в USB, если curPhone < 0).
void reply(const String& s) {
  if (curPhone >= 0) sendTo(curPhone, s);
  else sendLine(s);
}

// Опасная команда при нескольких телефонах: нужен суффикс « force» — и только от оператора.
// Раньше «force» принимался от любого телефона с паролем: наблюдатель (старая версия приложения, терминал)
// мог отключить датчик или очистить журнал посреди чужой гонки (проверка прошивки 28.11.2026).
// Возвращает аргумент без « force»; при отказе пишет @err и false.
bool allowSharedChange(String& arg) {
  if (curPhone >= 0 && authedCount() > 1 && !isOperator(curPhone)) {
    reply("@err на мосту " + String(authedCount()) +
          " телефонов — эта команда только у оператора (@operator force)");
    return false;
  }
  arg.trim();
  String low = arg;
  low.toLowerCase();
  bool force = false;
  if (low.endsWith(" force")) {
    force = true;
    arg = arg.substring(0, (int)arg.length() - 6);
    arg.trim();
  } else if (low == "force") {
    force = true;
    arg = "";
  }
  if (!force && authedCount() > 1) {
    reply("@err на мосту " + String(authedCount()) +
          " телефонов — добавьте « force» (иначе оборвёте чужую гонку): " +
          "например @disconnect force");
    return false;
  }
  return true;
}

// Запись команды/строки на датчик (один SPP на всех).
void sppWrite(const String& s) {
#if SENSOR_UART
  // Второй плате — одной строкой с пометкой «S»; перевод строки для датчика она добавит сама.
  String t = s;
  while (t.endsWith("\r") || t.endsWith("\n")) t.remove(t.length() - 1);
  if (sppMutex) xSemaphoreTake(sppMutex, portMAX_DELAY);
  Serial2.print("S" + t + "\n");
  if (sppMutex) xSemaphoreGive(sppMutex);
#else
  if (!sppMutex) { SerialBT.print(s); return; }
  xSemaphoreTake(sppMutex, portMAX_DELAY);
  SerialBT.print(s);
  xSemaphoreGive(sppMutex);
#endif
}

#if SENSOR_UART
// Служебная команда второй плате (пометка «C»).
void uartCmd(const String& text) {
  if (sppMutex) xSemaphoreTake(sppMutex, portMAX_DELAY);
  Serial2.print("C" + text + "\n");
  if (sppMutex) xSemaphoreGive(sppMutex);
}
#endif

String targetMac;          // если задан — подключаемся по адресу
String targetName;         // иначе — по имени
String learnedMac;         // адрес, найденный по имени (чтобы не искать датчик в эфире каждый раз)
int learnedFails = 0;      // неудачных попыток по запомненному адресу подряд (только задача связи)
volatile bool paused = false;              // после @disconnect не переподключаемся
volatile bool scanRequested = false;
volatile bool disconnectRequested = false;
volatile bool connectNow = false;
volatile bool linkBusy = false;            // задача связи сейчас подключается или ищет
// Поиск датчика по Bluetooth и сеть Wi-Fi делят один радиомодуль. Пока идёт поиск, новый телефон
// или iPad не успевает подключиться к сети моста (крутится индикатор). Когда к сети кто-то
// подключается, мост на время откладывает поиск датчика (уже подключённый датчик не трогаем).
volatile unsigned long radioQuietUntil = 0;
volatile unsigned long lastProbeQuiet = 0;
volatile int apStations = 0;          // сколько устройств подключено к сети моста (по событиям Wi-Fi)
// Bluetooth Classic к датчику включаем только когда он нужен (телефон в сети моста, @connect, @scan):
// с включённым Classic BT точка доступа ESP32 почти не шлёт маяки — iPhone, iPad и Mac не видят сеть.
volatile bool btReady = false;
volatile bool btWanted = false;       // задача связи попросила включить Bluetooth — включает loop()
#if SENSOR_UART
// Состояние связи с датчиком сообщает вторая плата: 0 — ищет, 1 — подключается/ищет в эфире, 2 — на связи.
volatile int uartState = 0;
int sensorBoots = 0;                       // сколько раз вторая плата перезапускалась, пока работает эта
String sensorReset;                        // и почему в последний раз
volatile unsigned long uartSeenAt = 0;     // когда вторая плата последний раз что-то прислала
bool uartAlive() {
  // Пока вторая плата подключается или ищет, она молчит до 10–12 с — ждём дольше.
  unsigned long lim = uartState == 1 ? 25000 : 5000;
  return uartSeenAt != 0 && millis() - uartSeenAt < lim;
}
bool btLinked() { return uartState == 2 && uartAlive(); }
void uartCmd(const String& text);
#else
bool btLinked() { return btReady && SerialBT.connected(); }
#endif

// Стереть сохранённые сопряжения: старый ключ (например, от другой прошивки) датчик HC-06 не принимает,
// и подключение молча не проходит («не ответил»). HC-06 сопрягается заново по PIN сам.
void btForgetPairings() {
  int n = esp_bt_gap_get_bond_device_num();
  if (n <= 0) { Serial.println("Bluetooth: сохранённых сопряжений нет"); return; }
  esp_bd_addr_t list[16];
  if (n > 16) n = 16;
  if (esp_bt_gap_get_bond_device_list(&n, list) != ESP_OK) return;
  for (int i = 0; i < n; i++) esp_bt_gap_remove_bond_device(list[i]);
  Serial.println("Bluetooth: стёрто сопряжений: " + String(n));
}
// Только из loop() (ядро 1, как раньше в setup): из задачи связи на ядре 0 мост падал.
void btBegin() {
  if (btReady) return;
#if SENSOR_UART
  return;   // Bluetooth на этой плате не используется
#endif
#if !LINK_BLE
  // BLE мосту не нужен: отдаём его память (десятки КБ) системе и включаем только Classic Bluetooth.
  // Без этого свободной памяти ~35 КБ, и второму телефону/планшету не хватает её на вход в сеть.
  if (esp_bt_controller_get_status() == ESP_BT_CONTROLLER_STATUS_IDLE) {
    esp_bt_controller_mem_release(ESP_BT_MODE_BLE);
    esp_bt_controller_config_t cfg = BT_CONTROLLER_INIT_CONFIG_DEFAULT();
    cfg.mode = ESP_BT_MODE_CLASSIC_BT;
    if (esp_bt_controller_init(&cfg) == ESP_OK) esp_bt_controller_enable(ESP_BT_MODE_CLASSIC_BT);
  }
#endif
#if ESP_ARDUINO_VERSION_MAJOR >= 3
  SerialBT.disableSSP();
  SerialBT.setPin(SENSOR_PIN, strlen(SENSOR_PIN));
  SerialBT.begin(BRIDGE_NAME, true);
#else
  SerialBT.begin(BRIDGE_NAME, true);
  SerialBT.setPin(SENSOR_PIN);
#endif
  esp_bredr_tx_power_set(ESP_PWR_LVL_N0, ESP_PWR_LVL_P9);   // максимальная мощность к датчику
  btForgetPairings();
  btReady = true;
  Serial.println("Bluetooth к датчику: включён");
}
static const unsigned long QUIET_JOIN_MS  = 15000;   // устройство ищет сеть моста
static const unsigned long QUIET_DHCP_MS  = 8000;    // подключилось — даём получить адрес и открыть приложение
static const unsigned long PROBE_EVERY_MS = 20000;   // не чаще: соседние телефоны ищут сети постоянно
void radioQuiet(unsigned long ms) {
  unsigned long until = millis() + ms;
  if ((long)(until - radioQuietUntil) > 0) radioQuietUntil = until;
}
bool radioIsQuiet() { return (long)(radioQuietUntil - millis()) > 0; }
unsigned long lastBlink = 0;

// ---------- Журнал результатов ----------
static const char* LOG_FILE = "/log.txt";
static const char* LOG_OLD  = "/log.old";
// При переполнении файл становится «старым», самый старый удаляется. Два файла по 256 КБ оставляют
// LittleFS запас свободных блоков в разделе ~900 КБ (≈5000 записей в каждом файле).
static const size_t LOG_MAX_BYTES = 256 * 1024;
bool logReady = false;
uint32_t logSeq = 0;              // номер последней записи (растёт всегда, даже после очистки)
uint32_t bootId = 0;              // номер включения платы
bool timeSet = false;
int64_t epochBaseMs = 0;          // Unix-время в мс = epochBaseMs + millis()
int lastAthlete = -1;             // номер из последней команды #n
unsigned long serviceCmdAt = 0;   // когда ушла служебная команда (#e, #v, дата…)
String sensorLine;                // строка датчика, которая ещё собирается (телефону уходит только целиком)
unsigned long sensorLineAt = 0;

// Выгрузка журнала (@log) идёт порциями из loop(), чтобы не задерживать датчик и пульт.
struct LogJob { bool active = false; int phone = -1; uint32_t from = 0; int file = 0; size_t pos = 0; uint32_t sent = 0; uint32_t lastSent = 0; unsigned long waitSince = 0; };
LogJob logJobs[MAX_PHONES + 1];   // у каждого телефона своя выгрузка (номер телефона + 1; 0 — USB)
bool logWasFormatted = false;     // память журнала при включении не читалась и была размечена заново
unsigned long logFailAt = 0;      // когда последний раз предупреждали, что запись в журнал не удалась
bool bootTroubleTold = false;     // телефону уже сказано, что мост перезагружался из-за сбоя

// ---------- Отправка на телефон ----------
#if LINK_WIFI
// Сколько копим для телефона, который не успевает принимать, и как долго ждём, пока очередь сдвинется.
static const size_t TXQ_MAX_BYTES = 4096;
static const unsigned long TXQ_MAX_MS = 12000;

// Телефон готов принять данные прямо сейчас? Сетевой стек отвечает «да», только когда в соединении
// свободно не меньше ~2,8 КБ и большая часть отправленного уже подтверждена телефоном, — строка моста
// туда входит целиком, и запись не останавливает главный цикл. Вызывать под txMutex.
bool tcpWritable(int i) {
  int fd = phones[i].client.fd();
  if (fd < 0) return false;
  fd_set ws;
  FD_ZERO(&ws);
  FD_SET(fd, &ws);
  struct timeval tv;
  tv.tv_sec = 0;
  tv.tv_usec = 0;
  return select(fd + 1, NULL, &ws, NULL, &tv) > 0 && FD_ISSET(fd, &ws);
}

// Дослать телефону отложенные строки (целыми строками, не больше ~2 КБ за раз). Вызывать под txMutex.
void txFlush(int i) {
  Phone& p = phones[i];
  if (p.txq.length() == 0 || p.stalled) return;
  if (!p.client.connected()) { p.txq = ""; return; }
  if (!tcpWritable(i)) {
    if (millis() - p.txqSince > TXQ_MAX_MS) p.stalled = true;
    return;
  }
  int n = p.txq.length();
  if (n > 2048) {
    int cut = p.txq.lastIndexOf('\n', 2047);
    n = cut >= 0 ? cut + 1 : 2048;
  }
  size_t w = p.client.write((const uint8_t*)p.txq.c_str(), (size_t)n);
  if (w == 0) return;                      // соединение оборвалось — его закроет wifiLoop
  if (w >= p.txq.length()) p.txq = "";
  else p.txq.remove(0, w);
  p.txqSince = millis();
}
#endif

// Вызывать только под txMutex.
void notifyRaw(int i, const uint8_t* data, size_t len) {
  if (i < 0 || i >= MAX_PHONES || !phones[i].on) return;
#if LINK_WIFI
  if (i < WIFI_PHONES) {
    Phone& p = phones[i];
    if (p.stalled || !p.client.connected()) return;
    // Обычный случай: телефон успевает — строка уходит сразу.
    if (p.txq.length() == 0 && tcpWritable(i)) { p.client.write(data, len); return; }
    // Телефон ещё не подтвердил прежние строки. Раньше мост ждал его здесь до 10 с на каждую строку и всё это
    // время не читал датчик. Теперь строка встаёт в очередь (уйдёт из wifiLoop), а цикл идёт дальше.
    if (p.txq.length() == 0) p.txqSince = millis();
    if (p.txq.length() + len > TXQ_MAX_BYTES) { p.stalled = true; return; }
    // Памяти нет — телефон переподключится и догрузит пропущенное из журнала, строка молча не пропадёт.
    if (!p.txq.reserve(p.txq.length() + len)) { p.stalled = true; return; }
    for (size_t k = 0; k < len; k++) p.txq += (char)data[k];
    return;
  }
#endif
#if LINK_BLE
  if (!txChar) return;
  const size_t chunk = 20; // безопасный размер для любого MTU
  for (size_t off = 0; off < len; off += chunk) {
    size_t n = len - off < chunk ? len - off : chunk;
    txChar->setValue((uint8_t*)(data + off), n);
    txChar->notify();
    delay(4);
  }
#endif
}

// Целая строка датчика → всем телефонам, которые ввели пароль.
void sendSensorLine(const String& line) {
  Serial.println(line);   // копия в монитор порта — проверять датчик можно и без телефона
  // 2.8: перед строкой — «@ts <мс>»: когда она пришла на мост, по его часам (мс с включения). Обе строки — одной
  // записью, поэтому идут вместе. Приложение по отметкам узнаёт, на сколько строка застряла по пути к телефону
  // (рывок Wi-Fi), и ищет старт спортсмена от момента прихода на мост, а не на телефон. Старое приложение покажет
  // «@ts» в журнале связи как служебную строку — на результаты это не влияет.
  String out = "@ts " + String((unsigned long)millis()) + "\r\n" + line + "\r\n";
  xSemaphoreTake(txMutex, portMAX_DELAY);
  for (int i = 0; i < MAX_PHONES; i++)
    if (phones[i].on && phones[i].authed) notifyRaw(i, (const uint8_t*)out.c_str(), out.length());
  xSemaphoreGive(txMutex);
}

// Служебная строка моста → телефонам с паролем и тому, чью команду выполняем.
void sendLine(const String& s) {
  Serial.println(s);
  String out = s + "\r\n";
  int cur = curPhone;
  xSemaphoreTake(txMutex, portMAX_DELAY);
  for (int i = 0; i < MAX_PHONES; i++)
    if (phones[i].on && (phones[i].authed || i == cur)) notifyRaw(i, (const uint8_t*)out.c_str(), out.length());
  xSemaphoreGive(txMutex);
}

// Строка только одному телефону (-1 — только в монитор порта).
void sendTo(int i, const String& s) {
  Serial.println(s);
  if (i < 0) return;
  String out = s + "\r\n";
  xSemaphoreTake(txMutex, portMAX_DELAY);
  notifyRaw(i, (const uint8_t*)out.c_str(), out.length());
  xSemaphoreGive(txMutex);
}

// ---------- Подключение телефона ----------
void onPhoneConnected(int i) {
  phones[i].authed = !passwordSet;
  phones[i].line = "";
  phones[i].lastRx = phones[i].connectedAt = millis();
  phones[i].greet = true;
  phones[i].on = true;
}

void pushPacket(const uint8_t* data, size_t n) {
  Packet p;
  p.len = n < sizeof(p.data) ? n : sizeof(p.data);
  memcpy(p.data, data, p.len);
  if (xQueueSend(inbox, &p, 0) != pdTRUE) inboxOverflow = true;
}

// Байты команды от телефона: собираем строки, по «\n» (или через 60 мс тишины) — выполняем.
void phoneBytes(int i, const uint8_t* data, size_t n) {
  for (size_t k = 0; k < n; k++) {
    char c = (char)data[k];
    phones[i].line += c;
    if (c == '\n' || phones[i].line.length() >= 230) {
      String cmd = phones[i].line;
      phones[i].line = "";
      handlePhoneLine(i, cmd);
    }
  }
  phones[i].lastRx = millis();
}

void phoneTail(int i) {
  // Команда без перевода строки (конец строки «CR» или «нет» в настройках приложения)
  if (phones[i].line.length() && millis() - phones[i].lastRx > 60) {
    String cmd = phones[i].line;
    phones[i].line = "";
    handlePhoneLine(i, cmd);
  }
}

// client меняется только под txMutex: задача связи (поиск датчиков) в это время может писать телефону.
// takeover — тот же телефон уже подключился заново (см. wifiLoop): роль оператора остаётся за его адресом,
// остальным телефонам об «ушедшем операторе» не сообщаем.
void dropPhoneEx(int i, bool takeover) {
  logJobs[i + 1].active = false;
#if LINK_BLE
  if (i == BLE_SLOT) {
    if (bleServer) bleServer->disconnect(bleServer->getConnId());
    phones[i].on = false;
    phones[i].authed = false;
    bool wasOp = (operatorPhone == i);
    if (wasOp) operatorPhone = -1;
    if (wasOp && authedCount() > 1) sendLine("@warn оператор отключился — возьмите @operator force");
    return;
  }
#endif
#if LINK_WIFI
  bool wasOp = (operatorPhone == i);
  if (wasOp) { operatorLostIp = phones[i].ip; operatorLostAt = millis(); }
  if (!takeover && phones[i].on)
    Serial.println("Wi-Fi: телефон " + IPAddress(phones[i].ip).toString() + " отключился" +
                   (wasOp ? " (оператор: минуту держу роль за его адресом)" : ""));
  xSemaphoreTake(txMutex, portMAX_DELAY);
  phones[i].on = false;
  phones[i].authed = false;
  phones[i].client.stop();
  phones[i].txq = "";
  xSemaphoreGive(txMutex);
  if (wasOp) operatorPhone = -1;
  if (takeover) return;
  if (wasOp && authedCount() > 0) sendLine("@warn оператор отключился — возьмите @operator force");
  broadcastPhones();
#endif
}

void dropPhone(int i) { dropPhoneEx(i, false); }

#if LINK_WIFI

// Принять телефоны, прочитать их команды, заметить пропавшую связь.
void wifiLoop() {
  WiFiClient incoming = tcpServer.available();
  if (incoming) {
    // Тот же телефон подключился заново, а прежнее соединение ещё числится живым (телефон выходил из зоны,
    // сеть моста пропадала на время подключения датчика). Раньше прежнее висело до 45 с: мост считал, что
    // телефонов два, новому доставалась роль «наблюдатель», и команды датчику от него не принимались.
    uint32_t newIp = (uint32_t)incoming.remoteIP();
    for (int i = 0; i < WIFI_PHONES && newIp != 0; i++) {
      if (!phones[i].on || phones[i].ip != newIp) continue;
      // В своей сети моста адрес у каждого устройства свой. Через роутер за одним адресом теоретически могут
      // стоять два телефона — там прежнее закрываем, только если оно уже молчит (приложение пишет раз в 5 с).
      if (wifiStation && millis() - phones[i].lastRx < 7000) continue;
      Serial.println("Wi-Fi: телефон " + incoming.remoteIP().toString() + " подключился заново — прежнее соединение закрыто");
      dropPhoneEx(i, true);
    }
    int slot = -1;
    for (int i = 0; i < WIFI_PHONES && slot < 0; i++) if (!phones[i].on) slot = i;
    if (slot < 0) {
      // Мест нет: вытесняем только неавторизованных (тихий дольше всех).
      // Авторизованных не трогаем — иначе mid-race пропадёт судья/оператор.
      unsigned long worst = 0;
      for (int i = 0; i < WIFI_PHONES; i++) {
        if (phones[i].authed) continue;
        unsigned long silent = millis() - phones[i].lastRx;
        if (slot < 0 || silent > worst) { worst = silent; slot = i; }
      }
      if (slot >= 0) dropPhone(slot);
    }
    if (slot < 0) {
      // Все места заняты телефонами с паролем — новому отказываем и говорим почему.
      incoming.print("@err к мосту уже подключено " + String(WIFI_PHONES) + " телефонов — мест нет\r\n");
      incoming.stop();
      Serial.println("Wi-Fi: отказ новому телефону — все места заняты");
    } else {
      xSemaphoreTake(txMutex, portMAX_DELAY);
      phones[slot].client = incoming;
      phones[slot].ip = newIp;
      phones[slot].txq = "";
      phones[slot].stalled = false;
      xSemaphoreGive(txMutex);
      phones[slot].client.setNoDelay(true);
      onPhoneConnected(slot);
    }
  }
  for (int i = 0; i < WIFI_PHONES; i++) {
    if (!phones[i].on) continue;
    // Сначала читаем пришедшее (в нём может быть @ping), потом решаем, пропала ли связь.
    uint8_t buf[64];
    int n;
    while (phones[i].on && (n = phones[i].client.available()) > 0) {
      n = phones[i].client.read(buf, n < (int)sizeof(buf) ? n : (int)sizeof(buf));
      if (n <= 0) break;
      phoneBytes(i, buf, n);
    }
    if (!phones[i].on) continue;
    if (phones[i].stalled) {
      Serial.println("Wi-Fi: телефон не принимает данные — отключаю; он подключится заново и догрузит пропущенное из журнала");
      dropPhone(i);
      continue;
    }
    if (!phones[i].client.connected() || millis() - phones[i].lastRx > PHONE_SILENCE_MS) {
      dropPhone(i);
      continue;
    }
    if (phones[i].txq.length()) {
      xSemaphoreTake(txMutex, portMAX_DELAY);
      txFlush(i);
      xSemaphoreGive(txMutex);
    }
    phoneTail(i);
  }
}

// События точки доступа моста: кто-то ищет сеть, подключился, получил адрес.
static String macStr(const uint8_t* m) {
  char b[18]; snprintf(b, sizeof(b), "%02X:%02X:%02X:%02X:%02X:%02X", m[0], m[1], m[2], m[3], m[4], m[5]);
  return String(b);
}

bool foreignStation(const uint8_t* mac);

void onWifiEvent(arduino_event_id_t e, arduino_event_info_t info) {
  switch (e) {
    case ARDUINO_EVENT_WIFI_AP_PROBEREQRECVED:
      if (millis() - lastProbeQuiet > PROBE_EVERY_MS) {
        lastProbeQuiet = millis();
        radioQuiet(QUIET_JOIN_MS);
      }
      break;
    case ARDUINO_EVENT_WIFI_AP_STACONNECTED:
      apStations++;
      // Чужое устройство, которое мост всё равно сейчас отключит (режим «одно устройство»), поиск датчика
      // не откладывает: планшет, который раз за разом стучится в знакомую сеть, иначе держал бы «тишину» без конца.
      if (!foreignStation(info.wifi_ap_staconnected.mac)) radioQuiet(QUIET_JOIN_MS);
      Serial.println("Wi-Fi: вошло устройство " + macStr(info.wifi_ap_staconnected.mac) + ", в сети " + String(apStations) + ", память " + String(ESP.getFreeHeap()));
      break;
    case ARDUINO_EVENT_WIFI_AP_STADISCONNECTED:
      if (apStations > 0) apStations--;
      Serial.println("Wi-Fi: вышло устройство " + macStr(info.wifi_ap_stadisconnected.mac) + ", в сети " + String(apStations));
      break;
    case ARDUINO_EVENT_WIFI_AP_STAIPASSIGNED:
      radioQuiet(QUIET_DHCP_MS);
      Serial.println("Wi-Fi: выдан адрес " + IPAddress(info.wifi_ap_staipassigned.ip.addr).toString());
      break;
    default:
      break;
  }
}

// ---------- Одно устройство в сети моста ----------
// Проверено 19.11: когда в сети моста два устройства, связь с датчиком рвётся через 20–35 с
// (одна антенна на Wi-Fi и Bluetooth). Поэтому в сети остаётся одно — то, на котором открыто
// приложение («хозяин», запоминается по адресу). Остальные (планшет, часы, компьютер, которые
// сами цепляются к знакомой сети) мост сразу отключает. Если хозяина нет дольше 90 с, войти
// может другое устройство; открыв приложение, оно становится хозяином.
// Выключить: @wifi single off (включить обратно: @wifi single on).
extern volatile bool wifiTestOff;
bool singleDevice = true;
uint8_t ownerMac[6]; volatile bool ownerKnown = false;
volatile unsigned long ownerSeenAt = 0;
static const unsigned long OWNER_HOLD_MS = 90000;

// Хозяин сети сейчас в ней или был недавно — остальные устройства мост в сеть не пускает.
bool ownerHoldNow() {
  if (!ownerKnown) return false;
  return ownerSeenAt == 0 ? millis() < OWNER_HOLD_MS : millis() - ownerSeenAt < OWNER_HOLD_MS;
}
// Устройство, которое мост сейчас всё равно отключит (вызывается из обработчика событий Wi-Fi).
bool foreignStation(const uint8_t* mac) {
  if (SENSOR_UART || !singleDevice || wifiStation) return false;
  return ownerHoldNow() && memcmp(mac, ownerMac, 6) != 0;
}

void singleDeviceTick() {
  if (SENSOR_UART) return;   // на двух платах Wi-Fi датчику не мешает — второй экран разрешён
  static unsigned long last = 0, lastLog = 0;
  if (!singleDevice || wifiStation || wifiTestOff || millis() - last < 500) return;
  last = millis();
  wifi_sta_list_t sl;
  esp_netif_sta_list_t nl;
  if (esp_wifi_ap_get_sta_list(&sl) != ESP_OK || sl.num == 0) return;
  bool ownerHere = false;
  for (int j = 0; j < sl.num; j++) if (ownerKnown && memcmp(sl.sta[j].mac, ownerMac, 6) == 0) ownerHere = true;
  if (ownerHere) ownerSeenAt = millis();
  // Хозяин — устройство, с адреса которого подключено приложение. Меняем, только когда прежнего в сети нет.
  if (!ownerHere && esp_netif_get_sta_list(&sl, &nl) == ESP_OK) {
    for (int i = 0; i < WIFI_PHONES; i++) {
      if (!phones[i].on || !phones[i].authed) continue;
      uint32_t ip = phones[i].ip;
      for (int j = 0; j < nl.num; j++) {
        if (nl.sta[j].ip.addr != ip || ip == 0) continue;
        memcpy(ownerMac, nl.sta[j].mac, 6);
        ownerKnown = true; ownerHere = true; ownerSeenAt = millis();
        prefs.putBytes("owner", ownerMac, 6);
        Serial.println("Wi-Fi: устройство с приложением — " + macStr(ownerMac) + ", остальные в сеть не пускаю");
      }
    }
  }
  if (!ownerKnown) return;
  bool hold = ownerHere || (ownerSeenAt == 0 ? millis() < OWNER_HOLD_MS : millis() - ownerSeenAt < OWNER_HOLD_MS);
  if (!hold) return;
  for (int j = 0; j < sl.num; j++) {
    if (memcmp(sl.sta[j].mac, ownerMac, 6) == 0) continue;
    uint16_t aid = 0;
    if (esp_wifi_ap_get_sta_aid(sl.sta[j].mac, &aid) == ESP_OK && aid != 0) {
      esp_wifi_deauth_sta(aid);
      if (millis() - lastLog > 5000) { lastLog = millis(); Serial.println("Wi-Fi: лишнее устройство " + macStr(sl.sta[j].mac) + " отключено (в сети только устройство с приложением)"); }
    }
  }
}

String wifiInfo() {
  if (wifiStation) return "sta " + staSsid + " " + WiFi.localIP().toString() + " fotofinish.local:" + String(TCP_PORT);
  return "ap " + String(WIFI_AP_SSID) + " " + WiFi.softAPIP().toString() + " fotofinish.local:" + String(TCP_PORT);
}

void wifiStart() {
  // SoftAP: по умолчанию «skiliberty»; свой — через @wifi appass (NVS).
  apPass = prefs.getString("appass", WIFI_AP_PASS);
  singleDevice = prefs.getBool("single", true);
  ownerKnown = prefs.getBytes("owner", ownerMac, 6) == 6;
  if (apPass.length() < 8) apPass = WIFI_AP_PASS;
  prefs.remove("apRnd");  // старая ротация случайным паролем — больше не нужна
  staSsid = prefs.getString("stassid", WIFI_STA_SSID);
  staPass = prefs.getString("stapass", WIFI_STA_PASS);
  WiFi.persistent(false);
  if (staSsid.length()) {
    // Подключаемся к роутеру / уличной точке доступа — дальность определяет она
    WiFi.setHostname("fotofinish");      // до WiFi.mode(), иначе имя не применится
    WiFi.mode(WIFI_STA);
    WiFi.setAutoReconnect(true);
    WiFi.begin(staSsid.c_str(), staPass.c_str());
    unsigned long t0 = millis();
    while (WiFi.status() != WL_CONNECTED && millis() - t0 < 15000) delay(250);
    wifiStation = WiFi.status() == WL_CONNECTED;
    if (!wifiStation) Serial.println("Сеть " + staSsid + " не найдена — раздаю свою сеть");
  }
  if (!wifiStation) {
    WiFi.mode(WIFI_AP);
    WiFi.onEvent(onWifiEvent);
    WiFi.softAP(WIFI_AP_SSID, apPass.c_str(), WIFI_CHANNEL, 0, AP_STATIONS);
    // По умолчанию ESP32 не сообщает о запросах поиска сети — включаем, чтобы заметить новый телефон заранее.
    esp_wifi_set_event_mask(WIFI_EVENT_MASK_NONE);
    // Проба 19.11: Wi-Fi моста рвал связь с датчиком (одна антенна на Wi-Fi и Bluetooth). Пробовали слать
    // маяки сети реже — не помогло; оставлен обычный интервал 100 мс (при редких маяках телефоны хуже видят
    // сеть). Другое значение для пробы — командой «@t beacon N» по USB.
    wifi_config_t apc;
    if (esp_wifi_get_config(WIFI_IF_AP, &apc) == ESP_OK) {
      apc.ap.beacon_interval = 100;
      esp_wifi_set_config(WIFI_IF_AP, &apc);
    }
    radioQuiet(QUIET_JOIN_MS);   // после включения сначала даём подключиться телефонам
  }
  WiFi.setTxPower(WIFI_POWER_19_5dBm);   // максимальная мощность Wi-Fi
  // WiFi.setSleep(false) нельзя: вместе с Bluetooth Classic к датчику Wi-Fi обязан быть в modem sleep,
  // иначе точка доступа не поднимается (телефон не видит сеть моста).
  MDNS.begin("fotofinish");
  MDNS.addService("fotofinish", "tcp", TCP_PORT);
  tcpServer.begin();
  tcpServer.setNoDelay(true);
  Serial.println("Wi-Fi: " + wifiInfo());
  if (!wifiStation) {
    // Пароль сети в монитор порта не печатаем (аудит): журнал порта видят и копируют посторонние.
    Serial.println(String("Wi-Fi: пароль сети SoftAP ") + (apPass == WIFI_AP_PASS ? "заводской" : "свой") + " (не показываю)");
    Serial.println("Wi-Fi: сменить — @wifi appass <новый> force (при 2+ телефонах)");
  }
  if (!passwordSet) {
    Serial.println("ВНИМАНИЕ: пароль моста снят (по USB) — любой в сети SoftAP может рулить датчиком.");
  }
}
#endif

// Оператор жив? Если слот пропал — сбросить роль (НЕ передаём другому телефону сами).
void refreshOperator() {
  if (operatorPhone >= 0 && operatorPhone < MAX_PHONES && phones[operatorPhone].on && phones[operatorPhone].authed)
    return;
  operatorPhone = -1;
}

// Всем авторизованным — актуальный счётчик (приложение само добавит «force»).
void broadcastPhones() {
  String s = "@ok phones " + String(phoneCount()) + " authed " + String(authedCount());
  for (int i = 0; i < MAX_PHONES; i++)
    if (phones[i].on && phones[i].authed) sendTo(i, s);
}

// Можно ли этому телефону занять свободную роль оператора при входе.
bool mayTakeOperator(int phone) {
  if (operatorPhone >= 0) return false;
  if (operatorLostAt == 0 || millis() - operatorLostAt > OPERATOR_HOLD_MS) return true;
#if LINK_WIFI
  if (phone >= 0 && phone != BLE_SLOT) return phones[phone].ip == operatorLostIp;
#endif
  return true;
}

// Команда меняет мост для всех (пароль, сеть, сброс, пульт) — только оператор или USB.
// Команда владельца: по USB, с системным паролем (@admin …) или пока системный пароль не задан.
bool ownerOnly(const char* what) {
  if (curPhone < 0 || !adminSet || adminCommand) return true;
  reply(String("@err ") + what + " — нужен системный пароль владельца");
  return false;
}

bool operatorOnly(const char* what) {
  if (curPhone < 0 || isOperator(curPhone)) return true;
  reply(String("@err ") + what + " — только у оператора (@operator force)");
  return false;
}

bool isOperator(int phone) {
  refreshOperator();
  if (phone < 0) return true;          // USB
  // Один авторизованный — ему можно слать # без явной роли (удобство на трассе).
  if (authedCount() <= 1) return phones[phone].authed;
  // Несколько: только явный оператор. Пустая роль после drop — никто, пока @operator.
  if (operatorPhone < 0) return false;
  return phone == operatorPhone;
}

void claimOperator(int phone, bool force) {
  refreshOperator();
  if (phone < 0) return;
  if (operatorPhone == phone) {
    reply("@ok operator");
    return;
  }
  if (operatorPhone >= 0 && operatorPhone != phone && authedCount() > 1 && !force) {
    reply("@err оператор — другой телефон; возьмите роль: @operator force");
    return;
  }
  // Роль занята другим телефоном на связи — отдаёт её только он сам: ему приходит «@operator request …»,
  // он отвечает «@operator allow» или «@operator deny». Без ответа за 30 с роль остаётся у него.
  if (operatorPhone >= 0 && operatorPhone != phone && phones[operatorPhone].on && phones[operatorPhone].authed) {
    if (opRequestFrom >= 0 && opRequestFrom != phone) {
      reply("@err смену роли уже просит другой телефон — подождите до 30 с");
      return;
    }
    opRequestFrom = phone;
    opRequestAt = millis() | 1;
    sendTo(operatorPhone, "@operator request " + phoneWho(phone));
    reply("@ok operator wait");
    return;
  }
  giveOperator(phone);
}

// Кто просит роль: адрес телефона в сети моста (или «Bluetooth»).
String phoneWho(int phone) {
#if LINK_WIFI
  if (phone >= 0 && phone < WIFI_PHONES) return IPAddress(phones[phone].ip).toString();
#endif
  return "Bluetooth";
}

void giveOperator(int phone) {
  opRequestFrom = -1;
  if (phone != operatorPhone) shareUrl = "";   // новый оператор опубликует свою тренировку сам
  operatorPhone = phone;
  operatorLostAt = 0;
  sendLine("@ok operator phone");
  sendTo(phone, "@ok operator");
  broadcastPhones();
}

// Ответ оператора на «@operator request»: allow — отдать роль, deny — оставить себе.
void answerOperatorRequest(bool allow) {
  if (curPhone < 0 || curPhone != operatorPhone) { reply("@err ответить на запрос роли может только оператор"); return; }
  int from = opRequestFrom;
  opRequestFrom = -1;
  if (from < 0 || !phones[from].on || !phones[from].authed) { reply("@err запроса роли нет"); return; }
  if (allow) {
    reply("@ok operator given");
    giveOperator(from);
  } else {
    sendTo(from, "@err оператор не отдал роль");
    reply("@ok operator kept");
  }
}

// Оператор отключился и за минуту не вернулся — роль переходит к первому телефону на связи (с паролем).
// Без этого роль оставалась пустой: телефоны, вошедшие за эту минуту, — наблюдатели, и роль не брал
// никто, пока не перезапустить мост (05.12.2026). Новый оператор сам опубликует свою тренировку (@share).
#if LINK_WIFI
void operatorHoldTick() {
  if (operatorPhone >= 0 || operatorLostAt == 0 || millis() - operatorLostAt <= OPERATOR_HOLD_MS) return;
  operatorLostAt = 0;
  for (int i = 0; i < WIFI_PHONES; i++) {
    if (phones[i].on && phones[i].authed) {
      Serial.println("Wi-Fi: прежний оператор не вернулся — роль у " + IPAddress(phones[i].ip).toString());
      giveOperator(i);
      return;
    }
  }
  // На связи никого — роль возьмёт первый, кто подключится (mayTakeOperator).
}
#endif

// Запрос роли без ответа 30 с — отказ (роль остаётся у оператора).
void operatorRequestTick() {
  if (opRequestFrom < 0 || millis() - opRequestAt < 30000) return;
  int from = opRequestFrom;
  opRequestFrom = -1;
  if (phones[from].on) sendTo(from, "@err оператор не ответил за 30 с — роль не передана");
  if (operatorPhone >= 0 && phones[operatorPhone].on) sendTo(operatorPhone, "@operator request cancel");
}

#if LINK_BLE
class ServerCallbacks : public BLEServerCallbacks {
  void onConnect(BLEServer* s) override { onPhoneConnected(BLE_SLOT); }
  void onDisconnect(BLEServer* s) override {
    phones[BLE_SLOT].on = false;
    phones[BLE_SLOT].authed = false;
    logJobs[BLE_SLOT + 1].active = false;
    bleNeedsAdvertise = true;
  }
};

// Запись по BLE может разрезать команду на куски по MTU — собирает их loop() (phoneBytes).
class RxCallbacks : public BLECharacteristicCallbacks {
  void onWrite(BLECharacteristic* c) override {
    auto v = c->getValue();   // std::string (2.x) или String (3.x)
    pushPacket((const uint8_t*)v.c_str(), v.length());
  }
};
#endif

// ---------- Вспомогательное ----------
bool isMac(const String& s) {
  if (s.length() != 17) return false;
  for (int i = 0; i < 17; i++) {
    char c = s[i];
    if (i % 3 == 2) { if (c != ':' && c != '-') return false; }
    else if (!isxdigit((unsigned char)c)) return false;
  }
  return true;
}

void parseMac(const String& s, uint8_t out[6]) {
  for (int i = 0; i < 6; i++) {
    out[i] = (uint8_t)strtoul(s.substring(i * 3, i * 3 + 2).c_str(), nullptr, 16);
  }
}

String targetLabel() {
  xSemaphoreTake(targetMutex, portMAX_DELAY);
  String label = targetMac.length() ? targetMac : targetName;
  xSemaphoreGive(targetMutex);
  return label;
}

void setTarget(const String& mac, const String& name) {
  xSemaphoreTake(targetMutex, portMAX_DELAY);
  targetMac = mac;
  targetName = name;
  learnedMac = "";             // новая цель — найденный раньше адрес больше не подходит
  xSemaphoreGive(targetMutex);
  prefs.putString("mac", mac);
  prefs.putString("name", name);
  prefs.remove("lmac");
}

// Состояние сообщается только при изменении (и по @status), а не на каждую попытку.
// «connecting» — только пока задача связи реально пытается подключиться (linkBusy),
// иначе в тишине / между попытками приложение думало, что мост вечно «подключается».
String stateLine() {
  if (btLinked()) return "@state connected " + targetLabel();
  if (paused) return "@state paused " + targetLabel();
  if (linkBusy) return "@state connecting " + targetLabel();
  return "@state searching " + targetLabel();
}

void reportState() {
  sendLine(stateLine());
}

// ---------- Журнал результатов: запись и выгрузка ----------
// Команды, на которые датчик отвечает числами, но это не результат забега.
bool isServiceCommand(String c) {
  c.trim();
  if (c.startsWith("#t")) return true;          // #t — время (строчная буква), #T — старт
  if (c.startsWith("?")) return true;           // запросы настроек: ?z, ?i, ?f …
  String l = c;
  l.toLowerCase();
  if (l == "#e" || l == "#v" || l == "#r") return true;
  return l.startsWith("#d") || l.startsWith("#w") || l.startsWith("#p") ||
         l.startsWith("#h") || l.startsWith("#!") || l.startsWith("#i");
}

// Строка похожа на событие забега: «Start…», «Fin…», «DNF», «T1: …».
bool looksLikeRaceEvent(const String& up) {
  if (up.startsWith("START") || up.startsWith("FIN") || up.startsWith("DNF")) return true;
  if (up.startsWith("RES") || up.startsWith("INT")) return true;   // прошивка датчика 3.3: «Res: …», «Int 1: …»
  // «Num 5 St: … Fin: …» — такие строки разбирает программа производителя 3.0; в окне после запроса
  // заряда или настроек их раньше отбрасывали как ответ на запрос.
  if (up.startsWith("NUM")) return true;
  return up.length() > 1 && up[0] == 'T' && isdigit((unsigned char)up[1]);
}

void sensorLineDone() {
  String line = sensorLine;
  sensorLine = "";
  sendSensorLine(line);
  logRecord(line);
  pultSendLine(line);
}

void logRecord(String line) {
  line.trim();
  if (!logReady || line.length() == 0) return;
  String up = line;
  up.toUpperCase();
  // Ответ на служебную команду (#e, ?z…) не пишем, но финиш, пришедший в это же окно, — обязательно.
  if (serviceCmdAt != 0 && millis() - serviceCmdAt < 3000 && !looksLikeRaceEvent(up)) return;
  if (up == "OK" || up.startsWith("ERR")) return;
  // Ответы на запросы и отказы датчика — не результаты (форматы из «Таблицы команд» v2.6).
  if (up == "INVALID ACTION" || up.startsWith("Z:") || up.startsWith("VBAT") || up.startsWith("VER=") ||
      up.startsWith("I=") || up.startsWith("TEST") || up.indexOf("RSSI") >= 0 ||
      up.indexOf("NO SIGNAL") >= 0 || up.startsWith("NO RESPONSE")) return;   // «No response from 2/2» — второй датчик не ответил, не результат

  logSeq++;
  prefs.putUInt("seq", logSeq);
  int64_t epoch = timeSet ? epochBaseMs + (int64_t)millis() : 0;
  char head[96];
  snprintf(head, sizeof(head), "%lu;%lu;%lu;%lld;%d;", (unsigned long)logSeq, (unsigned long)bootId,
           (unsigned long)millis(), (long long)epoch, lastAthlete);
  File f = LittleFS.open(LOG_FILE, FILE_APPEND);
  size_t want = strlen(head) + line.length() + 1, wrote = 0;
  if (f) {
    wrote = f.print(head);
    wrote += f.print(line);
    wrote += f.print('\n');
  }
  if (!f || wrote != want) {
    // Память журнала не приняла запись: результат остаётся только у телефона. Раньше мост об этом молчал.
    if (f) f.close();
    if (logFailAt == 0 || millis() - logFailAt > 60000) {
      logFailAt = millis() | 1;
      sendLine("@warn журнал моста не записал результат (память платы) — сейчас результаты хранит только телефон");
    }
    return;
  }
  size_t size = f.size();
  f.close();
  if (size > LOG_MAX_BYTES) {
    LittleFS.remove(LOG_OLD);
    LittleFS.rename(LOG_FILE, LOG_OLD);
    for (LogJob& logJob : logJobs) if (logJob.active) { logJob.file = 0; logJob.pos = 0; if (logJob.lastSent > logJob.from) logJob.from = logJob.lastSent; }   // файлы сдвинулись
  }
  // Текст — чтобы приложение сверило его с живой строкой или восстановило её, если она не дошла.
  if (anyAuthed()) sendLine("@logged " + String(logSeq) + " " + line);
}

// Выгрузить записи с номером больше from: формат @rec <номер> <unix_мс|0> <спортсмен|-> <текст>,
// в конце «@log done N последний». Порциями по 20 записей за проход loop().
void startLog(int phone, uint32_t from) {
  LogJob& logJob = logJobs[phone + 1];
  logJob = LogJob();
  logJob.active = true;
  logJob.phone = phone;
  logJob.from = from;
}

#if LINK_WIFI
// Телефон успевает принимать выгрузку журнала? Если нет — выгрузка подождёт, главный цикл не стоит.
bool logPhoneReady(int i) {
  if (i < 0 || i >= WIFI_PHONES) return true;      // USB и Bluetooth LE — как раньше
  xSemaphoreTake(txMutex, portMAX_DELAY);
  bool ok = phones[i].on && !phones[i].stalled && phones[i].txq.length() == 0 &&
            phones[i].client.connected() && tcpWritable(i);
  xSemaphoreGive(txMutex);
  return ok;
}
#else
bool logPhoneReady(int i) { return true; }
#endif

// Пачка записей журнала одним куском (до ~1,5 КБ — заведомо входит в свободное место соединения).
void logSendChunk(int i, const String& chunk) {
  if (i < 0) { Serial.print(chunk); return; }
  xSemaphoreTake(txMutex, portMAX_DELAY);
  notifyRaw(i, (const uint8_t*)chunk.c_str(), chunk.length());
  xSemaphoreGive(txMutex);
}

void logPump() {
  // Телефонов несколько (после перезапуска моста журнал просят все сразу) — за проход одна порция, по очереди.
  static int turn = 0;
  int pick = -1;
  for (int n = 1; n <= MAX_PHONES + 1 && pick < 0; n++) {
    int k = (turn + n) % (MAX_PHONES + 1);
    if (logJobs[k].active) pick = k;
  }
  if (pick < 0) return;
  turn = pick;
  LogJob& logJob = logJobs[pick];
  if (logJob.phone >= 0 && !phones[logJob.phone].on) { logJob.active = false; return; }
  // Телефон ещё не принял прежнюю пачку — ждём его, не останавливая цикл (раньше мост ждал здесь до 10 с
  // на каждую запись и всё это время не читал датчик). Не дождались за 20 с — связь с ним мертва.
  if (!logPhoneReady(logJob.phone)) {
    if (logJob.waitSince == 0) logJob.waitSince = millis() | 1;
    else if (millis() - logJob.waitSince > 20000) {
#if LINK_WIFI
      if (logJob.phone >= 0 && logJob.phone < WIFI_PHONES) phones[logJob.phone].stalled = true;
#endif
      logJob.active = false;
    }
    return;
  }
  logJob.waitSince = 0;
  const char* files[] = { LOG_OLD, LOG_FILE };
  String chunk;
  // За один проход — не больше 250 строк файла (вместе с пропускаемыми) и одной пачки ~1,1 КБ:
  // раньше пропуск уже загруженных записей шёл за один проход и на полном журнале останавливал цикл на секунды.
  int scan = 250;
  while (scan > 0 && logJob.file < 2 && chunk.length() < 1100) {
    const char* name = files[logJob.file];
    File f = LittleFS.exists(name) ? LittleFS.open(name, FILE_READ) : File();
    if (!f || logJob.pos >= f.size()) {
      if (f) f.close();
      logJob.file++;
      logJob.pos = 0;
      continue;
    }
    f.seek(logJob.pos);
    while (scan > 0 && chunk.length() < 1100 && f.available()) {
      scan--;
      String row = f.readStringUntil('\n');
      logJob.pos = f.position();
      int p1 = row.indexOf(';');
      int p2 = row.indexOf(';', p1 + 1);
      int p3 = row.indexOf(';', p2 + 1);
      int p4 = row.indexOf(';', p3 + 1);
      int p5 = row.indexOf(';', p4 + 1);
      if (p1 < 0 || p2 < 0 || p3 < 0 || p4 < 0 || p5 < 0) continue;
      uint32_t seq = strtoul(row.substring(0, p1).c_str(), nullptr, 10);
      if (seq <= logJob.from) continue;
      uint32_t boot = strtoul(row.substring(p1 + 1, p2).c_str(), nullptr, 10);
      uint32_t uptime = strtoul(row.substring(p2 + 1, p3).c_str(), nullptr, 10);
      long long epoch = strtoll(row.substring(p3 + 1, p4).c_str(), nullptr, 10);
      int athlete = row.substring(p4 + 1, p5).toInt();
      // Записано в этом включении до того, как телефон передал время, — время восстанавливаем.
      if (epoch == 0 && timeSet && boot == bootId) epoch = epochBaseMs + uptime;
      char head[80];
      if (athlete >= 0) snprintf(head, sizeof(head), "@rec %lu %lld %d ", (unsigned long)seq, epoch, athlete);
      else snprintf(head, sizeof(head), "@rec %lu %lld - ", (unsigned long)seq, epoch);
      chunk += head;
      chunk += row.substring(p5 + 1);
      chunk += "\r\n";
      logJob.sent++;
      logJob.lastSent = seq;
    }
    f.close();
  }
  if (chunk.length()) logSendChunk(logJob.phone, chunk);
  if (logJob.file >= 2) {
    sendTo(logJob.phone, "@log done " + String(logJob.sent) + " " + String(logSeq));
    logJob.active = false;
  }
}

// ---------- Задача связи с датчиком (подключение и поиск блокируют надолго) ----------
// Попросить loop() включить Bluetooth и подождать (до 5 с).
bool btEnsure() {
  if (btReady) return true;
  btWanted = true;
  for (int i = 0; i < 100 && !btReady; i++) vTaskDelay(pdMS_TO_TICKS(50));
  return btReady;
}

volatile bool seenByScan = false;     // поиск из приложения только что видел нужный датчик
// Сколько поисков подряд не увидели в эфире вообще никого. Бывает, что после обрыва связи Bluetooth
// моста «глохнет» (поиск идёт, но никого не находит) — тогда один раз перезапускаем мост.
int emptyInquiries = 0;
void noteInquiry(int found) {
  if (found > 0) { emptyInquiries = 0; return; }
  if (++emptyInquiries < 6 || btLinked()) return;
  emptyInquiries = 0;
  if (prefs.getBool("btheal", false)) return;           // уже перезапускались — датчика просто нет рядом
  prefs.putBool("btheal", true);
  Serial.println("Bluetooth: шесть поисков подряд никого не нашли — перезапускаю мост");
  sendLine("@ok мост перезапускается: Bluetooth не находит датчик");
  delay(300);
  ESP.restart();
}

// Библиотека BluetoothSerial (ядро 2.0.17) после удачного подключения по адресу запоминает адрес
// и дальше отказывается искать: discover() сразу возвращает nullptr, пока не случится НЕудачная
// попытка подключения. Поэтому после отключения датчика мост «ослеп» и не находил его снова.
// Сбрасываем это состояние заведомо неудачной попыткой к несуществующему адресу (Wi-Fi не трогаем).
volatile unsigned long linkSettleUntil = 0;   // сразу после подключения датчика ничего в Bluetooth не трогаем
BTScanResults* discoverSafe(int ms) {
  // Сброс ниже делает SerialBT.connect() — он рвёт живую связь. Поэтому при подключённом датчике
  // и в первые секунды после подключения поиск не начинаем вовсе.
  if (btLinked() || (long)(linkSettleUntil - millis()) > 0) return nullptr;
  BTScanResults* r = SerialBT.discover(ms);
  if (r || btLinked()) return r;
  Serial.println("Bluetooth: сбрасываю запомненный адрес, чтобы снова искать датчик");
  uint8_t none[6] = {0x02, 0x00, 0x00, 0x00, 0x00, 0x01};
  SerialBT.connect(none);
  return SerialBT.discover(ms);
}

void runScan() {
  if (!btEnsure()) { sendLine("@err Bluetooth не включился"); return; }
  // Не рвём живую связь с датчиком посреди гонки — сначала @disconnect.
  if (btLinked()) {
    sendLine("@err сначала отключите датчик (@disconnect), потом @scan");
    return;
  }
  sendLine("@scan start");
  xSemaphoreTake(targetMutex, portMAX_DELAY);
  String want = targetMac.length() ? targetMac : learnedMac;
  xSemaphoreGive(targetMutex);
  BTScanResults* results = discoverSafe(10000);
  int count = results ? results->getCount() : 0;
  for (int i = 0; i < count; i++) {
    BTAdvertisedDevice* d = results->getDevice(i);
    String mac = String(d->getAddress().toString().c_str());
    mac.toUpperCase();
    if (want.length() && mac.equalsIgnoreCase(want)) seenByScan = true;   // датчик рядом — искать повторно не нужно
    String name = d->haveName() ? String(d->getName().c_str()) : String("?");
    int rssi = d->haveRSSI() ? d->getRSSI() : -100;
    sendLine("@dev " + mac + " " + String(rssi) + " " + name);
  }
  SerialBT.discoverClear();   // без этого следующее подключение может уронить стек Bluetooth
  sendLine("@scan done " + String(count));
}

// Адрес похож на модуль HC-05/HC-06 (по первым байтам — производителю чипа).
// Многие HC-06 при поиске не сообщают имя, поэтому имя «HC-06» найти не удаётся.
bool looksLikeHC0x(const String& mac) {
  static const char* prefixes[] = {"00:21:13", "98:D3:", "00:14:03", "00:18:E4", "00:18:91",
                                   "00:13:EF", "00:12:6F", "20:15:", "20:16:", "20:17:", "20:19:"};
  for (const char* p : prefixes) if (mac.startsWith(p)) return true;
  return false;
}

bool connectMac(const String& mac) {
  uint8_t addr[6];
  parseMac(mac, addr);
  unsigned long t0 = millis();
  Serial.println("Датчик: подключаюсь к " + mac + "…");
  bool ok = SerialBT.connect(addr);
  Serial.println(String("Датчик: ") + (ok ? "подключён" : "не ответил") + " за " + String((millis() - t0) / 1000.0, 1) + " с");
  return ok;
}

// Датчик рядом? Короткий поиск (с Wi-Fi работает, в отличие от подключения).
bool sensorNearby(const String& mac, int ms) {
  BTScanResults* results = discoverSafe(ms);
  bool seen = false;
  int count = results ? results->getCount() : 0;
  noteInquiry(count);
  for (int i = 0; i < count && !seen; i++) {
    String m = String(results->getDevice(i)->getAddress().toString().c_str());
    m.toUpperCase();
    seen = m.equalsIgnoreCase(mac);
  }
  SerialBT.discoverClear();
  return seen;
}

// Подключиться к датчику, на время выключив Wi-Fi: с работающей точкой доступа радио ESP32
// не успевает установить соединение Bluetooth (проверено 17–18.11 на этой плате: без Wi-Fi — за 2–6 с,
// с Wi-Fi, даже с приоритетом Bluetooth, — «не ответил за 10 с»). Сеть выключаем только когда датчик
// точно рядом (sensorNearby), то есть редко. Роль оператора переживает эту паузу (см. operatorLostAt).
// Проба: держать Wi-Fi выключенным (команда @wifitest off|on с компьютера) — проверка, мешает ли он Bluetooth.
volatile bool wifiTestOff = false;
int testCoex = -1;                 // -1 — как обычно (Bluetooth в приоритете при датчике), 0 BT, 1 поровну, 2 Wi-Fi
unsigned long testLinkedAt = 0;    // когда датчик подключился (0 — не на связи)
float testRuns[12]; int testRunsN = 0; int testDrops = 0;

bool connectQuiet(const String& mac) {
  if (btLinked()) return true;
#if LINK_WIFI
  bool pause = true;
  if (pause) {
    sendLine("@ok подключаю датчик — сеть моста пропадёт на несколько секунд");
    delay(150);
    esp_wifi_stop();
    vTaskDelay(pdMS_TO_TICKS(200));
  }
#endif
  bool ok = connectMac(mac);
#if LINK_WIFI
  if (pause && !wifiTestOff) {
    esp_wifi_start();
    Serial.println("Wi-Fi: сеть моста снова включена");
  }
#endif
  return ok;
}

// Найти датчик с таким именем (≈6 с поиска). Возвращает MAC-адрес или пустую строку.
// Если устройство с таким именем не ответило, а ищем стандартный HC-06, берём ближайший
// модуль HC-0x без имени (по адресу производителя).
String findByName(const String& name, const String& learned) {
  BTScanResults* results = discoverSafe(6000);
  int count = results ? results->getCount() : 0;
  noteInquiry(count);
  String byName, single;
  int unnamed = 0;
  bool learnedSeen = false;
  for (int i = 0; i < count; i++) {
    BTAdvertisedDevice* d = results->getDevice(i);
    String mac = String(d->getAddress().toString().c_str());
    mac.toUpperCase();
    if (d->haveName()) {
      if (String(d->getName().c_str()).equalsIgnoreCase(name)) { byName = mac; break; }
    } else if (looksLikeHC0x(mac)) {
      unnamed++;
      single = mac;
      if (learned.length() && mac.equalsIgnoreCase(learned)) learnedSeen = true;
    }
  }
  SerialBT.discoverClear();
  if (byName.length()) return byName;
  if (!name.equalsIgnoreCase(DEFAULT_SENSOR_NAME)) return "";
  // Датчики HC-06 имя в эфир не передают и неотличимы. Раньше мост брал ближайший — и при двух
  // датчиках (старт и финиш) перескакивал с одного на другой по силе сигнала. Теперь: к уже
  // знакомому — только к нему; новый берём сам, только если рядом он один.
  if (learned.length()) return learnedSeen ? learned : String("");
  if (unnamed == 1) {
    sendLine("@ok датчик без имени, рядом один HC-06: " + single);
    return single;
  }
  if (unnamed > 1) sendLine("@err рядом несколько датчиков HC-06 — выберите стартовый по адресу: «Найти датчики рядом»");
  return "";
}

void linkTask(void*) {
  unsigned long lastAttempt = 0;
  unsigned long lastLinkedAt = 0;   // когда датчик последний раз был на связи (0 — ещё не был)
  bool quickTried = false;          // быстрое переподключение после обрыва уже пробовали
  int failsInRow = 0;   // неудачных попыток подряд: потом пробуем реже, чтобы не глушить Wi-Fi
  unsigned long quietSince = 0;     // с какого момента поиск датчика откладывается ради сети Wi-Fi (0 — не откладывается)
  unsigned long eagerSince = millis();   // с какого момента ищем датчик часто (см. SEARCH_EAGER_MS)
  bool calmSaid = false;                 // о переходе на редкий поиск уже сообщили
  // esp_coex_preference_set() здесь не вызывать: при работающем Bluetooth Classic мост падает (abort на ядре 0).
#if SENSOR_UART
  // Датчиком занимается вторая плата. Здесь только передаём ей, чего хотим: цель, пауза, поиск.
  // Желаемое состояние повторяем каждые 2 с — вторая плата могла перезагрузиться.
  String lastWant;
  unsigned long lastWantAt = 0;
  esp_task_wdt_add(NULL);
  for (;;) {
    esp_task_wdt_reset();
    if (scanRequested) {
      scanRequested = false;
      if (btLinked()) sendLine("@err сначала отключите датчик (@disconnect), потом @scan");
      else if (!uartAlive()) sendLine("@err плата связи с датчиком не отвечает — проверьте три провода и её питание");
      else uartCmd("scan");
    }
    disconnectRequested = false;
    xSemaphoreTake(targetMutex, portMAX_DELAY);
    String m = targetMac, n = targetName;
    xSemaphoreGive(targetMutex);
    String want = String("want ") + (paused ? "0" : "1") + " " + (m.length() ? m : String("-")) + " " + (n.length() ? n : String("-"));
    if (want != lastWant || millis() - lastWantAt > 2000) {
      uartCmd(want);
      lastWant = want;
      lastWantAt = millis();
    }
    if (connectNow) { connectNow = false; uartCmd("now"); }
    linkBusy = uartState == 1 && uartAlive();
    vTaskDelay(pdMS_TO_TICKS(100));
  }
#endif
  for (;;) {
    if (disconnectRequested) {
      disconnectRequested = false;
      if (btLinked()) SerialBT.disconnect();
    }
    if (scanRequested) {
      scanRequested = false;
      linkBusy = true;
      runScan();
      linkBusy = false;
      lastAttempt = millis(); // переподключимся после паузы
      eagerSince = millis();  // человек занят датчиком — снова ищем часто
      if (seenByScan && !paused) connectNow = true;   // датчик видели — подключаемся сразу
    }
    // Поиск и подключение занимают тот же радиомодуль, что и Wi-Fi. Пока датчика нет рядом,
    // после 4 неудач подряд пробуем раз в 30 с — телефону хватает эфира.
    // Датчика нет больше трёх минут — сеть важнее: пока к мосту подключён телефон или кто-то рядом ищет
    // сети, пробуем раз в две минуты (см. SEARCH_EAGER_MS). В пустом эфире — по-прежнему раз в 30 с.
    bool calm = millis() - eagerSince > SEARCH_EAGER_MS;
    bool phonesAround = anyPhone() || apStations > 0 || millis() - lastProbeQuiet < 60000;
    unsigned long retryMs = failsInRow < 4 ? RETRY_MS : (calm && phonesAround ? SEARCH_CALM_MS : 30000);
    if (!calm) calmSaid = false;
    else if (phonesAround && !calmSaid && !btLinked() && !paused) {
      calmSaid = true;
      sendLine("@ok датчик не найден за 3 минуты — ищу раз в 2 минуты, чтобы не глушить сеть; «Переподключить датчик» ищет сразу");
    }
    // Кто-то подключается к сети моста — поиск датчика подождёт (кнопка «Подключить» в приложении — нет).
    // Но не дольше 30 с подряд: телефоны вокруг ищут сети постоянно, знакомый планшет стучится в сеть раз
    // за разом — «тишина» могла тянуться без конца, и мост сам к датчику не возвращался.
    bool quiet = radioIsQuiet() && !connectNow;
    if (!quiet) quietSince = 0;
    else if (quietSince == 0) quietSince = millis() | 1;
    else if (millis() - quietSince > 30000) quiet = false;
#if LINK_WIFI
    // Датчик ищем и без телефонов (тогда подключаемся с короткой паузой Wi-Fi), с телефонами —
    // не выключая сеть (см. connectQuiet). Входу новых телефонов не мешаем: окна тишины radioQuiet.
#endif
    bool settling = (long)(linkSettleUntil - millis()) > 0;
    if (btLinked()) { lastLinkedAt = millis(); quickTried = false; eagerSince = millis(); }
    // Связь только что оборвалась (обычно это помеха, датчик никуда не делся): подключаемся
    // сразу по адресу, без поиска — поиск занимает до 15 с. Один раз; не вышло — дальше как обычно.
    bool justLost = !btLinked() && !paused && !quickTried && lastLinkedAt != 0 && millis() - lastLinkedAt < 20000;
    if (justLost && !settling) { quickTried = true; seenByScan = true; connectNow = true; sendLine("@warn связь с датчиком оборвалась — переподключаюсь"); }
    if (!btLinked() && !paused && !quiet && !settling && (connectNow || millis() - lastAttempt > retryMs)) {
      Serial.println(String("Датчик: попытка подключения (") + (connectNow ? "по команде" : "по таймеру") +
                     ", с прошлой " + String((millis() - lastAttempt) / 1000.0, 1) + " с)");
      if (connectNow) { failsInRow = 0; eagerSince = millis(); }
      connectNow = false;
      if (!btEnsure()) { lastAttempt = millis(); continue; }
      xSemaphoreTake(targetMutex, portMAX_DELAY);
      String mac = targetMac, name = targetName, learned = learnedMac;
      xSemaphoreGive(targetMutex);
      linkBusy = true;
      // Поиск из приложения только что видел датчик — подключаемся сразу, без ещё одного поиска:
      // каждый поиск на секунды занимает эфир, и телефоны теряют сеть моста.
      bool known = seenByScan;
      seenByScan = false;
      if (mac.length()) {
        if (known || sensorNearby(mac, 4000)) connectQuiet(mac);
        else Serial.println("Датчик " + mac + " не найден рядом — сеть не трогаю");
      } else if (learned.length() && learnedFails < 3) {
        // Датчик уже находили по имени — подключаемся по адресу
        if (!((known || sensorNearby(learned, 4000)) && connectQuiet(learned))) learnedFails++;
      } else {
        // Поиск по имени: запоминаем адрес, чтобы дальше не искать
        learnedFails = 0;
        String found = findByName(name, learned);
        if (found.length() && connectQuiet(found)) {
          xSemaphoreTake(targetMutex, portMAX_DELAY);
          bool sameTarget = targetMac.length() == 0 && targetName == name;
          if (sameTarget) learnedMac = found;
          xSemaphoreGive(targetMutex);
          if (sameTarget) prefs.putString("lmac", found);
        }
      }
      if (btLinked()) {
        linkSettleUntil = millis() + 5000;
        learnedFails = 0; failsInRow = 0; emptyInquiries = 0;
        if (prefs.getBool("btheal", false)) prefs.putBool("btheal", false);
      }
      else failsInRow++;
      linkBusy = false;
      lastAttempt = millis();
      quietSince = 0;       // попытка сделана — сеть Wi-Fi снова может отложить следующую, но опять не дольше 30 с
    }
    vTaskDelay(pdMS_TO_TICKS(50));
  }
}

// ---------- Сводка для разбора неполадок ----------
// Причина последней перезагрузки платы — одним словом.
const char* resetReasonText() {
  switch (esp_reset_reason()) {
    case ESP_RST_POWERON:   return "питание";            // включение, кнопка EN, перепрошивка
    case ESP_RST_SW:        return "команда";            // мост перезагрузился сам (смена сети, @factory…)
    case ESP_RST_PANIC:     return "сбой";
    case ESP_RST_INT_WDT:
    case ESP_RST_TASK_WDT:
    case ESP_RST_WDT:       return "зависание";
    case ESP_RST_BROWNOUT:  return "просадка_питания";
    case ESP_RST_DEEPSLEEP: return "сон";
    default:                return "неизвестно";
  }
}

// «@ok diag …»: версия, сколько работает, почему перезагружался, память, обрывы связи с датчиком, журнал.
// Набрать @diag можно в терминале приложения — и прислать строку разработчику, не подключая кабель.
String diagLine() {
  String s = String("@ok diag ver ") + FW_VERSION + " " + FW_DATE;
  s += String(" boards ") + (SENSOR_UART ? "2" : "1");
  s += " up " + String(millis() / 1000);
  s += " boot " + String(bootId);
  s += String(" reset ") + resetReasonText();
  s += " heap " + String(ESP.getFreeHeap()) + " min " + String(ESP.getMinFreeHeap());
  s += " loopmax " + String(loopMaxGap);
  s += String(" sensor ") + (btLinked() ? "1" : "0");
  s += " drops " + String(testDrops);
#if SENSOR_UART
  s += String(" link ") + (uartAlive() ? "1" : "0");
  s += " sboots " + String(sensorBoots) + (sensorBoots ? " sreset " + sensorReset : String(""));
#endif
  s += " block " + String(ESP.getMaxAllocHeap());
  s += " phones " + String(phoneCount()) + "/" + String(MAX_PHONES);
  s += " log " + String(logSeq);
  if (logReady) s += " fs " + String((unsigned long)LittleFS.usedBytes()) + "/" + String((unsigned long)LittleFS.totalBytes());
  else s += " fs none";
  s += " fmt " + String(prefs.getUInt("fmt", 0));
  return s;
}

// Что телефону стоит узнать при входе (один раз за включение): мост перезагружался не по своей воле
// или потерял журнал. Раньше об этом можно было узнать только по кабелю в мониторе порта.
void greetNotices(int i) {
  if (bootTroubleTold) return;
  bootTroubleTold = true;
  esp_reset_reason_t r = esp_reset_reason();
  if (r == ESP_RST_BROWNOUT)
    sendTo(i, "@warn мост перезагружался из-за просадки питания — проверьте аккумулятор и кабель");
  else if (r == ESP_RST_PANIC || r == ESP_RST_INT_WDT || r == ESP_RST_TASK_WDT || r == ESP_RST_WDT)
    sendTo(i, "@warn мост перезагружался из-за сбоя — результаты целы в журнале; пришлите разработчику ответ на команду @diag");
  if (logWasFormatted)
    sendTo(i, "@warn память журнала моста не читалась и размечена заново — прежние записи журнала потеряны");
}

// ---------- Служебные команды ----------
// trusted — команда пришла по USB-кабелю (монитор порта): пароль не нужен.
void handleCommand(String cmd, bool trusted) {
  cmd.trim();
  String lc = cmd;
  lc.toLowerCase();

  bool authed = trusted || (curPhone >= 0 && phones[curPhone].authed);
  // До пароля: только @auth и @ping (без @status/@help — меньше разведки).
  if (!authed && !lc.startsWith("@auth") && lc != "@ping") {
    reply("@auth required");
    return;
  }

  // «@admin <системный пароль> <команда моста>» — команда владельца по сети.
  if (lc.startsWith("@admin ")) {
    String rest = cmd.substring(7);
    rest.trim();
    int sp = rest.indexOf(' ');
    String pw = sp > 0 ? rest.substring(0, sp) : rest;
    String inner = sp > 0 ? rest.substring(sp + 1) : String("");
    inner.trim();
    if (!adminSet) { reply("@err системный пароль не задан — задайте его по USB: @setadmin <пароль>"); return; }
    if (adminLockUntil != 0 && (long)(adminLockUntil - millis()) > 0) {
      reply("@err системный пароль заблокирован — подождите " + String((int)((adminLockUntil - millis() + 999) / 1000)) + " с");
      return;
    }
    if (pw != adminPass) {
      if (++adminFails >= 5) {
        adminFails = 0;
        adminLockUntil = (millis() + 300000UL) | 1;
        reply("@err системный пароль неверен — заблокирован на 5 мин");
      } else {
        reply("@err системный пароль неверен");
      }
      return;
    }
    adminFails = 0;
    if (!inner.startsWith("@") || inner.length() < 2) { reply("@err после системного пароля — команда моста (@setpass …)"); return; }
    String li = inner; li.toLowerCase();
    if (li.startsWith("@admin") || li.startsWith("@setadmin")) { reply("@err системный пароль меняется только по USB"); return; }
    adminCommand = true;
    handleCommand(inner, trusted);
    adminCommand = false;
    return;
  }
  if (lc.startsWith("@setadmin")) {
    if (!trusted) { reply("@err системный пароль задаётся только по USB-кабелю"); return; }
    String arg = cmd.substring(9);
    arg.trim();
    if (arg.length() > 0 && (int)arg.length() < ADMIN_PASS_MIN) {
      reply("@err системный пароль не короче " + String(ADMIN_PASS_MIN) + " символов");
      return;
    }
    if (arg.indexOf(' ') >= 0) { reply("@err системный пароль — без пробелов"); return; }
    adminPass = arg;
    adminSet = adminPass.length() > 0;
    if (adminSet) prefs.putString("admin", adminPass); else prefs.remove("admin");
    adminFails = 0;
    adminLockUntil = 0;
    reply(adminSet ? "@ok системный пароль установлен" : "@ok системный пароль снят");
    return;
  }

  if (lc.startsWith("@auth")) {
    String arg = cmd.substring(5);
    arg.trim();
    // Блокировка общая на весь мост (раньше — на слот: подбор шёл с трёх слотов сразу).
    if (curPhone >= 0 && authLockUntil != 0 && (long)(authLockUntil - millis()) > 0) {
      reply("@err слишком много неверных паролей — подождите " +
            String((int)((authLockUntil - millis() + 999) / 1000)) + " с");
      return;
    }
    if (!passwordSet || arg == password) {
      if (curPhone >= 0) {
        authFails = 0;
        authLockLevel = 0;
        phones[curPhone].authed = true;
        if (mayTakeOperator(curPhone)) { operatorPhone = curPhone; operatorLostAt = 0; }
      }
      reply("@auth ok");
      if (curPhone >= 0 && curPhone == operatorPhone) reply("@ok operator");
      else if (curPhone >= 0) reply("@ok observer");
      // Состояние — только этому телефону (остальные уже в курсе).
      if (curPhone >= 0) {
        String st;
        if (btLinked()) st = "@state connected " + targetLabel();
        else if (paused) st = "@state paused " + targetLabel();
        else if (linkBusy) st = "@state connecting " + targetLabel();
        else st = "@state searching " + targetLabel();
        sendTo(curPhone, st);
      } else {
        reportState();
      }
      broadcastPhones();
      if (curPhone >= 0) greetNotices(curPhone);
      if (curPhone >= 0 && curPhone != operatorPhone && shareUrl.length() > 0) sendTo(curPhone, "@ok share " + shareUrl);
      if (!passwordSet) reply("@warn пароль моста не задан — задайте @setpass");
    } else {
      if (curPhone >= 0) {
        authFails++;
        if (authFails >= 5) {
          authFails = 0;
          // 30 с, 1, 2, 4, 8 мин, дальше 15 мин; сбрасывается верным паролем.
          unsigned long lockMs = min(30000UL << authLockLevel, 900000UL);
          if (authLockLevel < 5) authLockLevel++;
          authLockUntil = (millis() + lockMs) | 1;
          reply("@auth fail");
          reply("@err пароль заблокирован на " + String(lockMs / 1000) + " с (для всех телефонов)");
        } else {
          reply("@auth fail");
        }
      } else {
        reply("@auth fail");
      }
    }
  } else if (lc == "@operator" || lc.startsWith("@operator ")) {
    String arg = cmd.substring(9);
    arg.trim();
    bool force = arg.equalsIgnoreCase("force");
    if (curPhone < 0) { reply("@ok operator"); return; }
    if (!phones[curPhone].authed) { reply("@auth required"); return; }
    if (arg.equalsIgnoreCase("allow")) { answerOperatorRequest(true); return; }
    if (arg.equalsIgnoreCase("deny")) { answerOperatorRequest(false); return; }
    claimOperator(curPhone, force);
  } else if (lc.startsWith("@setpass")) {
    String arg = cmd.substring(8);
    if (!operatorOnly("смена пароля моста")) return;
    if (!ownerOnly("смена пароля моста")) return;
    if (!allowSharedChange(arg)) return;
    // Пустой пароль снимает защиту — только с компьютера по USB. Короткий за ночь подбирается.
    if (arg.length() == 0 && !trusted) { reply("@err снять пароль можно только по USB-кабелю"); return; }
    if (arg.length() > 0 && (int)arg.length() < BRIDGE_PASS_MIN) {
      reply("@err пароль моста не короче " + String(BRIDGE_PASS_MIN) + " символов");
      return;
    }
    password = arg;
    passwordSet = password.length() > 0;
    prefs.putString("pass", password);
    // Сменить пароль — остальные подключённые телефоны должны ввести его заново. Раньше пароль сбрасывался
    // и тому, кто его задал, а проверка «пароль не введён за 15 с» (считалась от момента подключения)
    // в том же проходе цикла отключала все телефоны — ответ приложения с паролем не успевал прийти.
    if (passwordSet) {
      for (int i = 0; i < MAX_PHONES; i++) {
        if (!phones[i].on || i == curPhone) continue;
        phones[i].authed = false;
        phones[i].connectedAt = millis();   // 15 с на ввод нового пароля — с этой минуты
        if (operatorPhone == i) operatorPhone = -1;
        sendTo(i, "@auth required");
      }
    }
    reply(passwordSet ? "@ok пароль установлен" : "@ok пароль снят");
  } else if (lc == "@scan" || lc.startsWith("@scan ")) {
    String arg = cmd.substring(5);
    if (!allowSharedChange(arg)) return;
    // Если задача связи сейчас подключается, поиск начнётся сразу после попытки.
    scanRequested = true;
    if (linkBusy) sendLine("@scan start");
  } else if (lc == "@status") {
    // @status — запросившему; при USB дополнительно пишем сводку в монитор.
    if (curPhone >= 0) {
      String st;
      if (btLinked()) st = "@state connected " + targetLabel();
      else if (paused) st = "@state paused " + targetLabel();
      else if (linkBusy) st = "@state connecting " + targetLabel();
      else st = "@state searching " + targetLabel();
      sendTo(curPhone, st);
      sendTo(curPhone, "@ok phones " + String(phoneCount()) + " authed " + String(authedCount()));
#if SENSOR_UART
      // Приложение спрашивает @status сразу после подключения: телефон, вошедший позже, тоже узнает,
      // что вторая плата молчит (раньше об этом сообщалось один раз — тем, кто был на связи в тот момент).
      if (!uartAlive()) sendTo(curPhone, "@err плата связи с датчиком не отвечает — проверьте три провода и её питание");
#endif
    } else {
      reportState();
    }
    if (trusted) {
      Serial.println("Телефонов: " + String(phoneCount()) + " (с паролем " + String(authedCount()) + ")" +
                     (anyAuthed() ? "" : (anyPhone() ? " (ждём пароль)" : "")) +
                     ", запомненный адрес датчика: " + (learnedMac.length() ? learnedMac : String("—")) +
#if LINK_WIFI
                     ", Wi-Fi: " + wifiInfo() +
#endif
                     ", журнал: " + String(logSeq));
    } else if (!authed) {
      reply("@auth required");
    }
  } else if (lc.startsWith("@connect")) {
    String arg = cmd.substring(8);
    if (!allowSharedChange(arg)) return;
    if (arg.length() == 0) {
      reply("@err укажите MAC-адрес или имя: @connect 98:D3:31:F5:12:34");
      return;
    }
    if (isMac(arg)) {
      arg.replace('-', ':');
      arg.toUpperCase();
      // Уже подключены именно к этому датчику — связь не рвём (иначе «Подключить» с телефона
      // обрывало идущую гонку и запускало переподключение с паузой сети).
      if (btLinked() && !paused && arg.equalsIgnoreCase(targetMac)) {
        reply("@ok target " + targetLabel());
        reply("@state connected " + targetLabel());
        Serial.println("Датчик: @connect к уже подключённому датчику — связь не трогаю");
        return;
      }
      setTarget(arg, "");
    } else {
      setTarget("", arg);
    }
    paused = false;
    disconnectRequested = true;
    connectNow = true;
    Serial.println("Датчик: смена цели по команде @connect — переподключаюсь");
    sendLine("@ok target " + targetLabel());   // всем: цель датчика общая
    reportState();
  } else if (lc == "@bttest" && trusted && !SENSOR_UART) {
    // Проверка по USB: выключить Wi-Fi, попробовать подключиться к датчику, затем перезагрузиться.
    sendLine("@bttest: выключаю Wi-Fi и подключаюсь к датчику…");
#if LINK_WIFI
    WiFi.softAPdisconnect(true);
    WiFi.mode(WIFI_OFF);
    delay(500);
#endif
    paused = true;
    for (int i = 0; i < 300 && linkBusy; i++) delay(50);   // дождаться попытки задачи связи
    delay(300);
    xSemaphoreTake(targetMutex, portMAX_DELAY);
    String mac = targetMac.length() ? targetMac : learnedMac;
    xSemaphoreGive(targetMutex);
    if (mac.length() == 0) mac = "00:21:13:01:84:65";
    bool ok = connectMac(mac);
    sendLine(String("@bttest: ") + (ok ? "ПОДКЛЮЧИЛСЯ без Wi-Fi" : "не подключился и без Wi-Fi"));
    delay(3000);
    ESP.restart();
  } else if (lc == "@disconnect" || lc.startsWith("@disconnect ")) {
    String arg = cmd.substring(11);
    if (!allowSharedChange(arg)) return;
    paused = true;
    disconnectRequested = true;
    sendLine("@state paused " + targetLabel());
  } else if (lc == "@forget" || lc.startsWith("@forget ")) {
    String arg = cmd.substring(7);
    if (!allowSharedChange(arg)) return;
    setTarget("", DEFAULT_SENSOR_NAME);
    paused = false;
    disconnectRequested = true;
    connectNow = true;
    sendLine("@ok target " + targetLabel());
    reportState();
  } else if (lc == "@pult" || lc.startsWith("@pult ")) {
    String a = cmd.substring(5); a.trim();
    if (a.length() > 0 && !operatorOnly("управление пультом")) return;   // состояние — всем, команды — оператору
    pultCommand(a);
  } else if (lc == "@share" || lc.startsWith("@share ")) {
    // Оператор публикует адрес своей тренировки (http://…/session.json?k=…); пусто — снять.
    if (curPhone >= 0 && curPhone != operatorPhone) { reply("@err публиковать тренировку может только оператор"); return; }
    String u = cmd.substring(6); u.trim();
    if (u.length() > 200 || (u.length() > 0 && !u.startsWith("http://"))) { reply("@err @share http://адрес"); return; }
    if (u != shareUrl) {
      shareUrl = u;
      // Уже подключённым наблюдателям — сразу.
      for (int i = 0; i < MAX_PHONES; i++)
        if (phones[i].on && phones[i].authed && i != curPhone) sendTo(i, "@ok share " + (u.length() ? u : String("-")));
    }
    reply("@ok shared");
  } else if (lc == "@bat") {
    reply(batteryLine());
  } else if (lc == "@ping") {
    reply("@pong");
  } else if (lc.startsWith("@t ") && trusted) {
    // Пробы настроек радио — только с компьютера по USB. Раньше их принимал и любой телефон в сети моста:
    // одной командой можно было сбить мощность, протокол или режим эфира до перезагрузки.
    String a = lc.substring(3); a.trim();
    int sp = a.indexOf(' ');
    String k = sp > 0 ? a.substring(0, sp) : a;
    int v = sp > 0 ? a.substring(sp + 1).toInt() : 0;
    String vs = sp > 0 ? a.substring(sp + 1) : String("");
    if (k == "lag") {
      Serial.println("Проба: сейчас " + String(millis()) + " мс, самая длинная пауза цикла " + String(loopMaxGap) + " мс (" + String((millis() - loopMaxAt) / 1000) + " с назад)");
      loopMaxGap = 0;
    } else if (k == "stat") {
      String r = "Проба: обрывов " + String(testDrops) + ", сейчас " +
                 (testLinkedAt ? "на связи " + String((millis() - testLinkedAt) / 1000.0, 0) + " с" : String("нет связи")) + ", прошлые:";
      for (int i = 0; i < testRunsN; i++) r += " " + String(testRuns[i], 0);
      Serial.println(r);
    } else if (k == "reset") {
      testDrops = 0; testRunsN = 0; Serial.println("Проба: счётчик сброшен");
    } else if (k == "coex") {
      testCoex = vs == "bt" ? 0 : vs == "bal" ? 1 : vs == "wifi" ? 2 : -1;
      if (testCoex >= 0) esp_coex_preference_set(testCoex == 0 ? ESP_COEX_PREFER_BT : testCoex == 1 ? ESP_COEX_PREFER_BALANCE : ESP_COEX_PREFER_WIFI);
      Serial.println("Проба: coex " + String(testCoex));
    } else if (k == "btpwr") {
      esp_err_t e = esp_bredr_tx_power_set(ESP_PWR_LVL_P3, ESP_PWR_LVL_P9);
      esp_power_level_t mn, mx; esp_bredr_tx_power_get(&mn, &mx);
      Serial.println("Проба: мощность Bluetooth " + String((int)mn) + ".." + String((int)mx) + " err " + String((int)e));
    } else if (k == "wpwr") {
      esp_err_t e = esp_wifi_set_max_tx_power((int8_t)v);
      Serial.println("Проба: мощность Wi-Fi " + String(v) + " (x0.25 дБм) err " + String((int)e));
    } else if (k == "beacon") {
      wifi_config_t apc;
      esp_wifi_get_config(WIFI_IF_AP, &apc);
      apc.ap.beacon_interval = v;
      esp_err_t e = esp_wifi_set_config(WIFI_IF_AP, &apc);
      Serial.println("Проба: маяк " + String(v) + " мс err " + String((int)e));
    } else if (k == "proto") {
      uint8_t pr = vs == "b" ? WIFI_PROTOCOL_11B : vs == "bg" ? (WIFI_PROTOCOL_11B | WIFI_PROTOCOL_11G) : (WIFI_PROTOCOL_11B | WIFI_PROTOCOL_11G | WIFI_PROTOCOL_11N);
      esp_err_t e = esp_wifi_set_protocol(WIFI_IF_AP, pr);
      Serial.println("Проба: протокол " + vs + " err " + String((int)e));
    } else if (k == "probe") {
      esp_err_t e = esp_wifi_set_event_mask(v ? WIFI_EVENT_MASK_NONE : WIFI_EVENT_MASK_AP_PROBEREQRECVED);
      Serial.println("Проба: события поиска сети " + String(v) + " err " + String((int)e));
    } else if (k == "qos") {
      BTAddress ad(targetMac);
      esp_err_t e = esp_bt_gap_set_qos(*ad.getNative(), (uint32_t)v);
      Serial.println("Проба: qos t_poll " + String(v) + " err " + String((int)e));
    } else if (k == "heap") {
      Serial.println("Проба: память " + String(ESP.getFreeHeap()) + ", мин " + String(ESP.getMinFreeHeap()));
    } else Serial.println("Проба: stat|reset|coex bt/bal/wifi/auto|btpwr|wpwr N|beacon N|proto b/bg/bgn|probe 0/1|qos N|heap");
  } else if (lc.startsWith("@wifitest") && trusted) {
    // Тоже только по USB: команда выключает Wi-Fi моста, и включить его обратно с телефона уже нельзя.
#if LINK_WIFI
    wifiTestOff = lc.indexOf("off") > 0;
    if (wifiTestOff) esp_wifi_stop(); else esp_wifi_start();
    Serial.println(wifiTestOff ? "Проба: Wi-Fi выключен до команды @wifitest on" : "Проба: Wi-Fi включён");
#endif
  } else if (lc.startsWith("@wifi")) {
#if LINK_WIFI
    String arg = cmd.substring(5);
    arg.trim();
    String la = arg;
    la.toLowerCase();
    if (arg.length() == 0 || la == "info") {
      reply("@wifi " + wifiInfo());
    } else if (!operatorOnly("смена настроек сети")) {
      return;
    } else if ((la.startsWith("single") || la.startsWith("sta ") || la == "ap" || la.startsWith("appass ")) &&
               !ownerOnly("смена настроек сети")) {
      return;
    } else if (la.startsWith("single")) {
      // Одно устройство в сети моста: @wifi single on | off | forget (забыть устройство-хозяина)
      singleDevice = la.indexOf("off") < 0;
      prefs.putBool("single", singleDevice);
      if (la.indexOf("forget") >= 0) { ownerKnown = false; prefs.remove("owner"); }
      reply(String("@ok wifi single ") + (singleDevice ? "on" : "off") + (ownerKnown ? " owner " + macStr(ownerMac) : " owner -"));
    } else if (la.startsWith("sta ") || la == "ap" || la.startsWith("appass ")) {
      // Смена сети рвёт всех — при 2+ телефонах нужен force в конце.
      if (!allowSharedChange(arg)) return;
      la = arg; la.toLowerCase();
      if (la.startsWith("sta ")) {
        String rest = arg.substring(4);
        int sep = rest.indexOf(';');
        String ssid = sep >= 0 ? rest.substring(0, sep) : rest;
        String pass = sep >= 0 ? rest.substring(sep + 1) : String("");
        ssid.trim();
        if (ssid.length() == 0) { reply("@err укажите сеть: @wifi sta Имя_сети;пароль"); return; }
        prefs.putString("stassid", ssid);
        prefs.putString("stapass", pass);
        sendLine("@ok wifi sta " + ssid + ", перезагрузка");
        delay(500);
        ESP.restart();
      } else if (la == "ap") {
        prefs.remove("stassid");
        prefs.remove("stapass");
        sendLine("@ok wifi ap, перезагрузка");
        delay(500);
        ESP.restart();
      } else if (la.startsWith("appass ")) {
        String pass = arg.substring(7);
        pass.trim();
        if (pass.length() < 8) { reply("@err пароль сети — не короче 8 символов"); return; }
        prefs.putString("appass", pass);
        sendLine("@ok пароль сети изменён, перезагрузка");
        delay(500);
        ESP.restart();
      }
    } else {
      reply("@err команды: @wifi | @wifi sta сеть;пароль | @wifi ap | @wifi appass пароль");
    }
#else
    reply("@err в этой прошивке Wi-Fi выключен (LINK_WIFI 0)");
#endif
  } else if (lc.startsWith("@time")) {
    String arg = cmd.substring(5);
    arg.trim();
    long long t = strtoll(arg.c_str(), nullptr, 10);
    if (t > 1600000000000LL) {
      epochBaseMs = (int64_t)t - (int64_t)millis();
      timeSet = true;
      reply("@ok time");
    } else {
      reply("@err неверное время");
    }
  } else if (lc.startsWith("@loginfo")) {
    reply("@loginfo " + String(logSeq) + " " + String((unsigned long)(logReady ? LittleFS.usedBytes() : 0)) +
          " " + String((unsigned long)(logReady ? LittleFS.totalBytes() : 0)) + " " + bridgeId());
  } else if (lc.startsWith("@logclear")) {
    String arg = cmd.substring(9);
    if (!allowSharedChange(arg)) return;
    LittleFS.remove(LOG_FILE);
    LittleFS.remove(LOG_OLD);
    sendLine("@ok журнал очищен");
  } else if (lc.startsWith("@log")) {
    String arg = cmd.substring(4);
    arg.trim();
    if (!logReady) {
      reply("@err журнал недоступен: выберите Partition Scheme «Huge APP» и прошейте заново");
      reply("@log done 0 0");
    } else {
      startLog(curPhone, strtoul(arg.c_str(), nullptr, 10));
    }
  } else if (lc == "@linkreset" || lc.startsWith("@linkreset ")) {
    String arg = cmd.substring(10);
    if (!allowSharedChange(arg)) return;
#if SENSOR_UART
    uartCmd("reset");
    sendLine("@ok плата датчика перезапускается");
#else
    reply("@err команда только для моста на двух платах");
#endif
  } else if (lc == "@ver") {
    reply(String("@ok ver ") + FW_VERSION + " " + FW_DATE + (SENSOR_UART ? " две платы" : " одна плата"));
  } else if (lc == "@diag") {
    reply(diagLine());
  } else if (lc == "@help") {
    reply("@help @scan | @connect | @disconnect | @linkreset | @status | @forget | @auth | @setpass | @admin <сист. пароль> <команда> | @setadmin (USB) | @operator [force] | @log | @loginfo | @logclear | @ping | @bat | @wifi | @pult [pair|forget] | @ver | @diag | @factory force  (2+ тел.: force; #-команды — оператор)");
  } else if (lc == "@factory" || lc.startsWith("@factory ")) {
    String arg = cmd.substring(8);
    arg.trim();
    if (!operatorOnly("сброс моста")) return;
    if (!ownerOnly("сброс моста")) return;
    if (!arg.equalsIgnoreCase("force") && !arg.equalsIgnoreCase("force force")) {
      reply("@err для сброса: @factory force (пароль моста, SoftAP, STA, пульт; журнал не трогаем)");
      return;
    }
    // При 2+ телефонах сброс оборвёт чужую гонку — как у @disconnect, нужен второй « force».
    if (authedCount() > 1 && !arg.equalsIgnoreCase("force force")) {
      reply("@err на мосту " + String(authedCount()) + " телефонов — сброс оборвёт их гонку: @factory force force");
      return;
    }
    // Сброс настроек без полной перепрошивки. Журнал результатов оставляем.
    prefs.remove("pass");
    prefs.remove("appass");
    prefs.remove("stassid");
    prefs.remove("stapass");
    prefs.remove("pultmac");
    prefs.remove("mac");
    prefs.remove("name");
    prefs.remove("lmac");
    prefs.remove("apRnd");
    password = BRIDGE_PASS_DEFAULT;
    passwordSet = true;
    operatorPhone = -1;
    reply("@ok factory — перезагрузка");
    delay(200);
    ESP.restart();
  } else {
    reply("@err неизвестная команда моста: " + cmd);
  }
}

// Строка от телефона i: команда моста («@…») или команда датчику.
void handlePhoneLine(int i, String raw) {
  String t = raw;
  t.trim();
  if (t.length() == 0) return;
  curPhone = i;
  if (t[0] == '@') {
    handleCommand(t, false);
  } else if (!phones[i].authed) {
    sendTo(i, "@auth required");
  } else if (!isOperator(i)) {
    sendTo(i, "@err команды датчику только у оператора — @operator force");
  } else if (btLinked()) {
    String err;
    // Разовый запрос (заряд, версия, настройки, дата и время) чужую команду не перебивает, но и канал не занимает.
    bool service = isServiceCommand(t);
    if (service ? sensorChannelBusy(i, &err) : !takeSensorChannel(i, &err)) {
      sendTo(i, err);
      curPhone = -1;   // раньше здесь оставался номер телефона, и ответ на следующую команду по USB уходил ему
      return;
    }
    if (service) serviceCmdAt = millis();
    if (t.startsWith("#n")) lastAthlete = t.substring(2).toInt();
    // Всегда CRLF: ending «none» в приложении иначе ломает команды датчику.
    sppWrite(t + "\r\n");
  } else {
    sendTo(i, "@err датчик не подключён к мосту");
  }
  curPhone = -1;
}

// Постоянный номер платы (MAC): приложение помнит, до какой записи журнала догрузило, отдельно для каждого моста.
// Формат «24:0A:C4:12:34:56» — как у прежней прошивки, чтобы приложение узнало тот же мост.
String bridgeId() {
  uint64_t mac = ESP.getEfuseMac();
  char s[18];
  snprintf(s, sizeof(s), "%02X:%02X:%02X:%02X:%02X:%02X",
           (uint8_t)(mac), (uint8_t)(mac >> 8), (uint8_t)(mac >> 16),
           (uint8_t)(mac >> 24), (uint8_t)(mac >> 32), (uint8_t)(mac >> 40));
  return String(s);
}

// «@bat 3950mV [charging]» или «@bat none» (делителя нет, питание от USB).
String batteryLine() {
  if (BAT_PIN < 0) return "@bat none";
  uint32_t sum = 0, lo = 0xFFFFFFFF, hi = 0;
  for (int i = 0; i < 8; i++) {
    uint32_t v = analogReadMilliVolts(BAT_PIN);
    sum += v;
    if (v < lo) lo = v;
    if (v > hi) hi = v;
  }
  // Неподключённый вход «плавает»: большой разброс или напряжение ниже живого аккумулятора — делителя нет.
  if ((hi - lo) * BAT_DIVIDER > 300) return "@bat none";
  uint32_t mv = (uint32_t)(sum / 8 * BAT_DIVIDER);
  if (mv < 2500 || mv > 4500) return "@bat none";
  bool charging = CHG_PIN >= 0 && digitalRead(CHG_PIN) == LOW;
  return "@bat " + String(mv) + "mV" + (charging ? " charging" : "");
}

// ---------- Светодиоды на корпусе ----------
// МОСТ: горит, раз в 2 с моргает — работает и телефон подключён; короткая вспышка раз в 2 с — работает, телефона нет;
//       не горит или горит без моргания — мост выключен или завис.
// ДАТЧИК: горит — датчик на связи; часто мигает — ищет; редко мигает — поиск остановлен (@disconnect).
// ОШИБКА: горит — плата датчика не отвечает; мигает — аккумулятор разряжен; две вспышки — журнал недоступен.
void ledLoop() {
  static unsigned long last = 0, batAt = 0;
  static bool batLow = false;
  unsigned long now = millis();
  if (now - last < 20) return;
  last = now;
  if (batAt == 0 || now - batAt > 10000) {
    batAt = now | 1;
    String b = batteryLine();                        // «@bat 3950mV [charging]»
    int mv = b.substring(5).toInt();
    batLow = mv > 0 && mv < BAT_WARN_MV && b.indexOf("charging") < 0;
  }
  bool beat = now % 2000 < 100;
  digitalWrite(PIN_LED_OK, anyAuthed() ? !beat : beat);
  bool alive = true;
#if SENSOR_UART
  alive = uartAlive();
#endif
  bool sensor = btLinked() || (alive && (paused ? now % 2000 < 1000 : now % 400 < 200));
  digitalWrite(PIN_LED_SENSOR, sensor);
  unsigned long p = now % 2000;
  digitalWrite(PIN_LED_ERR, !alive || (batLow ? now % 1000 < 500 : (!logReady && (p < 120 || (p > 300 && p < 420)))));
}

// Пароли в эхо монитора порта не показываем.
String maskSecret(const String& cmd) {
  String lc = cmd;
  lc.toLowerCase();
  const char* keys[] = {"@auth ", "@setpass ", "@setadmin ", "@admin "};
  for (const char* k : keys) if (lc.startsWith(k)) return cmd.substring(0, strlen(k)) + "****";
  return cmd;
}

// ---------- Команды из монитора порта (USB, 115200) ----------
// «@…» — команды моста, «#…» — команды датчику. Удобно проверить мост без телефона.
String usbLine;
void usbLoop() {
  while (Serial.available()) {
    char c = (char)Serial.read();
    if (c == '\r' || c == '\n') {
      String cmd = usbLine;
      usbLine = "";
      cmd.trim();
      if (cmd.length() == 0) continue;
      Serial.println("> " + maskSecret(cmd) + "   [" + String(millis()) + " мс]");
      curPhone = -1;     // команда с компьютера: отвечаем в монитор порта, а не телефону
      if (cmd[0] == '@') {
        handleCommand(cmd, true);
      } else if (btLinked()) {
        String err;
        bool service = isServiceCommand(cmd);
        if (service ? sensorChannelBusy(SENSOR_OWNER_USB, &err) : !takeSensorChannel(SENSOR_OWNER_USB, &err)) {
          Serial.println(err);
          continue;
        }
        if (service) serviceCmdAt = millis();
        if (cmd.startsWith("#n")) lastAthlete = cmd.substring(2).toInt();
        sppWrite(cmd + "\r\n");
      } else {
        Serial.println("@err датчик не подключён к мосту");
      }
    } else if (usbLine.length() < 230) {
      usbLine += c;
    }
  }
}

// ---------- setup / loop ----------
void setup() {
  Serial.begin(115200);
#if SENSOR_UART
  // Bluetooth этой плате не нужен совсем — отдаём его память системе.
  esp_bt_controller_mem_release(ESP_BT_MODE_BTDM);
  Serial2.setRxBufferSize(2048);
  Serial2.begin(115200, SERIAL_8N1, UART_RX_PIN, UART_TX_PIN);
#endif
  pinMode(LED_PIN, OUTPUT);
  digitalWrite(LED_PIN, LOW);
  // Проверка ламп: при включении все три горят, пока мост загружается.
  for (int p : {PIN_LED_OK, PIN_LED_SENSOR, PIN_LED_ERR}) { pinMode(p, OUTPUT); digitalWrite(p, HIGH); }

  inbox = xQueueCreate(32, sizeof(Packet));
  txMutex = xSemaphoreCreateMutex();
  targetMutex = xSemaphoreCreateMutex();
  sppMutex = xSemaphoreCreateMutex();

  prefs.begin("bridge", false);
  targetMac = prefs.getString("mac", "");
  targetName = prefs.getString("name", DEFAULT_SENSOR_NAME);
  if (targetMac.length() == 0 && targetName.length() == 0) targetName = DEFAULT_SENSOR_NAME;
  if (targetMac.length() == 0) learnedMac = prefs.getString("lmac", "");
  if (BAT_PIN >= 0) analogSetPinAttenuation(BAT_PIN, ADC_11db);
  password = prefs.isKey("pass") ? prefs.getString("pass", "") : String(BRIDGE_PASS_DEFAULT);
  passwordSet = password.length() > 0;
  adminPass = prefs.getString("admin", "");
  adminSet = adminPass.length() > 0;
  logSeq = prefs.getUInt("seq", 0);
  bootId = prefs.getUInt("boot", 0) + 1;
  prefs.putUInt("boot", bootId);

  // Журнал результатов во флеш-памяти (раздел SPIFFS схемы «Huge APP»).
  // Сначала пробуем открыть как есть. Раньше нечитаемая память размечалась заново молча — журнал пропадал,
  // и никто об этом не узнавал. Теперь разметка считается (@diag: fmt N), а о потере записей мост скажет телефону.
  logReady = LittleFS.begin(false);
  if (!logReady) {
    logReady = LittleFS.begin(true);
    if (logReady) {
      prefs.putUInt("fmt", prefs.getUInt("fmt", 0) + 1);
      logWasFormatted = logSeq > 0;     // на новой плате (записей ещё не было) это обычная первая разметка
      Serial.println(logWasFormatted ? "Журнал: память не читалась и размечена заново — прежние записи потеряны"
                                     : "Журнал: память размечена (первое включение)");
    }
  }

  // Classic-сторона (к HC-06), режим master — как в рабочей прошивке: сначала BT, потом Wi-Fi.
  // Включать Bluetooth позже, когда Wi-Fi уже работает, нельзя: при подключении к датчику
  // мост падает в библиотеке (assert vQueueDelete). Датчик же ищем, только когда в сети моста есть телефон.
  btBegin();
#if LINK_WIFI
  wifiStart();
  pultBegin();     // выносной стартовый пульт (вкладка PultLink)
#endif

#if LINK_BLE
  // BLE после Wi-Fi SoftAP (одновременный BLE+SoftAP на ESP32 часто гасит сеть).
  BLEDevice::init(BRIDGE_NAME);
  BLEDevice::setPower(ESP_PWR_LVL_P9);
  bleServer = BLEDevice::createServer();
  bleServer->setCallbacks(new ServerCallbacks());
  BLEService* service = bleServer->createService(SERVICE_UUID);
  txChar = service->createCharacteristic(TX_UUID, BLECharacteristic::PROPERTY_NOTIFY);
  txChar->addDescriptor(new BLE2902());
  BLECharacteristic* rxChar = service->createCharacteristic(
      RX_UUID, BLECharacteristic::PROPERTY_WRITE | BLECharacteristic::PROPERTY_WRITE_NR);
  rxChar->setCallbacks(new RxCallbacks());
  service->start();
  BLEAdvertising* adv = BLEDevice::getAdvertising();
  adv->addServiceUUID(SERVICE_UUID);
  adv->setScanResponse(true);
  BLEDevice::startAdvertising();
#endif

#if SENSOR_UART
  // Главный цикл или задача связи не отзываются 30 с — плата перезапускается сама. Обычные паузы короче:
  // самая долгая — до 10 с, пока сетевой стек пишет «зависшему» телефону.
  esp_task_wdt_init(30, true);
#endif
  xTaskCreatePinnedToCore(linkTask, "link", 8192, nullptr, 1, nullptr, 0);

  Serial.println(String("FotoFinishBridge ") + FW_VERSION + " от " + FW_DATE + (SENSOR_UART ? " (две платы)" : " (одна плата)") +
                 " запущен. Цель: " + targetLabel() + (passwordSet ? " (пароль включён)" : " (без пароля)"));
  Serial.println(String("Причина перезагрузки: ") + resetReasonText());
  Serial.println(logReady ? "Журнал результатов: записей " + String(logSeq) + ", занято " +
                                String((unsigned long)LittleFS.usedBytes()) + " из " + String((unsigned long)LittleFS.totalBytes()) + " байт"
                          : "Журнал результатов недоступен (нужна схема разделов Huge APP)");
  Serial.println("Мост " + bridgeId() + ", свободно памяти: " + String(ESP.getFreeHeap()) + " байт" +
                 (LINK_WIFI ? ", Wi-Fi" : "") + (LINK_BLE ? ", Bluetooth LE" : ""));
#if SENSOR_UART
  enableLoopWDT();
#endif
}

#if SENSOR_UART
// ---------- Приём от платы связи с датчиком ----------
// Каждая строка начинается с пометки: H — состояние (раз в секунду), S — строка датчика целиком,
// B / D / N — поиск (начат / устройство / закончен), E / O — ошибка и сообщение для приложения, M — в журнал USB.
String uartIn;
void uartFrame(const String& f) {
  if (f.length() == 0) return;
  uartSeenAt = millis();
  char k = f[0];
  String p = f.substring(1);
  switch (k) {
    case 'H': uartState = p.toInt(); break;
    case 'S': sensorLine = p; sensorLineAt = millis(); sensorLineDone(); break;
    case 'B': sendLine("@scan start"); break;
    case 'D': sendLine("@dev " + p); break;
    case 'N': sendLine("@scan done " + p); break;
    case 'E': sendLine("@err " + p); break;
    case 'O': sendLine("@ok " + p); break;
    case 'M': Serial.println("[плата датчика] " + p); break;
    case 'R':   // вторая плата включилась: причина перезагрузки
      sensorBoots++;
      sensorReset = p;
      if (p == "зависание" || p == "сбой" || p == "просадка_питания") sendLine("@warn плата датчика перезагружалась: " + p);
      break;
    default: break;
  }
}
void uartLoop() {
  int budget = 600;
  while (Serial2.available() && budget-- > 0) {
    char ch = (char)Serial2.read();
    if (ch == '\n') { uartFrame(uartIn); uartIn = ""; }
    else if (ch != '\r') { uartIn += ch; if (uartIn.length() > 480) uartIn = ""; }
  }
  static int was = -1;
  int now = uartAlive() ? 1 : 0;
  if (now != was) {
    Serial.println(now ? "Плата связи с датчиком: на проводе, отвечает" : "Плата связи с датчиком: НЕ отвечает (провода GPIO16/17/GND, питание)");
    if (!now && was == 1) sendLine("@warn плата связи с датчиком не отвечает");
    was = now;
  }
}
#endif

// Самая длинная пауза между проходами главного цикла (мс) — видно, «подвисал» ли мост. Команда @t lag.

void loop() {
  { unsigned long nowMs = millis();
    if (loopLast && nowMs - loopLast > loopMaxGap) { loopMaxGap = nowMs - loopLast; loopMaxAt = nowMs; }
    loopLast = nowMs; }
  // 0. Bluetooth к датчику включаем здесь, по просьбе задачи связи (см. btBegin)
  if (btWanted && !btReady) btBegin();
#if LINK_WIFI
  singleDeviceTick();
  operatorRequestTick();
  operatorHoldTick();
#endif

  // 1. Команды от iPhone по BLE (по Wi-Fi их читает wifiLoop)
  Packet p;
  while (xQueueReceive(inbox, &p, 0) == pdTRUE) {
    if (BLE_SLOT >= 0 && phones[BLE_SLOT].on) phoneBytes(BLE_SLOT, p.data, p.len);
  }
#if LINK_BLE
  if (phones[BLE_SLOT].on) phoneTail(BLE_SLOT);
#endif
  if (inboxOverflow) {
    inboxOverflow = false;
    sendLine("@err слишком много команд подряд, часть потеряна");
  }
  usbLoop();
#if SENSOR_UART
  // Память кончилась и за 30 с не освободилась: сеть в таком состоянии молча перестаёт отвечать.
  // Перезапуск занимает несколько секунд, результаты целы в журнале.
  { static unsigned long memAt = 0; static int memLow = 0;
    if (millis() - memAt > 5000) {
      memAt = millis();
      memLow = ESP.getMaxAllocHeap() < 6000 ? memLow + 1 : 0;
      if (memLow >= 6) {
        sendLine("@warn мосту не хватает памяти — перезапускаюсь, результаты целы в журнале");
        delay(300);
        ESP.restart();
      }
    } }
#endif

  // 2. Данные от датчика: телефонам, в журнал и пульту — только целыми строками,
  //    чтобы служебная строка моста никогда не разрезала результат.
#if SENSOR_UART
  uartLoop();
#endif
  int budget = 256;
  while (!SENSOR_UART && btReady && SerialBT.available() && budget-- > 0) {
    char ch = (char)SerialBT.read();
    if (ch == '\r' || ch == '\n') {
      if (sensorLine.length()) sensorLineDone();
    } else {
      if (ch == '\t') ch = ' ';
      // Случайные управляющие байты (помеха в эфире) в строку не берём: нулевой байт обрывал её в журнале.
      if ((unsigned char)ch >= 0x20) sensorLine += ch;
      if (sensorLine.length() >= 400) sensorLineDone();
    }
    sensorLineAt = millis();
  }
  // Датчик может не присылать перевод строки — отдаём хвост после паузы
  if (sensorLine.length() && millis() - sensorLineAt > 600) sensorLineDone();

  // 3. Сообщить о смене состояния связи с датчиком
  static int lastState = -1;
  bool sppNow = btLinked();
  int stateNow = sppNow ? 2 : (paused ? 1 : 0);
  static unsigned long linkedAt = 0;
  if (stateNow != lastState) {
    if (sppNow) { linkedAt = millis(); testLinkedAt = linkedAt ? linkedAt : 1; }
    else if (lastState == 2) {
      testDrops++;
      if (testRunsN == 12) { for (int i = 1; i < 12; i++) testRuns[i - 1] = testRuns[i]; testRunsN = 11; }
      testRuns[testRunsN++] = (millis() - linkedAt) / 1000.0;
      testLinkedAt = 0;
    }
    if (!sppNow && lastState == 2) Serial.println("Датчик: связь потеряна через " + String((millis() - linkedAt) / 1000.0, 1) + " с после подключения" +
                                            (disconnectRequested || paused ? " (по команде)" : ""));
#if LINK_WIFI
    // Датчик на связи — эфир в первую очередь Bluetooth: иначе при двух телефонах в сети Wi-Fi
    // вытесняет Bluetooth и связь с датчиком рвётся. Пока датчика нет — поровну, чтобы поиск
    // датчика не глушил сеть. Меняем один раз на смену состояния (не в цикле).
#if !SENSOR_UART
    if (testCoex < 0) esp_coex_preference_set(sppNow ? ESP_COEX_PREFER_BT : ESP_COEX_PREFER_BALANCE);
    Serial.println(sppNow ? "Эфир: приоритет Bluetooth (датчик на связи)" : "Эфир: поровну Wi-Fi и Bluetooth");
#else
    Serial.println(sppNow ? "Датчик: на связи (через плату связи)" : "Датчик: нет связи");
#endif
#endif
    lastState = stateNow;
    reportState();
  }

#if LINK_WIFI
  // 4. Телефон по Wi-Fi: приём подключения и команд; выносной пульт
  wifiLoop();
  pultLoop();
#endif
#if LINK_BLE
  // 4. Реклама BLE после отключения iPhone
  if (bleNeedsAdvertise) {
    bleNeedsAdvertise = false;
    delay(300);
    BLEDevice::startAdvertising();
  }
#endif
  logPump();
  for (int i = 0; i < MAX_PHONES; i++) {
    if (!phones[i].on) continue;
    // Сообщить телефону состояние через 0,5 с после подключения (успеет подписаться на уведомления)
    if (phones[i].greet && millis() - phones[i].connectedAt > 500) {
      phones[i].greet = false;
      curPhone = i;
      if (!phones[i].authed) {
        // До ввода пароля телефон узнаёт только то, что пароль нужен (раньше ему уходили ещё состояние
        // и адрес датчика). Состояние он получит вместе с «@auth ok».
        sendTo(i, "@auth required");
      } else {
        sendTo(i, stateLine());   // только вошедшему: остальные телефоны состояние уже знают
        // Без @setpass телефон сразу authed. Роль берём только если оператора ещё нет
        // (не перехватываем живого оператора; после drop — первый reconnect / @operator).
        if (mayTakeOperator(i)) { operatorPhone = i; operatorLostAt = 0; }
        sendTo(i, (operatorPhone == i) ? "@ok operator" : "@ok observer");
        broadcastPhones();
        greetNotices(i);
      }
      curPhone = -1;
    }
    // Чужой телефон без пароля не должен занимать мост
    if (!phones[i].authed && millis() - phones[i].connectedAt > AUTH_TIMEOUT_MS) {
      sendTo(i, "@err пароль не введён, отключаю");
      dropPhone(i);
    }
  }

  ledLoop();
  // 5. Светодиод платы: горит — датчик подключён, мигает — ищет
  if (sppNow) {
    digitalWrite(LED_PIN, HIGH);
  } else if (millis() - lastBlink > (paused ? 1000 : 300)) {
    lastBlink = millis();
    digitalWrite(LED_PIN, !digitalRead(LED_PIN));
  }

  delay(2);
}
