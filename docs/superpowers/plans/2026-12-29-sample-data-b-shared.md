# B • Bộ dữ liệu dùng chung và các luồng nghiệp vụ — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Tạo bộ dùng chung theo 10A, có thể kiểm tra nghiệp vụ và đăng nhập theo vai trò trên môi trường thử.

**Architecture:** Các bộ chuyển đổi nghiệp vụ của phần A ghi lịch sử bằng SQL và dùng dịch vụ cho logic hiện tại. Mock ghép dữ liệu phiên bản mới lên dữ liệu nền và chỉ xuất bản khi đối soát đạt.

**Tech Stack:** Node.js 24, Express, Java 21, Spring Boot, Flyway, PostgreSQL 16, Next.js, Playwright.

**Spec:** [Thiết kế đã duyệt](../specs/2026-12-29-sample-data-design.md) · [Thứ tự và quy ước](2026-12-29-sample-data.md)

## Global Constraints

- Node.js 24, Java 21, Asia/Ho_Chi_Minh, lịch sử 12 tháng. Hai cấu hình và số lượng chính xác theo bảng ở kế hoạch tổng.
- Sáu lệnh `status/verify/seed/update/reset/clean`, mặc định xem trước. Không tự chạy khi deploy, không thêm máy, không lấy dữ liệu cá nhân thật.
- 10A hiển thị chung theo quyền hiện có. 11B tách theo người tạo, runId và thế hệ. Bảo vệ dữ liệu team, sáu tài khoản cũ, quyền admin, tệp và Campus.
- SQL có tham số, không sửa migration cũ, không tắt khóa ngoại. Dùng MailHog, Meet và AI giả lập cho dữ liệu mẫu. Không ghi bí mật vào mã, log hoặc báo cáo.

## Review Focus

- B1 — Khởi động lại mock khi đổi bộ mẫu không được làm mất điểm đã chấm.
- B2 — ID LMS ngoài danh sách dù đúng định dạng vẫn phải bị chặn.
- B3 — Thư nhắc trễ có người nhận ngoài phạm vi không được ra SMTP thật.
- B5 — CV đổi sau khi nộp không làm thay đổi bản chụp của đơn.
- B7 — Ngày bắt đầu theo giờ Việt Nam khác ngày UTC vẫn chặn xác nhận sớm.

---

## Bản đồ tệp

Cần A7. Dùng các tiền tố sau để chỉ đường dẫn từ gốc repo.

- `S/` là `scripts/sample-data/`. Mỗi tệp trong `S/src/domain/` xuất một hàm `registerX(registry: Map<string,Adapter>): void` với X tương ứng tên miền bên dưới. Đăng ký hàm ngay ở `S/src/domain/index.mjs` trong cùng task. Mỗi adapter cung cấp đủ ba hàm của A và ánh xạ liên kết ngoài cho A4.
- `J/<m>/` là `server/services/<m>-service/src/main/java/com/rikkei/jobs/<m>/`. `T/<m>/` thay main bằng test. Đọc migration tại `server/services/<m>-service/src/main/resources/db/migration/` trên đúng phiên bản. Không tự suy tên từ lớp Java.
- Các kiểm thử live dùng `node scripts/sample-data/test/live.mjs <suite>` (B4), mỗi suite nằm ở `S/test/live/<suite>.test.mjs`. Test với DB tạm đã chạy dịch vụ, API qua gateway, không trỏ tới server dùng chung. Các lệnh Maven và npm chạy ở gốc repo. Trước UI đọc [web/AGENTS.md](../../../web/AGENTS.md), [DESIGN.md](../../../DESIGN.md) và hướng dẫn cục bộ trong web/node_modules/next/dist/docs/. Dùng token và component hiện có.

### Task B1 — Danh mục Campus và ghi danh

**Files**

