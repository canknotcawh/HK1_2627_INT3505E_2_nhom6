package com.soa.gr6.lms.service;

import com.soa.gr6.lms.dto.ComplaintRequest;
import com.soa.gr6.lms.dto.ComplaintResolveRequest;
import com.soa.gr6.lms.dto.ComplaintResponse;
import com.soa.gr6.lms.dto.ComplaintStatusResponse;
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

/** Luồng khiếu nại: độc giả gửi công khai, admin duyệt hoặc từ chối kèm phản hồi, độc giả nhận kết quả qua email. */
@Service
public class ComplaintService {

    static final int PAGE_SIZE = 20;
    private static final Logger log = LoggerFactory.getLogger(ComplaintService.class);
    private static final SecureRandom RANDOM = new SecureRandom();
    // Bỏ các ký tự dễ nhầm (0/O, 1/I) để độc giả đọc mã qua điện thoại hay chép tay không sai
    private static final String CODE_ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";

    private static final String SELECT = """
            SELECT c.id, c.code, c.user_id, c.email, c.full_name, c.kind, c.message, c.status, c.admin_response,
                   r.email AS resolved_by_email, c.resolved_at, c.reactivated, c.created_at,
                   COALESCE(u.status = 'SUSPENDED', FALSE) AS account_suspended
            FROM complaint c
            LEFT JOIN app_user r ON r.id = c.resolved_by
            LEFT JOIN app_user u ON u.id = c.user_id
            """;

    private final JdbcTemplate jdbc;
    private final AdminUserService adminUsers;
    private final JavaMailSender mailSender;
    private final String fromAddress;
    private final String mainWebUrl;

    public ComplaintService(JdbcTemplate jdbc, AdminUserService adminUsers, JavaMailSender mailSender,
                            @Value("${app.mail.from:no-reply@lms.local}") String fromAddress,
                            @Value("${app.frontend.main-url:http://localhost:5173}") String mainWebUrl) {
        this.jdbc = jdbc;
        this.adminUsers = adminUsers;
        this.mailSender = mailSender;
        this.fromAddress = fromAddress;
        this.mainWebUrl = mainWebUrl;
    }

    /** Mỗi email chỉ có một khiếu nại đang chờ để tránh gửi dồn; trả về mã tra cứu. */
    @Transactional
    public String submit(ComplaintRequest request) {
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        Integer pending = jdbc.queryForObject(
                "SELECT count(*) FROM complaint WHERE lower(email) = ? AND status = 'PENDING'", Integer.class, email);
        if (pending != null && pending > 0) {
            throw new ApiException(ErrorCode.COMPLAINT_ALREADY_PENDING);
        }
        String code = newCode();
        jdbc.update("""
                INSERT INTO complaint (id, code, user_id, email, full_name, kind, message)
                VALUES (?, ?, (SELECT id FROM app_user WHERE lower(email) = ?), ?, ?, ?, ?)
                """, UUID.randomUUID(), code, email, email, request.fullName().trim(), request.kind().name(),
                request.message().trim());
        return code;
    }

    /** Tra cứu bằng mã và email; sai một trong hai đều là "không tìm thấy" để không lộ mã của người khác. */
    public ComplaintStatusResponse status(String code, String email) {
        return jdbc.query("""
                SELECT code, status, admin_response, created_at, resolved_at FROM complaint
                WHERE code = ? AND lower(email) = ?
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

    public ComplaintResponse get(UUID id) {
        return jdbc.query(SELECT + "WHERE c.id = ?", ROW, id).stream().findFirst()
                .orElseThrow(() -> new ApiException(ErrorCode.COMPLAINT_NOT_FOUND));
    }

    /**
     * Admin quyết định. Chấp thuận kèm mở khóa chỉ làm khi tài khoản đang bị tạm khóa; token đã thu hồi không khôi phục
     * lại được, độc giả sẽ mượn và đọc lại để nhận token mới.
     */
    @Transactional
    public ComplaintResponse resolve(UUID id, UUID adminId, ComplaintResolveRequest request) {
        ComplaintResponse complaint = jdbc.query(SELECT + "WHERE c.id = ? FOR UPDATE OF c", ROW, id).stream()
                .findFirst().orElseThrow(() -> new ApiException(ErrorCode.COMPLAINT_NOT_FOUND));
        if (!"PENDING".equals(complaint.status())) {
            throw new ApiException(ErrorCode.COMPLAINT_ALREADY_RESOLVED);
        }
        boolean approved = request.decision() == ComplaintResolveRequest.Decision.APPROVED;
        boolean reactivate = approved && request.reactivate() && complaint.userId() != null && complaint.accountSuspended();
        if (reactivate) {
            adminUsers.reactivateUser(complaint.userId());
        }
        jdbc.update("""
                UPDATE complaint SET status = ?, admin_response = ?, resolved_by = ?, resolved_at = ?, reactivated = ?
                WHERE id = ?
                """, request.decision().name(), request.response().trim(), adminId, Timestamp.from(Instant.now()),
                reactivate, id);
        ComplaintResponse resolved = get(id);
        sendResult(resolved);
        return resolved;
    }

    private void sendResult(ComplaintResponse c) {
        boolean approved = "APPROVED".equals(c.status());
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(fromAddress);
        message.setTo(c.email());
        message.setSubject((approved ? "Khiếu nại được chấp thuận " : "Khiếu nại bị từ chối ") + c.code());
        message.setText("Chào " + c.fullName() + ",\n\nKhiếu nại " + c.code() + " của bạn đã được xem xét: "
                + (approved ? "được chấp thuận" : "bị từ chối") + ".\n"
                + (c.reactivated() ? "Tài khoản của bạn đã được mở khóa, bạn có thể đăng nhập lại.\n" : "")
                + "\nPhản hồi của quản trị viên:\n" + c.adminResponse()
                + "\n\nTra cứu lại tại: " + mainWebUrl + "/complaint?code=" + c.code());
        try {
            mailSender.send(message);
        } catch (MailException e) {
            // Kết quả đã lưu; chỉ ghi log, không lộ địa chỉ email
            log.error("Complaint result email delivery failed for {}", c.code());
        }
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
            rs.getObject("id", UUID.class), rs.getString("code"), rs.getObject("user_id", UUID.class),
            rs.getString("email"), rs.getString("full_name"), rs.getString("kind"), rs.getString("message"),
            rs.getString("status"), rs.getString("admin_response"), rs.getString("resolved_by_email"),
            instant(rs.getTimestamp("resolved_at")), rs.getBoolean("reactivated"), rs.getBoolean("account_suspended"),
            instant(rs.getTimestamp("created_at")));
}
