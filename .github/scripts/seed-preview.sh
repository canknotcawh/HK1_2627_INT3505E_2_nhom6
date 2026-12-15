#!/usr/bin/env bash
set -euo pipefail

login=$(jq -cn --arg email "$1" --arg password "$2" '{email: $email, password: $password}')
token=$(curl -fsS -H 'Content-Type: application/json' -d "$login" "$E2E_API_URL/api/v1/public/auth/login" | jq -er .accessToken)
echo "::add-mask::$token" >&2
auth="Authorization: Bearer $token"
book=$(curl -fsS -H "$auth" -H 'Content-Type: application/json' \
  -d '{"title":"Giáo trình kiểm thử phần mềm","pageCount":2,"totalCopies":1,"language":"vi"}' \
  "$E2E_API_URL/api/v1/admin/books" | jq -er .id)
curl -fsS -H "$auth" -F kind=PREVIEW \
  -F 'file=@backend/src/lms/samples/giao-trinh-kiem-thu-phan-mem.pdf;type=application/pdf' \
  "$E2E_API_URL/api/v1/admin/books/$book/files" > /dev/null
echo "$book"
