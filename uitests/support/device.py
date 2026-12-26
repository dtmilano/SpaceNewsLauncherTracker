"""Drive the app from outside its process with AndroidViewClient and CulebraTester2.

AndroidViewClient connects to the device; CulebraTester2 (used as AndroidViewClient's
`uiAutomatorHelper` backend) runs a persistent UiAutomator session on the device and
answers over HTTP on the forwarded port 9987. Waiting happens on the device
(`Until.findObject` + `UiDevice.wait`), so tests do not sleep and poll.

The app exposes its Compose test tags as `resource-id` (see `ui/TestTags.kt`), so most
selectors here are `res=`. Text selectors are used only where the app has no tag (the
error panel), and match the exact visible string.
"""

from __future__ import annotations

import contextlib
import io
import re
import subprocess
import time
import urllib.request
import xml.etree.ElementTree as ET
from collections.abc import Iterator
from dataclasses import dataclass, field
from typing import Any

from PIL import Image

PACKAGE = "com.example.spacenewslaunchertracker"
ACTIVITY = f"{PACKAGE}/.MainActivity"
CT2_PORT = 9987
DEFAULT_TIMEOUT_MS = 10_000


class DeviceError(RuntimeError):
    """The device, the server or the app is not in a state the suite can use."""


@dataclass(frozen=True)
class Bounds:
    left: int
    top: int
    right: int
    bottom: int

    @property
    def center(self) -> tuple[int, int]:
        return (self.left + self.right) // 2, (self.top + self.bottom) // 2

    @property
    def width(self) -> int:
        return self.right - self.left

    @property
    def height(self) -> int:
        return self.bottom - self.top

    @classmethod
    def parse(cls, value: str) -> Bounds:
        m = re.fullmatch(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]", value)
        if not m:
            raise ValueError(f"unexpected bounds {value!r}")
        return cls(*map(int, m.groups()))


@dataclass
class Node:
    """One node of a uiautomator XML dump."""

    res: str
    text: str
    desc: str
    cls: str
    pkg: str
    clickable: bool
    checkable: bool
    checked: bool
    scrollable: bool
    enabled: bool
    bounds: Bounds
    children: list[Node] = field(default_factory=list)

    def walk(self) -> Iterator[Node]:
        yield self
        for c in self.children:
            yield from c.walk()

    @property
    def label(self) -> str:
        """What a driver or screen reader could identify the node by: its own text, its
        description, or else the first text/description among its descendants."""
        for n in self.walk():
            if n.text or n.desc:
                return n.text or n.desc
        return ""


class Hierarchy:
    """A parsed window dump with simple lookups."""

    def __init__(self, xml: str) -> None:
        self.xml = xml
        root = ET.fromstring(xml)
        self.roots = [self._node(e) for e in root.findall("node")]

    @staticmethod
    def _node(e: ET.Element) -> Node:
        a = e.attrib
        return Node(
            res=a.get("resource-id", ""),
            text=a.get("text", ""),
            desc=a.get("content-desc", ""),
            cls=a.get("class", ""),
            pkg=a.get("package", ""),
            clickable=a.get("clickable") == "true",
            checkable=a.get("checkable") == "true",
            checked=a.get("checked") == "true",
            scrollable=a.get("scrollable") == "true",
            enabled=a.get("enabled", "true") == "true",
            bounds=Bounds.parse(a.get("bounds", "[0,0][0,0]")),
            children=[Hierarchy._node(c) for c in e.findall("node")],
        )

    def nodes(self) -> Iterator[Node]:
        for r in self.roots:
            yield from r.walk()

    def all(self, res: str | None = None, text: str | None = None, desc: str | None = None) -> list[Node]:
        return [
            n for n in self.nodes()
            if (res is None or n.res == res)
            and (text is None or n.text == text)
            and (desc is None or n.desc == desc)
        ]

    def one(self, res: str | None = None, text: str | None = None, desc: str | None = None) -> Node:
        found = self.all(res=res, text=text, desc=desc)
        if not found:
            raise AssertionError(f"no node with res={res!r} text={text!r} desc={desc!r}")
        return found[0]

    def has(self, res: str | None = None, text: str | None = None, desc: str | None = None) -> bool:
        return bool(self.all(res=res, text=text, desc=desc))

    def texts(self) -> list[str]:
        return [n.text for n in self.nodes() if n.text]

    def following_text(self, label: str) -> str:
        """The first non-empty text after the node whose text is `label`, in document
        order. Settings shows each count as a sibling after its label."""
        seen = False
        for n in self.nodes():
            if seen and n.text:
                return n.text
            if n.text == label:
                seen = True
        raise AssertionError(f"no text after {label!r}")


def _first(pattern: str, text: str) -> str:
    m = re.search(pattern, text)
    if not m:
        raise DeviceError(f"{pattern!r} not found in {text!r}")
    return m.group(1)


