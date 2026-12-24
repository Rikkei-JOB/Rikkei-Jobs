# DG-03 · Chỉ số năng lực tổng hợp và huy hiệu đã xác thực

| Mục | Giá trị |
| --- | --- |
| Mã task | DG-03 |
| Service | `profile-service` (8082) qua `api-gateway` (8080); gọi nội bộ `learning-service` (8084) |
| Frontend | `/candidate/profile` (khối chỉ số chung, dải huy hiệu, popover đóng góp nguồn, nhãn `"Đã điều chỉnh"`), trang hồ sơ công khai `/p/[token]` và nhãn `SCORE_ADJUSTMENT` ở `/admin/change-logs` |
| Phụ thuộc | HS-01 (`skill_scores`, `SkillScoreCalculator`), HS-04 (`PublicProfile` `/profile/public/{token}`), NT-12 (`score_weights`, `change_logs`, `/admin/*`), DT-01 (vị trí mục tiêu ở `learning-service`) |
| OpenAPI | [dg03-openapi.yaml](dg03-openapi.yaml) |
| Request mẫu | [DG-03.http](DG-03.http) |
| Thiết kế | [spec DG-03](../superpowers/specs/2026-12-15-dg-03-composite-badges-design.md) |

## 1. Mục tiêu và phạm vi

Đã làm trong phạm vi DG-03:

- Tổng hợp điểm xác thực (`verified_score`) của từng kỹ năng theo 4 nguồn bằng chứng đã xác thực (`LMS`, `EXAM`, `INTERNSHIP`, `MENTOR`) dựa trên trọng số cấu hình trong `score_weights` (mặc định `30/20/25/25`), đồng thời trả kèm đóng góp chi tiết của từng nguồn (`sources: [{source, score, weight, share}]`) để giải thích con số trên hồ sơ.
- Khi quản trị viên đổi trọng số ở `PUT /admin/score-weights` (NT-12), hệ thống tự động tính lại đồng bộ điểm kỹ năng và xét lại huy hiệu cho mọi ứng viên mà không cần thao tác tay.
- Tính chỉ số năng lực chung (`composite`) theo vị trí mục tiêu (`POSITION`) hiện tại của ứng viên qua `learning-service`, trả kèm các trạng thái giải thích rõ ràng khi chưa có mục tiêu hoặc dịch vụ mục tiêu tạm gián đoạn.
- Tự động cấp, thu hồi và cấp lại huy hiệu đã xác thực (`JAVA_PROFICIENT`, `IOC_COMPLETED`) ngay khi điểm thay đổi; hiển thị huy hiệu trên hồ sơ ứng viên và trang hồ sơ công khai `/p/[token]`.
- Cho phép `ADMIN` đặt, bỏ và tra cứu lịch sử điểm chỉnh tay có lý do bắt buộc qua API, lưu đầy đủ dấu vết vào `score_adjustments` và `change_logs`.

Ngoài phạm vi (không làm):

- Không có màn hình quản trị viên chỉnh điểm kỹ năng trên web (`ADMIN` thao tác qua API / [DG-03.http](DG-03.http); màn hình chỉnh trọng số nguồn điểm đã có từ NT-12).
- Không có màn hình hay API quản trị viên thêm, sửa danh mục huy hiệu hoặc quy tắc cấp huy hiệu trên web (hai huy hiệu là dữ liệu seed trong migration).
- Không thay đổi công thức độ khớp JD (DN-06) hay phân tích khoảng thiếu (DT-01) ngoài việc các chức năng đó đọc `verified_score` theo công thức gộp nguồn mới.

## 2. Cơ sở dữ liệu

Schema `profile` của `profile-service`, gồm bảng `score_weights` và `change_logs` đã có từ NT-12 (`V17__admin_settings_and_audit.sql`) cùng ba migration mới `V23__default_score_weights.sql`, `V24__score_adjustments.sql` và `V25__badges.sql`. Sơ đồ quan hệ đầy đủ xem tại [erd.md](../database/erd.md).

| Bảng (Migration) | Cột và kiểu dữ liệu | Ý nghĩa, khoá, ràng buộc và chỉ mục |
| --- | --- | --- |
| `score_weights` (NT-12 `V17`, đặt lại mặc định ở `V23`) | `source VARCHAR(20) PK`, `weight NUMERIC(5, 2) NOT NULL`, `updated_by UUID`, `updated_at TIMESTAMP WITH TIME ZONE NOT NULL` | `source`: mã nguồn xác thực (`CHECK source IN ('LMS', 'EXAM', 'INTERNSHIP', 'MENTOR')`). `weight`: trọng số phần trăm của nguồn (`CHECK 0..100`, tổng 4 nguồn bằng `100` kiểm ở tầng API). `updated_by`: UUID của `ADMIN` sửa dòng đó gần nhất (`NULL` khi còn nguyên dữ liệu seed, không FK vật lý tới `users.id`), `updated_at`: thời điểm cập nhật. `V23` đặt lại cả 4 dòng về mặc định `30/20/25/25` (`LMS = 30`, `EXAM = 20`, `INTERNSHIP = 25`, `MENTOR = 25`) chỉ khi toàn bảng chưa có dòng nào có `updated_by IS NOT NULL`; nếu `ADMIN` đã từng sửa thì giữ nguyên toàn bộ |
| `score_adjustments` (`V24__score_adjustments.sql`) | `id UUID PK`, `user_id UUID NOT NULL`, `skill_id UUID NOT NULL`, `old_score NUMERIC(20, 6)`, `new_score NUMERIC(20, 6) NOT NULL`, `reason VARCHAR(1000) NOT NULL`, `admin_id UUID NOT NULL`, `created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL`, `removed_at TIMESTAMP(6) WITH TIME ZONE`, `removed_by UUID` | Lưu lịch sử điểm chỉnh tay theo cặp `(user_id, skill_id)`. `old_score`: điểm `verified_score` hiệu lực ngay trước khi chỉnh (`NULL` nếu trước đó chưa có điểm xác thực, `CHECK NULL OR 0..100`); `new_score`: điểm chỉnh tay (`CHECK 0..100`); `reason`: lý do bắt buộc (`CHECK LENGTH(TRIM(reason)) > 0`); `admin_id`: UUID quản trị viên thực hiện; `created_at`: thời điểm đặt điểm; `removed_at`: thời điểm hết hiệu lực (`NULL` = đang hiệu lực, khác `NULL` = đã gỡ bằng `DELETE` hoặc bị thay thế bởi lần `PUT` mới). `skill_id` có FK tới `skills(id)`; `user_id` và `admin_id` tham chiếu logic `users.id` (không FK chéo service). Ràng buộc tối đa một dòng `removed_at IS NULL` cho mỗi cặp `(user_id, skill_id)` được bảo đảm ở tầng service dưới khoá hồ sơ. Chỉ mục: `idx_score_adjustments_user_skill_created (user_id, skill_id, created_at)`, `idx_score_adjustments_user (user_id)` |
| `change_logs` *(mở rộng ở `V24`)* | Cột `entity VARCHAR(40) NOT NULL` (các cột khác giữ nguyên từ NT-12) | `V24` cập nhật ràng buộc `ck_change_logs_entity` bổ sung giá trị `'SCORE_ADJUSTMENT'` (`entity_id = userId`, `field = score:<MÃ_KỸ_NĂNG>`, `reason` là lý do khi `PUT` và `NULL` khi `DELETE`) |
| `badges` (`V25__badges.sql`) | `id UUID PK`, `code VARCHAR(50) NOT NULL UNIQUE`, `name VARCHAR(200) NOT NULL`, `icon VARCHAR(100)`, `rule JSONB NOT NULL` | Danh mục huy hiệu đã xác thực. `code`: mã định danh duy nhất (`JAVA_PROFICIENT`, `IOC_COMPLETED`); `name`: tên hiển thị tiếng Việt; `icon`: mã biểu tượng giao diện (`award`, `graduation-cap`, có thể `NULL`); `rule`: JSON cấu hình bộ quy tắc xét cấp (`type` và các tham số ngưỡng). Seed sẵn 2 huy hiệu mẫu ở `V25` |
| `user_badges` (`V25__badges.sql`) | `id UUID PK`, `user_id UUID NOT NULL`, `badge_id UUID NOT NULL`, `granted_at TIMESTAMP(6) WITH TIME ZONE NOT NULL`, `revoked_at TIMESTAMP(6) WITH TIME ZONE` | Ghi nhận từng lần cấp huy hiệu cho ứng viên. `badge_id` có FK tới `badges(id)`; `user_id` tham chiếu logic `users.id` (không FK chéo service); `granted_at`: thời điểm cấp; `revoked_at`: thời điểm thu hồi (`NULL` = đang hiệu lực; `CHECK revoked_at IS NULL OR revoked_at >= granted_at`). Khi đạt lại sau khi đã bị thu hồi, hệ thống chèn dòng mới để giữ nguyên lịch sử cũ. Chỉ mục: `idx_user_badges_user_badge (user_id, badge_id)`, `idx_user_badges_badge (badge_id)` |

