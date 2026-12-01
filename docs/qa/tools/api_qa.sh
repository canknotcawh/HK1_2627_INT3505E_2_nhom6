#!/usr/bin/env bash
# Kiểm thử toàn bộ 75 operation của LMS API trên backend thật (PostgreSQL + SMTP giả).
#
# Chuẩn bị: DB dev sạch (chưa có qa.*@lms.local), backend ở $BASE, SMTP giả ở cổng 1025.
# Kết quả: $QA_RESULTS (mặc định /tmp/qa-results.tsv) — mỗi dòng một assertion.
#
# Biến môi trường: BASE, QA_RESULTS, QA_LATENCY, DB_HOST/DB_PORT/DB_NAME/DB_USER/DB_PASSWORD.
set -uo pipefail

TOOLS="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
BASE=${BASE:-http://127.0.0.1:8080}
RES=${QA_RESULTS:-/tmp/qa-results.tsv}
LAT=${QA_LATENCY:-/tmp/qa-latency.txt}
BODY_FILE=/tmp/qa-body
HEAD_FILE=/tmp/qa-head
J='Content-Type: application/json'
PSQL=(psql -qtA -h "${DB_HOST:-127.0.0.1}" -p "${DB_PORT:-5432}" -U "${DB_USER:-lms}" -d "${DB_NAME:-lms}")
export PGPASSWORD="${DB_PASSWORD:-lms}"
STATUS=""; BODY=""
: > "$RES"; : > "$LAT"

phase() { echo; echo "=== $* ==="; printf '# %s\n' "$*" >> "$RES"; }

verdict() { # kết quả name expected actual note
  printf '%s\t%s\t%s\t%s\t%s\n' "$1" "$2" "$3" "$4" "$(tr '\t\n\r' '   ' <<<"$5" | cut -c1-220)" >> "$RES"
  [[ $1 == FAIL ]] && echo "[FAIL] $2 -> $4 (want $3) $(tr '\n' ' ' <<<"$5" | cut -c1-160)"
  return 0
}

record() { # name expected [actual] [note]
  local name=$1 expect=$2 actual=${3:-$STATUS} note=${4:-$BODY} v=PASS
  [[ "$actual" == "$expect" ]] || v=FAIL
  verdict "$v" "$name" "$expect" "$actual" "$note"
}

checkj() { # name expected jqfilter wanted
  local got v=PASS; got=$(jq -r "$3" <<<"$BODY" 2>/dev/null)
  [[ "$STATUS" == "$2" && "$got" == "$4" ]] || v=FAIL
  [[ $v == PASS ]] && verdict PASS "$1" "$2" "$STATUS" "$3=$got" \
                   || verdict FAIL "$1" "$2" "$STATUS" "$3=$got (want $4)"
}

info() { # name [note]
  printf 'INFO\t%s\t-\t%s\t%s\n' "$1" "$STATUS" "$(tr '\t\n\r' '   ' <<<"${2:-$BODY}")" >> "$RES"
}

req() { # method path [token] [json]
  local args=(-sS -o "$BODY_FILE" -w '%{http_code}' -X "$1" "$BASE$2")
  [[ -n ${3:-} ]] && args+=(-H "Authorization: Bearer $3")
  [[ -n ${4:-} ]] && args+=(-H "$J" --data "$4")
  STATUS=$(curl "${args[@]}" 2>/dev/null) || STATUS=000
  BODY=$(cat "$BODY_FILE")
}

upload() { # path token kind file contenttype
  STATUS=$(curl -sS -o "$BODY_FILE" -w '%{http_code}' -X POST "$BASE$1" \
    -H "Authorization: Bearer $2" -F "kind=$3" -F "file=@$4;type=$5" 2>/dev/null) || STATUS=000
  BODY=$(cat "$BODY_FILE")
}

field() { jq -r "${1:-.}" <<<"$BODY" 2>/dev/null; }
head_of() { grep -i "^$1:" "$HEAD_FILE" | tr -d '\r' | cut -d' ' -f2-; }
head_code() { awk 'NR==1{print $2}' "$HEAD_FILE"; }

python3 "$TOOLS/qa_helpers.py" pdf /tmp/qa.pdf 2 >/dev/null
printf 'not a real pdf\n' > /tmp/bad.pdf
printf 'plain text\n' > /tmp/qa.txt

##############################################################################
phase "P1 — catalog công khai, OpenAPI, CORS, auth guard"

req GET "/api/v1/public/books?page=0&size=5"; record "GET /api/v1/public/books" 200
req GET "/api/v1/public/books?q=QA&category=QA%20Cat%20A&availability=available&page=0&size=5"
record "GET /api/v1/public/books (q+category+availability)" 200
req GET "/api/v1/public/books/categories"; record "GET /api/v1/public/books/categories" 200
req GET "/api/v1/public/books/00000000-0000-0000-0000-000000000000"
record "GET /api/v1/public/books/{bookId} (unknown)" 404
req GET "/api/v1/public/books/00000000-0000-0000-0000-000000000000/reviews"
record "GET /api/v1/public/books/{bookId}/reviews (unknown)" 404
req GET "/api/v1/public/books/00000000-0000-0000-0000-000000000000/reviews/stats"
record "GET /api/v1/public/books/{bookId}/reviews/stats (unknown)" 404
req GET "/v3/api-docs"; record "GET /v3/api-docs" 200; cp "$BODY_FILE" /tmp/openapi.json
record "GET /swagger-ui.html" 302 "$(curl -s -o /dev/null -w '%{http_code}' "$BASE/swagger-ui.html")"
req GET "/api/v1/users/me"; record "GET /api/v1/users/me (no token)" 401
req GET "/api/v1/admin/users" "garbage.token.value"; record "GET /api/v1/admin/users (invalid token)" 401
req GET "/api/v1/admin/users"; record "GET /api/v1/admin/users (no token)" 401

cors=$(curl -s -D "$HEAD_FILE" -o /dev/null -w '%{http_code}' -X OPTIONS "$BASE/api/v1/users/me" \
  -H "Origin: http://localhost:5173" -H "Access-Control-Request-Method: GET" \
  -H "Access-Control-Request-Headers: authorization")
acao=$(head_of access-control-allow-origin)
[[ $cors == 200 && $acao == "http://localhost:5173" ]] && v=PASS || v=FAIL
verdict "$v" "CORS preflight /api/v1/users/me (localhost:5173)" 200 "$cors" "acao=$acao"
STATUS=$(curl -s -o /dev/null -w '%{http_code}' -X OPTIONS "$BASE/api/v1/users/me" \
  -H "Origin: http://evil.example" -H "Access-Control-Request-Method: GET")
info "CORS preflight từ origin lạ (mong đợi 403)" "status=$STATUS"

##############################################################################
phase "P2 — đăng ký, OTP, đăng nhập, refresh/logout, reset mật khẩu"

reg() { req POST "/api/v1/public/auth/register" "" "{\"email\":\"$1\",\"password\":\"$2\",\"fullName\":\"$3\"}"; }
login_as() { req POST "/api/v1/public/auth/login" "" "{\"email\":\"$1\",\"password\":\"$2\"}"; }
otp() { python3 "$TOOLS/qa_helpers.py" otp; }

reg qa.admin@lms.local 'Admin@12345' 'QA Admin'; record "POST /api/v1/public/auth/register (admin)" 200
reg qa.admin@lms.local 'Admin@12345' 'QA Admin'; record "POST /api/v1/public/auth/register (email trùng)" 409
reg qa.bad@lms.local 'weak' 'Bad Password'; record "POST /api/v1/public/auth/register (mật khẩu yếu)" 400
reg not-an-email 'User@12345' 'Bad'; record "POST /api/v1/public/auth/register (email sai)" 400

login_as qa.admin@lms.local 'Admin@12345'
record "POST /api/v1/public/auth/login (chưa xác thực email)" 403
req POST "/api/v1/public/auth/email-verification/resend" "" '{"email":"qa.admin@lms.local"}'
record "POST /api/v1/public/auth/email-verification/resend" 200
req POST "/api/v1/public/auth/email-verification/confirm" "" '{"email":"qa.admin@lms.local","code":"000000"}'
record "POST /api/v1/public/auth/email-verification/confirm (mã sai)" 400
admin_otp=$(otp)
req POST "/api/v1/public/auth/email-verification/confirm" "" "{\"email\":\"qa.admin@lms.local\",\"code\":\"$admin_otp\"}"
record "POST /api/v1/public/auth/email-verification/confirm (mã đúng)" 200
req POST "/api/v1/public/auth/email-verification/confirm" "" "{\"email\":\"qa.admin@lms.local\",\"code\":\"$admin_otp\"}"
record "POST /api/v1/public/auth/email-verification/confirm (dùng lại mã)" 400
checkj "POST /api/v1/public/auth/email-verification/confirm (dùng lại mã -> cùng mã lỗi)" 400 '.code' EMAIL_VERIFICATION_INVALID

login_as qa.admin@lms.local 'Admin@12345'
checkj "POST /api/v1/public/auth/login (admin)" 200 '.user.role' USER
ADMIN_ID=$(field .user.id)
login_as qa.admin@lms.local 'wrong-pass'
record "POST /api/v1/public/auth/login (sai mật khẩu)" 401
req POST "/api/v1/public/auth/login" "" '{"email":"","password":""}'
record "POST /api/v1/public/auth/login (body rỗng)" 400

for pair in "qa.user1@lms.local|User1@12345|QA User One" "qa.user2@lms.local|User2@12345|QA User Two" "qa.user3@lms.local|User3@12345|QA User Three"; do
  IFS='|' read -r em pw fn <<<"$pair"
  reg "$em" "$pw" "$fn"; record "POST /api/v1/public/auth/register ($em)" 200
  req POST "/api/v1/public/auth/email-verification/confirm" "" "{\"email\":\"$em\",\"code\":\"$(otp)\"}"
  record "POST /api/v1/public/auth/email-verification/confirm ($em)" 200
done

login_as qa.user1@lms.local 'User1@12345'
checkj "POST /api/v1/public/auth/login (user1)" 200 '.user.role' USER
U1=$(field .accessToken); U1_ID=$(field .user.id)
login_as qa.user2@lms.local 'User2@12345'; U2=$(field .accessToken); U2_ID=$(field .user.id)
login_as qa.user3@lms.local 'User3@12345'; U3=$(field .accessToken)
u3_refresh=$(field .refreshToken)

req POST "/api/v1/public/auth/refresh" "" "{\"refreshToken\":\"$u3_refresh\"}"
record "POST /api/v1/public/auth/refresh" 200
new_u3_refresh=$(field .refreshToken)
req POST "/api/v1/public/auth/refresh" "" "{\"refreshToken\":\"$u3_refresh\"}"
record "POST /api/v1/public/auth/refresh (refresh token đã xoay)" 401
req POST "/api/v1/public/auth/logout" "" "{\"refreshToken\":\"$new_u3_refresh\"}"
record "POST /api/v1/public/auth/logout" 204
req POST "/api/v1/public/auth/refresh" "" "{\"refreshToken\":\"$new_u3_refresh\"}"
record "POST /api/v1/public/auth/refresh (sau logout)" 401
req POST "/api/v1/public/auth/google" "" '{"idToken":"not-a-google-token"}'
record "POST /api/v1/public/auth/google (idToken rác)" 401

req POST "/api/v1/public/auth/password-reset/request" "" '{"email":"qa.user3@lms.local"}'
record "POST /api/v1/public/auth/password-reset/request" 200
req POST "/api/v1/public/auth/password-reset/request" "" '{"email":"nobody@lms.local"}'
record "POST /api/v1/public/auth/password-reset/request (email không tồn tại)" 200
reset=$(python3 "$TOOLS/qa_helpers.py" reset)
req POST "/api/v1/public/auth/password-reset/confirm" "" "{\"token\":\"$reset\",\"newPassword\":\"User3New@12345\"}"
record "POST /api/v1/public/auth/password-reset/confirm" 200
req POST "/api/v1/public/auth/password-reset/confirm" "" "{\"token\":\"$reset\",\"newPassword\":\"User3New@12345\"}"
checkj "POST /api/v1/public/auth/password-reset/confirm (token dùng lại)" 400 '.code' EMAIL_VERIFICATION_INVALID
login_as qa.user3@lms.local 'User3New@12345'
checkj "POST /api/v1/public/auth/login (mật khẩu mới sau reset)" 200 '.user.email' qa.user3@lms.local
U3=$(field .accessToken)

##############################################################################
phase "P3 — cấp quyền ADMIN và kiểm tra 403 với token USER"

"${PSQL[@]}" -c "update app_user set role='ADMIN' where email='qa.admin@lms.local'" >/dev/null
login_as qa.admin@lms.local 'Admin@12345'
checkj "POST /api/v1/public/auth/login (admin sau khi cấp quyền)" 200 '.user.role' ADMIN
ADMIN=$(field .accessToken)

req GET "/api/v1/admin/users" "$U2"; record "GET /api/v1/admin/users (token USER)" 403
req GET "/api/v1/admin/stats/overview" "$U1"; record "GET /api/v1/admin/stats/overview (token USER)" 403
req GET "/api/v1/users/me" "$U1"; checkj "GET /api/v1/users/me" 200 '.email' qa.user1@lms.local

##############################################################################
phase "P4 — sách, thể loại, file PDF"

req GET "/api/v1/admin/books?page=0&size=5" "$ADMIN"; record "GET /api/v1/admin/books" 200
req POST "/api/v1/admin/books" "$ADMIN" '{"title":"QA Clean Code","totalCopies":3,"language":"vi","pageCount":120,"categories":["QA Cat A"]}'
checkj "POST /api/v1/admin/books" 201 '.title' 'QA Clean Code'
B1=$(field .id)
req POST "/api/v1/admin/books" "$ADMIN" '{"title":"QA Design Patterns","totalCopies":1,"categories":["QA Cat B"]}'
B2=$(field .id); record "POST /api/v1/admin/books (sách 2)" 201
req POST "/api/v1/admin/books" "$ADMIN" '{"title":"QA Sách Không Thể Loại","totalCopies":2}'
B3=$(field .id); record "POST /api/v1/admin/books (sách 3, không thể loại)" 201
req POST "/api/v1/admin/books" "$ADMIN" '{"title":"","totalCopies":1}'
record "POST /api/v1/admin/books (thiếu title)" 400
req POST "/api/v1/admin/books" "$ADMIN" '{"title":"QA Invalid Copies","totalCopies":-1}'
record "POST /api/v1/admin/books (totalCopies âm)" 400

req GET "/api/v1/public/books/$B1"; checkj "GET /api/v1/public/books/{bookId}" 200 '.title' 'QA Clean Code'
req GET "/api/v1/public/books?q=Clean&page=0&size=5"; record "GET /api/v1/public/books?q=Clean" 200
req GET "/api/v1/public/books?category=QA%20Cat%20A"; record "GET /api/v1/public/books?category=QA Cat A" 200

req PUT "/api/v1/admin/books/$B1" "$ADMIN" '{"title":"QA Clean Code (sửa)","totalCopies":3,"categories":["QA Cat A"]}'
checkj "PUT /api/v1/admin/books/{bookId}" 200 '.title' 'QA Clean Code (sửa)'
req PUT "/api/v1/admin/books/00000000-0000-0000-0000-000000000000" "$ADMIN" '{"title":"X","totalCopies":1}'
record "PUT /api/v1/admin/books/{bookId} (không tồn tại)" 404
req PATCH "/api/v1/admin/books/$B1/copies" "$ADMIN" '{"totalCopies":4,"availableCopies":4}'
checkj "PATCH /api/v1/admin/books/{bookId}/copies" 200 '.totalCopies' 4
req POST "/api/v1/admin/books/$B3/retire" "$ADMIN"
checkj "POST /api/v1/admin/books/{bookId}/retire" 200 '.status' RETIRED
req POST "/api/v1/admin/books/$B3/activate" "$ADMIN"
checkj "POST /api/v1/admin/books/{bookId}/activate" 200 '.status' ACTIVE

req GET "/api/v1/admin/categories" "$ADMIN"; record "GET /api/v1/admin/categories" 200
req POST "/api/v1/admin/categories" "$ADMIN" '{"name":"QA Cat Merge"}'
C1=$(field .id); record "POST /api/v1/admin/categories" 201
req POST "/api/v1/admin/categories" "$ADMIN" '{"name":"QA Cat Merge"}'
record "POST /api/v1/admin/categories (trùng tên)" 409
req POST "/api/v1/admin/categories" "$ADMIN" '{"name":"QA Cat Source"}'
C2=$(field .id); record "POST /api/v1/admin/categories (nguồn để gộp)" 201
req PUT "/api/v1/admin/categories/$C2" "$ADMIN" '{"name":"QA Cat Renamed"}'
checkj "PUT /api/v1/admin/categories/{id}" 200 '.name' 'QA Cat Renamed'
req POST "/api/v1/admin/categories/$C2/merge" "$ADMIN" "{\"targetId\":\"$C1\"}"
record "POST /api/v1/admin/categories/{id}/merge" 200
req POST "/api/v1/admin/categories" "$ADMIN" '{"name":"QA Cat Empty"}'
C3=$(field .id); record "POST /api/v1/admin/categories (rỗng để xoá)" 201
req DELETE "/api/v1/admin/categories/$C3" "$ADMIN"; record "DELETE /api/v1/admin/categories/{id}" 204
req DELETE "/api/v1/admin/categories/00000000-0000-0000-0000-000000000000" "$ADMIN"
record "DELETE /api/v1/admin/categories/{id} (không tồn tại)" 404

upload "/api/v1/admin/books/$B1/files" "$ADMIN" FULL /tmp/qa.pdf application/pdf
record "POST /api/v1/admin/books/{bookId}/files (FULL)" 201
F1=$(field .id)
upload "/api/v1/admin/books/$B1/files" "$ADMIN" PREVIEW /tmp/qa.pdf application/pdf
record "POST /api/v1/admin/books/{bookId}/files (PREVIEW)" 201
upload "/api/v1/admin/books/$B2/files" "$ADMIN" FULL /tmp/qa.pdf application/pdf
record "POST /api/v1/admin/books/{bookId}/files (sách 2, FULL)" 201
F2=$(field .id)
upload "/api/v1/admin/books/$B2/files" "$ADMIN" PREVIEW /tmp/qa.pdf application/pdf
record "POST /api/v1/admin/books/{bookId}/files (sách 2, PREVIEW)" 201
upload "/api/v1/admin/books/$B3/files" "$ADMIN" FULL /tmp/qa.pdf application/pdf
record "POST /api/v1/admin/books/{bookId}/files (sách 3, chỉ FULL)" 201
upload "/api/v1/admin/books/$B1/files" "$ADMIN" FULL /tmp/qa.txt text/plain
record "POST /api/v1/admin/books/{bookId}/files (sai content-type)" 415
upload "/api/v1/admin/books/$B1/files" "$ADMIN" FULL /tmp/bad.pdf application/pdf
record "POST /api/v1/admin/books/{bookId}/files (file không phải PDF hợp lệ)" 422
req GET "/api/v1/admin/books/$B1/files" "$ADMIN"
checkj "GET /api/v1/admin/books/{bookId}/files" 200 '. | length' 2
curl -s -D "$HEAD_FILE" -o /tmp/qa-file "$BASE/api/v1/admin/books/$B1/files/$F1/content" -H "Authorization: Bearer $ADMIN"
STATUS=$(head_code)
record "GET /api/v1/admin/books/{bookId}/files/{fileId}/content" 200
verdict "$([[ $STATUS == 200 && $(head_of content-type) == application/pdf ]] && echo PASS || echo FAIL)" \
  "file content trả application/pdf" 200 "$STATUS" "bytes=$(stat -c%s /tmp/qa-file)"
req DELETE "/api/v1/admin/books/$B2/files/$F2" "$ADMIN"
record "DELETE /api/v1/admin/books/{bookId}/files/{fileId}" 204

##############################################################################
phase "P5 — mượn/trả/gia hạn và vòng đời khoản mượn phía admin"

req POST "/api/v1/users/me/loans" "$U1" "{\"bookId\":\"$B1\"}"
checkj "POST /api/v1/users/me/loans" 201 '.status' ACTIVE
L1=$(field .id)
req POST "/api/v1/users/me/loans" "$U1" "{\"bookId\":\"$B1\"}"
record "POST /api/v1/users/me/loans (sách đang mượn)" 409
req POST "/api/v1/users/me/loans" "$U1" '{"bookId":"00000000-0000-0000-0000-000000000000"}'
record "POST /api/v1/users/me/loans (sách không tồn tại)" 404
req POST "/api/v1/users/me/loans" "$U1" '{}'
record "POST /api/v1/users/me/loans (thiếu bookId)" 400
req GET "/api/v1/users/me/loans?page=0&size=10" "$U1"; checkj "GET /api/v1/users/me/loans" 200 '.totalElements' 1
req GET "/api/v1/users/me/loans?status=ACTIVE" "$U1"; record "GET /api/v1/users/me/loans?status=ACTIVE" 200
req GET "/api/v1/users/me/loans?status=BOGUS" "$U1"
checkj "GET /api/v1/users/me/loans (status sai -> ApiError)" 400 '.code' VALIDATION_FAILED
checkj "GET /api/v1/users/me/loans (status sai -> fieldErrors)" 400 '.fieldErrors.status' 'invalid value'
req POST "/api/v1/users/me/loans/$L1/renew" "$U1"; checkj "POST /api/v1/users/me/loans/{loanId}/renew" 200 '.status' ACTIVE
req POST "/api/v1/users/me/loans/$L1/return" "$U2"
record "POST /api/v1/users/me/loans/{loanId}/return (khoản mượn của người khác)" 404
req POST "/api/v1/users/me/loans/$L1/return" "$U1"
checkj "POST /api/v1/users/me/loans/{loanId}/return" 200 '.status' PENDING_RETURN
req POST "/api/v1/users/me/loans/$L1/renew" "$U1"
record "POST /api/v1/users/me/loans/{loanId}/renew (đang chờ trả)" 409

req GET "/api/v1/admin/loans?page=0&size=5" "$ADMIN"; record "GET /api/v1/admin/loans" 200
req GET "/api/v1/admin/loans/$L1" "$ADMIN"; checkj "GET /api/v1/admin/loans/{loanId}" 200 '.status' PENDING_RETURN
req GET "/api/v1/admin/users/$U1_ID/loans" "$ADMIN"; record "GET /api/v1/admin/users/{userId}/loans" 200
req GET "/api/v1/admin/loans/00000000-0000-0000-0000-000000000000" "$ADMIN"
record "GET /api/v1/admin/loans/{loanId} (không tồn tại)" 404
req POST "/api/v1/admin/loans/$L1/reject-return" "$ADMIN"
checkj "POST /api/v1/admin/loans/{loanId}/reject-return" 200 '.status' ACTIVE
req POST "/api/v1/admin/loans/$L1/return" "$ADMIN"
checkj "POST /api/v1/admin/loans/{loanId}/return" 200 '.status' RETURNED
req POST "/api/v1/admin/loans/$L1/return" "$ADMIN"
record "POST /api/v1/admin/loans/{loanId}/return (đã trả)" 409

req POST "/api/v1/users/me/loans" "$U1" "{\"bookId\":\"$B2\"}"
L2=$(field .id); record "POST /api/v1/users/me/loans (sách 2)" 201
req POST "/api/v1/admin/loans/$L2/lost" "$ADMIN"
checkj "POST /api/v1/admin/loans/{loanId}/lost" 200 '.status' LOST
req POST "/api/v1/admin/loans/$L2/recover" "$ADMIN"
checkj "POST /api/v1/admin/loans/{loanId}/recover" 200 '.status' RETURNED
req POST "/api/v1/admin/loans/mark-overdue" "$ADMIN"
checkj "POST /api/v1/admin/loans/mark-overdue" 200 '.updated' 0

##############################################################################
phase "P6 — đánh giá sách"

req GET "/api/v1/books/$B1/reviews/eligibility" "$U1"
checkj "GET /api/v1/books/{bookId}/reviews/eligibility" 200 '.eligible' true
req POST "/api/v1/books/$B1/reviews" "$U1" '{"rating":5,"comment":"QA review rất hay"}'
checkj "POST /api/v1/books/{bookId}/reviews" 201 '.rating' 5
R1=$(field .id)
req POST "/api/v1/books/$B1/reviews" "$U1" '{"rating":4}'
record "POST /api/v1/books/{bookId}/reviews (đã đánh giá)" 409
req POST "/api/v1/books/$B1/reviews" "$U2" '{"rating":6}'
record "POST /api/v1/books/{bookId}/reviews (rating ngoài 1..5)" 400
req GET "/api/v1/books/$B1/reviews/me" "$U1"; checkj "GET /api/v1/books/{bookId}/reviews/me" 200 '.id' "$R1"
req GET "/api/v1/books/$B2/reviews/me" "$U1"; record "GET /api/v1/books/{bookId}/reviews/me (chưa có)" 404
req PUT "/api/v1/reviews/$R1" "$U1" '{"rating":4,"comment":"QA review đã sửa"}'
checkj "PUT /api/v1/reviews/{reviewId}" 200 '.rating' 4
req PUT "/api/v1/reviews/$R1" "$U2" '{"rating":5}'
record "PUT /api/v1/reviews/{reviewId} (không phải tác giả)" 403
req GET "/api/v1/users/me/reviews" "$U1"; checkj "GET /api/v1/users/me/reviews" 200 '.totalElements' 1
req GET "/api/v1/public/books/$B1/reviews?page=0&size=10"
checkj "GET /api/v1/public/books/{bookId}/reviews" 200 '.totalElements' 1
req GET "/api/v1/public/books/$B1/reviews/stats"
checkj "GET /api/v1/public/books/{bookId}/reviews/stats" 200 '.totalReviews' 1
req GET "/api/v1/admin/reviews?page=0&size=10" "$ADMIN"
checkj "GET /api/v1/admin/reviews" 200 '.totalElements' 1
req PATCH "/api/v1/admin/reviews/$R1/hide" "$ADMIN"; record "PATCH /api/v1/admin/reviews/{reviewId}/hide" 200
req GET "/api/v1/public/books/$B1/reviews"
checkj "GET /api/v1/public/books/{bookId}/reviews (sau khi ẩn)" 200 '.totalElements' 0
req PATCH "/api/v1/admin/reviews/$R1/restore" "$ADMIN"; record "PATCH /api/v1/admin/reviews/{reviewId}/restore" 200
req PATCH "/api/v1/admin/reviews/00000000-0000-0000-0000-000000000000/hide" "$ADMIN"
record "PATCH /api/v1/admin/reviews/{reviewId}/hide (không tồn tại)" 404
req DELETE "/api/v1/reviews/$R1" "$U2"; record "DELETE /api/v1/reviews/{reviewId} (không phải tác giả)" 403
req DELETE "/api/v1/admin/reviews/$R1" "$ADMIN"; record "DELETE /api/v1/admin/reviews/{reviewId}" 204
req POST "/api/v1/books/$B1/reviews" "$U1" '{"rating":5,"comment":"QA review lần hai"}'
checkj "POST /api/v1/books/{bookId}/reviews (tạo lại sau khi admin xoá)" 201 '.rating' 5
R2=$(field .id)
req GET "/api/v1/books/$B1/reviews/me" "$U1"
checkj "GET /api/v1/books/{bookId}/reviews/me (sau khi tạo lại)" 200 '.id' "$R2"
req DELETE "/api/v1/reviews/$R2" "$U1"; record "DELETE /api/v1/reviews/{reviewId} (tác giả tự xoá)" 204

##############################################################################
phase "P7 — reading access, canary token, stream PDF, audit, thu hồi"

req GET "/api/v1/users/me/books/$B3/reading-access" "$U1"
checkj "GET /api/v1/users/me/books/{bookId}/reading-access" 200 '.canRead' false
req POST "/api/v1/users/me/books/$B3/access" "$U1" '{"purpose":"READ"}'
record "POST /api/v1/users/me/books/{bookId}/access (chưa mượn)" 403
req POST "/api/v1/users/me/books/$B3/access" "$U1" '{"purpose":"PREVIEW"}'
record "POST /api/v1/users/me/books/{bookId}/access (sách không có bản xem trước)" 409
req POST "/api/v1/users/me/books/$B3/access" "$U1" '{"purpose":"BOGUS"}'
record "POST /api/v1/users/me/books/{bookId}/access (purpose sai)" 400
req POST "/api/v1/users/me/books/00000000-0000-0000-0000-000000000000/access" "$U1" '{"purpose":"PREVIEW"}'
record "POST /api/v1/users/me/books/{bookId}/access (sách không tồn tại)" 404

req POST "/api/v1/users/me/loans" "$U1" "{\"bookId\":\"$B1\"}"
L3=$(field .id); record "POST /api/v1/users/me/loans (mượn lại sách 1 để đọc)" 201
req GET "/api/v1/users/me/books/$B1/reading-access" "$U1"
checkj "GET /api/v1/users/me/books/{bookId}/reading-access (có khoản mượn)" 200 '.canRead' true
req POST "/api/v1/users/me/books/$B1/access" "$U1" '{"purpose":"READ"}'
record "POST /api/v1/users/me/books/{bookId}/access (READ)" 200
TPATH=$(field .url); RAW=${TPATH##*/}
req GET "$TPATH"; record "GET /api/v1/reader/files/{token}" 200

curl -s -D "$HEAD_FILE" -o /tmp/qa-stream "$BASE$TPATH"
st=$(head_code); ctype=$(head_of content-type); cache=$(head_of cache-control)
len=$(head_of content-length); xopt=$(head_of x-content-type-options); bytes=$(stat -c%s /tmp/qa-stream)
[[ $st == 200 && $ctype == application/pdf && $bytes == "$len" && $cache == private,* && $xopt == nosniff ]] \
  && v=PASS || v=FAIL
verdict "$v" "reader stream headers (application/pdf, private no-store, nosniff)" 200 "$st" \
  "bytes=$bytes len=$len cache=$cache"

curl -s -D "$HEAD_FILE" -o /tmp/qa-range -H "Range: bytes=0-9" "$BASE$TPATH"
rst=$(head_code); crange=$(head_of content-range); rbytes=$(stat -c%s /tmp/qa-range)
[[ $rst == 206 && $rbytes == 10 ]] && v=PASS || v=FAIL
verdict "$v" "GET /api/v1/reader/files/{token} (Range bytes=0-9)" 206 "$rst" "$crange bytes=$rbytes"

req POST "/api/v1/users/me/books/$B1/access" "$U1" '{"purpose":"PREVIEW"}'
TPATH2=$(field .url); record "POST /api/v1/users/me/books/{bookId}/access (PREVIEW)" 200

req GET "/api/v1/reader/files/cnr_0000000000000000000000"
record "GET /api/v1/reader/files/{token} (token lạ)" 404
req POST "/api/v1/reader/files/$RAW/events?event=OPEN&detail=mo%20sach"
record "POST /api/v1/reader/files/{token}/events (OPEN)" 204
req POST "/api/v1/reader/files/$RAW/events?event=SUSPICIOUS"
record "POST /api/v1/reader/files/{token}/events (SUSPICIOUS)" 204
req POST "/api/v1/reader/files/$RAW/events?event=BOGUS"
record "POST /api/v1/reader/files/{token}/events (event sai)" 400
req POST "/api/v1/reader/files/$RAW/events"
record "POST /api/v1/reader/files/{token}/events (thiếu event)" 400

req GET "/api/v1/admin/canary-tokens?page=0&size=10" "$ADMIN"; record "GET /api/v1/admin/canary-tokens" 200
req GET "/api/v1/admin/canary-tokens?status=ACTIVE&bookId=$B1" "$ADMIN"
record "GET /api/v1/admin/canary-tokens?status=ACTIVE" 200
req GET "/api/v1/admin/canary-tokens/groups?page=0&size=10" "$ADMIN"
record "GET /api/v1/admin/canary-tokens/groups" 200
req GET "/api/v1/admin/canary-tokens?bookId=$B1" "$ADMIN"
TID=$(field '.content[0].id')
req GET "/api/v1/admin/canary-tokens/$TID" "$ADMIN"; record "GET /api/v1/admin/canary-tokens/{tokenId}" 200
req GET "/api/v1/admin/canary-tokens/lookup?value=cnr_0000000000000000000000" "$ADMIN"
record "GET /api/v1/admin/canary-tokens/lookup (không khớp)" 200
req GET "/api/v1/admin/canary-tokens/lookup?value=$RAW" "$ADMIN"
checkj "GET /api/v1/admin/canary-tokens/lookup (token đầy đủ)" 200 '.matched' true
TOKEN_ID=$(field '.tokens[0].id')
req GET "/api/v1/admin/canary-tokens/$TOKEN_ID/accesses" "$ADMIN"
checkj "GET /api/v1/admin/canary-tokens/{tokenId}/accesses" 200 '(.totalElements >= 1)' true
req GET "/api/v1/admin/canary-tokens/$TOKEN_ID/events" "$ADMIN"
checkj "GET /api/v1/admin/canary-tokens/{tokenId}/events" 200 '(.totalElements >= 2)' true
req GET "/api/v1/admin/canary-tokens/lookup?value=abc" "$ADMIN"
record "GET /api/v1/admin/canary-tokens/lookup (chuỗi quá ngắn)" 400
req GET "/api/v1/admin/canary-tokens/lookup" "$ADMIN"
checkj "GET /api/v1/admin/canary-tokens/lookup (thiếu value -> ApiError)" 400 '.fieldErrors.value' 'is required'
req POST "/api/v1/admin/canary-tokens/$TOKEN_ID/revoke" "$ADMIN" '{"reason":"ADMIN"}'
checkj "POST /api/v1/admin/canary-tokens/{tokenId}/revoke" 200 '.summary.status' REVOKED
req GET "$TPATH"; record "GET /api/v1/reader/files/{token} (sau thu hồi)" 410
req POST "/api/v1/admin/canary-tokens/revoke-for-user" "$ADMIN" "{\"userId\":\"$U1_ID\"}"
record "POST /api/v1/admin/canary-tokens/revoke-for-user" 200
req GET "$TPATH2"; record "GET /api/v1/reader/files/{token} (thu hồi theo user)" 410
req GET "/api/v1/admin/canary-tokens/00000000-0000-0000-0000-000000000000" "$ADMIN"
record "GET /api/v1/admin/canary-tokens/{tokenId} (không tồn tại)" 404

limit_hit=0
for i in $(seq 1 14); do
  req POST "/api/v1/users/me/books/$B1/access" "$U1" '{"purpose":"PREVIEW"}'
  [[ $STATUS == 429 ]] && { limit_hit=$i; break; }
done
[[ $limit_hit -gt 0 ]] && v=PASS || v=FAIL
verdict "$v" "POST .../access rate limit (10/phút) -> 429" 429 "$STATUS" "lần thứ $limit_hit / 14"

##############################################################################
phase "P8 — sự kiện bảo mật"

req POST "/api/v1/security-events" "$U1" "{\"eventType\":\"DEVTOOLS_DETECTED\",\"severity\":\"HIGH\",\"pageUrl\":\"http://localhost:5173/read/$B1\",\"bookId\":\"$B1\",\"bookTitle\":\"QA Clean Code\",\"details\":\"qa: mở devtools\"}"
checkj "POST /api/v1/security-events" 202 '.eventType' DEVTOOLS_DETECTED
req POST "/api/v1/security-events" "$U1" '{"eventType":"BOGUS","severity":"HIGH"}'
record "POST /api/v1/security-events (eventType sai)" 400
req POST "/api/v1/security-events" "$U1" '{"severity":"HIGH"}'
record "POST /api/v1/security-events (thiếu eventType)" 400
req GET "/api/v1/admin/security-events?page=0&size=10" "$ADMIN"
record "GET /api/v1/admin/security-events" 200
req GET "/api/v1/admin/security-events?severity=HIGH&eventType=DEVTOOLS_DETECTED" "$ADMIN"
record "GET /api/v1/admin/security-events?severity&eventType" 200
req GET "/api/v1/admin/security-events?severity=BOGUS" "$ADMIN"
checkj "GET /api/v1/admin/security-events (severity sai -> ApiError)" 400 '.code' VALIDATION_FAILED

##############################################################################
phase "P9 — quản trị người dùng, thống kê"

req GET "/api/v1/admin/users?page=0&size=10" "$ADMIN"; record "GET /api/v1/admin/users" 200
req GET "/api/v1/admin/users?q=qa.user&role=USER&status=ACTIVE" "$ADMIN"
record "GET /api/v1/admin/users?q&role&status" 200
req GET "/api/v1/admin/users/$U2_ID" "$ADMIN"; checkj "GET /api/v1/admin/users/{userId}" 200 '.id' "$U2_ID"
req GET "/api/v1/admin/users/00000000-0000-0000-0000-000000000000" "$ADMIN"
record "GET /api/v1/admin/users/{userId} (không tồn tại)" 404
req POST "/api/v1/admin/users/$ADMIN_ID/suspend" "$ADMIN"
record "POST /api/v1/admin/users/{userId}/suspend (tự khoá)" 422
req POST "/api/v1/admin/users/$ADMIN_ID/demote" "$ADMIN"
record "POST /api/v1/admin/users/{userId}/demote (tự hạ quyền)" 422
req POST "/api/v1/admin/users/$U2_ID/suspend" "$ADMIN"
checkj "POST /api/v1/admin/users/{userId}/suspend" 200 '.status' SUSPENDED
req GET "/api/v1/users/me" "$U2"; info "GET /api/v1/users/me bằng token của tài khoản đang bị khoá"
login_as qa.user2@lms.local 'User2@12345'
record "POST /api/v1/public/auth/login (tài khoản bị khoá)" 403
req POST "/api/v1/admin/users/$U2_ID/reactivate" "$ADMIN"
checkj "POST /api/v1/admin/users/{userId}/reactivate" 200 '.status' ACTIVE
req POST "/api/v1/admin/users/$U2_ID/promote" "$ADMIN"
checkj "POST /api/v1/admin/users/{userId}/promote" 200 '.role' ADMIN
req POST "/api/v1/admin/users/$U2_ID/demote" "$ADMIN"
checkj "POST /api/v1/admin/users/{userId}/demote" 200 '.role' USER
req GET "/api/v1/admin/stats/overview" "$ADMIN"
checkj "GET /api/v1/admin/stats/overview" 200 '(.totalUsers >= 1)' true

##############################################################################
phase "P10 — hồ sơ, đổi mật khẩu"

req GET "/api/v1/users/me" "$U3"; checkj "GET /api/v1/users/me (user3)" 200 '.email' qa.user3@lms.local
req PATCH "/api/v1/users/me" "$U3" '{"fullName":"QA User Three (sửa)"}'
checkj "PATCH /api/v1/users/me" 200 '.fullName' 'QA User Three (sửa)'
req PATCH "/api/v1/users/me" "$U3" '{"fullName":""}'; record "PATCH /api/v1/users/me (tên rỗng)" 400
req POST "/api/v1/users/me/password" "$U3" '{"currentPassword":"sai-mat-khau","newPassword":"User3New2@12345"}'
record "POST /api/v1/users/me/password (mật khẩu hiện tại sai)" 400
req POST "/api/v1/users/me/password" "$U3" '{"currentPassword":"User3New@12345","newPassword":"User3New2@12345"}'
record "POST /api/v1/users/me/password" 200
login_as qa.user3@lms.local 'User3New2@12345'
checkj "POST /api/v1/public/auth/login (sau đổi mật khẩu)" 200 '.user.email' qa.user3@lms.local

##############################################################################
phase "P11 — độ trễ smoke (3 GET công khai)"

for path in "/api/v1/public/books?page=0&size=20" "/api/v1/public/books/categories" "/api/v1/public/books?q=QA&page=0&size=20"; do
  for i in $(seq 1 10); do curl -s -o /dev/null -w '%{time_total}\n' "$BASE$path"; done \
    | sort -n | awk -v p="$path" '
      {v[NR]=$1*1000; sum+=$1*1000}
      END {printf "p50=%.2f p95=%.2f max=%.2f mean=%.2f  %s\n", v[int(NR*0.5)], v[int((NR*0.95)+0.99)], v[NR], sum/NR, p}' \
    | tee -a "$LAT"
done

##############################################################################
echo
echo "===== SUMMARY ====="
awk -F'\t' '!/^#/ {c[$1]++; n++} END {printf "PASS=%d FAIL=%d INFO=%d (tổng %d dòng)\n", c["PASS"]+0, c["FAIL"]+0, c["INFO"]+0, n}' "$RES"
awk -F'\t' '$1=="FAIL" {print "  FAIL: " $2 " -> " $4 " (want " $3 ")"}' "$RES"
echo "Kết quả chi tiết: $RES"
