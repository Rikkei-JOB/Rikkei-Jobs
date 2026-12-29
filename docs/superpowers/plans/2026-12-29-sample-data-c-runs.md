# C • Bản sao cho tester và vận hành EC2 — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Cho hai tester cùng tạo, đặt lại và dọn kịch bản trên một máy mà không ảnh hưởng nhau hoặc bộ chung.

**Architecture:** Dùng một dự án Compose tạm với tài nguyên riêng cho mỗi thế hệ bản sao. Một trình điều phối trên máy đích dùng registry phần A và bộ sinh phần B, khóa chung với deploy, chỉ mở truy cập sau kiểm tra.

**Tech Stack:** Node.js 24, Docker Compose, PostgreSQL 16, Bash, flock, GitHub Actions, Playwright.

**Spec:** [Thiết kế đã duyệt](../specs/2026-12-29-sample-data-design.md) · [Thứ tự và quy ước](2026-12-29-sample-data.md)

## Global Constraints

- Node.js 24, Java 21, Asia/Ho_Chi_Minh, lịch sử 12 tháng. Hai cấu hình và số lượng chính xác theo bảng ở kế hoạch tổng.
- Sáu lệnh `status/verify/seed/update/reset/clean`, mặc định xem trước. Không tự chạy khi deploy, không thêm máy, không lấy dữ liệu cá nhân thật.
- 10A hiển thị chung theo quyền hiện có. 11B tách theo người tạo, runId và thế hệ. Bảo vệ dữ liệu team, sáu tài khoản cũ, quyền admin, tệp và Campus.
- SQL có tham số, không sửa migration cũ, không tắt khóa ngoại. Dùng MailHog, Meet và AI giả lập cho dữ liệu mẫu. Không ghi bí mật vào mã, log hoặc báo cáo.

## Review Focus

- C1 — Gửi lại yêu cầu tạo sau khi mất mạng trả cùng runId, đổi nội dung thì xung đột.
- C2 — Không đủ tài nguyên cho hai lượt đồng thời phải báo thiếu trước khi ảnh hưởng máy chung.
- C3 — Biết URL hoặc ID của bản sao người khác không cho phép truy cập.
- C4 — Phiên và tác vụ đến muộn từ thế hệ cũ không được ghi vào thế hệ mới.
- C6 — Workflow giả mạo người chạy, nhánh hoặc bản phát hành phải dừng trước thao tác trên máy.

---

## Bản đồ tệp

Cần B10 để chạy xuyên suốt. `S/` là `scripts/sample-data/`, các đường dẫn khác từ gốc repo. `S/src/runs/` quản lý quyền sở hữu và vòng đời, `S/ops/` là tập lệnh cố định do quản trị máy cài, `S/edge/` là cổng tạm chỉ cho bản sao. Phần C chạy được trên máy thử Linux trước khi cấu hình bất kỳ đích SSH nào.

**Quyết định kỹ thuật đề xuất cho 11B.** Tách ở mức dự án Compose giúp không phải sửa từng truy vấn SQL, bộ nhớ đệm và tác vụ hẹn giờ của tám service. Chỉ khởi chạy các service bắt buộc theo đồ thị phụ thuộc kịch bản, tính cả gateway và các dịch vụ mà nó cần để sẵn sàng. Không tạo bản sao từ dump của bộ chung. Đo bộ nhớ, CPU, dung lượng và thời gian khởi động với hai bản sao trước khi mở tính năng. Nếu không đủ tài nguyên thì báo 11B chưa đạt, vẫn cho dùng phần 10A độc lập. Không tự chuyển sang dùng chung bảng, không cấp thêm máy.

**Hợp đồng** `Run` gồm runId (UUID), generation (số nguyên từ 1), owner, scenario, requestId, version, anchor, digest, release, state và danh sách tài nguyên. Dùng phạm vi `runId/generation` ở cả registry máy chủ và registry trong bản sao. `Host` do quản trị viên cấu hình, gồm danh sách đích, giới hạn, miền dành cho bản sao, nơi lưu trạng thái và danh tính được phân quyền.

### Task C1 — Danh tính và yêu cầu lặp

**Files**

- Create: `S/sql/003-runs.sql`, `S/src/runs/registry.mjs`, `S/src/runs/auth.mjs`
- Modify: `S/src/store/registry.mjs`
- Test: `S/test/runs.test.mjs`

**Interfaces**

- Consumes: `Actor`, `Request`, `scenario` từ B10, registry A3.
- Produces: `reserve(actor,req,manifest): Promise<Run>`, `authorize(actor,run,action): void`, `transition(run,expected,next): Promise<Run>`.

