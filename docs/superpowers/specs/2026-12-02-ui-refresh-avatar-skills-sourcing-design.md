# Chỉnh giao diện: avatar trên thanh menu, kỹ năng thành khối, mở rộng danh mục kỹ năng IT

Ngày: 2026-12-02. Trạng thái: **chờ duyệt**. Chưa có plan, chưa tạo nhánh, chưa commit.
Không thuộc DT-01; chạy độc lập với `2026-12-02-dt-01-gap-analysis-design.md`. Bốn milestone (M1, M1b, M2, M3) độc lập, làm theo thứ tự nào cũng được. Plan chi tiết của M1: `docs/superpowers/plans/2026-12-02-ui-avt-m1-topbar-avatar.md`.

## 1. Mục tiêu và lý do

Bốn chỉnh sửa nhỏ nhưng thấy ngay khi dùng:

1. Ứng viên đổi avatar ở trang hồ sơ thì thanh menu cũng hiện đúng ảnh đó, không còn chữ cái đầu.
1b. HR đổi logo công ty thì logo hiện ngay trên thanh menu HR và ở mọi nơi khác trong phiên của HR đó; các trang công khai (bảng việc làm, trang công ty) không còn hiện logo cũ.
2. Trang HR tìm ứng viên (`hr/jobs/[id]/candidates`) có ô lọc kỹ năng dễ dùng hơn: các kỹ năng chia thành nhiều khối theo nhóm thay cho `<select multiple>` thô.
3. Danh mục kỹ năng IT phong phú hơn, vì 19 kỹ năng hiện tại quá ít để mô tả JD và hồ sơ thực tế.

**Không làm (non-goals)**
- Chọn nhiều cấp bậc cho JD (đã bỏ; không ghi vào đâu cả).
- Upload avatar cho HR, mentor, staff (hiện chỉ ứng viên có chức năng này).
- Thêm ánh xạ LMS/Khảo thí cho kỹ năng mới, nên kỹ năng mới chưa có `verified_score` (xem mục 4.3).
- Làm mới logo trong phiên của người khác (ứng viên, staff đang mở sẵn trang): họ thấy logo mới ở lần tải kế tiếp theo thời gian cache bình thường, không đẩy realtime.

**Anti-goal:** đổi avatar hoặc logo xong thanh menu vẫn hiện ảnh cũ cho tới khi tải lại trang; hoặc đổi mã kỹ năng đang có làm hỏng điểm, bằng chứng và JD đang dùng.

## 2. Hiện trạng đã đọc

- **Avatar:** ba chỗ vẽ chữ cái đầu: `public-header.tsx` (thanh menu ứng viên, `.candidate-avatar`), `work-shell.tsx` và `role-shells.tsx` (HR, staff, mentor). Ảnh chỉ có ở `ProfileAvatar`, đọc từ `GET /profiles/me` (`avatarUrl`) rồi tải file bằng `qualificationService.readFile` thành blob (cần JWT, không dùng thẳng `<img src>`). Sau khi đổi, `ProfileAvatar` chỉ cập nhật state cục bộ; không có nơi chung cho thanh menu biết. `useAuthStore.user` không có `avatarUrl`.
- **Logo công ty:** trang HR đổi logo (`CompanyLogoField` → `useUploadMyLogo`) ghi công ty mới vào cache `companyKeys.mine(userId)` ngay khi upload xong, nên ô logo, `hr-dashboard`, `company-header` và form JD (đều đọc `useMyCompany`) tự đổi. Mỗi lần upload sinh tên file UUID mới (`/companies/logos/<uuid>.png`, cache 1 ngày) nên không có lỗi trình duyệt giữ ảnh cũ. **Chưa đổi:** thanh menu HR (`work-shell.tsx`, chữ cái đầu của tên) và các cache của bảng việc làm công khai (`jobBoardKeys.search/job/companies/company`, `staleTime` 60 s; recommendations) vẫn giữ logo cũ tới khi hết hạn.
- **Khung kỹ năng ở trang tìm ứng viên:** `<select multiple size={4}>` trong `hr/jobs/[id]/candidates/page.tsx`, lấy danh mục từ `useSkillCatalog`. Bộ lọc `skill-filter.tsx` của bảng việc làm đã có logic gom nhóm theo `skill.group`.
- **Danh mục:** theo `docs/conventions.md` mục 6 là **19 mã**. DB khớp sau profile-service V4 (V4 đổi mã tại chỗ: `UNIT_TESTING`→`TESTING`, `DATA_STRUCTURES_ALGORITHMS`→`DSA`, `TYPESCRIPT`→`CLEAN_CODE`, `NEXTJS`→`AGILE`, `CI_CD`→`SECURITY`, `PROBLEM_SOLVING`→`CLOUD`; V15 xoá `ENGLISH`). Các mã `TYPESCRIPT`, `NEXTJS`, `CI_CD`, `PROBLEM_SOLVING`, `ENGLISH` hiện **không còn** trong danh mục. Id cũ `…0001-000000000017` đã xoá, không dùng lại. Quy ước ghi sẵn: "muốn thêm kỹ năng thì thêm mã mới, không thay mã có sẵn".
- JD chỉ được khai tối đa 20 kỹ năng (`MAX_SKILLS`), giữ nguyên.

