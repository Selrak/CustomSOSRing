#!/usr/bin/env python3
"""Device tests for "Appels urgents" on a phone reached by ADB, with Twilio as the caller.

Credentials and numbers are read from ~/.config/twilio.env (never from the repository):
    TWILIO_ACCOUNT_SID (AC…), and either TWILIO_API_KEY_SID (SK…) + TWILIO_API_KEY_SECRET
    or TWILIO_AUTH_TOKEN; TWILIO_FROM (caller), TEST_TO (phone line under test).
A second account (e.g. German trial, which can only call German numbers) goes in
~/.config/twilio-de.env and is selected with `--account de`.

Usage (run from anywhere; needs adb on PATH or in ~/Library/Android/sdk/platform-tools):
    python3 -I scripts/device-test/devtest.py status
    python3 -I scripts/device-test/devtest.py config --mode SECOND --window 5
    python3 -I scripts/device-test/devtest.py call --then reject --ring 8
    python3 -I scripts/device-test/devtest.py scenario second-call

Each call prints a JSON result; scenarios exit non-zero when an expectation fails.
The debuggable "custom" build is required for `config` (it edits preferences through run-as).
"""
import argparse
import base64
import html
import json
import os
import re
import shutil
import subprocess
import sys
import time
import urllib.parse
import urllib.request

PKG = "fr.selrak.appelsurgents"
PREFS = "shared_prefs/sosring_prefs.xml"
ENV_FILES = {"fr": "~/.config/twilio.env", "de": "~/.config/twilio-de.env"}
ENV_FILE = os.path.expanduser(ENV_FILES["fr"])
LOG_TAG = "SOSRing"


# ---------------------------------------------------------------- adb helpers

def adb_path():
    found = shutil.which("adb")
    if found:
        return found
    fallback = os.path.expanduser("~/Library/Android/sdk/platform-tools/adb")
    if os.path.exists(fallback):
        return fallback
    sys.exit("adb not found")


ADB = adb_path()


def adb(*args, input_text=None, check=True):
    res = subprocess.run([ADB, *args], input=input_text, capture_output=True, text=True)
    if check and res.returncode != 0:
        raise RuntimeError(f"adb {' '.join(args)} failed: {res.stderr.strip()}")
    return res.stdout


def shell(cmd):
    return adb("shell", cmd, check=False)


def call_state():
    """0 idle, 1 ringing, 2 offhook, over every SIM slot (one "Phone Id" block per slot)."""
    out = adb("exec-out", "dumpsys telephony.registry", check=False)
    states = [int(s) for s in re.findall(r"mCallState=(\d)", out)]
    return max(states) if states else -1


def snapshot():
    audio = adb("exec-out", "dumpsys audio", check=False)
    notif = adb("exec-out", "dumpsys notification", check=False)
    ringer = re.search(r"- mode \(internal\) = (\w+)", audio)
    alarm = re.search(r"- STREAM_ALARM:.*?streamVolume:(\d+)", audio, re.S)
    filt = re.search(r"mInterruptionFilter=(\d+)", notif)
    return {
        "zen_mode": shell("settings get global zen_mode").strip(),
        "interruption_filter": int(filt.group(1)) if filt else None,
        "ringer_mode": ringer.group(1) if ringer else None,
        "alarm_volume": int(alarm.group(1)) if alarm else None,
        "call_state": call_state(),
    }


def wait_call_state(target, timeout):
    end = time.time() + timeout
    while time.time() < end:
        if call_state() == target:
            return True
        time.sleep(0.5)
    return False


def app_logs():
    out = adb("logcat", "-d", "-s", f"{LOG_TAG}:*", check=False)
    return [l for l in out.splitlines() if f" {LOG_TAG} " in l or f" {LOG_TAG}:" in l]


# ------------------------------------------------------------- app settings

def read_prefs():
    return adb("exec-out", f"run-as {PKG} cat {PREFS}")


def write_prefs(xml):
    """Copy through /data/local/tmp: run-as can read it, and the write is a single cp."""
    tmp = "/data/local/tmp/appelsurgents_prefs.xml"
    adb("shell", f"cat > {tmp} && chmod 644 {tmp}", input_text=xml)
    adb("shell", f"run-as {PKG} cp {tmp} {PREFS}; rm -f {tmp}")


BACKUP_DIR = os.path.expanduser("~/.config/appelsurgents/prefs-backups")
BACKUP = BACKUP_DIR
REQUIRED = ('name="vip_contacts"', 'name="service_enabled"')


