#!/usr/bin/env python3
"""Checks the actual app after an explicitly synthetic terminal-success fixture."""
import pathlib, re, subprocess, time, xml.etree.ElementTree as ET
PACKAGE="com.orbitalcatch.boosterlander"
ACTIVITY=PACKAGE+"/.MainActivity"
RUNNER=PACKAGE+".test/"+PACKAGE+".CompanySuccessFixture"
OUT=pathlib.Path("build/company-success-fixture")
OUT.mkdir(parents=True,exist_ok=True)

def adb(*args,timeout=20,check=True):
    p=subprocess.run(["adb","-s","emulator-5554",*args],capture_output=True,text=True,timeout=timeout,check=check)
    return p.stdout+p.stderr

def snapshot():
    adb("shell","uiautomator","dump","/sdcard/company-success.xml")
    return ET.fromstring(adb("shell","cat","/sdcard/company-success.xml"))

def tap_node(n):
    x1,y1,x2,y2=map(int,re.findall(r"\d+",n.attrib["bounds"]))
    adb("shell","input","tap",str((x1+x2)//2),str((y1+y2)//2))

def find(label,timeout=40):
    end=time.monotonic()+timeout
    while time.monotonic()<end:
        try:
            root=snapshot()
            node=next((n for n in root.iter("node") if n.get("text","").strip().upper()==label.upper()),None)
            if node is not None: return node
            full=next((n for n in root.iter("node") if n.get("package")=="android" and n.get("text")=="Viewing full screen"),None)
            got=next((n for n in root.iter("node") if n.get("package")=="android" and n.get("text")=="Got it"),None)
            if full is not None and got is not None: tap_node(got)
        except (subprocess.CalledProcessError, ET.ParseError): pass
        time.sleep(1)
    raise AssertionError("Missing UI label: "+label)

def screenshot(name):
    (OUT/name).write_bytes(subprocess.check_output(["adb","-s","emulator-5554","exec-out","screencap","-p"],timeout=12))

def saved():
    raw=adb("shell","run-as",PACKAGE,"cat","shared_prefs/orbital_catch_prefs.xml")
    node=ET.fromstring(raw).find("./string[@name='company_career_v1']")
    assert node is not None and node.text
    return node.text

try:
    adb("shell","settings","put","system","accelerometer_rotation","0")
    adb("shell","settings","put","system","user_rotation","1")
    adb("shell","wm","size","480x854")
    adb("shell","wm","density","160")
    adb("shell","pm","clear",PACKAGE)
    adb("logcat","-c")
    output=adb("shell","am","instrument","-w","-r",RUNNER,timeout=90)
    (OUT/"instrumentation.txt").write_text(output)
    print(output,flush=True)
    assert "fixture=PASS synthetic terminal success" in output and "INSTRUMENTATION_CODE: -1" in output,output
    report=subprocess.check_output(["adb","-s","emulator-5554","exec-out","run-as",PACKAGE,"cat","files/company-simulated-success.png"],timeout=15)
    assert report.startswith(b"\x89PNG") and len(report)>1000
    (OUT/"SIMULATED-RESULT-NOT-MANUAL-WIN.png").write_bytes(report)
    before=saved()
    expected=list(map(int,before.split(";")[0].split(",")))
    assert expected[0]==515 and expected[1]==1465 and expected[2]==1 and expected[3]==1 and expected[6]==0 and expected[11]==58,expected
    adb("shell","am","force-stop",PACKAGE)
    adb("shell","am","start","-W","-n",ACTIVITY)
    tap_node(find("COMPANY CAREER"))
    find("Fly contract")
    root=snapshot()
    texts="\n".join(n.get("text","") for n in root.iter("node"))
    (OUT/"cold-dashboard.txt").write_text(texts)
    for required in ("Cash balance: 515 k cr","Market cap: 1,465 k cr","Reputation: 58/100","CHAPTER 2/8","Commercial debut","Contract fulfilled"):
        assert required in texts,required+" missing from "+texts
    assert saved()==before
    screenshot("SIMULATED-success-cold-dashboard.png")
    adb("shell","input","keyevent","KEYCODE_BACK")
    adb("shell","am","force-stop",PACKAGE)
    adb("shell","am","start","-W","-n",ACTIVITY)
    find("COMPANY CAREER")
    assert saved()==before
    logs=adb("logcat","-d","-s","AndroidRuntime","CompanyFixture")
    (OUT/"runtime.log").write_text(logs)
    assert not ("FATAL EXCEPTION" in logs and PACKAGE in logs)
    print("PASS SIMULATED SUCCESS ONLY: real result handler and HUD report; duplicate callback; company dashboard Chapter 2; exact cash/cap/reputation after two cold relaunches. Manual win NOT tested.",flush=True)
except Exception:
    try:
        (OUT/"runtime-fail.log").write_text(adb("logcat","-d","-s","AndroidRuntime","CompanyFixture",timeout=12,check=False))
        screenshot("failure.png")
    except Exception: pass
    raise
