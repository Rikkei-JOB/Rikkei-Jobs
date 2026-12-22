# NT-08 · Kiểm thử xuyên suốt 7 module, bảo mật

Bộ kiểm thử bảo mật chạy bằng một lệnh cho 7 module, kế hoạch kiểm thử theo 5 vai trò, kiểm thử tải API tìm ứng viên và danh sách lỗi. Theo yêu cầu "kiểm Excel export không lộ liên hệ", task cũng làm luôn tính năng **xuất Excel danh sách ứng viên** mà DN-03 chưa có.

| Sản phẩm | Vị trí |
|---|---|
| Kế hoạch kiểm thử (5 vai trò, cột Đạt/Không đạt) | [docs/test-plan.md](../test-plan.md) |
| [Xác minh NT-11 ngày 22/12/2026](NT-08/verification-2026-12-22.md) | Hồi quy 139 ca, kiểm tra bổ sung 80 ca có phần trùng, [ảnh Playwright](NT-11.md) |
| Danh sách lỗi | [docs/bugs.md](../bugs.md) |
| Kết quả kiểm thử tải | [NT-08/load-report.md](NT-08/load-report.md) |
| Test tự động | `server/**/src/test/java/**/nt08/`, `Nt08*Test.java` |
| Script | `scripts/nt08/` (`test-security.sh`/`.ps1`, `smoke-roles.ps1`, `load-search.js`) |
| Xuất Excel | `GET /api/v1/jobs/{id}/candidates/export`, nút "Xuất Excel" ở `/hr/jobs/{id}/candidates` ([DN-03 §4.1](DN-03-candidate-sourcing.md#41-hr--company-service)) |

## 1. Cách chạy

Kết quả ngày **2026-12-09** sau merge `test` được lưu trong [báo cáo xác minh](NT-08/verification-2026-12-09.md). Backend được build lại từ source hiện tại, kèm sửa trùng migration company `V11`. Bộ chính **122/122 đạt**; nhóm lỗi có **11 assertion thất bại**; kiểm thử tải 20 VU vẫn chưa đạt.

```sh
# Bộ chính và hồi quy (nt08, nt08-bug). Cần JDK 21, Maven, Docker (recruitment dùng Testcontainers).
sh scripts/nt08/test-security.sh                 # Windows: .\scripts\nt08\test-security.ps1

# Chỉ chạy các ca tái hiện lỗi cũ (nt08-bug).
sh scripts/nt08/test-security.sh bugs            # Windows: .\scripts\nt08\test-security.ps1 -Bugs

# Chạy tay tương đương, từ thư mục server/
mvn -pl api-gateway,libs/common-core,services/identity-service,services/profile-service,services/company-service,services/recruitment-service,services/assessment-service,services/learning-service,services/ai-service \
    -am --fail-at-end package -Dgroups=nt08,nt08-bug -Dsurefire.failIfNoSpecifiedTests=false
```

`-pl` phải có `libs/common-core`, vì các service dùng test-jar của nó (`Nt08Security`); thiếu thì Maven không tìm được artifact khi chạy offline.

Maven chạy mặc định cả hai nhóm nt08 và nt08-bug. Lỗi hồi quy làm lệnh kiểm thử trả mã thoát khác 0.

Kiểm trên stack thật:

```sh
docker compose up -d --wait
docker exec -i rikkei-postgres psql -U postgres -d rikkei_jobs -v ON_ERROR_STOP=1 < scripts/nt16/seed.sql
powershell -ExecutionPolicy Bypass -File scripts/nt08/smoke-roles.ps1      # 5 vai trò qua gateway
docker run --rm -i --add-host=host.docker.internal:host-gateway -v "$PWD/scripts/nt08:/nt08" \
  -e API=http://host.docker.internal:8080/api/v1 grafana/k6 run /nt08/load-search.js
```

Máy hạn chế RAM có thể chạy smoke theo hai đợt với `-Phase Core` và `-Phase Extended`. Core cần identity, profile, company, recruitment, gateway; Extended cần identity, assessment, learning, ai, gateway. Hai đợt dùng chung hạ tầng và lặp bước đăng nhập mentor/admin.

## 2. Bộ test tự động

Mỗi module có một lớp `Nt08<Module>SecurityTest` (tag `nt08`). Phần dùng chung nằm ở `common-core/src/test/.../nt08/Nt08Security.java`, xuất qua test-jar:

- Token xấu: hết hạn, ký bằng khoá khác, `alg: none`, sửa vai trò nhưng giữ chữ ký, sai định dạng.
- Danh sách chuỗi SQL injection và chuỗi XSS.
- Bộ quét lộ liên hệ: duyệt mọi khoá và giá trị JSON, tìm khoá `email`/`phone`/… có giá trị, mẫu email, mẫu số điện thoại Việt Nam (`0…`/`+84…`, cho phép dấu cách và dấu chấm giữa các số).

| Lớp | Số test | Sai vai trò → 403 | Dữ liệu người khác → 404 | Nội dung khác |
|---|---|---|---|---|
| `Nt08JwtAttackTest` (common-core) | 10 | không leo quyền lên ADMIN bằng token sửa vai trò | — | 5 loại token xấu → 401, thiếu/sai header → 401, `mustChangePassword` → 403 |
| `Nt08IdentitySecurityTest` | 14 | 4 vai trò gọi `/admin/users*`; cán bộ khoá tài khoản | — | `/internal/**` cần `X-Internal-Key`, SQL injection ở ô tìm và ô đăng nhập, DB: unique/check email, check role, not null |
| `Nt08ProfileSecurityTest` | 19 | 8 endpoint | học vấn, tệp, CV của ứng viên khác | HR xem kỹ năng/portfolio không có liên hệ, upload sai loại / quá 5MB, XSS, SQL injection, DB: unique, FK, not null, check |
| `Nt08CompanySecurityTest` | 20 | 7 endpoint | JD, tìm ứng viên, xuất Excel, quan tâm, công ty của HR khác | tìm, quan tâm, **Excel** không có liên hệ và không có ô công thức, SQL injection, XSS, logo sai loại / quá 2MB, tham số rác, DB: FK, unique, not null, check |
| `Nt08RecruitmentSecurityTest` | 21 | 9 endpoint | đơn, CV, kanban của công ty khác | danh sách đơn, chi tiết, kanban, điểm khớp không có liên hệ; liên hệ khoá tới khi được mở; SQL injection ở kanban, XSS thư giới thiệu, tham số rác, DB: unique đơn đang mở, check, not null, FK, unique vòng |
| `Nt08AssessmentSecurityTest` | 14 | 5 endpoint, HR ghi phiếu | xem, sửa, nộp phiếu của mentor khác | XSS nhận xét, DB: FK, check điểm, khoá chính, check trạng thái |
| `Nt08LearningSecurityTest` | 12 | 5 endpoint, HR đặt mục tiêu | mục tiêu của ứng viên khác | DB: check một mục tiêu, FK, unique |
| `Nt08AiSecurityTest` | 12 | 4 endpoint, cán bộ sửa cấu hình, ứng viên thử prompt | — | DB: check id cấu hình, nhà cung cấp, nhiệt độ, điểm gợi ý |

Kết quả lần chạy ngày 2026-12-09: **122/122 đạt** (8 module gồm common-core và 7 service, `BUILD SUCCESS`, 0 test bỏ qua).

### 2.1 Kiểm lộ liên hệ

Dữ liệu mồi có email và số điện thoại thật (`candidate-canary@example.test`, `0901234567`). Mỗi API mà HR gọi được thì bị quét cả chuỗi lẫn cấu trúc JSON:

| API của HR | Module | Kết quả |
|---|---|---|
| Tìm ứng viên `GET /jobs/{id}/candidates` | company | không có liên hệ |
| Danh sách quan tâm `GET /jobs/{id}/shortlist` | company | không có liên hệ |
| Xuất Excel `GET /jobs/{id}/candidates/export` (mọi ô, cả tiêu đề) | company | không có liên hệ |
| Kanban `GET /jobs/{id}/board` | recruitment | không có liên hệ |
| Danh sách đơn, chi tiết đơn, điểm khớp của đơn | recruitment | không có liên hệ (kể cả với ứng viên đã ứng tuyển) |
| Kỹ năng, portfolio của ứng viên | profile | không có liên hệ |
| `GET /candidates/{id}/contact` khi chưa mở | recruitment | 403 `CONTACT_LOCKED`, body không có liên hệ, không ghi nhật ký |
| `GET /candidates/{id}/contact` sau khi ứng tuyển (đối chứng) | recruitment | có liên hệ, `Cache-Control: no-store`, ghi đúng 1 dòng nhật ký |

Lỗ hổng tìm được: ứng viên tự ghi số điện thoại vào headline thì số đó đi tới HR ([BUG-04](../bugs.md#bug-04)).

### 2.2 Bảo mật cơ bản

- **SQL injection**: 8 chuỗi ở ô tìm của company (ứng viên, JD công khai), recruitment (kanban), profile (hồ sơ chờ duyệt, đồng bộ), identity (người dùng, đăng nhập). Kết quả: 200 với 0 kết quả, hoặc 4xx; số dòng trong bảng không đổi.
- **XSS**: chuỗi `<script>…</script><img onerror=…>` ở mô tả JD, thư giới thiệu, ghi chú học vấn, nhận xét của mentor. API lưu và trả nguyên văn dạng JSON kèm `X-Content-Type-Options: nosniff`. Web không dùng `dangerouslySetInnerHTML`, React tự escape. NT-11 bổ sung CSP và kiểm thử header trong trình duyệt ([BUG-06](../bugs.md#bug-06)).
- **Tệp**: `.exe` đổi đuôi `.pdf`/`.png` bị từ chối nhờ kiểm magic bytes; CV lớn hơn 5MB → 413; logo lớn hơn 2MB → 400.
- **JWT**: 5 loại token xấu → 401 ở cả 7 service.

## 3. Xuất Excel danh sách ứng viên

DN-03 chưa có tính năng này, NT-08 làm luôn để kiểm được:

- `CandidateSourcingService.exportCandidates`: cùng bộ lọc và thứ tự với `search`, đọc theo lượt 100 người, mỗi lượt hỏi recruitment một lần, tối đa 1.000 dòng. Đo trên stack thật: gọi `search` 20 lần theo trang 50 hay hỏi một lần cho cả 1.000 người đều có lúc vượt timeout 5 giây của recruitment, vì recruitment tra quyền mời từng người một ([BUG-12](../bugs.md#bug-12)).
- `CandidateExcelExporter` (Apache POI 5.4.1): mọi ô ghi dạng chữ.
- `JobCandidateController`: `GET /jobs/{jobId}/candidates/export`, chỉ HR, JD phải của công ty mình (404 nếu không), `Cache-Control: private, no-store`.
- Web: nút "Xuất Excel" trên thanh lọc, dùng đúng bộ lọc đang xem, báo số dòng và báo khi bị cắt ở 1.000.

Swagger (`/api/docs`) tự có endpoint mới qua `@Operation`; bản tĩnh ở [company-openapi.yaml](company-openapi.yaml) (`/jobs/{jobId}/candidates/export`).

### 3.1 Ảnh chụp và dữ liệu mẫu

Chụp trên stack dev với seed NT-16 (`cd web && node ../scripts/nt08/capture.mjs ../docs/api/screenshots/NT-08`).

| Ảnh | Nội dung |
|---|---|
| ![Nút Xuất Excel](screenshots/NT-08/export-button.png) | Nút "Xuất Excel" trên thanh lọc của màn tìm ứng viên |
| ![Đã xuất](screenshots/NT-08/export-done.png) | Sau khi tải: "Đã xuất 23 ứng viên" (bộ lọc điểm tối thiểu 50) |
| ![Liên hệ đã ẩn](screenshots/NT-08/contact-locked.png) | Bấm "Liên hệ" khi chưa được mở: "Liên hệ: đã ẩn", chỉ có nút "Xin mở liên hệ" |

File tải về: [ung-vien-a5fa8cbc-….xlsx](screenshots/NT-08/ung-vien-a5fa8cbc-ecfb-ceeb-feb5-607d9a4dc190.xlsx) (JD seed NT-16 #1, 23 dòng). Đã quét: không có email, số điện thoại hay ô công thức. Xuất không lọc trên stack thật: 1.000 dòng, `X-Export-Truncated: false`.

## 4. Thay đổi hạ tầng test

- `common-core/pom.xml`: thêm goal `test-jar` để các service dùng chung `Nt08Security`.
- `pom.xml` của 7 service: phụ thuộc `common-core:test-jar` (scope `test`).
- Maven đóng gói test-jar của common-core để các mô-đun dùng chung bộ hỗ trợ NT-08.

## 5. Hạn chế

- C4 và H10 đã được người kiểm thử xác nhận đạt trên giao diện ngày 2026-12-09, với frontend từ commit `9e37aa5` và backend từ Docker image có sẵn. Lượt kiểm thử tiếp theo đã build lại backend và chạy lại bộ tự động, smoke, tải; hai màn hình này chưa được kiểm tay lại trên backend vừa build.
- NT-11 bổ sung kiểm thử tự động cho BUG-06 và BUG-07. Việc xác nhận cookie trên môi trường triển khai cần HTTPS.
- Kiểm thử tải chạy trên một máy dev (Docker Desktop), không phản ánh môi trường thật. Dùng để so sánh trước và sau khi sửa, không dùng làm cam kết SLA.
- Bộ quét liên hệ dựa trên mẫu email và số điện thoại Việt Nam. Số viết bằng chữ ("không chín…") không bị bắt.
