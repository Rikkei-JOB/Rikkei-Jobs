# DG-03: Chỉ số năng lực tổng hợp và huy hiệu đã xác thực

Ngày: 2026-12-15. Trạng thái: **đã duyệt** (3 quyết định ở mục 8 đã chốt; chưa có plan, chưa có nhánh, chưa commit).
Phụ thuộc: HS-01 (`recomputeSkills`, `verified_score`), NT-12 (`score_weights`, `change_logs`, `/admin/*`), DT-01 (vị trí mục tiêu ở learning-service).

## 1. Mục tiêu và lý do

Hôm nay `verified_score` của một kỹ năng là trung bình có trọng số của *từng bằng chứng* (trọng số lấy từ `skill_mappings`, bằng chứng cũ hơn 1 năm bị nhân 0.5). Chưa có khái niệm "nguồn nào đóng góp bao nhiêu". DG-03 đổi sang: tính điểm riêng từng nguồn, rồi gộp các nguồn theo trọng số admin cấu hình; thêm chỉ số chung theo vị trí mục tiêu, huy hiệu tự cấp/thu hồi, và điểm admin chỉnh tay có lý do.

**Mục tiêu**
- Mỗi con số trên hồ sơ giải thích được: "kỹ năng này 83 vì LMS 85 (30%), EXAM 80 (20%)".
- Đổi trọng số ở NT-12 thì chỉ số của mọi ứng viên đổi theo, không cần thao tác tay.
- Huy hiệu luôn khớp điểm hiện tại: đủ điều kiện thì có, hết đủ thì bị thu hồi, lịch sử còn nguyên.
- Admin chỉnh tay luôn để lại dấu vết (ai, lý do, điểm cũ/mới).

**Không làm (non-goals)**
- Màn hình admin sửa huy hiệu hay quy tắc huy hiệu (chỉ seed 2 huy hiệu; admin chỉ chỉnh điểm qua API, có `.http`).
- Màn hình admin chỉnh điểm trên web (ticket chỉ yêu cầu FE ở hồ sơ). Màn sửa trọng số là NT-12, đã có.
- Đổi công thức khớp JD (DN-06) hay phân tích khoảng thiếu (DT-01) ngoài việc chúng đọc `verified_score` mới.

**Anti-goal:** điểm sai âm thầm. Điểm tự khai (`SELF`) lọt vào điểm xác thực, hoặc huy hiệu còn sau khi điểm đã hạ, là thất bại dù test xanh.

## 2. Hiện trạng đã đọc (và khác với ticket)

- Mọi thứ về điểm nằm trong **profile-service** (`SkillProfileService`, `SkillScoreCalculator`, `Internship.finalScore`, `score_weights`, `change_logs`). Mọi đường ghi bằng chứng (đồng bộ nguồn, mentor, LMS course, admin sửa bằng chứng) đều đi qua `recomputeFromEvidences`, nên đó là **điểm chốt duy nhất** để móc `recomputeComposite` và xét huy hiệu. Tên `recomputeComposite` trong ticket thực chất là thay thân hàm này.
- `score_weights` **đã có** từ NT-12 (V17, `ScoreWeightService`, `PUT /admin/score-weights`, tổng phải bằng 100, ghi `change_logs`). DG-03 không tạo bảng.
- ⚠ **Trọng số mặc định lệch**: V17 seed `30/30/25/15` (LMS/EXAM/INTERNSHIP/MENTOR), ticket nói `30/20/25/25`.
- ⚠ **Công thức HS-01 đổi nghĩa**: ví dụ trong `docs/hs01-independent-backend.md` (Java candidate1: 82.058824) sẽ thành `(85×30 + 80×20)/50 = 83`. Test và tài liệu HS-01, ví dụ trong `docs/matching.md`, test DN-06/DT-01 dùng số cũ phải rà lại.
- Đã có `PUT /admin/evidences/{id}` (sửa điểm một bằng chứng). Điểm chỉnh tay của DG-03 khác: ghi đè **điểm kỹ năng cuối**, không đụng bằng chứng.
- Vị trí mục tiêu nằm ở **learning-service** (`candidate_targets`, `position_skills`, DT-01). Profile-service chưa có đường đọc nó.
- `Internship.finalScore` có ở profile-service. Ticket ghi ngưỡng "≥ 7" (thang 10); cần xác nhận thang lưu thực tế khi viết plan.
- Gateway: `/profiles/**` đã có route. Nhưng route `identity-auth` đứng đầu và bắt trọn `/api/v1/admin/users/**` về identity-service, còn route `profile` chỉ liệt kê từng đường admin. Nên `PUT/DELETE/GET /admin/users/{id}/skills/{skillId}/score` qua gateway sẽ ra 404 nếu không thêm route (M2). `GatewayRoutesTest` assert cứng đúng 9 route.
- `V17` chỉ gán `updated_by` cho dòng có trọng số đổi thật, nên một dòng chưa từng đổi vẫn có `updated_by IS NULL` dù admin đã sửa các dòng khác. Đổi lẻ từng dòng ở V23 có thể làm tổng khác 100.
- `recomputeFromEvidences` đang xoá `skill_scores` khi kỹ năng không còn bằng chứng và không có `self_score`; sẽ xoá nhầm điểm chỉnh tay (M2 xử lý).
- Trang công khai `/p/[token]` không có JWT và không biết `userId`, chỉ gọi `GET /profile/public/{token}`; huy hiệu phải nhúng vào `CvDtos.PublicProfile`.
- `internships.final_score` lưu thang 0–10 (CHECK ở V21), khớp ngưỡng 7.

