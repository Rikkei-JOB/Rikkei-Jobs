# DN-03 · Tìm ứng viên và mời ứng tuyển

| | |
| --- | --- |
| Backend | `company-service` (tìm kiếm, điểm khớp, danh sách quan tâm), `recruitment-service` (lời mời và mọi hạn mức), `profile-service` (danh sách ứng viên công khai) |
| Frontend | `/hr/jobs/[id]/candidates`, cột "Ứng viên" ở `/hr/jobs`, `/candidate/invitations`, `/candidate/invitation-prefs` |
| Thiết kế | [2026-11-28-dn-03-candidate-sourcing-design.md](../superpowers/specs/2026-11-28-dn-03-candidate-sourcing-design.md) |

## 1. Phạm vi

HR làm được hai việc mà trước đây không làm được: nhìn một bảng biết mỗi JD đang có bao nhiêu ứng viên ở từng bước, và chủ động tìm ứng viên đã công khai hồ sơ rồi mời họ ứng tuyển. Ứng viên nhận lời mời trong web, ứng tuyển từ đó, hoặc từ chối.

Ngoài phạm vi: đổi công thức điểm khớp (DN-06), tối ưu tốc độ tìm kiếm ở quy mô lớn (NT-16), nhắn tin hai chiều, lọc lời mời theo thành phố (dữ liệu `jobs.city` là chữ tự do và đã lệch — "Ha Noi" ở hồ sơ công ty, "Hà Nội" ở JD).

## 2. Nguyên tắc dẫn đường

**Hồ sơ công khai là lời mời xem, không phải lời mời được làm phiền.** Quyền gửi lời mời là thứ HR phải đổi bằng độ phù hợp thật, sự chú tâm và một hạn mức có hạn. Phía ứng viên, nói "không" phải rẻ và đúng mức.

Lý do kinh doanh trùng với lý do tử tế: hồ sơ công khai là nguồn cung của chính tính năng này. Làm phiền nhiều thì nguồn cung cạn.

Ranh giới hai service đi theo đúng nguyên tắc đó:

> **company-service trả lời "người này có hợp không". recruitment-service trả lời "có được phép làm phiền không".**

Mọi hạn mức bảo vệ ứng viên đều là phép đếm trên bảng lời mời, nên chúng sống cạnh bảng đó. Điểm khớp cần kỹ năng của JD, nên nó ở company.

## 3. Quy tắc

### 3.1 Điều kiện để gửi được lời mời

| Điều kiện | Ngưỡng mặc định | Property | Kiểm ở |
| --- | --- | --- | --- |
| Điểm khớp đủ cao | `>= 50` | `app.invite.min-match-score` | company |
| JD đang nhận hồ sơ | `APPROVED`, hạn nộp chưa qua (công ty `LOCKED` đã bị chặn từ trước bởi `HrLockedFilter`) | — | company |
| Lời nhắn có người viết | 50–500 **ký tự** | `app.invite.message-min/max` | cả hai |
| Hạn mức mỗi JD | 30 lời mời đang chờ | `app.invite.per-job-quota` | recruitment |
| Không mời lại cùng JD | một cặp (JD, ứng viên) chỉ một lời mời, vĩnh viễn | — | recruitment (`UNIQUE`) |
| Nguội giữa các JD | 30 ngày cho cùng công ty + cùng ứng viên, **chỉ tính lời mời chưa được trả lời** | `app.invite.company-cooldown-days` | recruitment |
| Ứng viên còn công khai | nằm trong `profile.public_candidate_ids` | — | company |
| Chưa nộp đơn cho JD này | — | — | company |

Đếm lời nhắn theo **ký tự**, không phải byte: "Chào bạn, hồ sơ của bạn rất hợp với vị trí này nhé" đúng 50 ký tự nhưng hơn 70 byte UTF-8.

Từ chối ở một JD là **vĩnh viễn cho JD đó**. Nguội 30 ngày chỉ áp cho lời mời chưa được trả lời, sang JD khác của cùng công ty.

### 3.2 Bốn mức ứng viên nói "không", cộng một mức mặc định

