#!/usr/bin/env python3
"""Replays the call and message scenarios on an emulator of its own. No phone, no Twilio, no sound.

    python3 -I scripts/device-test/emulator.py                    everything, about 10 minutes
    python3 -I scripts/device-test/emulator.py vip access         some groups only
    python3 -I scripts/device-test/emulator.py --keep vip         leave the emulator running afterwards

Groups: vip, access, sms, whatsapp, senders, oneperson, discussions, panel, people, shortcuts, names, groups, clock, boot. Exits non-zero when a check fails.

Needs the "custom" debug build (sh ./gradlew assembleCustomDebug) and an Android 17 system image. The
emulator is created on the first run. Only that emulator is ever touched: every command names it, and
the run stops if another one answers on its port. All numbers are fictitious.

What a call did is read from Android (sound playing, vibration, alarm volume), not from the app.
"""
import argparse
import html
import json
import os
import re
import shlex
import shutil
import subprocess
import sys
import tempfile
import time

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
HERE = os.path.dirname(os.path.abspath(__file__))
SDK = os.environ.get("ANDROID_HOME") or os.path.expanduser("~/Library/Android/sdk")
AVD = "appels_urgents_test"
PORT = 5590
SERIAL = f"emulator-{PORT}"
IMAGE = "system-images/android-37.0/default/arm64-v8a/"
PKG = "fr.selrak.appelsurgents"
APK = os.path.join(ROOT, "app/build/outputs/apk/custom/debug/app-custom-debug.apk")
PIN = "1234"  # Of this emulator only, for the "boot" group.
MIN = 60_000
ALARM = 1  # Out of 7: every alert raises it.

SILENT, VIBRATES, RINGS, RINGS_ONLY, URGENT = "silence", "vibre", "sonne et vibre", "sonne", "urgence"


# ----------------------------------------------------------------- emulator

def adb(*args, input_text=None):
    return subprocess.run([os.path.join(SDK, "platform-tools/adb"), "-s", SERIAL, *args],
                          input=input_text, capture_output=True, text=True, timeout=90).stdout


def shell(cmd):
    return adb("shell", cmd)


def until(condition, seconds, step=0.2):
    end = time.time() + seconds
    while time.time() < end:
        if condition():
            return True
        time.sleep(step)
    return bool(condition())


def ours():
    return adb("emu", "avd", "name").splitlines()[:1] == [AVD]


def create_avd():
    base = os.path.expanduser("~/.android/avd")
    folder = os.path.join(base, AVD + ".avd")
    if os.path.exists(folder):
        return
    if not os.path.isdir(os.path.join(SDK, IMAGE)):
        sys.exit(f"system image missing: {IMAGE}")
    os.makedirs(folder)
    with open(os.path.join(base, AVD + ".ini"), "w") as f:
        f.write(f"avd.ini.encoding=UTF-8\npath={folder}\npath.rel=avd/{AVD}.avd\ntarget=android-37.0\n")
    settings = {"AvdId": AVD, "avd.ini.displayname": AVD, "avd.ini.encoding": "UTF-8", "PlayStore.enabled": "no",
                "abi.type": "arm64-v8a", "hw.cpu.arch": "arm64", "hw.cpu.ncore": 2, "hw.ramSize": 2048, "hw.lcd.width": 1080,
                "hw.lcd.height": 2340, "hw.lcd.density": 420, "hw.keyboard": "yes", "hw.gpu.enabled": "yes", "hw.gpu.mode": "auto",
                "hw.audioInput": "no", "disk.dataPartition.size": "4G", "image.sysdir.1": IMAGE, "tag.id": "default"}
    with open(os.path.join(folder, "config.ini"), "w") as f:
        f.writelines(f"{k}={v}\n" for k, v in settings.items())


def start_emulator():
    if ours():
        return
    if SERIAL in subprocess.run([os.path.join(SDK, "platform-tools/adb"), "devices"], capture_output=True, text=True).stdout:
        sys.exit(f"port {PORT} is used by another emulator: not touching it")
    create_avd()
    subprocess.Popen([os.path.join(SDK, "emulator/emulator"), "-avd", AVD, "-port", str(PORT), "-no-window", "-no-audio",
                      "-no-boot-anim", "-no-snapshot", "-gpu", "swiftshader_indirect"],
                     stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, start_new_session=True)
    if not until(lambda: shell("getprop sys.boot_completed").strip() == "1", 120, 1) or not ours():
        sys.exit("the emulator did not start")


def newest(folder):
    return os.path.join(SDK, folder, sorted(os.listdir(os.path.join(SDK, folder)))[-1])


def build_fake(name, out):
    """One or two small classes: no need for a Gradle module in the project."""
    src, tools = os.path.join(HERE, name), newest("build-tools")
    jar = os.path.join(SDK, "platforms/android-36/android.jar")
    classes, raw, apk = (os.path.join(out, n) for n in ("classes", "raw.apk", "fake.apk"))
    java = [os.path.join(src, f) for f in os.listdir(src) if f.endswith(".java")]
    run = lambda *a: subprocess.run(a, check=True, capture_output=True, text=True, cwd=out)
    run("javac", "-nowarn", "--release", "11", "-cp", jar, "-d", classes, *java)
    run(os.path.join(tools, "d8"), "--min-api", "33", "--lib", jar, "--output", out,
        *(os.path.join(d, f) for d, _, files in os.walk(classes) for f in files))
    run(os.path.join(tools, "aapt2"), "link", "-I", jar, "--manifest", os.path.join(src, "AndroidManifest.xml"), "-o", raw)
    run("zip", "-q", raw, "classes.dex")
    run(os.path.join(tools, "zipalign"), "-f", "4", raw, apk)
    run(os.path.join(tools, "apksigner"), "sign", "--ks", os.path.expanduser("~/.android/debug.keystore"), "--ks-pass", "pass:android", apk)
    return apk