## 3. Các hướng đã cân nhắc

| Cách | Nội dung | Đánh đổi |
| --- | --- | --- |
| **A (đề xuất)** | Thay thân `recomputeFromEvidences`: tính theo nguồn rồi gộp; huy hiệu và điểm chỉnh tay xử lý trong cùng giao dịch dưới khoá hồ sơ sẵn có | Một điểm chốt, không thể có đường ghi bỏ sót; đổi số của HS-01 (phải sửa test cũ) |
| B | Giữ `verified_score` HS-01, thêm cột `composite_score` riêng | Không đụng test cũ, nhưng hai con số trên một kỹ năng, DN-06/DT-01 phải chọn dùng cái nào. Trái ý ticket ("ghi lại `verified_score`") |
| C | Tính tổng hợp lúc đọc, không lưu | Không lưu thì huy hiệu và tìm ứng viên (NT-16) không dựa vào được; chậm hơn |

Đề xuất A, vì ticket muốn `verified_score` là con số duy nhất và các service khác đã đọc nó.

## 4. Thiết kế

### 4.1 Công thức

Với mỗi (user, kỹ năng):
1. Gom bằng chứng `verified` (không `SELF`) theo nguồn: `LMS`, `EXAM`, `INTERNSHIP`, `MENTOR`.
2. `điểm_nguồn` = công thức HS-01 hiện có (`SkillScoreCalculator`: trọng số mapping × hệ số thời gian) áp riêng cho bằng chứng của nguồn đó. Giữ nguyên calculator, chỉ gọi 4 lần.
3. `điểm_kỹ_năng = Σ(điểm_nguồn × W_nguồn) / Σ(W_nguồn có dữ liệu)`, `W` đọc từ `score_weights`. Nguồn không có bằng chứng thì không vào mẫu số. Nguồn có trọng số 0 thì không góp vào điểm, nhưng vẫn được đếm là "có dữ liệu" khi xét huy hiệu (xem 4.4). Nếu mọi nguồn có dữ liệu đều có trọng số 0 thì mẫu số bằng 0: kỹ năng không có điểm xác thực (như chưa có bằng chứng).
4. Làm tròn 6 chữ số như HS-01; bậc (`BASIC/FAIR/GOOD/EXCELLENT`) lấy từ giá trị chưa làm tròn.

Ví dụ tính tay đưa vào PR (một kỹ năng, 3 nguồn): LMS 85, EXAM 80, MENTOR 70, bỏ INTERNSHIP (không có dữ liệu), trọng số mặc định 30/20/25/25: `(85×30 + 80×20 + 70×25) / (30+20+25) = 5900/75 = 78.666667`, bậc `GOOD`. Đổi MENTOR thành 15 và EXAM thành 30 (`30/30/25/15`) thì `(2550+2400+1050)/75 = 80`.