| Mức | Cách dùng | Lưu ở |
| --- | --- | --- |
| **Mặc định, không cần làm gì** | tối đa 5 lời mời đang chờ cùng lúc; lời mời đã quá hạn nộp **không** chiếm chỗ | đếm trên `job_invitations` |
| Từng lời mời | nút Từ chối, không bắt nêu lý do | `job_invitations.status` |
| Từng công ty | ô tích ngay trong hộp từ chối | `invitation_blocks` |
| Tạm nghỉ | 14 / 30 / 90 ngày, tự hết hạn, không cho quá 90 | `invitation_prefs.paused_until` |
| Theo cấp độ | chọn cấp độ muốn nhận; không chọn nghĩa là nhận tất cả | `invitation_pref_levels` |

Mức mặc định là mức quan trọng nhất: ứng viên được bảo vệ kể cả khi không biết có cái nút nào.

**Ứng viên gỡ hồ sơ khỏi chế độ công khai** thì lời mời đang chờ **giữ nguyên** — họ vẫn tự quyết được. Luồng vào đã đóng ngay lúc đó: không ai tìm thấy họ nữa và mọi lời mời mới trả 404.

### 3.3 HR không bao giờ biết mình bị chặn

Năm lý do thuộc về ứng viên — chặn công ty, đang tạm nghỉ, lệch cấp độ, đầy hộp lời mời, trong 30 ngày nguội — đều trả **đúng một mã** `INVITE_NOT_ACCEPTING` với **đúng một câu**:

> Ứng viên hiện không nhận lời mời.

Thân phản hồi của cả năm trường hợp giống nhau từng ký tự; test `responseNeverRevealsWhichRule` so sánh nguyên văn để canh điều đó. Hồ sơ vẫn xem được bình thường — công khai vẫn là công khai (HS-05), chỉ kênh làm phiền bị đóng.

Hai lý do **được** nói thẳng vì chúng nói về HR chứ không về ứng viên: `INVITE_LOW_MATCH` và `INVITE_QUOTA_FULL`. Cả hai hiện ngay trên thẻ ứng viên, để HR không viết xong 50 ký tự rồi mới bị từ chối.

## 4. API

Qua gateway `http://localhost:8080/api/v1`. Không cần đổi route gateway: `/api/v1/jobs/**` đã về company, `/api/v1/recruitment/**` đã về recruitment.

### 4.1 HR — company-service

| Endpoint | Thành công | Lỗi chính |
| --- | --- | --- |
| `GET /companies/me/jobs/application-stats` | 200 `{items: [...]}` | 404 (HR chưa có công ty), 503 |
| `GET /jobs/{id}/candidates?minScore=&skillIds=&page=&size=` | 200 danh sách thẻ ứng viên | 400, 404, 503 |
| `GET /jobs/{id}/candidates/export?minScore=&skillIds=&q=` (NT-08) | 200 tệp `.xlsx`, header `X-Export-Rows`, `X-Export-Truncated` | 400, 404, 503 |
| `GET /jobs/{id}/shortlist?page=&size=` | 200 cùng hình dạng thẻ | 404, 503 |
| `POST /jobs/{id}/shortlist/{userId}` | 201 `{shortlisted: true}` | 404, 409 `SHORTLIST_DUPLICATE`, 403 `COMPANY_LOCKED` |
| `DELETE /jobs/{id}/shortlist/{userId}` | 204 (idempotent) | 404, 403 |
| `POST /jobs/{id}/invite/{userId}` body `{message}` | 201 `{invitationId, status}` | 400, 403, 404, 409 `INVITE_*`, 503 |

`GET /companies/me/jobs/application-stats` **không thay** `GET /companies/me/jobs/summary` của DN-02/DN-05. Endpoint cũ đếm **JD theo trạng thái JD** và đang được `/hr/jobs` dùng; endpoint mới đếm **đơn theo trạng thái đơn**. Đề bài gốc viết chung một path cho hai nghĩa khác nhau — đây là chỗ cố ý lệch khỏi đề bài.

Thẻ ứng viên **không có** `email`, `phone`, `dob`, `address` (UT-03). `met` / `missing` giữ đúng hình dạng DN-06 để dùng lại `MatchScoreCard`.