def install():
    if not os.path.exists(APK):
        sys.exit("build the app first: sh ./gradlew assembleCustomDebug")
    if "Success" not in adb("install", "-r", "-g", APK):
        sys.exit("the app was not installed")
    for name in ("fake-whatsapp", "fake-sms"):
        with tempfile.TemporaryDirectory() as out:
            if "Success" not in adb("install", "-r", "-g", build_fake(name, out)):
                sys.exit(f"{name} was not installed")
    shell("cmd role add-role-holder android.app.role.SMS fr.selrak.fakesms")
    shell(f"cmd notification allow_dnd {PKG}")
    shell(f"cmd notification allow_listener {PKG}/com.lorenzomarci.sosring.VipMessageNotificationListener")
    shell(f"dumpsys deviceidle whitelist +{PKG}")
    shell("cmd audio set-ringer-mode SILENT")
    shell(f"cmd audio set-volume 4 {ALARM}")


# --------------------------------------------------------------------- app

def number(n):
    return f"+336000000{n:02d}"


def vip(n, mode="INHERIT", name=None):
    return {"name": name or f"Vip{n}", "number": number(n), "ringtoneEnabled": True, "callAlertMode": mode}


def access(n, calls="VIBRATE_ONLY", message="VIBRATE_ONLY", start=-MIN, end=60 * MIN, **more):
    """An access for one fictitious person; times are relative to now."""
    now = clock()
    return {"id": f"a{n}-{calls}-{start}", "people": [{"name": f"Ami{n}", "numbers": [number(n)]}],
            "apps": ["whatsapp", "google_messages"], "start": now + start, "message": message, "calls": calls,
            "activated": now + start, **({"end": now + end} if end is not None else {}), **more}


def clock():
    return int(shell("date +%s%3N").strip())


def minute_of_day():
    h, m = shell("date +%H:%M").strip().split(":")
    return int(h) * 60 + int(m)


def write_xml(name, values):
    kinds = {bool: "boolean", int: "long" if name == "sosring_prefs" else "int"}
    rows = []
    for key, value in values.items():
        if isinstance(value, (list, str)):
            text = value if isinstance(value, str) else json.dumps(value)
            rows.append(f'<string name="{key}">{html.escape(text)}</string>')
        else:
            kind = "int" if key.endswith("minutes") else kinds[type(value)]
            rows.append(f'<{kind} name="{key}" value="{str(value).lower()}" />')
    xml = "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n" + "\n".join(rows) + "\n</map>\n"
    shell_in = f"cat > /data/local/tmp/x.xml && chmod 644 /data/local/tmp/x.xml && run-as {PKG} cp /data/local/tmp/x.xml shared_prefs/{name}.xml"
    adb("shell", shell_in, input_text=xml)


def app(vips=(), accesses=(), mode="SECOND", paused=0, **temporary):
    """Stops the app, writes its settings, starts it. Forgets the calls and events of before."""
    # Android rebinds the notification listener, hence the app, right after a stop: twice.
    for _ in range(2):
        shell(f"am force-stop {PKG}")
        shell(f"run-as {PKG} sh -c 'mkdir -p shared_prefs; rm -f shared_prefs/sosring_call_attempts.xml files/event_log.jsonl'")
        write_xml("sosring_prefs", {"vip_contacts": list(vips), "call_alert_mode": mode, "repeat_call_window_minutes": 5,
                                    "call_ramp_enabled": True, "service_enabled": True, "mute_until_timestamp": paused})
        write_xml("temporary_authorizations", {"list": list(accesses), **temporary})
    shell(f"monkey -p {PKG} -c android.intent.category.LAUNCHER 1")
    if not until(running, 15):
        sys.exit("the monitoring service did not start")
    until(lambda: "Notification listener connected" in shell(f"logcat -d --pid=$(pidof {PKG}) -s SOSRingMessages"), 8)
    shell("input keyevent KEYCODE_HOME")


def running():
    return "isForeground=true" in shell(f"dumpsys activity services {PKG}/com.lorenzomarci.sosring.CallMonitorService")


def alert():
    """What the phone is doing now for the app, as Android sees it."""
    uid = re.search(r"\d+", shell(f"pm list packages -U {PKG}").split("uid:")[-1])[0]
    audio = adb("exec-out", "dumpsys audio")
    sound = any(f"u/pid:{uid}/" in l and "state:started" in l and "USAGE_ALARM" in l for l in audio.splitlines())
    current = re.search(r"CurrentVibration:(.*?)NextVibration:", adb("exec-out", "dumpsys vibrator_manager"), re.S)
    vibration = bool(current and PKG in current[1])
    volume = alarm_volume(audio)
    if sound and vibration:
        return URGENT if volume >= 5 else RINGS
    return RINGS_ONLY if sound else VIBRATES if vibration else SILENT


