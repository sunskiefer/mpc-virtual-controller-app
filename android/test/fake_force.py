#!/usr/bin/env python3
"""Build test only: stands in for a Force. SSH (port 22), the add-in's HTTP answers through it, the USB light reader and
Akai Remote Screen (7447). Everything the app sends is written to the log, one JSON line each.
  fake_force.py <mode: inside|stock|beside|force2|viewer: only Remote Screen, no SSH> <public key> <screen png> <log> <host key>"""
import asyncio, hashlib, io, json, os, struct, sys, time
import asyncssh
from PIL import Image
MODE, PUB, PNG, LOG, HOSTKEY = sys.argv[1:6]
PORT = 22
VIEWPW = os.environ.get("VIEWPW", "")          # Akai's Remote Screen password
AUTH = os.environ.get("AUTH", "none")        # none, empty (password ""), pass (password secret1)
ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
names = [l.split("=")[0].strip() for l in open(os.path.join(ROOT, "buttons_force.conf")) if "=" in l and l[0] != "#"]
log = open(LOG, "a", buffering=1); t0 = time.time()
def rec(*a): log.write(json.dumps([round(time.time() - t0, 3)] + list(a)) + "\n")
state = {"installed": MODE == "inside", "running": False}
INSIDE_MD5 = "eac4dba165d872a1f4835deeae36639d"

def rgb(ids): # pad colour SysEx
    d = bytearray()
    for i, r, g, b in ids: d += bytes([i, r, g, b])
    return bytes([0xF0, 0x47, 0x7F, 0x40, 0x65, len(d) >> 7, len(d) & 127]) + bytes(d) + b"\xF7"
sys.path.insert(0, ROOT)
from force_font5x7 import FONT5X7, FORCE_GLYPHS
def oled(i, name, val):
    px = [bytearray(128) for _ in range(4)]
    x = (128 - len(name) * 6) // 2
    for ch in name:
        g = FORCE_GLYPHS.get(ch) or FONT5X7[ord(ch) * 5:ord(ch) * 5 + 5]
        for c in g: px[1][x] = c & 127; x += 1
        x += 1
    for c in range(128): px[3][c] = 0x3C if c < 128 * val else 0x24
    return b"".join(bytes(p) for p in px)
def oled_msg(i, data):
    d = bytes([i, 0, 3, 0, 127]) + b"".join(bytes([b >> 4, b & 15]) for b in data)
    return bytes([0xF0, 0x47, 0x7F, 0x40, 0x0C, len(d) >> 7, len(d) & 127]) + d + b"\xF7"
def usbmidi(m):
    out = bytearray()
    for i in range(0, len(m), 3):
        c = m[i:i + 3]; last = i + 3 >= len(m)
        out += bytes([4 if not last else 4 + len(c)]) + c + bytes(3 - len(c))
    return bytes(out)
