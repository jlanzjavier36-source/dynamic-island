"""Downloads Google's rounded Material Symbols (Apache 2.0) as Android vector drawables."""
import re, urllib.request

NAMES = """flashlight_on timer photo_camera screenshot lock lock_open notifications settings
power_settings_new play_arrow pause skip_previous skip_next bolt battery_alert volume_off
vibration notifications_active do_not_disturb_on headphones""".split()
BASE = "https://raw.githubusercontent.com/google/material-design-icons/master/symbols/web/"

for n in NAMES:
    svg = urllib.request.urlopen(f"{BASE}{n}/materialsymbolsrounded/{n}_fill1_24px.svg").read().decode()
    paths = "".join(f'<path android:fillColor="#FFFFFFFF" android:pathData="{d}"/>'
                    for d in re.findall(r' d="([^"]+)"', svg))
    assert paths, n
    with open(f"app/src/main/res/drawable/ms_{n}.xml", "w") as f:
        f.write('<vector xmlns:android="http://schemas.android.com/apk/res/android" '
                'android:width="24dp" android:height="24dp" android:viewportWidth="960" '
                f'android:viewportHeight="960"><group android:translateY="960">{paths}</group></vector>')