### 4.2 Điểm chỉnh tay

`PUT /admin/users/{id}/skills/{skillId}/score {score, reason}` (ADMIN). `score` 0..100; `reason` bắt buộc, không rỗng sau khi cắt khoảng trắng (thiếu là `400 BAD_REQUEST`, message tiếng Việt, theo `FieldValidationException` đang dùng). Ghi một dòng `score_adjustments`; dòng đang hiệu lực (`removed_at IS NULL`) trước đó của cặp này được đóng lại. Điểm chỉnh tay **thay** `verified_score` và `level` của kỹ năng đó trong mọi lần tính sau, cho tới khi admin bỏ. Kỹ năng có dòng chỉnh tay hiệu lực không bị xoá khỏi `skill_scores` dù không còn bằng chứng.

Bổ sung ngoài ticket (ticket nói "cho tới khi admin bỏ" nhưng không có endpoint bỏ): `DELETE /admin/users/{id}/skills/{skillId}/score` đóng dòng hiệu lực (`removed_at`) và tính lại; cùng `GET .../score/history`. Mỗi thao tác cũng ghi `change_logs` (entity `SCORE_ADJUSTMENT`, thêm vào CHECK). `old_score` lấy điểm hiện hiệu lực lúc sửa.

### 4.3 Chỉ số năng lực chung

Trung bình `verified_score` các kỹ năng của vị trí mục tiêu (DT-01), kèm bậc. Kỹ năng của vị trí mà ứng viên chưa có điểm **tính là 0** (cùng cách DT-01 tính `readiness`; cần kiểm lại code khi viết plan). Chỉ tính cho mục tiêu loại `POSITION`. Chưa chọn mục tiêu, hoặc mục tiêu là `JOB` (JD đổi theo từng tin nên chỉ số không so sánh được), thì `score` là `null` kèm `reason` (`NO_TARGET` hoặc `JOB_TARGET`) và FE hiện lời mời chọn một vị trí mục tiêu. Tính lúc đọc, không lưu: profile-service gọi learning-service qua endpoint nội bộ mới `GET /internal/users/{userId}/target-skills` (`X-Internal-Key`, theo mẫu `HttpProfileSkillClient`), trả `targetType`, tên mục tiêu và danh sách `skillId`, dùng lại `TargetRequirementResolver`. Chuỗi bảo mật riêng cho `/internal/**` kiểm `X-Internal-Key` (learning-service đang dùng `SecurityConfig` mặc định của common-core, bắt JWT mọi request). Lỗi gọi learning thì chỉ số chung là `null` kèm `unavailable`, không làm hỏng cả trang hồ sơ.

### 4.4 Huy hiệu

- `badges(id, code unique, name, icon, rule jsonb)`. `rule` có `type` và tham số; cột `JSONB` chưa có tiền lệ INSERT trên H2 `MODE=PostgreSQL` (dễ bị bọc thành chuỗi JSON), nên parser xử lý cả trường hợp `JsonNode.isTextual()`, và nếu H2 vẫn lỗi thì lưu `rule` dạng `TEXT` rồi parse bằng Jackson; mỗi `type` có một bộ đánh giá (strategy) trong code. Hai type: `SKILL_SCORE {skillCode, minScore, minSources}` và `INTERNSHIP_FINAL_SCORE {minScore}`. Type lạ khi đọc thì bỏ qua và ghi log, không làm lỗi tính điểm.
- Seed: "Java Thành thạo" = `JAVA ≥ 85`, `minSources 2`; "Hoàn thành IOC" = `INTERNSHIP_FINAL_SCORE ≥ 7`.
- `user_badges(user_id, badge_id, granted_at, revoked_at)`. Đạt mà chưa có dòng hiệu lực thì thêm dòng; không còn đạt thì đặt `revoked_at`; đạt lại thì thêm dòng mới (lịch sử giữ nguyên).
- "Số nguồn" = số nguồn có bằng chứng xác thực cho kỹ năng đó. Điều kiện điểm dùng `verified_score` hiệu lực (kể cả điểm chỉnh tay).
- Xét huy hiệu **sau** khi ghi điểm, trong cùng giao dịch và cùng khoá hồ sơ. Đồng bộ thực tập cập nhật `finalScore` phải cũng đi qua điểm chốt (kiểm lại khi viết plan).
- `GET /profiles/{userId}/badges`: cùng quy tắc quyền xem như `GET /profiles/{userId}/skills` (chủ hồ sơ, hoặc hồ sơ công khai đã duyệt; còn lại `404`). Trả huy hiệu đang có, mỗi cái kèm `rule` dưới dạng mô tả đọc được và `grantedAt`; có `?includeRevoked=true` chỉ dành cho chủ hồ sơ (người khác bị bỏ qua tham số). ADMIN **không** vượt quy tắc riêng tư ở đường này; admin xem lịch sử huy hiệu qua `GET /admin/users/{id}/badges?includeRevoked=true` (`@PreAuthorize(Roles.ADMIN)`, theo kiểu `/admin/profiles/{userId}` của NT-12). Thêm `GET /profiles/me/badges` cho `CANDIDATE`, đồng bộ với `/profiles/me/skills`. Trang công khai `/p/[token]` nhận huy hiệu đang hiệu lực qua `PublicProfile` (kể cả `hidden()`), không gọi endpoint JWT.