def set_pref(xml, kind, name, value):
    pattern = re.compile(rf'<{kind} name="{re.escape(name)}"[^>]*?(/>|>[^<]*</{kind}>)')
    if kind == "string":
        new = f'<string name="{name}">{value}</string>'
    else:
        new = f'<{kind} name="{name}" value="{value}" />'
    if pattern.search(xml):
        return pattern.sub(new, xml, count=1)
    return xml.replace("</map>", f"    {new}\n</map>", 1)


def save_backup(xml, keep=20):
    """Keep timestamped copies; an empty VIP list is never saved, so it cannot replace a good one."""
    if '<string name="vip_contacts">[]</string>' in xml:
        return
    os.makedirs(BACKUP_DIR, exist_ok=True)
    path = os.path.join(BACKUP_DIR, time.strftime("prefs-%Y%m%d-%H%M%S.xml"))
    with open(path, "w") as f:
        f.write(xml)
    os.chmod(path, 0o600)
    for old in sorted(f for f in os.listdir(BACKUP_DIR) if f.startswith("prefs-"))[:-keep]:
        os.remove(os.path.join(BACKUP_DIR, old))


def configure(mode=None, window=None, vip_number=None, extra_vip=None, replace_number=None, raw=None):
    """Stop the app, edit its preferences, then restart it (the service follows)."""
    xml = read_prefs()
    missing = [k for k in REQUIRED if k not in xml]
    if missing:
        sys.exit(f"current settings lack {missing}: refusing to edit them (backup: {BACKUP})")
    save_backup(xml)
    if mode:
        xml = set_pref(xml, "string", "call_alert_mode", mode)
    if window:
        xml = set_pref(xml, "int", "repeat_call_window_minutes", window)
    if raw is not None:
        # Put back settings read earlier (end of a scenario that changed them).
        xml = raw
    if vip_number:
        # Replace the test VIP's number only (never another VIP), e.g. with a dummy for the non-VIP case.
        old = f"&quot;number&quot;:&quot;{replace_number}&quot;"
        if not replace_number or xml.count(old) != 1:
            sys.exit(f"test VIP {replace_number} not found exactly once: refusing to replace a number")
        xml = xml.replace(old, f"&quot;number&quot;:&quot;{vip_number}&quot;")
    if extra_vip and f"&quot;number&quot;:&quot;{extra_vip}&quot;" not in xml:
        # Add a second test VIP (e.g. the caller of another Twilio account) after the first one.
        entry = ("{&quot;name&quot;:&quot;Twilio B&quot;,&quot;number&quot;:&quot;" + extra_vip +
                 "&quot;,&quot;ringtoneEnabled&quot;:true,"
                 "&quot;callAlertMode&quot;:&quot;INHERIT&quot;}")
        if '<string name="vip_contacts">[]</string>' in xml:
            xml, n = xml.replace('<string name="vip_contacts">[]</string>',
                                 f'<string name="vip_contacts">[{entry}]</string>', 1), 1
        else:
            xml, n = re.subn(r'(<string name="vip_contacts">\[.*?)(\]</string>)', rf"\g<1>,{entry}\g<2>", xml, count=1)
        if n != 1:
            sys.exit("could not add the extra VIP")
    # The system rebinds the notification listener right after a force-stop, which restarts the
    # process and can race with the write: stop, write, stop again, then verify after restart.
    # Like a settings change in the app, also drop pending repeated-call sequences.
    reset = f"run-as {PKG} rm -f shared_prefs/sosring_call_attempts.xml"
    adb("shell", f"am force-stop {PKG}")
    write_prefs(xml)
    adb("shell", reset)
    adb("shell", f"am force-stop {PKG}")
    write_prefs(xml)
    adb("shell", reset)
    adb("shell", f"monkey -p {PKG} -c android.intent.category.LAUNCHER 1")
    time.sleep(4)
    adb("shell", "input keyevent KEYCODE_HOME")
    time.sleep(1)
    after = read_prefs()
    problems = [k for k in REQUIRED if k not in after]
    if mode and f'name="call_alert_mode">{mode}<' not in after:
        problems.append("call_alert_mode")
    if window and f'name="repeat_call_window_minutes" value="{window}"' not in after:
        problems.append("repeat_call_window_minutes")
    if extra_vip and f"&quot;number&quot;:&quot;{extra_vip}&quot;" not in after:
        problems.append("extra_vip")
    if vip_number and f"&quot;number&quot;:&quot;{vip_number}&quot;" not in after:
        problems.append("vip_number")
    vips = lambda x: re.search(r'<string name="vip_contacts">.*?</string>', x, re.S)
    if raw is not None and (vips(after) and vips(after).group()) != (vips(raw) and vips(raw).group()):
        problems.append("restored VIP list differs")
    if problems:
        sys.exit(f"settings not applied or damaged ({problems}); restore from {BACKUP}")
    running = "CallMonitorService" in shell(f"dumpsys activity services {PKG}")
    if not running:
        sys.exit("monitoring service is not running after the restart")
    return {"mode": mode, "window": window, "vip_number": vip_number, "service_running": running}


