/*
 * ============================================================================
 *  Roomba ESP32 Wi-Fi Bridge (Open Interface - Fichier unique)
 *  Compatible avec l'application Android RoombaAPK
 * ============================================================================
 *  Câblage ESP32 <-> Prise Mini-DIN 7 broches du Roomba :
 *    - Roomba Pin 1/2 (Vpwr ~16V) -> Convertisseur DC-DC 5V (optionnel alim ESP)
 *    - Roomba Pin 3 (RXD)         <- ESP32 GPIO 17 (TX2) [via pont ou 3.3V]
 *    - Roomba Pin 4 (TXD)         -> ESP32 GPIO 16 (RX2) [ATTENTION: diviseur 5V->3.3V!]
 *    - Roomba Pin 5 (BRC / Wake)  <- ESP32 GPIO 14
 *    - Roomba Pin 6/7 (GND)       <-> ESP32 GND
 *
 *  Bibliothèques requises : uniquement le cœur ESP32 standard (WiFi, WebServer, ESPmDNS).
 * ============================================================================
 */

#include <WiFi.h>
#include <WebServer.h>
#include <ESPmDNS.h>
#include <Preferences.h>
#include <Update.h>

// ===================== CONFIGURATION À MODIFIER =============================
const char* WIFI_SSID     = "Roomba Moustache"; // Nom de votre WIFI
const char* WIFI_PASSWORD = "Moustache";        // Mot de Passe WIFI, laisser "" si aucun mot de passe
const char* MDNS_HOSTNAME = "roomba";           // Accessible via roomba.local
const uint16_t HTTP_PORT  = 80;                 // Port de connexion au Roomba
const char* API_TOKEN     = "012345678910";     // Laisser "" si aucun mot de passe, sinon identique à l'app

const char* ROOMBA_MODEL  = "iRobot Roomba 866";
const char* FW_VERSION    = "ESP32-WROOM-32UE v1.6.1";

// Broches UART2 + BRC vers Roomba
#define ROOMBA_RX_PIN   16     // Relié au TXD du Roomba (avec pont diviseur 5V -> 3.3V)
#define ROOMBA_TX_PIN   17     // Relié au RXD du Roomba
#define ROOMBA_BRC_PIN   14    // Broche BRC (réveil)
#define ROOMBA_BAUD     115200 // Mettre 57600 pour anciens Roomba série 400
// ============================================================================

WebServer server(HTTP_PORT);
HardwareSerial RoombaSerial(2);

// Opcodes iRobot Open Interface (OI)
namespace OI {
  const uint8_t START      = 128;
  const uint8_t CONTROL    = 130;
  const uint8_t SAFE       = 131;
  const uint8_t POWER      = 133;
  const uint8_t SPOT       = 134;
  const uint8_t CLEAN      = 135;
  const uint8_t DRIVE      = 137;
  const uint8_t MOTORS     = 138;
  const uint8_t SONG       = 140;
  const uint8_t PLAY_SONG  = 141;
  const uint8_t SEEK_DOCK  = 143;
  const uint8_t PWM_MOTORS = 144;
  const uint8_t QUERY_LIST = 149;
}

// État interne synchronisé avec l'app Android
struct RoombaTelemetry {
  String status = "online";       // offline, online, idle, cleaning, paused, charging, returning, error
  bool oiConnected = false;
  int batteryPercent = 0;
  bool charging = false;
  bool docked = false;
  uint16_t voltageMv = 0;
  int16_t currentMa = 0;
  int8_t temperatureC = 0;
  uint16_t chargeMah = 0;
  uint16_t capacityMah = 3000;
  uint8_t chargingState = 0;
  uint8_t oiMode = 0;

  bool binFull = false;
  int errorCode = 0;
  uint32_t errorEventId = 0;
  String errorMessage = "";
  uint32_t lastErrorEventId = 0;
  int lastErrorCode = 0;
  String lastErrorMessage = "";

  bool vacuumOn = false;
  bool mainBrush = false;
  bool sideBrush = false;
  uint8_t overcurrentBits = 0;

  uint32_t cleanSeconds = 0;
  float cleanAreaM2 = 0.0f;
  uint32_t totalRuns = 0;
  float totalHours = 0.0f;
  uint32_t totalAreaM2 = 0;
  uint32_t cycleSequence = 0;
  uint32_t activeCycleId = 0;
  bool cycleLeftDock = false;
  int cycleStartBatteryPercent = 0;
  String lastCycleId = "";
  uint32_t lastCycleDurationSec = 0;
  float lastCycleAreaM2 = 0.0f;
  int lastCycleBatteryDelta = 0;
  String lastCycleStatus = "Terminé";
  String lastCycleError = "";

