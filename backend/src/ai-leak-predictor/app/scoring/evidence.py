from app.scoring.sessionizer import UserRiskCandidate

# Labels of the evidence that depends on what the image shows (page, capture time) or on page-view data
EVIDENCE_LABELS: dict[str, str] = {
    "viewed-page": "Đã xem đúng trang xuất hiện trong ảnh",
    "near-capture-time": "Có hoạt động đọc gần thời điểm ảnh được chụp",
    "dense-paging": "Lướt dồn nhiều trang trong thời gian rất ngắn",
}

GROUP_LABELS: dict[str, str] = {
    "watermark-tamper": "Sửa hoặc gỡ lớp mã hiển thị",
    "screenshot": "Chụp màn hình",
    "devtools": "Mở DevTools",
    "print": "In / lưu PDF",
    "copy": "Sao chép",
    "select-all": "Chọn tất cả",
    "save": "Lưu trang / xem nguồn",
    "devtools-shortcut": "Phím tắt DevTools",
    "right-click": "Chuột phải",
    "blur": "Rời cửa sổ",
}

EVIDENCE_STRENGTH: dict[str, str] = {
    "viewed-page": "strong",
    "near-capture-time": "medium",
    "dense-paging": "weak",
}

# A behaviour whose single hit weighs at least this much counts as a medium signal, lighter ones as weak
MEDIUM_BEHAVIOR_WEIGHT = 4.0


def build_evidence(candidate: UserRiskCandidate) -> list[dict[str, object]]:
    # One labelled line per piece of evidence behind a reader's score; points add up to raw_score
    items: list[dict[str, object]] = []

    canary_points = candidate.context_points.get("canary-match")
    if canary_points:
        items.append(
            {
                "kind": "canary-match",
                "label": "Mã trên ảnh rò trỏ tới phiên đọc của người này",
                "points": canary_points,
                "count": 1,
                "strength": "very_strong",
            }
        )

    for group, points in sorted(candidate.breakdown.items(), key=lambda pair: -pair[1]):
        counted = candidate.capped_counts.get(group, 0)
        weight = points / counted if counted else 0.0
        items.append(
            {
                "kind": "behavior",
                "group": group,
                "label": GROUP_LABELS.get(group, group),
                "points": points,
                "count": candidate.raw_counts.get(group, counted),
                "strength": "medium" if weight >= MEDIUM_BEHAVIOR_WEIGHT else "weak",
            }
        )

    for kind, points in candidate.context_points.items():
        if kind == "canary-match":
            continue
        if kind == "multi-ip":
            items.append(
                {
                    "kind": "multi-ip",
                    "label": "Đọc từ nhiều địa chỉ IP khác nhau",
                    "points": points,
                    "count": len(candidate.ip_addresses),
                    "strength": "weak",
                }
            )
        elif kind in EVIDENCE_LABELS:
            items.append(
                {
                    "kind": kind,
                    "label": EVIDENCE_LABELS[kind],
                    "points": points,
                    "count": 1,
                    "strength": EVIDENCE_STRENGTH[kind],
                }
            )
    return items
