# DN-03 · Tìm ứng viên và mời ứng tuyển — thiết kế

Ngày 28/11/2026. Nhánh đích PR: `test`, tiêu đề bắt đầu bằng `[DN-03]`.

## 1. Mục tiêu

HR làm được hai việc mà hôm nay chưa làm được:

1. Nhìn một bảng là biết mỗi JD của công ty mình đang có bao nhiêu ứng viên ở từng bước (mới nộp, sàng lọc, phỏng vấn, offer, nhận việc, bị loại).
2. Chủ động đi tìm ứng viên đã công khai hồ sơ, sắp theo mức khớp với JD, đánh dấu quan tâm, và mời họ ứng tuyển.

Ứng viên nhận lời mời trong web, ứng tuyển từ đó, hoặc từ chối.

### Vì sao làm theo cách dè dặt

Hôm nay HR chỉ tiếp cận được người đã tự nộp đơn. Mở kênh ngược lại là mở một kênh làm phiền. Nhóm đã bỏ công làm UT-03 (che email/phone của ứng viên) và HS-05 (phải có đồng ý mới công khai hồ sơ); một tính năng mời không giới hạn sẽ đi ngược cả hai.

Nguyên tắc dẫn đường, do chủ nhiệm task chốt: **hồ sơ công khai là lời mời xem, không phải lời mời được làm phiền.** Quyền gửi lời mời là thứ HR phải đổi bằng độ phù hợp thật, sự chú tâm và một hạn mức có hạn. Phía ứng viên, nói "không" phải rẻ và đúng mức — từng lời mời, từng công ty, từng loại việc, từng khoảng thời gian — chứ không phải chọn giữa chịu đựng và gỡ hồ sơ xuống.

Lý do kinh doanh trùng với lý do tử tế: hồ sơ công khai là nguồn cung của chính tính năng này. Làm phiền nhiều thì nguồn cung cạn.

## 2. Phạm vi

**Trong phạm vi**

- Bảng thống kê đơn theo JD cho HR.
- Trang tìm ứng viên cho một JD: lọc theo điểm khớp tối thiểu và kỹ năng, sắp theo điểm khớp.
- Danh sách quan tâm (shortlist) theo JD.
- Lời mời ứng tuyển: gửi, nhận, từ chối, tự chuyển sang đã-ứng-tuyển.
- Công cụ phía ứng viên để từ chối ở bốn mức, cộng một mức bảo vệ mặc định.

**Ngoài phạm vi**

- Đổi công thức tính điểm khớp (của DN-06; muốn đổi phải sửa `docs/matching.md` trước).
- Tối ưu tốc độ tìm kiếm ở quy mô lớn (NT-16).
- Nhắn tin hai chiều giữa HR và ứng viên.
- Hạn mức co giãn theo tỉ lệ bị từ chối của công ty. Ý tưởng đúng nhưng khó chỉnh cho đúng và dễ gây tranh cãi; thay bằng việc cho HR tự thấy tỉ lệ của mình.
- Lọc lời mời theo thành phố. `jobs.city` là chữ tự do và dữ liệu thật đã lệch ("Ha Noi" ở hồ sơ công ty, "Hà Nội" ở JD), nên so khớp sẽ sai âm thầm. Chỉ lọc theo cấp độ.
- Sửa quy tắc chuyển trạng thái đơn của UT-02.

**Thất bại dù chạy đúng**

Task này coi như hỏng nếu bất kỳ điều nào xảy ra:

- HR gửi được hàng loạt lời mời rập khuôn cho người không hợp.
- Ứng viên gỡ hồ sơ khỏi chế độ công khai vì bị làm phiền.
- HR biết được mình đã bị một ứng viên chặn.
- Email hoặc số điện thoại ứng viên lọt ra màn hình tìm kiếm.
- Lời mời và đơn ứng tuyển lệch nhau: ứng viên đã nộp đơn mà lời mời vẫn nằm ở "đang chờ".

## 3. Ràng buộc