- [ ] 1. Viết kiểm thử `retrySameOwner` với `assert.equal(retry.runId,first.runId)` khi hai lần tạo đồng thời. `assert.throws(() => authorize(b,aRun,"reset"),/DENIED/)`. Cùng requestId khác scenario phải xung đột.
- [ ] 2. Chạy `node --test scripts/sample-data/test/runs.test.mjs`. Mong đợi lỗi thiếu reserve.
- [ ] 3. Đặt unique (env,owner,request_id) và lưu digest tham số. Ghi snapshot manifest bất biến đã lọc secret, khóa ảnh release, ghi nhận mọi tài nguyên cấp riêng và nền tham chiếu. Trả về kết quả đã có chỉ khi cùng digest.
- [ ] 4. Chỉ chủ hoặc người có quyền quản lý bản sao được phép thao tác, kiểm tra cả status/verify. Chuyển trạng thái có điều kiện theo generation và trạng thái cũ. Luồng tạo RESERVED → BUILDING → READY, lỗi sang RECOVERY_REQUIRED, không thể mở khi chưa READY.
- [ ] 5. Chạy lại lệnh bước 2. Hai owner có mã khác nhau. Gửi lại cùng yêu cầu không tạo thêm tài nguyên và không lộ dữ liệu người khác.
- [ ] 6. Chỉ stage các tệp nêu trên. `git commit -m "feat(NT-09): reserve owned scenario runs idempotently"`.

### Task C2 — Tài nguyên theo thế hệ

**Files**

- Create: `S/compose.run.yaml`, `S/src/runs/project.mjs`, `S/ops/run-project.sh`, `S/src/runs/capacity.mjs`
- Modify: `S/test/support/stack.mjs`
- Test: `S/test/project.test.mjs`, `S/test/live/capacity.test.mjs`

**Interfaces**

- Consumes: `Run`, `Host`, danh mục ảnh từ `$STATE_DIR/current.json`, `scenario(id,manifest)` và A7.
- Produces: `projectSpec(run,host): Project`, `admit(project,measurements): Reservation`, `provision(run): Promise<Receipt[]>`.

- [ ] 1. Viết kiểm thử `twoProjects` với `assert.equal(intersection(a.volumes,b.volumes).length,0)`, `assert.deepEqual(publishedDbPorts,[])`, `assert.equal(spawnCount,0)` khi thiếu RAM hoặc đĩa.
- [ ] 2. Chạy `node --test scripts/sample-data/test/project.test.mjs`. Mong đợi lỗi thiếu projectSpec.
- [ ] 3. Dùng project name từ UUID chuẩn và thế hệ. Tạo PostgreSQL 16, Campus, MailHog, gateway, web và dịch vụ theo ảnh đã ghim. Tách khóa JWT, tài khoản DB, internal key, network nội bộ, volume và thư mục theo generation. Tắt dev seed, admin, Google và kết nối nhà cung cấp thật. Chỉ cổng C3 được tiếp nhận lưu lượng. Không dùng container_name hay volume đặt tên toàn cục.
- [ ] 4. Chạy Flyway từ ảnh dịch vụ, tạo registry riêng và nạp tập phụ thuộc của kịch bản qua A7. Ghi runId, generation trên nhãn tài nguyên, đầu nhật ký và mọi lệnh nội bộ. Lưu runId/generation trong registry nội bộ gắn với từng DB, volume, tác vụ, hàng đợi và log của dự án. Không có kết nối đến DB chung. Tái dùng `execute` nội bộ của A7, không gọi lại lệnh điều phối `seed --scope=run`.
- [ ] 5. Đo peak với `node scripts/sample-data/test/live.mjs capacity` trên máy thử. Lưu dự trù và mức dự phòng vận hành theo đích, kiểm tra và giữ chỗ nguyên tử trước khi khởi động. Khi reset tính cả thời gian giữ bản cũ. Thiếu số đo hoặc giới hạn thì chặn cấp phát.
- [ ] 6. Chạy lại lệnh bước 2. Hai dự án cùng máy đạt health, không trùng tài nguyên, không đọc được mạng bên kia. Báo cáo mức sử dụng từng giai đoạn.
- [ ] 7. Chỉ stage các tệp nêu trên. `git commit -m "feat(NT-09): provision isolated scenario projects on one host"`.

### Task C3 — Cổng truy cập của chủ bản sao

**Files**

- Create: `S/edge/server.mjs`, `S/edge/session.mjs`, `S/ops/routes.sh`, `infra/deploy/sample-run.nginx.conf`, `infra/deploy/sample-run.caddy`
- Modify: `S/compose.run.yaml`
- Test: `S/test/edge.test.mjs`, `web/e2e/sample-access.spec.ts`

