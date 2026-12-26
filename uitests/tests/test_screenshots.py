"""Whole-screen comparisons with reference screenshots recorded on the same device profile.

The app runs in fixture mode (recorded data, frozen clock, decorative motion off), so
the only things expected to differ from run to run are system-owned: the status and
navigation bars are masked, and transient overlays get a few re-captures to clear.
References live in reference-screenshots/<model>-<size>-<dpi>dpi-api<sdk>/; re-record them with
`mise run record` after an intended UI change. Differences are written to reports/.
"""

from collections.abc import Callable

import pytest

from support.device import Device

pytestmark = pytest.mark.screenshot


@pytest.mark.parametrize("tab", ["launches", "news", "history", "settings"])
def test_tab(app: Device, snapshot: Callable[..., None], tab: str) -> None:
    if tab != "launches":
        app.open_tab(tab)
    snapshot(f"tab-{tab}")


def test_launch_explain_error(app: Device, snapshot: Callable[..., None]) -> None:
    if not app.exists(text="Needs AWS credentials in Settings."):
        pytest.skip("this build has Bedrock credentials")
    app.click(res="launch-explain-button")
    app.wait_for(text="Try again")
    snapshot("launches-explain-error")


def test_history_by_country(app: Device, snapshot: Callable[..., None]) -> None:
    app.open_tab("history")
    app.click(res="toggle-by-country")
    app.wait_for(res="toggle-by-country", checked=True)
    snapshot("history-by-country")


@pytest.mark.parametrize("scenario", ["offline", "rate-limited"])
def test_error_panel(device: Device, snapshot: Callable[..., None], scenario: str) -> None:
    device.start_app(fixtures=True, scenario=scenario)
    device.click(text="What happened?")
    device.wait_for(text="Technical details")
    snapshot(f"error-{scenario}-details")