- Tài liệu, comment và `message` lỗi viết tiếng Việt.
- Service không đọc DB của nhau. Gọi HTTP, kèm `X-Internal-Key`, theo đúng khuôn `HttpApplicationClient` / `InternalVerifiedSkillController` mà DN-06 đã đặt.
- Thành công trả thẳng DTO; lỗi `{code, message, errors?}`; danh sách dùng `PageResponse` với `page` bắt đầu từ 1, `size` tối đa 100.
- `ddl-auto: validate`: mỗi entity mới phải có migration Flyway tương ứng.
- company-service **không có** hạ tầng gửi email. recruitment-service đã có outbox và worker đang chạy thật.
- Không cần đổi route gateway: `/api/v1/jobs/**` đã về company, `/api/v1/recruitment/**` đã về recruitment.
- Chỉ ứng viên trong view `profile.public_candidate_ids` (HS-05) được xuất hiện trong tìm kiếm.
- Không trả `email` / `phone` của ứng viên cho HR ở bất kỳ endpoint nào của DN-03 (UT-03).

## 4. Các phương án đã cân nhắc

| Phương án | Nội dung | Vì sao không chọn |
| --- | --- | --- |
| A. Gom hết vào company-service | Cả shortlist, lời mời, chặn, tuỳ chọn đều ở company; nhờ recruitment tạo thông báo và gọi ngược khi có đơn | company-service phải dựng lại outbox email song song với cái recruitment đã chạy. "Nộp đơn thì lời mời thành APPLIED" trở thành lời gọi mạng chèn giữa luồng nộp đơn của người khác: company chết thì hoặc nộp đơn hỏng, hoặc nuốt lỗi và để dữ liệu lệch. Ứng viên lấy thông báo ở một service, lấy lời mời ở service khác |
| C. Gom hết vào recruitment-service | Cả tìm kiếm lẫn lời mời ở recruitment | Trang tìm ứng viên là tính năng phía JD. recruitment sẽ phải kéo kỹ năng JD về và nhân bản công thức match, đi ngược DN-06 |
| D. Lời mời là một đơn ở trạng thái `INVITED` | Thêm trạng thái vào `applications` | Giải quyết APPLIED miễn phí nhưng làm bẩn pipeline UT-02: HR thấy lời mời lẫn trong danh sách đơn, số đếm theo trạng thái sai, và bảng chuyển trạng thái là của chủ nhiệm khác |

**Đã chọn — B. Chia theo câu hỏi mà mỗi service trả lời được.**

> company-service trả lời **"người này có hợp không"**. recruitment-service trả lời **"có được phép làm phiền không"**.

company giữ tìm kiếm, tính điểm và shortlist, vì `MatchCalculator` và kỹ năng của JD đã nằm đó. recruitment giữ lời mời và toàn bộ quy tắc bảo vệ, vì mọi quy tắc đó đều là phép đếm trên chính bảng lời mời, và vì recruitment đã có thông báo, outbox email, trang ứng viên và luồng nộp đơn.

Lý do quyết định không phải độ sạch kiến trúc mà là chỗ dữ liệu phải nhất quán: lời mời chuyển sang đã-ứng-tuyển đúng lúc ứng viên nộp đơn, và các hạn mức là phép đếm trên cùng một bảng. Cả hai đều rẻ ở B và đều mong manh ở A.

## 5. Quy tắc nghiệp vụ

### 5.1 Điều kiện để HR gửi được lời mời

| Điều kiện | Ngưỡng mặc định | Kiểm ở đâu |
| --- | --- | --- |
| Điểm khớp đủ cao | `matchScore >= 50` và `belowMinimum = false` | company |
| JD đang nhận hồ sơ | JD `APPROVED`, hạn nộp chưa qua, công ty không `LOCKED` | company |
| Hạn mức mỗi JD | tối đa 30 lời mời đang chờ trên một JD | recruitment |
| Lời mời có người viết | `message` 50–500 ký tự | cả hai (company chặn sớm, recruitment là nơi quyết) |
| Không mời lại cùng JD | một cặp (JD, ứng viên) chỉ có một lời mời, vĩnh viễn | recruitment, bằng `UNIQUE (job_id, user_id)` |
| Nguội giữa các JD | cùng công ty + cùng ứng viên: 30 ngày mới được mời cho JD khác | recruitment |
| Chưa ứng tuyển rồi | ứng viên chưa có đơn cho JD này | company, qua `/internal/applications/exists` đã có |

Từ chối ở một JD là **vĩnh viễn cho JD đó**. Nguội 30 ngày chỉ áp cho lời mời chưa được trả lời, sang JD khác của cùng công ty.

Mọi ngưỡng là property có giá trị mặc định như trên, không phải hằng số chôn trong code.

### 5.2 Ứng viên nói "không"