- Create: `mock/sample-catalog.js`, `S/src/campus.mjs`
- Modify: `mock/server.js`, `mock/lms-state.js`, `mock/lms-portal.js`, `mock/jd-cv.js`
- Test: `mock/test/sample-catalog.test.js`

**Interfaces**

- Consumes: `Manifest`, nguồn `mock/data.json`, snapshot từ `LMS_STATE_FILE`.
- Produces: `stageCatalog(bundle): Promise<Receipt>`, `activateCatalog(version): Promise<void>`, `snapshotCampus(): Promise<Buffer>`, `restoreCatalog(version): Promise<void>` bên CLI.

- [ ] 1. Viết kiểm thử `surviveRestart` với `assert.deepEqual(after.grade, before.grade)`, `assert.equal(after.baseUsers,6)`, `assert.equal(staged.visible,false)`. Kiểm rollback, xung đột courseId, ticket cũ và đổi danh mục khi giảng viên vừa chấm.
- [ ] 2. Chạy `npm test --prefix mock`. Mong đợi lỗi thiếu sample-catalog.js sau npm ci --prefix mock.
- [ ] 3. Thêm API chỉ trong mạng nội bộ `/internal/samples/catalog/{stage,activate,snapshot,restore,freeze,release}` kiểm khóa riêng, cờ bật và phiên bản mong đợi. Sử dụng callback lấy db mới nhất cho tra cứu LMS, portal và JD/CV. Không log payload hay vé.
- [ ] 4. Lưu từng phiên bản bất biến trong thư mục con của /campus, con trỏ active đổi nguyên tử. Snapshot gồm danh mục và rows đang phục vụ. Phân biệt ghi danh theo cặp LMS/course, bảo toàn phần ngoài bộ. Cập nhật bộ nhớ và file qua store duy nhất, chống ghi chồng lúc freeze, tự thu hồi khóa hết hạn. Không gọi reset mock toàn cục.
- [ ] 5. Chạy lại lệnh bước 2. Test hợp đồng mock đạt, restart không mất dữ liệu nền và version chưa activate không hiện ra.
- [ ] 6. Chỉ stage các tệp nêu trên. `git commit -m "feat(NT-09): stage versioned sample catalogs in Campus"`.

### Task B2 — Tài khoản LMS và chọn người dùng

**Files**

- Create: `J/identity/service/SampleDirectory.java`, `J/identity/controller/SampleDirectoryController.java`
- Modify: `mock/server.js`, `mock/lms-portal.js`, `J/identity/controller/DemoSsoController.java`, `J/identity/controller/DevSsoController.java`, `J/identity/config/security/config/IdentitySecurityConfig.java`, `web/src/services/lms-mock.service.ts`, `web/src/app/components/auth/lms-login-panel.tsx`, `J/identity/service/impl/SsoTicketServiceImpl.java`
- Test: `T/identity/SampleDirectoryTest.java`, `mock/test/lms-portal.test.js`, `web/e2e/sample-login.spec.ts`

**Interfaces**

- Consumes: Danh mục active B1, LmsClient và cơ chế xác thực sẵn có.
- Produces: `SampleDirectory.lookup(String id): Optional<SampleUser>` (record lồng chứa lmsUserId, email, fullName, role) và `GET /auth/dev/sample-users?q=&role=&scenario=&page=0&size=20` qua `/api/v1`, trả `{items,total}`.

