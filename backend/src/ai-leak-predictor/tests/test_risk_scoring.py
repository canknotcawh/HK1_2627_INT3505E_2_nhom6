import pytest

from app.scoring import (
    assess_risk,
    is_auxiliary_focus_lost,
    map_canary_event,
    map_security_event,
    risk_score,
)
from app.scoring.risk import weigh_counts


@pytest.mark.parametrize(
    ("detail", "expected_group"),
    [
        ("right-click", "right-click"),
        ("save-shortcut", "save"),
        ("print-shortcut", "print"),
        ("screenshot-key", "screenshot"),
        ("select-all-shortcut", "select-all"),
        ("copy-shortcut", "copy"),
        ("copy", "copy"),
        ("  COPY-SHORTCUT ", "copy"),
    ],
)
def test_map_canary_suspicious_details(detail: str, expected_group: str):
    assert map_canary_event("SUSPICIOUS", detail) == expected_group


@pytest.mark.parametrize(
    ("event", "detail"),
    [
        ("OPEN", "12 trang"),
        ("CLOSE", None),
        ("RELOAD", None),
        ("SUSPICIOUS", None),
        ("SUSPICIOUS", "unknown-action"),
    ],
)
def test_map_canary_ignores_non_suspicious_and_unknown(event: str, detail: str | None):
    assert map_canary_event(event, detail) is None


@pytest.mark.parametrize(
    ("event_type", "details", "expected_group"),
    [
        ("CONTEXT_MENU_BLOCKED", "Right-click context menu blocked", "right-click"),
        ("PRINT_ATTEMPT", "Browser print dialog triggered", "print"),
        ("SCREENSHOT_ATTEMPT", "Screenshot key detected: PrintScreen", "screenshot"),
        ("DEVTOOLS_DETECTED", "Debugger timing check exceeded 100ms threshold", "devtools"),
        ("WATERMARK_TAMPERED", "Watermark overlay removed", "watermark-tamper"),
        ("SHORTCUT_BLOCKED", "Blocked shortcut: F12", "devtools-shortcut"),
        ("SHORTCUT_BLOCKED", "Blocked shortcut: Ctrl/Cmd+S", "save"),
        ("SHORTCUT_BLOCKED", "Blocked shortcut: Ctrl/Cmd+P", "print"),
        ("SHORTCUT_BLOCKED", "Blocked shortcut: Ctrl/Cmd+U", "save"),
        ("SHORTCUT_BLOCKED", "Blocked shortcut: Ctrl/Cmd+Shift+I", "devtools-shortcut"),
        ("SHORTCUT_BLOCKED", "Blocked shortcut: Ctrl/Cmd+Shift+J", "devtools-shortcut"),
        ("SHORTCUT_BLOCKED", "Blocked shortcut: Ctrl/Cmd+Shift+C", "devtools-shortcut"),
        ("SHORTCUT_BLOCKED", "Blocked shortcut: unknown", None),
        ("PREVIEW_FOCUS_LOST", "Window blur", "blur"),
        ("SCREENSHOT_ATTEMPT", "Win+Shift rồi mất focus: nghi dùng Snipping Tool (Win+Shift+S)", "screenshot"),
        ("SCREENSHOT_ATTEMPT", "Screenshot shortcut detected: Win/Cmd+Shift+S", "screenshot"),
        # Holding Win/Cmd+Shift alone is not a screenshot
        ("SCREENSHOT_ATTEMPT", "Win/Cmd+Shift được giữ cùng lúc (có thể là Win+Shift+S)", None),
    ],
)
def test_map_security_event(event_type: str, details: str, expected_group: str | None):
    assert map_security_event(event_type, details) == expected_group


@pytest.mark.parametrize(
    "detail",
    [
        "SCREENSHOT_ATTEMPT: Screenshot key detected: PrintScreen",
        "SHORTCUT_BLOCKED: Blocked shortcut: Ctrl/Cmd+P",
        "CONTEXT_MENU_BLOCKED",
    ],
)
def test_canary_copies_of_security_events_are_not_scored_twice(detail: str):
    assert map_canary_event("SUSPICIOUS", detail) is None


def test_blur_next_to_a_screenshot_is_explained_and_not_counted():
    events = [
        (0.0, "screenshot"),
        (1.5, "blur"),     # snip overlay took focus -> explained
        (30.0, "blur"),    # unexplained
        (31.0, "blur"),    # same blur, deduped
        (60.0, "blur"),
    ]

    assessment = assess_risk(events)

    assert assessment.raw_counts == {"blur": 2, "screenshot": 1}
    assert assessment.breakdown == {"blur": 1.0, "screenshot": 5.0}


def test_auxiliary_focus_lost_helper():
    assert is_auxiliary_focus_lost("PREVIEW_FOCUS_LOST") is True
    assert is_auxiliary_focus_lost("DEVTOOLS_DETECTED") is False


def test_risk_score_dedup_within_two_seconds_and_sorts_events():
    events = [
        (10.0, "right-click"),
        (1.5, "copy"),
        (0.0, "copy-shortcut"),  # shares 'copy' group; 1.5s later is deduped
        (2.0, "copy"),           # exactly 2.0s after 0.0 -> counted
    ]

    score, breakdown = risk_score(events)

    # copy counted twice (weight 2), right-click once (weight 1)
    assert score == 5.0
    assert breakdown == {"copy": 4.0, "right-click": 1.0}


def test_risk_score_caps_copy_at_three():
    events = [
        (0.0, "copy-shortcut"),
        (5.0, "copy"),
        (10.0, "copy-shortcut"),
        (15.0, "copy"),
        (20.0, "copy"),
        (25.0, "unknown-event"),
    ]

    assessment = assess_risk(events)

    assert assessment.raw_counts == {"copy": 5}
    assert assessment.capped_counts == {"copy": 3}
    assert assessment.breakdown == {"copy": 6.0}
    assert assessment.score == 6.0


def test_re_w_default_weights_and_caps_follow_leak_guide():
    counts = {
        "watermark-tamper": 5,
        "screenshot": 1,
        "devtools": 3,
        "print": 1,
        "devtools-shortcut": 4,
    }

    assessment = weigh_counts(counts)

    assert assessment.capped_counts == {
        "devtools": 2,
        "devtools-shortcut": 3,
        "print": 1,
        "screenshot": 1,
        "watermark-tamper": 2,
    }
    assert assessment.breakdown == {
        "devtools": 8.0,
        "devtools-shortcut": 3.0,
        "print": 3.0,
        "screenshot": 5.0,
        "watermark-tamper": 16.0,
    }
    assert assessment.score == 35.0


def test_weigh_counts_ignores_groups_without_weight_and_uses_custom_caps():
    assessment = weigh_counts({"copy": 4, "unknown": 9}, weights={"copy": 1.5}, caps={"copy": 2})

    assert assessment.raw_counts == {"copy": 4}
    assert assessment.capped_counts == {"copy": 2}
    assert assessment.score == 3.0


def test_risk_score_supports_custom_weights_and_canonical_groups():
    events = [
        (0.0, "devtools"),
        (5.0, "watermark-tamper"),
        (10.0, "right-click"),
    ]
    custom_weights = {
        "devtools": 4.0,
        "watermark-tamper": 5.0,
        "right-click": 1.0,
    }

    score, breakdown = risk_score(events, weights=custom_weights)

    assert score == 10.0
    assert breakdown == {
        "devtools": 4.0,
        "watermark-tamper": 5.0,
        "right-click": 1.0,
    }