| Mức | Cách dùng | Lưu ở đâu |
| --- | --- | --- |
| Mặc định, không cần làm gì | tối đa 5 lời mời đang chờ cùng lúc; vượt thì lời mời mới bị chặn | đếm trên `job_invitations` |
| Từng lời mời | nút Từ chối, một cú bấm, không bắt nêu lý do | `job_invitations.status = DECLINED` |
| Từng công ty | ô tích "Không nhận lời mời từ công ty này nữa" ngay trong hộp từ chối | `invitation_blocks` |
| Tạm nghỉ | dừng nhận lời mời 14 / 30 / 90 ngày, tự hết hạn; không cho đặt quá 90 ngày để khỏi thành nút tắt hẳn trá hình | `invitation_prefs.paused_until` |
| Theo loại việc | chọn các cấp độ muốn nhận (Intern/Fresher/Junior/Middle/Senior); không chọn gì nghĩa là nhận tất cả | `invitation_pref_levels` |

Mức mặc định là mức quan trọng nhất của thiết kế này: ứng viên được bảo vệ kể cả khi không biết có cái nút nào.

**Khi ứng viên gỡ hồ sơ khỏi chế độ công khai**, các lời mời đang chờ **giữ nguyên**. Không HR nào tìm thấy họ nữa và không ai mời thêm được, nhưng những lời mời đã trao thì vẫn còn để họ tự quyết. Gỡ công khai là chuyện "ai được tìm thấy tôi", không phải lệnh xoá cơ hội đã nhận — người gỡ hồ sơ vì đang mùa thi vẫn giữ được lời mời họ thích. Việc nói "không" vốn đã rẻ sẵn: một cú bấm mỗi lời mời, và nhiều nhất là 5 cái. Chỗ cần bảo vệ là luồng vào, và luồng vào đã đóng ngay lúc hồ sơ hết công khai.

### 5.3 HR không bao giờ biết mình bị chặn

Chặn công ty, đang tạm nghỉ, lệch cấp độ, ứng viên đã đầy 5 lời mời chờ, hoặc đang trong 30 ngày nguội — tất cả đều hiện cùng một câu trung tính trên giao diện HR:

> Ứng viên hiện không nhận lời mời.

Nút Mời tắt, hồ sơ vẫn xem được bình thường. Công khai vẫn là công khai (đúng tinh thần HS-05); chỉ kênh làm phiền bị đóng. Mã lỗi trả về cũng chung một giá trị `INVITE_NOT_ACCEPTING` cho cả năm trường hợp, không kèm chi tiết.

Hai lý do **được** nói rõ, vì chúng nói về HR chứ không về ứng viên: điểm khớp thấp (`INVITE_LOW_MATCH`) và JD đã dùng hết hạn mức (`INVITE_QUOTA_FULL`).

### 5.4 Áp lực nhẹ thay cho hạn mức co giãn

Trên đầu trang tìm ứng viên của mỗi JD, hiện đúng số của chính HR đó: "Đã mời 18 · Được ứng tuyển 3". Nhìn thấy là đủ để tự điều chỉnh, không cần hệ thống trừng phạt.

## 6. Dữ liệu

Tên schema theo đúng cấu hình Flyway hiện có của từng service.

### 6.1 company-service — `V6__shortlists.sql`

```sql
CREATE TABLE shortlists (
    id         UUID PRIMARY KEY,
    job_id     UUID NOT NULL REFERENCES jobs(id) ON DELETE CASCADE,
    user_id    UUID NOT NULL,
    note       VARCHAR(1000),
    created_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    UNIQUE (job_id, user_id)
);
CREATE INDEX ix_shortlists_job ON shortlists(job_id, created_at DESC);
```

`user_id` và `created_by` không có khoá ngoại: người dùng thuộc identity-service.

Danh sách quan tâm **dùng chung cả công ty**, không riêng từng HR — khoá duy nhất đặt trên `(job_id, user_id)`, không có `created_by` trong đó. RikkeiSoft trên dữ liệu dev có ba HR và họ tuyển cùng một JD. `created_by` chỉ để ghi lại ai thêm.

### 6.2 recruitment-service — `V10__job_invitations.sql`

