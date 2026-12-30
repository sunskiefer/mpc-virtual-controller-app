#!/usr/bin/env python3
"""Runs the finished APK on an emulated tablet against fake_force.py and checks what reaches the Force.
  drive.py <apk> <the 1.0.6 apk> <work folder>      (emulator running, adb root, port 22 free, run as root)"""
import base64, io, json, os, re, subprocess, sys, threading, time
from PIL import Image
APK, OLD, W = sys.argv[1:4]; HERE = os.path.dirname(os.path.abspath(__file__)); ROOT = os.path.dirname(os.path.dirname(HERE)); P = "com.lcronx.fvc"
os.makedirs(W, exist_ok=True); os.chdir(W); fails = []; srv = None
def sh(*a, **k): return subprocess.run(a, capture_output=True, timeout=k.pop("timeout", 120), **k).stdout
def adb(c, timeout=300): return sh("adb", "shell", c, timeout=timeout).decode("utf-8", "replace")
def check(what, ok, more=""):
    print(("PASS  " if ok else "FAIL  ") + what + ("" if ok else "   " + str(more)[:600]), flush=True)
    if not ok: fails.append(what)
def serve(mode, auth="none", viewpw=""):
    global srv
    if srv: srv.kill(); srv.wait()
    open("log.txt", "w").close()
    srv = subprocess.Popen([sys.executable, os.path.join(HERE, "fake_force.py"), mode, "keys.pub", os.path.join(ROOT, "screenshots", "force-big-screen.png"), "log.txt", "hostkey"], stdout=subprocess.PIPE, stderr=open("srv.err", "a"), env=dict(os.environ, AUTH=auth, VIEWPW=viewpw))
    srv.stdout.readline()
def log(kind=None): return [e for e in map(json.loads, open("log.txt")) if kind is None or e[1] == kind]
def paths(): return [e[2] for e in log("http")]
def wait(f, s=60):
    end = time.time() + s
    while time.time() < end:
        try:
            if f(): return True
        except Exception: pass
        time.sleep(.5)
    return False