- [ ] 1. Viết kiểm thử `unknownUser` với `assertTrue(directory.lookup("lms-unlisted-009").isEmpty())`. Kiểm thêm `expect(page.getByText("20 / 1000")).toBeVisible()` cho fixture local 1.000 ứng viên, kiểm riêng sáu tài khoản nền.
- [ ] 2. Chạy `mvn -f server/pom.xml -pl services/identity-service -am -Dtest=SampleDirectoryTest "-Dsurefire.failIfNoSpecifiedTests=false" test`. Mong đợi lỗi thiếu SampleDirectory.
- [ ] 3. Đối chiếu ID, vai trò và danh mục active từ B1 qua API nội bộ chỉ đọc do B2 thêm tại `mock/server.js`. Bỏ điều kiện regex cố định cho phần mở rộng. Chỉ cho CANDIDATE, MENTOR, STAFF được cấp, không mở rộng ADMIN. Tách secret cán bộ khỏi ứng viên trên server. Giữ portal theo ID/email, kiểm hash và giới hạn tốc độ.
- [ ] 4. Chỉ mở danh sách và vé dev khi local bật rõ, trả 404 khi tắt. UI local gọi API theo trang, lọc theo mã/vai trò/kịch bản, có trạng thái đang tải, rỗng và lỗi. Giữ đăng nhập protected và portal không công khai danh sách. Kiểm ở cả đường cấp vé và lúc đổi vé. Giữ trang local cũ khi tính năng tắt.
- [ ] 5. Chạy lại lệnh bước 2. Chạy thêm `npm test --prefix mock` và `npm run test:e2e --prefix web -- e2e/sample-login.spec.ts` với phản hồi danh sách giả lập. Tài khoản lạ và admin dùng sai secret đều bị từ chối.
- [ ] 6. Chỉ stage các tệp nêu trên. `git commit -m "feat(NT-09): resolve active LMS samples by role and page"`.

### Task B3 — Chặn gửi ra ngoài

**Files**

- Create: `S/sql/002-sample-views.sql`, `J/recruitment/service/SampleDeliveryPolicy.java`, `J/identity/service/SampleMailPolicy.java`
- Modify: `J/identity/service/impl/MailServiceImpl.java`, `J/recruitment/service/impl/SmtpApplicationMailSender.java`, `J/recruitment/service/impl/SmtpApplicationStatusMailSender.java`, `J/recruitment/service/impl/SmtpInterviewMailSender.java`, `J/recruitment/service/impl/SmtpInvitationMailSender.java`, `J/ai/service/AiService.java`, `J/recruitment/service/InterviewSchedulingService.java`, `S/src/preflight.mjs`, `S/src/store/registry.mjs`
- Test: `T/recruitment/SampleDeliveryTest.java`, `T/identity/SampleMailTest.java`, `T/ai/SampleAiTest.java`

**Interfaces**

- Consumes: Registry A3, quan hệ ứng viên, JD, HR, công ty và email.
- Produces: `decide(sampleOrigin, recipients): DEMO | NORMAL | BLOCK` cho cả hai đường mail. AI dùng MockAiClient khi người dùng thuộc mẫu.

- [ ] 1. Viết kiểm thử `delayedReminder` với `assertEquals(BLOCK, decide(true, mixed))`, `verifyNoInteractions(realSender)` và `verifyNoInteractions(realAi)` cho lời gọi AI đồng bộ, async, stream. Gửi thật của fixture thường vẫn dùng spy NORMAL.
- [ ] 2. Chạy `mvn -f server/pom.xml -am -pl services/identity-service,services/recruitment-service,services/ai-service "-Dtest=Sample*Test" "-Dsurefire.failIfNoSpecifiedTests=false" test`. Mong đợi lỗi chưa có chính sách.
- [ ] 3. Phân loại theo đối tượng nguồn và registry tại lúc gửi kể cả outbox đã xếp hàng. Với thao tác mẫu chỉ cho địa chỉ thuộc bộ đã đăng ký ở miền thử vào MailHog. Chặn khi thiếu căn cứ, đích hỗn hợp hoặc không có MailHog. Không ghi bí mật vào audit. Chỉ kích hoạt khi bật tính năng.
- [ ] 4. Kích hoạt theo cờ cấu hình server, đọc registry qua view chỉ đọc cho từng service, không cấp quyền sửa. Giữ masking, hạn mức và audit của AI. Không thay cấu hình AI toàn cục. Bắt buộc kiểm tra MEET_PROVIDER=mock và URL mock trước nạp. Khi cấu hình thay đổi sang Meet thật sau seed, chặn đặt lịch mẫu phía server ở `J/recruitment/service/InterviewSchedulingService.java` trước khi xuất yêu cầu, kiểm tra tại điểm gọi client.
- [ ] 5. Chạy lại lệnh bước 2. Các test Java đạt cả chế độ tắt và đường outbox chạy trễ, không có cuộc gọi Google, SMTP hay AI thật từ mẫu.
- [ ] 6. Chỉ stage các tệp nêu trên. `git commit -m "feat(NT-09): isolate sample mail and provider calls"`.