  // Capteurs
  bool bumperLeft = false;
  bool bumperRight = false;
  bool cliffLeft = false;
  bool cliffFrontLeft = false;
  bool cliffFrontRight = false;
  bool cliffRight = false;
  bool wheelDropLeft = false;
  bool wheelDropRight = false;
  bool dirtDetect = false;
} telemetry;

String lastActiveCleanCmd = "clean";
Preferences preferences;
unsigned long lastManualDriveAtMs = 0;
bool manualDriveActive = false;
unsigned long lastPollMs = 0;
unsigned long lastCleanTickMs = 0;
unsigned long lastOiReplyMs = 0;
unsigned long passiveDuringCleanSinceMs = 0;
constexpr unsigned long OI_SILENCE_TIMEOUT_MS = 6000UL;
constexpr unsigned long WAKE_RESPONSE_TIMEOUT_MS = 6000UL;
bool wakeResponsePending = false;
unsigned long wakeResponseStartedAtMs = 0;
bool pendingReboot = false;
unsigned long rebootAtMs = 0;
bool otaUploadAuthorized = false;
bool otaUploadFailed = false;
bool otaUploadComplete = false;
String otaUploadError = "";

// --------------------- OUTILS ROOMBA OI -------------------------------------

void wakeUpRoomba() {
  pinMode(ROOMBA_BRC_PIN, OUTPUT);
  digitalWrite(ROOMBA_BRC_PIN, HIGH);
  delay(50);
  digitalWrite(ROOMBA_BRC_PIN, LOW);
  delay(500);
  digitalWrite(ROOMBA_BRC_PIN, HIGH);
  delay(100);

  RoombaSerial.write(OI::START);
  delay(50);
}

void sendSafeMode() {
  RoombaSerial.write(OI::START);
  delay(20);
  RoombaSerial.write(OI::SAFE);
  delay(20);
}

void sendDrive(int16_t velocity, int16_t radius) {
  sendSafeMode();
  RoombaSerial.write(OI::DRIVE);
  RoombaSerial.write((uint8_t)((velocity >> 8) & 0xFF));
  RoombaSerial.write((uint8_t)(velocity & 0xFF));
  RoombaSerial.write((uint8_t)((radius >> 8) & 0xFF));
  RoombaSerial.write((uint8_t)(radius & 0xFF));
}

void applyPwmMotors(bool mainBrush, bool sideBrush, bool vacuumOn) {
  sendSafeMode();
  int8_t mainPwm = mainBrush ? 127 : 0;
  int8_t sidePwm = sideBrush ? 127 : 0;
  uint8_t vacuumPwm = vacuumOn ? 127 : 0;

  RoombaSerial.write(OI::PWM_MOTORS);
  RoombaSerial.write((uint8_t)mainPwm);
  RoombaSerial.write((uint8_t)sidePwm);
  RoombaSerial.write(vacuumPwm);

  telemetry.mainBrush = mainBrush;
  telemetry.sideBrush = sideBrush;
  telemetry.vacuumOn = vacuumOn;
}

void persistStatistics() {
  preferences.putUInt("runs", telemetry.totalRuns);
  preferences.putFloat("hours", telemetry.totalHours);
  preferences.putUInt("area", telemetry.totalAreaM2);
  preferences.putUInt("cycle_seq", telemetry.cycleSequence);
  preferences.putUInt("error_seq", telemetry.errorEventId);
  preferences.putString("last_id", telemetry.lastCycleId);
  preferences.putUInt("last_duration", telemetry.lastCycleDurationSec);
  preferences.putFloat("last_area", telemetry.lastCycleAreaM2);
  preferences.putInt("last_battery", telemetry.lastCycleBatteryDelta);
  preferences.putString("last_status", telemetry.lastCycleStatus);
  preferences.putString("last_error", telemetry.lastCycleError);
}

void beginCleanSession() {
  if (telemetry.activeCycleId != 0) return;
  telemetry.cycleSequence++;
  telemetry.activeCycleId = telemetry.cycleSequence;
  telemetry.cleanSeconds = 0;
  telemetry.cleanAreaM2 = 0.0f;
  telemetry.cycleStartBatteryPercent = telemetry.batteryPercent;
  telemetry.cycleLeftDock = !telemetry.docked;
  persistStatistics();
}

void setRoombaError(int code, const String& message) {
  if (telemetry.errorMessage != message) {
    telemetry.errorEventId++;
    telemetry.lastErrorEventId = telemetry.errorEventId;
    telemetry.lastErrorCode = code;
    telemetry.lastErrorMessage = message;
    preferences.putUInt("error_seq", telemetry.errorEventId);
    preferences.putUInt("last_error_id", telemetry.lastErrorEventId);
    preferences.putInt("last_error_code", telemetry.lastErrorCode);
    preferences.putString("last_error_msg", telemetry.lastErrorMessage);
  }
  telemetry.errorCode = code;
  telemetry.errorMessage = message;
  telemetry.status = "error";
}

