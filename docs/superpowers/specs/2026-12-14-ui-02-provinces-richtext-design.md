# UI-02: Chọn tỉnh/thành cho chi nhánh và JD, soạn thảo văn bản giàu định dạng

Trạng thái: **bản nháp chờ duyệt** (chưa có plan, chưa tạo nhánh, chưa commit). Phạm vi mã task: DN, DT, DG và UI.

## 1. Mục tiêu và lý do

- HR hiện phải gõ tay "thành phố" cho chi nhánh và JD, nên dữ liệu thiếu thống nhất ("HCM", "Hồ Chí Minh", "TP.HCM"). Chuyển sang danh sách chọn để dữ liệu địa điểm chuẩn và lọc/ghép được.
- JD có thể tuyển ở nhiều tỉnh, nên JD chọn một hoặc nhiều tỉnh. Chi nhánh cụ thể (kèm địa chỉ) sẽ do HR chọn ở bước phỏng vấn, thuộc nhóm UT.
- Ô văn bản dài (mô tả JD, nhận xét mentor) cần định dạng (danh sách, đậm, liên kết). Dùng CKEditor nếu miễn phí và chấp nhận được giấy phép.

## 2. Phạm vi

Trong phạm vi:
- DN: form chi nhánh, form JD (company-service và web), hiển thị địa điểm của JD, API nội bộ cung cấp chi nhánh theo tỉnh của JD, editor cho mô tả JD và mô tả công ty.
- DG: editor cho "Nhận xét chuyên môn" của mentor (chỉ ô này; ghi chú self-assessment giữ văn bản thuần).
- DT: không làm editor. Đã chốt: mã task nào không có ô văn bản dài thì không cần editor (`gap-analysis` chỉ có ô tìm kiếm, `course-suggestions` không có ô nhập).
- UI: các thành phần dùng chung (chọn tỉnh, editor, hiển thị HTML).

Ngoài phạm vi (không sửa code):
- Chọn chi nhánh ở phỏng vấn, phỏng vấn trực tiếp, địa điểm offer (nhóm UT). Chỉ cung cấp API và báo nhóm UT.
- Chọn quận/huyện/phường (danh sách sau sáp nhập quá lớn, địa chỉ cụ thể vẫn là văn bản tự do).
- Self-assessment (DG-02): ghi chú từng kỹ năng ngắn, nhiều ô, có bộ đếm ký tự; giữ văn bản thuần.
- Bộ lọc theo tỉnh ở trang tìm việc của ứng viên (có thể làm sau, API có sẵn tham số ở M3).

Mục tiêu không được phá vỡ: luồng offer đang chạy (UT-07), tìm kiếm JD công khai theo `city`, gợi ý việc làm của ai-service, dữ liệu JD và chi nhánh cũ.

## 3. Quyết định của bạn

- Thiết kế bỏ chọn chi nhánh khỏi JD. Chi nhánh để HR chọn ở phỏng vấn.
- Xử lý tương thích offer theo phương án A: endpoint nội bộ `GET /internal/jobs/{jobId}/offer-location` giữ nguyên hình dạng trả về. JD cũ có `branch_id` thì trả như cũ. JD mới có đúng một tỉnh và công ty có đúng một chi nhánh ACTIVE ở tỉnh đó thì suy ra chi nhánh đó. Các trường hợp còn lại trả "chưa xác định" (các trường null như hiện nay khi JD không có chi nhánh) và nhóm UT chỉnh luồng offer sau.
- Phạm vi chỉ gồm DN, DT, DG, UI.

## 4. Lựa chọn của tôi (cần bạn xem lại)

Mỗi mục dưới đây là quyết định kỹ thuật tôi chọn, chưa phải yêu cầu của bạn.