```sql
CREATE TABLE job_invitations (
    id             UUID PRIMARY KEY,
    job_id         UUID NOT NULL,
    user_id        UUID NOT NULL,
    company_id     UUID NOT NULL,
    company_name   VARCHAR(500) NOT NULL,
    job_title      VARCHAR(500) NOT NULL,
    job_level      VARCHAR(20),
    job_deadline   DATE,
    message        VARCHAR(500) NOT NULL,
    match_score    SMALLINT NOT NULL CHECK (match_score BETWEEN 0 AND 100),
    status         VARCHAR(20) NOT NULL CHECK (status IN ('SENT','APPLIED','DECLINED')),
    invited_by     UUID NOT NULL,
    application_id UUID REFERENCES applications(id),
    created_at     TIMESTAMPTZ NOT NULL,
    responded_at   TIMESTAMPTZ,
    UNIQUE (job_id, user_id)
);
CREATE INDEX ix_invitations_user_created ON job_invitations(user_id, created_at DESC, id DESC);
CREATE INDEX ix_invitations_job_status    ON job_invitations(job_id, status);
CREATE INDEX ix_invitations_company_user  ON job_invitations(company_id, user_id, created_at DESC);

CREATE TABLE invitation_blocks (
    user_id    UUID NOT NULL,
    company_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (user_id, company_id)
);

CREATE TABLE invitation_prefs (
    user_id      UUID PRIMARY KEY,
    paused_until TIMESTAMPTZ,
    updated_at   TIMESTAMPTZ NOT NULL
);

CREATE TABLE invitation_pref_levels (
    user_id UUID NOT NULL REFERENCES invitation_prefs(user_id) ON DELETE CASCADE,
    level   VARCHAR(20) NOT NULL,
    PRIMARY KEY (user_id, level)
);
```

Giống `applications`, các bảng này lưu **ảnh chụp** tên công ty, tiêu đề JD, cấp độ và hạn nộp tại lúc mời. Ứng viên phải đọc được lời mời mà không cần gọi sang company-service, và nội dung lời mời không được đổi sau lưng họ.

Trạng thái chỉ có ba giá trị như đề bài. "Hết hạn" **không** lưu thành trạng thái mà suy ra khi đọc (`job_deadline < hôm nay`), để không phải nuôi một job chạy nền.

### 6.3 recruitment-service — mở rộng bảng thông báo

`candidate_notifications.application_id` hiện là `NOT NULL` kèm khoá ngoại sang `applications`. Lời mời chưa có đơn nào, nên cùng migration trên phải nới:

```sql
ALTER TABLE candidate_notifications ALTER COLUMN application_id DROP NOT NULL;
ALTER TABLE candidate_notifications ADD COLUMN invitation_id UUID REFERENCES job_invitations(id) ON DELETE CASCADE;
ALTER TABLE candidate_notifications ADD CONSTRAINT ck_notification_target
    CHECK (application_id IS NOT NULL OR invitation_id IS NOT NULL);
```

`CandidateNotificationService.publish(...)` nhận thêm `invitationId` (cho phép null). Chữ ký hiện tại đang được các luồng UT-02/UT-06/UT-07 dùng; thêm một overload thay vì đổi chữ ký cũ.

## 7. API

### 7.1 HR — company-service

| Endpoint | Thành công | Lỗi chính |
| --- | --- | --- |
| `GET /companies/me/jobs/application-stats` | 200 `{items: [JobApplicationStats]}` | 404 (HR chưa có công ty), 503 `EXTERNAL_UNAVAILABLE` |
| `GET /jobs/{id}/candidates?minScore=&skillIds=&page=&size=` | 200 `PageResponse<CandidateCard>` | 400, 404, 503 |
| `GET /jobs/{id}/shortlist?page=&size=` | 200 `PageResponse<CandidateCard>` | 404, 503 |
| `POST /jobs/{id}/shortlist/{userId}` | 201 `{shortlisted: true}` | 404, 409 `SHORTLIST_DUPLICATE` |
| `DELETE /jobs/{id}/shortlist/{userId}` | 204 | 404 |
| `POST /jobs/{id}/invite/{userId}` body `{message}` | 201 `{invitationId, status: "SENT"}` | 400 `VALIDATION_ERROR`, 403 `COMPANY_LOCKED`, 404, 409 `INVITE_*`, 503 |

`application-stats` **không** thay `GET /companies/me/jobs/summary` đã có từ DN-02/DN-05; endpoint cũ đếm JD theo trạng thái JD và đang được `/hr/jobs` dùng. Đề bài gốc viết chung một path cho hai nghĩa khác nhau — đây là chỗ cố ý lệch khỏi đề bài.