void clearRoombaError() {
  telemetry.errorCode = 0;
  telemetry.errorMessage = "";
}

void playLocateSong() {
  // Sonnerie de localisation claire, avec une montée suivie d'un appel aigu.
  const uint8_t song[] = {
    OI::SONG, 0, 6,
    79, 12,
    86, 12,
    91, 24,
    86, 12,
    91, 12,
    98, 32
  };
  RoombaSerial.write(song, sizeof(song));
  delay(20);
  RoombaSerial.write(OI::PLAY_SONG);
  RoombaSerial.write((uint8_t)0);
}

void archiveCleanSessionIfNeeded(const String& result, const String& error = "") {
  if (telemetry.cleanSeconds >= 5) {
    if (telemetry.activeCycleId == 0) beginCleanSession();
    telemetry.totalRuns += 1;
    telemetry.totalHours += (telemetry.cleanSeconds / 3600.0f);
    telemetry.totalAreaM2 += (uint32_t)(telemetry.cleanAreaM2 + 0.5f);
    telemetry.lastCycleId = String(telemetry.activeCycleId);
    telemetry.lastCycleDurationSec = telemetry.cleanSeconds;
    telemetry.lastCycleAreaM2 = telemetry.cleanAreaM2;
    telemetry.lastCycleStatus = result;
    telemetry.lastCycleError = error;
    telemetry.lastCycleBatteryDelta = telemetry.cycleStartBatteryPercent - telemetry.batteryPercent;
    persistStatistics();
  }
  telemetry.activeCycleId = 0;
  telemetry.cycleLeftDock = false;
  telemetry.cleanSeconds = 0;
  telemetry.cleanAreaM2 = 0.0f;
}

