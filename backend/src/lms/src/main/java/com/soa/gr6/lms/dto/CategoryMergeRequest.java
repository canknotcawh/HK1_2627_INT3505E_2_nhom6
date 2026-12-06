package com.soa.gr6.lms.dto;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/** Body của {@code POST /api/v1/admin/category-merges}: gộp danh mục {@code sourceId} vào {@code targetId}. */
public record CategoryMergeRequest(@NotNull UUID sourceId, @NotNull UUID targetId) {
}
