# Encrypted and authenticated packets (protocol v3)

> **Built, 2026-11**, together with `user-authentication.md`. What follows is the
> plan as it stood before; where the build differs from it:
>
> - **AES-128-GCM, not ChaCha20-Poly1305.** The plan allowed either. GCM is in
>   the JDK, in the ESP32's mbedTLS and in arduino-pico's BearSSL without adding
>   anything, and its 16-byte key matches the plan; ChaCha20 takes 32. The
>   packet layout and the 18 extra bytes are as planned.
> - **The key is stored when the build succeeds**, not when it is asked for, and
>   so is the ownership an encrypted build takes. A failed build changes nothing,
>   and two accounts racing for one free ID cannot both win: the later finish is
>   told the ID was taken meanwhile.
> - **A self-test.** `Sealing.h` carries a test vector computed by the JDK. Each
>   device seals it at boot and sends nothing if the result differs;
>   `SealingSyncTest` checks the same vector against the server. The Pico's
>   BearSSL path was also compiled for a PC and run: its packet is opened in
>   `SealedPacketTest`. The ESP32's mbedTLS path compiles for the S3 and the C3
>   but has not been run on a chip — the self-test is what would catch it.
> - **The transport's send length is 16 bits now.** A sealed packet can pass
>   255 bytes, which the Pico's `Transport::send` could not take.
> - **When the epoch runs out** (65 536 cold starts) the device stops sending, as
>   planned; when the sequence wraps, the epoch moves on.

## Why

Packets travel as plain UDP. Anybody can send one under any device identifier,
and `PacketDecoder` says as much: the data must not be trusted beyond showing
it. It already is trusted beyond that — push alerts and degree-day counters run
on it — so a forged packet can raise a false frost alarm or hide a real one.

**Authentication is the point. Confidentiality comes along for free:** with an
AEAD cipher the ciphertext is exactly as long as the plaintext, so hiding the
readings costs nothing beyond what proving their origin costs. Temperatures do
say whether somebody is at the cottage, so that is worth having.

## Scope

- **In:** firmware built on the server's firmware page for `temperature-reader`
  (Pico 2 W, WiFi or NB-IoT) and `esp32-reader`.
- **Out:** Arduino IDE builds, `pico-sleeper` and LoRa. They keep sending
  version 2 (or 1), and the server keeps accepting it.