void pollRoombaSensors() {
  // Vider le buffer série résiduel
  while (RoombaSerial.available()) {
    RoombaSerial.read();
  }

  // En mode passif ou lors d'un réveil léger, START permet la lecture sans couper la charge
  if (telemetry.status == "offline") {
    RoombaSerial.write(OI::START);
    delay(20);
  }

  // 14 paquets OI : capteurs, surintensités, batterie et mode.
  const uint8_t query[] = {
    OI::QUERY_LIST, 14,
    7, 9, 10, 11, 12, 14, 15, 21, 22, 23, 24, 25, 26, 35
  };
  RoombaSerial.write(query, sizeof(query));

  uint8_t buf[18];
  size_t readCount = 0;
  unsigned long deadline = millis() + 180;
  while (readCount < sizeof(buf) && millis() < deadline) {
    if (RoombaSerial.available()) {
      buf[readCount++] = (uint8_t)RoombaSerial.read();
    } else {
      delay(2);
    }
  }

  if (readCount < sizeof(buf)) {
    // Un silence UART ne modifie pas l'état interne du cycle. L'API calcule
    // uniquement l'état à afficher, afin de préserver la détection existante.
    if (millis() - lastOiReplyMs > OI_SILENCE_TIMEOUT_MS) {
      telemetry.oiConnected = false;
    }
    return;
  }

  const bool wakeConfirmed = wakeResponsePending;
  lastOiReplyMs = millis();
  telemetry.oiConnected = true;
  wakeResponsePending = false;

  uint8_t bumpsWheels = buf[0];
  telemetry.bumperRight    = (bumpsWheels & 0x01) != 0;
  telemetry.bumperLeft     = (bumpsWheels & 0x02) != 0;
  telemetry.wheelDropRight = (bumpsWheels & 0x04) != 0;
  telemetry.wheelDropLeft  = (bumpsWheels & 0x08) != 0;

  telemetry.cliffLeft       = buf[1] != 0;
  telemetry.cliffFrontLeft  = buf[2] != 0;
  telemetry.cliffFrontRight = buf[3] != 0;
  telemetry.cliffRight      = buf[4] != 0;
  telemetry.overcurrentBits = buf[5];
  telemetry.dirtDetect      = buf[6] != 0;

  telemetry.chargingState   = buf[7];
  telemetry.voltageMv       = ((uint16_t)buf[8] << 8) | buf[9];
  telemetry.currentMa       = (int16_t)(((uint16_t)buf[10] << 8) | buf[11]);
  telemetry.temperatureC    = (int8_t)buf[12];
  telemetry.chargeMah       = ((uint16_t)buf[13] << 8) | buf[14];
  telemetry.capacityMah     = ((uint16_t)buf[15] << 8) | buf[16];
  telemetry.oiMode          = buf[17];

  if (telemetry.capacityMah > 0) {
    telemetry.batteryPercent = constrain((int)((telemetry.chargeMah * 100L) / telemetry.capacityMah), 0, 100);
  } else {
    telemetry.batteryPercent = 0;
  }

  telemetry.charging = (telemetry.chargingState >= 1 && telemetry.chargingState <= 3);
  telemetry.docked   = (telemetry.chargingState >= 1 && telemetry.chargingState <= 4);
  if (wakeConfirmed && !telemetry.docked &&
      (telemetry.status == "idle" || telemetry.status == "offline")) {
    telemetry.status = "online";
  }
  if (telemetry.status == "cleaning" && !telemetry.docked) {
    telemetry.cycleLeftDock = true;
  }

  String diagnostic = "";
  int diagnosticCode = 0;
  auto appendDiagnostic = [&](const String& item, int code) {
    if (diagnostic.length() > 0) diagnostic += " • ";
    diagnostic += item;
    if (diagnosticCode == 0) diagnosticCode = code;
  };
  if (telemetry.chargingState == 5) {
    appendDiagnostic("Défaut de charge batterie (OI 21, état 5)", 5);
  }
  if (telemetry.wheelDropLeft || telemetry.wheelDropRight) {
    appendDiagnostic(telemetry.wheelDropLeft && telemetry.wheelDropRight
      ? "Les deux roues sont soulevées"
      : telemetry.wheelDropLeft ? "Roue gauche soulevée" : "Roue droite soulevée", 2);
  }
  if (telemetry.overcurrentBits & 0x04) appendDiagnostic("Surintensité de la brosse principale", 10);
  if (telemetry.overcurrentBits & 0x01) appendDiagnostic("Surintensité de la brosse latérale", 11);
  if (telemetry.overcurrentBits & 0x10) appendDiagnostic("Surintensité de la roue gauche", 12);
  if (telemetry.overcurrentBits & 0x08) appendDiagnostic("Surintensité de la roue droite", 13);

  if (diagnostic.length() > 0) {
    if (telemetry.status == "cleaning") archiveCleanSessionIfNeeded("Erreur", diagnostic);
    setRoombaError(diagnosticCode, diagnostic);
    telemetry.vacuumOn = false;
    telemetry.mainBrush = false;
    telemetry.sideBrush = false;
  } else if (telemetry.status == "error") {
    clearRoombaError();
    telemetry.status = telemetry.docked ? "charging" : "online";
  } else if (telemetry.status == "cleaning" && telemetry.docked &&
             telemetry.cycleLeftDock && telemetry.cleanSeconds >= 5) {
    archiveCleanSessionIfNeeded("Terminé");
    telemetry.status = "charging";
    telemetry.vacuumOn = false;
    telemetry.mainBrush = false;
    telemetry.sideBrush = false;
  } else if (telemetry.docked && telemetry.status != "cleaning") {
    telemetry.status = "charging";
    telemetry.vacuumOn = false;
    telemetry.mainBrush = false;
    telemetry.sideBrush = false;
    passiveDuringCleanSinceMs = 0;
  } else if (telemetry.status == "cleaning" && telemetry.oiMode == 1) {
    // Une sortie durable du mode Safe/Full indique que le Roomba a interrompu
    // le cycle (bouton physique, veille ou arrêt OI). Ignorer les transitions brèves.
    if (passiveDuringCleanSinceMs == 0) passiveDuringCleanSinceMs = millis();
    if (millis() - passiveDuringCleanSinceMs >= 5000) {
      archiveCleanSessionIfNeeded("Arrêté");
      telemetry.status = "online";
      telemetry.vacuumOn = false;
      telemetry.mainBrush = false;
      telemetry.sideBrush = false;
      passiveDuringCleanSinceMs = 0;
    }
  } else if (telemetry.status == "offline") {
    telemetry.status = "online";
    passiveDuringCleanSinceMs = 0;
  } else {
    passiveDuringCleanSinceMs = 0;
  }
}

// --------------------- OUTILS HTTP / JSON -----------------------------------

bool checkAuth() {
  if (strlen(API_TOKEN) == 0) return true;
  if (!server.hasHeader("Authorization")) {
    server.send(401, "application/json", "{\"error\":\"Unauthorized\"}");
    return false;
  }
  String expected = String("Bearer ") + API_TOKEN;
  if (server.header("Authorization") != expected) {
    server.send(401, "application/json", "{\"error\":\"Invalid token\"}");
    return false;
  }
  return true;
}

String extractJsonString(const String& body, const String& key, const String& fallback = "") {
  String pattern = "\"" + key + "\"";
  int keyPos = body.indexOf(pattern);
  if (keyPos < 0) return fallback;
  int colonPos = body.indexOf(':', keyPos + pattern.length());
  if (colonPos < 0) return fallback;
  int firstQuote = body.indexOf('"', colonPos + 1);
  if (firstQuote < 0) return fallback;
  int secondQuote = body.indexOf('"', firstQuote + 1);
  if (secondQuote < 0) return fallback;
  return body.substring(firstQuote + 1, secondQuote);
}