## 3. Hướng đã chọn

- **Avatar:** một hook dùng chung (`useMyAvatar`, TanStack Query, khoá `["profile", "avatar"]`), giữ ảnh ở cache. `ProfileAvatar` và thanh menu cùng đọc nó; sau khi lưu hoặc xoá, `ProfileAvatar` cập nhật cache nên thanh menu đổi ngay. Cách khác (đẩy `avatarUrl` vào `useAuthStore`, hoặc gọi lại API khi vào trang) bị loại: store lưu localStorage và chỉ nạp lúc đăng nhập nên dễ lệch; tải lại khi vào trang thì không phản ứng tức thì.
- **Khối kỹ năng:** tách phần gom nhóm của `skill-filter.tsx` thành hàm dùng chung, rồi vẽ mỗi nhóm một khối với các chip bấm chọn. Chỉ đổi giao diện, không đổi cách gọi API.
- **Danh mục:** thêm bằng migration profile-service mới (không sửa V2 để giữ checksum Flyway), kèm cập nhật `docs/conventions.md` mục 6.

## 4. Thiết kế

### 4.1 Avatar trên thanh menu (chỉ ứng viên)

- `useMyAvatar()` đọc `GET /profiles/me` (đã có `candidateProfileService`), rồi tải blob qua `qualificationService.readFile`, trả `{ src | null, isLoading }`. Chỉ chạy khi vai trò là `CANDIDATE` và đã đăng nhập. Thu hồi `objectURL` khi đổi hoặc rời.
- Thanh menu ứng viên (`CandidateActions` trong `public-header.tsx`): có `src` thì vẽ `<img>` tròn trong `.candidate-avatar`, không có hoặc lỗi tải thì giữ chữ cái đầu như hiện nay. Không hiện lỗi cho người dùng khi ảnh không tải được.
- `ProfileAvatar`: dùng cùng hook; sau `saveAvatar`, `setQueryData` bằng `avatarUrl` mới (tải lại blob) hoặc `null` khi xoá. Giữ nguyên kiểm tra tệp (JPG/PNG, tối đa 5 MB) và thông báo hiện có.
- Khi đăng xuất hoặc đổi tài khoản, cache xoá theo `userId` như `useSkillCatalog` đã làm (khoá có `userId`), để không lộ ảnh người trước.
- HR, staff, mentor: không đổi, tiếp tục hiện chữ cái đầu (chưa có tính năng đổi avatar cho họ). Nếu sau này có, cùng hook này dùng lại được.

### 4.2 Khung kỹ năng thành nhiều khối (`hr/jobs/[id]/candidates`)

Thay `<select multiple>` bằng `SkillBlockFilter`:

```
Kỹ năng            Đã chọn 3   [Bỏ chọn tất cả]
┌ Backend (2) ────────────┐ ┌ Frontend ────────────────┐
│ [Java ✓] [Spring Boot ✓]│ │ [HTML/CSS] [JavaScript]  │
│ [SQL] [REST API]        │ │ [ReactJS]                │
└─────────────────────────┘ └──────────────────────────┘
┌ DevOps (1) ─────────────┐ ┌ Foundations ─────────────┐
│ [Git ✓] [Docker] [Linux]│ │ [OOP] [DSA] [Clean code] │
└─────────────────────────┘ └──────────────────────────┘
```