```
JobApplicationStats {
  jobId, title, status, deadline,
  counts: { SUBMITTED, SCREENING, INTERVIEW, OFFER, HIRED, REJECTED },   // đủ 6 khoá, không có đơn là 0
  invitedCount,              // lời mời đã gửi cho JD này
  appliedFromInviteCount     // trong đó bao nhiêu đã thành đơn
}

CandidateCard {
  userId, fullName, avatarUrl, headline, program, className,
  matchScore, belowMinimum,
  met:     [{ skillId, name, verifiedScore, minScore }],
  missing: [{ skillId, name, verifiedScore, minScore }],
  shortlisted, invited, applied,
  invitable, invitableReason   // null | LOW_MATCH | QUOTA_FULL | NOT_ACCEPTING | ALREADY_INVITED | ALREADY_APPLIED
}
```

`CandidateCard` **không** có `email`, `phone`, `dob`, `address`. `met` / `missing` giữ đúng hình dạng DN-06 để dùng lại `MatchScoreCard`.

`counts` chỉ gồm sáu trạng thái liệt kê ở trên. `WITHDRAWN` **không** được đếm, nên tổng sáu số có thể nhỏ hơn số đơn từng nộp — đó là chủ ý, HR quan tâm người đang trong quy trình.

Quyền: `@PreAuthorize(Roles.HR)` trên từng method. JD của công ty khác và JD không tồn tại trả cùng một 404 `NOT_FOUND`, như DN-02. Công ty `LOCKED`: `GET` vẫn 200, `POST`/`DELETE` trả 403 `COMPANY_LOCKED`.

### 7.1.1 Cách tìm và sắp xếp

Sắp theo điểm khớp nên **không thể** phân trang ở profile-service: lấy trang 1 theo thứ tự của profile rồi sắp lại chỉ cho ra thứ tự đúng trong phạm vi trang đó. Luồng bắt buộc như sau.

1. company lấy **toàn bộ** tập ứng viên công khai khớp `skillIds` từ profile trong một lần gọi (`size` lớn, không phải trang nhỏ).
2. company tính điểm bằng `MatchCalculator` cho từng người, lọc theo `minScore`, sắp giảm dần theo điểm rồi theo `fullName` cho ổn định.
3. company cắt trang trong bộ nhớ và trả `PageResponse` với `total` là số sau khi lọc.

Chặn trên **500 ứng viên** mỗi lần tính. Vượt thì vẫn trả 200 nhưng kèm cờ `truncated: true`, giao diện nhắc HR thu hẹp bộ lọc kỹ năng. Đây là chỗ NT-16 sẽ vào sau; đừng tối ưu sớm.

Điểm tính tại chỗ, **không** ghi vào bảng đệm `match_scores` của DN-06. Bảng đó đánh khoá theo từng cặp (JD, ứng viên) và phục vụ màn chi tiết; đổ 500 hàng vào đó mỗi lần HR kéo thanh lọc là ghi thừa vô ích.

Ứng viên đã được mời hoặc đã nộp đơn **vẫn hiện** trong kết quả, chỉ gắn cờ `invited` / `applied` và tắt nút Mời. HR cần thấy họ để khỏi tìm lại; giấu đi sẽ khiến danh sách trông như đang thiếu người.

JD chưa có kỹ năng bắt buộc nào thì mọi điểm đều bằng 0 và trang vô nghĩa: trả danh sách rỗng kèm `noSkills: true`, giao diện hiện "JD chưa có kỹ năng bắt buộc — thêm kỹ năng trước khi tìm ứng viên" và nút dẫn sang bước kỹ năng của DN-02.

Tìm kiếm cho phép với JD ở **mọi** trạng thái của công ty mình, kể cả `DRAFT` — HR hay dò trước khi gửi duyệt, và dữ liệu hiện ra vốn đã công khai. Chỉ việc **mời** mới đòi JD `APPROVED` và còn hạn; với JD khác, nút Mời tắt kèm lý do nói thẳng ("JD chưa được duyệt").

### 7.2 Nội bộ — profile-service (mới)

```
GET /internal/profiles/public-candidates?skillIds=&limit=500
    header X-Internal-Key
→ { items: [{ userId, fullName, avatarUrl, headline, program, className,
              skills: [{ skillId, verifiedScore }] }], total, truncated }
```

Không phân trang (xem 7.1.1) — nhận `limit` và báo `truncated` khi tập thật lớn hơn `limit`.

Chỉ trả `user_id` nằm trong view `public_candidate_ids`. `skillIds` rỗng nghĩa là không lọc; có giá trị thì chỉ lấy ứng viên có **ít nhất một** kỹ năng trong đó với `verified_score` khác null. `className` lấy từ `candidate_profiles.class_code`. Không bao giờ trả `email` / `phone` / `dob` / `address`. Theo đúng khuôn kiểm khoá của `InternalVerifiedSkillController`: thiếu hoặc sai khoá trả 401.

