-- Du lieu gia bo sung (CHI DUNG LOCAL/DEV): nhieu doc gia, nhieu sach, muon/tra, danh gia, khieu nai.
-- Chay:  docker compose -f backend/src/lms/docker-compose.yml exec -T postgres psql -U lms -d lms -v ON_ERROR_STOP=1 < dev/seed-more-demo.sql
-- Chay lai duoc nhieu lan (xoa du lieu cu cua nick @demo.lms.local roi tao lai; moc thoi gian tinh tu luc chay).
-- Bo sung cho dev/seed-leak-demo.sql (nick @seed.lms.local, 1 sach). Bo nay: 24 doc gia tren 6 sach, moi sach co 1 anh ro gia
-- dinh chup luc T = 2 gio truoc o trang 5; nguoi "dang nghi" moi sach khac nhau de thu nhieu tinh huong xep hang:
--   An Inconvenient Truth ........ nguoi diem cao nhat cung xem trang 5 sat luc chup (nhat quan)
--   Silent Spring ................ nguoi hanh vi nang nhat KHONG xem trang 5, nguoi xem trang 5 chi hanh vi nhe (mau thuan)
--   Bioinformatics ............... nhieu nguoi hanh vi trung binh gan nhau (kho phan xu)
--   Evolution and the Theory of Games  chi toan nguoi "sach" (khong ai dang nghi)
--   Giao trinh Kiem thu Phan mem . 1 tai khoan bi tam khoa + 1 nguoi doc tu nhieu IP
--   Access the Power of Your Higher Self  nguoi muon qua han + hanh vi nang
-- Tat ca nick co mat khau trong (khong dang nhap duoc), email dang demo-<ten>@demo.lms.local.

BEGIN;

DO $seed$
DECLARE
    t0      timestamptz := now() - interval '2 hours';   -- thoi diem anh ro duoc chup
    titles  text[] := ARRAY['An Inconvenient Truth', 'Silent Spring', 'Bioinformatics', 'Evolution and the Theory of Games',
                            'Giáo trình Kiểm thử Phần mềm', 'Access the Power of Your Higher Self'];
    books   uuid[] := ARRAY[]::uuid[];
    b       uuid;
    n       int;
    r       record;
    uid     uuid;
    tid     uuid;