# ------------------------------------------------------------------- twilio

def twilio_env(path=None):
    env = {}
    with open(path or ENV_FILE) as f:
        for line in f:
            if "=" in line and not line.lstrip().startswith("#"):
                k, v = line.strip().split("=", 1)
                env[k] = v
    return env


def twilio_call(env, to=None):
    sid = env["TWILIO_ACCOUNT_SID"]
    if env.get("TWILIO_API_KEY_SID"):
        user, token = env["TWILIO_API_KEY_SID"], env["TWILIO_API_KEY_SECRET"]
    else:
        user, token = sid, env["TWILIO_AUTH_TOKEN"]
    data = urllib.parse.urlencode({
        "To": (to or env["TEST_TO"]).replace(" ", ""),
        "From": env["TWILIO_FROM"].replace(" ", ""),
        # Trial accounts refuse Twiml/Timeout: use Twilio's public voice template.
        "Url": "https://webhooks.twilio.com/v1/Voice/Template/voice_speech_recognition",
    }).encode()
    req = urllib.request.Request(
        f"https://api.twilio.com/2010-04-01/Accounts/{sid}/Calls.json", data=data)
    req.add_header("Authorization", "Basic " + base64.b64encode(f"{user}:{token}".encode()).decode())
    try:
        with urllib.request.urlopen(req, timeout=20) as r:
            return json.load(r)["sid"]
    except urllib.error.HTTPError as e:
        raise RuntimeError(f"Twilio refused the call: {e.read().decode()[:200]}")


def twilio_cancel(env, sid):
    """End a call that is still ringing (Status=canceled) or in progress (Status=completed)."""
    acct = env["TWILIO_ACCOUNT_SID"]
    if env.get("TWILIO_API_KEY_SID"):
        user, token = env["TWILIO_API_KEY_SID"], env["TWILIO_API_KEY_SECRET"]
    else:
        user, token = acct, env["TWILIO_AUTH_TOKEN"]
    results = []
    for status in ("canceled", "completed"):
        req = urllib.request.Request(
            f"https://api.twilio.com/2010-04-01/Accounts/{acct}/Calls/{sid}.json",
            data=urllib.parse.urlencode({"Status": status}).encode())
        req.add_header("Authorization", "Basic " + base64.b64encode(f"{user}:{token}".encode()).decode())
        try:
            with urllib.request.urlopen(req, timeout=20) as r:
                return {"status_set": status, "call_status": json.load(r).get("status")}
        except urllib.error.HTTPError as e:
            results.append(f"{status}: HTTP {e.code}")
    return {"cancel_failed": results}


def ring_only(env, cancel_after=30):
    """One Twilio call with no ADB at all (for idle tests: ADB would wake the phone)."""
    sid = twilio_call(env)
    started = time.strftime("%Y-%m-%d %H:%M:%S")
    time.sleep(cancel_after)
    return {"call_sid": sid, "placed_at": started, "cancel": twilio_cancel(env, sid)}


def log_line(msg):
    print(time.strftime("%Y-%m-%d %H:%M:%S"), msg, flush=True)


def power_source():
    out = subprocess.run(["pmset", "-g", "batt"], capture_output=True, text=True).stdout
    return out.splitlines()[0].replace("Now drawing from ", "").strip("'") if out else "unknown"


def night_call(env, at, late_minutes=10, cancel_after=30):
    """Ring once at a fixed clock time (T19), with no ADB.

    Waits on the wall clock, not on a timer: a Mac that slept does not shift the call. If it
    wakes up more than `late_minutes` after the target, the call is cancelled, never placed late.
    """
    hour, minute = map(int, at.split(":"))
    now = time.time()
    t = time.localtime(now)
    target = time.mktime((t.tm_year, t.tm_mon, t.tm_mday, hour, minute, 0, 0, 0, -1))
    if target <= now:
        target += 86400
    log_line(f"night call planned at {time.strftime('%Y-%m-%d %H:%M', time.localtime(target))}, "
             f"cancelled if more than {late_minutes} min late; power: {power_source()}")
    last_report = now
    while True:
        now = time.time()
        if now >= target:
            break
        if now - last_report >= 3600:
            log_line(f"waiting; power: {power_source()}")
            last_report = now
        time.sleep(min(30, target - now))
    delay = now - target
    if delay > late_minutes * 60:
        log_line(f"woke {round(delay / 60)} min late (the Mac slept?): call cancelled")
        return {"placed": False, "late_minutes": round(delay / 60)}
    log_line(f"calling ({round(delay)} s after the target); power: {power_source()}")
    out = ring_only(env, cancel_after)
    log_line(f"done: {out}")
    return {"placed": True, **out}