### 7.3 Nội bộ — recruitment-service (mới)

```
GET  /internal/applications/stats?jobIds=a,b,c
→ { items: [{ jobId, counts: { SUBMITTED, …, REJECTED } }] }

POST /internal/invitations/invitability
     { companyId, jobId, jobLevel, userIds: [...] }
→ { items: [{ userId, invitable, reason }] }          // reason: null | NOT_ACCEPTING | ALREADY_INVITED

POST /internal/invitations
     { jobId, userId, companyId, companyName, jobTitle, jobLevel, jobDeadline, message, matchScore, invitedBy }
→ 201 { invitationId, status } | 409 { code: INVITE_NOT_ACCEPTING | INVITE_QUOTA_FULL | INVITE_DUPLICATE }
```

`POST /internal/invitations` là **nơi quyết định cuối cùng**: nó kiểm lại hạn mức JD, chặn, tạm nghỉ, cấp độ, trần 5 và nguội 30 ngày, rồi ghi lời mời + thông báo + bản ghi outbox email trong **một** transaction. `invitability` chỉ để vẽ giao diện, không được tin như một lời hứa — hai HR bấm cùng lúc thì người sau nhận 409, đúng như vậy.

Chống đua: khoá hàng trên `(job_id)` khi đếm hạn mức JD, dựa vào `UNIQUE (job_id, user_id)` cho trùng lặp.

`invitability` chỉ gọi cho **những người đang hiện trên trang** (tối đa `size`, mặc định 20), không gọi cho cả 500 người vừa tính điểm.

### 7.3.1 Email lời mời

Dùng lại `application_notification_outbox` và worker đã chạy (cột `application_id` phải nới `NULL` giống bảng thông báo, hoặc tách bảng outbox riêng cho lời mời — người làm chọn, miễn dùng chung worker).

- Người nhận: email mới nhất tra từ identity-service lúc gửi, đúng như UT-02 đang làm. Không lấy từ `candidate_profiles`.
- Tiêu đề: `Lời mời ứng tuyển: <jobTitle> tại <companyName>`.
- Nội dung: tên JD, tên công ty, cấp độ, hạn nộp, **nguyên văn lời nhắn của HR**, và một liên kết về `/candidate/invitations`. Lời nhắn này viết cho ứng viên đọc nên đưa vào là đúng — khác với ghi chú nội bộ của HR, thứ không bao giờ được vào email.
- Không nhắc tên HR, chỉ tên công ty. Hệ thống hiện chưa lộ danh tính nhân viên cho ứng viên ở bất kỳ đâu, và DN-03 không mở tiền lệ đó. `invited_by` chỉ dùng cho kiểm toán nội bộ.
- Mỗi lời mời đúng một bản ghi outbox, Message-ID ổn định suy từ `invitationId`, tối đa 5 lần thử, `at-least-once` như các luồng email khác.

### 7.4 Ứng viên — recruitment-service

| Endpoint | Thành công |
| --- | --- |
| `GET /recruitment/me/invitations?status=&page=&size=` | 200 `PageResponse<InvitationItem>` kèm `pendingCount` |
| `POST /recruitment/me/invitations/{id}/decline` body `{blockCompany: false}` | 204 |
| `GET /recruitment/me/invitation-prefs` | 200 `{pausedUntil, levels: [...], blockedCompanies: [{companyId, companyName, createdAt}]}` |
| `PUT /recruitment/me/invitation-prefs` body `{pausedUntil, levels}` | 200 |
| `DELETE /recruitment/me/invitation-blocks/{companyId}` | 204 |

Chỉ `CANDIDATE`. Lời mời của người khác trả 404, không phải 403. Từ chối một lời mời đã `DECLINED` hoặc `APPLIED` trả 409.

```
InvitationItem { id, jobId, jobTitle, companyName, jobLevel, jobDeadline,
                 message, matchScore, status, expired, createdAt, respondedAt, applyHref }
```

`expired` suy ra từ `jobDeadline`. Lời mời hết hạn vẫn hiện trong danh sách nhưng không ứng tuyển được.

### 7.5 Ứng tuyển từ lời mời

**Không đổi hợp đồng API của UT-01.** Trong chính transaction tạo đơn của `ApplicationServiceImpl`, thêm một câu lệnh:

