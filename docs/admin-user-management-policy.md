# Chính sách quản lý tài khoản (admin)

Tài liệu mô tả hành vi hiện có của hệ thống, không phải kế hoạch.

## Vòng đời tài khoản

- Tài khoản được tạo khi người dùng đăng ký bằng mật khẩu hoặc đăng nhập bằng Google lần đầu. Không có bước duyệt đăng ký.
- Tài khoản không bị xóa. Admin chỉ có thể khóa (`SUSPENDED`) hoặc mở khóa (`ACTIVE`).
- Chỉ tài khoản `ACTIVE` thỏa `UserStatus.canBorrow()`. Khi khóa tài khoản, mọi phiên làm mới (refresh session) của tài khoản đó bị thu hồi ngay.
- Admin đầu tiên được cấp qua cấu hình `app.bootstrap-admin-emails` và yêu cầu email Google đã xác minh.

## Quy tắc quyền admin

- Admin không thể tự khóa hoặc tự hạ quyền chính mình (`CANNOT_SUSPEND_SELF`, `CANNOT_DEMOTE_SELF`).
- Hệ thống luôn giữ ít nhất một admin đang hoạt động: không thể khóa hoặc hạ quyền admin hoạt động cuối cùng (`CANNOT_SUSPEND_LAST_ACTIVE_ADMIN`, `CANNOT_DEMOTE_LAST_ACTIVE_ADMIN`). Admin đã bị khóa không được tính. Các thao tác này khóa bản ghi các admin trong một transaction để hai thao tác đồng thời không cùng loại bỏ admin cuối.
- **Phân cấp Cha–Con cho quyền `ADMIN`** *(không đổi hành vi với tài khoản `USER` thường)*:
  - **Admin gốc (`bootstrap_admin_granted = true`)**: bất khả xâm phạm qua API ứng dụng (`demote`, `suspend`, `reactivate`) bởi bất kỳ ai, kể cả một Admin gốc khác (`403 ADMIN_HIERARCHY_FORBIDDEN`). Muốn thay đổi quyền Admin gốc phải thao tác trực tiếp trên database.
  - **Ghi nhận người cấp quyền (`promoted_by`)**: khi admin `A` nâng quyền tài khoản `USER` lên `ADMIN`, lưu `promoted_by = A.id`. Nếu target vốn đã là `ADMIN`, thao tác nâng quyền giữ nguyên `promoted_by` hiện có.
  - **Quy tắc tổ tiên**: admin không phải gốc chỉ được `demote`, `suspend`, hoặc `reactivate` một `ADMIN` khác (không phải gốc) nếu mình là **tổ tiên** của tài khoản đó theo chuỗi `promoted_by`. Bảng tra cứu tổ tiên nạp **toàn bộ tài khoản có `role = ADMIN` không phân biệt trạng thái** (`ACTIVE` hay `SUSPENDED`), nên nếu một admin trung gian bị khóa tạm thời (`suspend`), chuỗi `promoted_by` và quyền của nhánh con vẫn giữ nguyên.
  - **Hạ quyền admin trung gian (*re-parenting*)**: khi hạ quyền một admin `B` về `USER`, các admin con trực tiếp đang có `promoted_by = B.id` được chuyển lên `B.promoted_by` trước khi `B` bị hạ quyền; đồng thời `B.demoteToUser()` đặt lại `role = USER`, `promoted_by = null`, `bootstrap_admin_granted = false`.
  - Mọi vi phạm phân cấp đều trả về **`403 ADMIN_HIERARCHY_FORBIDDEN`** và ghi audit log mức `INFO` cho các thao tác lên `ADMIN`.
- **Dữ liệu cũ (backfill một lần)**: với các tài khoản admin đã tạo trước khi áp dụng cột `promoted_by`, chạy thủ công script một lần [`docs/sql/backfill-root-admins.sql`](sql/backfill-root-admins.sql) để gán `bootstrap_admin_granted = true` cho các email trong `app.bootstrap-admin-emails` (không chạy trong Flyway vì migration SQL không đọc được cấu hình runtime).
- Mỗi request đều đọc lại tài khoản từ cơ sở dữ liệu (`AppJwtAuthenticationConverter`): tài khoản bị khóa bị từ chối ngay cả khi access token chưa hết hạn, và quyền admin lấy từ cơ sở dữ liệu chứ không từ token nên việc hạ quyền có hiệu lực ngay.
- Quy tắc được áp dụng ở backend (`AdminUserResponse.canManage` tính sẵn từ service); giao diện chỉ vô hiệu hóa nút và hiển thị thông báo tương ứng.

## Chưa có / việc còn mở

- Chưa có nhật ký thao tác (ai khóa/đổi quyền, lúc nào, lý do). Cần bảng audit và migration mới.
- Chưa hiển thị lịch sử mượn sách trong trang chi tiết tài khoản.