int extractJsonInt(const String& body, const String& key, int fallback = 0) {
  String pattern = "\"" + key + "\"";
  int keyPos = body.indexOf(pattern);
  if (keyPos < 0) return fallback;
  int colonPos = body.indexOf(':', keyPos + pattern.length());
  if (colonPos < 0) return fallback;
  int i = colonPos + 1;
  while (i < (int)body.length() && (body[i] == ' ' || body[i] == '\t')) i++;
  int start = i;
  if (i < (int)body.length() && (body[i] == '-' || isDigit(body[i]))) i++;
  while (i < (int)body.length() && isDigit(body[i])) i++;
  if (i == start) return fallback;
  return body.substring(start, i).toInt();
}

bool extractJsonBool(const String& body, const String& key, bool fallback = false) {
  String pattern = "\"" + key + "\"";
  int keyPos = body.indexOf(pattern);
  if (keyPos < 0) return fallback;
  int colonPos = body.indexOf(':', keyPos + pattern.length());
  if (colonPos < 0) return fallback;
  String tail = body.substring(colonPos + 1);
  tail.trim();
  if (tail.startsWith("true")) return true;
  if (tail.startsWith("false")) return false;
  return fallback;
}

String escapeJson(const String& s) {
  String out;
  out.reserve(s.length() + 4);
  for (size_t i = 0; i < s.length(); i++) {
    char c = s[i];
    if (c == '"' || c == '\\') out += '\\';
    out += c;
  }
  return out;
}

// --------------------- HANDLERS REST API ------------------------------------

void handlePing() {
  if (!checkAuth()) return;
  server.send(200, "application/json", "{\"ok\":true}");
}

bool isOtaRequestAuthorized() {
  if (strlen(API_TOKEN) == 0 || !server.hasHeader("Authorization")) return false;
  return server.header("Authorization") == String("Bearer ") + API_TOKEN;
}

void handleOtaUpload() {
  HTTPUpload& upload = server.upload();
  if (upload.status == UPLOAD_FILE_START) {
    otaUploadAuthorized = isOtaRequestAuthorized();
    otaUploadFailed = false;
    otaUploadComplete = false;
    otaUploadError = "";
    if (!otaUploadAuthorized) {
      otaUploadFailed = true;
      otaUploadError = strlen(API_TOKEN) == 0 ?
          "Configure un jeton API avant d’activer l’OTA." : "Jeton API invalide.";
      return;
    }
    if (telemetry.status != "online" && telemetry.status != "idle" && telemetry.status != "charging") {
      otaUploadFailed = true;
      otaUploadError = "Arrête le Roomba ou place-le sur sa base avant la mise à jour.";
      return;
    }
    if (!Update.begin(UPDATE_SIZE_UNKNOWN, U_FLASH)) {
      otaUploadFailed = true;
      otaUploadError = Update.errorString();
    }
  } else if (upload.status == UPLOAD_FILE_WRITE) {
    if (!otaUploadAuthorized || otaUploadFailed) return;
    if (Update.write(upload.buf, upload.currentSize) != upload.currentSize) {
      otaUploadFailed = true;
      otaUploadError = Update.errorString();
    }
  } else if (upload.status == UPLOAD_FILE_END) {
    if (!otaUploadAuthorized || otaUploadFailed) return;
    if (Update.end(true) && Update.isFinished()) {
      otaUploadComplete = true;
    } else {
      otaUploadFailed = true;
      otaUploadError = Update.errorString();
    }
  } else if (upload.status == UPLOAD_FILE_ABORTED) {
    Update.abort();
    otaUploadFailed = true;
    otaUploadError = "Transfert interrompu.";
  }
}

void handleOtaComplete() {
  if (strlen(API_TOKEN) == 0) {
    server.send(403, "application/json", R"json({"error":"Configure API_TOKEN pour autoriser l’OTA."})json");
    return;
  }
  if (!isOtaRequestAuthorized() || !otaUploadAuthorized) {
    server.send(401, "application/json", R"json({"error":"Jeton API invalide."})json");
    return;
  }
  if (otaUploadFailed || !otaUploadComplete) {
    String response = String(R"json({"error":")json") +
        escapeJson(otaUploadError.length() ? otaUploadError : "Firmware incomplet.") + R"json("})json";
    server.send(500, "application/json", response);
    return;
  }

  server.sendHeader("Connection", "close");
  server.send(200, "application/json", R"json({"ok":true,"message":"Firmware installé, redémarrage en cours."})json");
  pendingReboot = true;
  rebootAtMs = millis() + 1500;
}