### 4.5 Đổi trọng số thì chỉ số đổi theo

Sau khi giao dịch `PUT /admin/score-weights` **đã commit** (tách thành bước riêng, không gọi `REQUIRES_NEW` bên trong `update`, vì sẽ đọc lại trọng số cũ), tính lại mọi ứng viên, từng người một giao dịch riêng dưới khoá hồ sơ của người đó, đồng bộ trong request. Tập người dùng lấy `DISTINCT user_id` từ cả `skill_evidences` (xác thực, khác `SELF`) lẫn `skill_scores`, phòng nguồn có trọng số 0 vừa tăng lên. Với quy mô hiện tại (vài trăm đến vài nghìn hồ sơ) là chấp nhận được; nếu chậm thì chuyển sang job nền, ghi trong rủi ro.

### 4.6 API trả thêm cho FE

`GET /profiles/{userId}/skills` thêm trường, không đổi trường cũ: `sources: [{source, score, weight, share}]` (`share` = phần đóng góp theo điểm, `score×W/ΣW`), `manual: {score, reason, createdAt} | null`. Thêm `GET /profiles/{userId}/composite` và `GET /profiles/me/composite` cho chỉ số chung (`{score, level, targetName, reason?, unavailable?}`).

### 4.7 FE (web, hồ sơ ứng viên)

Khối trên đầu tab kỹ năng: số lớn + bậc, dưới là tên vị trí mục tiêu. Dải huy hiệu; bấm mở hộp thoại hiện điều kiện đạt, đạt từ lúc nào. Mỗi kỹ năng có chú thích (tooltip) liệt kê đóng góp từng nguồn; điểm chỉnh tay hiện nhãn "Đã điều chỉnh". Mở rộng `skill-profile.tsx` và `interface/skill.ts`, TanStack Query qua `src/services/api.ts`.

## 5. Chạm tài liệu bảo vệ

- ⚠ `docs/conventions.md`: **có thể**. Endpoint nội bộ mới ở learning-service (M4) nằm trong "hợp đồng API nội bộ"; nếu bảng đó liệt kê endpoint nội bộ thì M4 task 1 dừng và hỏi bạn trước khi sửa. Mã vai trò không đổi.
- `docs/mock-contract.md`: **không chạm** (không gọi hệ thống ngoài mới).
- Tài liệu khác sẽ sửa tự do: `docs/hs01-independent-backend.md`, `docs/matching.md` (nếu có số cũ), `docs/api/` (OpenAPI mới).

## 6. Các milestone

Mỗi milestone để hệ thống ở trạng thái chạy và test xanh (`mvn -f server/pom.xml -pl services/profile-service -am test`), có thể merge dù các milestone sau chưa làm. Thứ tự bắt buộc: M1 → M2 → M3; M4 độc lập với M2/M3; M5 cần M1–M4; M6 cuối.