**Xuất Excel (NT-08).** Cùng bộ lọc và cùng thứ tự với màn tìm kiếm, gom tất cả các trang, tối đa 1.000 dòng (`X-Export-Truncated: true` khi bị cắt). Tệp `ung-vien-<jobId>.xlsx` có một sheet "Ung vien": dòng 1 ghi tên JD, dòng 2 là tiêu đề cột (STT, Họ tên, Giới thiệu, Chương trình, Lớp, Điểm khớp, Dưới mức tối thiểu, Kỹ năng đạt, Kỹ năng thiếu, Quan tâm, Đã mời, Đã ứng tuyển). **Không có** email, số điện thoại. Mọi ô ghi dạng chữ nên giá trị bắt đầu bằng `=`, `+`, `-`, `@` không thành công thức. Header `Cache-Control: private, no-store`. Nút "Xuất Excel" nằm ở thanh lọc của `/hr/jobs/{id}/candidates`.

`counts` chỉ gồm 6 trạng thái; **`WITHDRAWN` không được đếm** — HR quan tâm người đang trong quy trình.

Quyền: `@PreAuthorize(Roles.HR)` trên từng method. JD của công ty khác và JD không tồn tại trả **cùng một** 404.

Công ty `LOCKED` (quy tắc của DN-07): HR nhận **401 `ACCOUNT_DISABLED`** ở mọi endpoint, kể cả `GET`, do `HrLockedFilter` chặn trước controller. Nhánh 403 `COMPANY_LOCKED` trong service vẫn giữ làm lớp phòng thủ thứ hai nhưng qua HTTP không ai chạm tới.

### 4.2 Ứng viên — recruitment-service

| Endpoint | Thành công |
| --- | --- |
| `GET /recruitment/me/invitations?status=&page=&size=` | 200 kèm `pendingCount` |
| `POST /recruitment/me/invitations/{id}/decline` body `{blockCompany}` | 204 |
| `GET /recruitment/me/invitation-prefs` | 200 `{pausedUntil, levels, blockedCompanies}` |
| `PUT /recruitment/me/invitation-prefs` | 200 (thay toàn bộ danh sách cấp độ) |
| `DELETE /recruitment/me/invitation-blocks/{companyId}` | 204 (idempotent) |

Chỉ `CANDIDATE`. Lời mời của người khác trả **404 chứ không 403**: không xác nhận giúp ai rằng id đó có tồn tại. `expired` suy ra từ hạn nộp theo giờ Việt Nam. Phản hồi **không có trường nào nhận diện người gửi** — hệ thống chưa từng lộ danh tính nhân viên cho ứng viên.

### 4.3 Nội bộ (X-Internal-Key)

| Endpoint | Service | Dùng cho |
| --- | --- | --- |
| `GET /internal/profiles/public-candidates?skillIds=&userIds=&limit=` | profile | tìm kiếm, và kiểm một người còn công khai hay không |
| `GET /internal/applications/stats?jobIds=` | recruitment | bảng JD, kèm `invitedCount` / `appliedFromInviteCount` |
| `POST /internal/invitations` | recruitment | nơi quyết định cuối cùng |
| `POST /internal/invitations/invitability` | recruitment | chỉ để vẽ giao diện, không phải lời hứa; trả kèm `applied` mỗi người và `quotaFull` của JD trong **một** lời gọi cho cả trang |

`public-candidates` **không phân trang**: sắp theo điểm khớp nên phải lấy cả tập rồi mới sắp được, phân trang ở nguồn sẽ cho thứ tự sai. Nhận `limit` (mặc định và trần 500) và báo `truncated`.

## 5. Ứng tuyển từ lời mời

**Hợp đồng API của UT-01 không đổi một chữ.** Trong chính transaction tạo đơn của `ApplicationWriteServiceImpl` có thêm đúng một câu lệnh:

```sql
UPDATE job_invitations SET status = 'APPLIED', application_id = ?, responded_at = ?
WHERE job_id = ? AND user_id = ? AND status = 'SENT'
```

Khớp theo `(job_id, user_id)` chứ không theo id lời mời do client gửi, nên đúng cả khi ứng viên vào JD bằng đường khác và frontend không thể quên truyền. Cùng DB, cùng transaction, không gọi mạng.

## 6. Dữ liệu

| Service | Migration | Bảng |
| --- | --- | --- |
| company | `V7__shortlists.sql` | `shortlists` |
| recruitment | `V10__job_invitations.sql` | `job_invitations`, `invitation_blocks`, `invitation_prefs`, `invitation_pref_levels`; nới `candidate_notifications.application_id` thành `NULL` và thêm `invitation_id` |
| recruitment | `V11__invitation_notification_outbox.sql` | `invitation_notification_outbox` |