### Task B4 — Stack thử và người dùng

**Files**

- Create: `S/test/live.mjs`, `web/playwright.samples.config.ts`, `S/test/support/stack.mjs`, `S/compose.test.yaml`, `S/src/domain/index.mjs`, `S/src/domain/identity.mjs`, `S/src/domain/people.mjs`
- Modify: `S/package.json`, `S/package-lock.json`, `S/src/manifest.mjs`, `S/src/cli.mjs`
- Test: `S/test/live/identity.test.mjs`

**Interfaces**

- Consumes: Manifest A2, catalog B1, preflight A3.
- Produces: `withStack(options,fn): Promise<void>` và `registerIdentity` cho public.users và người LMS. `adapters(): Map<string,Adapter>` trả danh sách miền đang hỗ trợ.

- [ ] 1. Viết kiểm thử `loginTwice` với `assert.equal(second.userId, first.userId)` và `assert.equal(newAdmins,0)`. Test va chạm email viết hoa, dữ liệu nền cũ và khóa tài khoản.
- [ ] 2. Chạy `node scripts/sample-data/test/live.mjs identity`. Mong đợi lỗi thiếu live runner.
- [ ] 3. Tạo stack thử bằng Compose có tên ngẫu nhiên, DB trống chạy Flyway, network và volume riêng, chỉ cổng loopback ngẫu nhiên. Loại container_name, volume và network đặt tên cố định của compose.yaml trước khi up, tắt seed dev. Guard chỉ teardown dự án có nhãn do fixture tạo. Đóng gói classpath và cấu hình thực, đối chiếu fingerprint migration từ DB thử. Cấu hình Playwright riêng yêu cầu biến SAMPLE_BASE_URL do runner cấp, không dùng webServer mặc định hay fixture UI, tắt thu trace chứa thông tin xác thực. Không cho URL ngoài danh sách stack thử.
- [ ] 4. Sinh nghề Java, frontend, backend, fullstack, mobile, AI/data, kiểm thử, DevOps, UI/UX và BA theo danh mục. Gắn dự án, lương, trình độ và JD tương thích. Tạo tên tiếng Việt, email trong `sample.rikkeijobs.test`, mã LMS riêng ổn định theo khóa, 1 staff và số mentor/ứng viên theo bảng. Tạo trước public.users đúng Role, mã LMS, trạng thái và khóa, không dùng lại ID sáu tài khoản cũ. HR chờ gắn company ở B6. Hash bằng bcryptjs theo PasswordEncoder của service, secret nhận ở runtime.
- [ ] 5. Đăng ký tên vào catalog tạm, kích hoạt sau khi xác minh tĩnh và giữ đường vào chưa công bố trong lúc kiểm tra trên stack thử, so ID với `SsoUserServiceImpl.findOrCreate` qua SSO thử. Bản CLI chưa đủ adapter chặn apply ngoài fixture. Các suite phải dừng nếu thiếu fixture tạm.
- [ ] 6. Chạy lại lệnh bước 2. Đăng nhập hai lần không sinh bản ghi thứ hai, mỗi suite có teardown độc lập trên cả đường lỗi.
- [ ] 7. Chỉ stage các tệp nêu trên. `git commit -m "feat(NT-09): seed sample identities in a disposable test stack"`.