### M1: Công thức tổng hợp theo nguồn (BE lõi)
Kết quả: `verified_score` đã tính theo nguồn; đổi trọng số làm điểm đổi theo.
1. Migration `V23`: đặt lại cả 4 dòng thành `30/20/25/25` chỉ khi `NOT EXISTS` dòng nào có `updated_by IS NOT NULL`; admin đã sửa thì giữ nguyên. *(heavy: schema)*
2. `CompositeScoreCalculator`: nhóm theo nguồn, gọi `SkillScoreCalculator` từng nguồn, gộp theo trọng số.
3. Đọc `score_weights` một lần mỗi lần tính (không truy vấn theo kỹ năng).
4. Thay thân `recomputeFromEvidences` dùng calculator mới; giữ `SELF` ngoài điểm xác thực.
5. DTO `SkillProfileView` thêm `sources[]` (cộng thêm, không đổi trường cũ).
6. Tính lại toàn bộ ứng viên sau khi `PUT /admin/score-weights` đã commit (bước tách riêng, xem 4.5).
7. Cập nhật test HS-01/NT-12/DN-06/DT-01 dùng số cũ; sửa `docs/hs01-independent-backend.md`.
8. Test ví dụ tính tay 3 nguồn (78.666667) và test đổi trọng số → chỉ số đổi.

### M2: Điểm chỉnh tay có lý do
Kết quả: admin chỉnh/bỏ điểm một kỹ năng qua API, có lịch sử.
1. Migration `score_adjustments` (+ mở rộng CHECK `change_logs.entity`). *(heavy: schema)*
2. Entity, repository.
3. `ScoreAdjustmentService`: đặt, bỏ, xem lịch sử; đảm bảo tối đa một dòng hiệu lực dưới khoá hồ sơ (H2 không có chỉ mục riêng phần nên không dựa vào chỉ mục).
4. Móc vào `recomputeFromEvidences`: có dòng hiệu lực thì ghi đè điểm và bậc.
5. Controller `PUT/DELETE/GET .../score`, `@PreAuthorize(Roles.ADMIN)`.
6. Validation lý do (thiếu → `400`, tiếng Việt), `score` ngoài 0..100 → `400`, kỹ năng/người dùng không tồn tại → `404`.
7. Ghi `change_logs`.
8. Gateway: route `/api/v1/admin/users/*/skills/**` về profile-service, đặt trước `identity-auth`; sửa `GatewayRoutesTest` (10 route). *(heavy)*
9. `recomputeFromEvidences` giữ kỹ năng có dòng chỉnh tay hiệu lực dù hết bằng chứng; kiểm người dùng tồn tại cho `404`.
10. Test: không lý do → 400; có lý do → lịch sử đủ; điểm chỉnh tay sống sót qua recompute (kể cả hết bằng chứng); bỏ rồi quay lại điểm tính; quyền (CANDIDATE → 403); gọi qua gateway không ra 404.

### M3: Huy hiệu (BE)
Kết quả: huy hiệu cấp/thu hồi tự động, đọc qua API.
1. Migration `badges`, `user_badges` + seed 2 huy hiệu, kèm test Flyway trên H2 cho cột `rule`. *(heavy: schema)*
2. Entity, repository.
3. Giao diện `BadgeRule` + hai bộ đánh giá; bộ phân tích `rule` json.
4. `BadgeService.evaluate(userId)`: cấp, thu hồi, cấp lại.
5. Móc sau ghi điểm trong `recomputeFromEvidences`; kiểm đường đồng bộ thực tập có đi qua đó.
6. `GET /profiles/{userId}/badges`, `GET /profiles/me/badges`, `GET /admin/users/{id}/badges` + DTO + quyền (xem 4.4).
7. Test: đủ điều kiện → cấp; hạ điểm dưới ngưỡng → thu hồi, dòng cũ còn; đạt lại → dòng mới; chỉ 1 nguồn → không cấp `Java Thành thạo`.
8. Test quyền xem (người lạ, hồ sơ riêng, kể cả ADMIN → 404 ở `/profiles`; `includeRevoked` chỉ chủ hồ sơ). Nhúng huy hiệu vào `PublicProfile` cho trang công khai.
9. Dữ liệu mẫu: thêm vào `ProfileDemoDataSeeder` một ứng viên đạt và một chưa đạt.

