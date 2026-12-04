from app.config import ACTION_GROUPS

# Matches CanaryReaderDialog.tsx SUSPICIOUS event details
CANARY_DETAIL_TO_GROUP: dict[str, str] = {
    "right-click": "right-click",
    "save-shortcut": "save",
    "print-shortcut": "print",
    "screenshot-key": "screenshot",
    "select-all-shortcut": "select-all",
    "copy-shortcut": "copy",
    "copy": "copy",
}

# Direct mapping for SecurityEventType values from security_event_log
SECURITY_EVENT_TO_GROUP: dict[str, str] = {
    "CONTEXT_MENU_BLOCKED": "right-click",
    "PRINT_ATTEMPT": "print",
    "SCREENSHOT_ATTEMPT": "screenshot",
    "DEVTOOLS_DETECTED": "devtools",
    "WATERMARK_TAMPERED": "watermark-tamper",
    "PREVIEW_FOCUS_LOST": "blur",
}

_SECURITY_EVENT_TYPES = frozenset({*SECURITY_EVENT_TO_GROUP, "SHORTCUT_BLOCKED"})

# ShortcutBlock.tsx reports Win/Cmd+Shift held on its own before knowing if a snip follows.
# Only the follow-up "Win+Shift rồi mất focus" event is evidence of Snipping Tool.
_WIN_SHIFT_HELD_MARKER = "được giữ cùng lúc"

# Suffix tokens emitted by ShortcutBlock.tsx inside SecurityEventLog.details.
# Shift combos come first: "ctrl/cmd+s" is a prefix of "ctrl/cmd+shift+...".
# Pressing a devtools shortcut is weaker evidence than DEVTOOLS_DETECTED, so it has its own group;
# Ctrl+U (view source) counts with Ctrl+S as saving the page.
_SHORTCUT_TOKEN_TO_GROUP: tuple[tuple[str, str], ...] = (
    ("ctrl/cmd+shift+i", "devtools-shortcut"),
    ("ctrl/cmd+shift+j", "devtools-shortcut"),
    ("ctrl/cmd+shift+c", "devtools-shortcut"),
    ("ctrl/cmd+s", "save"),
    ("ctrl/cmd+p", "print"),
    ("ctrl/cmd+u", "save"),
    ("f12", "devtools-shortcut"),
)

_CANONICAL_GROUPS = frozenset(ACTION_GROUPS)


def map_canary_event(event: str | None, detail: str | None) -> str | None:
    # Map a canary_reading_event row to an action group, or None if benign
    if not event or event.strip().upper() != "SUSPICIOUS":
        return None
    if not detail or is_mirrored_security_detail(detail):
        return None
    return CANARY_DETAIL_TO_GROUP.get(detail.strip().lower())


def is_mirrored_security_detail(detail: str | None) -> bool:
    # True for canary details copied from security_event_log ("SCREENSHOT_ATTEMPT: ...")
    if not detail:
        return False
    head = detail.strip().split(":", 1)[0].strip().upper()
    return head in _SECURITY_EVENT_TYPES


def map_security_event(event_type: str | None, details: str | None = None) -> str | None:
    # Map a security_event_log row to an action group, or None if it is not scored
    if not event_type:
        return None
    normalized = event_type.strip().upper()
    if normalized == "SHORTCUT_BLOCKED":
        return _map_shortcut_details(details)
    if normalized == "SCREENSHOT_ATTEMPT" and details and _WIN_SHIFT_HELD_MARKER in details.lower():
        return None
    return SECURITY_EVENT_TO_GROUP.get(normalized)


def _map_shortcut_details(details: str | None) -> str | None:
    if not details:
        return None
    lowered = details.strip().lower()
    for token, group in _SHORTCUT_TOKEN_TO_GROUP:
        if token in lowered:
            return group
    return None


def is_auxiliary_focus_lost(event_type: str | None) -> bool:
    return bool(event_type and event_type.strip().upper() == "PREVIEW_FOCUS_LOST")


def resolve_action_group(kind: str | None) -> str | None:
    # Resolve either a canonical action group or a canary detail string to a group
    if not kind:
        return None
    cleaned = kind.strip().lower()
    if cleaned in _CANONICAL_GROUPS:
        return cleaned
    return CANARY_DETAIL_TO_GROUP.get(cleaned)
