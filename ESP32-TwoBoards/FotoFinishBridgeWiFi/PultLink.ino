// ---------- Выносной стартовый пульт (ESP-NOW) ----------
// Отдельная вкладка скетча моста. Пульт FotoFinishPult связывается с мостом по радио ESP-NOW
// на канале сети моста (режим Long Range — до 200 м с внешними антеннами).
//   пульт → мост:  «H…» поиск, «P<мВ>,<заряд>» пинг, «D<seq>C<команда>» команда датчику,
//                  «D<seq>E<событие>» событие для приложения (уходит телефону как «@pult <событие>»)
//   мост → пульт:  «h…» ответ, «p<датчик>,<телефон>» ответ на пинг,
//                  «D<seq>L<строка>» строка датчика, «D<seq>U<команда>» команда из приложения (@pult …)
//   подтверждение «K<seq>» — на каждое «D»; «D» уходят по одному, строго по порядку.
// Работает только в прошивке с Wi-Fi (LINK_WIFI 1).

#if LINK_WIFI
#include <esp_now.h>
#include <esp_wifi.h>

#define PULT_LR 1   // 1 — Long Range; так же должен быть собран пульт

struct PultPacket { uint8_t mac[6]; int len; uint8_t data[250]; };
QueueHandle_t pultRx = nullptr;
bool pultReady = false;
uint8_t pultMac[6];
bool pultKnown = false, pultOnline = false;
uint32_t pultLastSeen = 0;
int pultMv = 0; bool pultCharging = false;
uint16_t pultTxSeq = 1;
wifi_interface_t pultIf = WIFI_IF_AP;
// Сообщения уходят строго по порядку: следующее — после подтверждения предыдущего
// (иначе запоздавший «Z» затрёт интервалы, присланные после него).
struct PultPending { bool used; uint16_t seq; uint32_t order; uint8_t len; uint8_t data[240]; uint8_t tries; uint32_t last; };
PultPending pultPending[16];
uint32_t pultOrder = 0;
static const uint8_t PULT_MAX_TRIES = 40;   // ≈12 с повторов, потом — «@pult lost …» в приложение
// Помним 96 последних номеров сообщений пульта (столько он хранит неподтверждённых): с 24 после долгого обрыва
// повтор старого события не узнавался, и приложение получало второй финиш (стенд прошивок 08.12.2026).
static const int PULT_SEEN = 96;
uint16_t pultSeen[PULT_SEEN]; int pultSeenPos = 0;
unsigned long pultPairUntil = 0;      // до этого момента мост примет новый пульт (@pult pair)
unsigned long pultForeignToldAt = 0;  // когда последний раз сообщали о чужом пульте
static const uint8_t PULT_BCAST[6] = {0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF};

void pultOnRecv(const uint8_t* mac, const uint8_t* data, int len) {
  if (len <= 0 || len > 250 || !pultRx) return;
  PultPacket p;
  memcpy(p.mac, mac, 6);
  p.len = len;
  memcpy(p.data, data, len);
  xQueueSend(pultRx, &p, 0);
}

void pultAddPeer(const uint8_t* mac) {
  if (esp_now_is_peer_exist(mac)) esp_now_del_peer(mac);
  esp_now_peer_info_t peer;
  memset(&peer, 0, sizeof(peer));
  memcpy(peer.peer_addr, mac, 6);
  peer.channel = 0;
  peer.ifidx = pultIf;
  peer.encrypt = false;
  esp_now_add_peer(&peer);
}

void pultRaw(const uint8_t* mac, const String& s) {
  esp_now_send(mac, (const uint8_t*)s.c_str(), s.length());
}

void pultBegin() {
  // Нумерация с случайного места: после перезагрузки моста пульт не примет новые сообщения за старые повторы.
  pultTxSeq = (uint16_t)(esp_random() & 0xFFFF);
  if (pultTxSeq == 0) pultTxSeq = 1;
  pultIf = wifiStation ? WIFI_IF_STA : WIFI_IF_AP;
  // WIFI_PROTOCOL_LR на точке доступа моста делает сеть «SplitTimeSBL» невидимой для iPhone, iPad и Mac.
  // Поэтому Long Range — только когда мост подключён к роутеру (STA); своя сеть моста — обычный b/g/n.
  uint8_t proto = WIFI_PROTOCOL_11B | WIFI_PROTOCOL_11G | WIFI_PROTOCOL_11N;
#if PULT_LR
  if (wifiStation) proto |= WIFI_PROTOCOL_LR;
#endif
  esp_wifi_set_protocol(pultIf, proto);
  if (esp_now_init() != ESP_OK) { Serial.println("Пульт: ESP-NOW не запустился"); return; }
#if PULT_LR
  if (wifiStation) esp_wifi_config_espnow_rate(pultIf, WIFI_PHY_RATE_LORA_500K);
#endif
  pultRx = xQueueCreate(24, sizeof(PultPacket));
  esp_now_register_recv_cb(pultOnRecv);
  pultAddPeer(PULT_BCAST);
  // Свой пульт, запомненный раньше (сброс: @pult forget или @factory force).
  if (prefs.getBytes("pultmac", pultMac, 6) == 6) {
    pultKnown = true;
    pultAddPeer(pultMac);
    Serial.println("Пульт: свой — " + macStr(pultMac));
  }
  pultReady = true;
  Serial.println(wifiStation ? "Пульт: ESP-NOW готов (Long Range, сеть роутера)" : "Пульт: ESP-NOW готов (b/g/n, своя сеть моста)");
}

