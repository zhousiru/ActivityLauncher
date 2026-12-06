"""Exercise both panes of the installed release with Android remote key events."""
import hashlib
import re
import subprocess
import tempfile
import urllib.request
from pathlib import Path
import time
import xml.etree.ElementTree as ET

APP = "io.github.zhousiru.activitylauncher.tv"


def adb(*args):
    return subprocess.check_output(["adb", *args], text=True)


def key(button):
    adb("shell", "input", "keyevent", button)


def screen():
    adb("shell", "uiautomator", "dump", "/sdcard/tv-screen.xml")
    return ET.fromstring(adb("shell", "cat", "/sdcard/tv-screen.xml"))


def wait_for(check):
    for _ in range(18):
        tree = screen()
        if check(tree):
            return
        time.sleep(0.5)
    print(adb("logcat", "-d", "-b", "crash")[-6000:], flush=True)
    raise AssertionError([(n.get("resource-id"), n.get("text"), n.get("focused"))
                          for n in tree.iter("node") if n.get("focusable") == "true"])


def element(tree, name):
    return tree.find(f".//node[@resource-id='{APP}:id/{name}']")


def focused(name):
    return lambda tree: element(tree, name) is not None and element(tree, name).get("focused") == "true"


# Install alongside the same upstream release already on the user's television.
with tempfile.TemporaryDirectory() as temp:
    original = Path(temp) / "upstream.apk"
    urllib.request.urlretrieve(
        "https://github.com/ActivityLauncher/ActivityLauncher/releases/download/2.5.1/app-oss-noads-release.apk",
        original,
    )
    assert hashlib.sha256(original.read_bytes()).hexdigest() == "0964fec2e97de3b36fd7d0fe08918e6b8c5d90e571ee6aa141e6a12da1b2e819"
    adb("install", "-r", str(original))
adb("install", "-r", "ActivityLauncher-TV.apk")
adb("shell", "wm", "size", "1280x720")
adb("shell", "wm", "density", "160")
adb("shell", "am", "start", "-W", "-n", APP + "/de.szalkowski.activitylauncher.tv.TvBrowserActivity")
wait_for(lambda t: t.find(".//node[@resource-id='android:id/button1']") is not None)
# Dismiss the upstream disclaimer by its actual positive button. Its position and
# initial focus vary by screen size; the D-pad assertions below target our UI.
button = screen().find(".//node[@resource-id='android:id/button1']")
left, top, right, bottom = map(int, re.findall(r"\d+", button.get("bounds")))
adb("shell", "input", "tap", str((left + right) // 2), str((top + bottom) // 2))
wait_for(lambda t: element(t, "activities") is not None)
# The first D-pad event after a tap exits touch mode. Android may give
# focus to the search box before moving it down into the package list.
key("KEYCODE_DPAD_DOWN")
if focused("search")(screen()):
    key("KEYCODE_DPAD_DOWN")
wait_for(focused("packages"))
key("KEYCODE_DPAD_RIGHT")
wait_for(focused("activities"))
key("KEYCODE_DPAD_LEFT")
wait_for(focused("packages"))
key("KEYCODE_DPAD_CENTER")
wait_for(focused("activities"))
key("KEYCODE_BACK")
wait_for(focused("packages"))
# Jump to the top row, then navigate into the shared search field.
key("KEYCODE_MOVE_HOME")
key("KEYCODE_DPAD_UP")
wait_for(focused("search"))
adb("shell", "input", "text", "TvBrowserActivity")
wait_for(lambda t: any("TvBrowserActivity" in node.get("text", "") for node in t.iter() if node.get("resource-id", "").endswith("/subtitle")))

# Open the developer-options handler returned by this system image.
shortcut = element(screen(), "developerOptions")
left, top, right, bottom = map(int, re.findall(r"\d+", shortcut.get("bounds")))
adb("shell", "input", "tap", str((left + right) // 2), str((top + bottom) // 2))
wait_for(lambda t: any(n.get("text", "").startswith("com.android.settings/") for n in t.iter()))
entry = next(n for n in screen().iter() if n.get("text", "").startswith("com.android.settings/"))
left, top, right, bottom = map(int, re.findall(r"\d+", entry.get("bounds")))
adb("logcat", "-c")
adb("shell", "input", "tap", str((left + right) // 2), str((top + bottom) // 2))
# On a clean image Settings can immediately finish its own developer screen.
# Verify Android dispatched the selected action to the actual Settings component.
expected = entry.get("text")
for _ in range(12):
    launches = adb("logcat", "-d", "-s", "ActivityTaskManager:I")
    if any("START u" in line and "APPLICATION_DEVELOPMENT_SETTINGS" in line
           and f"cmp={expected}" in line for line in launches.splitlines()):
        break
    time.sleep(0.5)
else:
    raise AssertionError(launches[-4000:])