void handleResetStatistics() {
  if (!checkAuth()) return;

  telemetry.totalRuns = 0;
  telemetry.totalHours = 0.0f;
  telemetry.totalAreaM2 = 0;
  telemetry.lastCycleId = "";
  telemetry.lastCycleDurationSec = 0;
  telemetry.lastCycleAreaM2 = 0.0f;
  telemetry.lastCycleBatteryDelta = 0;
  telemetry.lastCycleStatus = "Terminé";
  telemetry.lastCycleError = "";
  telemetry.lastErrorEventId = 0;
  telemetry.lastErrorCode = 0;
  telemetry.lastErrorMessage = "";
  telemetry.errorCode = 0;
  telemetry.errorMessage = "";

  preferences.putUInt("last_error_id", 0);
  preferences.putInt("last_error_code", 0);
  preferences.putString("last_error_msg", "");
  persistStatistics();

  server.send(200, "application/json", "{\"ok\":true,\"message\":\"Statistiques effacees\"}");
}

String statusForApi() {
  if (wakeResponsePending) {
    if (millis() - wakeResponseStartedAtMs >= WAKE_RESPONSE_TIMEOUT_MS) return "offline";
    return "idle";
  }
  if (telemetry.oiConnected) return telemetry.status;
  if (millis() - lastOiReplyMs <= OI_SILENCE_TIMEOUT_MS) return telemetry.status;
  if (telemetry.status == "cleaning" || telemetry.status == "returning") return "paused";
  if (telemetry.status == "online" || telemetry.status == "charging") return "idle";
  return telemetry.status;
}

void handleStatus() {
  if (!checkAuth()) return;

  String ipStr = WiFi.localIP().toString();
  String apiStatus = statusForApi();
  unsigned long uptimeSec = millis() / 1000UL;

  String json = "{";
  json += R"json("ota_enabled":)json" + String(strlen(API_TOKEN) > 0 ? "true" : "false") + ",";
  json += "\"status\":\"" + apiStatus + "\",";
  json += "\"battery\":" + String(telemetry.batteryPercent) + ",";
  json += "\"charging\":" + String(telemetry.charging ? "true" : "false") + ",";
  json += "\"docked\":" + String(telemetry.docked ? "true" : "false") + ",";
  json += "\"voltage_mv\":" + String(telemetry.voltageMv) + ",";
  json += "\"current_ma\":" + String(telemetry.currentMa) + ",";
  json += "\"temperature_c\":" + String((int)telemetry.temperatureC) + ",";
  json += "\"capacity_mah\":" + String(telemetry.chargeMah) + ",";
  json += "\"wifi_rssi\":" + String(WiFi.RSSI()) + ",";
  json += "\"ip\":\"" + ipStr + "\",";
  json += "\"uptime_sec\":" + String(uptimeSec) + ",";
  json += "\"firmware\":\"" + String(FW_VERSION) + "\",";
  json += "\"model\":\"" + String(ROOMBA_MODEL) + "\",";
  json += "\"bin_full\":" + String(telemetry.binFull ? "true" : "false") + ",";
  json += "\"error_code\":" + String(telemetry.errorCode) + ",";
  json += "\"error_event_id\":" + String(telemetry.errorEventId) + ",";
  json += "\"error_message\":\"" + escapeJson(telemetry.errorMessage) + "\",";
  json += "\"last_error_event_id\":" + String(telemetry.lastErrorEventId) + ",";
  json += "\"last_error_code\":" + String(telemetry.lastErrorCode) + ",";
  json += "\"last_error_message\":\"" + escapeJson(telemetry.lastErrorMessage) + "\",";
  json += "\"vacuum_on\":" + String(telemetry.vacuumOn ? "true" : "false") + ",";
  json += "\"main_brush\":" + String(telemetry.mainBrush ? "true" : "false") + ",";
  json += "\"side_brush\":" + String(telemetry.sideBrush ? "true" : "false") + ",";
  json += "\"overcurrent_bits\":" + String(telemetry.overcurrentBits) + ",";
  json += "\"clean_seconds\":" + String(telemetry.cleanSeconds) + ",";
  json += "\"clean_area_m2\":" + String(telemetry.cleanAreaM2, 1) + ",";
  json += "\"total_runs\":" + String(telemetry.totalRuns) + ",";
  json += "\"total_hours\":" + String(telemetry.totalHours, 1) + ",";
  json += "\"total_area_m2\":" + String(telemetry.totalAreaM2) + ",";
  json += "\"last_cycle_id\":\"" + telemetry.lastCycleId + "\",";
  json += "\"last_cycle_duration_sec\":" + String(telemetry.lastCycleDurationSec) + ",";
  json += "\"last_cycle_area_m2\":" + String(telemetry.lastCycleAreaM2, 1) + ",";
  json += "\"last_cycle_battery_delta\":" + String(telemetry.lastCycleBatteryDelta) + ",";
  json += "\"last_cycle_status\":\"" + escapeJson(telemetry.lastCycleStatus) + "\",";
  json += "\"last_cycle_error\":\"" + escapeJson(telemetry.lastCycleError) + "\",";
  json += "\"sensors\":{";
  json += "\"bumper_left\":" + String(telemetry.bumperLeft ? "true" : "false") + ",";
  json += "\"bumper_right\":" + String(telemetry.bumperRight ? "true" : "false") + ",";
  json += "\"cliff_left\":" + String(telemetry.cliffLeft ? "true" : "false") + ",";
  json += "\"cliff_front_left\":" + String(telemetry.cliffFrontLeft ? "true" : "false") + ",";
  json += "\"cliff_front_right\":" + String(telemetry.cliffFrontRight ? "true" : "false") + ",";
  json += "\"cliff_right\":" + String(telemetry.cliffRight ? "true" : "false") + ",";
  json += "\"wheel_drop_left\":" + String(telemetry.wheelDropLeft ? "true" : "false") + ",";
  json += "\"wheel_drop_right\":" + String(telemetry.wheelDropRight ? "true" : "false") + ",";
  json += "\"dirt_detect\":" + String(telemetry.dirtDetect ? "true" : "false") + ",";
  json += "\"left_wheel_overcurrent\":" + String((telemetry.overcurrentBits & 0x10) ? "true" : "false") + ",";
  json += "\"right_wheel_overcurrent\":" + String((telemetry.overcurrentBits & 0x08) ? "true" : "false") + ",";
  json += "\"main_brush_overcurrent\":" + String((telemetry.overcurrentBits & 0x04) ? "true" : "false") + ",";
  json += "\"side_brush_overcurrent\":" + String((telemetry.overcurrentBits & 0x01) ? "true" : "false");
  json += "}}";

  server.send(200, "application/json", json);
}

