package com.soa.gr6.lms.service;

import com.soa.gr6.lms.dto.ComplaintResolveRequest;
import com.soa.gr6.lms.dto.ComplaintResponse;
import com.soa.gr6.lms.dto.ComplaintStatusResponse;
import com.soa.gr6.lms.dto.ComplaintSubmission;
import com.soa.gr6.lms.dto.MyComplaintResponse;
import com.soa.gr6.lms.exception.ApiException;
import com.soa.gr6.lms.exception.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Luồng khiếu nại: độc giả báo "nội dung sách này có vẻ đã bị rò rỉ" kèm ảnh và lý do chọn sẵn; admin truy vết ảnh,
 * xác nhận hoặc bỏ qua kèm phản hồi, độc giả nhận kết quả qua email.
 */
@Service
public class ComplaintService {

    static final int PAGE_SIZE = 20;
    static final int MAX_IMAGE_BYTES = 5 * 1024 * 1024;
    static final int MAX_PENDING_PER_EMAIL = 5;
    private static final Logger log = LoggerFactory.getLogger(ComplaintService.class);
    private static final SecureRandom RANDOM = new SecureRandom();
    // Bỏ các ký tự dễ nhầm (0/O, 1/I) để độc giả đọc mã qua điện thoại hay chép tay không sai
    private static final String CODE_ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";

    private static final String SELECT = """
            SELECT c.id, c.code, c.reporter_user_id, c.reporter_email, c.reporter_name, c.reason, c.book_id,
                   b.title AS book_title, c.source_url, c.description, c.status, c.admin_response,
                   r.email AS resolved_by_email, c.resolved_at, c.created_at
            FROM complaint c
            LEFT JOIN book b ON b.id = c.book_id
            LEFT JOIN app_user r ON r.id = c.resolved_by
            """;

    private final JdbcTemplate jdbc;
    private final JavaMailSender mailSender;
    private final String fromAddress;
    private final String mainWebUrl;

    public ComplaintService(JdbcTemplate jdbc, JavaMailSender mailSender,
                            @Value("${app.mail.from:no-reply@lms.local}") String fromAddress,
                            @Value("${app.frontend.main-url:http://localhost:5173}") String mainWebUrl) {
        this.jdbc = jdbc;
        this.mailSender = mailSender;
        this.fromAddress = fromAddress;
        this.mainWebUrl = mainWebUrl;
    }

    /** Lưu báo cáo; trả về mã tra cứu. Mỗi email chỉ được có tối đa vài báo cáo đang chờ để tránh gửi dồn. */
    @Transactional
    public String submit(ComplaintSubmission in) {
        String imageType = sniffImageType(in.image());
        if (imageType == null) {
            throw new ApiException(ErrorCode.COMPLAINT_IMAGE_INVALID);
        }
        String email = in.email().trim().toLowerCase(Locale.ROOT);
        Integer pending = jdbc.queryForObject(
                "SELECT count(*) FROM complaint WHERE lower(reporter_email) = ? AND status = 'PENDING'",
                Integer.class, email);
        if (pending != null && pending >= MAX_PENDING_PER_EMAIL) {
            throw new ApiException(ErrorCode.COMPLAINT_TOO_MANY_PENDING);
        }
        String code = newCode();
        jdbc.update("""
                INSERT INTO complaint (id, code, reporter_user_id, reporter_email, reporter_name, reason, book_id,
                                       source_url, description, image, image_type)
                VALUES (?, ?, (SELECT id FROM app_user WHERE lower(email) = ?), ?, ?, ?,
                        (SELECT id FROM book WHERE id = ?), ?, ?, ?, ?)
                """, UUID.randomUUID(), code, email, email, in.fullName().trim(), in.reason().name(), in.bookId(),
                blankToNull(in.sourceUrl()), blankToNull(in.description()), in.image(), imageType);
        return code;
    }

