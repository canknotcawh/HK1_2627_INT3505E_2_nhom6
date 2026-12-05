-- Du lieu gia de thu xep hang nghi van ro ri (CHI DUNG LOCAL/DEV).
-- Chay:  docker compose -f backend/src/lms/docker-compose.yml exec -T postgres psql -U lms -d lms -v ON_ERROR_STOP=1 < dev/seed-leak-demo.sql
-- Chay lai duoc nhieu lan: xoa du lieu cu cua cac nick @seed.lms.local roi tao lai, moc thoi gian tinh tu luc chay.
--
-- Kich ban (sach "World Atlas of Great Apes and Their Conservation", anh ro gia dinh chup luc T = 2 gio truoc, trang 3):
--   1. Nhat quan : token cua An (hanh vi nang, da xem trang 3 sat luc chup) -> An cung la nguoi diem cao nhat.
--   2. Mau thuan : token cua Binh (hanh vi nhe, xem trang 3) nhung Cuong (hanh vi rat nang, khong xem trang 3) diem cao hon.
--   3. Nhieu nguoi "sach": Em, Hoa, Khoa, Lan chi mo/dong ban doc, Phuc luot nhanh nhieu trang, Giang doc tu nhieu IP.
-- Tat ca nick co mat khau trong (khong dang nhap duoc), email dang seed-<ten>@seed.lms.local.

BEGIN;

DO $seed$
DECLARE
    v_book  uuid := '8d0c827d-0c20-5393-818a-f7cf79785cc2';
    v_title text;
    t0      timestamptz := now() - interval '2 hours';  -- thoi diem anh ro duoc chup
    r       record;
    uid     uuid;
    tid     uuid;