- Mỗi nhóm `skill.group` một khối, tiêu đề có số kỹ năng đã chọn trong nhóm. Chip là nút `aria-pressed`, bàn phím chọn được bằng Tab/Space.
- Lưới khối co theo bề rộng (nhiều cột khi rộng, một cột khi hẹp). Nhóm theo thứ tự xuất hiện đầu tiên trong danh mục, giống `skill-filter.tsx`.
- Dòng đầu cho biết tổng số kỹ năng đã chọn và nút "Bỏ chọn tất cả". Trạng thái tải lỗi hay danh mục rỗng giữ thông báo như hiện tại.
- `skillIds` trong state và tham số gửi lên `useJobCandidates` không đổi, nên backend không đổi.
- Không có ô tìm kiếm: danh mục sau khi mở rộng (khoảng 45 kỹ năng, 7 nhóm: 5 nhóm hiện có cộng Database và Mobile) vẫn hiện hết được trên một màn hình.

### 4.3 Mở rộng danh mục kỹ năng IT

**Chạm `docs/conventions.md` mục 6** (đã được nhóm đồng ý; sửa bảng mã và câu "19 mã"). Không chạm `docs/mock-contract.md`.

Migration `V18__more_it_skills.sql` của profile-service: chỉ `INSERT` (cú pháp chạy được trên PostgreSQL và H2), id cố định `00000000-0000-0000-0001-0000000000NN` từ `21` trở đi (bỏ qua `17`), `WHERE NOT EXISTS` theo `code` để chạy lại không trùng. Không đổi hay xoá mã nào đang có. Danh sách do tôi đề xuất, đã bỏ các mục trùng nghĩa với mã có sẵn (`TESTING`, `AGILE`, `SECURITY`, `CLOUD`):

| Nhóm | Mã mới (tên) |
| --- | --- |
| Backend | `PYTHON` Python, `NODEJS` Node.js, `CSHARP_DOTNET` C#/.NET, `PHP` PHP, `GO` Go, `HIBERNATE_JPA` Hibernate/JPA, `MICROSERVICES` Microservices, `GRAPHQL` GraphQL |
| Frontend | `TYPESCRIPT` TypeScript, `NEXTJS` Next.js, `VUEJS` Vue.js, `ANGULAR` Angular, `TAILWIND_CSS` Tailwind CSS, `REDUX` Redux |
| Database (nhóm mới) | `POSTGRESQL` PostgreSQL, `MYSQL` MySQL, `MONGODB` MongoDB, `REDIS` Redis |
| DevOps | `CI_CD` CI/CD, `KUBERNETES` Kubernetes, `AWS` AWS, `NGINX` Nginx, `JENKINS` Jenkins |
| Foundations | `DESIGN_PATTERNS` Design Patterns, `PROBLEM_SOLVING` Giải quyết vấn đề |
| Mobile (nhóm mới) | `KOTLIN_ANDROID` Kotlin/Android |

Tổng cộng 26 mã mới, danh mục thành 45 mã. Bốn mã `TYPESCRIPT`, `NEXTJS`, `CI_CD`, `PROBLEM_SOLVING` từng thuộc id cũ rồi được V4 đổi tên; ở đây chúng là **hàng mới với id mới**, không liên quan điểm hay bằng chứng cũ.

Hệ quả cần biết:
- Kỹ năng mới chưa có ánh xạ LMS/Khảo thí/PM nên **chưa ai có `verified_score` cho chúng**; JD đòi kỹ năng mới sẽ cho điểm khớp 0 với mọi ứng viên cho tới khi có điểm. Thêm ánh xạ phải sửa `docs/mock-contract.md` và `mock/`, **không nằm trong phạm vi này**; nếu muốn, hỏi riêng.
- Danh sách nhóm trong bộ lọc việc làm, bộ chọn kỹ năng của JD (`job-skills-step.tsx`, đang tìm theo ô nhập) và hồ sơ tự khai đều lấy từ `GET /skills`, nên tự thấy kỹ năng mới. Cần kiểm tra giao diện còn gọn khi có 45 mục.
- Vị trí mẫu của DT-01 chỉ dùng 19 mã hiện có nên không bị ảnh hưởng.

## 5. Tác động tài liệu và chỗ cần dừng

| Tài liệu | Tác động |
| --- | --- |
| `docs/mock-contract.md` | **Không chạm.** Nếu cần ánh xạ kỹ năng mới sang mock, dừng và hỏi |
| `docs/conventions.md` | **Chạm ở M3** (mục 6: bảng mã và số lượng). Nhóm đã đồng ý; vẫn nên nêu rõ trong PR |
| `docs/api/hs02-openapi.yaml`, `HS-02-self-skills.md` | Cập nhật nếu có ví dụ liệt kê danh mục kỹ năng |

