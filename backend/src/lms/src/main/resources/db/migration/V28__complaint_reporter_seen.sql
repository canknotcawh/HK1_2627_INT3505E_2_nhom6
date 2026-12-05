-- Độc giả đã đăng nhập thấy kết quả khiếu nại ngay trong app; reporter_seen_at rỗng nghĩa là kết quả chưa được xem.
ALTER TABLE complaint ADD COLUMN reporter_seen_at TIMESTAMPTZ;
