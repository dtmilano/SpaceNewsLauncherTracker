"""Compare device screenshots with reference screenshots and draw what differs.

What a comparison ignores, and why:

- Masked rectangles: the status and navigation bars (clock, battery, signal,
  notification icons belong to the system, not the app) plus anything a test adds.
  They are painted the same neutral grey on both images before comparing.
- Small per-pixel differences: a pixel counts as different only when a channel moves
  by more than `pixel_threshold` (0-255). GPU rounding of the starfield shader and
  anti-aliasing stay under it.
- A tiny share of different pixels: `max_diff_ratio` of the unmasked area.

What it does not ignore: a transient overlay (a heads-up notification, a toast, an
ANR dialog). The caller re-captures a few times before failing, so one that clears by
itself does not fail the run; one that stays is boxed in the report like any change.

On a mismatch it writes `<name>.actual.png` and `<name>.diff.png`; the diff is
reference | actual | heat map side by side, with each differing region boxed in red
on all three and the masked areas hatched.
"""

from __future__ import annotations

from collections.abc import Iterable, Sequence
from dataclasses import dataclass
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFont

from .device import Bounds

MASK_FILL = (128, 128, 128)
BOX = (255, 40, 40)
CELL = 12  # px; differing pixels are grouped into regions on this grid


@dataclass
class Comparison:
    matches: bool
    diff_pixels: int
    compared_pixels: int
    regions: list[Bounds]
    size_mismatch: bool = False

    @property
    def ratio(self) -> float:
        return self.diff_pixels / max(self.compared_pixels, 1)

    def summary(self) -> str:
        if self.size_mismatch:
            return "screenshot size differs from the reference"
        return (f"{self.diff_pixels} of {self.compared_pixels} pixels differ ({self.ratio:.4%}) "
                f"in {len(self.regions)} region(s): "
                + ", ".join(f"{r.width}x{r.height}@({r.left},{r.top})" for r in self.regions[:8]))


def _masked(img: Image.Image, masks: Iterable[Bounds]) -> Image.Image:
    out = img.copy()
    d = ImageDraw.Draw(out)
    for m in masks:
        d.rectangle([m.left, m.top, m.right - 1, m.bottom - 1], fill=MASK_FILL)
    return out