def png(name, show=True):
    im = Image.open(io.BytesIO(sh("adb", "exec-out", "screencap", "-p"))).convert("RGB"); im.save(name + ".png")
    if show:
        b = io.BytesIO(); im.resize((1280, 1280 * im.height // im.width), Image.LANCZOS).save(b, "JPEG", quality=72); t = base64.b64encode(b.getvalue()).decode()
        print("IMG-START " + name); [print("IMG " + t[i:i + 3000]) for i in range(0, len(t), 3000)]; print("IMG-END", flush=True)
    return im
def forces(l, last):
    """The app's own saved list, written as the app writes it."""
    v = json.dumps(l).replace('"', "&quot;")
    open("fvc.xml", "w").write("<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n<string name=\"forces\">%s</string>\n<int name=\"last\" value=\"%d\" />\n</map>\n" % (v, last))
    adb("am force-stop " + P); own = adb("stat -c %U /data/data/" + P).strip()
    adb("mkdir -p /data/data/%s/shared_prefs /data/data/%s/files" % (P, P))
    sh("adb", "push", "fvc.xml", "/data/data/%s/shared_prefs/fvc.xml" % P)
    adb("chown -R %s:%s /data/data/%s/shared_prefs /data/data/%s/files; restorecon -R /data/data/%s" % (own, own, P, P, P))
def launch(): adb("am start -n %s/.MainActivity" % P)
def ui():
    adb("uiautomator dump /sdcard/u.xml"); return adb("cat /sdcard/u.xml")
def tap(text, s=30):
    def go():
        m = ([None] + list(re.finditer(r'text="([^"]*%s[^"]*)"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"' % text, ui(), re.I)))[-1]
        if not m: return False
        a = list(map(int, m.groups()[1:])); adb("input tap %d %d" % ((a[0] + a[2]) // 2, (a[1] + a[3]) // 2)); return True
    ok = wait(go, s); check("tapped '%s'" % text, ok); return ok
def typed(t):   # the keyboard slides in and moves the box: wait for it before typing and before OK
    time.sleep(2.5); adb("input text " + t); time.sleep(1.5); tap("OK")
def early():
    if crashed(): check("no crash", False, sh("adb", "logcat", "-d", "-b", "crash").decode("utf-8", "replace")[-2500:]); print("RESULT crashed"); srv.kill(); sys.exit(1)
def crashed(): return P in sh("adb", "logcat", "-d", "-b", "crash").decode("utf-8", "replace")

sh("ssh-keygen", "-q", "-t", "ed25519", "-N", "", "-f", "key"); sh("ssh-keygen", "-q", "-t", "ed25519", "-N", "", "-f", "hostkey"); os.system("cat key.pub > keys.pub")
FP = "ssh-ed25519 " + sh("ssh-keygen", "-l", "-f", "hostkey.pub").decode().split()[1]
sdk = int(adb("getprop ro.build.version.sdk"))
size = [int(v) for v in re.findall(r"(\d+)x(\d+)", adb("wm size"))[-1]]; print("sdk", sdk, "size", size, "net", adb("ip -o -4 addr").replace("\n", " / "))
k = min(size[0] / 2560, size[1] / 1600); ox, oy = (size[0] - 2560 * k) / 2, (size[1] - 1600 * k) / 2
X = lambda x: round(ox + x * k); Y = lambda y: round(oy + y * k)
p1 = json.load(open(HERE + "/../assets/page1.json")); p2 = json.load(open(HERE + "/../assets/page2.json")); p3 = json.load(open(HERE + "/../assets/page3.json")); mid = {n: (X(x + w / 2), Y(y + h / 2)) for n, x, y, w, h in p1["controls"]}
adb("settings put global window_animation_scale 0; settings put global transition_animation_scale 0; settings put secure immersive_mode_confirmations confirmed")

NEAR = "10.0.2." in adb("ip -o -4 addr show wlan0")      # else the virtual Wi-Fi cannot see the stand-in, and only its address reaches it
print("search can be tested here:", NEAR)
# --- the update: 1.0.6 with a Force saved by address and no key, as on the first real tablet; then this version over it
F0 = [{"name": "Force", "host": "10.0.2.2", "hostKey": "", "screenPw": ""}]
print(sh("adb", "install", "-r", OLD).decode()); launch(); time.sleep(4); forces(F0, -1)
print(sh("adb", "install", "-r", APK).decode()); uid = int(re.search(r"(?:userId|appId)=(\d+)", adb("dumpsys package " + P)).group(1))
seen = set()
def watch():        # every address the app itself is connected to, all through the test
    while True:
        for l in adb("cat /proc/net/tcp /proc/net/tcp6").split("\n"):
            f = l.split()
            if len(f) > 7 and f[7] == str(uid) and f[3] != "0A": h = f[2].split(":")[0][-8:]; seen.add(".".join(str(int(h[i:i + 2], 16)) for i in (6, 4, 2, 0)))
        time.sleep(1)
threading.Thread(target=watch, daemon=True).start()
serve("inside", "empty"); launch(); time.sleep(5); png("updated"); check("the saved Force is still in the list after the update", "10.0.2.2" in ui()); check("nothing asks for a key", "SSH" not in ui())
tap("Force   10"); check("one tap connects, no key, no question", wait(lambda: log("ready"), 60)); time.sleep(5); png("onetap")
adb("input swipe %d %d %d %d 80" % (mid["PLAY"] * 2)); check("and its buttons work", wait(lambda: any("name=PLAY" in p for p in paths()), 15))

# --- a stock Force, first use: Find my Force, one-time setup
serve("stock"); forces([], -1); launch(); time.sleep(6); png("list-first"); check("first start shows the list", "Find my Force" in ui()); tap("Add by address"); time.sleep(1); png("add"); tap("Cancel")
forces([] if NEAR else [{"name": "Force", "host": "10.0.2.2", "hostKey": "", "screenPw": ""}], -1); launch(); time.sleep(6)
if NEAR: tap("Find my Force"); time.sleep(1); png("finding"); check("the search found the Force", wait(lambda: "1 Force found" in ui(), 150)); png("found"); early(); tap("OK")
tap("Force   10"); check("asks before installing", wait(lambda: "First-time setup" in ui(), 60)); png("setup"); early()
check("nothing was put on the Force before the yes", not log("file") and not log("install"), log()); tap("Install and restart")
check("installed once", wait(lambda: len(log("install")) == 1, 60))
time.sleep(5); f = {os.path.basename(e[2]).replace(".new", ""): e[4] for e in log("file") if "/pkg/" in e[2]}
check("all 8 setup files arrived, the add-in is the released one", len(f) == 8 and f.get("mpc_remote_addin.so") == "eac4dba165d872a1f4835deeae36639d", f)
adb("input swipe %d %d %d %d 80" % (mid["PLAY"] * 2)); check("a button works after the setup", wait(lambda: any("name=PLAY" in p for p in paths()), 15))

# --- the Force's address changed (another network or a hotspot): found again by itself; then every control
serve("inside"); forces([{"name": "Force", "host": "10.0.2.77" if NEAR else "10.0.2.2", "hostKey": FP, "screenPw": ""}], 0); launch()
check("a changed address is found again by itself" if NEAR else "connects by its address", wait(lambda: log("ready"), 200)); time.sleep(8)
png("page1"); n = len(paths())
order = [c[0] for c in p1["controls"]]
adb("; ".join("input swipe %d %d %d %d 40" % (mid[c] * 2) for c in order), 600); t = time.time(); wait(lambda: len(paths()) - n >= 2 * len(order), 20); print("the last press arrived %.1f s after the last tap" % (time.time() - t))
want = [q for c in order for q in ("/button?name=%s&action=down" % c, "/button?name=%s&action=up" % c)]; got = paths()[n:]
check("all %d buttons and pads send exactly their own name, down then up" % len(order), got == want, [a for a in zip(got, want) if a[0] != a[1]][:5] or (len(got), len(want)))
adb("input keyevent 24"); time.sleep(3); im = png("page2")
ref = Image.open(ROOT + "/screenshots/force-big-screen.png").convert("RGB").resize((64, 40)); s = p2["screen"]
shot = im.crop((X(s[0]), Y(s[1]), X(s[0] + s[2]), Y(s[1] + s[3]))).resize((64, 40))
d = sum(abs(a - b) for u, v in zip(ref.getdata(), shot.getdata()) for a, b in zip(u, v)) / (64 * 40 * 3); check("the Force's screen is right (all picture codes, right way up)", d < 8, d)
for i, (x, y, _) in enumerate(p2["qlinks"]):
    n = len(paths()); adb("input swipe %d %d %d %d 300" % (X(x), Y(y), X(x), Y(y - 160))); time.sleep(.6); g = paths()[n:]; q = "QLINK%d" % (i + 1)
    t = sum(int(p.split("steps=")[1]) for p in g if p.startswith("/turn?name=%s&" % q))
    check(q + ": touch, turn up, let go", g and g[0] == "/button?name=%s-TOUCH&action=down" % q and g[-1] == "/button?name=%s-TOUCH&action=up" % q and 8 <= t <= 10 and all(q in p for p in g), g)
x, y, _ = p2["qlinks"][0]; n = len(paths()); adb("input swipe %d %d %d %d 300" % (X(x + 200), Y(y), X(x), Y(y))) ; time.sleep(.5); g = paths()[n:]; check("a Q-Link turns down to the left", sum(int(p.split("steps=")[1]) for p in g if "steps" in p) < -8, g)
x, y, _ = p2["dial"]; n = len(paths()); adb("input swipe %d %d %d %d 300" % (X(x), Y(y), X(x), Y(y - 140))); time.sleep(.5); g = paths()[n:]; check("the data knob turns", 8 <= sum(int(p.split("delta=")[1]) for p in g if p.startswith("/dial")) <= 10 and all(p.startswith("/dial") for p in g), g)
a, b, w, h = p2["slot"]; n = len(paths()); adb("input swipe %d %d %d %d 500" % (X(a + w / 2), Y(b + 10), X(a + w), Y(b + 10))); time.sleep(.8); g = paths()[n:]; check("the slider goes to B (127)", g and g[-1] == "/cc?n=32&v=127&ch=1", g[-3:])
n = len(log("touch")); adb("input tap %d %d" % (X(s[0] + s[2] / 4), Y(s[1] + s[3] / 2))); time.sleep(.5); g = log("touch")[n:]; check("a touch lands on the right spot of the Force's screen", g and g[0][2] == 0 and abs(g[0][4] - 320) < 4 and abs(g[0][5] - 400) < 4 and g[-1][2] == 2, g)
png("page2-after"); adb("input keyevent 25"); time.sleep(1)

early()
# --- fingers together, through the emulated touch panel itself
dev = None
for blk in adb("getevent -lp").split("add device")[1:]:
    if "ABS_MT_SLOT" in blk and "ABS_MT_POSITION_X" in blk and "virtio" not in blk.lower() or "multi_touch_1" in blk or "goldfish_events" in blk and "ABS_MT_SLOT" in blk:
        mx = re.search(r"ABS_MT_POSITION_X\s*:.*?max (\d+)", blk); my = re.search(r"ABS_MT_POSITION_Y\s*:.*?max (\d+)", blk)
        if mx and (dev is None or "multi_touch_1" in blk): dev = (re.search(r"(/dev/input/event\d+)", blk).group(1), int(mx.group(1)), int(my.group(1)))
print("touch panel", dev)
def fing(ev):   # [(slot, name or None)]
    c = []
    for s, n in ev:
        c.append("sendevent %s 3 47 %d" % (dev[0], s))
        if n is None: c.append("sendevent %s 3 57 -1" % dev[0])
        else:
            q = mid[n]; c += ["sendevent %s 3 57 %d" % (dev[0], 50 + s), "sendevent %s 3 53 %d" % (dev[0], q[0] * (dev[1] + 1) // size[0]), "sendevent %s 3 54 %d" % (dev[0], q[1] * (dev[2] + 1) // size[1]), "sendevent %s 3 58 60" % dev[0]]
    c.append("sendevent %s 0 0 0" % dev[0]); adb("; ".join(c)); time.sleep(.3)
if dev:
    n = len(paths()); fing([(0, "PAD-1"), (1, "PAD-10"), (2, "PAD-64")]); png("fingers"); fing([(1, None)]); fing([(0, None), (2, None)]); time.sleep(.5); g = [p.split("name=")[1] for p in paths()[n:]]
    check("three pads at once, each held until its own finger lifts", sorted(g[:3]) == sorted(["PAD-1&action=down", "PAD-10&action=down", "PAD-64&action=down"]) and g[3] == "PAD-10&action=up" and len(g) == 6, g)
    n = len(paths()); fing([(0, "SHIFT")]); fing([(1, "MENU")]); fing([(1, None)]); fing([(0, None)]); time.sleep(.5); g = [p.split("name=")[1] for p in paths()[n:]]
    check("SHIFT held + MENU", g == ["SHIFT&action=down", "MENU&action=down", "MENU&action=up", "SHIFT&action=up"], g)
    n = len(paths()); fing([(0, "PLAY")]); adb("input keyevent 24"); time.sleep(.5); fing([(0, None)]); adb("input keyevent 25"); time.sleep(.5); check("turning the page never leaves a button stuck", paths()[n:][-1:] == ["/button?name=PLAY&action=up"], paths()[n:])

# --- MPE under the pads
mpe = lambda: [e[2:] for e in log("mpe") if e[2] not in ("hello", "bye")]
check("MPE is off until it is switched on: the pads sent nothing extra", mpe() == [[4, 0, 0, 0, 0]] and any(e[2] == "hello" for e in log("mpe")), mpe()[:5])
at = lambda x, y: adb("input tap %d %d" % (X(x), Y(y)))
if dev:
    n = len(paths()); fing([(0, "SHIFT")]); fing([(1, "LEFT")]); fing([(1, None)]); fing([(0, None)]); time.sleep(1); g = [p.split("name=")[1] for p in paths()[n:]]
    check("SHIFT + left arrow opens the MPE window; the arrow does not go to the Force and SHIFT is let go", g == ["SHIFT&action=down", "SHIFT&action=up"], g); png("mpe-window")
    n = len(paths()); at(265, 140); time.sleep(1); check("MPE ON switches SurgeXXL's MPE on", [e[2:] for e in log("mpe-midi")][-3:] == [[176, 101, 0], [176, 100, 6], [176, 6, 15]], log("mpe-midi"))
    at(1710, 280); time.sleep(1); check("MAP right side: CUTOFF", mpe()[-1:] == [[1, 1, 1, 75, 0]], mpe()[-3:])
    at(1710, 1330); time.sleep(.6); check("GOES DOWN", mpe()[-1:] == [[1, 1, 1, 75, 1]], mpe()[-3:]); at(1206, 1330); at(1290 + 890 * .4, 1210); time.sleep(.6); check("HOW FAR 40 %", mpe()[-1:] == [[1, 1, 1, 40, 0]], mpe()[-3:])
    q = len(mpe()); at(966 + 504 + 240, 200 + 176 + 80); time.sleep(.6); check("a target this patch does not have cannot be picked", len(mpe()) == q, mpe()[q:])
    at(150, 770); time.sleep(.6); at(1206 + 1008, 280); time.sleep(.6); check("MAP left side: RESONANCE", mpe()[-1:] == [[1, 0, 2, 75, 0]], mpe()[-3:]); png("mpe-mapped")
    at(450, 1445); time.sleep(.6); check("RECORD TO MIDI TRACK on", [4, 1, 0, 0, 0] in mpe()[-2:], mpe()[-3:]); at(450, 1445); time.sleep(.6); check("and off", [4, 0, 0, 0, 0] in mpe()[-2:], mpe()[-3:])
    check("no button was pressed on the Force meanwhile", len(paths()) == n, paths()[n:]); at(2350, 1466); time.sleep(.6)
    def drag(name, dx, dy, shot=None):
        m0, h0 = len(mpe()), len(paths()); a, b = mid[name]; adb("input swipe %d %d %d %d 900" % (a, b, a + round(dx * k), b + round(dy * k))); time.sleep(.6)
        ev = mpe()[m0:]; i = int(name[4:]) - 1; v = {t: [e[3] << 7 | e[4] for e in ev if e[0] == 3 and e[2] == t] for t in range(3)}
        ok = ev and ev[0][:3] == [2, i, 1] and ev[-1][:3] == [2, i, 0] and all(e[1] == i for e in ev) and paths()[h0:] == ["/button?name=%s&action=%s" % (name, w) for w in ("down", "up")]
        return ok, v, ev
    ok, v, ev = drag("PAD-28", 0, 0); check("tap in the middle: only the note", ok and not v[0] and not v[1], ev)
    ok, v, ev = drag("PAD-28", 0, -160); check("up: pitch up to +2, smoothly, nothing else", ok and v[0][-1] == 8192 + 341 and v[0] == sorted(v[0]) and len(v[0]) >= 4 and not v[1] and not v[2], ev)
    ok, v, ev = drag("PAD-28", 0, 160); check("down: pitch down to -2", ok and v[0][-1] == 8192 - 341 and not v[1] and not v[2], ev)
    ok, v, ev = drag("PAD-36", 170, 0); check("right: slide to the end, the pitch stays", ok and v[1][-1] == 127 and not v[0] and not v[2], ev)
    ok, v, ev = drag("PAD-36", -170, 0); check("left: pressure to the end, the pitch stays", ok and v[2][-1] == 127 and not v[0] and not v[1], ev)
    ok, v, ev = drag("PAD-36", -170, -160); check("up and left: both together", ok and v[0][-1] == 8192 + 341 and v[2][-1] == 127, ev)
    def finger(sl, x, y): return "sendevent %s 3 47 %d; sendevent %s 3 53 %d; sendevent %s 3 54 %d; sendevent %s 0 0 0" % (dev[0], sl, dev[0], X(x) * (dev[1] + 1) // size[0], dev[0], Y(y) * (dev[2] + 1) // size[1], dev[0])
    cc = {n: (x + w / 2, y + h / 2) for n, x, y, w, h in p1["controls"]}; m0 = len(mpe()); names = ["PAD-9", "PAD-20", "PAD-30", "PAD-41", "PAD-55"]
    fing([(i, n) for i, n in enumerate(names)]); a = cc["PAD-20"]; adb(finger(1, a[0], a[1] - 160)); a = cc["PAD-41"]; adb(finger(3, a[0] + 170, a[1])); time.sleep(.4); png("mpe-fingers"); ev = mpe()[m0:]
    mv = [e for e in ev if e[0] == 3 and e[2] < 2]; check("five fingers: only the two that move bend or slide, each its own note", {(e[1], e[2]) for e in mv} == {(19, 0), (40, 1)} and len([e for e in ev if e[0] == 2 and e[2] == 1]) == 5, ev)
    fing([(i, None) for i in range(5)]); time.sleep(.4); check("all five let go", len([e for e in mpe()[m0:] if e[0] == 2 and e[2] == 0]) == 5, mpe()[m0:])

# --- the screen with the keys round it
K = p3["key"]; corner = lambda q: at(q["key"][0] + q["key"][2] / 2, q["key"][1] + q["key"][3] / 2); n = len(paths())
corner(p1); time.sleep(2); im = png("page3"); s = p3["screen"]; good3 = lambda im: sum(abs(a - b) for u, v in zip(ref.getdata(), im.crop((X(s[0]), Y(s[1]), X(s[0] + s[2]), Y(s[1] + s[3]))).resize((64, 40)).getdata()) for a, b in zip(u, v)) / (64 * 40 * 3)
check("KEYS opens the screen with the keys", good3(im) < 8 and len(paths()) == n, good3(im))
order = [c[0] for c in p3["controls"]]; m3 = {n: (X(x + w / 2), Y(y + h / 2)) for n, x, y, w, h in p3["controls"]}
adb("; ".join("input swipe %d %d %d %d 40" % (m3[c] * 2) for c in order), 600); wait(lambda: len(paths()) - n >= 2 * len(order), 20)
check("all %d keys there send their own name" % len(order), paths()[n:] == [q for c in order for q in ("/button?name=%s&action=down" % c, "/button?name=%s&action=up" % c)], paths()[n:][:6])
n = len(log("touch")); at(s[0] + s[2] / 4, s[1] + s[3] / 2); time.sleep(.5); g = log("touch")[n:]; check("touch works on that screen", g and abs(g[0][4] - 320) < 4 and abs(g[0][5] - 400) < 4, g)
corner(p3); time.sleep(1); n = len(paths()); adb("input swipe %d %d %d %d 40" % (mid["PAD-1"] * 2)); time.sleep(.5); check("the corner key goes back to the pads", any("PAD-1&" in p for p in paths()[n:]), paths()[n:])
adb("input keyevent 24"); time.sleep(1); png("page2-new"); corner(p2); time.sleep(1); check("KEYS on the knobs page opens it too", good3(png("page3b", False)) < 8); corner(p3); time.sleep(1); x, y, _ = p2["qlinks"][2]; n = len(paths()); adb("input tap %d %d" % (X(x), Y(y))); time.sleep(.5); check("and KNOBS goes back to the knobs", any("QLINK3-TOUCH" in p for p in paths()[n:]), paths()[n:])
corner(p2); time.sleep(.6); adb("input keyevent 24"); time.sleep(.6); n = len(paths()); adb("input swipe %d %d %d %d 40" % (mid["PAD-2"] * 2)); time.sleep(.5); check("a volume button leaves it for the pads", any("PAD-2&" in p for p in paths()[n:]), paths()[n:]); adb("input keyevent 24"); time.sleep(.6); corner_free = good3(png("vol", False)); adb("input keyevent 24"); time.sleep(.6)
early()

# --- the Force goes away and comes back
srv.kill(); srv.wait(); time.sleep(12); png("lost"); serve("inside"); check("connects again by itself", wait(lambda: log("ready"), 90)); time.sleep(4)
adb("input keyevent 4"); check("Back opens the menu", wait(lambda: "My Forces" in ui(), 15)); png("menu"); tap("Back to the controller")

# --- MockbaMod (beside MPC) and Force 2
F = [{"name": "Force", "host": "10.0.2.2", "hostKey": FP, "screenPw": ""}]
serve("beside"); forces(F, 0); launch(); check("MockbaMod Force: add-in started beside MPC", wait(lambda: log("start") and log("ready"), 60)); time.sleep(4)
f = {os.path.basename(e[2]).replace(".new", ""): e[4] for e in log("file")}; check("its files are the released ones", f.get("mpc_remote_addin.so") == "ba1a790cda863841867b3ed5b9e68598" and f.get("usbmon_reader") == "4aca497c9828ca3e8ad818bcaefe0761", f); check("nothing installed", not log("install"))
adb("input keyevent 24"); a, b, w, h = p2["slot"]; adb("input tap %d %d" % (X(a + 60), Y(b + 10))); check("the slider works on an add-in without /cc", wait(lambda: any(p.startswith("/set?name=CROSSFADER") for p in paths()), 10), paths())
serve("inside", "pass"); forces([dict(F[0], hostKey="")], 0); launch(); check("a machine with a password is asked for once", wait(lambda: "root password" in ui(), 60)); png("password")
typed("wrong1"); check("a wrong password is asked again", wait(lambda: "was not right" in ui(), 30)); typed("secret1"); check("the right one connects", wait(lambda: log("ready"), 40))
n = len(log("ready")); adb("am force-stop " + P); launch(); check("and it is remembered", wait(lambda: len(log("ready")) > n, 40) and "root password" not in ui())
# --- a stock machine that only has Akai's Remote Screen: address + the viewer's password, nothing else
def good(): return any(e[2] for e in log("screen-login"))
serve("viewer", viewpw="ABCD2345"); forces([dict(F[0], hostKey="")], 0); launch(); check("asks only for the Remote Screen password", wait(lambda: "Remote Screen password" in ui(), 40)); png("viewer-password")
typed("WRONG234"); check("a wrong one is asked again", wait(lambda: "was not right" in ui(), 30)); typed("ABCD2345"); check("then the screen connects, as in Akai's viewer", wait(good, 30)); time.sleep(6); im = png("viewer")
s = p2["screen"]; shot = im.crop((X(s[0]), Y(s[1]), X(s[0] + s[2]), Y(s[1] + s[3]))).resize((64, 40)); d = sum(abs(a - b) for u, v in zip(ref.getdata(), shot.getdata()) for a, b in zip(u, v)) / (64 * 40 * 3); check("it turns to the working screen by itself, nothing in front of it", d < 8, d)
n = len(log("touch")); adb("input tap %d %d" % (X(s[0] + s[2] / 4), Y(s[1] + s[3] / 2))); check("touch works on it", wait(lambda: len(log("touch")) >= n + 2, 10))
adb("input keyevent 24"); time.sleep(1); png("viewer-page1"); m = len(log("screen-login")); adb("am force-stop " + P); launch(); check("the password is remembered", wait(lambda: len(log("screen-login")) > m and log("screen-login")[-1][2], 40))
if NEAR: forces([], -1); launch(); time.sleep(6); tap("Find my Force"); check("Find my Force finds a stock machine too", wait(lambda: "1 Force found" in ui(), 150)); tap("OK")
# the usual case with a viewer password as well: one question, then screen and buttons
serve("inside", viewpw="ABCD2345"); forces([dict(F[0], hostKey="")], 0); launch(); check("one question...", wait(lambda: "Remote Screen password" in ui(), 40)); typed("ABCD2345"); check("...then screen and buttons both work", wait(lambda: good() and log("ready"), 40)); time.sleep(2)
adb("input swipe %d %d %d %d 80" % (mid["PLAY"] * 2)); check("PLAY reaches it", wait(lambda: any("name=PLAY" in p for p in paths()), 10), paths())
serve("force2"); forces([dict(F[0], name="Force 2")], 0); launch(); check("Force 2 connects", wait(lambda: log("ready"), 60)); time.sleep(5); png("force2")
if dev:
    n = len(paths()); fing([(0, "SHIFT")]); fing([(1, "CLIP")]); fing([(1, None)]); fing([(0, None)]); time.sleep(1.5); g = [p.split("name=")[1] for p in paths()[n:]]
    check("Force 2: SHIFT + CLIP opens the plugin view as on the PC", g == ["SHIFT&action=down", "SHIFT&action=up", "EDIT&action=down", "TRACK-SELECT-1&hold=150", "EDIT&action=up"], g)
out = [a for a in seen if not a.startswith(("10.", "192.168.", "127.", "0.0.0.0"))]; print("addresses the app connected to:", len(seen)); check("the app never connected outside the local network", seen and not out, out)
check("no crash", not crashed(), sh("adb", "logcat", "-d", "-b", "crash").decode("utf-8", "replace")[-1500:])
print("RESULT", "ALL PASSED" if not fails else "FAILED: " + "; ".join(fails)); srv.kill(); sys.exit(1 if fails else 0)