### Task B5 — Hồ sơ và CV riêng theo ứng viên

**Files**

- Create: `S/src/domain/profile.mjs`, `S/src/assets.mjs`, `J/profile/controller/InternalSampleCvController.java`
- Modify: `mock/jd-cv.js`, `J/profile/config/ProfileSecurityConfig.java`, `S/package.json`, `S/package-lock.json`, `S/src/domain/index.mjs`
- Test: `S/test/live/profile.test.mjs`, `mock/test/jd-cv.test.js`, `T/profile/InternalSampleCvTest.java`

**Interfaces**

- Consumes: B4, `CvService.render(UUID,UUID)` và `CvPdfRenderer.render(Rendered)` hiện có.
- Produces: `registerProfile`, `renderPdf(ownerId,cvId): Promise<Buffer>` qua `GET /internal/samples/owners/{owner}/cvs/{id}/pdf`.

- [ ] 1. Viết kiểm thử `freezeCv` với `assert.notDeepEqual(pdfA,pdfB)`, `assert.equal(wrongOwner.status,404)` và `assert.deepEqual(readSnapshot(),original)` sau sửa CV.
- [ ] 2. Chạy `node scripts/sample-data/test/live.mjs profile`. Mong đợi lỗi chưa có CV tương ứng.
- [ ] 3. Sinh profile.candidate_profiles, work_profiles, educations, languages, certificates, portfolio_projects, skill_evidences, skill_scores, trạng thái công khai và đồng ý. Tạo ảnh PNG bằng pngjs, metadata uploaded_files và đường dẫn theo ProfileFileService. Dùng danh mục kỹ năng thật, hồ sơ thiếu mục tùy chọn vẫn có tên và học vấn.
- [ ] 4. Ghi một cvs và cv_sections mỗi hồ sơ. Endpoint kiểm khóa nội bộ, cờ, cả owner và CV trong registry. Tái sử dụng renderer, không đưa endpoint qua gateway. Đưa bản đã render vào kho mock theo owner/cvId. Luồng JWT hiện tại của mock kiểm quyền trước khi đọc, giữ sample.pdf cho fixture cũ.
- [ ] 5. Hàm `storeSnapshot(applicationId,pdf): Promise<Receipt>` ghi bất biến `<applicationId>.pdf` theo LocalCvSnapshotStorage vào recruitment_cvs. Đọc PDF qua pdfjs-dist trong test để đối chiếu tên tiếng Việt và vị trí.
- [ ] 6. Chạy lại lệnh bước 2. Chạy thêm `npm test --prefix mock` và `mvn -f server/pom.xml -pl services/profile-service -am -Dtest=InternalSampleCvTest "-Dsurefire.failIfNoSpecifiedTests=false" test`. Không lẫn chủ CV.
- [ ] 7. Chỉ stage các tệp nêu trên. `git commit -m "feat(NT-09): render individual sample profiles and CV snapshots"`.

### Task B6 — Doanh nghiệp, HR, tin và tìm kiếm

**Files**

- Create: `S/src/domain/company.mjs`, `S/src/domain/search.mjs`
- Modify: `S/src/domain/index.mjs`, `S/src/domain/identity.mjs`
- Test: `S/test/live/company.test.mjs`

**Interfaces**

- Consumes: B4–B5 và `CandidateIndexService.sync(String authorization)` qua luồng tìm kiếm có quyền.
- Produces: `registerCompany`, `registerSearch`, `syncSearch(ctx,companyId): Promise<Receipt>` và ánh xạ companyId, branchId, jobId.