def _regions(diff: np.ndarray) -> list[Bounds]:
    """Bounding boxes of 8-connected groups of grid cells that contain differences."""
    h, w = diff.shape
    gh, gw = -(-h // CELL), -(-w // CELL)
    padded = np.zeros((gh * CELL, gw * CELL), dtype=bool)
    padded[:h, :w] = diff
    cells: np.ndarray = padded.reshape(gh, CELL, gw, CELL).any(axis=(1, 3))
    seen = np.zeros_like(cells)
    boxes: list[Bounds] = []
    for y, x in zip(*np.nonzero(cells), strict=True):
        if seen[y, x]:
            continue
        stack, y0, y1, x0, x1 = [(y, x)], y, y, x, x
        seen[y, x] = True
        while stack:
            cy, cx = stack.pop()
            y0, y1, x0, x1 = min(y0, cy), max(y1, cy), min(x0, cx), max(x1, cx)
            for ny in range(max(cy - 1, 0), min(cy + 2, gh)):
                for nx in range(max(cx - 1, 0), min(cx + 2, gw)):
                    if cells[ny, nx] and not seen[ny, nx]:
                        seen[ny, nx] = True
                        stack.append((ny, nx))
        boxes.append(Bounds(x0 * CELL, y0 * CELL, min((x1 + 1) * CELL, w), min((y1 + 1) * CELL, h)))
    return sorted(_merge(boxes), key=lambda b: -(b.width * b.height))


def _merge(boxes: list[Bounds], gap: int = 2 * CELL) -> list[Bounds]:
    """Merge boxes that overlap or nearly touch, so one change reads as one region."""
    merged = list(boxes)
    changed = True
    while changed:
        changed = False
        for i in range(len(merged)):
            for j in range(i + 1, len(merged)):
                a, b = merged[i], merged[j]
                if (a.left - gap < b.right and b.left - gap < a.right
                        and a.top - gap < b.bottom and b.top - gap < a.bottom):
                    merged[i] = Bounds(min(a.left, b.left), min(a.top, b.top),
                                       max(a.right, b.right), max(a.bottom, b.bottom))
                    del merged[j]
                    changed = True
                    break
            if changed:
                break
    return merged


def compare(reference: Image.Image, actual: Image.Image, masks: Sequence[Bounds] = (),
            pixel_threshold: int = 24, max_diff_ratio: float = 0.0005) -> Comparison:
    if reference.size != actual.size:
        return Comparison(False, 0, 0, [], size_mismatch=True)
    ref = np.asarray(_masked(reference, masks), dtype=np.int16)
    act = np.asarray(_masked(actual, masks), dtype=np.int16)
    diff = np.abs(ref - act).max(axis=2) > pixel_threshold
    masked_area = np.zeros(diff.shape, dtype=bool)
    for m in masks:
        masked_area[max(m.top, 0):m.bottom, max(m.left, 0):m.right] = True
    compared = int((~masked_area).sum())
    n = int(diff.sum())
    return Comparison(n <= compared * max_diff_ratio, n, compared, _regions(diff) if n else [])


def _hatch(img: Image.Image, masks: Iterable[Bounds]) -> None:
    d = ImageDraw.Draw(img, "RGBA")
    for m in masks:
        d.rectangle([m.left, m.top, m.right - 1, m.bottom - 1], fill=(128, 128, 128, 150))
        for x in range(m.left - m.height, m.right, 24):
            d.line([(x, m.bottom), (x + m.height, m.top)], fill=(255, 255, 255, 90), width=2)


def _boxes(img: Image.Image, regions: Iterable[Bounds], numbered: bool = False) -> None:
    d = ImageDraw.Draw(img)
    font = ImageFont.load_default(size=36)
    for i, r in enumerate(regions, 1):
        pad = 6
        d.rectangle([r.left - pad, r.top - pad, r.right + pad, r.bottom + pad], outline=BOX, width=5)
        if numbered:
            ty = r.top - pad - 44 if r.top > 50 else r.bottom + pad + 4
            d.rectangle([r.left - pad, ty, r.left - pad + 48, ty + 42], fill=BOX)
            d.text((r.left - pad + 10, ty + 2), str(i), fill="white", font=font)


def diff_image(reference: Image.Image, actual: Image.Image, result: Comparison,
               masks: Sequence[Bounds] = (), title: str = "") -> Image.Image:
    """reference | actual | heat map, regions boxed and numbered, masks hatched."""
    ref, act = reference.copy(), actual.copy()
    if ref.size != act.size:  # show both as they are; nothing to box
        heat = Image.new("RGB", act.size, (0, 0, 0))
    else:
        delta = np.abs(np.asarray(ref, dtype=np.int16) - np.asarray(act, dtype=np.int16)).max(axis=2)
        dim = (np.asarray(act, dtype=np.float32) * 0.25).astype(np.uint8)
        hot = delta > 0
        dim[hot] = np.stack([np.full(hot.sum(), 255), 255 - np.clip(delta[hot] * 4, 0, 255),
                             np.full(hot.sum(), 0)], axis=1).astype(np.uint8)
        heat = Image.fromarray(dim)
    for img in (ref, act, heat):
        _hatch(img, masks)
        _boxes(img, result.regions, numbered=True)
    gap, header = 24, 150 if title else 90
    w = ref.width + act.width + heat.width + 2 * gap
    h = max(ref.height, act.height) + header
    sheet = Image.new("RGB", (w, h), (24, 24, 28))
    d = ImageDraw.Draw(sheet)
    font = ImageFont.load_default(size=40)
    x = 0
    for label, img in (("reference", ref), ("actual", act), ("difference", heat)):
        sheet.paste(img, (x, header))
        d.text((x + 10, 22), label, fill="white", font=font)
        x += img.width + gap
    if title:
        d.text((10, 84), title, fill=(255, 200, 200), font=ImageFont.load_default(size=34))
    return sheet


def save_report(out_dir: Path, name: str, reference: Image.Image, actual: Image.Image,
                result: Comparison, masks: Sequence[Bounds]) -> Path:
    out_dir.mkdir(parents=True, exist_ok=True)
    actual.save(out_dir / f"{name}.actual.png")
    path = out_dir / f"{name}.diff.png"
    diff_image(reference, actual, result, masks, title=result.summary()[:160]).save(path)
    return path
