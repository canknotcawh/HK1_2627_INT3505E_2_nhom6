# Ma trận coverage endpoint — commit d2287ef

- Tổng operation OpenAPI: 103
- Có request thực tế trong lần audit này (COVERED_LIVE): 31
- Chỉ có tham chiếu trong mã kiểm thử, chưa chạy lại (TEST_REF_ONLY): 42
- Không có bằng chứng request hoặc test (NOT_COVERED): 30

Ghi chú: `TEST_REF_ONLY` chỉ là tham chiếu tĩnh trong mã kiểm thử hiện có; không được tính là đã kiểm thử trong lần chạy này. `COVERED_LIVE` là các request thật đã chạy và lưu trong `live-requests-responses.jsonl`.

| Method | Path | Operation | Trạng thái | Check live | Tham chiếu test |
|---|---|---|---|---|---|
| GET | `/api/v1/admin/books` | `listBooks` | COVERED_LIVE | E10 | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/ControllersWebTest.java`<br>`backend/src/lms/src/test/java/com/soa/gr6/lms/controller/MissingControllerRoutesWebTest.java`<br>`docs/qa/tools/api_qa.sh` |
| POST | `/api/v1/admin/books` | `createBook` | COVERED_LIVE | E08, E09 | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/ControllersWebTest.java`<br>`backend/src/lms/src/test/java/com/soa/gr6/lms/controller/MissingControllerRoutesWebTest.java`<br>`docs/qa/tools/api_qa.sh` |
| PATCH | `/api/v1/admin/books/{bookId}` | `updateStatus` | TEST_REF_ONLY |  | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/ControllersWebTest.java`<br>`docs/qa/tools/api_qa.sh` |
| PUT | `/api/v1/admin/books/{bookId}` | `updateBook` | TEST_REF_ONLY |  | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/ControllersWebTest.java`<br>`docs/qa/tools/api_qa.sh` |
| PATCH | `/api/v1/admin/books/{bookId}/copies` | `updateCopyCounts` | TEST_REF_ONLY |  | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/ControllersWebTest.java`<br>`backend/src/lms/src/test/java/com/soa/gr6/lms/security/SecurityHandlersTest.java`<br>`docs/qa/tools/api_qa.sh` |
| GET | `/api/v1/admin/books/{bookId}/files` | `list_1` | TEST_REF_ONLY |  | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/BookFileControllerWebTest.java`<br>`docs/qa/tools/api_qa.sh` |
| POST | `/api/v1/admin/books/{bookId}/files` | `upload` | TEST_REF_ONLY |  | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/BookFileControllerWebTest.java`<br>`docs/qa/tools/api_qa.sh` |
| DELETE | `/api/v1/admin/books/{bookId}/files/{fileId}` | `archive` | TEST_REF_ONLY |  | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/BookFileControllerWebTest.java`<br>`docs/qa/tools/api_qa.sh` |
| GET | `/api/v1/admin/books/{bookId}/files/{fileId}/content` | `content` | TEST_REF_ONLY |  | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/BookFileControllerWebTest.java`<br>`docs/qa/tools/api_qa.sh` |
| GET | `/api/v1/admin/books/{bookId}/pdf-versions/{pdfVersion}/pages/{pageNumber}` | `leakReference` | NOT_COVERED |  |  |
| POST | `/api/v1/admin/canary-token-revocations` | `revokeForUser` | NOT_COVERED |  |  |
| GET | `/api/v1/admin/canary-tokens` | `list_5` | TEST_REF_ONLY |  | `docs/qa/tools/api_qa.sh` |
| GET | `/api/v1/admin/canary-tokens/groups` | `groups` | TEST_REF_ONLY |  | `docs/qa/tools/api_qa.sh` |
| GET | `/api/v1/admin/canary-tokens/matches` | `lookup_1` | TEST_REF_ONLY |  | `automation_test/tests/leak.ui.spec.ts` |
| GET | `/api/v1/admin/canary-tokens/{tokenId}` | `detail` | TEST_REF_ONLY |  | `automation_test/tests/leak.ui.spec.ts`<br>`docs/qa/tools/api_qa.sh` |
| PATCH | `/api/v1/admin/canary-tokens/{tokenId}` | `revoke` | TEST_REF_ONLY |  | `automation_test/tests/leak.ui.spec.ts`<br>`docs/qa/tools/api_qa.sh` |
| GET | `/api/v1/admin/canary-tokens/{tokenId}/accesses` | `accesses` | TEST_REF_ONLY |  | `docs/qa/tools/api_qa.sh` |
| GET | `/api/v1/admin/canary-tokens/{tokenId}/events` | `events` | TEST_REF_ONLY |  | `docs/qa/tools/api_qa.sh` |
| GET | `/api/v1/admin/canary-tokens/{tokenId}/preview-sessions` | `byCanary` | NOT_COVERED |  |  |
| GET | `/api/v1/admin/categories` | `list` | TEST_REF_ONLY |  | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/MissingControllerRoutesWebTest.java`<br>`docs/qa/tools/api_qa.sh` |
| POST | `/api/v1/admin/categories` | `create` | COVERED_LIVE | E05, E06, E07 | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/MissingControllerRoutesWebTest.java`<br>`docs/qa/tools/api_qa.sh` |
| DELETE | `/api/v1/admin/categories/{id}` | `delete` | TEST_REF_ONLY |  | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/MissingControllerRoutesWebTest.java`<br>`docs/qa/tools/api_qa.sh` |
| PUT | `/api/v1/admin/categories/{id}` | `rename` | TEST_REF_ONLY |  | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/MissingControllerRoutesWebTest.java`<br>`docs/qa/tools/api_qa.sh` |
| POST | `/api/v1/admin/category-merges` | `merge` | TEST_REF_ONLY |  | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/MissingControllerRoutesWebTest.java` |
| GET | `/api/v1/admin/complaints` | `list_4` | TEST_REF_ONLY |  | `automation_test/tests/complaints.ui.spec.ts` |
| GET | `/api/v1/admin/complaints/{id}` | `get` | COVERED_LIVE | G01 |  |
| PATCH | `/api/v1/admin/complaints/{id}` | `resolve` | NOT_COVERED |  |  |
| GET | `/api/v1/admin/complaints/{id}/image` | `image_1` | NOT_COVERED |  |  |
| GET | `/api/v1/admin/dev-v6/pages` | `pages` | NOT_COVERED |  |  |
| GET | `/api/v1/admin/dev-v6/previews` | `previews` | NOT_COVERED |  |  |
| POST | `/api/v1/admin/dev-v6/previews` | `issue` | NOT_COVERED |  |  |
| GET | `/api/v1/admin/dev-v6/previews/{session}` | `image` | NOT_COVERED |  |  |
| POST | `/api/v1/admin/dev-v6/traces` | `trace` | NOT_COVERED |  |  |
| POST | `/api/v1/admin/image-analyses` | `analyzeImage` | TEST_REF_ONLY |  | `automation_test/tests/complaints.ui.spec.ts`<br>`backend/src/lms/src/test/java/com/soa/gr6/lms/controller/ControllersWebTest.java`<br>`backend/src/lms/src/test/java/com/soa/gr6/lms/service/imple/BookPreviewForensicsIntegrationTest.java` |
| GET | `/api/v1/admin/leak-investigations` | `investigations` | TEST_REF_ONLY |  | `automation_test/tests/catalog.ui.spec.ts`<br>`automation_test/tests/complaints.ui.spec.ts`<br>`automation_test/tests/leak.ui.spec.ts` (+1) |
| POST | `/api/v1/admin/leak-investigations` | `analyze` | TEST_REF_ONLY |  | `automation_test/tests/catalog.ui.spec.ts`<br>`automation_test/tests/complaints.ui.spec.ts`<br>`automation_test/tests/leak.ui.spec.ts` (+1) |
| GET | `/api/v1/admin/leak-investigations/{id}` | `investigation` | NOT_COVERED |  |  |
| GET | `/api/v1/admin/loans` | `listLoans` | TEST_REF_ONLY |  | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/ControllersWebTest.java`<br>`docs/qa/tools/api_qa.sh` |
| POST | `/api/v1/admin/loans/overdue-scans` | `scanOverdue` | TEST_REF_ONLY |  | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/ControllersWebTest.java` |
| GET | `/api/v1/admin/loans/{loanId}` | `getLoan` | COVERED_LIVE | E11 | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/ControllersWebTest.java`<br>`docs/qa/tools/api_qa.sh`<br>`e2e/tests/api-rest.spec.ts` |
| PATCH | `/api/v1/admin/loans/{loanId}` | `updateStatus_1` | COVERED_LIVE | F06, F07 | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/ControllersWebTest.java`<br>`docs/qa/tools/api_qa.sh`<br>`e2e/tests/api-rest.spec.ts` |
| DELETE | `/api/v1/admin/loans/{loanId}/return-request` | `rejectReturnRequest` | COVERED_LIVE | F04 | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/ControllersWebTest.java` |
| POST | `/api/v1/admin/page-matching/alignments` | `align` | NOT_COVERED |  |  |
| GET | `/api/v1/admin/page-matching/documents/{documentId}/pages/{pageNumber}` | `page_1` | NOT_COVERED |  |  |
| POST | `/api/v1/admin/page-matching/documents/{documentId}/pages/{pageNumber}/preprocessings` | `preprocess` | NOT_COVERED |  |  |
| POST | `/api/v1/admin/page-matching/identifications` | `identify` | NOT_COVERED |  |  |
| POST | `/api/v1/admin/page-matching/qr-decodings` | `decodeQr` | NOT_COVERED |  |  |
| POST | `/api/v1/admin/preview-session-matches` | `lookupImage` | TEST_REF_ONLY |  | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/ControllersWebTest.java` |
| GET | `/api/v1/admin/preview-sessions` | `list_3` | TEST_REF_ONLY |  | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/ControllersWebTest.java` |
| GET | `/api/v1/admin/preview-sessions/{fingerprint}` | `lookup` | NOT_COVERED |  |  |
| GET | `/api/v1/admin/preview-sessions/{fingerprint}/pages/{pageNumber}` | `originalPage` | NOT_COVERED |  |  |
| GET | `/api/v1/admin/reviews` | `listAllReviews` | TEST_REF_ONLY |  | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/BookReviewControllersWebTest.java`<br>`backend/src/lms/src/test/java/com/soa/gr6/lms/controller/MissingControllerRoutesWebTest.java`<br>`docs/qa/tools/api_qa.sh` |
| DELETE | `/api/v1/admin/reviews/{reviewId}` | `deleteReview_1` | TEST_REF_ONLY |  | `docs/qa/tools/api_qa.sh` |
| PATCH | `/api/v1/admin/reviews/{reviewId}` | `moderate` | TEST_REF_ONLY |  | `docs/qa/tools/api_qa.sh` |
| GET | `/api/v1/admin/security-events` | `listEvents` | TEST_REF_ONLY |  | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/SecurityEventControllersWebTest.java`<br>`docs/qa/tools/api_qa.sh` |
| GET | `/api/v1/admin/stats/overview` | `overview` | TEST_REF_ONLY |  | `automation_test/tests/overview.ui.spec.ts`<br>`backend/src/lms/src/test/java/com/soa/gr6/lms/controller/MissingControllerRoutesWebTest.java`<br>`docs/qa/tools/api_qa.sh` |
| GET | `/api/v1/admin/users` | `searchUsers` | COVERED_LIVE | E01, E02 | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/ControllersWebTest.java`<br>`docs/qa/tools/api_qa.sh` |
| GET | `/api/v1/admin/users/{userId}` | `getUser` | COVERED_LIVE | E03 | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/ControllersWebTest.java`<br>`docs/qa/tools/api_qa.sh` |
| PATCH | `/api/v1/admin/users/{userId}` | `update` | COVERED_LIVE | E04 | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/ControllersWebTest.java`<br>`docs/qa/tools/api_qa.sh` |
| GET | `/api/v1/admin/users/{userId}/loans` | `listUserLoans` | TEST_REF_ONLY |  | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/ControllersWebTest.java`<br>`docs/qa/tools/api_qa.sh` |
| POST | `/api/v1/admin/v6-leak-checks` | `checkLeak` | NOT_COVERED |  |  |
| POST | `/api/v1/admin/watermark-readings` | `readWatermark` | NOT_COVERED |  |  |
| POST | `/api/v1/public/auth/email-verification/confirm` | `confirm` | COVERED_LIVE | B04, B05, D02 | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/MissingControllerRoutesWebTest.java`<br>`docs/qa/tools/api_qa.sh`<br>`e2e/tests/helpers.ts` |
| POST | `/api/v1/public/auth/email-verification/resend` | `resend` | TEST_REF_ONLY |  | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/MissingControllerRoutesWebTest.java`<br>`docs/qa/tools/api_qa.sh` |
| POST | `/api/v1/public/auth/google` | `loginWithGoogle` | TEST_REF_ONLY |  | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/MissingControllerRoutesWebTest.java`<br>`docs/qa/tools/api_qa.sh` |
| POST | `/api/v1/public/auth/login` | `login` | COVERED_LIVE | B06, B07, D03 | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/ControllersWebTest.java`<br>`docs/qa/tools/api_qa.sh`<br>`e2e/tests/helpers.ts` |
| POST | `/api/v1/public/auth/logout` | `logout` | COVERED_LIVE | H01 | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/ControllersWebTest.java`<br>`docs/qa/tools/api_qa.sh` |
| POST | `/api/v1/public/auth/password-reset/confirm` | `confirmPasswordReset` | TEST_REF_ONLY |  | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/ControllersWebTest.java`<br>`docs/qa/tools/api_qa.sh` |
| POST | `/api/v1/public/auth/password-reset/request` | `requestPasswordReset` | TEST_REF_ONLY |  | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/ControllersWebTest.java`<br>`docs/qa/tools/api_qa.sh` |
| POST | `/api/v1/public/auth/refresh` | `refresh` | COVERED_LIVE | H02 | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/ControllersWebTest.java`<br>`docs/qa/tools/api_qa.sh` |
| POST | `/api/v1/public/auth/register` | `register` | COVERED_LIVE | B01, B02, B03, D01 | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/ControllersWebTest.java`<br>`docs/qa/tools/api_qa.sh`<br>`e2e/tests/helpers.ts` |
| GET | `/api/v1/public/books` | `searchBooks` | COVERED_LIVE | A02, A03, A03b | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/BookReviewControllersWebTest.java`<br>`backend/src/lms/src/test/java/com/soa/gr6/lms/controller/ControllersWebTest.java`<br>`backend/src/lms/src/test/java/com/soa/gr6/lms/controller/MissingControllerRoutesWebTest.java` (+1) |
| GET | `/api/v1/public/books/{bookId}` | `getBook` | COVERED_LIVE | A04, A05 | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/ControllersWebTest.java`<br>`docs/qa/tools/api_qa.sh` |
| POST | `/api/v1/public/books/{bookId}/preview/events` | `event` | NOT_COVERED |  |  |
| GET | `/api/v1/public/books/{bookId}/preview/pages/{pageNumber}` | `page` | NOT_COVERED |  |  |
| POST | `/api/v1/public/books/{bookId}/preview/sessions` | `start` | NOT_COVERED |  |  |
| GET | `/api/v1/public/books/{bookId}/preview/source` | `source` | NOT_COVERED |  |  |
| GET | `/api/v1/public/books/{bookId}/reviews` | `listReviews` | COVERED_LIVE | F11 | `docs/qa/tools/api_qa.sh` |
| GET | `/api/v1/public/books/{bookId}/reviews/stats` | `getReviewStats` | COVERED_LIVE | F12 | `docs/qa/tools/api_qa.sh` |
| GET | `/api/v1/public/categories` | `getCategories` | COVERED_LIVE | A01 | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/MissingControllerRoutesWebTest.java`<br>`e2e/tests/api-rest.spec.ts` |
| POST | `/api/v1/public/complaints` | `submit` | COVERED_LIVE | G02, G05 |  |
| GET | `/api/v1/public/complaints/{code}` | `status` | COVERED_LIVE | G03, G04 |  |
| GET | `/api/v1/reader/files/{token}` | `stream` | TEST_REF_ONLY |  | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/RateLimitControllersWebTest.java`<br>`backend/src/lms/src/test/java/com/soa/gr6/lms/controller/ReaderFileStreamControllerWebTest.java`<br>`backend/src/lms/src/test/java/com/soa/gr6/lms/security/SecurityHandlersTest.java` (+2) |
| POST | `/api/v1/reader/files/{token}/events` | `recordEvent` | TEST_REF_ONLY |  | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/ReaderFileControllerWebTest.java`<br>`docs/qa/tools/api_qa.sh` |
| POST | `/api/v1/security-events` | `reportEvent` | TEST_REF_ONLY |  | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/SecurityEventControllersWebTest.java`<br>`docs/qa/tools/api_qa.sh` |
| GET | `/api/v1/users/me` | `me` | COVERED_LIVE | C01, C02 | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/ControllersWebTest.java`<br>`docs/qa/tools/api_qa.sh`<br>`e2e/tests/api-rest.spec.ts` |
| PATCH | `/api/v1/users/me` | `updateProfile` | COVERED_LIVE | C03 | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/ControllersWebTest.java`<br>`docs/qa/tools/api_qa.sh`<br>`e2e/tests/api-rest.spec.ts` |
| POST | `/api/v1/users/me/books/{bookId}/external-previews` | `externalPreview` | NOT_COVERED |  |  |
| GET | `/api/v1/users/me/books/{bookId}/reading-access` | `readingAccess` | COVERED_LIVE | C09 | `docs/qa/tools/api_qa.sh` |
| POST | `/api/v1/users/me/books/{bookId}/reading-links` | `requestAccess` | COVERED_LIVE | F00, F02b, F02c | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/RateLimitControllersWebTest.java` |
| GET | `/api/v1/users/me/books/{bookId}/review-eligibility` | `checkEligibility` | NOT_COVERED |  |  |
| GET | `/api/v1/users/me/complaints` | `list_2` | NOT_COVERED |  |  |
| PATCH | `/api/v1/users/me/complaints` | `markAllSeen` | NOT_COVERED |  |  |
| GET | `/api/v1/users/me/complaints/unread-count` | `unread` | NOT_COVERED |  |  |
| GET | `/api/v1/users/me/loans` | `listMyLoans` | COVERED_LIVE | C04, C05 | `automation_test/tests/journeys.ui.spec.ts`<br>`automation_test/tests/overview.ui.spec.ts`<br>`automation_test/tests/reader.ui.spec.ts` (+3) |
| POST | `/api/v1/users/me/loans` | `borrow` | COVERED_LIVE | C06, C07, F01, F02 | `automation_test/tests/journeys.ui.spec.ts`<br>`automation_test/tests/overview.ui.spec.ts`<br>`automation_test/tests/reader.ui.spec.ts` (+3) |
| POST | `/api/v1/users/me/loans/{loanId}/renewals` | `renew` | TEST_REF_ONLY |  | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/ControllersWebTest.java` |
| PUT | `/api/v1/users/me/loans/{loanId}/return-request` | `requestReturn` | COVERED_LIVE | F03, F05 | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/ControllersWebTest.java` |
| PUT | `/api/v1/users/me/password` | `changePassword` | TEST_REF_ONLY |  | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/ControllersWebTest.java`<br>`docs/qa/tools/api_qa.sh`<br>`e2e/tests/api-rest.spec.ts` |
| GET | `/api/v1/users/me/reviews` | `listMyReviews` | TEST_REF_ONLY |  | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/BookReviewControllersWebTest.java`<br>`backend/src/lms/src/test/java/com/soa/gr6/lms/controller/MissingControllerRoutesWebTest.java`<br>`docs/qa/tools/api_qa.sh` |
| POST | `/api/v1/users/me/reviews` | `createReview` | COVERED_LIVE | F09, F10 | `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/BookReviewControllersWebTest.java`<br>`backend/src/lms/src/test/java/com/soa/gr6/lms/controller/MissingControllerRoutesWebTest.java`<br>`docs/qa/tools/api_qa.sh` |
| DELETE | `/api/v1/users/me/reviews/{reviewId}` | `deleteReview` | COVERED_LIVE | C08 |  |
| PUT | `/api/v1/users/me/reviews/{reviewId}` | `updateReview` | NOT_COVERED |  |  |