`job_invitations` lưu **ảnh chụp** tên công ty, tiêu đề JD, cấp độ và hạn nộp tại lúc mời — ứng viên phải đọc được lời mời mà không cần gọi sang company-service, và nội dung không đổi sau lưng họ.

Email lời mời dùng outbox riêng theo đúng nếp của recruitment (mỗi họ thông báo một bảng), để không phải nới NOT NULL trên hai bảng outbox mà UT-01/UT-02 đang chạy. Người nhận tra từ identity lúc gửi; thư mang nguyên văn lời nhắn của HR nhưng **không nhắc tên HR**.

## 7. Cách chạy và thử

Hạ tầng và service như [DN-06](DN-06-job-match.md) mục 5, thêm `INTERNAL_SERVICE_KEY=dev-internal-key` ở profile, recruitment và company.

```powershell
docker compose --env-file .env -f infra/compose.yaml up -d postgres redis rabbitmq mailhog
mvn -f server/pom.xml -pl services/profile-service -am install -DskipTests
java -jar server/services/identity-service/target/identity-service-1.0.0-SNAPSHOT.jar --spring.profiles.active=dev
# tương tự cho profile (dev), recruitment, company (dev), gateway
npm.cmd --prefix web run dev
```

Chạy từ gốc repo thì đặt `COMPANY_UPLOAD_DIR` trỏ `server/services/company-service/data/uploads`, nếu không logo công ty sẽ vỡ ảnh.

**Nếu bạn đã từng chạy test nhánh này trước ngày 29/11/2026**, DB test còn lưu migration `V6__shortlists` cũ của company (nay đã đổi số thành `V7` để nhường V6 cho DN-07). Flyway sẽ báo "applied migration not resolved locally: 6". Tạo lại DB test là xong:

```powershell
docker exec rikkei-postgres psql -U postgres -c "DROP DATABASE IF EXISTS rikkei_jobs_test" -c "CREATE DATABASE rikkei_jobs_test"
```

Test backend của recruitment cần DB riêng: `UT01_TEST_DB_URL=jdbc:postgresql://localhost:5432/rikkei_jobs_test`, `UT01_TEST_DB_USER`/`PASSWORD=postgres`, và `-Dspring.datasource.hikari.maximum-pool-size=2`. **Không bao giờ trỏ test vào `rikkei_jobs`.**

E2E dùng Edge trên máy Windows: `$env:UT01_BROWSER_CHANNEL='msedge'`.

## 8. Ca kiểm thử

