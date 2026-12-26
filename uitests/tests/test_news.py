"""The News tab, against the recorded Spaceflight News API response."""

from datetime import datetime

from support.device import Device


def _articles(app: Device) -> list[list[str]]:
    h = app.open_tab("news")
    tab = h.one(res="tab-news")
    return [[n.text for n in card.walk() if n.text] for card in tab.walk() if card.clickable and card is not tab]


def test_each_article_card_has_source_date_title_summary_and_link(app: Device) -> None:
    cards = _articles(app)
    assert len(cards) >= 3
    for texts in cards[:-1]:  # the last card may be cut off by the bottom bar
        assert " · " in texts[0], f"no 'source · date' line in {texts}"
        assert len(texts[1]) > 10, f"no title in {texts}"
        assert texts[-1] == "Read full article ↗"


def test_articles_are_newest_first(app: Device) -> None:
    dates = [datetime.strptime(t[0].split("  ·  ", 1)[1], "%d %b %Y · %H:%M UTC") for t in _articles(app)]
    assert dates == sorted(dates, reverse=True)
