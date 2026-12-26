"""The History tab: totals from the recorded GCAT launch log, era presets, the date slider."""

import re

import pytest

from support.device import Device, Hierarchy

pytestmark = pytest.mark.slow


def _total(h: Hierarchy) -> int:
    """The big number in the readout. Its label is "ALL ORBITAL LAUNCHES TO DATE" at
    today and "ORBITAL LAUNCHES UP TO" at an earlier date."""
    for label in ("ALL ORBITAL LAUNCHES TO DATE", "ORBITAL LAUNCHES UP TO"):
        if h.has(text=label):
            return int(h.following_text(label).replace(",", ""))
    raise AssertionError(f"no launch total in {h.texts()}")


def test_totals_are_counted_up_to_the_frozen_today(app: Device) -> None:
    h = app.open_tab("history")
    assert _total(h) > 7000
    assert h.has(text="7 Dec 2026 (today)"), "fixture mode freezes the clock at the recording date"
    reached = next(t for t in h.texts() if "reached orbit" in t)
    assert int(reached.split()[0].replace(",", "")) <= _total(h)


def test_era_presets_are_exclusive_and_rescale_the_chart(app: Device) -> None:
    h = app.open_tab("history")
    assert h.one(res="era-all-time").checked
    before = h.one(res="history-timeline-chart").desc
    app.click(res="era-space-race")
    app.wait_for(res="era-space-race", checked=True)
    h = app.hierarchy()
    assert not h.one(res="era-all-time").checked
    after = h.one(res="history-timeline-chart").desc
    assert after != before, "the chart description should follow the zoomed range"
    years = [int(y) for y in re.findall(r"\b(19\d\d|20\d\d)\b", after)]
    assert years and max(years) < 2000, f"Space Race range should end before 2000: {after!r}"


def test_dragging_the_date_slider_moves_the_readout_back_in_time(app: Device) -> None:
    h = app.open_tab("history")
    total_today = _total(h)
    slider = h.one(res="history-date-slider").bounds
    app.swipe((slider.right - 30, slider.center[1]), (slider.left + slider.width // 3, slider.center[1]), steps=40)
    app.settle()
    h = app.hierarchy(fresh=True)  # the readout updates in place; see Device.refresh_tree
    assert _total(h) < total_today
    assert h.has(text="ORBITAL LAUNCHES UP TO")
    assert not h.has(text="7 Dec 2026 (today)")


def test_by_country_toggle_is_exclusive_with_total(app: Device) -> None:
    app.open_tab("history")
    app.click(res="toggle-by-country")
    app.wait_for(res="toggle-by-country", checked=True)
    h = app.hierarchy()
    assert not h.one(res="toggle-total").checked
