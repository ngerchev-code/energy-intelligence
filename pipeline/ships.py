"""
Tankers and LNG carriers around Bulgaria (Black Sea, Straits, Aegean, Eastern Mediterranean) from live AIS.

Source: aisstream.io (free real-time AIS over WebSocket; needs the AISSTREAM_API_KEY secret, which only the
owner can create). As aisstream asks, the key is used only here, on the server, never in the app.

Each 15-minute run listens for LISTEN_S seconds and:
  - learns ship identity from ShipStaticData (AIS message 5): name, IMO, AIS ship type, destination, draught;
  - keeps a registry of tankers (AIS ship type 80-89) across runs;
  - records positions (PositionReport) of registered tankers and keeps a 48-hour track per ship.
Classification "LNG / LPG / нефт" is automatic (name, destination); it is labelled as such in the app.
AIS coverage comes from terrestrial receivers: far from the coast a ship can disappear for hours. That is shown
as "последен сигнал преди X ч.", never filled in.
Standard library only (a minimal RFC 6455 client).
"""
from __future__ import annotations

import base64
import datetime as dt
import json
import os
import socket
import ssl
import struct
import time

HOST = "stream.aisstream.io"
PATH = "/v0/stream"
UA = "EnergyIntelligenceBulgaria/1.0 (+https://github.com/ngerchev-code/energy-intelligence)"
LISTEN_S = int(os.environ.get("AIS_LISTEN_S", "90"))
TRACK_H = 48
REGISTRY_DAYS = 21

# [[lat_min, lon_min], [lat_max, lon_max]] as aisstream expects ([[lat, lon], [lat, lon]]).
BOXES = [
    [[40.5, 27.2], [47.2, 42.0]],   # Black Sea
    [[39.5, 25.5], [41.5, 30.0]],   # Dardanelles, Marmara, Bosphorus
    [[34.0, 19.0], [40.9, 30.0]],   # Aegean and south of Crete
    [[30.5, 30.0], [37.5, 36.5]],   # Levant, Ceyhan, Egypt LNG
]

LNG_HINTS = ("ALEXANDROUPOLIS", "REVITHOUSSA", "ALIAGA", "EREGLISI", "SAROS", "DORTYOL", "DAMIETTA", "IDKU",
             "HAMINA", "GRIMSTAD")