## 3. API

Các endpoint hồ sơ và quản trị đi qua `api-gateway` tại `http://localhost:8080/api/v1` (gateway bỏ tiền tố `/api/v1` và chuyển tới `profile-service` cổng 8082; riêng nhánh `/api/v1/admin/users/*/skills/**` và `/api/v1/admin/users/*/badges` đi qua route gateway `profile-admin-user-skills` đứng trước route `identity-auth`). Thành công trả thẳng DTO JSON camelCase; lỗi trả `{code, message, errors?}` tiếng Việt. Đặc tả đầy đủ xem tại [dg03-openapi.yaml](dg03-openapi.yaml) và kịch bản gọi mẫu tuần tự tại [DG-03.http](DG-03.http).

| Endpoint | Vai trò / Quyền | Mô tả và phản hồi thành công | Mã lỗi |
| --- | --- | --- | --- |
| `GET /profiles/me/skills` | `CANDIDATE` | `200` `SkillProfile[]`: danh sách kỹ năng của người gọi (từ claim `sub`), bổ sung `sources[{source, score, weight, share}]` và `manual{score, reason, createdAt}\|null` | `401 UNAUTHORIZED`, `403 FORBIDDEN` / `MUST_CHANGE_PASSWORD` |
| `GET /profiles/{userId}/skills` | JWT hợp lệ (chủ hồ sơ hoặc hồ sơ công khai đã duyệt) | `200` `SkillProfile[]`: giống `/profiles/me/skills`, nhưng `manual.reason` chỉ hiện với chủ hồ sơ và `ADMIN` — người xem công khai khác nhận `manual.reason = null` (vẫn thấy `manual.score`); hồ sơ không tồn tại hoặc đang riêng tư đều trả `404` (kể cả khi người gọi là `ADMIN`) | `400 BAD_REQUEST`, `401 UNAUTHORIZED`, `403 FORBIDDEN` / `MUST_CHANGE_PASSWORD`, `404 NOT_FOUND` |
| `GET /profiles/me/composite` | `CANDIDATE` | `200` `CompositeIndex` `{score, level, targetName, reason, unavailable}`: chỉ số năng lực chung theo vị trí mục tiêu của người gọi (luôn HTTP `200` kể cả khi chưa có điểm hoặc `learning-service` lỗi) | `401 UNAUTHORIZED`, `403 FORBIDDEN` / `MUST_CHANGE_PASSWORD` |
| `GET /profiles/{userId}/composite` | JWT hợp lệ (chủ hồ sơ hoặc hồ sơ công khai đã duyệt) | `200` `CompositeIndex`: kiểm tra quyền hiển thị hồ sơ trước khi gọi `learning-service` | `400 BAD_REQUEST`, `401 UNAUTHORIZED`, `403 FORBIDDEN` / `MUST_CHANGE_PASSWORD`, `404 NOT_FOUND` |
| `GET /profiles/me/badges?includeRevoked=` | `CANDIDATE` | `200` `Badge[]` `[{badgeId, code, name, icon, condition, grantedAt, revokedAt}]`; mặc định chỉ trả huy hiệu đang hiệu lực, `includeRevoked=true` trả kèm cả huy hiệu đã thu hồi | `400 BAD_REQUEST`, `401 UNAUTHORIZED`, `403 FORBIDDEN` / `MUST_CHANGE_PASSWORD` |
| `GET /profiles/{userId}/badges?includeRevoked=` | JWT hợp lệ (chủ hồ sơ hoặc hồ sơ công khai đã duyệt) | `200` `Badge[]`: `includeRevoked=true` chỉ có tác dụng khi người gọi là chính chủ hồ sơ (`userId == sub`); người xem khác bị bỏ qua tham số này; `ADMIN` gọi hồ sơ riêng vẫn nhận `404` | `400 BAD_REQUEST`, `401 UNAUTHORIZED`, `403 FORBIDDEN` / `MUST_CHANGE_PASSWORD`, `404 NOT_FOUND` |
| `GET /admin/users/{userId}/badges?includeRevoked=` | `ADMIN` | `200` `Badge[]`: tra cứu huy hiệu của ứng viên bất kỳ (kể cả hồ sơ riêng tư và huy hiệu đã thu hồi khi `includeRevoked=true`) | `400 BAD_REQUEST`, `401 UNAUTHORIZED`, `403 FORBIDDEN`, `404 NOT_FOUND` (`"Không tìm thấy ứng viên"`) |
| `PUT /admin/users/{userId}/skills/{skillId}/score` | `ADMIN` | Body `{score, reason}`. `200` `ScoreAdjustment`: đặt điểm chỉnh tay `0..100`, đóng dòng chỉnh tay cũ (nếu có), tính lại điểm, xét lại huy hiệu và ghi `change_logs` | `400 VALIDATION_ERROR` (thiếu/rỗng `reason`, `reason` > 1000 ký tự, thiếu `score`, `score` ngoài `0..100`), `400 BAD_REQUEST`, `401 UNAUTHORIZED`, `403 FORBIDDEN`, `404 NOT_FOUND` (ứng viên hoặc kỹ năng không tồn tại) |
| `DELETE /admin/users/{userId}/skills/{skillId}/score` | `ADMIN` | `200` `ScoreAdjustment`: đóng dòng điểm chỉnh tay đang hiệu lực (`removedAt = now`), tính lại điểm từ bằng chứng gốc, xét lại huy hiệu và ghi `change_logs` | `400 BAD_REQUEST`, `401 UNAUTHORIZED`, `403 FORBIDDEN`, `404 NOT_FOUND` (ứng viên/kỹ năng không tồn tại, hoặc `"Kỹ năng này chưa có điểm chỉnh tay"`) |
| `GET /admin/users/{userId}/skills/{skillId}/score/history` | `ADMIN` | `200` `ScoreAdjustment[]`: toàn bộ lịch sử chỉnh tay của cặp `(userId, skillId)` xếp mới nhất trước (`[]` khi cặp hợp lệ nhưng chưa từng chỉnh) | `400 BAD_REQUEST`, `401 UNAUTHORIZED`, `403 FORBIDDEN`, `404 NOT_FOUND` (ứng viên hoặc kỹ năng không tồn tại) |
| `PUT /admin/score-weights` | `ADMIN` | Body `{weights[4], reason?}`. `200` `ScoreWeights` `{weights, total, updatedAt}`: lưu trọng số 4 nguồn (tổng bằng `100`), sau khi commit tính lại đồng bộ toàn bộ hồ sơ | `400 VALIDATION_ERROR` (tổng khác `100`, thiếu/lặp/sai nguồn, quá 2 chữ số thập phân, `reason` > 500 ký tự), `401 UNAUTHORIZED`, `403 FORBIDDEN` |
| `GET /profile/public/{token}` | Công khai (`permitAll`, không cần JWT) | `200` `PublicProfile`: bổ sung mảng `badges: PublicBadge[]` `[{code, name, icon, condition, grantedAt}]` chỉ gồm huy hiệu đang hiệu lực (`[]` khi `visible = false`) | `404 NOT_FOUND` (`"Không tìm thấy hồ sơ"`) |
| `GET /internal/users/{userId}/target-skills` *(nội bộ `learning-service` 8084, **KHÔNG qua gateway**)* | Header `X-Internal-Key` (không dùng JWT) | `200` `TargetSkills` `{targetType, targetName, skillIds}`: trả loại mục tiêu hiện tại, tên vị trí mục tiêu và danh sách UUID kỹ năng của vị trí | `400 BAD_REQUEST`, `401 UNAUTHORIZED` (`"Khoá dịch vụ nội bộ không hợp lệ."`) |