### M4: Chỉ số năng lực chung (liên service)
Kết quả: `GET /profiles/{userId}/composite`.
1. ⚠ Kiểm `docs/conventions.md` về endpoint nội bộ; nếu phải sửa thì dừng hỏi bạn.
2. learning-service: `GET /internal/users/{userId}/target-skills` (`X-Internal-Key`, chuỗi bảo mật riêng cho `/internal/**`), chỉ mục tiêu `POSITION`, test.
3. profile-service: `client/` `LearningTargetClient` theo mẫu `HttpInternshipFeedbackClient` (timeout ngắn, fallback `unavailable`), URL qua `LEARNING_SERVICE_URL`; thêm biến vào `compose.yaml` và `.env.example`.
4. `CompositeIndexService`: trung bình, kỹ năng thiếu = 0, không mục tiêu → `null`.
5. Controller `/profiles/{userId}/composite` và `/profiles/me/composite` + DTO, quyền như `/skills`.
6. Xử lý learning lỗi/chậm: timeout ngắn, trả `null` + `unavailable`.
7. Test (client giả): có mục tiêu, không mục tiêu, thiếu kỹ năng, learning lỗi.

### M5: Giao diện hồ sơ (FE)
Kết quả: hồ sơ ứng viên có chỉ số chung, huy hiệu và chú thích nguồn.
1. Kiểu TypeScript và hook TanStack Query cho `composite`, `badges`, `sources`.
2. Khối chỉ số chung (số lớn + bậc + vị trí mục tiêu; trạng thái chưa có mục tiêu, đang lỗi).
3. Dải huy hiệu + trạng thái rỗng.
4. Hộp thoại điều kiện đạt của huy hiệu.
5. Tooltip đóng góp từng nguồn trên mỗi kỹ năng.
6. Nhãn "Đã điều chỉnh" khi có `manual`.
7. Trang công khai `/p/[token]` hiện huy hiệu từ `PublicProfile` (chỉ xem).
8. Thêm nhãn `SCORE_ADJUSTMENT` ở `interface/admin.ts` và `admin-format.tsx` để `/admin/change-logs` không hiện badge trống; kiểm `web/e2e` (mock `[]` mặc định: đọc `/composite` bằng `typeof data?.score === "number"`).
9. `npm run type-check && npm run lint && npm run build`; chụp ảnh màn hình.

### M6: Tài liệu, dữ liệu mẫu, PR
1. `docs/api/dg03-openapi.yaml` cho endpoint mới và trường mới.
2. `docs/api/DG-03.http` (đủ luồng: đổi trọng số, chỉnh tay, bỏ, huy hiệu).
3. `docs/api/DG-03-composite-badges.md`: công thức, ví dụ tính tay khớp API, cách chạy, dữ liệu mẫu.
4. Ảnh màn hình vào `docs/screenshots/`.
5. Cập nhật `docs/database/erd.md` cho các bảng mới.
6. Chạy `mvn -f server/pom.xml clean test` toàn bộ (vì đổi số ảnh hưởng nhiều service).
7. Nhánh `feature/DG-03-composite-badges` (đã tạo từ `test`), PR `[DG-03] …` vào `test`, nêu người review.

## 7. Rủi ro
- Đổi nghĩa `verified_score` làm lệch số ở DN-06, DT-01, tìm ứng viên NT-16: M1 task 7 rà hết; PR nêu rõ.
- Tính lại toàn bộ khi đổi trọng số có thể chậm khi hồ sơ nhiều: đo ở M1, chuyển sang job nền nếu cần.
- Bốn mức bậc cố định; ngưỡng huy hiệu nằm trong json, đổi cần migration.

## 8. Quyết định đã chốt
1. Trọng số mặc định đổi thành `30/20/25/25` (migration chỉ đổi dòng chưa ai sửa).
2. Kỹ năng của vị trí mà ứng viên chưa có điểm tính là 0 trong chỉ số chung.
3. Làm thêm `DELETE` và `GET history` cho điểm chỉnh tay.
4. ADMIN không vượt quy tắc riêng tư ở `/profiles/{id}/badges`; xem lịch sử huy hiệu qua `/admin/users/{id}/badges`.
5. Chỉ số chung chỉ tính cho mục tiêu `POSITION`; `JOB` trả `null` kèm lý do.