def alarm_volume(audio=None):
    return int(re.search(r"- STREAM_ALARM:.*?streamVolume:(\d+)", audio or adb("exec-out", "dumpsys audio"), re.S)[1])


def restored():
    return alarm_volume() == ALARM and shell("settings get global zen_mode").strip() == "0" and alert() == SILENT


def log(kind="CALL"):
    """The app's own event log, last state of each event."""
    events = {}
    for i, line in enumerate(shell(f"run-as {PKG} cat files/event_log.jsonl").splitlines()):
        if line.startswith("{"):
            e = json.loads(line)
            events[e.get("id", i)] = e
    return [e for e in events.values() if e["kind"] == kind]


# ------------------------------------------------------------------- events

def call_state():
    return max((int(s) for s in re.findall(r"mCallState=(\d)", adb("exec-out", "dumpsys telephony.registry"))), default=-1)


def settle(read=None):
    """The alert has had time to start: 0.3 s after ringing, a margin for the emulator."""
    time.sleep(1.2)
    return (read or alert)()


def call(who, answer=False, read=None):
    who = who if isinstance(who, str) else number(who)
    adb("emu", "gsm", "call", who)
    if not until(lambda: call_state() == 1, 8):
        return "pas de sonnerie"
    seen = settle(read)
    if answer:
        adb("emu", "gsm", "accept", who)
        until(lambda: call_state() == 2, 5)
    adb("emu", "gsm", "cancel", who)
    until(lambda: call_state() == 0, 5)
    time.sleep(2.2)  # Less would look like a call the network delivers again.
    return seen


def fake(action, **extras):
    args = " ".join(f"--es {k} {shlex.quote(v)}" for k, v in extras.items())
    shell(f"am broadcast --include-stopped-packages -n com.whatsapp/.FakeWhatsApp -a {action} {args}")


def app_call():
    """A call managed by an app: Android lists it here, not in the state of the phone line."""
    return "tpac=ComponentInfo{com.whatsapp" in adb("exec-out", "dumpsys telecom").split("mCallAudioManager")[0]


def whatsapp_call(who=None, wait=0, **more):
    fake("ring", **({"who": who} if who else {}), **more)
    if not until(app_call, 8):
        fake("end")
        return "pas de sonnerie"
    time.sleep(wait)
    seen = settle()
    fake("end")
    until(lambda: not app_call(), 5)
    time.sleep(2.2)
    return seen


def inactive_call(call_id, text, end=True):
    fake("inactive", id=call_id, text=text)
    seen = settle()
    if end:
        fake("end", id=call_id)
        time.sleep(0.5)
    return seen


def message_alert(send, rings=False):
    """The alert of a message is short: watch for it."""
    send()
    seen = SILENT
    end = time.time() + 4
    while time.time() < end and (seen == SILENT or (rings and seen == VIBRATES)):
        now = alert()
        seen = now if now != SILENT else seen
    until(lambda: alert() == SILENT, 20)
    return seen


def sms(n, text="Bonjour"):
    return lambda: adb("emu", "sms", "send", number(n), text)


def forward(minutes):
    """Moves the clock; due alarms go off."""
    shell(f"date @{clock() // 1000 + minutes * 60}")


# ------------------------------------------------------------------- checks

results = []


def check(name, got, want):
    ok = got == want
    results.append(ok)
    print(f"  {'ok ' if ok else 'NON'}  {name}" + ("" if ok else f" : attendu {want}, obtenu {got}"), flush=True)


def group_vip():
    app([vip(1), vip(2), vip(3), vip(4, "FIRST"), vip(5), vip(6)])
    check("deux appels : alerte au 2e", [call(1), call(1)], [SILENT, URGENT])
    check("tout est remis", restored(), True)
    check("06…, puis +33…", [call("0600000002"), call(2)], [SILENT, URGENT])
    check("1er appel décroché : on repart de zéro", [call(3, answer=True), call(3)], [SILENT, SILENT])
    check("VIP réglé dès le 1er appel", call(4), URGENT)
    check("VIP : volume d'alarme au maximum", call(4, read=alarm_volume), 7)
    check("un VIP, puis un autre", [call(5), call(6)], [SILENT, SILENT])
    check("inconnu, deux appels", [call(50), call(50)], [SILENT, SILENT])
    check("journal : 2e appel d'un VIP", [(e.get("count"), e.get("rings", False)) for e in log() if e.get("who") == "Vip1"], [(1, False), (2, True)])