1. **Danh sách 34 tỉnh/thành hiện hành (đã được bạn chốt).** Từ 01/07/2025 Việt Nam còn 34 đơn vị cấp tỉnh. Mã tỉnh là slug ổn định (ví dụ `HA_NOI`), không phải mã số hành chính, để đổi tên về sau không phải đổi dữ liệu.
2. **Nguồn dữ liệu tỉnh nằm ở backend.** Một file tài nguyên `provinces.json` trong company-service, endpoint `GET /companies/provinces` (cần JWT như mọi endpoint) trả `[{code, name}]`. Web lấy qua TanStack Query với `staleTime` dài. Không tạo bảng DB (danh sách tĩnh, không ai sửa) và không chép sang hằng số TypeScript (tránh lệch hai nơi). Phương án đã loại: hằng số ở web (lệch với backend), bảng DB (thêm migration và seed cho dữ liệu không đổi).
3. **JD lưu tỉnh bằng bảng nối `job_provinces(job_id, province_code)`**, đồng thời giữ cột `jobs.city` làm chuỗi hiển thị ghép từ tên các tỉnh, vì tìm kiếm công khai (`city` khớp một phần), ai-service và trang job board đang đọc cột này. Cột `jobs.city` cần nới từ 100 lên khoảng 600 ký tự (34 tỉnh × tên dài nhất). Phương án đã loại: cột JSON (khó lọc, khó có khoá ngoại), chỉ dùng chuỗi ghép (không lọc chính xác được).
4. **Chi nhánh thêm cột `province_code`**, giữ `city` do backend gán bằng tên tỉnh, để offer location, seed và các nơi đọc `city` không đổi. `address` vẫn là văn bản tự do.
5. **CKEditor 5 bản mã nguồn mở (GPL 2+), bộ tính năng tối thiểu**: đoạn văn, đậm, nghiêng, danh sách có thứ tự và không thứ tự, liên kết, hoàn tác. Không ảnh, không bảng, không media (tránh lưu trữ file). Nạp bằng `next/dynamic` với `ssr: false`. Phiên bản này đòi hỏi `licenseKey: 'GPL'`, và GPL có thể ràng buộc nếu dự án đóng nguồn. **Task đầu của M5 là kiểm tra giấy phép và gói miễn phí hiện hành.** Nếu không chấp nhận được thì dừng và hỏi bạn, phương án thay là Tiptap (MIT).
6. **Lưu HTML vào các cột TEXT hiện có**, lọc ở backend bằng OWASP Java HTML Sanitizer trước khi ghi (danh sách thẻ cho phép: `p, br, strong, em, ul, ol, li, a` với `href` chỉ nhận `http`, `https`, `mailto` và gắn `rel="noopener noreferrer"`). Hiển thị ở web lọc thêm lần nữa bằng DOMPurify. Bộ lọc đặt ở `libs/common-core` để các service dùng chung.
7. **Giới hạn độ dài tính theo văn bản thuần** (bỏ thẻ) với đúng giới hạn hiện tại, cộng một trần cứng cho chuỗi HTML thô. Cột `interview_rounds.note` của recruitment-service là `VARCHAR(2000)` nên phải nới để chứa HTML.
8. **Dữ liệu văn bản thuần cũ không migrate.** Khi hiển thị, giá trị không bắt đầu bằng thẻ HTML được bọc và giữ xuống dòng như cũ. Khi mở vào editor thì đổi xuống dòng thành đoạn văn.
9. **JD không còn nhập tay `address`.** Một địa chỉ đơn không còn ý nghĩa khi JD nhiều tỉnh. Cột giữ lại, JD cũ vẫn hiển thị địa chỉ cũ.
10. **Lúc sửa JD cũ**: nếu chi nhánh cũ nằm ngoài các tỉnh vừa chọn thì xoá `branch_id` (giữ nhất quán), ngược lại giữ nguyên.

## Kết luận giấy phép CKEditor (M5)

Tra ngày 2026-12-15. Kết luận: dùng được, tiếp tục với `licenseKey: 'GPL'`.