### Endpoint nội bộ `GET /internal/users/{userId}/target-skills`

- **Không qua gateway:** `api-gateway` không mở đường dẫn `/internal/**`. `profile-service` gọi trực tiếp `learning-service` tại `http://localhost:8084` (cấu hình qua `LEARNING_SERVICE_URL`).
- **Xác thực bằng `X-Internal-Key`:** không yêu cầu Bearer JWT (nhờ đó người xem khác khi mở hồ sơ đã công khai vẫn đọc được chỉ số chung mà không cần JWT của chủ hồ sơ). `LearningSecurityConfig` chỉ mở riêng mẫu `GET /internal/users/*/target-skills` và đối chiếu hằng thời gian (`MessageDigest.isEqual`) header `X-Internal-Key` với `INTERNAL_SERVICE_KEY` (mặc định môi trường dev là `dev-internal-key`). **Khoá cấu hình trên server rỗng hoặc chỉ chứa khoảng trắng sẽ từ chối tất cả lời gọi với `401 UNAUTHORIZED`.**
- **Hành vi khi lỗi liên service:** nếu `learning-service` tắt, quá hạn kết nối/đọc hoặc lệch `INTERNAL_SERVICE_KEY`, `LearningTargetClient` của `profile-service` bắt lỗi và `GET /profiles/*/composite` vẫn trả HTTP `200` với `{score: null, level: null, targetName: null, reason: null, unavailable: true}` để không làm hỏng trang hồ sơ kỹ năng.

## 4. Công thức

### 4.1 Điểm nguồn và điểm kỹ năng đã xác thực (`verified_score`)

Với mỗi cặp `(user_id, skill_id)`:

1. **Tách theo 4 nguồn xác thực:** chỉ lấy các bằng chứng có `verified = true` và gom theo nguồn `LMS`, `EXAM`, `INTERNSHIP`, `MENTOR`. **Bằng chứng tự khai `SELF` không bao giờ đi vào điểm xác thực** (chỉ lưu riêng ở `self_score`, không có mặt trong `sources`, không tham gia tính chỉ số chung hay xét huy hiệu).
2. **Điểm từng nguồn (`điểm_nguồn`):** áp dụng công thức HS-01 (`SkillScoreCalculator`) riêng cho tập bằng chứng của nguồn đó:
   ```text
   hệ_số_thời_gian = 1    nếu recordedAt >= thời_điểm_tính - 1 năm lịch UTC
                     0.5  nếu cũ hơn 1 năm
   điểm_nguồn = Σ(score × weight_mapping × hệ_số_thời_gian) / Σ(weight_mapping × hệ_số_thời_gian)
   ```
3. **Gộp các nguồn theo trọng số cấu hình (`score_weights`):**
   ```text
   verified_score = Σ(điểm_nguồn × trọng_số_nguồn) / Σ(trọng_số_nguồn_có_dữ_liệu)
   share_nguồn    = (điểm_nguồn × trọng_số_nguồn) / Σ(trọng_số_nguồn_có_dữ_liệu)
   ```
   - **Nguồn không có bằng chứng xác thực không đưa vào mẫu số.** Ví dụ trọng số mặc định `30/20/25/25` nhưng kỹ năng không có bằng chứng `MENTOR` (`25`) thì mẫu số là `30 + 20 + 25 = 75`, không phải `100`.
   - Nếu mọi nguồn có dữ liệu đều đang đặt trọng số `0` (mẫu số bằng `0`) hoặc không có bằng chứng xác thực nào thì `verifiedScore = null`, `level = null`.
4. **Làm tròn và phân bậc:** `verifiedScore`, `score` của nguồn và `share` đều làm tròn `6` chữ số thập phân (`HALF_UP`). Bậc năng lực (`level`) được xét trên **giá trị phân số chưa làm tròn**: `< 40` → `BASIC` (Cơ bản), `40 .. < 70` → `FAIR` (Khá), `70 .. < 85` → `GOOD` (Tốt), `>= 85` → `EXCELLENT` (Xuất sắc).

### 4.2 Điểm chỉnh tay của quản trị viên (`manual`)

- Khi một kỹ năng có bản ghi `score_adjustments` đang hiệu lực (`removed_at IS NULL`), giá trị `new_score` **ghi đè trực tiếp `verified_score` và `level`** của kỹ năng đó trong mọi lần tính lại (kể cả sau khi đổi trọng số nguồn hay khi không còn bằng chứng gốc), cho tới khi `ADMIN` gỡ bằng `DELETE /admin/users/{userId}/skills/{skillId}/score`.
- Trường `manual` trong `SkillProfile` trả `{score, reason, createdAt}`, trong khi mảng `sources` vẫn giữ nguyên đóng góp tính từ bằng chứng gốc để người xem đối chiếu.
- **Hiển thị `reason`:** lý do chỉnh tay chỉ trả cho chủ hồ sơ và `ADMIN`. Người xem khác mở hồ sơ đã công khai qua `GET /profiles/{userId}/skills` nhận `manual.reason = null` (vẫn thấy `manual.score`), tránh lộ ghi chú nội bộ của quản trị viên.
- **Dấu vết khi gỡ/thay thế:** khi `ADMIN` gỡ (`DELETE`) hoặc thay thế (lần `PUT` mới) một dòng chỉnh tay, hệ thống ghi `removed_at = now` và `removed_by = adminId` trên dòng cũ, nên lịch sử (`GET .../score/history`) luôn biết ai đã đóng mỗi dòng, kể cả khi điểm cũ và mới bằng nhau (trường hợp `change_logs` có thể bỏ qua).

### 4.3 Chỉ số năng lực chung (`composite`)

- Tính trực tiếp lúc đọc (không lưu bảng riêng): bằng **trung bình cộng `verified_score` của tất cả kỹ năng thuộc vị trí mục tiêu** (`Σ verified_score / số_kỹ_năng_vị_trí`), làm tròn `6` chữ số thập phân (`HALF_UP`) và phân bậc trên tỷ số chưa làm tròn.
- **Kỹ năng thiếu tính `0`:** kỹ năng thuộc vị trí mục tiêu mà ứng viên chưa có `verified_score` (hoặc chỉ có `self_score`) được tính là `0`. Nếu kỹ năng đang có điểm chỉnh tay thì dùng chính `verified_score` đã được chỉnh tay đó.
- **Chỉ tính cho mục tiêu loại `POSITION`**; mọi trạng thái trả về đều có mã HTTP `200`:
  - `targetType = POSITION` và vị trí có kỹ năng yêu cầu: trả `score`, `level`, `targetName`, `reason: null`, `unavailable: false`.
  - `reason = "NO_TARGET"`: ứng viên chưa chọn mục tiêu nghề nghiệp (`score: null`, `level: null`, `targetName: null`, `unavailable: false`).
  - `reason = "JOB_TARGET"`: mục tiêu hiện tại là một tin tuyển dụng cụ thể (`JOB`) nên không tính chỉ số chung (`score: null`, `level: null`, `targetName: null`, `unavailable: false`).
  - `reason = "NO_SKILLS"`: vị trí mục tiêu loại `POSITION` chưa được cấu hình kỹ năng nào (`score: null`, `level: null`, `targetName: "<tên vị trí>"`, `unavailable: false`).
  - `unavailable = true`: không đọc được mục tiêu từ `learning-service` (`score: null`, `level: null`, `targetName: null`, `reason: null`, `unavailable: true`).

