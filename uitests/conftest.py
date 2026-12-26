"""Fixtures for the on-device UI tests.

- `device`: one AndroidViewClient + CulebraTester2 connection for the whole run. The
  session stops early, with the command that fixes it, if the server is not running or
  the app is not installed as a debug build.
- `app`: a fresh activity for every test, in fixture mode with its data cleared, so no
  test depends on what an earlier one left behind. Tests that need another start
  (a failure scenario, a restart that keeps data) call `device.start_app` themselves.
- `snapshot`: compares the current screen with its reference screenshot
  `reference-screenshots/<device profile>/<name>.png`.
"""

from __future__ import annotations

import os
import time
from collections.abc import Callable, Iterator, Sequence
from pathlib import Path

import pytest
from PIL import Image

from support.device import ACTIVITY, PACKAGE, Bounds, Device, DeviceError
from support.screenshots import compare, save_report

ROOT = Path(__file__).parent
REFERENCES = ROOT / "reference-screenshots"
REPORTS = ROOT / "reports"


def pytest_addoption(parser: pytest.Parser) -> None:
    g = parser.getgroup("uitests")
    g.addoption("--serial", default=os.environ.get("ANDROID_SERIAL"),
                help="device serial when several are attached (default: $ANDROID_SERIAL)")
    g.addoption("--record", action="store_true", default=os.environ.get("UITESTS_RECORD") == "1",
                help="write the screenshots taken as the new references instead of comparing")


@pytest.fixture(scope="session")
def device(request: pytest.FixtureRequest) -> Device:
    try:
        d = Device(request.config.getoption("serial"))
    except DeviceError as e:
        pytest.exit(str(e), returncode=3)
    if not d.app_installed():
        pytest.exit(f"{PACKAGE} is not installed on {d.serial}. Install it with `mise run install`.", returncode=3)
    if not d.app_debuggable():
        pytest.exit(f"{PACKAGE} on {d.serial} is not a debug build; fixture mode exists only in debug. "
                    "Reinstall with `mise run install`.", returncode=3)
    return d


@pytest.fixture
def app(device: Device) -> Iterator[Device]:
    device.start_app(fixtures=True, clear_data=True)
    device.wait_for(res="tab-launches")
    yield device
    device.helper.object_store.clear()


@pytest.fixture(scope="session")
def profile(device: Device) -> str:
    return device.profile()


@pytest.fixture
def snapshot(request: pytest.FixtureRequest, device: Device, profile: str
             ) -> Callable[..., None]:
    record = request.config.getoption("record")
    ref_dir = REFERENCES / profile
    report_dir = REPORTS / profile

    def check(name: str, extra_masks: Sequence[Bounds] = (), attempts: int = 3,
              pixel_threshold: int = 24, max_diff_ratio: float = 0.0005) -> None:
        masks = [*device.system_bar_frames(), *extra_masks]
        ref_path = ref_dir / f"{name}.png"
        device.settle()
        if record:
            ref_dir.mkdir(parents=True, exist_ok=True)
            device.screenshot().save(ref_path)
            return
        if not ref_path.exists():
            pytest.fail(f"no reference screenshot {ref_path.relative_to(ROOT)} for profile {profile}; "
                        "record one with `mise run record`", pytrace=False)
        reference = Image.open(ref_path).convert("RGB")
        result = actual = None
        for i in range(attempts):
            # A transient overlay (heads-up notification, toast) usually clears in a few
            # seconds; capture again before calling it a difference.
            if i:
                time.sleep(2)
            actual = device.screenshot()
            result = compare(reference, actual, masks, pixel_threshold, max_diff_ratio)
            if result.matches:
                return
        assert result is not None and actual is not None
        path = save_report(report_dir, name, reference, actual, result, masks)
        pytest.fail(f"screenshot {name!r} differs from the reference: {result.summary()}\n"
                    f"  diff:   {path.relative_to(ROOT)}\n"
                    f"  actual: {(report_dir / f'{name}.actual.png').relative_to(ROOT)}", pytrace=False)

    return check


def pytest_report_header(config: pytest.Config) -> list[str]:
    return [f"app: {ACTIVITY} (fixture mode)",
            f"screenshots: {'RECORDING reference screenshots' if config.getoption('record') else 'comparing with reference screenshots'}"]