def group_access():
    now = minute_of_day()
    night = {"night_start": (now - 60) % 1440, "night_end": (now + 60) % 1440}
    app([vip(1, "FIRST")], [access(10), access(11, "RING_AND_VIBRATE"), access(12, "RING_ONLY"), access(13, "NONE"),
        access(14, start=-20 * MIN, end=-10 * MIN), access(15, start=30 * MIN), access(16, exceptNight=True),
        access(17, "RING_AND_VIBRATE", start=-20 * MIN), access(17, "VIBRATE_ONLY", start=-MIN),
        access(18, stopped=clock() - 1000)], **night)
    check("vibre", call(10), VIBRATES)
    check("sonne et vibre", call(11), RINGS)
    check("sonne sans vibrer", call(12), RINGS_ONLY)
    check("tout est remis", restored(), True)
    check("appels exclus", call(13), SILENT)
    check("terminé", call(14), SILENT)
    check("pas commencé", call(15), SILENT)
    check("arrêté", call(18), SILENT)
    check("pause de nuit", call(16), SILENT)
    check("deux laisser-passer : le dernier activé", call(17), VIBRATES)
    app([vip(1, "FIRST")], [access(10)], paused=clock() + 60 * MIN)
    check("application en pause", call(10), SILENT)
    check("en pause, un VIP passe", call(1), URGENT)
    app([], [access(10, everyone=True, people=[])])
    check("tout le monde", call(51), VIBRATES)


def group_sms():
    app([vip(1)], [access(20), access(21, message="SOUND_ONLY"), access(22, apps=["whatsapp"]),
        access(23, escalation={"duration": 2, "frequency": 1, "after": "STOP"})])
    check("laisser-passer « vibre »", message_alert(sms(20)), VIBRATES)
    check("laisser-passer « sonne »", message_alert(sms(21), rings=True), RINGS_ONLY)
    check("SMS exclus", message_alert(sms(22)), SILENT)
    check("inconnu", message_alert(sms(52)), SILENT)
    check("VIP : les messages n'alertent pas", message_alert(sms(1)), SILENT)
    check("relance : premier message", message_alert(sms(23)), VIBRATES)
    first = message_alert(lambda: forward(1), rings=True)
    check("relance après 1 min, plus forte", first in (RINGS, URGENT), True)
    check("relance au maximum après 2 min", message_alert(lambda: forward(1), rings=True), URGENT)
    check("puis plus rien", message_alert(lambda: forward(1)), SILENT)
    check("journal : volumes des relances", [e.get("volume") for e in log("REMINDER")], [70, 100])
    app([], [access(24, escalation={"duration": 2, "frequency": 1, "after": "STOP"})])
    shell("cmd audio set-ringer-mode NORMAL")
    try:
        check("téléphone non silencieux : le premier message ne sonne pas en plus", message_alert(sms(24)), VIBRATES)
        first = message_alert(lambda: forward(1), rings=True)
        check("téléphone non silencieux : la relance sonne", first in (RINGS, URGENT), True)
        check("tout est remis", restored(), True)
    finally:
        shell("cmd audio set-ringer-mode SILENT")


def group_whatsapp():
    spaces = lambda n: f"+33\u00a06 00 00 00 {n:02d}"
    app([vip(30), vip(31), vip(32), vip(33, name="Camille")], [access(34), access(35, message="SOUND_ONLY", end=None)])
    check("message, laisser-passer « vibre »", message_alert(lambda: fake("message", id="m34", who="Ami34")), VIBRATES)
    check("message d'un inconnu", message_alert(lambda: fake("message", id="m99", who="Zoé")), SILENT)
    check("compte actif : VIP, deux appels", [whatsapp_call(spaces(30)), whatsapp_call(spaces(30))], [SILENT, URGENT])
    check("tout est remis", restored(), True)
    check("WhatsApp, puis appel ordinaire", [whatsapp_call(spaces(31)), call(31)], [SILENT, URGENT])
    check("compte actif : laisser-passer", whatsapp_call(spaces(34)), VIBRATES)
    inactive = lambda i, who, end=True: inactive_call(i, f"Appel vocal de {who}", end)
    check("compte inactif : 2e appel, 1re notification encore là", [inactive("c1", spaces(32), False), inactive("c2", spaces(32), False)], [SILENT, URGENT])
    fake("end", id="c1"); time.sleep(0.5)
    check("l'alerte du 2e continue", alert(), URGENT)
    fake("end", id="c2"); time.sleep(0.8)
    check("tout est remis", restored(), True)
    check("compte inactif : VIP par son nom", [inactive("c3", "Camille"), inactive("c4", "Camille")], [SILENT, URGENT])
    check("compte inactif : inconnu", [inactive("c5", spaces(53)), inactive("c6", spaces(53))], [SILENT, SILENT])
    check("journal : aucun numéro", bool(re.search(r"6\s?00\s?00", shell(f"run-as {PKG} cat files/event_log.jsonl"))), False)
    app([vip(30)], [access(34)])
    fake("ring", who=spaces(30))
    until(app_call, 8)
    time.sleep(1)
    fake("unnotify")
    time.sleep(1.5)
    check("appelant connu, notification déjà retirée : pas de secours", settle(), SILENT)
    fake("end")
    until(lambda: not app_call(), 5)
    time.sleep(2.2)
    check("appelant inconnu : comme le dernier laisser-passer, après 2 s", whatsapp_call(wait=2), VIBRATES)


def contact(name, *numbers):
    """Adds someone to the emulator's phone book."""
    uri = "content://com.android.contacts"
    shell(f"content insert --uri {uri}/raw_contacts --bind account_type:n: --bind account_name:n:")
    raw = max(int(i) for i in re.findall(r"_id=(\d+)", shell(f"content query --uri {uri}/raw_contacts --projection _id")))
    for kind, value in (("name", name), *(("phone_v2", number(n)) for n in numbers)):
        shell(f"content insert --uri {uri}/data --bind raw_contact_id:i:{raw} --bind mimetype:s:vnd.android.cursor.item/{kind} --bind data1:s:{shlex.quote(value)}")


