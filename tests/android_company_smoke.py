#!/usr/bin/env python3
"""Smoke test the actual debug app with a disposable Android emulator."""
import argparse, pathlib, re, subprocess, time, xml.etree.ElementTree as ET

parser=argparse.ArgumentParser()
parser.add_argument("--case",choices=("lifecycle","outcomes","persistence","all"),default="all")
args=parser.parse_args()
PACKAGE="com.orbitalcatch.boosterlander"
ACTIVITY=PACKAGE+"/.MainActivity"
OUT=pathlib.Path("build/company-device-qa")
OUT.mkdir(parents=True,exist_ok=True)
PREF="shared_prefs/orbital_catch_prefs.xml"

class DeviceUnavailable(RuntimeError):
    pass

def adb(*args,check=True,timeout=20):
    try:
        result=subprocess.run(["adb","-s","emulator-5554",*args],check=False,text=True,capture_output=True,timeout=timeout)
    except subprocess.TimeoutExpired as exc:
        raise DeviceUnavailable("ADB command timed out: "+str(args)) from exc
    if result.returncode and any(x in result.stderr.lower() for x in ("device offline","no devices","not found","device unauthorized")):
        raise DeviceUnavailable("ADB lost emulator: "+result.stderr.strip())
    if check: result.check_returncode()
    return result.stdout

def health():
    state=adb("get-state",timeout=8).strip()
    if state!="device": raise DeviceUnavailable("Unexpected emulator state: "+state)
    return state

def init():
    adb("shell","settings","put","system","accelerometer_rotation","0")
    adb("shell","settings","put","system","user_rotation","1")
    adb("shell","wm","size","480x854")
    adb("shell","wm","density","160")
    adb("shell","pm","clear",PACKAGE)
    # Seed the previous release's pilot records into the disposable debug app.
    # No company save exists yet; verify migration leaves these values untouched.
    old='<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><int name="career_xp" value="75" /><int name="best_score_2" value="800" /><int name="paint" value="1" /><boolean name="daily_20000" value="true" /></map>'
    subprocess.run(["adb","-s","emulator-5554","shell","run-as "+PACKAGE+" sh -c 'mkdir -p shared_prefs; cat > "+PREF+"'"],input=old,text=True,check=True,capture_output=True,timeout=20)
    adb("logcat","-c")
    print(adb("shell","am","start","-W","-n",ACTIVITY),flush=True)
    health()

def snapshot():
    adb("shell","uiautomator","dump","/sdcard/company-qa.xml",timeout=20)
    return ET.fromstring(adb("shell","cat","/sdcard/company-qa.xml"))

def assert_right_column():
    r=snapshot()
    company=next(n for n in r.iter("node") if n.get("text","").strip().upper()=="COMPANY CAREER")
    cb=list(map(int,re.findall(r"\d+",company.attrib["bounds"])))
    # The app intentionally rotates its landscape root when the OS display
    # is portrait. UIAutomator reports physical screen coordinates in both.
    rotated=(cb[2]-cb[0]) < (cb[3]-cb[1])
    same_axis=(1,3) if rotated else (0,2)
    flow_axis=(0,2) if rotated else (1,3)
    group=[]
    for n in r.iter("node"):
        if not n.get("text","").strip(): continue
        b=list(map(int,re.findall(r"\d+",n.get("bounds",""))))
        if len(b)==4 and all(abs(b[i]-cb[i])<3 for i in same_axis): group.append(b)
    group.sort(key=lambda b:b[flow_axis[0]])
    print("Company control bounds", "rotated" if rotated else "landscape", group,flush=True)
    assert len(group)==5,group
    assert all(a[flow_axis[1]]<=b[flow_axis[0]] for a,b in zip(group,group[1:])),group

def assert_old_pilot_records():
    root=ET.fromstring(adb("shell","run-as",PACKAGE,"cat",PREF))
    for key,expected in (("career_xp","75"),("best_score_2","800"),("paint","1"),("daily_20000","true")):
        entry=root.find(f"./*[@name='{key}']")
        assert entry is not None and entry.get("value")==expected,(key,entry)

def screen(name):
    (OUT/(name+".png")).write_bytes(subprocess.check_output(["adb","-s","emulator-5554","exec-out","screencap","-p"],timeout=12))