- [ ] 1. Viết kiểm thử `mixPublicOnly` với `assert.deepEqual(ids.sort(),[existingPublic,samplePublic].sort())` cho bộ lọc kiểm soát có thêm một hồ sơ ẩn. `assert.equal(foreignHr.status,403)` cho thao tác trái quyền theo hợp đồng.
- [ ] 2. Chạy `node scripts/sample-data/test/live.mjs company`. Mong đợi lỗi thiếu công ty và tin.
- [ ] 3. Tạo companies, company_branch, company_hr gắn đúng public.users.company_id và HR đăng nhập được, hai HR mỗi công ty. Tạo logo UUID.png theo FileSystemLogoStorage, tin nháp, chờ duyệt, mở, đóng, jobs, job_provinces, job_skills và lượt xem theo tháng. Đặt doanh nghiệp chờ duyệt trong nhóm testing, bảo đảm nhóm này vẫn có công ty đã duyệt. Kiểm giới hạn quyền sau đăng nhập.
- [ ] 4. Dùng luồng tìm kiếm HR được cấp quyền trên dữ liệu mẫu để đồng bộ, chờ mốc chỉ mục với timeout. Không reset mốc chung. Đối chiếu cả thêm và gỡ công khai, match_scores, chi nhánh, quyền liên hệ. Khai báo trong A4 các liên kết shortlist, lời mời, chỉ mục và đối tượng ngoài bộ.
- [ ] 5. Chạy lại lệnh bước 2. Đúng 20/40/150 hoặc 5/10/30, tìm được cả hai nguồn hợp lệ và giữ dữ liệu cũ sau sync lặp.
- [ ] 6. Chỉ stage các tệp nêu trên. `git commit -m "feat(NT-09): link employers jobs and candidate search"`.

### Task B7 — Ứng tuyển đến nhận việc

**Files**

- Create: `S/src/domain/recruitment.mjs`, `S/src/domain/calendar.mjs`, `S/src/domain/offers.mjs`
- Modify: `S/src/domain/index.mjs`
- Test: `S/test/live/recruitment.test.mjs`

**Interfaces**

- Consumes: B5 `storeSnapshot`, B6 tin đã duyệt và chi nhánh hợp lệ.
- Produces: `registerRecruitment`, `canConfirm(now: string,startDate: string): boolean`, `buildTimeline(items,anchor): Item[]` và fixture UT-OFFER-01/02.

- [ ] 1. Viết kiểm thử `vietnamStart` với `assert.equal(canConfirm("2026-12-29T16:59:59Z","2026-12-30"),false)` và `assert.equal(canConfirm("2026-12-29T17:00:00Z","2026-12-30"),true)` theo quy tắc kiểm tra lịch. Thử API xác nhận lại và `assert.equal(records.length,1)`.
- [ ] 2. Chạy `node scripts/sample-data/test/live.mjs recruitment`. Mong đợi lỗi chưa có đơn và vòng phỏng vấn.
- [ ] 3. Sinh applications, application_status_history và CV theo từng đơn, không có cặp người/tin đang hoạt động trùng. Tạo contact_requests, job_invitations, candidate_notifications, không tạo outbox lịch sử ở trạng thái chờ gửi.
- [ ] 4. Sinh interview_rounds, interview_slots, interview_schedules, không trùng lịch theo HR hoặc ứng viên. Ràng buộc ngày đăng, đơn, kết thúc vòng, hạn trả lời và ngày đi làm. Đếm số lịch theo schedules. Tạo cả lịch tương lai và trường hợp hủy/đổi.
- [ ] 5. Dựng offers đúng phiên bản và employment_records. Ánh xạ SENT→OFFER, ACCEPTED→HIRED, DECLINED/EXPIRED→REJECTED, REVOKED→INTERVIEW. Tạo UT-OFFER-01 đã xong mọi vòng và PASS vòng cuối, hạn trả lời sau hiện tại và trước 00:00 ngày đi làm tại Việt Nam, UT-OFFER-02 đến ngày đi làm. Thực hiện bước tiếp theo qua API UT-06/07 trong test riêng, không chuyển trạng thái hai lần khi seed.
- [ ] 6. Chạy lại lệnh bước 2. Đủ SUBMITTED, SCREENING, INTERVIEW, OFFER, HIRED, REJECTED, WITHDRAWN cùng 5 trạng thái offer. Đạt 800/200 hoặc 100/20. Đối chiếu Kanban, báo cáo theo tháng và luồng nộp trùng/rút đơn trên API.
- [ ] 7. Chỉ stage các tệp nêu trên. `git commit -m "feat(NT-09): seed recruitment history and offer scenarios"`.

