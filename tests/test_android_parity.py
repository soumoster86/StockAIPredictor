"""The Android app's saved results must match rank_buy_candidates and position_size.

The app has its own copy of both, tested against files that
android/tools/make_fixtures.py writes. This catches the other half: a change to
the Python version that leaves those files, and so the app, behind."""
import importlib.util
import json
from pathlib import Path

import pytest

TOOL = Path(__file__).resolve().parent.parent / "android" / "tools" / "make_fixtures.py"


def _tool():
    spec = importlib.util.spec_from_file_location("make_fixtures", TOOL)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


@pytest.mark.parametrize("rankings, expected", [
    ("rankings_sample.csv", "expected_shortlists.json"),
    ("rankings_before_momentum.csv", "expected_before_momentum.json"),
])
def test_saved_shortlists_match_python(rankings, expected):
    tool = _tool()
    saved = json.loads((tool.OUT / expected).read_text(encoding="utf-8"))
    assert tool.expected_cases(rankings) == saved, (
        "The shortlist logic changed. Update android/.../data/Screener.kt to match, then run "
        "python android/tools/make_fixtures.py"
    )


def test_saved_positions_match_python():
    tool = _tool()
    saved = json.loads((tool.OUT / "expected_positions.json").read_text(encoding="utf-8"))
    assert tool.expected_positions() == saved, (
        "Position sizing changed. Update android/.../data/TradePlan.kt to match, then run "
        "python android/tools/make_fixtures.py"
    )