def group_senders():
    shell("content delete --uri content://com.android.contacts/raw_contacts")
    contact("Camille Longnom", 70)
    now = clock()
    app([], [access(70), access(71), access(72, escalation={"duration": 2, "frequency": 1, "after": "STOP"})])
    message = lambda **k: message_alert(lambda: fake("message", **k))
    check("WhatsApp affiche le nom du répertoire, pas celui du laisser-passer", message(id="m70", who="Camille Longnom"), VIBRATES)
    check("WhatsApp affiche un numéro", message(id="m71", who="+33\u00a06 00 00 00 71"), VIBRATES)
    check("journal : le nom du laisser-passer, et WhatsApp", [(e.get("who"), e.get("app")) for e in log("MESSAGE")], [("Ami70", "whatsapp"), ("Ami71", "whatsapp")])
    check("appel WhatsApp, puis ordinaire", [whatsapp_call("Camille Longnom"), call(70)], [VIBRATES, VIBRATES])
    check("journal : même nom, origine différente", [(e.get("who"), e.get("app")) for e in log()], [("Ami70", "whatsapp"), ("Ami70", None)])
    check("autre numéro", message(id="m73", who="+33\u00a06 00 00 00 73"), SILENT)
    check("un message", message(id="m72", who="Ami72", at=str(now)), VIBRATES)
    check("le même, republié avec un de plus au compteur", message(id="m72", who="Ami72", at=str(now), count="2"), SILENT)
    check("un nouveau message", message(id="m72", who="Ami72", at=str(now + 1000), count="3"), VIBRATES)
    check("journal : deux messages", sum(e.get("who") == "Ami72" for e in log("MESSAGE")), 2)
    shortcut = {"id": "s74", "people": access(74)["people"], "apps": ["whatsapp"], "message": "VIBRATE_ONLY", "calls": "VIBRATE_ONLY", "minutes": 60}
    app([], [], shortcuts=[shortcut])
    sent = clock()
    check("message avant le laisser-passer", message(id="m74", who="Ami74", at=str(sent)), SILENT)
    widget_tap("s74")
    check("le même, republié après l'activation", message(id="m74", who="Ami74", at=str(sent)), SILENT)
    check("le suivant", message(id="m74", who="Ami74", at=str(sent + 1000), count="2"), VIBRATES)
    check("envoyé avant, arrivé après", message(id="m75", who="Ami74", at=str(sent - 600_000)), VIBRATES)


def group_oneperson():
    """All the numbers of a contact card are one person; a number on two people's cards is neither's."""
    shell("content delete --uri content://com.android.contacts/raw_contacts")
    contact("Sam", 80, 81)
    contact("Alix", 82, 83, 90)
    contact("Camille", 84, 90)
    reminder = {"duration": 2, "frequency": 1, "after": "STOP"}
    app([vip(80, name="Sam")], [access(82, escalation=reminder), access(85, calls="NONE", message="VIBRATE_ONLY", escalation=reminder)])
    check("VIP : un appel de chacun de ses numéros", [call(80), call(81)], [SILENT, URGENT])
    check("tout est remis", restored(), True)
    app([vip(80, name="Sam")], [access(82, escalation=reminder), access(85, calls="NONE", escalation=reminder)])
    check("VIP : WhatsApp, puis son autre numéro", [whatsapp_call("Sam"), call(81)], [SILENT, URGENT])
    check("laisser-passer : l'autre numéro de la fiche", call(83), VIBRATES)
    check("le fixe de la famille", call(90), VIBRATES)
    check("l'autre personne de ce fixe", call(84), SILENT)
    check("SMS de l'autre numéro", message_alert(sms(83)), VIBRATES)
    check("quelqu'un d'autre appelle, décroché", call(86, answer=True), SILENT)
    check("la relance continue", message_alert(lambda: forward(1), rings=True) in (RINGS, URGENT), True)
    call(82, answer=True)
    check("la personne appelle, décroché : plus de relance", message_alert(lambda: forward(1)), SILENT)
    check("journal : raison de l'arrêt", [e.get("why") for e in log("REMINDER_STOPPED")], ["ANSWERED"])
    app([vip(1)], [{**access(0), "people": [], "everyone": True}])
    check("« Tout le monde » : appel masqué", call("#"), VIBRATES)
    app([], [])
    open_app()
    check("VIP, « Ajouter », depuis les contacts", touch('text="VIP') and touch('text="VIP.*text="(?:Add|ADD)"')
          and touch('text="Pick from contacts"'), True)
    check("toucher sa fiche", touch('text="Alix"'), True)
    shown = until(lambda: "2 numbers · " in screen(), 10)
    check("une seule ligne, ses deux numéros à elle", shown, True)
    time.sleep(1)
    check("son deuxième numéro est celui du VIP", [call(83), call(82)], [SILENT, URGENT])