void handleCommand() {
  if (!checkAuth()) return;
  String body = server.arg("plain");
  String cmd = extractJsonString(body, "cmd");
  cmd.toLowerCase();

  String message = "OK";

  if (cmd == "clean" || cmd == "spot") {
    wakeUpRoomba();
    lastActiveCleanCmd = cmd;
    RoombaSerial.write(cmd == "spot" ? OI::SPOT : OI::CLEAN);
    beginCleanSession();
    telemetry.status = "cleaning";
    clearRoombaError();
    telemetry.vacuumOn = true;
    telemetry.mainBrush = true;
    telemetry.sideBrush = true;
    lastCleanTickMs = millis();
    message = (cmd == "spot") ? "Nettoyage Spot demarre" : "Nettoyage Auto demarre";
  } else if (cmd == "pause") {
    sendDrive(0, 0);
    applyPwmMotors(false, false, false);
    telemetry.status = "paused";
    message = "Nettoyage en pause";
  } else if (cmd == "resume") {
    RoombaSerial.write(OI::START);
    delay(20);
    RoombaSerial.write(lastActiveCleanCmd == "spot" ? OI::SPOT : OI::CLEAN);
    if (telemetry.activeCycleId == 0) beginCleanSession();
    telemetry.status = "cleaning";
    telemetry.vacuumOn = true;
    telemetry.mainBrush = true;
    telemetry.sideBrush = true;
    lastCleanTickMs = millis();
    message = "Reprise du nettoyage";
  } else if (cmd == "dock") {
    archiveCleanSessionIfNeeded("Retour base");
    wakeUpRoomba();
    RoombaSerial.write(OI::SEEK_DOCK);
    telemetry.status = "returning";
    telemetry.vacuumOn = false;
    telemetry.mainBrush = false;
    telemetry.sideBrush = true;
    message = "Retour base demande";
  } else if (cmd == "stop") {
    archiveCleanSessionIfNeeded("Arrêté");
    sendDrive(0, 0);
    applyPwmMotors(false, false, false);
    telemetry.status = "online";
    message = "Moteurs arretes";
  } else if (cmd == "sleep") {
    archiveCleanSessionIfNeeded("Arrêté");
    applyPwmMotors(false, false, false);
    RoombaSerial.write(OI::POWER);
    telemetry.status = "idle";
    telemetry.mainBrush = false;
    telemetry.sideBrush = false;
    message = "Roomba mis en veille";
  } else if (cmd == "wake") {
    wakeUpRoomba();
    wakeResponsePending = true;
    wakeResponseStartedAtMs = millis();
    telemetry.oiConnected = false;
    telemetry.errorCode = 0;
    telemetry.errorMessage = "";
    message = "Roomba reveille";
  } else if (cmd == "locate") {
    wakeUpRoomba();
    sendSafeMode();
    playLocateSong();
    message = "Signal sonore joue";
  } else if (cmd == "reboot_esp") {
    message = "Redemarrage ESP32...";
    pendingReboot = true;
    rebootAtMs = millis() + 400;
  } else {
    server.send(400, "application/json", "{\"error\":\"Commande inconnue\"}");
    return;
  }

  server.send(200, "application/json", "{\"ok\":true,\"message\":\"" + escapeJson(message) + "\"}");
}