bool pultSendReliable(const String& payload) {
  if (!pultReady || !pultKnown) return false;
  for (int i = 0; i < 16; i++) {
    if (pultPending[i].used) continue;
    char head[6];
    snprintf(head, sizeof(head), "D%04X", pultTxSeq);
    if (++pultTxSeq == 0) pultTxSeq = 1;    // 0 не используется: так пустые ячейки pultSeen не совпадут
    String msg = String(head) + payload;
    if (msg.length() > 240) msg = msg.substring(0, 240);
    pultPending[i].used = true;
    pultPending[i].seq = strtoul(head + 1, nullptr, 16);
    pultPending[i].order = pultOrder++;
    pultPending[i].len = msg.length();
    memcpy(pultPending[i].data, msg.c_str(), msg.length());
    pultPending[i].tries = 0;
    pultPending[i].last = 0;
    return true;
  }
  return false;
}

// Отправить (или повторить) самое старое неподтверждённое сообщение.
void pultPump() {
  int oldest = -1;
  for (int i = 0; i < 16; i++)
    if (pultPending[i].used && (oldest < 0 || pultPending[i].order < pultPending[oldest].order)) oldest = i;
  if (oldest < 0) return;
  PultPending& m = pultPending[oldest];
  uint32_t now = millis();
  if (m.tries > 0 && now - m.last < 300) return;
  if (m.tries >= PULT_MAX_TRIES) {
    String body;
    for (int k = 5; k < m.len; k++) body += (char)m.data[k];
    sendLine("@pult lost " + body);
    m.used = false;
    return;
  }
  m.tries++;
  m.last = now;
  esp_now_send(pultMac, m.data, m.len);
}

// Строка датчика → пульт (вызывается там же, где строка пишется в журнал).
// Пока пульт молчит, строка ждёт в очереди: потерянный «Start» сдвинул бы у пульта все номера.
void pultSendLine(const String& line) {
  // Пульт выключен больше минуты — его не ждём (иначе очередь забьётся строками).
  // Пульт запомнен, но с включения моста ещё ни разу не отозвался — тоже не ждём.
  if (!pultKnown || (!pultOnline && (pultLastSeen == 0 || millis() - pultLastSeen > 60000))) return;
  // Строки теста радиоканала (Rssi…, NO SIGNAL) пульту не нужны — только занимают эфир.
  String up = line; up.toUpperCase();
  if (up.indexOf("RSSI") >= 0 || up.indexOf("NO SIGNAL") >= 0) return;
  if (!pultSendReliable("L" + line)) sendLine("@pult lost L" + line);
}

bool pultSeenBefore(uint16_t seq) {
  for (int i = 0; i < PULT_SEEN; i++) if (pultSeen[i] == seq) return true;
  pultSeen[pultSeenPos] = seq;
  pultSeenPos = (pultSeenPos + 1) % PULT_SEEN;
  return false;
}