| # | Ca | Test |
| --- | --- | --- |
| 1 | Chỉ ứng viên trong `public_candidate_ids` xuất hiện; rút công khai thì biến mất khỏi kết quả và khỏi tổng số | `InternalPublicCandidateApiTest.returnsOnlyPublicCandidates`, `JobCandidateSearchApiTest.onlyPublicCandidatesAppear` |
| 2 | Không endpoint nào trả email/phone | `returnsNoContactFields`, `JobCandidateSearchApiTest.neverReturnsContactFields`, `CandidateInvitationApiTest.neverNamesTheHr` |
| 3 | Sắp theo điểm khớp giảm dần, `minScore` và `skillIds` lọc đúng | `sortsByMatchScoreDescending`, `filtersByMinScore`, `paginatesAfterSorting`, `stableOrderForEqualScores` |
| 4 | Điểm 49 → `INVITE_LOW_MATCH`; 50 → 201 | `JobInviteApiTest.lowMatchIs409AndNeverCallsRecruitment`, `invitesWhenMatchAtThreshold` |
| 5 | 30 lời mời chờ → `INVITE_QUOTA_FULL`; lời mời bị từ chối không chiếm chỗ | `InternalInvitationApiTest.jobQuotaFullIs409QuotaFull`, `declinedInvitationsDoNotFillQuota` |
| 6 | Năm lý do thuộc về ứng viên **không phân biệt được** | `InternalInvitationApiTest.responseNeverRevealsWhichRule` |
| 7 | Mời lại cùng JD cho người đã từ chối → 409, kể cả sau 90 ngày | `declinedSameJobCannotBeInvitedAgain`, `InvitationGateTest.declinedSameJobIsPermanent` |
| 8 | Hai request mời cùng lúc → một 201, một 409, đúng một hàng | `concurrentCreateKeepsOneRow` |
| 9 | Nộp đơn → lời mời thành `APPLIED` với đúng `application_id`; rollback thì vẫn `SENT` | `InvitationAppliedHookTest` (7 test) |
| 10 | Nộp đơn không qua trang lời mời vẫn thành `APPLIED` | `appliedWithoutInvitationPathWorks` |
| 11 | Gửi lời mời sinh đúng 1 thông báo + 1 outbox; email có lời nhắn HR, không có tên HR | `createsInvitationWithNotificationAndOutbox`, `SmtpInvitationMailSenderTest` (4 test) |
| 12 | Lời nhắn 49 ký tự → lỗi; 50 ký tự **tiếng Việt có dấu** → 201 | `messageTooShortIsRejected`, `vietnameseMessageCountsCharsNotBytes`, `vietnameseMessageAt50CharsIs201` |
| 13 | Biên hạn nộp theo giờ Việt Nam: đúng ngày hạn mời được, hôm sau thì không | `approvedJobOnDeadlineDayCanInvite`, `jobPastDeadlineCannotInvite` |
| 14 | HR công ty B gọi JD của A → 404 | `otherCompanyJobIs404` (ở cả 4 lớp test của company) |
| 15 | Công ty `LOCKED`: 401 `ACCOUNT_DISABLED` ở mọi endpoint (quy tắc DN-07) | `lockedCompanyIs401Everywhere`, `lockedCompanyIs401` (×2) |
| 16 | Ứng viên đã gỡ công khai → mời trả 404, không gọi recruitment | `JobInviteApiTest.nonPublicCandidateIs404` |
| 17 | `truncated` ở biên đúng bằng `limit` | `truncatedFalseWhenExactlyAtLimit`, `truncatedTrueWhenOverLimit` |
| 18 | Tham số lọc rác: `minScore` âm/>100 → 400; `skillIds` lạ hoặc trùng → bỏ qua | `negativeMinScoreIs400`, `minScoreOver100Is400`, `unknownSkillIdIsIgnored`, `duplicateSkillIdsAreDeduped` |
| 19 | `pausedUntil` quá khứ → chấp nhận; quá 90 ngày → 400 | `pastPausedUntilIsAccepted`, `pauseOver90DaysIs400` |
| 20 | profile/recruitment tắt → 503, không phải 500; cột "Ứng viên" hiện "—" | `profileDownIs503`, `recruitmentDownIs503`, e2e `dn03-hr-job-stats` |
| 21 | `GET /companies/me/jobs/summary` cũ giữ nguyên hình dạng | `JobApplicationStatsApiTest.summaryEndpointUnchanged` |
| 22 | Giao diện: lọc điểm, quan tâm, hộp mời đếm ký tự, câu trung tính, không có nút mời hàng loạt | `dn03-hr-sourcing.spec.ts` (5 test) |
| 23 | Giao diện ứng viên: từ chối không cần lý do, ô chặn công ty, tạm nghỉ, bỏ chặn | `dn03-candidate-invitations.spec.ts` (5 test) |

## 9. Hạn chế đã biết

**JD bị đóng sau khi đã mời.** Lời mời lưu ảnh chụp và chỉ suy ra "hết hạn" từ hạn nộp. HR đóng JD sớm thì trang lời mời vẫn hiện nút Ứng tuyển, và ứng viên gặp lỗi của UT-01 khi bấm. Hiển thị đúng đòi gọi company-service cho từng lời mời khi ứng viên mở trang — một lời gọi mạng cho một trường hợp hiếm. Nếu về sau thấy phiền, cách rẻ là company báo sang recruitment khi đóng JD.

**Không giới hạn tổng số lời mời của một công ty.** Công ty có 10 JD gửi được tới 300 lời mời. Có chủ ý: thứ cần chặn là lượng làm phiền *một ứng viên* phải chịu, và cái đó đã bị chặn bởi trần 5 lời mời chờ cộng nguội 30 ngày mỗi công ty. Hạn mức theo JD là để ép HR chọn kỹ trong từng vị trí, không phải để chặn tổng.