def group_discussions():
    def scope(*names, **more):
        return {"discussions": {"chosen": [{"app": "whatsapp", "name": n} for n in names], "minutes": 5, "messages": 3, **more}}
    nobody = {"people": []}
    post = lambda group, who="Zoé": message_alert(lambda: fake("message", id=f"g{group}", who=who, group=group))
    app([], [access(90, **{**nobody, **scope("Foot")}), access(91, start=-2 * MIN, **scope(people=True)), access(93, **{**nobody, **scope("equipe projt")})])
    check("groupe choisi", post("Foot"), VIBRATES)
    check("groupe non choisi", post("Famille"), SILENT)
    check("la même personne en direct", message_alert(lambda: fake("message", id="d1", who="Zoé")), SILENT)
    check("les deux messages suivants, puis le 3e", [post("Foot"), post("Foot"), post("Foot")], [SILENT, SILENT, VIBRATES])
    check("une personne autorisée aussi dans les groupes", post("Famille", "Ami91"), VIBRATES)
    check("nom saisi à la main, avec une faute", post("⚽ Équipe projet"), VIBRATES)
    forward(6)
    check("cinq minutes plus tard", post("Foot"), VIBRATES)
    check("appel du groupe", whatsapp_call("Foot", group="1"), VIBRATES)
    check("appel d'un autre groupe", whatsapp_call("Famille", group="1"), SILENT)
    check("journal", [(e.get("who"), e.get("group"), e.get("why")) for e in log("MESSAGE")][:3],
          [("Zoé", "Foot", None), ("Zoé", None, "NO_ACCESS"), ("Zoé", "Foot", "GROUP_PACE")])
    check("journal des appels", [(e.get("group"), e.get("vibrates", False)) for e in list({e["id"]: e for e in log("CALL")}.values())],
          [("Foot", True), ("Famille", False)])
    seen = shell(f"run-as {PKG} cat shared_prefs/temporary_authorizations.xml")
    check("groupes retenus pour le panneau", [n in html.unescape(seen).split('name="discussions"')[-1].split("</string>")[0] for n in ("Foot", "Famille")], [True, True])
    app([], [access(92, **{**nobody, "everyone": True})])
    check("« Tout le monde » sans les groupes", [post("Foot"), whatsapp_call("Foot", group="1")], [SILENT, SILENT])
    app([], [access(92, **{**nobody, "everyone": True, **scope(all=True)})])
    check("avec tous les groupes", [post("Foot"), whatsapp_call("Foot", group="1")], [VIBRATES, VIBRATES])


def group_panel():
    """Chooses groups in the panel, as a user does."""
    post = lambda group, who="Zoé": message_alert(lambda: fake("message", id=f"g{group}", who=who, group=group))
    shell("am force-stop com.whatsapp")   # Its notifications still shown would be groups already seen.
    app([], [access(95, apps=[], calls="RING_ONLY")])
    check("groupes vus dans une notification", [post("Travail"), post("Foot")], [SILENT, SILENT])
    open_app()
    check("ouvrir le panneau", touch('text="vibrates until|text="rings until'), True)
    check("« Groupe… »", touch('text="Group…"'), True)
    check("la liste le propose", touch('text="Foot · WhatsApp"'), True)
    check("avertissement sur la sourdine", "Must not be muted in WhatsApp" in screen(), True)
    check("saisir un nom", touch('text="Group…"') and touch('text="Type the name"') and touch('resource-id="[^"]*groupNameField"'), True)
    shell("input text Famile")
    check("ajouter", touch('text="(?:Add|ADD)"'), True)
    check("pas encore vu", "not seen in a notification yet" in screen(), True)
    check("plus de réglages", touch('text="More settings"'), True)
    shell("input swipe 540 1700 540 700")
    time.sleep(1)
    check("messages autorisés", touch('text="Messages"'), True)
    seen = screen()
    check("rythme et options", [t in seen for t in ('text="All group conversations"', 'text="In groups too"', "at most one alert every")], [True] * 3)
    shell("input swipe 540 1900 540 500"); shell("input swipe 540 1900 540 500"); time.sleep(1)
    check("enregistrer", touch('text="Save"'), True)
    check("les deux noms à l'accueil", until(lambda: "Ami95, Foot, Famile" in screen(), 10), True)
    time.sleep(3)
    check("le groupe choisi alerte", post("Foot"), RINGS_ONLY)
    check("le nom saisi aussi, malgré la faute", post("Famille"), RINGS_ONLY)
    check("pas un autre", post("Travail"), SILENT)
    open_app()
    touch('text="rings until')
    seen = screen()
    check("le vrai nom remplace le nom saisi", [f'text="{n}"' in seen for n in ("Famille", "Famile")], [True, False])


def group_people():
    """Adds someone in the panel, from the phone book or by typing a number."""
    shell("content delete --uri content://com.android.contacts/raw_contacts")
    contact("Camille Longnom", 96)
    app([], [access(97, apps=[])])
    check("un inconnu appelle, puis un contact par WhatsApp", [call(95), whatsapp_call("Camille Longnom")], [SILENT, SILENT])
    open_app()
    check("ouvrir le panneau", touch('text="vibrates until'), True)
    check("les deux sont proposés", until(lambda: all(f'text="{t}"' in screen() for t in ("Camille Longnom", number(95))), 10), True)
    check("« Contact… »", touch('text="Contact…"'), True)
    check("ouvre directement le répertoire", until(lambda: f'package="{PKG}"' not in screen(), 10), True)
    shell("input keyevent KEYCODE_BACK")
    check("« Numéro… »", touch('text="Number…"') and touch('resource-id="[^"]*etDialogNumber"'), True)
    shell(f"input text {shlex.quote(number(98))}")
    check("ajouter et enregistrer", touch('text="(?:Add|ADD)"') and touch('text="Save"'), True)
    check("le numéro saisi passe", call(98), VIBRATES)


