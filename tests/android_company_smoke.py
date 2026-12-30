#!/usr/bin/env python3
"""Smoke test the actual debug app with a disposable Android emulator."""
import pathlib, re, subprocess, time, xml.etree.ElementTree as ET
PACKAGE="com.orbitalcatch.boosterlander"
ACTIVITY=PACKAGE+"/.MainActivity"
OUT=pathlib.Path("build/company-device-qa")
OUT.mkdir(parents=True,exist_ok=True)
PREF="shared_prefs/orbital_catch_prefs.xml"

def adb(*args,check=True):
    return subprocess.run(["adb",*args],check=check,text=True,capture_output=True).stdout

def init():
    adb("shell","settings","put","system","accelerometer_rotation","0")
    adb("shell","settings","put","system","user_rotation","1")
    adb("shell","wm","size","720x1280")
    adb("shell","wm","density","240")
    adb("shell","pm","clear",PACKAGE)
    # Seed the previous release's pilot records into the disposable debug app.
    # No company save exists yet; verify migration leaves these values untouched.
    old='<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><int name="career_xp" value="75" /><int name="best_score_2" value="800" /><int name="paint" value="1" /><boolean name="daily_20000" value="true" /></map>'
    subprocess.run(["adb","shell","run-as "+PACKAGE+" sh -c 'mkdir -p shared_prefs; cat > "+PREF+"'"],input=old,text=True,check=True,capture_output=True)
    adb("logcat","-c")
    adb("shell","am","start","-W","-n",ACTIVITY)

def snapshot():
    adb("shell","uiautomator","dump","/sdcard/company-qa.xml")
    return ET.fromstring(adb("shell","cat","/sdcard/company-qa.xml"))

def assert_right_column():
    r=snapshot()
    company=next(n for n in r.iter("node") if n.get("text","").strip().upper()=="COMPANY CAREER")
    cb=list(map(int,re.findall(r"\d+",company.attrib["bounds"])))
    group=[]
    for n in r.iter("node"):
        if not n.get("text","").strip(): continue
        b=list(map(int,re.findall(r"\d+",n.get("bounds",""))))
        if len(b)==4 and abs(b[0]-cb[0])<3 and abs(b[2]-cb[2])<3: group.append(b)
    group.sort(key=lambda b:b[1])
    assert len(group)==5,group
    assert all(a[3]<=b[1] for a,b in zip(group,group[1:])),group

def assert_old_pilot_records():
    root=ET.fromstring(adb("shell","run-as",PACKAGE,"cat",PREF))
    for key,expected in (("career_xp","75"),("best_score_2","800"),("paint","1"),("daily_20000","true")):
        entry=root.find(f"./*[@name='{key}']")
        assert entry is not None and entry.get("value")==expected,(key,entry)

def screen(name):
    (OUT/(name+".png")).write_bytes(subprocess.check_output(["adb","exec-out","screencap","-p"]))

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
    raw=adb("shell","run-as",PACKAGE,"cat",PREF,check=False)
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

init()
node("COMPANY CAREER")
assert_right_column()
assert_old_pilot_records()
screen("main-menu-16x9")
print("PASS company menu, 16x9 layout and legacy pilot seed",flush=True)
# Verify UI entry point is a launchable separate company, then normal
# background/minimize retains its outstanding contract without changing finances.
company()
first=launch()
assert first[0]==370 and first[1]==1200 and first[6]==1,first
adb("shell","input","keyevent","KEYCODE_HOME")
time.sleep(3)
adb("shell","am","start","-W","-n",ACTIVITY)
time.sleep(20)
assert state()[0]==first,state()
screen("background-resume-paused")
print("PASS HOME/resume retained active contract for 20s",flush=True)
# Resume actual paused game via its documented Enter key action. Untouched
# game flight must now fail, proving it did not remain frozen.
adb("shell","input","keyevent","KEYCODE_ENTER")
crash=await_state(lambda x:x[6]==0 and x[7] in (1,2),120)
assert crash[7]==2 and crash[0]==370 and crash[1]==960 and crash[11]==38,crash
screen("resumed-contract-crash")
menu()
assert state()[0]==crash
print("PASS explicit resume and real in-game uninsured crash",flush=True)
# Verify insured flight loss applies directly from a real game crash.
company()
tap("Insured flight")
insured=await_state(lambda x:x[6]>0,15)
assert insured[0]==crash[0]-45 and insured[10]==1,insured
insuredCrash=await_state(lambda x:x[6]==0 and x[7] in (1,2),120)
assert insuredCrash[7]==2 and insuredCrash[1]==insured[1]*88//100 and insuredCrash[4]==2,insuredCrash
screen("company-insured-crash-report")
menu()
assert state()[0]==insuredCrash
print("PASS insured actual in-game crash",flush=True)
# Explicit Back abandons exactly once.
company()
started=launch()
menu()
after=await_state(lambda x:x[6]==0 and x[7]==4,15)
assert after[0]==started[0] and after[1]==max(100,started[1]*9//10),after
time.sleep(2)
assert state()[0]==after
print("PASS explicit Back and duplicate abandonment",flush=True)
# Closing the process mid-flight is a real interrupted contract; on restart the
# persisted pending token is consumed once without a fictitious success.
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
# A smaller landscape layout must retain the company button and dashboard.
adb("shell","wm","size","540x960")
time.sleep(2)
node("COMPANY CAREER")
assert_right_column()
screen("main-menu-compact")
company()
screen("company-dashboard-compact")
adb("shell","input","keyevent","KEYCODE_BACK")
node("COMPANY CAREER")
assert_old_pilot_records()
# Real app process must not have fatal activity exceptions.
logs=adb("logcat","-d","-s","AndroidRuntime")
(OUT/"android-runtime.log").write_text(logs)
assert not ("FATAL EXCEPTION" in logs and PACKAGE in logs),logs
print("DEVICE QA: company entry, dashboard, launch, HOME pause, explicit resume, uninsured and insured in-game crashes, Back abandonment, process death recovery, duplicate recovery, compact screen; 12 user-path and migration/layout cases passed")
