# Báo Cáo Độ Phủ Mã Nguồn JaCoCo — Backend LMS

- **Thời điểm chạy báo cáo:** `2026-12-20 23:01:46 (+07:00)`
- **Nhánh Git:** `test/coverage`
- **Module đo phủ:** `backend/src/lms` (`com.soa.gr6:lms`, Java 25, Spring Boot 4.1.1)
- **Công cụ:** `org.jacoco:jacoco-maven-plugin` phiên bản `0.8.16`
- **Lệnh thực thi:** `.\mvnw.cmd -B clean verify` (với PostgreSQL tại `127.0.0.1:5433`, `LMS_IT=true`, `LMS_TEST_DB_URL`, `PREVIEW_TEST_JDBC_URL`)

---

## 1. Cấu Hình Áp Dụng Khi Đo

- **Loại trừ trong `backend/src/lms/pom.xml` (`<excludes>`):**
  - `com/soa/gr6/lms/LmsApplication.class`
  - `com/soa/gr6/lms/dto/**`
  - `com/soa/gr6/lms/config/**`
  - `com/soa/gr6/lms/domain/enums/**`
- **Lọc mã sinh tự động bởi Lombok (`backend/src/lms/lombok.config`):**
  - `config.stopBubbling = true`
  - `lombok.addLombokGeneratedAnnotation = true`
- **Nguồn báo cáo gốc:** `backend/src/lms/target/site/jacoco/index.html` và `jacoco.xml`

---

## 2. Tổng Quan Toàn Hệ Thống (`Total`)

| Chỉ số | Chưa phủ (Missed) | Đã phủ (Covered) | Tổng (Total) | Tỉ lệ đã phủ |
| :--- | ---: | ---: | ---: | ---: |
| **Instructions** | 9,962 | 16,001 | 25,963 | **61.63%** *(61% trên HTML)* |
| **Branches** | 1,182 | 1,169 | 2,351 | **49.72%** *(49% trên HTML)* |
| **Complexity (Cxty)** | 1,104 | 1,111 | 2,215 | **50.16%** |
| **Lines** | 1,558 | 3,083 | 4,641 | **66.43%** |
| **Methods** | 318 | 713 | 1,031 | **69.16%** |
| **Classes** | 18 | 144 | 162 | **88.89%** |

---

## 3. Chi Tiết Độ Phủ Theo Package

*(Cột `Cxty`, `Lines`, `Methods`, `Classes` hiển thị theo định dạng `Missed / Total` giống bảng `index.html` của JaCoCo.)*

| Package | Instruction Cov. | Branch Cov. | Cxty (Missed/Total) | Lines (Missed/Total) | Methods (Missed/Total) | Classes (Missed/Total) |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: |
| `com.soa.gr6.lms.service.imple` | 59% | 47% | 679 / 1,220 | 881 / 2,479 | 149 / 460 | 5 / 37 |
| `com.soa.gr6.lms.service` | 47% | 37% | 155 / 253 | 253 / 480 | 60 / 129 | 4 / 24 |
| `com.soa.gr6.lms.service.identity` | 59% | 41% | 61 / 124 | 141 / 330 | 21 / 66 | 0 / 9 |
| `com.soa.gr6.lms.controller.admin` | 62% | 56% | 43 / 110 | 49 / 182 | 31 / 86 | 0 / 19 |
| `com.soa.gr6.lms.service.support` | 59% | 58% | 43 / 89 | 56 / 152 | 9 / 32 | 2 / 9 |
| `com.soa.gr6.lms.domain` | 82% | 72% | 60 / 192 | 83 / 460 | 23 / 102 | 2 / 15 |
| `com.soa.gr6.lms.controller.user` | 51% | 33% | 12 / 25 | 16 / 50 | 7 / 19 | 1 / 5 |
| `com.soa.gr6.lms.controller.publicapi` | 50% | 15% | 15 / 29 | 17 / 44 | 3 / 16 | 0 / 4 |
| `com.soa.gr6.lms.storage` | 11% | 0% | 9 / 10 | 23 / 26 | 5 / 6 | 1 / 2 |
| `com.soa.gr6.lms.exception` | 91% | 58% | 9 / 52 | 13 / 132 | 4 / 42 | 2 / 18 |
| `com.soa.gr6.lms.security.jwt` | 77% | 66% | 8 / 23 | 13 / 51 | 3 / 14 | 0 / 3 |
| `com.soa.gr6.lms.security` | 89% | 75% | 4 / 25 | 8 / 79 | 2 / 21 | 1 / 6 |
| `com.soa.gr6.lms.controller.identity` | 93% | 100% | 1 / 22 | 3 / 43 | 1 / 21 | 0 / 4 |
| `com.soa.gr6.lms.mapper` | 95% | 62% | 3 / 12 | 1 / 61 | 0 / 8 | 0 / 3 |
| `com.soa.gr6.lms.validation` | 98% | 94% | 2 / 22 | 1 / 42 | 0 / 5 | 0 / 3 |
| `com.soa.gr6.lms.controller` | 100% | 100% | 0 / 7 | 0 / 30 | 0 / 4 | 0 / 1 |

---

## 4. Ý Nghĩa Các Chỉ Số Trong Báo Cáo

Trong bảng HTML của JaCoCo (`index.html`), các cột số nguyên thể hiện **số phần tử CHƯA phủ (`Missed`)** trên **tổng số (`Total`)**, còn cột `Cov.` là **tỉ lệ ĐÃ phủ (%)**:

1. **Instructions (Lệnh bytecode):**
   - Đơn vị đo mịn nhất của JaCoCo, đếm số lệnh Java bytecode được JVM thực thi khi chạy test. Không bị ảnh hưởng bởi cách xuống dòng hay định dạng mã nguồn.
2. **Branches (Rẽ nhánh):**
   - Đếm số nhánh điều kiện (`if/else`, `switch`, toán tử 3 ngôi `?:`; không tính nhánh ngoại lệ `try/catch`). Phản ánh mức độ test đi qua các trường hợp biên: một câu `if` có thể đạt 100% *Line* nhưng mới đạt 50% *Branch* nếu chỉ test 1 nhánh đúng/sai.
3. **Cxty (Cyclomatic Complexity — Độ phức tạp vòng):**
   - Đo số lượng đường đi độc lập tuyến tính tối thiểu qua mã nguồn. Số `Missed` ở cột này ước lượng số kịch bản/đường đi độc lập tối thiểu còn chưa được bộ test kiểm tra tới.
4. **Lines (Dòng mã nguồn):**
   - Một dòng chứa mã thực thi được tính là *covered* nếu có ít nhất 1 bytecode instruction trên dòng đó được chạy (comment, dòng trống không tính). Đây là chỉ số đang được dùng làm ngưỡng chặn (`LINE >= 0.50`) trong `pom.xml`.
5. **Methods (Phương thức):**
   - Một method (bao gồm cả constructor) được tính là *covered* nếu có ít nhất 1 instruction bên trong được thực thi; giúp phát hiện nhanh các hàm/endpoint chưa có test gọi tới.
6. **Classes (Lớp):**
   - Một class được tính là *covered* nếu có ít nhất 1 method (hoặc khối khởi tạo tĩnh) bên trong được chạy. Số `Missed` cho biết số class đang có **0% coverage**.