**Hạn mức không co giãn theo tỉ lệ bị từ chối.** Thay bằng áp lực nhẹ: trang tìm ứng viên hiện chính số của HR đó — "Đã mời 18 · Được ứng tuyển 3".

## 10. Trạng thái xác minh

- **Test backend tự động** (`mvn -f server/pom.xml clean test`, 2026-11-28): toàn bộ 12 module xanh. Riêng DN-03 thêm **company-service 289**, **recruitment-service 263**, **profile-service 188** (1 bỏ qua có sẵn).
- **Frontend**: `npm run type-check` sạch, `npm run lint` 0 lỗi (1 cảnh báo có sẵn ở `commitlint.config.mjs`), `npm run build` thành công. E2E toàn bộ **146 qua, 18 bỏ qua, 0 lỗi**; riêng DN-03 có 12 test ở `dn03-hr-sourcing`, `dn03-hr-job-stats`, `dn03-candidate-invitations`.
- **Chạy thật toàn luồng, 2026-11-28**: Postgres + MailHog trong Docker, mock LMS, identity + profile + recruitment + company (profile `dev`), gateway, web. Hai ứng viên được công khai hồ sơ qua **đúng luồng HS-05** (ứng viên đồng ý và gửi duyệt, cán bộ duyệt), không sửa thẳng DB.

| Ảnh | Nội dung |
| --- | --- |
| ![Cột Ứng viên](screenshots/DN-03/hr-jobs-applicants-column.png) | `/hr/jobs`: cột "Ứng viên" gộp tổng số đơn, số đang phỏng vấn và số offer, kèm liên kết "Tìm ứng viên" mỗi dòng |
| ![Tìm ứng viên](screenshots/DN-03/hr-candidate-search.png) | `/hr/jobs/{JD7}/candidates`: sắp theo điểm khớp giảm dần, kỹ năng đạt/thiếu, người đã nộp đơn vẫn hiện nhưng không có nút Mời |
| ![Lời nhắn quá ngắn](screenshots/DN-03/hr-invite-dialog-too-short.png) | Hộp Mời chặn lời nhắn dưới 50 ký tự, có bộ đếm |
| ![Hộp mời](screenshots/DN-03/hr-invite-dialog.png) | Lời nhắn hợp lệ, 112/500 ký tự. Không có nút mời hàng loạt ở bất kỳ đâu |
| ![Đã mời](screenshots/DN-03/hr-candidate-invited.png) | Sau khi gửi, thẻ chuyển sang "Đã mời" và nút Mời biến mất |
| ![Lời mời của ứng viên](screenshots/DN-03/candidate-invitations.png) | `/candidate/invitations`: tên công ty, JD, cấp độ, hạn nộp, **nguyên văn lời nhắn HR**, 64% khớp (đúng số DN-06), chuông báo 1 thông báo mới. Không có bất kỳ dấu vết nào của người gửi |
| ![Hộp từ chối](screenshots/DN-03/candidate-decline-dialog.png) | "Bạn không cần nêu lý do." Đúng một ô tích để nâng mức từ chối lên cả công ty |
| ![Tuỳ chọn nhận lời mời](screenshots/DN-03/candidate-invitation-prefs.png) | Tạm nghỉ 14/30/90 ngày, chọn cấp độ muốn nhận, danh sách công ty đã chặn |

Việc đã kiểm bằng tay ngoài ảnh: JD6 đang `CLOSED` trong DB dev nên lời mời cho nó bị chặn đúng bằng `INVITE_JOB_NOT_OPEN` — gate hoạt động trên stack thật, không chỉ trong test.

Dữ liệu tạo ra khi chụp (lời mời, tuỳ chọn, chặn công ty) đã được xoá lại. Hai hồ sơ công khai giữ nguyên vì đó là trạng thái hợp lệ của HS-05.


Từ 03/12/2026, mỗi item của `GET /companies/me/jobs/application-stats` thêm `totalApplications`: tổng số đơn của JD, gồm WITHDRAWN và từng lần nộp lại. Counts 6 trạng thái và hai số lời mời giữ nguyên nghĩa. Trang Hồ sơ ứng tuyển dùng trường tổng mới; lỗi thống kê hiện chưa tải được, không giả thành 0.
