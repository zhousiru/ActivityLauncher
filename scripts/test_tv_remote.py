"""Exercise both panes of the installed release with Android remote key events."""
import hashlib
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
    raise AssertionError(ET.tostring(tree, encoding="unicode"))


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
adb("shell", "settings", "put", "system", "accelerometer_rotation", "0")
adb("shell", "settings", "put", "system", "user_rotation", "1")
adb("shell", "am", "start", "-W", "-n", APP + "/de.szalkowski.activitylauncher.tv.TvBrowserActivity")
wait_for(lambda t: t.find(".//node[@resource-id='android:id/button1']") is not None)
# Choose the positive disclaimer button and switch to D-pad mode.
key("KEYCODE_DPAD_RIGHT")
key("KEYCODE_DPAD_CENTER")
wait_for(lambda t: element(t, "activities") is not None)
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
