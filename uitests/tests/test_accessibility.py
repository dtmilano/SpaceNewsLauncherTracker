"""What an out-of-process driver or a screen reader can find on each tab."""

import pytest

from support.device import Device, Node

MIN_TOUCH_DP = 48


def _interactive(tab_root: Node, screen: list[Node]) -> list[Node]:
    return [n for n in screen if n.clickable or n.checkable or n.cls.endswith("SeekBar")]


@pytest.mark.parametrize("tab", ["launches", "news", "history", "settings"])
def test_every_interactive_node_can_be_identified(app: Device, tab: str) -> None:
    h = app.open_tab(tab) if tab != "launches" else app.hierarchy(expect={"res": "tab-launches"})
    nodes = list(h.nodes())
    unlabelled = [n for n in _interactive(h.one(res=f"tab-{tab}"), nodes) if not (n.label or n.res)]
    assert not unlabelled, "no text, description or id: " + ", ".join(f"{n.cls} {n.bounds}" for n in unlabelled)


@pytest.mark.parametrize("tab", ["launches", "news", "history", "settings"])
def test_touch_targets_are_at_least_48dp_tall(app: Device, tab: str) -> None:
    h = app.open_tab(tab) if tab != "launches" else app.hierarchy(expect={"res": "tab-launches"})
    density = int(app.shell("wm density").split()[-1]) / 160
    tab_box = h.one(res=f"tab-{tab}").bounds
    small = [
        n for n in _interactive(h.one(res=f"tab-{tab}"), list(h.nodes()))
        # Material 3 sliders measure 44dp tall by design (their track is the target, and
        # it spans the width); everything else should reach 48dp.
        if not n.cls.endswith("SeekBar")
        # skip nodes clipped by the scrolling content's edges
        and tab_box.top < n.bounds.top and n.bounds.bottom < tab_box.bottom
        and n.bounds.height < MIN_TOUCH_DP * density - 1
    ]
    assert not small, "under 48dp: " + ", ".join(f"{n.res or n.label!r} {n.bounds.height}px" for n in small)


def test_every_test_tag_is_unique_except_repeated_cards(app: Device) -> None:
    for tab in ["launches", "news", "history", "settings"]:
        h = app.open_tab(tab) if tab != "launches" else app.hierarchy(expect={"res": "tab-launches"})
        ids = [n.res for n in h.nodes() if n.res and n.res != "android:id/content"]
        dupes = {i for i in ids if ids.count(i) > 1} - {"launch-card"}
        assert not dupes, f"{tab}: duplicated ids {dupes}"