KN = ["DRIVE", "CUTOFF", "DETUNE", "VCA ENV", "FM LVL", "SUB LVL", "NOISE LVL", "WAVE"]
COL = [(127, 34, 20), (127, 70, 20), (127, 127, 20), (30, 127, 60), (20, 110, 127), (30, 50, 127), (90, 40, 127), (127, 40, 110)]
msgs = [rgb([(r * 8 + c, *[v if (r + c) % 2 else v // 4 for v in COL[c]]) for c in range(8)]) for r in range(2, 8)]
msgs += [rgb([(72 + c, *COL[c]) for c in range(8)]), rgb([(64, 127, 127, 127), (70, 0, 40, 0)])]
msgs += [oled_msg(i, oled(i, n, (i + 1) / 9)) for i, n in enumerate(KN)]
lights = {82: 3, 3: 4, 116: 3, 9: 1}

async def http(r, w):
    try:
        line = (await r.readline()).decode().split(); n = 0
        while True:
            h = (await r.readline()).decode().strip()
            if not h: break
            if h.lower().startswith("content-length:"): n = int(h[15:])
        body = await r.readexactly(n) if n else b""
        path = line[1]; code, out = 200, "ok"
        if path == "/info": out = json.dumps({"version": "fvc-r1 test" if MODE == "force2" else "1.5"})
        elif path == "/buttons": out = json.dumps(names); rec("ready")
        elif path == "/mcp":
            t = "Sent straight into MPC's input" if MODE in ("inside", "stock") else "Sent through the panel port"
            out = json.dumps({"jsonrpc": "2.0", "id": 1, "result": {"content": [{"type": "text", "text": t}]}})
        elif path == "/leds" and MODE in ("inside", "stock"): out = json.dumps({"cc": {"1:%d" % k: v for k, v in lights.items()}, "rgb": {}})
        elif path.startswith("/panel") and MODE == "force2":
            since = int(path.split("=")[1])
            out = "seq 5\n" + ("" if since else "\n".join("%d %s" % (i, m.hex()) for i, m in enumerate(msgs + [bytes([0xB0, k, v]) for k, v in lights.items()])))
        elif path.startswith("/input"): code, out = 404, "no"
        elif path.startswith("/cc") and MODE == "beside": code, out = 404, "no such route"
        elif path.split("?")[0] in ("/button", "/turn", "/dial", "/cc", "/set", "/down", "/move", "/up"): rec("http", path)
        else: code, out = 404, "no"
        b = out.encode(); w.write(b"HTTP/1.1 %d X\r\nContent-Length: %d\r\nConnection: close\r\n\r\n" % (code, len(b)) + b); await w.drain()
    except Exception as e: rec("error", repr(e))
    finally: w.close()

async def command(p):
    c = p.command
    def end(out="", code=0): p.stdout.write(out.encode()); p.exit(code)
    if "device-tree/model" in c: end("aarch64\n" if MODE == "force2" else "armv7l\nAkai Force\n")
    elif c.startswith("[ -f /data/mpc-addins/force-virtual-controller/uninstall.sh ]"): end(INSIDE_MD5 + "  -\n" if state["installed"] else "", 0 if state["installed"] else 1)
    elif "for f in /proc" in c: end(code=0 if state["installed"] else 1)
    elif "1A40" in c: end(code=1)
    elif c.startswith("[ -f /data/mpc-addins/remote/standalone"): end(code=0 if MODE in ("beside", "force2") else 1)
    elif "md5sum < /tmp/fvc" in c: end(code=1)
    elif "cat > " in c:
        d = await p.stdin.read(); f = c.split("cat > ")[1].split()[0]
        rec("file", f, len(d), hashlib.md5(d).hexdigest()); end()
    elif "install.sh -y" in c and "uninstall.sh -y" not in c: rec("install", c[-60:]); await asyncio.sleep(1); state["installed"] = True; end("installed\n")
    elif "MPC_REMOTE_ADDIN_CONF" in c: rec("start"); await asyncio.sleep(3600)
    elif "idVendor" in c: end("" if MODE == "force2" else "1 3\n")
    elif c.startswith("stat -c"): end("0\n")
    elif "--dump" in c: end("L 82 3\nL 3 4\nL 9 1\nL 116 3\n")
    elif "exec /tmp/fvc/usbmon_reader" in c:
        while True:
            for m in msgs: u = usbmidi(m); p.stdout.write(("S 3 2 3 0 %d %s\n" % (len(u), u.hex())).encode())
            await asyncio.sleep(2)
    else: rec("cmd", c[:80]); end()

class Server(asyncssh.SSHServer):
    def begin_auth(self, u): return AUTH != "none"
    def password_auth_supported(self): return True
    def validate_password(self, u, p): ok = p == ("" if AUTH == "empty" else "secret1"); rec("login", ok, len(p)); return ok
    def connection_requested(self, h, port, oh, op): return True
class ConnForward: pass

LZ = __import__("lz4.block", fromlist=["x"])
async def screen(r, w):
    try:
        await scr(r, w)
    except Exception as e: rec("screen-end", repr(e)[:80])
    finally: w.close()
async def scr(r, w):
    import hmac
    def send(t, p): w.write(bytes([t]) + struct.pack("<I", len(p)) + p)
    async def get():
        h = await r.readexactly(5); return h[0], await r.readexactly(struct.unpack("<I", h[1:])[0])
    nonce = os.urandom(16); send(1, struct.pack("<IHH", 0x52435352, 2, 1 if VIEWPW else 0) + nonce)
    t, p = await get(); key = hashlib.pbkdf2_hmac("sha256", VIEWPW.encode(), b"remote-screen/v1", 10000, 32)
    ok = t == 2 and hmac.new(key, b"RSCR-client" + nonce + p[:16], hashlib.sha256).digest() == p[16:48]
    rec("screen-login", ok); send(3, b"\0\5wrong") if not ok else send(3, bytes([1 if ok else 0]) + hmac.new(key, b"RSCR-server" + nonce + p[:16], hashlib.sha256).digest())
    if not ok: await w.drain(); return
    im = Image.open(PNG).convert("RGB").resize((1280, 800)).transpose(Image.ROTATE_90)      # the panel is mounted turned: rotation 1
    send(4, struct.pack("<HH", 800, 1280) + bytes([32, 16, 8, 8, 8, 0, 8, 4]) + b"TEST" + bytes([1, 1, 0]))
    def full(seq):
        rects = []
        for y in range(0, 1280, 160):
            for x in range(0, 800, 200):
                tile = im.crop((x, y, x + 200, y + 160))
                if (x + y) // 40 % 3 == 0:
                    b = io.BytesIO(); tile.save(b, "JPEG", quality=95); rects.append((x, y, 4, b.getvalue()))
                elif (x + y) // 40 % 3 == 1: rects.append((x, y, 0, tile.convert("RGBX").tobytes("raw", "BGRX")))
                else: rects.append((x, y, 1, LZ.compress(tile.convert("RGBX").tobytes("raw", "BGRX"), store_size=False)))
        body = struct.pack("<IBH", seq, 0, len(rects))
        for x, y, c, d in rects: body += struct.pack("<HHHHBBI", x, y, 200, 160, c, 0, len(d)) + d
        send(5, body)
    full(1); seq = 1
    while True:
        try: t, p = await asyncio.wait_for(get(), 5)
        except asyncio.TimeoutError: send(9, b"\0" * 4); continue
        if t == 7: seq += 1; rec("refresh"); full(seq)
        elif t == 12: rec("touch", p[1], p[2], *struct.unpack("<hh", p[3:7]))

# SurgeXXL's own port inside the Force: takes only what the real one (src/mpe_port.h) takes, and answers as it does
smap = [0, 75, 0, 0, 75, 0]
async def surge(r, w):
    def told(): w.write(("T 111011111110011 %s Bloom\n" % " ".join(map(str, smap))).encode())
    w.write(b"SURGEXXL MPE 1\n"); told(); rec("mpe", "hello")
    try:
        while True:
            b = (await asyncio.wait_for(r.readexactly(1), 4))[0]
            if b == 0xFE: continue
            if b == 0xF0:
                m = await r.readexactly(7)
                if m[6] != 0xF7 or m[0] != 0x7D or max(m[:6]) > 127: rec("error", "mpe " + m.hex()); continue
                rec("mpe", *m[1:6])
                if m[1] == 1: smap[m[2] * 3:m[2] * 3 + 3] = m[3:6]; told()
            elif b >= 0x80: m = await r.readexactly(2); rec("mpe-midi", b, *m)
            else: rec("error", "mpe byte %02x" % b)
    except Exception as e: rec("mpe", "bye", repr(e)[:60])
    finally: w.close()

async def main():
    if os.environ.get("SURGE", "1") == "1": await asyncio.start_server(surge, "127.0.0.1", 6761)
    await asyncio.start_server(http, "127.0.0.1", 6721)
    await asyncio.start_server(screen, "0.0.0.0", 7447)
    if MODE != "viewer": await asyncssh.create_server(Server, "0.0.0.0", PORT, server_host_keys=[HOSTKEY], process_factory=command, encoding=None)
    print("ready", flush=True); await asyncio.sleep(1e9)
asyncio.run(main())