def idle_proof(at, window_minutes=10):
    """From Android's battery history: screen, deep idle and app use around a call (T19).

    Returns the screen-off period that contains the call, the idle state when it rang, whether
    the app came to the foreground during that period, and the charger state.
    """
    raw = adb("shell", "dumpsys batterystats --history")
    year = time.localtime().tm_year
    events = []
    for line in raw.splitlines():
        m = re.match(r"\s*(\d\d-\d\d \d\d:\d\d:\d\d)\.\d+ \S+ (.*)", line)
        if not m:
            continue
        ts = time.mktime(time.strptime(f"{year}-{m.group(1)}", "%Y-%m-%d %H:%M:%S"))
        events.append((ts, m.group(2)))
    if not events:
        sys.exit("no battery history")
    day, hm = (at.split(" ") + [None])[:2] if " " in at else (time.strftime("%m-%d"), at)
    target = time.mktime(time.strptime(f"{year}-{day} {hm}", "%Y-%m-%d %H:%M"))
    fmt = lambda x: time.strftime("%m-%d %H:%M:%S", time.localtime(x)) if x else None
    calls = [ts for ts, e in events if "+phone_in_call" in e and abs(ts - target) <= window_minutes * 60]
    ring = calls[0] if calls else None
    ref = ring or target
    before = [(ts, e) for ts, e in events if ts < ref]  # the call itself turns the screen on
    screen_off = next((ts for ts, e in reversed(before) if re.search(r"(^|\s)-screen(\s|$)", e)), None)
    screen_on_before = next((ts for ts, e in reversed(before) if re.search(r"(^|\s)\+screen(\s|$)", e)), None)
    if screen_on_before and screen_off and screen_on_before > screen_off:
        screen_off = None  # the screen was on when the call came
    idle = next((re.search(r"device_idle=(\w+)", e).group(1) for ts, e in reversed(before) if "device_idle=" in e), None)
    idle_since = None
    if idle:
        for ts, e in reversed(before):
            if "device_idle=" in e:
                if re.search(r"device_idle=(\w+)", e).group(1) != idle:
                    break
                idle_since = ts
    night = [(ts, e) for ts, e in before if ts >= ref - 6 * 3600]
    deep_entries = [ts for ts, e in night if "device_idle=full" in e]
    screen_ons = [fmt(ts) for ts, e in night if re.search(r"(^|\s)\+screen(\s|$)", e)]
    apps_shown = [f"{fmt(ts)} {re.search(r'[+]top=[^:]+:\"([^\"]+)', e).group(1)}"
                  for ts, e in night if "+top=" in e and re.search(r'[+]top=[^:]+:\"([^\"]+)', e)]
    app_top = [fmt(ts) for ts, e in night if "+top=" in e and PKG in e]
    plugged = [fmt(ts) for ts, e in night if re.search(r"plug=(ac|usb|wireless)", e)]
    return {
        "history_starts": fmt(events[0][0]),
        "call_seen_by_android": fmt(ring),
        "screen_off_since": fmt(screen_off),
        "screen_off_hours": round((ref - screen_off) / 3600, 1) if screen_off else 0,
        "idle_state_at_call": idle,
        "idle_state_since": fmt(idle_since),
        "in_the_6_hours_before": {
            "deep_idle_entries": len(deep_entries),
            "first_deep_idle": fmt(deep_entries[0]) if deep_entries else None,
            "screen_turned_on": screen_ons,
            "apps_in_foreground": apps_shown,
            "app_under_test_opened": app_top,
            "charger_plugged": plugged,
        },
    }