**Interfaces**

- Consumes: `Run`, cấu hình operator của Host và thông tin xác thực tester cấp ngoài Git.
- Produces: `allow(request,run,session): boolean`, `publishRoute(run): Promise<void>`, `unpublishRoute(run): Promise<void>`.

- [ ] 1. Viết kiểm thử `wrongOwner` với `assert.equal(allow(req,aRun,bSession),false)`. Thử cả URL trực tiếp, header giả, refresh, SSO và tải CV trước đăng nhập.
- [ ] 2. Chạy `node --test scripts/sample-data/test/edge.test.mjs`. Mong đợi lỗi thiếu kiểm tra phiên ngoài.
- [ ] 3. Thiết lập origin HTTPS riêng gồm runId và generation dưới miền thử đã cấu hình. Có DNS/TLS và reverse proxy đang dùng thì cài đúng mẫu Nginx hoặc Caddy. Local thử bằng ánh xạ loopback riêng. Không mở trực tiếp gateway, mock hay DB. Không cho client lựa chọn upstream.
- [ ] 4. Cổng tạm xác thực người được cấp theo cùng subject ở C1 bằng thông tin riêng của tester, hash cấp từ kho cấu hình máy. Phiên HttpOnly, Secure trên HTTPS, host-only, có hạn dùng, gắn owner và generation. Kiểm tra mọi đường dẫn kể cả `/lms-demo/`, tách cookie cổng khỏi cookie ứng dụng. Giới hạn đăng nhập, không log secret.
- [ ] 5. Sau khi qua cổng vẫn phải đăng nhập tài khoản nghiệp vụ trong kịch bản. Chỉ mở đường web, gateway và Campus cho phép, chặn quản trị toàn cục, internal, vé dev và tài khoản ngoài kịch bản. Kiểm cấu hình trước khi reload và đóng route nếu health hoặc quyền không đạt.
- [ ] 6. Chạy lại lệnh bước 2. Dùng fixture C2 chạy `npm run test:e2e --prefix web -- --config=playwright.samples.config.ts e2e/sample-access.spec.ts`. Chủ truy cập đúng vai trò, B không đọc được dữ liệu A. Origin mới không kế thừa localStorage hoặc cookie cũ.
- [ ] 7. Chỉ stage các tệp nêu trên. `git commit -m "feat(NT-09): restrict temporary scenario access by owner"`.

### Task C4 — Reset, khôi phục sau lỗi và clean

**Files**

- Create: `S/src/runs/lifecycle.mjs`, `S/src/runs/verify.mjs`
- Modify: `S/src/cli.mjs`, `S/src/engine/backup.mjs`
- Test: `S/test/run-lifecycle.test.mjs`, `S/test/live/run-reset.test.mjs`

**Interfaces**

- Consumes: C1–C3 và A6, A7.
- Produces: `executeRun(host,actor,req): Promise<Report>`, `drain(run): Promise<void>`, `retire(run,receipts): Promise<void>`.

- [ ] 1. Viết kiểm thử `lateEvent` với `assert.equal(after.runId,before.runId)`, `assert.equal(after.generation,before.generation+1)` và `assert.equal(await deliver(oldEvent),false)`. Thử lỗi sao lưu và lỗi verify khi dựng lại.
- [ ] 2. Chạy `node --test scripts/sample-data/test/run-lifecycle.test.mjs`. Mong đợi lỗi thiếu executeRun.
- [ ] 3. Tách CLI theo scope trước khi mở client dữ liệu. Seed xuất mã, phiên bản, ngày, vai trò và hướng dẫn, không gửi secret. Status/verify đọc đúng dự án. Update run chỉ cập nhật bản chưa có thay đổi người dùng theo A4, pin phiên bản sau khi kiểm tra thành công.
- [ ] 4. Reset lấy khóa qua `withLock` của A7 (dùng fixture trước C5), chuyển DRAINING và gỡ route. Ngừng nhận việc, chờ yêu cầu đang chạy và dừng worker đúng dự án. Nếu chưa rút hết thì dừng. Kiểm tra nhãn và liên kết, snapshot DB, mock, tệp, metadata điều phối. Dùng manifest đã lưu dựng thế hệ mới, xoay toàn bộ phiên và khóa. Chỉ đổi con trỏ READY, công bố origin mới khi verify đạt.
- [ ] 5. Với clean, lưu backup rồi thu hồi đúng tài nguyên đối chiếu đủ owner/project/runId/generation và danh mục registry. Giữ nhật ký và bản sao dự phòng. Kiểm thử cục bộ bằng cùng giao diện khóa và lưu trữ qua fixture A7. Khi lỗi giữ RECOVERY_REQUIRED, tiếp tục từ nhật ký dưới khóa, không mở lại phiên cũ. Bộ chung all không duyệt tài nguyên của run.
- [ ] 6. Chạy lại lệnh bước 2. `node scripts/sample-data/test/live.mjs run-reset` đạt với hai tester, B tiếp tục trả lời offer khi A reset và clean. Sự kiện cũ bị loại bỏ.
- [ ] 7. Chỉ stage các tệp nêu trên. `git commit -m "feat(NT-09): reset one scenario generation without affecting others"`.

