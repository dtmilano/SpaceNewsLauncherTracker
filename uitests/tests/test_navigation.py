"""Every tab is reachable from the bottom bar and shows its own content and title."""

import pytest

from support.device import Device

TITLES = {
    "launches": "Upcoming Launches",
    "news": "Space News",
    "history": "Launch History",
    "settings": "Settings",
}


@pytest.mark.parametrize("tab", ["news", "history", "settings"])
def test_tab_shows_its_content_and_title(app: Device, tab: str) -> None:
    h = app.open_tab(tab)
    assert h.one(res="app-header-title").text == TITLES[tab]
    assert not h.one(res=f"nav-{tab}").clickable, "the selected item should not be clickable"
    others = [t for t in TITLES if t != tab]
    assert not any(h.has(res=f"tab-{t}") for t in others), "only one tab's content is shown"


def test_round_trip_through_every_tab(app: Device) -> None:
    for tab in ["news", "history", "settings", "launches"]:
        h = app.open_tab(tab)
        assert h.one(res="app-header-title").text == TITLES[tab]