- Phiên bản cài: `ckeditor5` 49.2.1 và `@ckeditor/ckeditor5-react` 12.0.0 (ghim chính xác). Giấy phép kép: GPL 2+ hoặc thương mại.
- Khoá `'GPL'` dùng cho bản tự host (npm/ZIP), không cần tài khoản và không giới hạn lượt tải; CDN không nhận khoá này. Trang chỉ nêu ràng buộc là hiện logo "Powered by CKEditor". Gói Free (1.000 lượt tải/tháng, cần đăng ký) không dùng.
- Các tính năng trong bộ tối thiểu (đoạn văn, đậm, nghiêng, danh sách, liên kết, hoàn tác) là tính năng lõi, không thuộc nhóm trả phí; trang giấy phép chỉ nêu tính năng trả phí là các gói cao cấp (cộng tác thời gian thực, xuất PDF...).
- Rủi ro: GPL 2+ có thể ràng buộc khi phát hành phần web cho bên ngoài nếu dự án đóng nguồn; trang giấy phép không giải thích cụ thể nghĩa vụ này, cần nhóm/pháp chế xác nhận trước khi phát hành thương mại. Phương án thay: Tiptap (MIT).
- Khuyến nghị: tiếp tục với bản GPL, nạp bằng `next/dynamic` `ssr: false`, giữ logo mặc định.
- Nguồn: https://ckeditor.com/docs/ckeditor5/latest/getting-started/licensing/license-and-legal.html ; https://ckeditor.com/docs/ckeditor5/latest/getting-started/licensing/license-key-and-activation.html ; https://ckeditor.com/pricing/

## 5. Các điểm chạm tài liệu chung và nhóm khác

- ⚠ **`docs/conventions.md`** (mục 2, Quy ước API nội bộ): M4 thêm một endpoint nội bộ và đổi cách suy ra kết quả của `offer-location`. Nếu mục 2 phải sửa thì dừng và hỏi bạn trước, không tự sửa.
- ✅ **`docs/mock-contract.md`**: không chạm (không liên quan hệ thống ngoài).
- ⚠ **Nhóm UT** phải được báo trước khi M3 vào `test`: JD mới có nhiều tỉnh hoặc không có chi nhánh duy nhất sẽ bị chặn gửi offer (quy tắc 2 của spec 2026-12-09) cho tới khi họ chỉnh luồng offer. Đây là điều kiện để merge M3.
- ⚠ **Bảng `interview_rounds` của recruitment-service** (thuộc UT) bị nới cột `note` ở M7. Cần thông báo nhóm UT.
- Cập nhật `docs/api/company-openapi.yaml` và `docs/api/DN-02-jobs.md` cho thay đổi hợp đồng DN.

## 6. Các milestone

Thứ tự phụ thuộc: M1 → M2, M3 → M4. M5 → M6, M7. M1 và M5 độc lập nhau. Mỗi milestone chạy và test được riêng khi phần phụ thuộc đã xong.

### M1 — Danh mục tỉnh/thành và thành phần chọn tỉnh (DN, UI)

1. Lập danh sách 34 tỉnh/thành hiện hành theo nghị quyết sáp nhập và tạo `provinces.json`.
2. Service đọc file một lần, kiểm tra mã không trùng, cung cấp `exists(code)` và `nameOf(code)`.
3. Endpoint `GET /companies/provinces` và test controller (cần JWT, mọi vai trò đọc được).
4. Kiểu và hook web `useProvinces` với `staleTime` dài.
5. Thành phần `ProvinceSelect` (chọn một, có ô tìm kiếm, bỏ dấu khi tìm).
6. Thành phần `ProvinceMultiSelect` (chọn nhiều, hiện dạng thẻ, bàn phím và aria).
7. Test thành phần (chọn, bỏ chọn, tìm không dấu) và cập nhật `docs/api/company-openapi.yaml`.