## 5. Ví dụ tính tay khớp API

### 5.1 Điểm kỹ năng 3 nguồn: ứng viên C1 (`lms-sv-001`) × `JAVA` (trọng số mặc định `30/20/25/25`)

Ứng viên C1 (`userId = 6de4a69d-ffb7-48f3-a9ad-04b88a77d1bf`) ở kỹ năng `JAVA` (`skillId = 00000000-0000-0000-0001-000000000001`) có một bằng chứng tự khai `SELF = 98` (chỉ lưu ở `selfScore: 98`, loại khỏi phép tính xác thực), không có bằng chứng `MENTOR`, và có dữ liệu ở 3 nguồn xác thực `LMS`, `EXAM`, `INTERNSHIP`:

| Nguồn | Điểm nguồn (`score`) | Trọng số (`weight`) | Tích `score × weight` | Phần đóng góp `share` |
| --- | --- | --- | --- | --- |
| `LMS` | `85` | `30` | `85 × 30 = 2550` | `2550 / 75 = 34` |
| `EXAM` | `80` | `20` | `80 × 20 = 1600` | `1600 / 75 = 21.333333` |
| `INTERNSHIP` | `85` | `25` | `85 × 25 = 2125` | `2125 / 75 = 28.333333` |
| `MENTOR` | *(không có bằng chứng)* | *(25 — không vào mẫu số)* | — | — |

Các bước tính tay:

1. Tổng trọng số các nguồn có dữ liệu (mẫu số): `30 + 20 + 25 = 75` (không chia cho `100` vì không có bằng chứng `MENTOR`).
2. Tử số: `2550 + 1600 + 2125 = 6275`.
3. Điểm xác thực: `6275 / 75 = 83.666667` (làm tròn 6 chữ số thập phân `HALF_UP`; giá trị gốc `< 85` và `>= 70` nên `level = "GOOD"`). Tổng 3 giá trị `share` đã làm tròn là `34 + 21.333333 + 28.333333 = 83.666666` (lệch chữ số thứ 6 do làm tròn từng phần tử độc lập; `verifiedScore` được tính trực tiếp từ `6275 / 75`).

Phản hồi JSON thật của phần tử `JAVA` từ `GET /api/v1/profiles/me/skills` của C1:

```json
{
  "skill": {
    "id": "00000000-0000-0000-0001-000000000001",
    "code": "JAVA",
    "name": "Java",
    "group": "Backend",
    "active": true
  },
  "verifiedScore": 83.666667,
  "selfScore": 98,
  "level": "GOOD",
  "evidences": [
    {
      "id": "681a9e3d-56e6-4407-b047-32cb68dffa4f",
      "source": "SELF",
      "title": "Tự khai",
      "score": 98,
      "recordedAt": "2026-12-10T02:20:06.085027Z",
      "verified": false
    },
    {
      "id": "0dc79c55-7f94-4c04-80b4-c41d6a3fa312",
      "source": "LMS",
      "title": "Lập trình Java",
      "score": 85,
      "recordedAt": "2026-12-03T02:41:31.733248Z",
      "verified": true
    },
    {
      "id": "24f43523-3fdb-4c33-aa78-c73a311c97b5",
      "source": "INTERNSHIP",
      "title": "IOC Java Backend 09/2026 – Hệ thống đặt lịch phòng họp",
      "score": 85,
      "recordedAt": "2026-10-23T10:00:00Z",
      "verified": true
    },
    {
      "id": "13483bdc-949b-4704-bea0-e16a59245060",
      "source": "EXAM",
      "title": "Thi Java (mẫu điểm chính thức)",
      "score": 80,
      "recordedAt": "2026-10-20T01:00:00Z",
      "verified": true
    },
    {
      "id": "94e1a95e-b5ba-47fc-8757-d3747255a9bf",
      "source": "EXAM",
      "title": "Bài thi EX-JAVA-2026-10",
      "score": 80,
      "recordedAt": "2026-10-20T01:00:00Z",
      "verified": true
    },
    {
      "id": "3064d1fe-e6ac-45c5-b8e2-455150b244ed",
      "source": "LMS",
      "title": "Lập trình Java (mẫu đã chốt)",
      "score": 85,
      "recordedAt": "2026-10-01T08:00:00Z",
      "verified": true
    }
  ],
  "sources": [
    { "source": "LMS", "score": 85, "weight": 30, "share": 34 },
    { "source": "EXAM", "score": 80, "weight": 20, "share": 21.333333 },
    { "source": "INTERNSHIP", "score": 85, "weight": 25, "share": 28.333333 }
  ],
  "manual": null
}
```

### 5.2 Ví dụ đổi trọng số nguồn điểm (`30/20/25/25` → `50/10/15/25`)

Khi `ADMIN` gọi `PUT /api/v1/admin/score-weights` đổi trọng số thành `LMS = 50`, `EXAM = 10`, `INTERNSHIP = 15`, `MENTOR = 25` (`total = 100.00`, `reason = "Tăng trọng số LMS để thử DG-03"`):

- **C1 (`lms-sv-001`) × `JAVA`:** mẫu số các nguồn có dữ liệu là `50 + 10 + 15 = 75`:
  - `LMS`: `(85 × 50) / 75 = 56.666667`
  - `EXAM`: `(80 × 10) / 75 = 10.666667`
  - `INTERNSHIP`: `(85 × 15) / 75 = 17`
  - Điểm `JAVA` mới: `(85 × 50 + 80 × 10 + 85 × 15) / 75 = 84.333333` (`GOOD`, trước khi đổi là `83.666667`).
  - Chỉ số năng lực chung của C1 giảm từ `70.139278` (`GOOD`) xuống `69.835306` (`FAIR`) do các kỹ năng nhiều nguồn khác của vị trí (`SPRING_BOOT`, `SQL`) có điểm `LMS` thấp hơn `INTERNSHIP`.
- **C3 (`lms-sv-003`) × `JAVA`** (3 nguồn `LMS = 55`, `EXAM = 45`, `MENTOR = 68`, không có `INTERNSHIP`):
  - Trước khi đổi (`30/20/25/25`, mẫu số `30 + 20 + 25 = 75`): `(55 × 30 + 45 × 20 + 68 × 25) / 75 = (1650 + 900 + 1700) / 75 = 4250 / 75 = 56.666667` (`FAIR`; `share`: `LMS 22`, `EXAM 12`, `MENTOR 22.666667`), chỉ số chung `32.439103` (`BASIC`).
  - Sau khi đổi (`50/10/15/25`, mẫu số `50 + 10 + 25`): `(55 × 50 + 45 × 10 + 68 × 25) / (50 + 10 + 25) = 57.647059` (`FAIR`; `share`: `LMS 32.352941`, `EXAM 5.294118`, `MENTOR 20`), chỉ số chung tăng lên `32.561652` (`BASIC`).
- **C2 (`lms-sv-002`):** các kỹ năng thuộc vị trí `Java Backend Fresher` mà C2 có điểm đều chỉ đến từ 1 nguồn (`LMS`), nên chỉ số chung giữ nguyên `36.25` (`BASIC`).
- Khi `ADMIN` khôi phục trọng số về `30/20/25/25`, điểm `JAVA` của C1 trở lại `83.666667` và chỉ số chung trở lại `70.139278`.