def widget_tap(shortcut, times=1):
    """What a tile of the home screen widget sends. Several taps go out together."""
    one = f"am broadcast -n {PKG}/com.lorenzomarci.sosring.ShortcutWidget -a fr.selrak.appelsurgents.SHORTCUT_TAP -d shortcut:{shortcut}"
    shell(" & ".join([one] * times) + "; wait")
    time.sleep(1.2)  # Sooner, the next tap would count as a double one.


def screen():
    shell("uiautomator dump /data/local/tmp/ui.xml")
    return html.unescape(shell("cat /data/local/tmp/ui.xml"))


def banner():
    """A notification banner, even leaving, takes the touches meant for the app."""
    windows = shell("dumpsys input").split("Windows:", 1)[-1].split("RecentQueue", 1)[0]
    return any("NotificationShade" in l and "NOT_VISIBLE" not in l and "NOT_TOUCHABLE" not in l for l in windows.splitlines() if "name=" in l)


def touch(attribute):
    """Touches the first element of the screen with that attribute, once it is there."""
    spot = None
    def seen():
        nonlocal spot
        spot = re.search(rf'{attribute}[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', screen())
        return spot
    until(lambda: not banner(), 12)
    if not until(seen, 15):
        return False
    x1, y1, x2, y2 = map(int, spot.groups())
    shell(f"input tap {(x1 + x2) // 2} {(y1 + y2) // 2}")
    time.sleep(1.2)
    return True


def open_app():
    shell(f"monkey -p {PKG} -c android.intent.category.LAUNCHER 1")


def home_tap(text):
    """Touches a text of the app's home screen."""
    open_app()
    return touch(f'text="{text}"')


def group_names():
    """Names two people together in the panel, as a user does."""
    duo = access(80)["people"] + access(81)["people"]
    shortcut = {"id": "s80", "people": duo, "apps": ["whatsapp"], "message": "VIBRATE_ONLY", "calls": "VIBRATE_ONLY", "minutes": 60}
    app([], [{**access(80), "people": duo}], shortcuts=[shortcut, {**shortcut, "id": "s82", "people": access(82)["people"]}])
    open_app()
    check("sans nom : les deux personnes, deux fois", until(lambda: screen().count('text="Ami80, Ami81"') == 2, 10), True)
    check("ouvrir le laisser-passer", touch('text="vibrates until'), True)
    check("toucher le nom du groupe", touch('resource-id="[^"]*accessGroupName"'), True)
    shell("input text Foot"); shell("input keyevent KEYCODE_BACK")
    check("enregistrer", touch('text="Save"'), True)
    check("le nom partout sur l'accueil", until(lambda: screen().count('text="Foot"') == 2, 10), True)
    check("ajouter une personne au laisser-passer", touch('text="vibrates until') and touch('text="Ami82"') and touch('text="Save"'), True)
    check("les deux gardent le nom", until(lambda: screen().count('text="Foot"') == 2, 10), True)
    check("la personne ajoutée passe", call(82), VIBRATES)
    check("les autres aussi", call(81), VIBRATES)
    time.sleep(1)
    widget_tap("s80")
    check("journal : le groupe pour un laisser-passer", [e.get("access") for e in log("ACCESS_ADDED")][-1:], [["Foot"]])
    check("journal : la personne pour un appel", [(e.get("access"), e.get("who")) for e in log("CALL")][-1:], [(["Foot"], "Ami81")])
    saved = lambda: json.loads(html.unescape(re.search(r'name="shortcuts">(.*?)<', shell(f"run-as {PKG} cat shared_prefs/temporary_authorizations.xml"))[1]))
    check("le raccourci n'enregistre que le groupe", [(s["id"], s["people"], len(s["groups"])) for s in saved()[:1]], [("s80", [], 1)])


def group_groups():
    """A group made of people and a conversation; the names of before 02/01/2027 become groups."""
    duo = access(83)["people"] + access(84)["people"]
    shortcut = {"id": "s83", "people": duo, "apps": ["whatsapp"], "message": "VIBRATE_ONLY", "calls": "VIBRATE_ONLY", "minutes": 60}
    app([], [{**access(83), "people": duo}, access(85)], shortcuts=[shortcut], groups=[{"name": "Duo", "sets": [duo]}])
    open_app()
    check("ancien nom repris, au raccourci et au laisser-passer", until(lambda: screen().count('text="Duo"') == 2, 10), True)
    check("ses personnes passent, les autres laisser-passer aussi", [call(84), call(85)], [VIBRATES, VIBRATES])
    family = {"id": "g", "name": "Famille", "people": access(86)["people"], "discussions": [{"name": "Chorale", "app": "whatsapp"}]}
    app([], [{**access(87), "groups": ["g"]}], groups=[family])
    chat = lambda who, at: message_alert(lambda: fake("message", id="c1", who=who, group="Chorale", at=str(at)))
    check("groupe : sa personne, son autre personne à part", [call(86), call(87)], [VIBRATES, VIBRATES])
    check("groupe : sa discussion", chat("Zoé", clock()), VIBRATES)
    open_app()
    check("le nom du groupe, puis la personne à part", until(lambda: 'text="Famille, Ami87"' in screen(), 10), True)
    app([], [{**access(87), "groups": ["g"]}], groups=[{**family, "people": [], "discussions": []}])
    check("retirés du groupe, ils ne passent plus", [call(86), chat("Zoé", clock() + 5000), call(87)], [SILENT, SILENT, VIBRATES])