Kiểm chứng: `mvn -pl services/company-service test`, `npm run type-check`, `npm run lint`.

### M2 — Chi nhánh chọn theo tỉnh (DN)

1. Migration `province_code` cho `company_branch`, backfill bằng cách khớp `city` hiện có với tên tỉnh (không khớp thì để null).
2. Entity, `BranchRequest` (thay `city` bằng `provinceCode`, bắt buộc, kiểm tra tồn tại), `BranchResponse` (thêm `provinceCode`, vẫn trả `city`).
3. `BranchServiceImpl` gán `city` từ tên tỉnh, giữ ràng buộc tên duy nhất.
4. Chi nhánh cũ chưa có tỉnh: vẫn đọc và hiển thị được, form sửa yêu cầu chọn tỉnh khi lưu.
5. Test backend (tạo, sửa, mã tỉnh sai, chi nhánh cũ không có tỉnh).
6. Schema và `BranchFormDialog` dùng `ProvinceSelect`; `branch-list` hiển thị tên tỉnh và nhãn "cần cập nhật tỉnh" cho dữ liệu cũ.
7. Cập nhật e2e `dn05-hr-branches.spec.ts`, `DevDataSeeder`, openapi.

Kiểm chứng: test company-service, e2e DN-05, tạo và sửa chi nhánh thủ công.

### M3 — JD chọn nhiều tỉnh (DN)

1. Migration `job_provinces`, nới `jobs.city`, backfill từ `branch_id` (lấy tỉnh của chi nhánh) rồi từ khớp tên `city`.
2. Entity và repository `job_provinces`; `JobRequest` thêm `provinceCodes` (ít nhất một khi gửi duyệt), `JobResponse` thêm `provinceCodes` và `provinces` (tên).
3. `JobServiceImpl`: ghi tỉnh, ghép `city` hiển thị, quy tắc xoá `branch_id` khi lệch tỉnh, thay quy tắc "phải chọn chi nhánh" bằng "phải chọn ít nhất một tỉnh" (khoá lỗi `provinceCodes`).
4. `PublicJobController`: thêm tham số `provinceCode` (lọc chính xác), giữ `city` khớp một phần.
5. Test backend (lưu, sửa, gửi duyệt thiếu tỉnh, lọc công khai, JD cũ).
6. Web: `job-general-step.tsx` thay ô chi nhánh, thành phố và địa chỉ bằng `ProvinceMultiSelect`; cập nhật schema `job.schema.ts`, `job-form.tsx`, ánh xạ lỗi.
7. Hiển thị nhiều tỉnh ở `job-preview-card`, job board, chi tiết JD, `staff-job-review`.
8. Cập nhật seeder, e2e `dn02-job-branch.spec.ts`, openapi và `DN-02-jobs.md`.

Điều kiện merge: đã báo nhóm UT (mục 5).

### M4 — Hợp đồng nội bộ cho nhóm UT (DN) ⚠ docs/conventions.md

1. Hiện thực suy ra chi nhánh trong `JobContextServiceImpl.offerLocation` theo phương án A (không ghi dữ liệu).
2. Test các nhánh: có `branch_id`, một tỉnh và một chi nhánh, một tỉnh và nhiều chi nhánh, nhiều tỉnh, không có chi nhánh ở tỉnh đó, chi nhánh INACTIVE.
3. Endpoint mới `GET /internal/jobs/{jobId}/interview-branches?companyId=`: trả các tỉnh của JD và các chi nhánh ACTIVE của công ty thuộc các tỉnh đó (`id, name, address, provinceCode, city`), bảo vệ bằng `X-Internal-Key`.
4. Test quyền (sai khoá, JD của công ty khác, JD không tồn tại).
5. Tài liệu hợp đồng nội bộ và ghi chú bàn giao cho nhóm UT (dạng `.http` mẫu giống `offer-job-branch-location.http`).
6. Dừng và hỏi bạn nếu phải sửa `docs/conventions.md`.