### 5.3 Ví dụ chỉ số năng lực chung (kỹ năng thiếu tính `0`)

Vị trí mục tiêu `Java Backend Fresher` gồm **8 kỹ năng**: `JAVA` (`...0001`), `OOP` (`...0013`), `SQL` (`...0003`), `SPRING_BOOT` (`...0002`), `REST_API` (`...0005`), `GIT` (`...0004`), `TESTING` (`...0015`) và `DOCKER` (`...0011`).

Với **C1 (`lms-sv-001`)** ở trọng số mặc định `30/20/25/25`:

- 7 kỹ năng của vị trí đã có điểm xác thực: `JAVA = 83.666667`, `OOP = 80`, `SQL = 82.902098`, `SPRING_BOOT = 79.545455`, `REST_API = 75`, `GIT = 90`, `DOCKER = 70`.
- 1 kỹ năng thiếu điểm xác thực (`TESTING`): tính là `0` (các kỹ năng ngoài vị trí của C1 như `HTML_CSS = 70`, `JAVASCRIPT = 70`, `TEAMWORK = 90`, `COMMUNICATION` tự khai `65` không thuộc vị trí nên không tính).
- Phép tính trung bình 8 kỹ năng:
  ```text
  composite = (83.666667 + 80 + 82.902098 + 79.545455 + 75 + 90 + 0 + 70) / 8
            = 70.139278   (bậc GOOD vì >= 70 và < 85)
  ```
- Tương tự với **C2 (`lms-sv-002`)**: có 4/8 kỹ năng xác thực (`JAVA = 65`, `SQL = 65`, `REST_API = 80`, `GIT = 80`) và 4 kỹ năng thiếu tính `0` (riêng `OOP` có `selfScore = 70` nhưng không có `verifiedScore` nên vẫn tính `0`): `(65 + 0 + 65 + 0 + 80 + 80 + 0 + 0) / 8 = 36.25` (`BASIC`).

Phản hồi JSON thật của `GET /api/v1/profiles/me/composite` cho C1:

```json
{
  "score": 70.139278,
  "level": "GOOD",
  "targetName": "Java Backend Fresher",
  "reason": null,
  "unavailable": false
}
```

## 6. Huy hiệu

### 6.1 Hai huy hiệu seed và điều kiện đạt

| ID | Mã (`code`) | Tên (`name`) | Biểu tượng (`icon`) | Quy tắc (`rule`) | Câu điều kiện hiển thị (`condition`) |
| --- | --- | --- | --- | --- | --- |
| `00000000-0000-0000-0002-000000000001` | `JAVA_PROFICIENT` | Java Thành thạo | `award` | `{"type":"SKILL_SCORE","skillCode":"JAVA","minScore":85,"minSources":2}` | `Kỹ năng JAVA từ 85 điểm trở lên, có ít nhất 2 nguồn xác thực` |
| `00000000-0000-0000-0002-000000000002` | `IOC_COMPLETED` | Hoàn thành IOC | `graduation-cap` | `{"type":"INTERNSHIP_FINAL_SCORE","minScore":7}` | `Điểm tổng kết thực tập IOC từ 7 trở lên (thang 10)` |

### 6.2 Khi nào cấp, thu hồi và cấp lại

- **Điểm chốt đánh giá tự động:** `BadgeService.evaluate(userId)` chạy ngay sau mỗi lần ghi điểm kỹ năng trong cùng giao dịch dưới khoá hồ sơ (đồng bộ nguồn ngoài, mentor đánh giá, khoá học LMS, đổi trọng số nguồn, đặt/bỏ điểm chỉnh tay, đồng bộ thực tập IOC cập nhật `finalScore`).
- **Cách xét điều kiện `JAVA_PROFICIENT`:** điểm so với ngưỡng `85` là `verified_score` đang hiệu lực (kể cả điểm chỉnh tay `manual` nếu có); số nguồn xác thực là số nguồn trong 4 nguồn `LMS`, `EXAM`, `INTERNSHIP`, `MENTOR` có bằng chứng `verified = true` cho kỹ năng `JAVA` (kể cả nguồn đang có trọng số `0`, không đếm `SELF`). Chỉ có 1 nguồn xác thực thì dù điểm `>= 85` cũng không được cấp.
- **Cách xét điều kiện `IOC_COMPLETED`:** ứng viên có bản ghi thực tập IOC với điểm tổng kết `final_score >= 7` trên thang `10` (ví dụ C1 có `finalScore = 8.5`).
- **Cấp mới:** khi ứng viên đạt điều kiện và chưa có dòng hiệu lực (`revoked_at IS NULL`) trong `user_badges`, hệ thống thêm dòng mới với `granted_at = now`, `revoked_at = NULL`.
- **Thu hồi:** khi ứng viên đang có dòng hiệu lực nhưng điểm mới không còn đạt điều kiện, hệ thống gán `revoked_at = now` trên dòng đó (không xoá lịch sử). Ví dụ trên dữ liệu thật của C1: ban đầu `JAVA = 83.666667` chỉ có `IOC_COMPLETED`; khi `ADMIN` chỉnh tay `JAVA = 90`, hệ thống cấp thêm `JAVA_PROFICIENT` (`grantedAt = 2026-12-17T10:11:45.140518Z`, chỉ số chung lên `70.930944`); khi chỉnh tay xuống `60`, chỉ số chung còn `67.180944` (`FAIR`) và `JAVA_PROFICIENT` bị thu hồi ngay (`revokedAt = 2026-12-17T10:12:00.909155Z`). Khi `DELETE` điểm chỉnh tay, `JAVA` quay về `83.666667` (`< 85`) nên huy hiệu vẫn giữ trạng thái đã thu hồi; huy hiệu chỉ tự cấp lại khi điểm tính lại đạt `>= 85` với ít nhất `2` nguồn xác thực.
- **Cấp lại:** nếu một huy hiệu từng bị thu hồi (`revoked_at IS NOT NULL`) sau đó đủ điều kiện trở lại, hệ thống chèn một dòng `user_badges` mới (`revoked_at = NULL`) và giữ nguyên các dòng đã thu hồi trước đó.

### 6.3 Quy tắc quyền xem huy hiệu

- **Chủ hồ sơ (`CANDIDATE`):** xem qua `GET /profiles/me/badges` hoặc `GET /profiles/{userId}/badges` với `userId == sub`; truyền `?includeRevoked=true` để xem cả huy hiệu đã bị thu hồi.
- **Người xem khác có JWT:** chỉ đọc được `GET /profiles/{userId}/badges` khi hồ sơ đã được ứng viên đồng ý công khai và cán bộ phê duyệt; tham số `includeRevoked=true` bị bỏ qua nên chỉ thấy huy hiệu đang hiệu lực.
- **`ADMIN` không vượt quyền riêng tư ở `/profiles/**`:** quản trị viên gọi `GET /profiles/{userId}/badges` của hồ sơ riêng tư (như C2) vẫn nhận `404 NOT_FOUND`. Để xem huy hiệu và lịch sử thu hồi của bất kỳ ứng viên nào, `ADMIN` dùng `GET /admin/users/{userId}/badges?includeRevoked=true`.
- **Trang công khai `/p/[token]` (`GET /profile/public/{token}`):** không cần JWT; mảng `badges` chỉ chứa các huy hiệu đang hiệu lực (`revoked_at IS NULL`), không bao giờ lộ huy hiệu đã thu hồi và trả `[]` nếu hồ sơ đang ẩn (`visible = false`).

## 7. Dữ liệu mẫu