Việc này là yêu cầu sửa giao diện, không có trang task riêng; dùng mã `UI-01` (mã giao diện đã có, nhánh `feature/UI-01-sua-giao-dien` từng dùng) để qua kiểm tra tên nhánh của CI (`scripts/check-feature-branch.sh`: `feature/<mã>-<tên>`, không cho tiền tố `fix/`). Một nhánh `feature/UI-01-skills-avatar-logo` từ `origin/test` cho cả M1, M1b, M2, M3, PR vào `test`.

## 6. Các milestone

### M1: Avatar trên thanh menu ứng viên
Chạy: `npm run dev`, đăng nhập ứng viên mẫu, đổi ảnh ở `/candidate/profile`, nhìn thanh menu không tải lại trang. `type-check`, `lint`, `build` sạch.
1. `useMyAvatar()` (hook + khoá query theo `userId`), thu hồi object URL khi đổi hoặc rời.
2. Thanh menu ứng viên: vẽ ảnh khi có, giữ chữ cái đầu khi không có hoặc lỗi tải.
3. CSS `.candidate-avatar` cho ảnh tròn đúng kích thước, `object-fit: cover`.
4. `ProfileAvatar` dùng chung hook, cập nhật cache sau lưu và xoá.
5. Giữ nguyên kiểm tra tệp và thông báo lỗi hiện có của `ProfileAvatar`.
6. Kiểm tra: xoá ảnh thì thanh menu về chữ cái đầu; đăng xuất rồi đăng nhập tài khoản khác không thấy ảnh cũ.
7. Playwright (mock API): ảnh hiện trên thanh menu sau khi đổi; ảnh lỗi thì còn chữ cái; chụp màn hình trước và sau.

### M1b: Logo công ty trên thanh menu HR và làm mới cache logo
Chạy: `npm run dev`, đăng nhập HR mẫu, đổi logo ở `/hr/company`, nhìn thanh menu HR và `/jobs`, `/companies/<id>` không tải lại trang. `type-check`, `lint`, `build` sạch.
1. `WorkShell` nhận thêm cấu hình tuỳ chọn để hiện ô logo công ty thay chữ cái đầu ở chip tài khoản; chỉ bật cho `HR_CONFIG` (staff, mentor, admin giữ chữ cái đầu).
2. Trong `HeaderActions` (chỉ khi `user.role === "HR"`) đọc `useMyCompany(true, { refetchOnMount: false })` (cache `companyKeys.mine`, nên không gọi lại `GET /companies/me` ở mỗi lần đổi trang dù `HeaderActions` remount theo `pathname`).
3. Vẽ bằng `CompanyMark` kích thước nhỏ (cỡ `.hr-avatar`); chưa có logo, đang tải hoặc lỗi thì giữ chữ cái đầu của tên người dùng như hiện nay, không hiện lỗi ở thanh menu.
4. CSS `.hr-avatar` chứa ảnh logo (`overflow: hidden`, `object-fit: contain`, nền trắng); nhớ `hr-shell.css` nằm ngoài `@layer`.
5. `useUploadMyLogo`: sau `setQueryData` còn `invalidateQueries` cho các khoá `["job-board"]` (search, job, companies, company, recommendations nếu có) để trang công khai tải lại logo mới ở lần xem kế tiếp.
6. Rà soát các màn hình logo khác (`company-public-view`, `job-board`, `job-recommendations`, `job-preview-card`) xem còn nơi nào giữ logo trong state cục bộ thay vì cache; sửa nếu có (kết quả rà soát ghi vào PR).
7. Hồi quy: `HeaderActions` gọi thêm `GET /companies/me` ở mọi trang HR, trong khi nhiều spec HR chưa mock đường này (`hr-workspace`, `dn04-work-shell`, `ut02-*`, `dn03-hr-*`). Hook phải im lặng khi lỗi hoặc rỗng (không alert, không lỗi console, không `retry`), và chạy lại toàn bộ spec HR để xác nhận không spec nào gãy.
8. Playwright (mock API): đổi logo ở `/hr/company` thì thanh menu có `<img>` logo mới; chuyển sang `/hr` rồi `/companies/<id>` vẫn đúng logo mới; công ty chưa có logo thì chip vẫn là chữ cái đầu; chụp màn hình trước và sau.

