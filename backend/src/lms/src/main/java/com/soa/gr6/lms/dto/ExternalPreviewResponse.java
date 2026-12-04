package com.soa.gr6.lms.dto;

import java.time.Instant;
import java.util.List;

/**
 * Phiên đọc thử Google Books: link canary để gửi sự kiện, mã phiên và ma trận QR (mỗi phần tử là một hàng,
 * "1" là ô tối) để vẽ lên lớp phủ nhìn thấy được.
 */
public record ExternalPreviewResponse(String url, Instant expiresAt, String tokenSuffix, String watermarkText,
                                      String fileName, String fingerprint, List<String> qrRows) {
}
