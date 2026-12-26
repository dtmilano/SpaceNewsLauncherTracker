"""The Launches tab, against the recorded Launch Library 2 response and frozen clock."""

import time

import pytest

from support.device import Device


def test_hero_shows_the_next_launch_and_matches_the_first_card(app: Device) -> None:
    h = app.hierarchy(expect={"res": "launch-hero"})
    hero = h.one(res="launch-hero")
    hero_texts = [n.text for n in hero.walk() if n.text]
    assert "NEXT LIFTOFF" in hero_texts
    card = h.all(res="launch-card")[0]
    card_title = next(n.text for n in card.walk() if n.text)
    assert card_title in hero_texts, f"hero {hero_texts} does not name the first card's {card_title!r}"


def test_countdown_is_frozen_in_fixture_mode(app: Device) -> None:
    ring = app.hierarchy(expect={"res": "launch-hero-ring"}).one(res="launch-hero-ring").desc
    assert ring.startswith("Launching in "), ring
    time.sleep(2.5)
    assert app.hierarchy().one(res="launch-hero-ring").desc == ring, "the fixture clock should not tick"


def test_launch_cards_are_in_countdown_order(app: Device) -> None:
    h = app.hierarchy(expect={"res": "launch-card"})
    descs = [n.desc for c in h.all(res="launch-card") for n in c.walk() if n.desc.startswith("Launching in ")]
    assert len(descs) >= 2
    units = {"day": 86400, "hour": 3600, "minute": 60, "second": 1}

    def seconds(desc: str) -> int:
        words = desc.removeprefix("Launching in ").replace(",", "").split()
        return sum(int(n) * units[u.rstrip("s")] for n, u in zip(words[::2], words[1::2], strict=True))

    assert [seconds(d) for d in descs] == sorted(seconds(d) for d in descs)


def test_maps_link_names_the_pad_it_opens(app: Device) -> None:
    card = app.hierarchy(expect={"res": "launch-maps-link"}).all(res="launch-card")[0]
    pad_row = [n.text for n in card.walk() if n.text]
    pad = pad_row[pad_row.index("Pad") + 1].split(" · ")[0]
    link = next(n for n in card.walk() if n.res == "launch-maps-link")
    assert link.clickable
    assert pad in link.label, f"{link.label!r} should name {pad!r}"


def test_explain_without_credentials_says_what_is_missing(app: Device) -> None:
    h = app.hierarchy(expect={"res": "launch-explain-button"})
    if not h.has(text="Needs AWS credentials in Settings."):
        pytest.skip("this build has Bedrock credentials; pressing Explain would call Bedrock")
    app.click(res="launch-explain-button")
    app.wait_for(text="Try again")
    h = app.hierarchy(expect={"text": "Try again"})
    assert any(t.startswith("Amazon Bedrock credentials are required") for t in h.texts()), h.texts()
    assert not h.has(res="launch-explain-button")
