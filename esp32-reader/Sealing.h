#pragma once

#include <Arduino.h>
#include "Protocol.h"

#if defined(ARDUINO_ARCH_ESP32)
#include <mbedtls/gcm.h>
#include <Preferences.h>
#include <esp_system.h>
#elif defined(ARDUINO_ARCH_RP2040)
#include <bearssl/bearssl.h>
#include <EEPROM.h>
#else
#error "Sealing.h knows the ESP32 and the RP2040/RP2350 cores"
#endif

/*
  Protocol version 3: a version 2 packet's body, sealed with AES-128-GCM.

    0      version   = 3                  clear, and authenticated
    1..4   deviceId                       as associated data
    5..6   epoch     uint16
    7..8   sequence  uint16
    9..    sealed:   count + the version 2 sensor records, unchanged
    end    tag, 16 bytes

  The nonce is deviceId, epoch and sequence followed by four zero bytes —
  header bytes 1 to 8 — so nothing extra is sent for it. The server knows which
  key to use from the identifier. The packet grows by 18 bytes: the epoch and the
  tag. See packet-encryption.md for the reasoning, and SealedPacket.java for the
  other end.

  Identical in temperature-reader and esp32-reader; ProtocolSyncTest compares
  the two copies and checks the test vector below against the server's own
  implementation.

  THE ONE RULE: A NONCE IS NEVER USED TWICE UNDER ONE KEY

  AES-GCM fails badly when it is: the two packets' XOR leaks and tags can be
  forged. The sequence alone cannot promise that — on the Pico it starts from
  zero at every boot — so a boot epoch is kept in flash and incremented before
  the first packet of every cold start, and again whenever the sequence wraps.
  Waking from the ESP32's deep sleep is not a cold start: the sequence survives
  in RTC memory, and so does the epoch.

  What this cannot survive is the same key on two flashes that both start the
  epoch from the same place. The ESP32's web flash erases the settings partition
  the epoch lives in, which is why the server makes a new key for every build.

  If the epoch would wrap — 65 536 cold starts — the device stops sending rather
  than reuse a nonce. Flashing it again is the remedy, and comes with a new key.

  SELF-TEST

  begin() seals the test vector below and compares it with what the server's
  JDK produced for the same input. A mismatch means this build would send
  packets the server cannot open, so it sends nothing and says so on the
  console, rather than looking alive while every packet is dropped.
*/

static const uint8_t SEALED_VERSION = 3;
static const uint8_t SEALED_HEADER_SIZE = 9;
static const uint8_t SEALED_TAG_SIZE = 16;
static const uint8_t SEALED_KEY_SIZE = 16;

/*
   A version 2 packet becomes a sealed one 18 bytes longer: the 8-byte header
   gives way to the 9-byte sealed one plus the sensor count, and the tag follows.
*/
static const uint16_t SEALED_MAX_SIZE = PROTOCOL_HEADER_SIZE
    + PROTOCOL_MAX_SENSORS * (PROTOCOL_SENSOR_HEADER_SIZE + PROTOCOL_MAX_FIELDS * PROTOCOL_FIELD_SIZE)
    + 18;

/*
   The test vector. The plain packet is version 2: device "TEST", one sensor
   "T1" with one field, a temperature of 21.50 °C, sequence 0x0102; it is sealed
   at epoch 0x0304 with the key 00 01 02 ... 0F. The expected bytes came from
   the JDK, and ProtocolSyncTest checks them against SealedPacket on every build.
*/
static const uint8_t SEALING_TEST_KEY[SEALED_KEY_SIZE] = {
  0x00, 0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07,
  0x08, 0x09, 0x0A, 0x0B, 0x0C, 0x0D, 0x0E, 0x0F
};
static const uint16_t SEALING_TEST_EPOCH = 0x0304;
static const uint8_t SEALING_TEST_PLAIN[] = {
  0x02, 0x54, 0x45, 0x53, 0x54, 0x01, 0x01, 0x02,
  0x54, 0x31, 0x20, 0x20, 0x01, 0x01, 0x08, 0x66
};
static const uint8_t SEALING_TEST_SEALED[] = {
  0x03, 0x54, 0x45, 0x53, 0x54, 0x03, 0x04, 0x01, 0x02,
  0x9C, 0x01, 0x96, 0xC7, 0x15, 0xAE, 0x31, 0x2E, 0xD5,
  0xC3, 0x5D, 0x26, 0x13, 0xB5, 0x54, 0x9E, 0x38, 0x5A,
  0x9A, 0x3C, 0xBB, 0x28, 0x8C, 0x60, 0x06
};

