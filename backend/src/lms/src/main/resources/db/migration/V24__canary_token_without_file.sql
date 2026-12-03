-- Bản đọc thử của Google Books không có file PDF trong hệ thống, nhưng vẫn cần canary token
-- để ghi dòng thời gian hành vi và in mã nhìn thấy lên lớp phủ.
ALTER TABLE canary_token ALTER COLUMN file_id DROP NOT NULL;
