#!/usr/bin/env python3
"""Sends a test measurement packet to the server without a real device.

    ./send-test-packet.py                       # localhost:5555, default data
    ./send-test-packet.py --host 10.0.0.5 --device TALO
    ./send-test-packet.py --sensor ULK=-3.2,88.1

Sealed (protocol version 3), as an encrypted device sends — needs the device's
key, which only the database knows (device_key.current_key or pending_key), and
the "cryptography" package:

    ./send-test-packet.py --device AB2C --key 00112233445566778899aabbccddeeff --epoch 7

The server refuses a sealed packet whose epoch and sequence are not newer than
the last one it accepted, so raise --epoch or --sequence to send another.
"""

import argparse
import socket
import struct

VERSION = 1
TEMPERATURE_INVALID = -0x8000
HUMIDITY_INVALID = 0xFFFF


def encode_id(value):
    return value.encode("ascii")[:4].ljust(4, b" ")


def encode_sensor(sensor_id, temperature, humidity):
    raw_temperature = TEMPERATURE_INVALID if temperature is None else round(temperature * 100)
    raw_humidity = HUMIDITY_INVALID if humidity is None else round(humidity * 100)
    return encode_id(sensor_id) + struct.pack(">hH", raw_temperature, raw_humidity)


def build_packet(device_id, sequence, sensors):
    header = struct.pack(">B", VERSION) + encode_id(device_id) + struct.pack(">BH", len(sensors), sequence)
    return header + b"".join(encode_sensor(*sensor) for sensor in sensors)


# Version 2's field types, for the body a sealed packet carries.
FIELD_TEMPERATURE = 1
FIELD_HUMIDITY = 2


def encode_body_v2(sensors):
    """The sensor count and version 2 records: what version 3 seals."""
    body = struct.pack(">B", len(sensors))
    for sensor_id, temperature, humidity in sensors:
        fields = []
        if temperature is not None:
            fields.append(struct.pack(">Bh", FIELD_TEMPERATURE, round(temperature * 100)))
        if humidity is not None:
            fields.append(struct.pack(">BH", FIELD_HUMIDITY, round(humidity * 100)))
        body += encode_id(sensor_id) + struct.pack(">B", len(fields)) + b"".join(fields)
    return body


def build_sealed_packet(device_id, epoch, sequence, sensors, key):
    """Protocol version 3: see SealedPacket.java and Sealing.h."""
    from cryptography.hazmat.primitives.ciphers.aead import AESGCM
    header = struct.pack(">B", 3) + encode_id(device_id) + struct.pack(">HH", epoch, sequence)
    nonce = header[1:9] + bytes(4)
    return header + AESGCM(key).encrypt(nonce, encode_body_v2(sensors), header)


def parse_sensor(text):
    """ULK=-3.2,88.1 or ULK=-3.2, (humidity omitted)"""
    sensor_id, _, values = text.partition("=")
    temperature, _, humidity = values.partition(",")
    return (
        sensor_id,
        float(temperature) if temperature else None,
        float(humidity) if humidity else None,
    )


def main():
    parser = argparse.ArgumentParser(description=__doc__,
                                     formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--host", default="127.0.0.1")
    parser.add_argument("--port", type=int, default=5555)
    parser.add_argument("--device", default="TEST")
    parser.add_argument("--sequence", type=int, default=1)
    parser.add_argument("--sensor", action="append", type=parse_sensor,
                        help="ID=temperature,humidity — may be repeated")
    parser.add_argument("--key", type=bytes.fromhex,
                        help="the device's 16-byte key in hex: send a sealed packet")
    parser.add_argument("--epoch", type=int, default=1,
                        help="the boot epoch of a sealed packet")
    args = parser.parse_args()

    sensors = args.sensor or [
        ("DHT", 25.6, 35.7),
        ("RBF", 24.93, 40.77),
        ("ULK", -3.2, 88.1),
    ]

    if args.key:
        packet = build_sealed_packet(args.device, args.epoch, args.sequence, sensors, args.key)
    else:
        packet = build_packet(args.device, args.sequence, sensors)
    with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as sock:
        sock.sendto(packet, (args.host, args.port))

    print(f"Sent {len(packet)} bytes to {args.host}:{args.port}")
    print(f"  device {args.device}, sequence {args.sequence}, {len(sensors)} sensors")
    print(f"  {packet.hex(' ')}")


if __name__ == "__main__":
    main()