#if defined(ARDUINO_ARCH_ESP32)
/*
   In RTC memory, like the ESP32 sketch's sequence: a wake from deep sleep runs
   setup() again, and must carry on with the epoch it had rather than spend a
   flash write and a new epoch on every five-minute cycle.
*/
RTC_DATA_ATTR static uint16_t sealingRtcEpoch = 0;
RTC_DATA_ATTR static uint16_t sealingRtcLastSequence = 0;
RTC_DATA_ATTR static bool sealingRtcValid = false;
#endif

class Sealer {
public:
  /*
     Loads the epoch, moves it on for this boot, and checks the implementation
     against the test vector. Call once from setup(), before the first send.

     Returns false if the device must not send sealed packets: the self-test
     failed, or the epoch is used up.
  */
  bool begin(const uint8_t key[SEALED_KEY_SIZE]) {
    memcpy(this->key, key, SEALED_KEY_SIZE);

    uint8_t check[sizeof(SEALING_TEST_SEALED)];
    size_t checked = sealWith(SEALING_TEST_KEY, SEALING_TEST_EPOCH, SEALING_TEST_PLAIN,
                              sizeof(SEALING_TEST_PLAIN), check, sizeof(check));
    selfTestPassed = checked == sizeof(SEALING_TEST_SEALED)
        && memcmp(check, SEALING_TEST_SEALED, checked) == 0;
    if (!selfTestPassed) {
      Serial.println("SEALING SELF-TEST FAILED: this build cannot seal packets the server "
                     "can open, so it will not send. Report it with the board and core version.");
      return false;
    }

#if defined(ARDUINO_ARCH_ESP32)
    if (esp_reset_reason() == ESP_RST_DEEPSLEEP && sealingRtcValid) {
      epoch = sealingRtcEpoch;
      lastSequence = sealingRtcLastSequence;
      sequenceSeen = true;
    } else {
      startEpoch();
    }
#else
    startEpoch();
#endif
    Serial.printf("Sealing packets, epoch %u\n", epoch);
    return usable();
  }

  /*
     Seals a version 2 packet, as MeasurementPacket built it, into out.
     Returns the sealed size, or 0 if nothing may be sent.
  */
  size_t seal(const uint8_t *plain, size_t plainSize, uint8_t *out, size_t capacity) {
    if (!usable() || plainSize < PROTOCOL_HEADER_SIZE) {
      return 0;
    }
    uint16_t sequence = (uint16_t)((plain[6] << 8) | plain[7]);
    /*
       A sequence at or below the last one means it has wrapped (or the sketch
       restarted it without a reboot). Either way the pair (epoch, sequence)
       could repeat, so the epoch moves on first.
    */
    if (sequenceSeen && sequence <= lastSequence) {
      if (!advanceEpoch()) {
        return 0;
      }
    }
    size_t sealed = sealWith(key, epoch, plain, plainSize, out, capacity);
    if (sealed > 0) {
      lastSequence = sequence;
      sequenceSeen = true;
      remember();
    }
    return sealed;
  }

  uint16_t currentEpoch() const {
    return epoch;
  }

  bool usable() const {
    return selfTestPassed && !exhausted;
  }

private:
  uint8_t key[SEALED_KEY_SIZE];
  uint16_t epoch = 0;
  uint16_t lastSequence = 0;
  bool sequenceSeen = false;
  bool selfTestPassed = false;
  bool exhausted = false;

  /* A cold start: the stored epoch plus one, written before it is used. */
  void startEpoch() {
    epoch = loadEpoch();
    sequenceSeen = false;
    advanceEpoch();
  }

  bool advanceEpoch() {
    if (epoch == 0xFFFF) {
      exhausted = true;
      Serial.println("Sealing: the boot epoch is used up. Flash the device again; "
                     "the new build comes with a new key.");
      return false;
    }
    epoch++;
    sequenceSeen = false;
    storeEpoch(epoch);
    remember();
    return true;
  }