Dữ liệu mẫu được tạo tự động khi chạy `identity-service` ở profile `dev` trước, rồi chạy `profile-service` ở profile `dev` kèm biến môi trường `PROFILE_DEMO_DATA_ENABLED=true`. Cả 3 ứng viên mẫu bên dưới đặt vị trí mục tiêu `Java Backend Fresher` ở trọng số mặc định `30/20/25/25`:

| Ứng viên | Kỹ năng có điểm xác thực (`verifiedScore` · bậc · nguồn `điểm/trọng số/share`) | Kỹ năng chỉ có `selfScore` | Chỉ số chung (`composite`) | Huy hiệu đang có |
| --- | --- | --- | --- | --- |
| **C1 (`lms-sv-001`)**<br>`6de4a69d-ffb7-48f3-a9ad-04b88a77d1bf` | `JAVA`: `83.666667` `GOOD` (`self 98`; `LMS 85/30/34`, `EXAM 80/20/21.333333`, `INTERNSHIP 85/25/28.333333`)<br>`REST_API`: `75` `GOOD` (`LMS 75/30/75`)<br>`SPRING_BOOT`: `79.545455` `GOOD` (`self 75`; `LMS 75/30/40.909091`, `INTERNSHIP 85/25/38.636364`)<br>`SQL`: `82.902098` `GOOD` (`self 81`; `LMS 81.153846/30/44.265734`, `INTERNSHIP 85/25/38.636364`)<br>`DOCKER`: `70` `GOOD` (`LMS 70/30/70`)<br>`GIT`: `90` `EXCELLENT` (`self 60`; `LMS 90/30/90`)<br>`OOP`: `80` `GOOD` (`LMS 80/30/80`)<br>`HTML_CSS`: `70` `GOOD` (`LMS 70/30/70`)<br>`JAVASCRIPT`: `70` `GOOD` (`LMS 70/30/70`)<br>`TEAMWORK`: `90` `EXCELLENT` (`self 90`; `LMS 90/30/90`) | `COMMUNICATION`: `selfScore = 65` (`verifiedScore = null`) | `70.139278` (`GOOD`, `Java Backend Fresher`) | `IOC_COMPLETED` *(chưa có `JAVA_PROFICIENT` vì `JAVA < 85`)* |
| **C2 (`lms-sv-002`)**<br>`c8d8393e-c8ea-48cf-92ff-ca0aadacfa22`<br>*(hồ sơ `PRIVATE`)* | `JAVA`: `65` `FAIR` (`LMS 65/30/65`)<br>`REST_API`: `80` `GOOD` (`LMS 80`)<br>`SQL`: `65` `FAIR` (`self 40`; `LMS 65`)<br>`GIT`: `80` `GOOD`<br>`HTML_CSS`: `90` `EXCELLENT`<br>`JAVASCRIPT`: `88.125` `EXCELLENT`<br>`REACTJS`: `83` `GOOD` (`LMS 85/30/51`, `EXAM 80/20/32`)<br>`TEAMWORK`: `80` `GOOD` (`self 98`) | `DSA`: `self 55`<br>`OOP`: `self 70`<br>`COMMUNICATION`: `self 60` | `36.25` (`BASIC`, `Java Backend Fresher`) | `[]` *(chưa đạt huy hiệu nào)* |
| **C3 (`lms-sv-003`)**<br>`651d49f5-0722-4ef8-83b8-6e2d568c7667` | `JAVA`: `56.666667` `FAIR` (`LMS 55/30/22`, `EXAM 45/20/12`, `MENTOR 68/25/22.666667`)<br>`REST_API`: `72` `GOOD` (`INTERNSHIP 72/25/72`)<br>`SPRING_BOOT`: `72` `GOOD` (`INTERNSHIP 72`)<br>`SQL`: `58.846154` `FAIR` (`self 65`; `LMS 58.846154`)<br>`HTML_CSS`: `50` `FAIR`<br>`JAVASCRIPT`: `50` `FAIR` | `DSA`: `self 50`<br>`OOP`: `self 60`<br>`COMMUNICATION`: `self 60`<br>`TEAMWORK`: `self 70` | `32.439103` (`BASIC`, `Java Backend Fresher`) | `[]` *(chưa đạt huy hiệu nào)* |

> Lưu ý: UUID tài khoản do `identity-service` sinh theo từng database khi seed lần đầu; các UUID trong bảng trên là giá trị của phiên chạy mẫu, còn [DG-03.http](DG-03.http) tự lấy `user.id` động từ phản hồi đăng nhập SSO.

## 8. Lưu ý

- **Ví dụ HS-01 cũ đổi số theo công thức mới:** trước DG-03, `verified_score` gộp phẳng tất cả bằng chứng theo trọng số `skill_mappings`, nên ví dụ `Java` của `candidate1` ở mốc demo 2026-11-11 (`LMS 85` mapping `0.7` và `EXAM 80` mapping `1.0`) ra `82.058824`. Từ DG-03, điểm tính riêng từng nguồn rồi gộp theo `score_weights` (`30/20`), nên ví dụ đó đổi từ `82.058824` thành `(85 × 30 + 80 × 20) / 50 = 83` (`GOOD`), đối chiếu tài liệu [hs01-independent-backend.md](../hs01-independent-backend.md) đã cập nhật ở M1. Trên môi trường dev có đồng bộ thêm bằng chứng thực tập `INTERNSHIP = 85` (trọng số `25`), điểm `JAVA` live của C1 là `83.666667`.
- **`change_logs` bỏ qua dòng khi giá trị trước và sau trùng nhau:** `ChangeLogService.record` chuẩn hoá và so sánh chuỗi `oldValue` với `newValue`; nếu không đổi (ví dụ `PUT /admin/score-weights` giữ nguyên nguồn `MENTOR = 25`, hoặc `ADMIN` đặt điểm chỉnh tay đúng bằng `verified_score` hiện tại) thì không ghi dòng thừa vào `change_logs`, trong khi bảng `score_adjustments` vẫn lưu bản ghi chỉnh tay như bình thường.
- **`ADMIN` vẫn nhận `404` ở hồ sơ riêng tư trên `/profiles/**`:** mọi endpoint `/profiles/{userId}/skills`, `/profiles/{userId}/composite`, `/profiles/{userId}/badges` đều giữ nguyên quy tắc riêng tư của chủ hồ sơ và trả `404 NOT_FOUND` (`"Không tìm thấy hồ sơ năng lực"`) với hồ sơ `PRIVATE`, kể cả khi người gọi là `ADMIN` (ở `/composite` chặn trước khi gọi `learning-service`). `ADMIN` cũng không có hồ sơ ứng viên nên gọi `/profiles/me/*` sẽ nhận `403 FORBIDDEN`.
- **Tính lại sau khi đổi trọng số chạy đồng bộ trong cùng request:** `PUT /admin/score-weights` tách bước lưu cấu hình và bước tính lại thành hai giai đoạn tuần tự — chỉ sau khi giao dịch cập nhật `score_weights` đã commit xong mới lần lượt khoá và tính lại điểm kỹ năng, xét lại huy hiệu cho từng ứng viên (mỗi người một giao dịch riêng) ngay trong request trước khi trả `200`. Cách này tránh đọc nhầm trọng số cũ trước commit và phù hợp quy mô vài trăm đến vài nghìn hồ sơ hiện tại.
- **Thông báo lỗi validation khi `score > 100` ở API chỉnh tay:** ràng buộc Bean Validation trên DTO chặn trước tầng service nên trường `errors.score` trả `"must be less than or equal to 100"` (khớp thực tế trong [dg03-openapi.yaml](dg03-openapi.yaml) và [DG-03.http](DG-03.http)), trong khi lỗi thiếu điểm hoặc thiếu lý do trả thông báo tiếng Việt (`"Phải nhập điểm"`, `"Phải nhập lý do chỉnh điểm"`).

## 9. Giao diện

