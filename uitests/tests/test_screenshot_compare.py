"""The comparison itself, on synthetic images (no device needed)."""

from PIL import Image, ImageDraw

from support.device import Bounds
from support.screenshots import compare, diff_image


def _img(color=(10, 10, 30)) -> Image.Image:
    return Image.new("RGB", (400, 800), color)


def test_identical_images_match() -> None:
    r = compare(_img(), _img())
    assert r.matches and r.diff_pixels == 0 and not r.regions


def test_small_per_pixel_noise_is_ignored() -> None:
    assert compare(_img((10, 10, 30)), _img((20, 18, 40))).matches


def test_a_changed_block_fails_and_is_reported_as_one_region() -> None:
    a, b = _img(), _img()
    ImageDraw.Draw(b).rectangle([100, 300, 199, 359], fill=(250, 250, 250))
    ImageDraw.Draw(b).rectangle([205, 300, 210, 310], fill=(250, 250, 250))  # nearly touching
    r = compare(a, b)
    assert not r.matches
    assert len(r.regions) == 1
    box = r.regions[0]
    assert box.left <= 100 and box.top <= 300 and box.right >= 210 and box.bottom >= 360


def test_masked_areas_never_count() -> None:
    a, b = _img(), _img()
    ImageDraw.Draw(b).rectangle([0, 0, 399, 49], fill=(255, 0, 0))  # a "status bar" clock change
    assert compare(a, b, masks=[Bounds(0, 0, 400, 50)]).matches


def test_size_change_fails() -> None:
    r = compare(_img(), Image.new("RGB", (400, 801)))
    assert not r.matches and r.size_mismatch


def test_diff_image_puts_three_panels_side_by_side() -> None:
    a, b = _img(), _img()
    ImageDraw.Draw(b).rectangle([10, 10, 50, 50], fill=(255, 255, 255))
    sheet = diff_image(a, b, compare(a, b), title="x")
    assert sheet.width > 3 * 400 and sheet.height > 800