### Task C5 — CLI trên máy đích và khóa cùng deploy

**Files**

- Create: `S/Dockerfile`, `S/compose.tool.yaml`, `S/compose.samples.yaml`, `S/ops/execute.sh`, `S/ops/install.sh`, `S/ops/host.example.json`, `S/ops/backup.sh`
- Modify: `S/src/cli.mjs`, `S/src/engine/backup.mjs`
- Test: `S/test/host.test.sh`

**Interfaces**

- Consumes: A7, C4, `scripts/deploy/ec2-release.sh`, `scripts/deploy/backup-db.sh`, `$STATE_DIR/deploy.lock`.
- Produces: `bash scripts/sample-data/ops/execute.sh <action> [flags]` nhận cấu hình operator đã cài. `docker compose run --rm` chỉ chạy tool theo yêu cầu.

- [ ] 1. Viết kiểm thử `deployExclusion` với `test "$started_while_deploying" -eq 0`, `test "$independent_runs_started" -eq 2`. Kiểm cả hai chiều, cùng run bị chặn, dry-run không tạo registry hay backup.
- [ ] 2. Chạy `bash scripts/sample-data/test/host.test.sh`. Mong đợi lỗi thiếu execute.sh.
- [ ] 3. Đóng gói CLI Node 24 bằng npm ci --omit=dev, chạy non-root. Ghim image tool theo SHA/digest tương thích release, cài script và cấu hình cho từng đích qua operator, không sửa danh sách service thường trực. Mount tệp cần thiết, không truyền Docker socket vào tool. Trình điều phối host thực hiện thao tác Docker cố định.
- [ ] 4. Tái dùng file khóa của EC2. Apply shared lấy exclusive. Run lấy shared rồi exclusive theo runId. Với yêu cầu tạo, khóa theo owner và requestId trước reserve, sau đó giữ khóa runId xuyên suốt cấp phát. Lấy thêm khóa ngắn cho đặt chỗ và đổi route. Kiểm tra deployment.json, current.json và digest trước khi ghi. Giữ khóa trên host đến khi tool dừng hẳn, kể cả mất SSH. Local dùng cùng quy tắc theo project.
- [ ] 5. Ghép snapshot host vào A6, xác minh file Campus có bản ghi trong bộ nhớ, mount riêng kho catalog ngoài thư mục bị thay thế khi deploy. Dùng đường dẫn từ cấu hình máy, chặn symlink và tên ngoài danh sách. Bật thực thi ngoài fixture khi host đã xác thực và preflight đạt. Cấp cờ, khóa riêng, volume và kết nối mock cho B1–B5 bằng overlay cấu hình thủ công, không chạy seed khi deploy.
- [ ] 6. Chạy lại lệnh bước 2. Chạy thêm `bash scripts/deploy/test-ec2-release.sh` và `bash scripts/deploy/test-release-manifest.sh`. Khóa không đè nhau và SSH deploy giữ nguyên hợp đồng.
- [ ] 7. Chỉ stage các tệp nêu trên. `git commit -m "feat(NT-09): coordinate sample jobs with EC2 deployment locks"`.

### Task C6 — Workflow thủ công và kiểm tra CI

**Files**

- Create: `.github/workflows/manage-sample-data.yml`, `.github/workflows/test-sample-data.yml`, `S/ops/sample-ssh.sh`, `S/src/dispatch.mjs`
- Modify: `S/package.json`, `S/package-lock.json`
- Test: `S/test/dispatch.test.mjs`, `S/test/workflow.test.sh`

**Interfaces**

- Consumes: `Request` A1, host C5 và GitHub Environment theo đích.
- Produces: `dispatch(input,identity): Request`, lệnh SSH cố định `samples` với JSON qua stdin và báo cáo đã lọc.