def iso(t: dt.datetime) -> str:
    return t.astimezone(dt.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")


# ---------------------------------------------------------------- minimal websocket client

def ws_frame(payload: bytes, opcode: int = 1, mask_key: bytes | None = None) -> bytes:
    """Client frame (always masked, per RFC 6455)."""
    mask_key = mask_key or os.urandom(4)
    n = len(payload)
    head = bytes([0x80 | opcode])
    if n < 126:
        head += bytes([0x80 | n])
    elif n < 65536:
        head += bytes([0x80 | 126]) + struct.pack(">H", n)
    else:
        head += bytes([0x80 | 127]) + struct.pack(">Q", n)
    masked = bytes(b ^ mask_key[i % 4] for i, b in enumerate(payload))
    return head + mask_key + masked


class Reader:
    def __init__(self, sock):
        self.sock, self.buf = sock, b""

    def _need(self, n: int) -> bytes:
        while len(self.buf) < n:
            chunk = self.sock.recv(65536)
            if not chunk:
                raise ConnectionError("closed")
            self.buf += chunk
        out, self.buf = self.buf[:n], self.buf[n:]
        return out

    def frame(self) -> tuple[int, bool, bytes]:
        b0, b1 = self._need(2)
        fin, op, masked, n = bool(b0 & 0x80), b0 & 0x0F, bool(b1 & 0x80), b1 & 0x7F
        if n == 126:
            n = struct.unpack(">H", self._need(2))[0]
        elif n == 127:
            n = struct.unpack(">Q", self._need(8))[0]
        key = self._need(4) if masked else None
        data = self._need(n)
        if key:
            data = bytes(b ^ key[i % 4] for i, b in enumerate(data))
        return op, fin, data

    def messages(self, sock):
        """Yield complete text/binary messages; answer pings; stop on close."""
        parts, kind = [], None
        while True:
            op, fin, data = self.frame()
            if op == 9:
                sock.sendall(ws_frame(data, 10))
                continue
            if op == 10:
                continue
            if op == 8:
                return
            if op in (1, 2):
                parts, kind = [data], op
            elif op == 0:
                parts.append(data)
            if fin and kind:
                yield b"".join(parts)
                parts, kind = [], None


def connect(api_key: str, timeout: float = 20):
    raw = socket.create_connection((HOST, 443), timeout=timeout)
    sock = ssl.create_default_context().wrap_socket(raw, server_hostname=HOST)
    key = base64.b64encode(os.urandom(16)).decode()
    sock.sendall((f"GET {PATH} HTTP/1.1\r\nHost: {HOST}\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                  f"Sec-WebSocket-Key: {key}\r\nSec-WebSocket-Version: 13\r\nUser-Agent: {UA}\r\n\r\n").encode())
    head = b""
    while b"\r\n\r\n" not in head:
        chunk = sock.recv(4096)
        if not chunk:
            raise ConnectionError("no handshake")
        head += chunk
    status, rest = head.split(b"\r\n", 1)[0], head.split(b"\r\n\r\n", 1)[1]
    if b" 101 " not in status:
        raise ConnectionError(f"handshake: {status.decode(errors='replace')}")
    sub = {"APIKey": api_key, "BoundingBoxes": BOXES, "FilterMessageTypes": ["PositionReport", "ShipStaticData"]}
    sock.sendall(ws_frame(json.dumps(sub).encode()))  # must arrive within 3 s
    r = Reader(sock)
    r.buf = rest
    return sock, r


# ---------------------------------------------------------------- model

def classify(name: str, dest: str, ais_type: int | None) -> str:
    n, d = (name or "").upper(), (dest or "").upper()
    if "LNG" in n or "LNG" in d or any(h in d for h in LNG_HINTS) and "LPG" not in n:
        return "lng"
    if "LPG" in n or " GAS" in f" {n}" or "LPG" in d:
        return "lpg"
    if ais_type is not None and 80 <= ais_type <= 89:
        return "oil"
    return "other"


def apply(msg: dict, reg: dict, tracks: dict, now: dt.datetime) -> None:
    mt = msg.get("MessageType")
    md = msg.get("MetaData") or {}
    mmsi = str(md.get("MMSI") or "")
    if not mmsi:
        return
    if mt == "ShipStaticData":
        s = (msg.get("Message") or {}).get("ShipStaticData") or {}
        t = s.get("Type")
        if t is None or not (80 <= int(t) <= 89):
            return
        dim = s.get("Dimension") or {}
        length = (dim.get("A") or 0) + (dim.get("B") or 0)
        name = (s.get("Name") or md.get("ShipName") or "").strip()
        dest = (s.get("Destination") or "").strip()
        reg[mmsi] = dict(mmsi=mmsi, name=name, imo=s.get("ImoNumber") or None, ais_type=int(t),
                         kind=classify(name, dest, int(t)), destination=dest or None,
                         draught_m=s.get("MaximumStaticDraught") or None, length_m=length or None,
                         seen=iso(now))
    elif mt == "PositionReport" and mmsi in reg:
        p = (msg.get("Message") or {}).get("PositionReport") or {}
        lat, lon = p.get("Latitude"), p.get("Longitude")
        if lat is None or lon is None or abs(lat) > 90 or abs(lon) > 180:
            return
        tr = tracks.setdefault(mmsi, [])
        point = [iso(now), round(lat, 4), round(lon, 4), p.get("Sog"), p.get("Cog")]
        if tr and tr[-1][0][:15] == point[0][:15]:  # one point per 10 minutes
            tr[-1] = point
        else:
            tr.append(point)
        reg[mmsi]["seen"] = iso(now)


def prune(reg: dict, tracks: dict, now: dt.datetime) -> None:
    cut_t = iso(now - dt.timedelta(hours=TRACK_H))
    cut_r = iso(now - dt.timedelta(days=REGISTRY_DAYS))
    for m in list(tracks):
        tracks[m] = [p for p in tracks[m] if p[0] >= cut_t]
        if not tracks[m]:
            del tracks[m]
    for m in list(reg):
        if reg[m].get("seen", "") < cut_r:
            del reg[m]


def listen(api_key: str, reg: dict, tracks: dict, seconds: int) -> int:
    sock, r = connect(api_key)
    sock.settimeout(15)
    n, end = 0, time.time() + seconds
    try:
        for raw in r.messages(sock):
            try:
                msg = json.loads(raw)
            except ValueError:
                continue
            if "error" in msg:
                raise RuntimeError(f"aisstream: {msg['error']}")
            apply(msg, reg, tracks, dt.datetime.now(dt.timezone.utc))
            n += 1
            if time.time() > end:
                break
    finally:
        try:
            sock.sendall(ws_frame(b"", 8))
            sock.close()
        except OSError:
            pass
    return n


def build(prev: dict | None, now: dt.datetime, api_key: str, log=print) -> dict:
    prev = prev or {}
    base = dict(source="aisstream.io (AIS в реално време)", source_url="https://aisstream.io", kind="measured",
                unit="позиция", resolution="≈10 мин", license="aisstream.io, безплатен поток с посочване на източника",
                note="Позиции от наземни AIS приемници; далеч от брега корабът може да липсва часове. "
                     "Типът „LNG / LPG / нефт“ е разпознат автоматично по име и пристанище.",
                boxes=BOXES)
    if not api_key:
        return dict(base, status="no_key", generated_at=iso(now), ships=[],
                    message="Очаква ключ AISSTREAM_API_KEY в GitHub Secrets (безплатна регистрация в aisstream.io).")
    reg = {s["mmsi"]: {k: v for k, v in s.items() if k != "track"} for s in prev.get("registry", [])}
    tracks = {s["mmsi"]: s.get("track", []) for s in prev.get("ships", [])}
    status, msg, n = "ok", None, 0
    try:
        n = listen(api_key, reg, tracks, LISTEN_S)
    except Exception as e:
        status, msg = "error", str(e)[:300]
        log(f"ships failed: {e}")
    prune(reg, tracks, now)
    ships = [dict(reg[m], track=tracks[m]) for m in tracks if m in reg]
    ships.sort(key=lambda s: s["track"][-1][0], reverse=True)
    return dict(base, status=status, message=msg, generated_at=iso(now), retrieved_at=iso(now), messages=n,
                ships=ships, registry=list(reg.values()))