```sql
UPDATE job_invitations SET status = 'APPLIED', application_id = ?, responded_at = ?
WHERE job_id = ? AND user_id = ? AND status = 'SENT'
```

Làm theo (job, ứng viên) chứ không theo `invitationId` do client gửi lên, nên đúng cả khi ứng viên vào JD bằng đường khác, và frontend không thể quên truyền. Dấu chân trong code của chủ nhiệm khác gọn lại còn một câu lệnh, cùng DB, cùng transaction, không gọi mạng.

## 8. Giao diện

### 8.1 HR

**`/hr/jobs` — thêm một cột "Ứng viên".** Không nhồi 6 cột trạng thái vào bảng đã chật sau DN-05. Mỗi dòng hiện tổng số đơn kèm ba con số HR cần nhất:

```
Ứng viên
12   ·  3 PV  ·  1 offer
```

Số đơn tải bằng một request riêng sau khi bảng JD đã hiện; recruitment lỗi thì cột hiện "—" và bảng JD vẫn dùng được. Lọc theo trạng thái JD dùng lại các thẻ số liệu đã có.

**`/hr/jobs/[id]/candidates` — trang mới.**

```
‹ Quay lại JD                      Đã mời 18 · Được ứng tuyển 3

Backend Developer Java  ·  Junior  ·  Hạn 03/01/2027
┌────────────────────────────────────────────────────────┐
│ [ Gợi ý (24) ]  [ Quan tâm (5) ]                       │
│ Điểm khớp tối thiểu  ●———————  50    Kỹ năng ▾         │
└────────────────────────────────────────────────────────┘

┌──────────────────────────────────────┐
│ ◯  Nguyễn Văn An          ★ 78%      │
│    Fresher Java · Lớp K62-CNTT       │
│    Đạt: Java · Spring Boot · Git     │
│    Thiếu: SQL · Docker               │
│                  ♡ Quan tâm   Mời →  │
└──────────────────────────────────────┘
┌──────────────────────────────────────┐
│ ◯  Trần Thị Bình          ★ 64%      │
│    …                                 │
│      ♡ Đã quan tâm   Ứng viên hiện   │
│                      không nhận lời  │
│                      mời             │
└──────────────────────────────────────┘
```

Bấm "Mời" mở hộp bắt buộc viết lời nhắn, có đếm ký tự 50–500 và một câu nhắc rằng ứng viên sẽ đọc đúng những chữ này. Không có nút mời hàng loạt — đó là chủ ý, không phải thiếu sót.

Thẻ kỹ năng đạt/thiếu dùng lại `MatchScoreCard` của DN-06.

### 8.2 Ứng viên

**`/candidate/invitations`** — vào từ chuông thông báo và từ nhóm "Ứng tuyển" trên top bar. Mỗi lời mời là một thẻ: tên công ty, tiêu đề JD, lời nhắn của HR, điểm khớp, hạn nộp, hai nút "Ứng tuyển" và "Từ chối". Hộp từ chối có đúng một ô tích "Không nhận lời mời từ công ty này nữa".

**Tuỳ chọn nhận lời mời** — một khối trong trang hồ sơ, cạnh phần công khai hồ sơ của HS-05: trạng thái tạm nghỉ (Không / 14 / 30 / 90 ngày), các cấp độ muốn nhận, và danh sách công ty đã chặn kèm nút bỏ chặn.

Thông báo lời mời mới dùng đúng cơ chế đã có: `type = "JOB_INVITATION"`, `href = "/candidate/invitations"`, `event_key = "invitation:" + invitationId` để không trùng.

## 9. Hạn chế đã biết

**JD bị đóng sau khi đã mời.** Lời mời lưu ảnh chụp, chỉ suy ra "hết hạn" từ `job_deadline`. Nếu HR đóng JD sớm, trang lời mời của ứng viên vẫn hiện nút Ứng tuyển, và họ sẽ gặp lỗi của UT-01 khi bấm. Hiển thị đúng đòi gọi company-service cho từng lời mời khi ứng viên mở trang — một lời gọi mạng cho một trường hợp hiếm. Chấp nhận trong DN-03; nếu về sau thấy phiền, cách rẻ là company báo sang recruitment khi đóng JD.

**Không giới hạn tổng số lời mời của một công ty.** Công ty có 10 JD gửi được tới 300 lời mời. Có chủ ý: thứ cần chặn là lượng làm phiền *một ứng viên* phải chịu, và cái đó đã bị chặn bởi trần 5 lời mời chờ cộng với nguội 30 ngày mỗi công ty. Hạn mức theo JD là để ép HR chọn kỹ trong từng vị trí, không phải để chặn tổng.

