import pytest

from app.scoring import (
    assess_risk,
    is_auxiliary_focus_lost,
    map_canary_event,
    map_security_event,
    risk_score,
)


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
        ("SHORTCUT_BLOCKED", "Blocked shortcut: F12", "devtools"),
        ("SHORTCUT_BLOCKED", "Blocked shortcut: Ctrl/Cmd+S", "save"),
        ("SHORTCUT_BLOCKED", "Blocked shortcut: Ctrl/Cmd+P", "print"),
        ("SHORTCUT_BLOCKED", "Blocked shortcut: Ctrl/Cmd+U", "devtools"),
        ("SHORTCUT_BLOCKED", "Blocked shortcut: Ctrl/Cmd+Shift+I", "devtools"),
        ("SHORTCUT_BLOCKED", "Blocked shortcut: Ctrl/Cmd+Shift+J", "devtools"),
        ("SHORTCUT_BLOCKED", "Blocked shortcut: Ctrl/Cmd+Shift+C", "devtools"),
        ("SHORTCUT_BLOCKED", "Blocked shortcut: unknown", None),
        ("PREVIEW_FOCUS_LOST", "Window blur", None),
    ],
)
def test_map_security_event(event_type: str, details: str, expected_group: str | None):
    assert map_security_event(event_type, details) == expected_group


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

    assert score == 3.0
    assert breakdown == {"copy": 2.0, "right-click": 1.0}


def test_risk_score_caps_at_three_per_group():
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
    assert assessment.breakdown == {"copy": 3.0}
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