void pultHandle(const uint8_t* mac, const uint8_t* data, int len) {
  char type = (char)data[0];
  String body;
  for (int i = 1; i < len; i++) body += (char)data[i];

  if (type == 'H') {                                // пульт ищет мост
    if (!body.startsWith("FFPULT")) return;
    // Мост работает только со своим пультом (адрес запомнен при первом знакомстве). Раньше любой пульт,
    // приславший «FFPULT», становился «своим»: при двух комплектах на трассе чужой пульт перехватывал мост,
    // а его команды датчику шли без пароля моста. Новый пульт — только через «@pult pair» (окно 60 с).
    bool pairing = pultPairUntil != 0 && (long)(pultPairUntil - millis()) > 0;
    if (pultKnown && memcmp(pultMac, mac, 6) != 0 && !pairing) {
      if (pultForeignToldAt == 0 || millis() - pultForeignToldAt > 60000) {
        pultForeignToldAt = millis() | 1;
        sendLine("@warn рядом чужой пульт " + macStr(mac) + " — не подключаю; сменить пульт: @pult pair");
      }
      return;
    }
    if (!pultKnown || memcmp(pultMac, mac, 6) != 0) {
      prefs.putBytes("pultmac", mac, 6);
      sendLine("@ok pult paired " + macStr(mac));
    }
    pultPairUntil = 0;
    // Пульт ищет мост — значит, перезагрузился или терял связь: его нумерация могла начаться заново.
    memset(pultSeen, 0, sizeof(pultSeen));
    memcpy(pultMac, mac, 6);
    pultKnown = true;
    pultAddPeer(pultMac);
    pultRaw(pultMac, "hFFBRIDGE1");
    pultLastSeen = millis();
    return;
  }
  if (!pultKnown || memcmp(pultMac, mac, 6) != 0) return;
  pultLastSeen = millis();
  if (!pultOnline) { pultOnline = true; sendLine("@pult online"); }

  if (type == 'P') {                                // пинг: «мВ,заряд»
    int c = body.indexOf(',');
    pultMv = body.toInt();
    pultCharging = c > 0 && body.substring(c + 1).toInt() == 1;
    String r = String("p") + (btLinked() ? "1" : "0") + "," + (anyAuthed() ? "1" : "0");
    pultRaw(pultMac, r);
  } else if (type == 'K') {
    uint16_t seq = strtoul(body.c_str(), nullptr, 16);
    for (int i = 0; i < 16; i++) if (pultPending[i].used && pultPending[i].seq == seq) pultPending[i].used = false;
  } else if (type == 'D' && body.length() >= 5) {
    uint16_t seq = strtoul(body.substring(0, 4).c_str(), nullptr, 16);
    char ack[6];
    snprintf(ack, sizeof(ack), "K%04X", seq);
    pultRaw(pultMac, String(ack));
    if (pultSeenBefore(seq)) return;
    String payload = body.substring(4);
    if (payload.length() == 0) return;
    char kind = payload[0];
    payload = payload.substring(1);
    payload.trim();
    if (kind == 'C') {                              // команда датчику от пульта
      if (btLinked()) {
        String err;
        if (!takeSensorChannel(SENSOR_OWNER_PULT, &err)) {   // датчик занят телефоном — не шлём обе команды разом
          pultSendReliable("L" + err);
          sendLine("@warn " + err.substring(5));
          return;
        }
        if (isServiceCommand(payload)) serviceCmdAt = millis();
        if (payload.startsWith("#n")) lastAthlete = payload.substring(2).toInt();
        sppWrite(payload + "\r\n");
        sendLine("@pult cmd " + payload);
      } else {
        pultSendReliable("L@err датчик не подключён к мосту");
      }
    } else if (kind == 'E') {                       // событие пульта → приложение
      sendLine("@pult " + payload);
    }
  }
}

void pultLoop() {
  if (!pultReady) return;
  PultPacket p;
  while (xQueueReceive(pultRx, &p, 0) == pdTRUE) pultHandle(p.mac, p.data, p.len);
  uint32_t now = millis();
  pultPump();
  if (pultOnline && now - pultLastSeen > 5000) {
    pultOnline = false;
    sendLine("@pult offline");
  }
}

// @pult — состояние; @pult <команда> — переслать пульту (I <номер> <сек>, D <сек>, Q <номер>, X <номер>, R)
void pultCommand(String arg) {
  arg.trim();
  if (arg.length() == 0) {
    if (!pultKnown) sendLine("@pult none");
    else sendLine(String("@pult ") + (pultOnline ? "online " : "offline ") + String(pultMv) + "mV" + (pultCharging ? " charging" : ""));
    return;
  }
  String la = arg; la.toLowerCase();
  if (la == "pair") {
    // Принять новый пульт: включите его в течение минуты (или нажмите на нём «Искать мост»).
    pultPairUntil = millis() + 60000;
    sendLine("@ok pult pair — включите новый пульт в течение 60 с");
    return;
  }
  if (la == "forget") {
    pultKnown = false; pultOnline = false;
    prefs.remove("pultmac");
    for (int i = 0; i < 16; i++) pultPending[i].used = false;
    sendLine("@ok pult forget — следующий включённый пульт станет своим");
    return;
  }
  if (!pultOnline) { sendLine("@err пульт не на связи"); return; }
  sendLine(pultSendReliable("U" + arg) ? "@ok pult " + arg : "@err пульт не принимает команды");
}

#else
void pultBegin() {}
void pultLoop() {}
void pultSendLine(const String&) {}
void pultCommand(String) { sendLine("@err пульт работает только в прошивке с Wi-Fi (LINK_WIFI 1)"); }
#endif