Trên trang hồ sơ ứng viên (`/candidate/profile`) và trang hồ sơ công khai (`/p/[token]`):

- **Khối "Chỉ số năng lực chung":** đặt đầu khu vực kỹ năng, hiển thị điểm làm tròn 1 chữ số thập phân kèm `/100` (ví dụ `70.1/100`), huy hiệu bậc tiếng Việt (`Cơ bản` / `Khá` / `Tốt` / `Xuất sắc`), dòng `"Vị trí mục tiêu: <tên vị trí>"`, thanh tiến độ `0..100%` và chú thích cách tính. Khi chưa tính được điểm, khối hiển thị đúng từng trạng thái: `NO_TARGET` và `JOB_TARGET` giải thích lý do kèm nút **"Chọn vị trí mục tiêu"** dẫn tới `/candidate/gap-analysis` (với chủ hồ sơ); `NO_SKILLS` báo `"Vị trí mục tiêu chưa có kỹ năng để tính"`; `unavailable = true` báo `"Chưa tính được chỉ số chung lúc này"` kèm nút **"Thử lại"** để gọi lại `/composite` mà không ảnh hưởng danh sách kỹ năng bên dưới.
- **Dải "Huy hiệu đã xác thực":** hiển thị các huy hiệu đang hiệu lực kèm biểu tượng (`award`, `graduation-cap`), hoặc dòng `"Chưa có huy hiệu nào"` khi rỗng. Bấm vào huy hiệu mở hộp thoại hiển thị **"Điều kiện đạt"** và **"Đạt từ"** (`dd/MM/yyyy` theo múi giờ Việt Nam), đóng bằng nút **"Đóng"** hoặc phím `Escape`.
- **Popover nguồn điểm:** mỗi dòng kỹ năng có nút **"Nguồn điểm"** (hỗ trợ cả chuột và bàn phím `Enter` / `Escape`) mở popover `"Điểm <Tên kỹ năng> gồm"`, liệt kê từng nguồn xác thực (`LMS`, `Khảo thí`, `Thực tập`, `Mentor`) với điểm nguồn, phần trăm trọng số, mức đóng góp kèm thanh tỷ lệ ngang và công thức tính.
- **Nhãn "Đã điều chỉnh":** khi kỹ năng có `manual != null`, dòng kỹ năng hiện nhãn cảnh báo **"Đã điều chỉnh"** và trong popover **"Nguồn điểm"** có thêm hộp thông báo điểm quản trị viên đã chỉnh, lý do cùng ngày chỉnh bên dưới đóng góp của các nguồn gốc.
- **Trang công khai `/p/[token]`:** hiển thị khối **"Huy hiệu đã xác thực"** lấy trực tiếp từ trường `badges` của `GET /profile/public/{token}` (không gọi `/badges` yêu cầu JWT), bấm vào từng huy hiệu vẫn xem được hộp thoại điều kiện đạt. Ngoài ra màn `/admin/change-logs` đã có nhãn tiếng Việt cho thực thể `SCORE_ADJUSTMENT`.

Ảnh chụp màn hình thực tế trên dữ liệu mẫu của ứng viên C1 (khung nhìn desktop rộng 1280 px):

![Khối chỉ số năng lực chung 70.1/100 Tốt theo vị trí Java Backend Fresher và dải huy hiệu Hoàn thành IOC của C1](../screenshots/DG-03/01-chi-so-chung-va-huy-hieu.png)

![Hộp thoại chi tiết điều kiện đạt và ngày đạt của huy hiệu Hoàn thành IOC](../screenshots/DG-03/02-hop-thoai-huy-hieu.png)

![Popover đóng góp từng nguồn LMS, Khảo thí và Thực tập vào điểm kỹ năng Java của C1](../screenshots/DG-03/03-dong-gop-nguon.png)

![Nhãn Đã điều chỉnh, hộp thông tin điểm chỉnh tay 90.0 trong popover và hai huy hiệu sau khi admin nâng điểm Java của C1](../screenshots/DG-03/04-da-dieu-chinh.png)

![Trang hồ sơ công khai /p/{token} của C1 hiển thị khối Huy hiệu đã xác thực gồm Java Thành thạo và Hoàn thành IOC](../screenshots/DG-03/05-trang-cong-khai.png)

## 10. Cách chạy

Cần Docker (Postgres, MailHog), JDK 21 + Maven 3.9+, Node 24. Chạy từ gốc repo, mỗi tiến trình dài ở một terminal riêng (theo khung mục Cách chạy của [DT-01-gap-analysis.md](DT-01-gap-analysis.md), có `learning-service` để tính chỉ số chung; nếu muốn thử thêm việc đặt mục tiêu sang JD mẫu `JD7` cho ca `JOB_TARGET` thì bật thêm `company-service` với profile `dev`):

```bash
cp .env.example .env                                                  # nếu chưa có
docker compose --env-file .env -f infra/compose.yaml up -d postgres mailhog
(cd mock && npm ci && npm start)                                      # mock LMS :9000
mvn -f server/pom.xml -pl services/identity-service,services/profile-service,services/learning-service,api-gateway -am install -DskipTests
```

Đặt cùng giá trị `INTERNAL_SERVICE_KEY` cho `profile-service` và `learning-service` rồi khởi chạy các tiến trình (trên PowerShell dùng `$env:INTERNAL_SERVICE_KEY="dev-internal-key"` và đặt `"-Dspring-boot.run.profiles=dev"` trong dấu nháy; không dùng `-am spring-boot:run`):

```bash
export INTERNAL_SERVICE_KEY=dev-internal-key
mvn -f server/services/identity-service/pom.xml spring-boot:run "-Dspring-boot.run.profiles=dev"        # :8081, tài khoản mẫu & /auth/dev/sso-ticket (chạy trước)
PROFILE_DEMO_DATA_ENABLED=true mvn -f server/services/profile-service/pom.xml spring-boot:run "-Dspring-boot.run.profiles=dev"   # :8082, điểm kỹ năng & thực tập mẫu
mvn -f server/services/learning-service/pom.xml spring-boot:run                                         # :8084, mục tiêu vị trí & API nội bộ target-skills
mvn -f server/api-gateway/pom.xml spring-boot:run                                                       # :8080
(cd web && cp .env.example .env.local && npm ci && npm run dev -- --port 3000)                          # http://localhost:3000/candidate/profile
```

Chạy request mẫu và kiểm thử tự động:

- **Chạy [DG-03.http](DG-03.http):** mở bằng IntelliJ HTTP Client hoặc VS Code REST Client và chạy tuần tự từ mục `1` đến mục `7`. Nếu database mới chưa đặt vị trí mục tiêu cho C1/C2, gọi `PUT http://localhost:8080/api/v1/me/target` với `{"positionId": "00000000-0000-0000-0004-000000000001"}` trước mục `2`. Mục `7` ở cuối file tự gỡ điểm chỉnh tay còn lại và khôi phục trọng số về `30/20/25/25` để các lần chạy sau không bị lệch số.
- **Chạy test backend:**
  ```bash
  mvn -f server/pom.xml -pl services/profile-service -am test
  mvn -f server/pom.xml -pl services/learning-service,api-gateway -am test
  mvn -f server/pom.xml clean test
  ```
- **Chạy kiểm tra frontend và Playwright e2e:**
  ```bash
  cd web && npm run type-check && npm run lint && npm run build
  cd web && npx playwright test e2e/dg03-composite-badges.spec.ts
  ```

## 11. Ca kiểm thử và tiêu chí nghiệm thu

Các lớp kiểm thử tự động của DG-03 trong repo:

- **`profile-service`:** `CompositeScoreCalculatorTest`, `CompositeAcceptanceTest`, `ScoreWeightApplyServiceTest`, `DefaultScoreWeightsMigrationTest`, `ScoreAdjustmentMigrationTest`, `ScoreAdjustmentRepositoryTest`, `ScoreAdjustmentServiceTest`, `ScoreAdjustmentApiTest`, `BadgeMigrationTest`, `BadgeRuleParserTest`, `BadgeServiceTest`, `BadgeRecomputeIntegrationTest`, `BadgeApiTest`, `UserBadgeRepositoryTest`, `CompositeIndexServiceTest`, `CompositeApiTest`, `LearningTargetHttpTest`, `ProfileDemoDataSeederTest`.
- **`learning-service`:** `InternalTargetServiceTest`, `InternalTargetApiTest`.
- **`api-gateway`:** `ProfileAdminRouteIntegrationTest`, `GatewayRoutesTest`.
- **Frontend e2e (`web/e2e/`):** `dg03-composite-badges.spec.ts`.

| # | Tiêu chí nghiệm thu / Ca kiểm thử | Kết quả mong đợi | Test / Request mẫu chứng minh |
| --- | --- | --- | --- |
| 1 | Ví dụ tính tay 3 nguồn khớp kết quả API | Kỹ năng nhiều nguồn tính đúng `Σ(điểm nguồn × W) / Σ(W có dữ liệu)` làm tròn 6 chữ số thập phân; nguồn không có bằng chứng không vào mẫu số; `SELF` không đi vào `verifiedScore` hay `sources`; `C1 × JAVA` trả `83.666667` (`GOOD`) với `sources` `34` / `21.333333` / `28.333333` | `CompositeScoreCalculatorTest`, `CompositeAcceptanceTest`, `SkillProfileApiTest`; [DG-03.http](DG-03.http) mục `2.1` |
| 2 | Đổi trọng số nguồn điểm thì chỉ số đổi theo | `PUT /admin/score-weights` từ chối tổng khác `100` với `400 VALIDATION_ERROR`; khi hợp lệ, sau khi commit tự tính lại đồng bộ mọi hồ sơ (`C1 × JAVA`: `83.666667` → `84.333333`, chỉ số chung `70.139278` → `69.835306`; khôi phục `30/20/25/25` trả lại đúng số ban đầu) | `ScoreWeightApplyServiceTest`, `CompositeAcceptanceTest`; [DG-03.http](DG-03.http) mục `3.1`–`3.5`, `7.2` |
| 3 | Tự động cấp, thu hồi và cấp lại huy hiệu | `JAVA_PROFICIENT` chỉ cấp khi `JAVA >= 85` từ ít nhất `2` nguồn xác thực, `IOC_COMPLETED` cấp khi điểm thực tập `>= 7`; nâng điểm qua ngưỡng tự cấp huy hiệu, hạ dưới ngưỡng tự thu hồi (`revokedAt != null`, biến mất khỏi danh sách mặc định và khỏi `/profile/public/{token}`, vẫn còn khi chủ hồ sơ hoặc `ADMIN` truyền `includeRevoked=true`); đạt lại ngưỡng tạo dòng cấp mới | `BadgeServiceTest`, `BadgeRecomputeIntegrationTest`, `BadgeApiTest`, `dg03-composite-badges.spec.ts`; [DG-03.http](DG-03.http) mục `2.3`, `4.5`, `4.8`, `4.9`, `4.11`, `5.4` |
| 4 | Điểm chỉnh tay không nhập lý do trả `400` | `PUT /admin/users/{userId}/skills/{skillId}/score` thiếu `reason` hoặc `reason` toàn khoảng trắng trả `400 VALIDATION_ERROR` (`"Phải nhập lý do chỉnh điểm"`); hợp lệ thì ghi đè `verifiedScore`/`level`, lưu `score_adjustments` + `change_logs`, hiện nhãn `"Đã điều chỉnh"`; `DELETE` đóng dòng hiệu lực và trả về điểm tính từ nguồn gốc | `ScoreAdjustmentApiTest`, `ScoreAdjustmentServiceTest`, `ProfileAdminRouteIntegrationTest`, `dg03-composite-badges.spec.ts`; [DG-03.http](DG-03.http) mục `4.1`–`4.10`, `5.1`–`5.3` |
| 5 | Chỉ số chung đủ trạng thái và bảo vệ riêng tư | Kỹ năng thiếu của vị trí tính `0`; đủ các ca `POSITION` có điểm, `NO_TARGET`, `JOB_TARGET`, `NO_SKILLS` và `unavailable = true` khi `learning-service` lỗi (đều HTTP `200`); `ADMIN` gọi `/profiles/{id}/badges` hồ sơ riêng vẫn `404`; `/internal/users/{userId}/target-skills` không qua gateway và từ chối khi thiếu/sai/rỗng `X-Internal-Key` | `CompositeIndexServiceTest`, `CompositeApiTest`, `LearningTargetHttpTest`, `InternalTargetApiTest`, `BadgeApiTest`, `dg03-composite-badges.spec.ts`; [DG-03.http](DG-03.http) mục `2.2`, `2.5`, `6.1`–`6.3` |

## 12. Trạng thái xác minh

Kết quả kiểm tra ngày 2026-12-17 trên nhánh `feature/DG-03-composite-badges` (JDK 21, Node 24):

| Lệnh | Kết quả | Số test |
| --- | --- | --- |
| `mvn -f server/pom.xml clean test` | Đạt, 12/12 module `SUCCESS` | 2688 test, 0 lỗi, 0 thất bại, 1 bỏ qua (common-core 58, api-gateway 63, identity 348, profile 483, company 559, internship 5, assessment 225, learning 403, recruitment 439, ai 105) |
| `npm run type-check` (web) | Đạt | Không có lỗi kiểu |
| `npm run lint` (web) | Đạt | 0 lỗi, 1 cảnh báo cũ ở `commitlint.config.mjs` |
| `npm run build` (web) | Đạt | Build production thành công |
| `npx playwright test e2e/dg03-composite-badges.spec.ts e2e/hs02-profile.spec.ts e2e/dg02-skill-comparison.spec.ts e2e/candidate-topbar.spec.ts` | Đạt | 29 test đạt, 0 thất bại |

Ảnh màn hình trong `docs/screenshots/DG-03/` là ảnh thật chụp từ stack đầy đủ; lượt chạy e2e ở trên không đặt `DG03_SCREENSHOTS` nên không ghi đè ảnh.

## 13. Checklist nộp PR

- [x] Nhánh `feature/DG-03-composite-badges`, mở PR **vào `test`** (không vào `main`), tiêu đề bắt đầu bằng `[DG-03]` (ví dụ `[DG-03] Chỉ số năng lực tổng hợp và huy hiệu đã xác thực`)
- [x] Có đặc tả OpenAPI [dg03-openapi.yaml](dg03-openapi.yaml), request mẫu chạy tuần tự [DG-03.http](DG-03.http) (có bước khôi phục cuối file), cập nhật [erd.md](../database/erd.md) và đủ các migration `V23__default_score_weights.sql`, `V24__score_adjustments.sql`, `V25__badges.sql`
- [x] Tài liệu có đủ công thức, ví dụ tính tay khớp phản hồi API thật, hướng dẫn cách chạy stack (gồm `learning-service`) và bảng dữ liệu mẫu 3 ứng viên (`PROFILE_DEMO_DATA_ENABLED=true`)
- [x] Đủ 5 ảnh màn hình thực tế trong `docs/screenshots/DG-03/` (không chứa token, mật khẩu hay khoá nội bộ ngoài `dev-internal-key`)
- [x] Chạy toàn bộ kiểm thử backend (`mvn -f server/pom.xml clean test`), kiểm tra frontend (`npm run type-check`, `npm run lint`, `npm run build`) và Playwright e2e (`npx playwright test e2e/dg03-composite-badges.spec.ts`), điền kết quả vào mục 12
- [ ] Một thành viên trong nhóm review trước, mentor duyệt PR
