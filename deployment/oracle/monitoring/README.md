# Giám sát Oracle staging

Timer systemd chạy mỗi 15 giây. Bước chuẩn bị dùng Docker CLI trên host
để lấy PID, trạng thái và sự kiện OOM của 9 container đã định danh. Bước
gửi chạy bằng DynamicUser, đọc cgroup v2 và /proc rồi gửi OTLP HTTP tới
127.0.0.1:4318. Không cấp Docker socket cho container. Bộ nhớ làm việc
bằng memory.current trừ inactive_file. CPU container tính theo một lõi,
CPU host tính theo toàn máy. Các container không đặt hạn mức RAM chỉ có số
MiB thực dùng. Thay đổi tên container cần cập nhật NAMES trong collect.py.

Cài từ thư mục này trên Oracle bằng tài khoản quản trị. Dùng file LF.

```bash
sudo install -d /usr/local/lib/lms-infra
sudo install -m644 collect.py /usr/local/lib/lms-infra/
sudo install -m644 lms-infra.service lms-infra.timer /etc/systemd/system/
sudo systemctl daemon-reload
sudo systemctl enable --now lms-infra.timer
sudo systemctl start lms-infra.service
sudo journalctl -u lms-infra.service -n 10
```

JVM và HikariCP xuất số liệu qua Java agent mỗi 30 giây. Cấu hình
../collector.yaml cần được cài tại /srv/lms/deployment/collector.yaml.
Sau khi validate và cập nhật file bind mount tại chỗ, restart riêng
lms-oracle-collector-1.

Để cập nhật dashboard và rule trên SigNoz v6, sao lưu bảng dashboard
và rule trước khi chạy bash install-views.sh. Script sử dụng mẫu LMS Staging
và rule probe của staging, cập nhật trong một transaction theo UUID cố định.
Chạy sudo docker restart signoz-signoz-0 để nạp lại quy tắc rồi kiểm tra
log đánh giá sau hai phút. Việc này làm gián đoạn ngắn giao diện SigNoz.

Rule được đánh giá mỗi phút. OOM dùng sự kiện Docker trong 60 giây và
bộ đếm oom_kill. Nếu container không có Docker healthcheck, trạng thái
phản ánh tiến trình đang chạy. Rule dùng notification policy của SigNoz.
Cần cấu hình kênh và chính sách nếu muốn thông báo ngoài SigNoz.