- [ ] 1. Viết kiểm thử `rejectSpoof` với `assert.equal(remoteCalls,0)` cho nhánh sai, actor do input chọn, môi trường lạ hoặc release chưa ghim. `assert.deepEqual(cli.plan,actions.plan)` khi cùng tham số.
- [ ] 2. Chạy `node --test scripts/sample-data/test/dispatch.test.mjs`. Mong đợi lỗi thiếu dispatch.
- [ ] 3. Chỉ dùng workflow_dispatch cho Manage Sample Data. Chọn env ec2/demo/staging, action, scope, group, size, scenario, runId, requestId, anchor và dry-run mặc định true. Hạn chế ref tin cậy và quyền theo Environment. Local dùng CLI. Chạy CI riêng trên thay đổi liên quan với mock và DB tạm, không có secret EC2.
- [ ] 4. Dùng khóa SSH hạn chế riêng, pin known_hosts, không mở rộng `scripts/deploy/ec2-release-ssh.sh` vốn chỉ nhận status/apply. Ràng buộc actor từ danh tính workflow đã xác minh ở host với repo, ref, environment và workflow đã cho phép. Không tin subject từ form. Dùng OIDC ngắn hạn với quyền `id-token: write` riêng cho job quản lý. Host kiểm token qua jose theo issuer cố định và audience gồm đích đã cấu hình kèm digest tham số chuẩn hóa do host tính lại. Không ghi token vào log, từ chối dùng lại cùng token. Khi chạy lại phải chứng minh được danh tính người thực sự yêu cầu, nếu thiếu thì chặn. Local dùng danh tính hệ điều hành.
- [ ] 5. Gọi C5 không nội suy input vào shell. Chỉ trả mã thoát và báo cáo A1, liên kết tài liệu nội bộ, không đưa dữ liệu cá nhân vào artifact. Thử payload sai định dạng, ghi lại proof cũ, thiếu runId và yêu cầu gửi lặp.
- [ ] 6. Chạy lại lệnh bước 2. `bash scripts/sample-data/test/workflow.test.sh` đạt với SSH giả. PR và push không thể kích hoạt nạp. CLI và workflow có cùng kết quả.
- [ ] 7. Chỉ stage các tệp nêu trên. `git commit -m "ci(NT-09): add manual sample management with scoped access"`.

### Task C7 — Nghiệm thu và hướng dẫn vận hành

**Files**

- Create: `S/test/acceptance.mjs`, `docs/sample-data/operations.md`
- Modify: `docs/deploy.md`, `docs/sample-data/scenarios.md`
- Test: `web/e2e/sample-runs.spec.ts`, `S/test/live/acceptance.test.mjs`

**Interfaces**

- Consumes: A–C6, hai tester với hai phiên trình duyệt và một phiên chung.
- Produces: `node scripts/sample-data/test/acceptance.mjs --size=compact` hoặc `--size=full` sinh báo cáo từng tiêu chí mục 8.

- [ ] 1. Viết kiểm thử `independentOffers` với `await expect(a.sendOffer).toBeVisible()` sau reset A, `await expect(b.pendingOffer).toBeVisible()` và `assert.deepEqual(sharedAfter,sharedBefore)` trên dữ liệu đối chiếu chung.
- [ ] 2. Chạy `node scripts/sample-data/test/acceptance.mjs --size=compact`. Mong đợi lỗi thiếu runner nghiệm thu.
- [ ] 3. Dùng `web/playwright.samples.config.ts` từ B4 với URL live của từng fixture và hai browser context riêng. Khởi động bộ chung và hai run cho UT-OFFER-01. Kiểm cả reset khi B đang thao tác, sự kiện muộn, truy cập chéo, xóa A và dữ liệu Campus B. Chạy cả sample-access và sample-shared.
- [ ] 4. Tổng hợp các kiểm tra theo bảng nghiệm thu ở kế hoạch tổng. Ghi số lượng, thời gian, bộ nhớ, dung lượng, lỗi, phạm vi chưa kiểm chứng. Fail nếu thiếu bằng chứng bắt buộc. Viết runbook lệnh xem trước, tạo, kiểm, khôi phục, xử lý lỗi và gỡ riêng.
- [ ] 5. Chạy lại full trong stack thử, diễn tập backup lỗi và rollback trên bản sao. Chỉ lập báo cáo sẵn sàng cho EC2 trong bước này. Chưa ghi server thật.
- [ ] 6. Chạy lại lệnh bước 2. `node scripts/sample-data/test/acceptance.mjs --size=full` đạt cả 7 tiêu chí, không bỏ qua test. Ghi rõ chi phí tài nguyên chạy đồng thời.
- [ ] 7. Chỉ stage các tệp nêu trên. `git commit -m "test(NT-09): prove shared and isolated sample workflows"`.