void handleDrive() {
  if (!checkAuth()) return;
  String body = server.arg("plain");
  int velocity = constrain(extractJsonInt(body, "velocity", 0), -500, 500);
  int radius = extractJsonInt(body, "radius", 32768);

  sendDrive((int16_t)velocity, (int16_t)radius);
  manualDriveActive = velocity != 0;
  lastManualDriveAtMs = millis();
  server.send(200, "application/json", "{\"ok\":true}");
}

void handleMotors() {
  if (!checkAuth()) return;
  String body = server.arg("plain");
  bool mainBrush = extractJsonBool(body, "main_brush", telemetry.mainBrush);
  bool sideBrush = extractJsonBool(body, "side_brush", telemetry.sideBrush);
  bool vacuumOn = extractJsonBool(body, "vacuum_on", telemetry.vacuumOn);

  applyPwmMotors(mainBrush, sideBrush, vacuumOn);
  server.send(200, "application/json", "{\"ok\":true}");
}

// --------------------- SETUP & LOOP -----------------------------------------

void setup() {
  Serial.begin(115200);
  RoombaSerial.begin(ROOMBA_BAUD, SERIAL_8N1, ROOMBA_RX_PIN, ROOMBA_TX_PIN);
  pinMode(ROOMBA_BRC_PIN, OUTPUT);
  digitalWrite(ROOMBA_BRC_PIN, HIGH);

  WiFi.mode(WIFI_STA);
  WiFi.begin(WIFI_SSID, WIFI_PASSWORD);
  Serial.print("Connexion Wi-Fi");
  while (WiFi.status() != WL_CONNECTED) {
    delay(400);
    Serial.print(".");
  }
  Serial.println();
  Serial.print("IP ESP32 : ");
  Serial.println(WiFi.localIP());

  if (MDNS.begin(MDNS_HOSTNAME)) {
    Serial.printf("mDNS actif : http://%s.local\n", MDNS_HOSTNAME);
  }

  // Permet la lecture de l'en-tête Authorization pour l'authentification Bearer
  const char* headerKeys[] = {"Authorization"};
  server.collectHeaders(headerKeys, 1);

  preferences.begin("roomba", false);
  telemetry.totalRuns = preferences.getUInt("runs", 0);
  telemetry.totalHours = preferences.getFloat("hours", 0.0f);
  telemetry.totalAreaM2 = preferences.getUInt("area", 0);
  telemetry.cycleSequence = preferences.getUInt("cycle_seq", 0);
  telemetry.errorEventId = preferences.getUInt("error_seq", 0);
  telemetry.lastErrorEventId = preferences.getUInt("last_error_id", 0);
  telemetry.lastErrorCode = preferences.getInt("last_error_code", 0);
  telemetry.lastErrorMessage = preferences.getString("last_error_msg", "");
  telemetry.lastCycleId = preferences.getString("last_id", "");
  telemetry.lastCycleDurationSec = preferences.getUInt("last_duration", 0);
  telemetry.lastCycleAreaM2 = preferences.getFloat("last_area", 0.0f);
  telemetry.lastCycleBatteryDelta = preferences.getInt("last_battery", 0);
  telemetry.lastCycleStatus = preferences.getString("last_status", "Terminé");
  telemetry.lastCycleError = preferences.getString("last_error", "");

  server.on("/api/ping",    HTTP_GET,  handlePing);
  server.on("/api/status",  HTTP_GET,  handleStatus);
  server.on("/api/stats/reset", HTTP_POST, handleResetStatistics);
  server.on("/api/ota", HTTP_POST, handleOtaComplete, handleOtaUpload);
  server.on("/api/command", HTTP_POST, handleCommand);
  server.on("/api/drive",   HTTP_POST, handleDrive);
  server.on("/api/motors",  HTTP_POST, handleMotors);
  server.begin();

  wakeUpRoomba();
  lastOiReplyMs = millis();
  pollRoombaSensors();
}

void loop() {
  server.handleClient();

  unsigned long now = millis();

  // Mise à jour durée & surface en mode nettoyage
  if (telemetry.status == "cleaning" && now - lastCleanTickMs >= 1000) {
    lastCleanTickMs += 1000;
    telemetry.cleanSeconds += 1;
    telemetry.cleanAreaM2 += 0.021f;
  }

  // Arrêt de sécurité si le téléphone cesse d'envoyer les impulsions de pilotage.
  if (manualDriveActive && now - lastManualDriveAtMs > 1000) {
    sendDrive(0, 0);
    manualDriveActive = false;
  }

  // Polling capteurs Roomba toutes les 1.5s
  if (now - lastPollMs >= 1500) {
    lastPollMs = now;
    pollRoombaSensors();
  }

  if (pendingReboot && now >= rebootAtMs) {
    ESP.restart();
  }
}