Kiểm chứng: `JobOfferLocationApiTest` hiện có vẫn qua, thêm test mới.

### M5 — Nền tảng soạn thảo văn bản (UI) 

1. Kiểm tra giấy phép CKEditor 5 và gói miễn phí hiện hành; ghi kết luận vào đầu spec này. Dừng và hỏi bạn nếu không phù hợp.
2. Đọc `web/node_modules/next/dist/docs/` về nạp động theo `web/AGENTS.md`, rồi cài `ckeditor5` và `@ckeditor/ckeditor5-react`, `dompurify`.
3. `HtmlSanitizer` trong `libs/common-core` (OWASP) và test (script, `onclick`, `javascript:`, thẻ lạ, liên kết).
4. Tiện ích dùng chung: đếm độ dài văn bản thuần của HTML, kiểm tra trần HTML thô.
5. Thành phần `RichTextEditor` (tích hợp `Controller` của react-hook-form, trạng thái lỗi, vô hiệu hoá, bộ đếm ký tự).
6. Thành phần `RichTextView` (lọc bằng DOMPurify, nhận diện văn bản thuần cũ) và hàm `stripHtml` cho xem trước có giới hạn dòng.
7. Trang thử hoặc test thành phần (soạn, dán nội dung có script, nội dung cũ thuần văn bản).

Kiểm chứng: test common-core, `npm run type-check`, `npm run lint`, `npm run build`.

### M6 — Editor cho DN (DN, UI)

1. Gọi `HtmlSanitizer` trong `JobServiceImpl` cho `description`, `requirements`, `benefits`; thêm kiểm tra độ dài theo văn bản thuần.
2. Tương tự cho mô tả công ty trong `CompanyServiceImpl`.
3. Web: thay `textarea` bằng `RichTextEditor` trong `job-general-step.tsx` và `company-profile-form.tsx`.
4. Thay chỗ hiển thị bằng `RichTextView` (chi tiết JD, job board, JD công khai, `staff-job-review`, `company-public-view`).
5. Rà soát chỗ đọc văn bản thuần: `job-preview-card` (`stripHtml`), ai-service (`CompanyMatchClient`, `JobRecommendationService`), email/thông báo; sửa chỗ nào dùng mô tả JD.
6. Test backend (HTML độc hại bị lọc, giới hạn, dữ liệu cũ) và e2e soạn và xem JD.

### M7 — Editor cho DG (DG, UI) ⚠ báo nhóm UT

1. Xác định service và luồng ghi `note` của mentor trong `mentor-parts.tsx` (`interview_rounds.note` ở recruitment-service) và mọi chỗ đọc `note`, kể cả lịch sử sửa (`old_note`, `new_note`).
2. Migration nới `note`, `old_note`, `new_note` để chứa HTML. Thông báo nhóm UT.
3. Gọi bộ lọc khi ghi và kiểm tra độ dài theo văn bản thuần (giữ 2000 ký tự).
4. Web: `RichTextEditor` cho "Nhận xét chuyên môn", `RichTextView` ở `mentor-evaluations.tsx` và nơi HR xem.
5. Test backend (lọc, giới hạn, dữ liệu cũ) và test thành phần.

## 7. Rủi ro và việc để người xây quyết định

- Ánh xạ tên tỉnh cũ sang mã khi backfill (viết hoa, dấu, "TP.", "Thành phố") do người xây xác định; không khớp thì để trống và để người dùng chọn lại.
- Số tỉnh tối đa trên một JD không đặt trần riêng (trần là số tỉnh có trong danh sách).
- Kích thước bundle của CKEditor: chỉ nạp ở trang có editor.
- Giữ `JobOfferLocationResponse` đúng hình dạng cũ để không phá client của recruitment-service (`HttpJobOfferLocationClient`).
