"""Failure scenarios served by the fixture interceptor, and the three-level error panel."""

import pytest

from support.device import Device

SUMMARIES = {
    "offline": "No internet connection.",
    "rate-limited": "Launch Library 2 is rate limiting this app.",
}


@pytest.mark.parametrize("scenario", ["offline", "rate-limited", "server-error", "bad-data"])
def test_failure_shows_an_error_panel_instead_of_launches(device: Device, scenario: str) -> None:
    device.start_app(fixtures=True, scenario=scenario)
    device.wait_for(text="What happened?")
    h = device.hierarchy(expect={"text": "What happened?"})
    assert not h.has(res="tab-launches")
    assert not h.has(res="launch-card")
    if scenario in SUMMARIES:
        assert h.has(text=SUMMARIES[scenario])


def test_error_panel_discloses_detail_action_and_technical_info_in_turn(device: Device) -> None:
    device.start_app(fixtures=True, scenario="rate-limited")
    device.click(text="What happened?")
    device.wait_for(text="Hide")
    h = device.hierarchy(expect={"text": "Technical details"})
    assert h.has(text="Wait about 2 minutes, then try again.")
    assert any(t.startswith("Launch Library 2 allows only about 15") for t in h.texts())
    shown = set(h.texts())

    device.click(text="Technical details")
    device.wait_for(text="Hide technical details")
    h = device.hierarchy(expect={"text": "Copy"})
    technical = next(t for t in h.texts() if t.startswith("source:"))
    assert "HTTP 429" in technical and "kind:      RateLimited" in technical
    assert not shown & {technical}

    device.click(text="Hide")
    device.settle()
    h = device.hierarchy(fresh=True)  # collapsing removes nodes; see Device.refresh_tree
    assert h.has(text="What happened?")
    assert not h.has(text="Hide technical details")
    assert not h.has(text="Technical details")


def test_retry_keeps_the_panel_up_while_still_failing(device: Device) -> None:
    device.start_app(fixtures=True, scenario="offline")
    device.click(text="Try again")
    device.settle()
    device.wait_for(text="What happened?")
    assert device.exists(text=SUMMARIES["offline"])