  void remember() {
#if defined(ARDUINO_ARCH_ESP32)
    sealingRtcEpoch = epoch;
    sealingRtcLastSequence = lastSequence;
    sealingRtcValid = true;
#endif
  }

#if defined(ARDUINO_ARCH_ESP32)
  static uint16_t loadEpoch() {
    Preferences prefs;
    prefs.begin("screwcloud", true);
    uint16_t stored = prefs.getUShort("epoch", 0);
    prefs.end();
    return stored;
  }

  static void storeEpoch(uint16_t value) {
    Preferences prefs;
    prefs.begin("screwcloud", false);
    prefs.putUShort("epoch", value);
    prefs.end();
  }
#else
  /*
     arduino-pico emulates EEPROM in the last sector of flash. A magic number
     tells a sector this sketch wrote from one that is blank or another's. One
     erase per cold start is far inside the flash's endurance.
  */
  static const uint16_t EPOCH_MAGIC = 0x5C3E;

  static uint16_t loadEpoch() {
    EEPROM.begin(256);
    uint16_t magic = (uint16_t)((EEPROM.read(0) << 8) | EEPROM.read(1));
    uint16_t stored = (uint16_t)((EEPROM.read(2) << 8) | EEPROM.read(3));
    return magic == EPOCH_MAGIC ? stored : 0;
  }

  static void storeEpoch(uint16_t value) {
    EEPROM.write(0, EPOCH_MAGIC >> 8);
    EEPROM.write(1, EPOCH_MAGIC & 0xFF);
    EEPROM.write(2, value >> 8);
    EEPROM.write(3, value & 0xFF);
    EEPROM.commit();
  }
#endif

  /*
     The sealing itself: the header from the plain packet's identifier and
     sequence plus the epoch, then the count and records encrypted, then the tag.
  */
  static size_t sealWith(const uint8_t *key, uint16_t epoch, const uint8_t *plain,
                         size_t plainSize, uint8_t *out, size_t capacity) {
    size_t bodySize = 1 + (plainSize - PROTOCOL_HEADER_SIZE);
    size_t total = SEALED_HEADER_SIZE + bodySize + SEALED_TAG_SIZE;
    if (total > capacity) {
      return 0;
    }

    out[0] = SEALED_VERSION;
    memcpy(&out[1], &plain[1], PROTOCOL_ID_SIZE);
    out[5] = (uint8_t)(epoch >> 8);
    out[6] = (uint8_t)(epoch & 0xFF);
    out[7] = plain[6];
    out[8] = plain[7];

    uint8_t *body = &out[SEALED_HEADER_SIZE];
    body[0] = plain[5];  // the sensor count
    memcpy(&body[1], &plain[PROTOCOL_HEADER_SIZE], plainSize - PROTOCOL_HEADER_SIZE);

    uint8_t nonce[12] = {0};
    memcpy(nonce, &out[1], 8);
    uint8_t *tag = &out[SEALED_HEADER_SIZE + bodySize];

#if defined(ARDUINO_ARCH_ESP32)
    mbedtls_gcm_context gcm;
    mbedtls_gcm_init(&gcm);
    int result = mbedtls_gcm_setkey(&gcm, MBEDTLS_CIPHER_ID_AES, key, SEALED_KEY_SIZE * 8);
    if (result == 0) {
      // In place: mbedTLS allows the output to be exactly the input.
      result = mbedtls_gcm_crypt_and_tag(&gcm, MBEDTLS_GCM_ENCRYPT, bodySize,
                                         nonce, sizeof(nonce), out, SEALED_HEADER_SIZE,
                                         body, body, SEALED_TAG_SIZE, tag);
    }
    mbedtls_gcm_free(&gcm);
    if (result != 0) {
      return 0;
    }
#else
    // The constant-time AES and GHASH, since the key is a secret.
    br_aes_ct_ctr_keys aes;
    br_aes_ct_ctr_init(&aes, key, SEALED_KEY_SIZE);
    br_gcm_context gcm;
    br_gcm_init(&gcm, &aes.vtable, br_ghash_ctmul32);
    br_gcm_reset(&gcm, nonce, sizeof(nonce));
    br_gcm_aad_inject(&gcm, out, SEALED_HEADER_SIZE);
    br_gcm_flip(&gcm);
    br_gcm_run(&gcm, 1, body, bodySize);
    br_gcm_get_tag(&gcm, tag);
#endif
    return total;
  }
};