### Task B8 — Đánh giá và lộ trình học

**Files**

- Create: `S/src/domain/assessment.mjs`, `S/src/domain/learning.mjs`
- Modify: `S/src/domain/index.mjs`, `S/src/campus.mjs`
- Test: `S/test/live/learning.test.mjs`

**Interfaces**

- Consumes: B1, B4, B5, người đánh giá và các danh mục Flyway đã có.
- Produces: `registerAssessment`, `registerLearning`, `verifyEvidence(ctx,userId): Promise<Finding[]>`.

- [ ] 1. Viết kiểm thử `gradeOnce` với `assert.equal(await evidenceCount(user,course),1)` sau hai lần đồng bộ. `assert.equal(ownedCourseCount,30)` ở cấu hình full. Kiểm một người chưa đạt và một người đủ điều kiện huy hiệu.
- [ ] 2. Chạy `node scripts/sample-data/test/live.mjs learning`. Mong đợi lỗi chưa có dữ liệu DG/DT.
- [ ] 3. Tham chiếu evaluation_templates, evaluation_criteria, skills, target_positions sẵn có. Liên kết self_assessments, self_assessment_scores, evaluations, evaluation_scores và bằng chứng mentor. Kiểm tra kết quả điểm và huy hiệu qua DG-02/03/04. Không đổi trọng số chung.
- [ ] 4. Tạo khóa học trong catalog B1, skill_course_mappings, candidate_targets, gap_results, learning_paths, learning_path_steps, candidate_cohorts và enrollments. Dùng một nguồn cho điểm, trạng thái, tiến độ ở Jobs và Campus. Dùng API chấm mock rồi sync trong test, kiểm tra mapping và dữ liệu bên ngoài vẫn nguyên.
- [ ] 5. Chạy lại lệnh bước 2. Đủ 10/30 khóa mới, gợi ý phù hợp khoảng thiếu, đối chiếu tiến độ và báo cáo lớp DT-04.
- [ ] 6. Chỉ stage các tệp nêu trên. `git commit -m "feat(NT-09): connect assessments and Campus learning progress"`.

### Task B9 — Thực tập và AI

**Files**

- Create: `S/src/domain/internships.mjs`, `S/src/domain/ai.mjs`
- Modify: `S/src/domain/index.mjs`, `S/src/campus.mjs`
- Test: `S/test/live/internships-ai.test.mjs`

**Interfaces**

- Consumes: B3, B6–B8, dữ liệu IOC trong mock.
- Produces: `registerInternships`, `registerAi`, bộ kịch bản TT-01..04 và AI-01..05.

- [ ] 1. Viết kiểm thử `expiredEvaluation` với `assert.equal(accepted,false)` cho liên kết hết hạn. `assert.equal(realProviderCalls,0)`, `assert.equal(maskedLog.includes(rawEmail),false)` và kiểm hạn mức trên fixture.
- [ ] 2. Chạy `node scripts/sample-data/test/live.mjs internships-ai`. Mong đợi lỗi chưa có kịch bản TT và AI.
- [ ] 3. Gắn nhu cầu thực tập, recruitment.internship_placements, profile.internships và internship_tasks với IOC, assessment.internship_batch_links và evaluation_links. Tạo liên kết qua luồng TT-04, chỉ lưu và tra cứu thông tin được phép, không log token. Kiểm đúng người, thời hạn, tiến độ sau đồng bộ.
- [ ] 4. Sinh job_recommendations, ai_drafts, interview_practices, practice_questions, chat_conversations/messages, ai_usage và ai_logs khớp JD và hồ sơ. Dùng phản hồi giả định qua mock, kiểm hạn mức/tắt AI trên stack tạm. Không ghi ai_config chung.
- [ ] 5. Chạy lại lệnh bước 2. Đúng kết quả đánh giá, dữ liệu đã che, số lượt AI nhất quán và dữ liệu nền không đổi.
- [ ] 6. Chỉ stage các tệp nêu trên. `git commit -m "feat(NT-09): add internship and simulated AI scenarios"`.