def attempts():
    """The app's pending repeated-call history: proof it saw a call, with its age."""
    raw = adb("exec-out", f"run-as {PKG} cat shared_prefs/sosring_call_attempts.xml", check=False)
    m = re.search(r'name="state">(.*?)</string>', raw)
    if not m:
        return {"history": [], "note": "no history file"}
    state = json.loads(m.group(1).replace("&quot;", '"'))
    uptime_ms = float(shell("cat /proc/uptime").split()[0]) * 1000
    return {"history": [{"vip_key": h["key"][:8], "count": h["count"],
                         "minutes_ago": round((uptime_ms - h["start"]) / 60000, 1)} for h in state.get("history", [])]}


# --------------------------------------------------------------------- call

LOCK = False
KILL = False
KILL_REPORT = {}


def screen_on():
    return "mWakefulness=Awake" in shell("dumpsys power | grep mWakefulness=")


def kill_app():
    """Kill the app process like the system would (SIGKILL), then wait for the service to return."""
    pid = shell(f"pidof {PKG}").strip()
    if pid:
        shell(f"run-as {PKG} kill -9 {pid}")
    for _ in range(40):
        time.sleep(1)
        new = shell(f"pidof {PKG}").strip()
        if new and new != pid and "CallMonitorService" in shell(f"dumpsys activity services {PKG}"):
            return {"killed_pid": pid, "new_pid": new, "service_back_after_s": _ + 1}
    return {"killed_pid": pid, "new_pid": None, "service_back_after_s": None}


def end_and_wait_quiet(quiet=6, limit=90):
    """Hang up until the phone stays idle for `quiet` seconds.

    Some networks re-present a rejected call a second later (seen on the S25 German line):
    each re-presentation is rejected too, so a test never leaves a phone ringing.
    Returns how many extra presentations had to be rejected.
    """
    extra, idle_since, end = 0, None, time.time() + limit
    while time.time() < end:
        state = call_state()
        if state == 0:
            idle_since = idle_since or time.time()
            if time.time() - idle_since >= quiet:
                return extra
        else:
            if idle_since is not None and state == 1:
                extra += 1
            idle_since = None
            adb("shell", "input keyevent KEYCODE_ENDCALL")
        time.sleep(0.5)
    adb("shell", "input keyevent KEYCODE_ENDCALL")
    return extra


def one_call(env, then="reject", ring=8, settle=4):
    """Place a call, act on it, and report what the app did."""
    # Never hang up a call that is not ours: start only from an idle phone.
    if not wait_call_state(0, 15):
        sys.exit("the phone is in a call or ringing: test not started")
    if LOCK and screen_on():
        adb("shell", "input keyevent KEYCODE_SLEEP")
        time.sleep(2)
    screen_was_on = screen_on()
    before = snapshot()
    adb("logcat", "-c")
    started = time.time()
    twilio_call(env)
    if not wait_call_state(1, 60):
        return {"error": "phone never rang", "before": before}
    rang_at = time.time()
    rang_after = round(rang_at - started, 1)
    time.sleep(ring)
    if then == "reject":
        adb("shell", "input keyevent KEYCODE_ENDCALL")
    elif then == "answer":
        adb("shell", "input keyevent KEYCODE_CALL")
        wait_call_state(2, 10)
        time.sleep(3)
        adb("shell", "input keyevent KEYCODE_ENDCALL")
    if then == "ignore":
        # Let it ring out without rejecting (a rejection is re-presented on some networks).
        wait_call_state(0, 120)
    represented = end_and_wait_quiet(quiet=max(settle, 6))
    after = snapshot()
    logs = app_logs()
    joined = "\n".join(logs)
    return {
        "then": then,
        "screen_on_at_call": screen_was_on,
        "rang_after_s": rang_after,
        "rang_at": rang_at,
        "re_presented": represented,
        "override": "Override playback" in joined,
        "vibration": "Vibration started" in joined,
        "skipped_audible": "override skipped" in joined,
        "restored": "DND restored" in joined or "Alarm volume restored" in joined,
        "before": before,
        "after": after,
        "state_unchanged": {k: before[k] == after[k] for k in
                            ("zen_mode", "interruption_filter", "ringer_mode", "alarm_volume")},
        "app_log": logs[-12:],
    }


# ------------------------------------------------- temporary authorizations

TEMP_PREFS = "shared_prefs/temporary_authorizations.xml"


