"""Rotating the device keeps the selected tab and lays the content out again."""

from collections.abc import Iterator

import pytest

from support.device import Device


@pytest.fixture
def rotatable(app: Device) -> Iterator[Device]:
    saved = app.rotation()
    yield app
    app.shell(f"settings put system user_rotation {saved[1] if saved[1] != 'null' else 0}")
    app.shell(f"settings put system accelerometer_rotation {saved[0] if saved[0] != 'null' else 0}")


def test_selected_tab_survives_rotation(rotatable: Device) -> None:
    d = rotatable
    d.open_tab("settings")
    d.set_rotation(1)
    d.wait_for(res="tab-settings")
    h = d.hierarchy(expect={"res": "tab-settings"})
    root = h.roots[0].bounds
    assert root.width > root.height, "the window should be landscape"
    assert h.one(res="app-header-title").text == "Settings"

    d.set_rotation(0)
    d.wait_for(res="tab-settings")
    h = d.hierarchy(expect={"res": "tab-settings"})
    assert h.roots[0].bounds.height > h.roots[0].bounds.width


def test_launches_render_in_landscape(rotatable: Device) -> None:
    rotatable.set_rotation(1)
    rotatable.settle()
    h = rotatable.hierarchy(expect={"res": "launch-hero"})
    assert h.has(res="launch-hero")
    assert all(h.has(res=f"nav-{t}") for t in rotatable.TABS)