### Task B10 — Tra cứu kịch bản và nghiệm thu bộ chung

**Files**

- Create: `S/src/scenarios.mjs`, `S/src/domain/references.mjs`, `S/src/catalog-report.mjs`, `docs/sample-data/scenarios.md`
- Modify: `S/src/domain/index.mjs`, `S/src/engine/verify.mjs`
- Test: `S/test/live/shared.test.mjs`, `web/e2e/sample-shared.spec.ts`

**Interfaces**

- Consumes: A7 và toàn bộ adapter B1–B9.
- Produces: `scenario(id,manifest): Manifest`, `writeGuide(ctx,manifest): Promise<string>`, `checkShared(ctx): Promise<Finding[]>`.

- [ ] 1. Viết kiểm thử `allRoles` với `assert.equal(loginsOk,1056)` và `assert.equal(readablePdfs,1000)` trên full, 116 và 100 trên compact, admin nền kiểm riêng. `await expect(savedCard).toBeVisible()` sau tải lại cùng browser context.
- [ ] 2. Chạy `node scripts/sample-data/test/live.mjs shared`. Mong đợi lỗi thiếu ánh xạ kịch bản.
- [ ] 3. Liệt kê từng luồng từ mục 7 thiết kế và hợp đồng `docs/api/`, ánh xạ vai trò, mã tài khoản, ID, bước làm, kết quả và thao tác phục hồi. Xuất danh sách riêng cho team từ registry, tài liệu Git chỉ chứa ví dụ giả lập và tên nơi cấp thông tin đăng nhập. Dùng tập đóng phụ thuộc khi trích kịch bản, tách phần có thể ghi khỏi nền chỉ đọc.
- [ ] 4. Hoàn thiện quy tắc tham chiếu ngoài cho mỗi miền, kiểm siêu dữ liệu schema, chặn miền chưa có quy tắc. Kiểm đủ bộ qua verify chỉ đọc. Đăng nhập hết và xuất PDF là suite live riêng, tuần tự có giới hạn tốc độ, không thu token. Chỉ danh mục hoàn chỉnh vượt kiểm tra mới công bố. Kết thúc B10 bằng kiểm tra adapter theo đủ loại, giữ chặn ngoài fixture cho tới khi cấu hình host C5 hợp lệ.
- [ ] 5. Chạy all hai lần, hoán vị nhóm, đổi version, ngắt từng giai đoạn, thử clean có dữ liệu ngoài. Playwright kiểm tra từng vai trò, hai UT-OFFER, tìm kiếm hỗn hợp, thông báo và lưu tin bằng `web/src/hooks/use-job-board.ts` trong context riêng. Không tạo bảng saved_jobs.
- [ ] 6. Chạy lại lệnh bước 2. Từ runner shared, gọi `npm run test:e2e --prefix web -- --config=playwright.samples.config.ts e2e/sample-shared.spec.ts` khi stack tạm còn mở. Đủ khóa, danh sách luồng có bằng chứng, không gửi thư thật. Các ca chưa chạy phải báo thiếu.
- [ ] 7. Chỉ stage các tệp nêu trên. `git commit -m "feat(NT-09): publish sample scenarios and verify shared flows"`.