def _oid(ref: Any) -> int:
    """The generated client returns object references as either dicts or ObjectRef."""
    return ref["oid"] if isinstance(ref, dict) else ref.oid


class Device:
    """A connected device, its CulebraTester2 session, and the app under test."""

    def __init__(self, serial: str | None = None) -> None:
        if not self.ct2_running():
            raise DeviceError(
                f"CulebraTester2 is not answering on localhost:{CT2_PORT}. Start it with "
                "`mise run ct2` (or `bash <(curl -sL https://git.io/JT5nc) start-server`).")
        # The library prints a banner and warnings on stderr when connecting.
        with contextlib.redirect_stderr(io.StringIO()):
            from com.dtmilano.android.viewclient import ViewClient

            try:
                # An explicit serialno is required: with None the library reads sys.argv.
                self.adb, self.serial = ViewClient.connectToDeviceOrExit(serialno=serial or ".*", verbose=False)
            except (SystemExit, RuntimeError) as e:
                raise DeviceError(f"device {serial or '(any)'} not found") from e
            self.vc = ViewClient(self.adb, self.serial, useuiautomatorhelper=True, autodump=False)
        # The library's attributes are Optional-typed; with useuiautomatorhelper=True they are set.
        self.helper: Any = self.vc.uiAutomatorHelper
        self.ui: Any = self.helper.ui_device

    @staticmethod
    def ct2_running() -> bool:
        try:
            with urllib.request.urlopen(f"http://localhost:{CT2_PORT}/v2/culebra/info", timeout=2) as r:
                return r.status == 200
        except OSError:
            return False

    # --- device -------------------------------------------------------------------

    def shell(self, cmd: str) -> str:
        return subprocess.run(
            ["adb", "-s", str(self.serial), "shell", cmd],
            check=True, capture_output=True, text=True, timeout=60,
        ).stdout

    def prop(self, name: str) -> str:
        return self.shell(f"getprop {name}").strip()

    def profile(self) -> str:
        """Identifies the screenshots this device renders; references are kept per profile."""
        size = _first(r"(\d+x\d+)", self.shell("wm size").splitlines()[-1])
        density = _first(r"(\d+)", self.shell("wm density").splitlines()[-1])
        return f"{self.prop('ro.product.model')}-{size}-{density}dpi-api{self.prop('ro.build.version.sdk')}"

    def system_bar_frames(self) -> list[Bounds]:
        """Status and navigation bar frames, visible or not: their clock, battery and
        notification icons are never the app's, so screenshot comparisons mask them."""
        frames = re.findall(
            r"type=(?:statusBars|navigationBars|captionBar) frame=(\[\d+,\d+\]\[\d+,\d+\])",
            self.shell("dumpsys window"))
        return sorted({Bounds.parse(f) for f in frames}, key=lambda b: (b.top, b.left))

    def foreground_activity(self) -> str:
        return self.helper.device.get_top_activity_name() or ""

    def set_rotation(self, rotation: int | None) -> None:
        """0 = portrait, 1 = landscape; None restores auto-rotate."""
        if rotation is None:
            self.shell("settings put system accelerometer_rotation 1")
            return
        self.shell("settings put system accelerometer_rotation 0")
        self.shell(f"settings put system user_rotation {rotation}")

    def rotation(self) -> tuple[str, str]:
        return (self.shell("settings get system accelerometer_rotation").strip(),
                self.shell("settings get system user_rotation").strip())

    # --- app ----------------------------------------------------------------------

    def app_installed(self) -> bool:
        return f"package:{PACKAGE}" in self.shell(f"pm list packages {PACKAGE}").split()

    def app_debuggable(self) -> bool:
        flags = re.search(r"pkgFlags=\[([^\]]*)\]", self.shell(f"dumpsys package {PACKAGE}"))
        return bool(flags and "DEBUGGABLE" in flags.group(1))

    def app_version(self) -> str:
        m = re.search(r"versionName=(\S+)", self.shell(f"dumpsys package {PACKAGE}"))
        return m.group(1) if m else "?"

    def start_app(self, *, fixtures: bool = True, scenario: str | None = None, clear_data: bool = True) -> None:
        """Start a fresh activity: stop the process, optionally wipe its data, and launch.

        Fixture mode (debug builds only) serves recorded API responses and freezes the
        app's clock at the recording time, so content and countdowns are the same on
        every run and no request reaches the network.
        """
        self.shell(f"am force-stop {PACKAGE}")
        if clear_data:
            self.shell(f"pm clear {PACKAGE}")
        extras = ""
        if fixtures:
            extras += " --ez fixtures true"
        if scenario:
            extras += f" --es fixtureScenario {scenario}"
        out = self.shell(f"am start -W -S -n {ACTIVITY}{extras}")
        if "Status: ok" not in out and "Complete" not in out:
            raise DeviceError(f"could not start {ACTIVITY}:\n{out}")
        self.helper.object_store.clear()

    def stop_app(self) -> None:
        self.shell(f"am force-stop {PACKAGE}")

    # --- finding and waiting --------------------------------------------------------

    def wait_for(self, timeout_ms: int = DEFAULT_TIMEOUT_MS, **selector: Any) -> int:
        """Wait on the device for a node matching a BySelector (`res=`, `text=`, `desc=`,
        `checked=` ...) and return its UiObject2 oid. Raises AssertionError on timeout."""
        cond = self.helper.until.find_object(**selector)
        try:
            return _oid(self.ui.wait(oid=_oid(cond), timeout=timeout_ms))
        except Exception as e:  # the server answers 404 when the wait times out
            if "found no objects" in str(e) or "404" in str(e):
                raise AssertionError(f"timed out after {timeout_ms} ms waiting for {selector}") from None
            raise

    def wait_gone(self, timeout_ms: int = DEFAULT_TIMEOUT_MS, **selector: Any) -> None:
        deadline = time.monotonic() + timeout_ms / 1000
        while time.monotonic() < deadline:
            if not self.ui.has_object(**selector):
                return
            time.sleep(0.2)
        raise AssertionError(f"{selector} still present after {timeout_ms} ms")

    def exists(self, **selector: Any) -> bool:
        return bool(self.ui.has_object(**selector))

    def click(self, timeout_ms: int = DEFAULT_TIMEOUT_MS, **selector: Any) -> None:
        self.helper.ui_object2.click(oid=self.wait_for(timeout_ms, **selector))

    def tap(self, x: int, y: int) -> None:
        self.ui.click(x=x, y=y)

    def swipe(self, start: tuple[int, int], end: tuple[int, int], steps: int = 40) -> None:
        """A drag in `steps` steps of ~5 ms; many steps move a precise distance with no fling."""
        self.ui.swipe(start_x=start[0], start_y=start[1], end_x=end[0], end_y=end[1], steps=steps)

    def back(self) -> None:
        self.ui.press_back()

    def settle(self, timeout_ms: int = 3000) -> None:
        with contextlib.suppress(Exception):  # screens that never idle hit the timeout; fine
            self.ui.wait_for_idle(timeout=timeout_ms)

    def refresh_tree(self) -> None:
        """Make UiAutomator drop its cached accessibility nodes.

        After some in-place Compose updates (a slider's value label, the History readout
        while scrubbing, the error panel collapsing) the dump and every selector keep
        returning the old nodes, although the screen shows the new state. Nodes that are
        added do show up; text that changes and nodes that are removed do not, until
        something replaces the subtree (switching tabs) or the window list changes.
        Opening and closing the notification shade is the cheapest window change, and
        it does not touch the app's state.
        """
        self.shell("cmd statusbar expand-notifications")
        time.sleep(0.6)
        self.shell("cmd statusbar collapse")
        time.sleep(0.6)

    def hierarchy(self, expect: dict[str, Any] | None = None, tries: int = 8, fresh: bool = False) -> Hierarchy:
        """The current window dump; `fresh=True` first discards stale nodes (see refresh_tree).

        Right after a screen change CulebraTester2 can return the previous hierarchy for
        a moment, so when `expect` is given (e.g. `{"res": "tab-news"}`) the dump is
        retried until it contains a matching node; and in any case until two consecutive
        dumps agree, which skips a frame caught mid-animation.
        """
        if fresh:
            self.refresh_tree()
        prev = None
        h = None
        for _ in range(tries):
            xml = self.ui.dump_window_hierarchy(_format="XML")
            h = Hierarchy(xml)
            if (expect is None or h.has(**expect)) and xml == prev:
                return h
            prev = xml
            time.sleep(0.3)
        assert h is not None
        if expect is not None and not h.has(**expect):
            raise AssertionError(f"hierarchy never contained {expect}")
        return h

    def screenshot(self) -> Image.Image:
        png = self.ui.take_screenshot(scale=1.0, quality=100).read()
        return Image.open(io.BytesIO(png)).convert("RGB")

    # --- app-specific navigation ------------------------------------------------------

    TABS = ("launches", "news", "history", "settings")

    def open_tab(self, tab: str, timeout_ms: int = 30_000) -> Hierarchy:
        """Tap a bottom-navigation item and wait until that tab has real content: the
        `tab-*` root is tagged only once the data is loaded (History parses a 5 MB log)."""
        self.click(res=f"nav-{tab}")
        self.wait_for(timeout_ms, res=f"tab-{tab}")
        self.settle()
        return self.hierarchy(expect={"res": f"tab-{tab}"})