def group_shortcuts():
    shortcut = {k: v for k, v in access(60).items() if k in ("people", "apps", "message", "calls")}
    app([], [], shortcuts=[{**shortcut, "id": "s60", "minutes": 60}])
    check("raccourci pas touché", call(60), SILENT)
    widget_tap("s60")
    check("widget : une touche lance", call(60), VIBRATES)
    widget_tap("s60")
    check("widget : la suivante arrête", call(60), SILENT)
    widget_tap("s60", times=2)
    check("widget : une double touche compte pour une", call(60), VIBRATES)
    check("accueil : raccourci touché", home_tap("Ami60"), True)
    check("accueil : il est arrêté", call(60), SILENT)
    app([], [], shortcuts=[{**shortcut, "id": "s61", "tonight": True}])
    open_app()
    same = lambda: until(lambda: 'text="vibrates · until tonight"' in screen(), 10)
    check("jusqu'à ce soir : avant", same(), True)
    check("touché", touch('text="Ami60"'), True)
    # After 11 PM, tonight is tomorrow: the day comes before the hour.
    check("il est en cours, avec l'heure", until(lambda: re.search(r'text="vibrates until (?:\w{3} )?\d', screen()) is not None, 10), True)
    check("le raccourci dit toujours « ce soir »", same(), True)
    check("prolongé", touch('text="\\+30 min"'), True)
    check("il donne la nouvelle heure", until(lambda: "until tonight" not in screen(), 10), True)


def group_clock():
    app([vip(40), vip(41)])
    check("1er appel", call(40), SILENT)
    forward(4)
    check("heure du téléphone changée : on repart de zéro", call(40), SILENT)
    app([vip(41)])
    first = call(41)
    old = shell(f"pidof {PKG}").strip()
    shell(f"kill -9 {old}")
    until(lambda: shell(f"pidof {PKG}").strip() not in ("", old) and running(), 20)
    time.sleep(1.5)
    check("application tuée entre deux appels", [first, call(41)], [SILENT, URGENT])


def group_boot():
    shell("content delete --uri content://com.android.contacts/raw_contacts")
    contact("Vip42", 42, 44)
    app([vip(42), vip(43)])
    shell(f"locksettings set-pin {PIN}")
    adb("reboot")
    time.sleep(4)
    try:
        ready = until(lambda: "LockedCallService" in shell(f"dumpsys activity services {PKG}"), 90, 1)
        check("redémarré, pas encore déverrouillé : service présent", ready, True)
        check("VIP avant déverrouillage, un appel de chaque numéro", [call(42), call(44)], [SILENT, URGENT])
        check("inconnu avant déverrouillage", [call(54), call(54)], [SILENT, SILENT])
        shell("input keyevent KEYCODE_WAKEUP"); shell("wm dismiss-keyguard"); time.sleep(1)
        shell(f"input text {PIN}"); shell("input keyevent KEYCODE_ENTER")
        check("déverrouillé : surveillance normale", until(running, 40, 1), True)
        time.sleep(3)
        check("appels suivants", [call(43), call(43)], [SILENT, URGENT])
        check("journal : appels d'avant déverrouillage", sum(e.get("why") == "LOCKED" for e in log()), 4)
    finally:
        shell(f"locksettings clear --old {PIN}")


GROUPS = {n[6:]: f for n, f in list(globals().items()) if n.startswith("group_")}


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("groups", nargs="*", help=", ".join(GROUPS))
    p.add_argument("--keep", action="store_true", help="leave the emulator running")
    a = p.parse_args()
    unknown = [g for g in a.groups if g not in GROUPS]
    if unknown:
        p.error(f"unknown group: {unknown}")
    began, awake = time.time(), time.monotonic()
    start_emulator()
    try:
        adb("root")
        until(lambda: "uid=0" in shell("id"), 10)
        shell("settings put global auto_time 0")
        install()
        for name in a.groups or GROUPS:
            t = time.time()
            print(name, flush=True)
            GROUPS[name]()
            print(f"  ({time.time() - t:.0f} s)", flush=True)
    finally:
        if not a.keep and ours():
            adb("emu", "kill")
    # On a Mac, the monotonic clock stops during sleep.
    slept = (time.time() - began) - (time.monotonic() - awake)
    if slept > 5:
        print(f"Le Mac a dormi {slept:.0f} s pendant les essais : résultat à refaire, écran ouvert")
        results.append(False)
    print(f"{sum(results)} / {len(results)} en {time.time() - began:.0f} s")
    sys.exit(0 if results and all(results) else 1)


if __name__ == "__main__":
    main()