## 10. Để lại cho người làm

- Tên lớp, chia package, và việc tách `InvitationService` / `CandidateSourcingService` ra sao.
- Cách lấy danh sách kỹ năng để đổ vào bộ lọc (đã có `GET /skills`).
- Cấu trúc truy vấn đếm đơn: một câu `GROUP BY job_id, status` hay nhiều câu.
- Cách hiển thị con số trong cột "Ứng viên" khi màn hình hẹp.
- Có thêm `@Scheduled` dọn `invitation_prefs.paused_until` đã hết hạn hay cứ để nguyên và so sánh khi đọc (nghiêng về cách thứ hai).
- Dùng chung `application_notification_outbox` (nới `application_id` thành `NULL`) hay tách bảng outbox riêng cho lời mời, miễn là chung worker.

Test của recruitment-service không chạy được với Testcontainers trên máy hiện tại; dùng DB riêng `rikkei_jobs_test` qua `UT01_TEST_DB_*` và `-Dspring.datasource.hikari.maximum-pool-size=2`, như DN-06 đã ghi.

## 11. Nghiệm thu

Mỗi dòng phải có test tự động, trừ dòng ghi rõ là kiểm tay.

1. Tìm kiếm chỉ trả ứng viên trong `public_candidate_ids`; ứng viên rút công khai thì biến mất khỏi kết quả và khỏi tổng số. Chạy lại cùng bộ lọc trước và sau khi rút (HS-05 yêu cầu đúng bước này).
2. Không endpoint nào của DN-03 trả `email` hoặc `phone`.
3. Sắp xếp theo điểm khớp giảm dần, khớp đúng số của DN-06; `minScore` và `skillIds` lọc đúng.
4. Mời khi điểm khớp 49 → 409 `INVITE_LOW_MATCH`. Mời khi 50 → 201.
5. JD đã có 30 lời mời đang chờ → 409 `INVITE_QUOTA_FULL`. Lời mời bị từ chối không tính vào hạn mức.
6. Ứng viên chặn công ty → `invitable = false`, `reason = NOT_ACCEPTING`; gọi thẳng API vẫn 409 cùng mã; **không** có chỗ nào trong phản hồi phân biệt được là chặn hay tạm nghỉ hay đầy hộp.
7. Ứng viên đang tạm nghỉ, lệch cấp độ, đã có 5 lời mời chờ, hoặc trong 30 ngày nguội → cùng kết quả như trên.
8. Mời lại cùng một JD cho người đã từ chối → 409, kể cả sau 60 ngày.
9. Hai request mời cùng lúc cho cùng (JD, ứng viên) → một 201, một 409, đúng một hàng trong DB.
10. Ứng viên nộp đơn cho JD đã được mời → lời mời thành `APPLIED` với đúng `application_id`, trong cùng transaction. Transaction tạo đơn rollback thì lời mời vẫn `SENT`.
11. Ứng viên nộp đơn mà không đi qua trang lời mời → vẫn thành `APPLIED`.
12. Gửi lời mời sinh đúng một thông báo và một bản ghi outbox; rollback thì không còn dấu vết nào.
13. `message` 49 ký tự → 400; 501 ký tự → 400.
14. HR công ty B gọi `/jobs/{JD của A}/candidates` → 404.
15. Công ty `LOCKED`: xem được, mời và thêm quan tâm trả 403 `COMPANY_LOCKED`.
16. profile hoặc recruitment tắt → 503 `EXTERNAL_UNAVAILABLE`, không phải 500; cột "Ứng viên" ở `/hr/jobs` hiện "—" mà bảng JD vẫn dùng được.
17. Ứng viên gỡ hồ sơ khỏi công khai khi đang có lời mời chờ → lời mời vẫn còn, vẫn từ chối và vẫn ứng tuyển được; nhưng họ biến mất khỏi tìm kiếm và mọi lời mời mới cho họ trả 409.
18. Kiểm tay: `GET /companies/me/jobs/summary` cũ vẫn trả đúng hình dạng cũ và `/hr/jobs` không hỏng.
19. Kiểm tay: ảnh minh chứng trang tìm ứng viên, hộp mời, trang lời mời của ứng viên, hộp từ chối có ô chặn công ty, và khối tuỳ chọn nhận lời mời.