def write_temp_authorizations(items):
    """Replace the app's list of accesses while it is stopped, then restart it.

    The same file holds the shortcuts and the night hours: only the list is touched.
    """
    raw = adb("exec-out", f"run-as {PKG} cat {TEMP_PREFS}", check=False)
    if "</map>" not in raw:
        raw = "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n</map>\n"
    os.makedirs(BACKUP_DIR, exist_ok=True)
    path = os.path.join(BACKUP_DIR, time.strftime("accesses-%Y%m%d-%H%M%S.xml"))
    with open(path, "w") as f:
        f.write(raw)
    os.chmod(path, 0o600)
    payload = html.escape(json.dumps(items, ensure_ascii=False))
    entry = f'<string name="list">{payload}</string>'
    pattern = re.compile(r'<string name="list">.*?</string>', re.S)
    # A function as replacement: the text may contain backslashes.
    xml = pattern.sub(lambda _: entry, raw, count=1) if pattern.search(raw) else raw.replace("</map>", f"    {entry}\n</map>", 1)
    others = lambda x: sorted(re.findall(r'<\w+ name="(?!list")[^>]*>[^<]*', x))
    if others(xml) != others(raw):
        sys.exit("the other settings would change: nothing written")
    tmp = "/data/local/tmp/appelsurgents_temp.xml"
    for _ in range(2):
        adb("shell", f"am force-stop {PKG}")
        adb("shell", f"cat > {tmp} && chmod 644 {tmp}", input_text=xml)
        adb("shell", f"run-as {PKG} cp {tmp} {TEMP_PREFS}; rm -f {tmp}")
    adb("shell", f"monkey -p {PKG} -c android.intent.category.LAUNCHER 1")
    time.sleep(4)
    adb("shell", "input keyevent KEYCODE_HOME")
    back = adb("exec-out", f"run-as {PKG} cat {TEMP_PREFS}", check=False)
    shortcuts = lambda x: re.findall(r'<string name="shortcuts">.*?</string>', x, re.S)
    if shortcuts(back) != shortcuts(raw):
        sys.exit(f"the shortcuts changed: restore {path}")
    return {"written": len(items), "verified": all(i["id"] in back for i in items), "backup": path}


def temp_add(name, number, apps, minutes, calls, message, escalation):
    now = int(time.time() * 1000)
    item = {"id": f"test-{now}", "name": name, "apps": apps, "start": now - 1000,
            "message": message, "calls": calls, "revoked": False}
    if number:
        item["numbers"] = [n.strip() for n in number.split(",") if n.strip()]
    if minutes:
        item["end"] = now + minutes * 60_000
    if escalation:
        duration, frequency = (int(x) for x in escalation.split(","))
        item["escalation"] = {"duration": duration, "frequency": frequency}
    # Keep the user's own authorizations: append, never replace.
    raw = adb("exec-out", f"run-as {PKG} cat {TEMP_PREFS}", check=False)
    m = re.search(r'name="list">(.*?)</string>', raw, re.S)
    existing = json.loads(html.unescape(m.group(1))) if m else []
    return write_temp_authorizations(existing + [item]) | {"authorization": item, "kept": len(existing)}


# ----------------------------------------------------------------- whatsapp

def whatsapp_message(env, wait=15):
    """Send a WhatsApp message from the phone to the Twilio sandbox and observe its auto-reply.

    Sending from the phone (not from a desktop WhatsApp) matters: a reply read on the desktop
    makes WhatsApp withdraw the phone notification before the app can see it. The phone must be
    unlocked; the script leaves the chat and turns the screen off before the reply arrives.
    Each reply uses one free sandbox message.
    """
    if "isKeyguardShowing=true" in shell("dumpsys window | grep isKeyguardShowing"):
        return {"error": "unlock the phone first"}
    before = snapshot()
    sender = env["TWILIO_FROM"].lstrip("+")
    adb("shell", f"am start -a android.intent.action.VIEW -d "
                 f"'https://wa.me/{sender}?text=Test%20Appels%20urgents' -p com.whatsapp")
    time.sleep(3)
    ui = adb("exec-out", "uiautomator dump /dev/tty", check=False)
    m = re.search(r'resource-id="com\.whatsapp:id/send"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', ui)
    if not m:
        adb("shell", "input keyevent KEYCODE_HOME")
        return {"error": "WhatsApp send button not found"}
    x1, y1, x2, y2 = map(int, m.groups())
    # WhatsApp can hold several accounts: only the one linked to the sandbox has its auto-reply
    # in this chat. Never send from another account.
    if "Standard auto-reply" not in ui:
        adb("shell", "input keyevent KEYCODE_MOVE_END")
        for _ in range(40):
            adb("shell", "input keyevent KEYCODE_DEL")
        adb("shell", "input keyevent KEYCODE_HOME")
        return {"error": "this WhatsApp account is not the one linked to the Twilio sandbox: switch account"}
    adb("logcat", "-c")
    adb("shell", f"input tap {(x1 + x2) // 2} {(y1 + y2) // 2}")
    time.sleep(0.4)
    adb("shell", "input keyevent KEYCODE_HOME")
    time.sleep(0.5)
    adb("shell", "input keyevent KEYCODE_SLEEP")
    time.sleep(wait)
    out = adb("logcat", "-d", "-s", "SOSRingMessages:*", f"{LOG_TAG}:*", check=False)
    after = snapshot()
    return {
        "alert": "New message from paired VIP" in out,
        "override": "Override playback" in out,
        "restored": "DND restored" in out or "Alarm volume restored" in out,
        "paired_now": "conversation paired with VIP" in out,
        "state_unchanged": {k: before[k] == after[k] for k in
                            ("zen_mode", "interruption_filter", "ringer_mode", "alarm_volume")},
        "app_log": [l for l in out.splitlines() if "callback=" not in l][-10:],
    }


