"""Settings: defaults on a fresh install, controls that change other tabs, persistence."""

from support.device import Device


def test_fresh_install_has_the_default_settings(app: Device) -> None:
    h = app.open_tab("settings")
    assert h.following_text("Upcoming launches") == "6"
    assert h.following_text("News articles") == "10"
    switch = h.one(res="settings-live-countdown")
    assert switch.checkable and switch.checked
    assert any(t.startswith("⚠️  Missing:") for t in h.texts()), "Bedrock status should say what is missing"


def _drag_launch_count_to_minimum(app: Device) -> None:
    slider = app.open_tab("settings").one(res="settings-launch-count").bounds
    y = slider.center[1]
    app.swipe(slider.center, (slider.left - 40, y), steps=30)
    app.settle()


def test_launch_count_slider_limits_the_launches_list(app: Device) -> None:
    _drag_launch_count_to_minimum(app)
    # fresh: the value label is one of the in-place updates UiAutomator does not see
    assert app.hierarchy(fresh=True).following_text("Upcoming launches") == "1"
    h = app.open_tab("launches")
    assert len(h.all(res="launch-card")) == 1
    assert h.has(res="launch-hero")


def test_live_countdown_switch_persists_across_restarts(app: Device) -> None:
    app.open_tab("settings")
    app.click(res="settings-live-countdown")
    app.wait_for(res="settings-live-countdown", checked=False)

    # Restart the process but keep its data: the choice survives.
    app.start_app(fixtures=True, clear_data=False)
    h = app.open_tab("settings")
    assert not h.one(res="settings-live-countdown").checked

    # A fresh start (data cleared) goes back to the default.
    app.start_app(fixtures=True, clear_data=True)
    h = app.open_tab("settings")
    assert h.one(res="settings-live-countdown").checked