- **Opt-in, for signed-in users:** the build page gets a checkbox, "Encrypt
  and sign transmissions", off by default to begin with. It is offered only to
  a user signed in with a passkey, and the build makes the device theirs — see
  [Who may build an encrypted device](#who-may-build-an-encrypted-device).

## What it costs on the wire

Measured against today's version 2 payload. The IP and UDP headers (28 bytes)
are counted in the percentages, because they are part of what a metered
connection bills.

| Option | Extra bytes per packet | Notes |
|---|---|---|
| HMAC-SHA256 truncated to 8 bytes, + 2-byte boot epoch | +10 | Authentication only |
| AES-CCM with an 8-byte tag (RFC 3610), + epoch | +10 | Encrypted as well, but the JDK has no CCM: needs BouncyCastle |
| **ChaCha20-Poly1305 / AES-GCM, 16-byte tag, + epoch** | **+18** | **Chosen.** Native in the JDK, in mbedTLS (ESP32) and in BearSSL (arduino-pico) |
| Ed25519 signature, + epoch | +66 | An asymmetric key buys nothing here: the server is trusted and builds the firmware anyway |
| DTLS 1.2 PSK | ~+29 per record, **plus a 0.5–1 kB handshake** | Deep sleep and NB-IoT NAT timeouts mean a fresh handshake per send in practice. Estimated, not measured |

| Device | v2 today | v3 (+18) |
|---|---|---|
| one RuuviTag | 25 | 43 |
| one Ruuvi Air | 37 | 55 |
| three RuuviTags | 59 (87 on the wire) | 77 (105 on the wire, +21 %) |
| the largest possible packet | 264 | 282 |

Every case stays well inside the ~508 bytes a UDP datagram carries safely. At a
five-minute interval three tags go from about 0.75 MB to 0.91 MB a month. On
NB-IoT the energy goes into waking the radio and attaching, not into eighteen
more bytes in a datagram that is being sent anyway.

## Packet format

```
0      version   = 3                  ┐
1..4   deviceId                       │ clear text, authenticated as
5..6   epoch     uint16               │ associated data
7..8   sequence  uint16               ┘
9..    encrypted: count(1) + the version 2 sensor records, unchanged
end    tag, 16 bytes
```

- **Cipher:** ChaCha20-Poly1305 (RFC 8439). AES-GCM is equally acceptable if
  hardware AES turns out to matter; the first implementation step is to confirm
  that the chosen one builds and runs on both boards.
- **Nonce, 12 bytes:** `deviceId(4) ‖ epoch(2) ‖ sequence(2) ‖ 0x00000000`.
  Built from the header, so nothing extra is sent for it.
- **No key identifier:** the device identifier already says which key to use.
- **The body is version 2's.** The decrypted bytes are exactly what
  `readSensors` reads today; v3 is an envelope, not a new record format.

## The rule everything else serves: a nonce is never reused

Reusing a nonce under the same key is catastrophic with both candidate ciphers
— it leaks the XOR of two plaintexts and lets tags be forged. Today's sequence
number is not enough on its own: on the Pico it lives in RAM and restarts at
zero on every boot.

- **Boot epoch.** A 16-bit counter, incremented and persisted *before* the
  first send after a cold start: `Preferences`/NVS on the ESP32, EEPROM
  emulation on the Pico. One flash write per boot.
- **The ESP32's sequence stays in `RTC_DATA_ATTR`**, as now, so waking from
  deep sleep is not a boot and costs no flash write.
- **Sequence wraps → epoch increments.** At five minutes that is every 227 days.
- **Epoch wraps → the device stops sending.** 65 536 cold starts; reflashing
  is the remedy.
- **The server accepts a packet only if (epoch, sequence) is greater than the
  last accepted pair.** The same check is the replay protection.

## Keys: a new one for every build

The server holds the key regardless — it is what checks the packets — and the
server is trusted, so keys are stored in the database as they are.

A rebuild does **not** reuse the previous key, because of how the ESP32 is
flashed: the merged image is written from address zero, and the gap between
the partition table and the application, where the default partition layout
keeps NVS (0x9000), is `0xFF` in it. Every web flash therefore wipes the boot
epoch. With the same key, the new firmware would start again from (epoch,
sequence) pairs the old one already used. The server cannot hand out a safe
starting epoch either: it knows the packets that arrived, not the ones that
were sent and lost.

So every build gets a fresh key, and the device row has two slots for it:

| Column | Meaning |
|---|---|
| `current_key` | The key the device's packets verify with now |
| `pending_key` | The newest build's key, not yet seen in use |

- A build writes its key to `pending_key`. `current_key` is untouched, so a
  build that is never flashed breaks nothing.
- When a packet first verifies with `pending_key`, it becomes `current_key`,
  `pending_key` is cleared and the replay counter starts over.
- The old firmware stops being accepted at the moment the new one starts
  sending. Keys rotate as a side effect of reflashing, with no separate step.
- The key never goes back to the user. It exists in the firmware image only,
  which is deleted after download exactly like the WiFi password is today.

### Reflashing without encryption

Allowed for the owner, and it returns the device to plain transmission: an
unencrypted build for an identifier **deletes its keys at build time**, after
which version 2 is accepted from it again. Waiting for the first version 2
packet instead would protect nothing, because anyone can send one. A device
at access level Light or Strong is lowered to Open first (see
`user-authentication.md`), because those levels mean nothing over a plain wire.

### Downgrade protection

While a device has a `current_key`, its version 1 and 2 packets are rejected.
Without this, encryption would stop nobody: a forger would simply send version 2.

## Who may build an encrypted device

Without a rule here, encryption would protect nothing: anybody could type an
existing device's identifier into the build page, get a key into
`pending_key`, and own the identifier as soon as their own device sent its
first packet.

So **an encrypted build requires a signed-in account**, and the device is
bound to that account, not to a browser's `ClientId`:

- **A new identifier** becomes the account's at its first encrypted build.
- **An identifier owned by somebody else** cannot be built for, encrypted or
  not. The build page says the identifier is taken.
- **The owner can build again from any browser** they sign in on — to update
  the firmware, or to flash a replacement for a broken device under the same
  identifier. The replacement's key goes to `pending_key` and takes over from
  the broken device's when it first reports; no data or settings move,
  because the identifier did not change.
- **Ownership can be handed over** (a cottage sold, for instance); the flow is
  in `user-authentication.md`. The previous owner downloaded a firmware image
  holding the current key and may still have it, so the handover suggests a
  rebuild to the new owner — which rotates the key.

Anonymous plain builds stay exactly as they are, including for identifiers
nobody owns.

## Work, in order

### 1. A spike on both boards
ChaCha20-Poly1305 (or AES-GCM) through mbedTLS on the ESP32 and BearSSL on
arduino-pico: builds, gives the same result as the JDK for one test vector,
and how long sealing takes.

### 2. Protocol
- `Protocol.h` in `temperature-reader` and `esp32-reader`: the version 3
  constants and a `SealedPacket` that wraps the existing `MeasurementPacket`.
  Identical in both, as now.
- A shared test vector (key, epoch, sequence, plaintext, expected packet) that
  both the C side and Java check, in the spirit of `ProtocolSyncTest`.

### 3. Firmware
- `config.h.example`: `DEVICE_KEY[16]` and a commented-out
  `#define ENCRYPT_PACKETS`. Without the macro the device sends version 2.
- Boot epoch persistence as above.

### 4. Server
- `V15__device_key.sql`: `device_id` (unique), `current_key`, `pending_key`,
  `last_epoch`, `last_sequence`, `updated_at`.
- `FirmwareRequest` gains `encrypt`. `ConfigHeader` switches the macro the same
  way as `SLEEP_BETWEEN_SENDS` and writes the key with a `byte[]` variant of
  `byteArray`.
- `FirmwareBuilds`: refuses an identifier owned by another account. With
  `encrypt` — which requires a signed-in account — it generates the key with
  `SecureRandom` and stores it in `pending_key`, and records ownership, in the
  same transaction as the `firmware_build` row. Without `encrypt`, it deletes
  any keys for the identifier.
- A `PacketOpener` between `UdpReceiver` and `PacketDecoder`. It looks up the
  key, tries `current_key` then `pending_key`, checks ordering, decrypts, and
  hands the body to `readSensors`. It applies the downgrade rule to version 1
  and 2 packets. Keys are cached, since every packet needs one.
- `PacketDecoder`'s note on being unauthenticated is rewritten.
- UI: the build page's checkbox; on the device card or settings, a sign that
  the device's transmissions are encrypted.

### 5. Tests
`PacketOpener` with: a wrong tag, a replay, an older epoch, promotion of the
pending key, rejection of version 2 from a keyed device, and acceptance of
version 2 again after an unencrypted rebuild. `send-test-packet.py` learns to
send version 3.

Ownership tests (a refused build for somebody else's identifier, a rebuild by
the owner from a second browser) belong to `user-authentication.md`'s work.