BEGIN
    FOR n IN 1..array_length(titles, 1) LOOP
        SELECT id INTO b FROM book WHERE title = titles[n] ORDER BY id LIMIT 1;
        IF b IS NULL THEN
            RAISE EXCEPTION 'Khong thay sach "%" trong DB; sua mang titles theo sach co that.', titles[n];
        END IF;
        books := books || b;
    END LOOP;

    -- Don du lieu cu cua nick demo
    DELETE FROM complaint WHERE reporter_email LIKE '%@demo.lms.local';
    DELETE FROM security_event_log WHERE user_email LIKE '%@demo.lms.local';
    DELETE FROM canary_reading_event WHERE token_id IN (
        SELECT id FROM canary_token WHERE user_id IN (SELECT id FROM app_user WHERE email LIKE '%@demo.lms.local'));
    DELETE FROM canary_token WHERE user_id IN (SELECT id FROM app_user WHERE email LIKE '%@demo.lms.local');
    DELETE FROM book_review WHERE user_id IN (SELECT id FROM app_user WHERE email LIKE '%@demo.lms.local');
    DELETE FROM loan WHERE user_id IN (SELECT id FROM app_user WHERE email LIKE '%@demo.lms.local');
    DELETE FROM app_user WHERE email LIKE '%@demo.lms.local';

    -- 24 doc gia
    FOR r IN SELECT * FROM (VALUES
        ('anh',    'Nguyễn Tuấn Anh',  'ACTIVE'), ('bao',   'Trần Gia Bảo',    'ACTIVE'), ('chi',   'Lê Linh Chi',     'ACTIVE'),
        ('duc',    'Phạm Minh Đức',    'ACTIVE'), ('giao',  'Vũ Quỳnh Giao',   'ACTIVE'), ('hieu',  'Đặng Trung Hiếu', 'ACTIVE'),
        ('khanh',  'Bùi Ngọc Khánh',   'ACTIVE'), ('long',  'Hoàng Bảo Long',  'ACTIVE'), ('mai',   'Ngô Thanh Mai',   'ACTIVE'),
        ('nam',    'Đỗ Hoài Nam',      'ACTIVE'), ('oanh',  'Phan Kim Oanh',   'ACTIVE'), ('quan',  'Lý Hồng Quân',    'ACTIVE'),
        ('son',    'Trịnh Thái Sơn',   'ACTIVE'), ('thao',  'Võ Phương Thảo',  'ACTIVE'), ('uyen',  'Đinh Tú Uyên',    'ACTIVE'),
        ('viet',   'Mai Quốc Việt',    'ACTIVE'), ('xuan',  'Tạ Thu Xuân',     'ACTIVE'), ('yen',   'Dương Hải Yến',   'ACTIVE'),
        ('bich',   'Lâm Ngọc Bích',    'ACTIVE'), ('cat',   'Châu Minh Cát',   'ACTIVE'), ('dieu',  'Kiều Thu Diệu',   'ACTIVE'),
        ('em2',    'Hà Đức Em',        'ACTIVE'), ('phat',  'Tô Tấn Phát',     'SUSPENDED'), ('quyen', 'Ông Bảo Quyên',   'ACTIVE')
    ) AS x(slug, full_name, status) LOOP
        INSERT INTO app_user (id, email, full_name, role, status, email_verified)
        VALUES (md5('demo-user-' || r.slug)::uuid, 'demo-' || r.slug || '@demo.lms.local', r.full_name, 'USER', r.status, true);
    END LOOP;

    -- Ke hoach doc: (nguoi, so thu tu sach, muc hanh vi 0..3, trang da xem, gio truoc luc chup khi mo, so IP)
    CREATE TEMP TABLE _plan (slug text, book_idx int, lvl int, pages text, hours_before numeric, ips int) ON COMMIT DROP;
    INSERT INTO _plan VALUES
      -- sach 1 An Inconvenient Truth: nhat quan (anh = nguoi diem cao nhat, xem trang 5 sat luc chup)
      ('anh',   1, 3, 'p:4,5,6',            0.4, 2), ('bao',   1, 1, 'p:1,2',   3,   1), ('chi',  1, 0, 'p:1,2,3', 6,   1),
      ('duc',   1, 1, 'p:5,6',              30,  1), ('giao',  1, 0, NULL,      50,  1),
      -- sach 2 Silent Spring: mau thuan (hieu nang nhat khong xem trang 5; khanh xem trang 5 nhung nhe)
      ('hieu',  2, 3, 'p:20,21,22',         26,  3), ('khanh', 2, 1, 'p:5,6',   0.5, 1), ('long', 2, 2, 'p:8,9', 2.5, 2),
      ('mai',   2, 0, 'p:1,2,3,4',          8,   1), ('nam',   2, 0, NULL,      70,  1),
      -- sach 3 Bioinformatics: nhieu nguoi trung binh gan nhau
      ('oanh',  3, 2, 'p:5,6',              1,   1), ('quan',  3, 2, 'p:4,5',   1.5, 2), ('son',  3, 2, 'p:5',   0.8, 1),
      ('thao',  3, 1, 'p:2,3',              5,   1), ('uyen',  3, 1, 'p:5,6,7', 12,  1),
      -- sach 4 Evolution and the Theory of Games: toan nguoi sach
      ('viet',  4, 0, 'p:1,2,3',            4,   1), ('xuan',  4, 0, 'p:5',     1,   1), ('yen',  4, 1, 'p:5,6',  1.2, 1),
      ('bich',  4, 0, NULL,                 20,  1), ('cat',   4, 0, 'p:9,10',  40,  1),
      -- sach 5 Giao trinh Kiem thu: tai khoan bi khoa + doc nhieu IP
      ('phat',  5, 3, 'p:5,6,7,8',          0.6, 3), ('dieu',  5, 1, 'p:3',     9,   4), ('em2',  5, 0, 'p:1,2',  15,  1),
      ('quyen', 5, 0, 'p:5',                2.2, 1),
      -- sach 6 Access the Power: muon qua han + hanh vi nang
      ('quyen', 6, 3, 'p:5,6',              0.7, 2), ('dieu',  6, 2, 'p:4,5',   1.1, 1), ('cat',  6, 0, 'p:1',     30,  1);

    -- Token PREVIEW cho moi dong ke hoach
    FOR r IN SELECT * FROM _plan LOOP
        INSERT INTO canary_token (id, token_hash, token_prefix, book_id, user_id, purpose, issued_at, expires_at,
                                  access_count, created_ip_address)
        VALUES (md5('demo-token-' || r.slug || '-' || r.book_idx)::uuid,
                md5('demo-hash-' || r.slug || '-' || r.book_idx),
                'cnr_' || substr(md5('demo-prefix-' || r.slug || '-' || r.book_idx), 1, 6),
                books[r.book_idx], md5('demo-user-' || r.slug)::uuid, 'PREVIEW',
                t0 - make_interval(hours => (r.hours_before + 1)::int), t0 + interval '5 hours', 2 + r.lvl,
                '10.1.' || r.book_idx || '.' || (10 + length(r.slug)));
    END LOOP;

    -- Su kien doc theo muc hanh vi
    CREATE TEMP TABLE _ev (slug text, book_idx int, ev text, detail text, ip text, at timestamptz) ON COMMIT DROP;
    FOR r IN SELECT * FROM _plan LOOP
        DECLARE
            start_at timestamptz := t0 - make_interval(secs => (r.hours_before * 3600)::int);
        BEGIN
            -- ip thu i cua nguoi nay: 198.51.<hash>.<i>
            INSERT INTO _ev VALUES (r.slug, r.book_idx, 'OPEN', 'Google Books preview', '198.51.' || (length(r.slug) * 7 + r.book_idx) || '.1', start_at);
            IF r.pages IS NOT NULL THEN
                INSERT INTO _ev VALUES (r.slug, r.book_idx, 'PAGE_VIEW', r.pages, '198.51.' || (length(r.slug) * 7 + r.book_idx) || '.1', start_at + interval '3 minutes');
            END IF;
            IF r.lvl >= 1 THEN
                INSERT INTO _ev VALUES (r.slug, r.book_idx, 'SUSPICIOUS', 'right-click', '198.51.' || (length(r.slug) * 7 + r.book_idx) || '.1', start_at + interval '5 minutes');
            END IF;
            IF r.lvl >= 2 THEN
                INSERT INTO _ev SELECT r.slug, r.book_idx, 'SUSPICIOUS', (ARRAY['copy-shortcut','select-all-shortcut'])[1 + i % 2],
                       '198.51.' || (length(r.slug) * 7 + r.book_idx) || '.' || (1 + i % GREATEST(r.ips, 1)), start_at + make_interval(mins => 6 + i)
                FROM generate_series(0, 2) AS i;
            END IF;
            IF r.lvl >= 3 THEN
                INSERT INTO _ev SELECT r.slug, r.book_idx, 'SUSPICIOUS', (ARRAY['screenshot-key','print-shortcut','save-shortcut'])[1 + i % 3],
                       '198.51.' || (length(r.slug) * 7 + r.book_idx) || '.' || (1 + i % GREATEST(r.ips, 1)), start_at + make_interval(mins => 10 + i)
                FROM generate_series(0, 6) AS i;
            END IF;
            -- nhieu IP: them cac lan mo tu IP khac
            IF r.ips > 1 THEN
                INSERT INTO _ev SELECT r.slug, r.book_idx, 'OPEN', 'Google Books preview',
                       '198.51.' || (length(r.slug) * 7 + r.book_idx) || '.' || (1 + i), start_at + make_interval(mins => 20 * i)
                FROM generate_series(1, r.ips - 1) AS i;
            END IF;
            INSERT INTO _ev VALUES (r.slug, r.book_idx, 'CLOSE', NULL, '198.51.' || (length(r.slug) * 7 + r.book_idx) || '.1', start_at + interval '40 minutes');
        END;
    END LOOP;

    INSERT INTO canary_reading_event (token_id, event, detail, ip_address, occurred_at)
    SELECT md5('demo-token-' || slug || '-' || book_idx)::uuid, ev, detail, ip, at FROM _ev;

    -- Su kien an ninh cho nguoi hanh vi nang (lvl >= 2: DevTools, lvl 3: sua lop ma)
    INSERT INTO security_event_log (id, user_id, user_email, event_type, severity, page_url, book_id, book_title, details, ip_address, created_at)
    SELECT gen_random_uuid(), md5('demo-user-' || p.slug)::uuid, 'demo-' || p.slug || '@demo.lms.local', e.event_type, e.severity,
           '/books/' || books[p.book_idx], books[p.book_idx], titles[p.book_idx], e.details,
           '198.51.' || (length(p.slug) * 7 + p.book_idx) || '.1',
           t0 - make_interval(secs => (p.hours_before * 3600)::int) + make_interval(mins => e.min_after)
    FROM _plan p
    JOIN LATERAL (VALUES
        (1, 'PREVIEW_FOCUS_LOST', 'LOW',    'Window blur outside preview iframe', 8),
        (2, 'DEVTOOLS_DETECTED',  'HIGH',   'Phat hien DevTools mo',              9),
        (3, 'WATERMARK_TAMPERED', 'HIGH',   'Lop ma hien thi bi sua',            12),
        (3, 'DEVTOOLS_DETECTED',  'HIGH',   'Phat hien DevTools mo',             13),
        (3, 'SHORTCUT_BLOCKED',   'MEDIUM', 'Blocked shortcut: F12',             14)
    ) AS e(min_lvl, event_type, severity, details, min_after) ON p.lvl >= e.min_lvl;

    -- Muon/tra: nhieu trang thai (quyen muon qua han sach 6)
    INSERT INTO loan (id, borrowed_at, due_at, renewed_count, returned_at, status, book_id, user_id) VALUES
      (md5('demo-loan-1')::uuid, now() - interval '5 days',  now() + interval '9 days',  0, NULL,                  'ACTIVE',         books[1], md5('demo-user-anh')::uuid),
      (md5('demo-loan-2')::uuid, now() - interval '20 days', now() - interval '6 days',  1, NULL,                  'OVERDUE',        books[6], md5('demo-user-quyen')::uuid),
      (md5('demo-loan-3')::uuid, now() - interval '12 days', now() + interval '2 days',  0, NULL,                  'PENDING_RETURN', books[2], md5('demo-user-khanh')::uuid),
      (md5('demo-loan-4')::uuid, now() - interval '30 days', now() - interval '16 days', 0, now() - interval '17 days', 'RETURNED',   books[3], md5('demo-user-oanh')::uuid),
      (md5('demo-loan-5')::uuid, now() - interval '3 days',  now() + interval '11 days', 0, NULL,                  'ACTIVE',         books[4], md5('demo-user-viet')::uuid),
      (md5('demo-loan-6')::uuid, now() - interval '40 days', now() - interval '26 days', 0, NULL,                  'LOST',           books[5], md5('demo-user-em2')::uuid),
      (md5('demo-loan-7')::uuid, now() - interval '8 days',  now() + interval '6 days',  0, NULL,                  'ACTIVE',         books[3], md5('demo-user-thao')::uuid),
      (md5('demo-loan-8')::uuid, now() - interval '15 days', now() - interval '1 day',   0, NULL,                  'OVERDUE',        books[2], md5('demo-user-hieu')::uuid);

    -- Danh gia
    INSERT INTO book_review (id, book_id, user_id, rating, comment, status, created_at, updated_at)
    SELECT md5('demo-review-' || slug || '-' || bidx)::uuid, books[bidx], md5('demo-user-' || slug)::uuid, rating, comment, status,
           now() - make_interval(days => days_ago), now() - make_interval(days => days_ago)
    FROM (VALUES
        ('anh',   1, 5, 'Sách rất dễ hiểu, hình minh họa đẹp.',                   'VISIBLE',         2),
        ('bao',   1, 4, 'Nội dung tốt nhưng hơi ngắn.',                           'VISIBLE',         5),
        ('chi',   1, 3, 'Bình thường, cần thêm số liệu cập nhật.',               'VISIBLE',         9),
        ('khanh', 2, 5, 'Một tác phẩm kinh điển.',                                'VISIBLE',         4),
        ('mai',   2, 4, 'Văn phong cuốn hút.',                                    'VISIBLE',         7),
        ('long',  2, 2, 'Bản scan hơi mờ ở vài trang.',                           'VISIBLE',         3),
        ('oanh',  3, 4, 'Phù hợp để nhập môn tin sinh học.',                      'VISIBLE',         6),
        ('quan',  3, 5, 'Giải thích thuật toán rõ ràng.',                         'VISIBLE',         1),
        ('son',   3, 1, 'Spam quảng cáo http://example.com/khuyen-mai',           'HIDDEN_BY_ADMIN', 8),
        ('viet',  4, 5, 'Lý thuyết trò chơi trình bày xuất sắc.',                 'VISIBLE',         10),
        ('yen',   4, 3, 'Hơi nặng toán với người mới.',                           'VISIBLE',         12),
        ('dieu',  5, 4, 'Ví dụ kiểm thử thực tế, dễ áp dụng.',                    'VISIBLE',         2),
        ('quyen', 6, 3, 'Đọc được, một số chương lặp ý.',                         'VISIBLE',         14),
        ('cat',   6, 2, 'Không hợp với mình.',                                    'VISIBLE',         20)
    ) AS v(slug, bidx, rating, comment, status, days_ago);

    -- Khieu nai (bao cao ro ri): nhieu ly do va trang thai, anh 1x1 de thu giao dien
    INSERT INTO complaint (id, code, reporter_user_id, reporter_email, reporter_name, reason, book_id, source_url, description,
                           image, image_type, status, admin_response, resolved_by, resolved_at, created_at)
    SELECT md5('demo-complaint-' || code)::uuid, code, md5('demo-user-' || slug)::uuid, 'demo-' || slug || '@demo.lms.local', name, reason,
           books[bidx], url, descr, decode('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==', 'base64'),
           'image/png', status, response, CASE WHEN status <> 'PENDING' THEN (SELECT id FROM app_user WHERE role = 'ADMIN' ORDER BY created_at LIMIT 1) END,
           CASE WHEN status <> 'PENDING' THEN now() - make_interval(hours => hours_ago - 1) END, now() - make_interval(hours => hours_ago)
    FROM (VALUES
        ('KN-DEMO0001', 'mai',   'Trần Gia Bảo',    'SOCIAL_SHARE',   1, 'https://zalo.example/group/abc',   'Thấy ảnh trang 5 được đăng trong nhóm Zalo.',      'PENDING',   NULL, 3),
        ('KN-DEMO0002', 'chi',   'Lê Linh Chi',     'FOUND_ONLINE',   2, 'https://docs.example.org/silent',  'Cả chương 2 bị đăng trên một blog.',               'PENDING',   NULL, 8),
        ('KN-DEMO0003', 'viet',  'Mai Quốc Việt',   'SOLD_COPY',      4, 'https://shop.example/pdf-games',   'Có người rao bán file PDF của sách này.',          'PENDING',   NULL, 20),
        ('KN-DEMO0004', 'oanh',  'Phan Kim Oanh',   'WATERMARK_SEEN', 3, NULL,                               'Ảnh có chữ watermark của thư viện.',               'CONFIRMED', 'Đã truy vết được phiên đọc và xử lý tài khoản liên quan. Cảm ơn bạn.', 50),
        ('KN-DEMO0005', 'cat',   'Châu Minh Cát',   'OTHER',          6, NULL,                               'Nghi ngờ nhưng không rõ nguồn.',                   'DISMISSED', 'Chưa đủ cơ sở để xác nhận rò rỉ. Nếu có thêm ảnh, hãy gửi lại.',         72)
    ) AS c(code, slug, name, reason, bidx, url, descr, status, response, hours_ago);
END
$seed$;

COMMIT;

-- Tom tat vua tao
SELECT b.title, count(DISTINCT t.user_id) AS readers, count(e.id) AS reading_events
FROM canary_token t JOIN book b ON b.id = t.book_id JOIN app_user u ON u.id = t.user_id
LEFT JOIN canary_reading_event e ON e.token_id = t.id
WHERE u.email LIKE '%@demo.lms.local' GROUP BY b.title ORDER BY b.title;
SELECT (SELECT count(*) FROM app_user WHERE email LIKE '%@demo.lms.local') AS users,
       (SELECT count(*) FROM loan l JOIN app_user u ON u.id = l.user_id WHERE u.email LIKE '%@demo.lms.local') AS loans,
       (SELECT count(*) FROM book_review r JOIN app_user u ON u.id = r.user_id WHERE u.email LIKE '%@demo.lms.local') AS reviews,
       (SELECT count(*) FROM complaint WHERE reporter_email LIKE '%@demo.lms.local') AS complaints;
