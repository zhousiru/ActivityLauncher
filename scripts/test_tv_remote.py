"""Exercise both panes of the installed release with Android remote key events."""
import subprocess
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