# ---------------------------------------------------------------- scenarios

def prepare(**settings):
    """Apply settings, then optionally kill the process as the system would."""
    configure(**settings)
    if KILL:
        KILL_REPORT.update(kill_app())


def expect(results, label, cond):
    results.append({"check": label, "ok": bool(cond)})


def scenario(name, env, gap):
    checks, calls = [], []
    if name == "first-call":
        prepare(mode="FIRST")
        c = one_call(env); calls.append(c)
        expect(checks, "VIP call overrides", c.get("override"))
        expect(checks, "state restored", all(c.get("state_unchanged", {}).values()))
    elif name == "second-call":
        prepare(mode="SECOND", window=5)
        c1 = one_call(env); calls.append(c1)
        expect(checks, "1st call stays silent", not c1.get("override"))
        time.sleep(gap)
        c2 = one_call(env); calls.append(c2)
        expect(checks, "2nd call overrides", c2.get("override"))
        expect(checks, "state restored", all(c2.get("state_unchanged", {}).values()))
    elif name == "answered-resets":
        prepare(mode="SECOND", window=5)
        c1 = one_call(env, then="answer"); calls.append(c1)
        time.sleep(gap)
        c2 = one_call(env); calls.append(c2)
        expect(checks, "answered 1st call resets: 2nd stays silent", not c2.get("override"))
    elif name == "a-then-b":
        # Two different VIPs: A (account fr, FR line) then B (account de, DE line). B must not alert.
        prepare(mode="SECOND", window=5)
        c1 = one_call(env, then="reject"); calls.append(c1)
        expect(checks, "A's 1st call stays silent", not c1.get("override"))
        time.sleep(gap)
        env_b = twilio_env(os.path.expanduser(ENV_FILES["de"]))
        c2 = one_call(env_b, then="ignore"); calls.append(c2)
        expect(checks, "B's 1st call after A stays silent", not c2.get("override"))
    elif name == "de-redelivery":
        # Recurring check (start of each device session): one unanswered call on the DE line. If the
        # network re-delivers it, the app must stay silent (re-delivery guard, lot 2).
        prepare(mode="SECOND", window=5)
        env_de = twilio_env(os.path.expanduser(ENV_FILES["de"]))
        c = one_call(env_de, then="ignore"); calls.append(c)
        redelivered = bool(c.get("re_presented"))
        checks.append({"check": "network re-delivered the call", "ok": True, "observed": redelivered})
        expect(checks, "no alert (1st call, and its re-delivery if any)", not c.get("override"))
    elif name == "window-edge":
        # 2nd call ringing about 4:50 after the 1st one started ringing: inside a 5-min window.
        prepare(mode="SECOND", window=5)
        c1 = one_call(env); calls.append(c1)
        setup = c1.get("rang_after_s") or 3
        target = c1["rang_at"] + 290 - setup
        time.sleep(max(0, target - time.time()))
        c2 = one_call(env); calls.append(c2)
        c2["seconds_after_first"] = round(c2["rang_at"] - c1["rang_at"], 1) if c2.get("rang_at") else None
        expect(checks, "2nd call ~4:50 after the 1st alerts", c2.get("override"))
    elif name == "window-expired":
        prepare(mode="SECOND", window=3)
        c1 = one_call(env); calls.append(c1)
        time.sleep(max(gap, 190))
        c2 = one_call(env); calls.append(c2)
        expect(checks, "2nd call after the 3-min window stays silent", not c2.get("override"))
        configure(mode="SECOND", window=5)
    elif name == "non-vip":
        original = read_prefs()
        prepare(mode="FIRST", vip_number="+33100000000", replace_number=env["TWILIO_FROM"].replace(" ", ""))
        try:
            c = one_call(env); calls.append(c)
            expect(checks, "non-VIP call does nothing", not c.get("override"))
            expect(checks, "state unchanged", all(c.get("state_unchanged", {}).values()))
        finally:
            configure(raw=original)
    else:
        sys.exit(f"unknown scenario {name}")
    return {"scenario": name, "checks": checks, "calls": calls}


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--account", choices=sorted(ENV_FILES), default="fr",
                   help="Twilio account (credentials file) used to call")
    sub = p.add_subparsers(dest="cmd", required=True)
    sub.add_parser("status")
    c = sub.add_parser("config")
    c.add_argument("--mode", choices=["FIRST", "SECOND"])
    c.add_argument("--window", type=int, choices=[3, 5, 10])
    c.add_argument("--add-vip", help="add a second test VIP number (+…)")
    k = sub.add_parser("call")
    k.add_argument("--then", choices=["reject", "answer", "ignore"], default="reject")
    k.add_argument("--ring", type=int, default=8)
    r = sub.add_parser("ring-only", help="one Twilio call, no ADB, cancelled after N seconds")
    r.add_argument("--cancel-after", type=int, default=30)
    sub.add_parser("attempts", help="the app's repeated-call history (what it saw)")
    nc = sub.add_parser("night-call", help="T19: one call at a fixed time, no ADB, cancelled if late")
    nc.add_argument("--at", required=True, help="HH:MM, local time")
    nc.add_argument("--late", type=int, default=10, help="minutes of delay after which the call is cancelled")
    ip = sub.add_parser("idle-proof", help="T19: screen, deep idle and app use around a call")
    ip.add_argument("--at", required=True, help="call time, HH:MM today or MM-DD HH:MM")
    t = sub.add_parser("temp-add", help="add one temporary access to the list, keeping the others")
    t.add_argument("--name", required=True, help="contact name as WhatsApp shows it")
    t.add_argument("--number")
    t.add_argument("--apps", default="whatsapp", help="comma list: whatsapp,google_messages")
    t.add_argument("--minutes", type=int, default=15, help="window length; 0 = no end")
    t.add_argument("--calls", choices=["NONE", "RING_AND_VIBRATE", "VIBRATE_ONLY"], default="NONE")
    t.add_argument("--message", choices=["SOUND_AND_VIBRATE", "VIBRATE_ONLY"], default="SOUND_AND_VIBRATE")
    t.add_argument("--escalation", help="duration,frequency in minutes, e.g. 4,2")
    sub.add_parser("temp-clear", help="remove all temporary authorizations")
    sub.add_parser("whatsapp", help="send to the Twilio sandbox from the phone, check the alert")
    s = sub.add_parser("scenario")
    s.add_argument("name", choices=["first-call", "second-call", "answered-resets", "a-then-b", "de-redelivery", "window-edge", "window-expired", "non-vip"])
    s.add_argument("--gap", type=int, default=20, help="seconds between calls")
    s.add_argument("--lock", action="store_true", help="turn the screen off before each call")
    s.add_argument("--kill", action="store_true", help="kill the app process before the scenario")
    a = p.parse_args()
    global ENV_FILE
    ENV_FILE = os.path.expanduser(ENV_FILES[a.account])

    if a.cmd == "status":
        out = snapshot()
    elif a.cmd == "config":
        out = configure(a.mode, a.window, extra_vip=a.add_vip)
    elif a.cmd == "ring-only":
        out = ring_only(twilio_env(), a.cancel_after)
    elif a.cmd == "attempts":
        out = attempts()
    elif a.cmd == "night-call":
        out = night_call(twilio_env(), a.at, a.late)
    elif a.cmd == "idle-proof":
        out = idle_proof(a.at)
    elif a.cmd == "temp-add":
        out = temp_add(a.name, a.number, a.apps.split(","), a.minutes, a.calls, a.message, a.escalation)
    elif a.cmd == "temp-clear":
        out = write_temp_authorizations([])
    elif a.cmd == "whatsapp":
        out = whatsapp_message(twilio_env())
    elif a.cmd == "call":
        out = one_call(twilio_env(), a.then, a.ring)
    else:
        global LOCK, KILL
        LOCK, KILL = a.lock, a.kill
        out = scenario(a.name, twilio_env(), a.gap)
        if KILL:
            out["kill"] = KILL_REPORT
    print(json.dumps(out, indent=2, ensure_ascii=False))
    if a.cmd == "scenario" and not all(c["ok"] for c in out["checks"]):
        sys.exit(1)


if __name__ == "__main__":
    main()