BEGIN
    SELECT title INTO v_title FROM book WHERE id = v_book;
    IF v_title IS NULL THEN
        RAISE EXCEPTION 'Khong thay sach % trong DB; sua v_book theo sach co that.', v_book;
    END IF;

    -- Don du lieu cu cua nick seed
    DELETE FROM security_event_log WHERE user_email LIKE '%@seed.lms.local';
    DELETE FROM canary_reading_event WHERE token_id IN (
        SELECT id FROM canary_token WHERE user_id IN (SELECT id FROM app_user WHERE email LIKE '%@seed.lms.local'));
    DELETE FROM canary_token WHERE user_id IN (SELECT id FROM app_user WHERE email LIKE '%@seed.lms.local');
    DELETE FROM app_user WHERE email LIKE '%@seed.lms.local';

    -- Nick gia + token PREVIEW cho tung nguoi
    FOR r IN SELECT * FROM (VALUES
        ('an',    'Nguyễn Văn An'),
        ('binh',  'Trần Thị Bình'),
        ('cuong', 'Lê Quốc Cường'),
        ('dung',  'Phạm Minh Dũng'),
        ('em',    'Võ Thị Em'),
        ('phuc',  'Đặng Hữu Phúc'),
        ('giang', 'Hoàng Thu Giang'),
        ('hoa',   'Bùi Thị Hoa'),
        ('khoa',  'Ngô Anh Khoa'),
        ('lan',   'Đỗ Ngọc Lan')
    ) AS x(slug, full_name) LOOP
        uid := md5('seed-user-' || r.slug)::uuid;
        tid := md5('seed-token-' || r.slug)::uuid;
        INSERT INTO app_user (id, email, full_name, role, status, email_verified)
        VALUES (uid, 'seed-' || r.slug || '@seed.lms.local', r.full_name, 'USER', 'ACTIVE', true);
        INSERT INTO canary_token (id, token_hash, token_prefix, book_id, user_id, purpose,
                                  issued_at, expires_at, access_count, created_ip_address)
        VALUES (tid, md5('seed-hash-' || r.slug), 'cnr_' || substr(md5('seed-prefix-' || r.slug), 1, 6),
                v_book, uid, 'PREVIEW', t0 - interval '3 hours', t0 + interval '5 hours', 3, '10.0.0.' || (10 + length(r.slug)));
    END LOOP;

    -- Helper noi bo: them 1 su kien doc cua token
    CREATE TEMP TABLE _ev (slug text, ev text, detail text, ip text, at timestamptz) ON COMMIT DROP;

    -- ---- An: hanh vi nang vua phai, xem trang 3 sat luc chup, 2 IP -------------------------------
    INSERT INTO _ev VALUES
      ('an','OPEN','Google Books preview','203.0.113.11', t0 - interval '40 minutes'),
      ('an','PAGE_VIEW','p:1,2,3,4',   '203.0.113.11', t0 - interval '12 minutes'),
      ('an','SUSPICIOUS','screenshot-key','203.0.113.11', t0 - interval '11 minutes'),
      ('an','SUSPICIOUS','screenshot-key','203.0.113.11', t0 - interval '10 minutes'),
      ('an','SUSPICIOUS','screenshot-key','203.0.113.11', t0 - interval '9 minutes'),
      ('an','SUSPICIOUS','copy-shortcut','203.0.113.12',  t0 - interval '8 minutes'),
      ('an','SUSPICIOUS','right-click','203.0.113.12',    t0 - interval '7 minutes'),
      ('an','CLOSE',NULL,'203.0.113.12', t0 - interval '5 minutes');

    -- ---- Binh: hanh vi nhe, xem trang 3 sat luc chup ----------------------------------------------
    INSERT INTO _ev VALUES
      ('binh','OPEN','Google Books preview','198.51.100.21', t0 - interval '30 minutes'),
      ('binh','PAGE_VIEW','p:2,3','198.51.100.21', t0 - interval '15 minutes'),
      ('binh','SUSPICIOUS','right-click','198.51.100.21', t0 - interval '14 minutes'),
      ('binh','CLOSE',NULL,'198.51.100.21', t0 - interval '3 minutes');

    -- ---- Cuong: hanh vi rat nang, 3 IP, KHONG xem trang 3, hoat dong cach luc chup 1 ngay ---------
    INSERT INTO _ev VALUES
      ('cuong','OPEN','Google Books preview','192.0.2.31', t0 - interval '26 hours'),
      ('cuong','PAGE_VIEW','p:10,11,12,13','192.0.2.31', t0 - interval '25 hours 50 minutes'),
      ('cuong','SUSPICIOUS','screenshot-key','192.0.2.31', t0 - interval '25 hours 40 minutes'),
      ('cuong','SUSPICIOUS','screenshot-key','192.0.2.32', t0 - interval '25 hours 35 minutes'),
      ('cuong','SUSPICIOUS','screenshot-key','192.0.2.32', t0 - interval '25 hours 30 minutes'),
      ('cuong','SUSPICIOUS','print-shortcut','192.0.2.33', t0 - interval '25 hours 20 minutes'),
      ('cuong','SUSPICIOUS','print-shortcut','192.0.2.33', t0 - interval '25 hours 10 minutes'),
      ('cuong','SUSPICIOUS','copy-shortcut','192.0.2.33', t0 - interval '25 hours'),
      ('cuong','SUSPICIOUS','copy-shortcut','192.0.2.33', t0 - interval '24 hours 55 minutes'),
      ('cuong','SUSPICIOUS','copy-shortcut','192.0.2.33', t0 - interval '24 hours 50 minutes'),
      ('cuong','SUSPICIOUS','save-shortcut','192.0.2.33', t0 - interval '24 hours 45 minutes'),
      ('cuong','SUSPICIOUS','save-shortcut','192.0.2.33', t0 - interval '24 hours 40 minutes'),
      ('cuong','CLOSE',NULL,'192.0.2.33', t0 - interval '24 hours 30 minutes');

    -- ---- Dung: vua phai, xem trang 3 nhung 3 ngay truoc ---------------------------------------
    INSERT INTO _ev VALUES
      ('dung','OPEN','Google Books preview','198.51.100.41', t0 - interval '3 days'),
      ('dung','PAGE_VIEW','p:3,4,5','198.51.100.41', t0 - interval '3 days' + interval '2 minutes'),
      ('dung','SUSPICIOUS','copy-shortcut','198.51.100.41', t0 - interval '3 days' + interval '4 minutes'),
      ('dung','SUSPICIOUS','copy-shortcut','198.51.100.41', t0 - interval '3 days' + interval '5 minutes'),
      ('dung','SUSPICIOUS','select-all-shortcut','198.51.100.41', t0 - interval '3 days' + interval '6 minutes'),
      ('dung','SUSPICIOUS','save-shortcut','198.51.100.41', t0 - interval '3 days' + interval '7 minutes'),
      ('dung','CLOSE',NULL,'198.51.100.41', t0 - interval '3 days' + interval '9 minutes');

    -- ---- Em, Hoa, Khoa, Lan: nguoi doc binh thuong -------------------------------------------
    INSERT INTO _ev VALUES
      ('em','OPEN','Google Books preview','203.0.113.51', t0 - interval '5 hours'),
      ('em','PAGE_VIEW','p:1,2,3','203.0.113.51', t0 - interval '4 hours 55 minutes'),
      ('em','CLOSE',NULL,'203.0.113.51', t0 - interval '4 hours 30 minutes'),
      ('hoa','OPEN','Google Books preview','203.0.113.61', t0 - interval '1 day'),
      ('hoa','CLOSE',NULL,'203.0.113.61', t0 - interval '23 hours 40 minutes'),
      ('khoa','OPEN','Google Books preview','203.0.113.71', t0 - interval '2 days'),
      ('khoa','CLOSE',NULL,'203.0.113.71', t0 - interval '2 days' + interval '20 minutes'),
      ('lan','OPEN','Google Books preview','203.0.113.81', t0 - interval '6 days'),
      ('lan','CLOSE',NULL,'203.0.113.81', t0 - interval '6 days' + interval '15 minutes');

    -- ---- Phuc: luot nhanh nhieu trang sat luc chup, khong co hanh vi dang ngo -----------------
    INSERT INTO _ev VALUES
      ('phuc','OPEN','Google Books preview','198.51.100.91', t0 - interval '20 minutes'),
      ('phuc','PAGE_VIEW','p:1,2,3,4,5,6,7,8,9,10', '198.51.100.91', t0 - interval '19 minutes'),
      ('phuc','PAGE_VIEW','p:11,12,13,14,15',       '198.51.100.91', t0 - interval '18 minutes 40 seconds'),
      ('phuc','CLOSE',NULL,'198.51.100.91', t0 - interval '17 minutes');

    -- ---- Giang: doc tu 4 IP khac nhau, chi roi cua so -----------------------------------------
    INSERT INTO _ev VALUES
      ('giang','OPEN','Google Books preview','192.0.2.101', t0 - interval '8 hours'),
      ('giang','OPEN','Google Books preview','192.0.2.102', t0 - interval '7 hours'),
      ('giang','OPEN','Google Books preview','192.0.2.103', t0 - interval '6 hours'),
      ('giang','OPEN','Google Books preview','192.0.2.104', t0 - interval '5 hours'),
      ('giang','CLOSE',NULL,'192.0.2.104', t0 - interval '4 hours 40 minutes');

    INSERT INTO canary_reading_event (token_id, event, detail, ip_address, occurred_at)
    SELECT md5('seed-token-' || slug)::uuid, ev, detail, ip, at FROM _ev;

    -- ---- security_event_log (DevTools, sua lop ma, roi cua so ...) ----------------------------
    INSERT INTO security_event_log (id, user_id, user_email, event_type, severity, page_url, book_id, book_title,
                                    details, ip_address, created_at)
    SELECT gen_random_uuid(), md5('seed-user-' || slug)::uuid, 'seed-' || slug || '@seed.lms.local',
           event_type, severity, '/books/' || v_book, v_book, v_title, details, ip, at
    FROM (VALUES
      -- An: mo DevTools 1 lan
      ('an','DEVTOOLS_DETECTED','HIGH','Phat hien DevTools mo','203.0.113.12', t0 - interval '6 minutes 30 seconds'),
      -- Binh: roi cua so 2 lan
      ('binh','PREVIEW_FOCUS_LOST','LOW','Window blur outside preview iframe','198.51.100.21', t0 - interval '13 minutes'),
      ('binh','PREVIEW_FOCUS_LOST','LOW','Window blur outside preview iframe','198.51.100.21', t0 - interval '9 minutes'),
      -- Cuong: sua lop ma 2 lan, DevTools 2 lan, F12
      ('cuong','WATERMARK_TAMPERED','HIGH','Lop ma hien thi bi sua','192.0.2.32', t0 - interval '25 hours 45 minutes'),
      ('cuong','WATERMARK_TAMPERED','HIGH','Lop ma hien thi bi go','192.0.2.32', t0 - interval '25 hours 25 minutes'),
      ('cuong','DEVTOOLS_DETECTED','HIGH','Phat hien DevTools mo','192.0.2.33', t0 - interval '25 hours 15 minutes'),
      ('cuong','DEVTOOLS_DETECTED','HIGH','Phat hien DevTools mo','192.0.2.33', t0 - interval '25 hours 5 minutes'),
      ('cuong','SHORTCUT_BLOCKED','MEDIUM','Blocked shortcut: F12','192.0.2.33', t0 - interval '24 hours 58 minutes'),
      -- Dung: chuot phai
      ('dung','CONTEXT_MENU_BLOCKED','LOW','Right-click context menu blocked','198.51.100.41', t0 - interval '3 days' + interval '3 minutes'),
      -- Giang: roi cua so 3 lan
      ('giang','PREVIEW_FOCUS_LOST','LOW','Window blur outside preview iframe','192.0.2.101', t0 - interval '7 hours 50 minutes'),
      ('giang','PREVIEW_FOCUS_LOST','LOW','Window blur outside preview iframe','192.0.2.102', t0 - interval '6 hours 50 minutes'),
      ('giang','PREVIEW_FOCUS_LOST','LOW','Window blur outside preview iframe','192.0.2.103', t0 - interval '5 hours 50 minutes')
    ) AS e(slug, event_type, severity, details, ip, at);
END
$seed$;

COMMIT;

-- Tom tat vua tao
SELECT u.email, t.token_prefix AS cnr_code, t.id AS token_id,
       (SELECT count(*) FROM canary_reading_event e WHERE e.token_id = t.id) AS reading_events,
       (SELECT count(*) FROM security_event_log s WHERE s.user_id = u.id) AS security_events
FROM app_user u JOIN canary_token t ON t.user_id = u.id
WHERE u.email LIKE '%@seed.lms.local' ORDER BY u.email;
