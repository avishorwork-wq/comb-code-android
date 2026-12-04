#!/usr/bin/env python3
"""ui.py <attr> <regex>: dump the UI, tap the centre of the first node whose attr matches. Prints what it tapped."""
import re, subprocess, sys, xml.etree.ElementTree as ET
attr, pat = sys.argv[1], sys.argv[2]
subprocess.run(["adb", "shell", "uiautomator", "dump", "/sdcard/u.xml"], capture_output=True)
xml = subprocess.run(["adb", "exec-out", "cat", "/sdcard/u.xml"], capture_output=True, text=True).stdout
for n in ET.fromstring(xml[xml.index("<"):]).iter("node"):
    if re.search(pat, n.get(attr, "") or "", re.I):
        m = re.findall(r"\d+", n.get("bounds"))
        x = (int(m[0]) + int(m[2])) // 2; y = (int(m[1]) + int(m[3])) // 2
        subprocess.run(["adb", "shell", "input", "tap", str(x), str(y)])
        print("tapped", attr, n.get(attr), x, y); sys.exit(0)
print("no node", attr, pat); sys.exit(1)