### M2: Khung kỹ năng thành nhiều khối ở trang tìm ứng viên
Chạy: `npm run dev`, mở `/hr/jobs/<id>/candidates` bằng HR mẫu. `type-check`, `lint`, `build` sạch.
1. Tách hàm gom nhóm kỹ năng dùng chung (từ `skill-filter.tsx`), bảo đảm bộ lọc việc làm không đổi hành vi.
2. Component `SkillBlockFilter`: khối theo nhóm, chip `aria-pressed`, đếm theo nhóm.
3. Dòng tổng số đã chọn và nút "Bỏ chọn tất cả".
4. CSS lưới khối co giãn, hợp ngôn ngữ thiết kế trang HR hiện tại.
5. Thay `<select multiple>` trong `hr/jobs/[id]/candidates/page.tsx`, giữ `skillIds` và `useJobCandidates` nguyên.
6. Trạng thái tải, lỗi, danh mục rỗng; chọn/bỏ chọn bằng bàn phím.
7. Playwright (mock API): chọn hai kỹ năng thì request có đúng `skillIds`; chụp màn hình trước và sau.

### M3: Mở rộng danh mục kỹ năng IT (chạm `docs/conventions.md`)
Chạy: `mvn -f server/pom.xml -pl services/profile-service -am clean test`; chạy profile-service với Postgres thì `GET /skills` trả 45 mục. Sau khi đã được nhóm đồng ý (xem mục 5).
1. `V18__more_it_skills.sql`: 26 `INSERT` theo mục 4.3, id cố định từ `…21`, `WHERE NOT EXISTS` theo `code`.
2. Test migration (H2): đủ 45 mã, mã không trùng, id không đụng id có sẵn kể cả `…17`, chạy lại không sinh bản ghi trùng.
3. Rà soát: tìm trong code, test và fixture mọi chỗ ghi cứng số 19 hoặc 20 kỹ năng, hoặc dùng các mã `TYPESCRIPT`/`NEXTJS`/`CI_CD`/`PROBLEM_SOLVING`/`ENGLISH`, rồi sửa cho đúng.
4. Cập nhật `docs/conventions.md` mục 6: số lượng và bảng mã (đánh dấu rõ phần mới).
5. Cập nhật ví dụ danh mục trong tài liệu API HS-02 và OpenAPI nếu có.
6. Kiểm tra giao diện với 45 kỹ năng: bảng việc làm (`skill-filter`), bước kỹ năng của form JD, hồ sơ tự khai và trang tìm ứng viên (M2).
7. Chạy toàn bộ `mvn -f server/pom.xml clean test`; ghi kết quả.

## 7. Để người thực thi quyết định
- Tên lớp CSS, kích thước avatar, màu chip trong khối kỹ năng theo ngôn ngữ thiết kế hiện có.
- Có đặt `useMyAvatar` ở `hooks/` hay cạnh `profile/avatar.tsx`; có chuyển chữ cái đầu thành component dùng chung hay không.
- Kiểm tra giao diện bằng tay hay thêm spec Playwright (repo có `web/e2e`, nhưng chưa có bộ chạy test đơn vị cho frontend).

## 8. Điểm tôi tự quyết, cần bạn kiểm
1. Avatar chỉ cho ứng viên; HR, staff, mentor giữ chữ cái đầu.
2. Danh sách 26 kỹ năng và nhóm của chúng ở mục 4.3 (do tôi đề xuất, bỏ 4 mục trùng với mã có sẵn).
3. Tái dùng mã `TYPESCRIPT`, `NEXTJS`, `CI_CD`, `PROBLEM_SOLVING` cho hàng mới, id mới.
4. Hai nhóm mới: Database, Mobile.
5. Kỹ năng mới chưa có `verified_score` (không sửa mock).
6. Không có ô tìm kiếm trong khối kỹ năng ở trang tìm ứng viên.
7. Mã `UI-01` là mã tôi chọn vì không có trang task; bạn đổi được nếu nhóm có mã khác (phải khớp mẫu của CI).
8. M1b: chip tài khoản HR hiện logo công ty thay chữ cái đầu (HR không có avatar cá nhân); staff, mentor, admin không đổi.
9. M1b: làm mới logo ở trang công khai bằng `invalidateQueries` khi HR của công ty đó đổi logo trong cùng trình duyệt, không đẩy realtime sang người khác.