    /** Tra cứu bằng mã và email; sai một trong hai đều là "không tìm thấy" để không lộ mã của người khác. */
    public ComplaintStatusResponse status(String code, String email) {
        return jdbc.query("""
                SELECT code, status, admin_response, created_at, resolved_at FROM complaint
                WHERE code = ? AND lower(reporter_email) = ?
                """, (rs, n) -> new ComplaintStatusResponse(rs.getString("code"), rs.getString("status"),
                rs.getString("admin_response"), instant(rs.getTimestamp("created_at")),
                instant(rs.getTimestamp("resolved_at"))),
                code.trim().toUpperCase(Locale.ROOT), email.trim().toLowerCase(Locale.ROOT))
                .stream().findFirst().orElseThrow(() -> new ApiException(ErrorCode.COMPLAINT_NOT_FOUND));
    }

    public Page<ComplaintResponse> list(int page, String status) {
        if (page < 0) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED);
        }
        String where = status == null || status.isBlank() ? "" : "WHERE c.status = ?\n";
        Object[] filter = where.isEmpty() ? new Object[0] : new Object[] {status};
        Long total = jdbc.queryForObject("SELECT count(*) FROM complaint c " + where, Long.class, filter);
        List<Object> args = new ArrayList<>(List.of(filter));
        args.add(PAGE_SIZE);
        args.add((long) page * PAGE_SIZE);
        List<ComplaintResponse> rows = jdbc.query(SELECT + where
                + "ORDER BY (c.status = 'PENDING') DESC, c.created_at DESC, c.id LIMIT ? OFFSET ?", ROW, args.toArray());
        return new PageImpl<>(rows, PageRequest.of(page, PAGE_SIZE), total == null ? 0 : total);
    }

    /** Báo cáo của độc giả đang đăng nhập: khớp theo tài khoản hoặc theo email đã dùng khi gửi (kể cả khi chưa đăng nhập). */
    public List<MyComplaintResponse> mine(UUID userId, String email) {
        return jdbc.query("""
                SELECT c.code, c.reason, b.title AS book_title, c.status, c.admin_response, c.created_at, c.resolved_at,
                       (c.status <> 'PENDING' AND c.reporter_seen_at IS NULL) AS unread
                FROM complaint c LEFT JOIN book b ON b.id = c.book_id
                WHERE c.reporter_user_id = ? OR lower(c.reporter_email) = ?
                ORDER BY c.created_at DESC LIMIT 50
                """, (rs, n) -> new MyComplaintResponse(rs.getString("code"), rs.getString("reason"),
                rs.getString("book_title"), rs.getString("status"), rs.getString("admin_response"),
                instant(rs.getTimestamp("created_at")), instant(rs.getTimestamp("resolved_at")), rs.getBoolean("unread")),
                userId, email.trim().toLowerCase(Locale.ROOT));
    }

    public int unreadCount(UUID userId, String email) {
        Integer count = jdbc.queryForObject("""
                SELECT count(*) FROM complaint
                WHERE (reporter_user_id = ? OR lower(reporter_email) = ?) AND status <> 'PENDING' AND reporter_seen_at IS NULL
                """, Integer.class, userId, email.trim().toLowerCase(Locale.ROOT));
        return count == null ? 0 : count;
    }

    /** Đánh dấu mọi kết quả đã xem (gọi khi độc giả mở danh sách báo cáo của mình). */
    public void markSeen(UUID userId, String email) {
        jdbc.update("""
                UPDATE complaint SET reporter_seen_at = now()
                WHERE (reporter_user_id = ? OR lower(reporter_email) = ?) AND status <> 'PENDING' AND reporter_seen_at IS NULL
                """, userId, email.trim().toLowerCase(Locale.ROOT));
    }

    public ComplaintResponse get(UUID id) {
        return jdbc.query(SELECT + "WHERE c.id = ?", ROW, id).stream().findFirst()
                .orElseThrow(() -> new ApiException(ErrorCode.COMPLAINT_NOT_FOUND));
    }

    /** Ảnh bằng chứng và loại ảnh, để admin xem hoặc đưa thẳng vào trang truy vết. */
    public EvidenceImage image(UUID id) {
        return jdbc.query("SELECT image, image_type FROM complaint WHERE id = ?",
                (rs, n) -> new EvidenceImage(rs.getBytes("image"), rs.getString("image_type")), id)
                .stream().findFirst().orElseThrow(() -> new ApiException(ErrorCode.COMPLAINT_NOT_FOUND));
    }

    public record EvidenceImage(byte[] bytes, String mimeType) {
    }

    @Transactional
    public ComplaintResponse resolve(UUID id, UUID adminId, ComplaintResolveRequest request) {
        ComplaintResponse complaint = jdbc.query(SELECT + "WHERE c.id = ? FOR UPDATE OF c", ROW, id).stream()
                .findFirst().orElseThrow(() -> new ApiException(ErrorCode.COMPLAINT_NOT_FOUND));
        if (!"PENDING".equals(complaint.status())) {
            throw new ApiException(ErrorCode.COMPLAINT_ALREADY_RESOLVED);
        }
        jdbc.update("UPDATE complaint SET status = ?, admin_response = ?, resolved_by = ?, resolved_at = ? WHERE id = ?",
                request.status().name(), request.adminResponse().trim(), adminId, Timestamp.from(Instant.now()), id);
        ComplaintResponse resolved = get(id);
        sendResult(resolved);
        return resolved;
    }

    private void sendResult(ComplaintResponse c) {
        boolean confirmed = "CONFIRMED".equals(c.status());
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(fromAddress);
        message.setTo(c.reporterEmail());
        message.setSubject("Báo cáo rò rỉ " + c.code() + (confirmed ? ": đã được xác nhận" : ": đã được xem xét"));
        message.setText("Chào " + c.reporterName() + ",\n\nCảm ơn bạn đã báo cáo. Báo cáo " + c.code() + " đã được xử lý: "
                + (confirmed ? "chúng tôi xác nhận có vấn đề và đang xử lý" : "chưa đủ cơ sở để xác nhận rò rỉ") + ".\n"
                + "\nPhản hồi của quản trị viên:\n" + c.adminResponse()
                + "\n\nTra cứu lại tại: " + mainWebUrl + "/complaint?code=" + c.code());
        try {
            mailSender.send(message);
        } catch (MailException e) {
            // Kết quả đã lưu; chỉ ghi log, không lộ địa chỉ email
            log.error("Complaint result email delivery failed for {}", c.code());
        }
    }

    /** Nhận dạng ảnh theo byte đầu tệp (không tin Content-Type); null nếu không phải PNG/JPEG/WebP hoặc quá lớn. */
    static String sniffImageType(byte[] data) {
        if (data == null || data.length < 12 || data.length > MAX_IMAGE_BYTES) {
            return null;
        }
        if ((data[0] & 0xFF) == 0x89 && data[1] == 'P' && data[2] == 'N' && data[3] == 'G') {
            return "image/png";
        }
        if ((data[0] & 0xFF) == 0xFF && (data[1] & 0xFF) == 0xD8 && (data[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        if (data[0] == 'R' && data[1] == 'I' && data[2] == 'F' && data[3] == 'F'
                && data[8] == 'W' && data[9] == 'E' && data[10] == 'B' && data[11] == 'P') {
            return "image/webp";
        }
        return null;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private String newCode() {
        for (int attempt = 0; attempt < 5; attempt++) {
            StringBuilder code = new StringBuilder("KN-");
            for (int i = 0; i < 8; i++) {
                code.append(CODE_ALPHABET.charAt(RANDOM.nextInt(CODE_ALPHABET.length())));
            }
            Integer used = jdbc.queryForObject("SELECT count(*) FROM complaint WHERE code = ?", Integer.class,
                    code.toString());
            if (used != null && used == 0) {
                return code.toString();
            }
        }
        throw new ApiException(ErrorCode.RATE_LIMITED);
    }

    private static Instant instant(Timestamp value) {
        return value == null ? null : value.toInstant();
    }

    private static final RowMapper<ComplaintResponse> ROW = (rs, n) -> new ComplaintResponse(
            rs.getObject("id", UUID.class), rs.getString("code"), rs.getObject("reporter_user_id", UUID.class),
            rs.getString("reporter_email"), rs.getString("reporter_name"), rs.getString("reason"),
            rs.getObject("book_id", UUID.class), rs.getString("book_title"), rs.getString("source_url"),
            rs.getString("description"), rs.getString("status"), rs.getString("admin_response"),
            rs.getString("resolved_by_email"), instant(rs.getTimestamp("resolved_at")),
            instant(rs.getTimestamp("created_at")));
}
