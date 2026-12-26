"""The APK is on the device as a debug build and starts into a clean Launches screen."""

from support.device import ACTIVITY, PACKAGE, Device


def test_apk_is_installed_as_a_debug_build(device: Device) -> None:
    assert device.app_installed()
    assert device.app_debuggable(), "fixture mode only exists in debug builds"


def test_fresh_start_opens_the_launches_tab_in_front(app: Device) -> None:
    assert app.foreground_activity() in (ACTIVITY, f"{PACKAGE}/{PACKAGE}.MainActivity")
    h = app.hierarchy(expect={"res": "tab-launches"})
    assert h.one(res="app-header-title").text == "Upcoming Launches"
    # The selected navigation item is not clickable; the other three are.
    assert not h.one(res="nav-launches").clickable
    assert all(h.one(res=f"nav-{t}").clickable for t in ("news", "history", "settings"))


def test_back_from_the_first_screen_leaves_the_app(app: Device) -> None:
    app.back()
    app.wait_gone(res="tab-launches")
    assert not app.foreground_activity().startswith(PACKAGE)