def node(name,timeout=20):
    end=time.monotonic()+timeout
    while time.monotonic()<end:
        try:
            tree=snapshot()
            n=next((n for n in tree.iter("node") if n.get("text","").strip().upper()==name.upper() or n.get("content-desc","").strip().upper()==name.upper()),None)
            if n is not None: return n
            # Disposable fresh-device onboarding, not an app permission or user consent.
            full=next((n for n in tree.iter("node") if n.get("package")=="android" and n.get("text")=="Viewing full screen"),None)
            got=next((n for n in tree.iter("node") if n.get("package")=="android" and n.get("text")=="Got it"),None)
            if full is not None and got is not None:
                x1,y1,x2,y2=map(int,re.findall(r"\d+",got.attrib["bounds"]))
                adb("shell","input","tap",str((x1+x2)//2),str((y1+y2)//2))
                print("Dismissed Android fullscreen onboarding",flush=True)
        except (ET.ParseError,subprocess.CalledProcessError): pass
        time.sleep(1)
    raise AssertionError("UI control not found: "+name)

def tap(name):
    n=node(name)
    x1,y1,x2,y2=map(int,re.findall(r"\d+",n.attrib["bounds"]))
    adb("shell","input","tap",str((x1+x2)//2),str((y1+y2)//2))

def state():
    health()
    raw=adb("shell","run-as",PACKAGE,"cat",PREF,check=False,timeout=10)
    if not raw.strip(): return None
    try:
        root=ET.fromstring(raw)
        text=root.find("./string[@name='company_career_v1']")
        if text is None: return None
        v,c=text.text.split(";")
        return list(map(int,v.split(","))),list(map(int,c.split(",")))
    except (ET.ParseError, ValueError): return None

def await_state(predicate,timeout=90):
    end=time.monotonic()+timeout
    while time.monotonic()<end:
        s=state()
        if s is not None and predicate(s[0]): return s[0]
        time.sleep(0.7)
    raise AssertionError("Company state timeout: "+str(state()))

def company():
    tap("COMPANY CAREER")
    node("Fly contract")
    screen("company-dashboard")

def menu():
    adb("shell","input","keyevent","KEYCODE_BACK")
    node("COMPANY CAREER")

def launch():
    tap("Fly contract")
    return await_state(lambda x:x[6]>0,15)

def menu_checks():
    init()
    node("COMPANY CAREER",timeout=40)
    assert_right_column()
    assert_old_pilot_records()
    screen("main-menu-16x9")
    print("PASS company menu, 16x9 layout and legacy pilot seed",flush=True)

def lifecycle():
    company()
    first=launch()
    assert first[0]==370 and first[1]==1200 and first[6]==1,first
    adb("shell","input","keyevent","KEYCODE_HOME")
    time.sleep(2)
    adb("shell","am","start","-W","-n",ACTIVITY)
    time.sleep(20)
    assert state()[0]==first,state()
    screen("background-resume-paused")
    print("PASS HOME/resume retained active contract for 20s",flush=True)
    adb("shell","input","keyevent","KEYCODE_ENTER")
    crash=await_state(lambda x:x[6]==0 and x[7] in (1,2),90)
    assert crash[7]==2 and crash[0]==370 and crash[1]==960 and crash[11]==38,crash
    screen("resumed-contract-crash")
    menu()
    assert state()[0]==crash
    assert_old_pilot_records()
    print("PASS explicit resume and real in-game uninsured crash",flush=True)

def outcomes():
    company()
    first=launch()
    assert first[0]==370 and first[1]==1200 and first[6]==1,first
    crash=await_state(lambda x:x[6]==0 and x[7] in (1,2),90)
    assert crash[7]==2 and crash[0]==370 and crash[1]==960 and crash[11]==38,crash
    screen("contract-crash")
    menu()
    assert state()[0]==crash
    print("PASS direct actual in-game uninsured crash",flush=True)
    company()
    tap("Insured flight")
    insured=await_state(lambda x:x[6]>0,15)
    assert insured[0]==crash[0]-45 and insured[10]==1,insured
    insuredCrash=await_state(lambda x:x[6]==0 and x[7] in (1,2),90)
    assert insuredCrash[7]==2 and insuredCrash[1]==insured[1]*88//100 and insuredCrash[4]==2,insuredCrash
    screen("company-insured-crash-report")
    menu()
    assert state()[0]==insuredCrash
    assert_old_pilot_records()
    print("PASS insured actual in-game crash",flush=True)

def persistence():
    company()
    started=launch()
    menu()
    after=await_state(lambda x:x[6]==0 and x[7]==4,15)
    assert after[0]==started[0] and after[1]==max(100,started[1]*9//10),after
    time.sleep(2)
    assert state()[0]==after
    print("PASS explicit Back and duplicate abandonment",flush=True)
    company()
    third=launch()
    adb("shell","am","force-stop",PACKAGE)
    adb("shell","am","start","-W","-n",ACTIVITY)
    node("COMPANY CAREER")
    cold=await_state(lambda x:x[6]==0 and x[7]==4,20)
    assert cold[0]==third[0] and cold[1]==max(100,third[1]*9//10),cold
    adb("shell","am","force-stop",PACKAGE)
    adb("shell","am","start","-W","-n",ACTIVITY)
    node("COMPANY CAREER")
    assert state()[0]==cold
    print("PASS cold restart and duplicate recovery",flush=True)
    adb("shell","wm","size","360x640")
    time.sleep(2)
    node("COMPANY CAREER")
    assert_right_column()
    screen("main-menu-compact")
    company()
    screen("company-dashboard-compact")
    adb("shell","input","keyevent","KEYCODE_BACK")
    node("COMPANY CAREER")
    assert_old_pilot_records()
    print("PASS compact layout and legacy pilot preservation",flush=True)

def collect_failure():
    try:
        devices=subprocess.run(["adb","devices","-l"],capture_output=True,text=True,timeout=8)
        (OUT/"adb-devices.txt").write_text(devices.stdout+devices.stderr)
        print(devices.stdout,flush=True)
        health()
    except Exception as exc:
        print("Device diagnostics unavailable:",exc,flush=True)
        return
    for name,cmd in [
        ("foreground.txt",("shell","dumpsys","activity","activities")),
        ("runtime-failure.log",("logcat","-d","-s","AndroidRuntime")),
        ("failure.xml",("shell","cat","/sdcard/company-qa.xml")),
    ]:
        try: (OUT/name).write_text(adb(*cmd,check=False,timeout=12))
        except Exception as exc: print("Diagnostic",name,exc,flush=True)
    try: screen("failure")
    except Exception as exc: print("Screenshot unavailable",exc,flush=True)

try:
    cases=("lifecycle","outcomes","persistence") if args.case=="all" else (args.case,)
    for case in cases:
        print("DEVICE CASE:",case,flush=True)
        menu_checks()
        globals()[case]()
        logs=adb("logcat","-d","-s","AndroidRuntime",timeout=12)
        (OUT/"android-runtime.log").write_text(logs)
        assert not ("FATAL EXCEPTION" in logs and PACKAGE in logs),logs
        print("DEVICE CASE PASS:",case,flush=True)
except Exception:
    collect_failure()
    raise
