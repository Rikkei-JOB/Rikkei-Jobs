# A • Công cụ và quyền sở hữu dữ liệu — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Tạo công cụ quản lý có thể kiểm thử với dữ liệu giả trong PostgreSQL, không cần sửa dịch vụ nghiệp vụ.

**Architecture:** CLI thuần Node.js lập chênh lệch trước khi ghi. Registry và nhật ký theo dõi từng đối tượng, kể cả tác vụ ngoài DB, để dừng và tiếp tục có căn cứ.

**Tech Stack:** Node.js 24 ESM, node:test, pg, PostgreSQL 16, Docker Compose, Bash.

**Spec:** [Thiết kế đã duyệt](../specs/2026-12-29-sample-data-design.md) · [Thứ tự và quy ước](2026-12-29-sample-data.md)

## Global Constraints

- Node.js 24, Java 21, Asia/Ho_Chi_Minh, lịch sử 12 tháng. Hai cấu hình và số lượng chính xác theo bảng ở kế hoạch tổng.
- Sáu lệnh `status/verify/seed/update/reset/clean`, mặc định xem trước. Không tự chạy khi deploy, không thêm máy, không lấy dữ liệu cá nhân thật.
- 10A hiển thị chung theo quyền hiện có. 11B tách theo người tạo, runId và thế hệ. Bảo vệ dữ liệu team, sáu tài khoản cũ, quyền admin, tệp và Campus.
- SQL có tham số, không sửa migration cũ, không tắt khóa ngoại. Dùng MailHog, Meet và AI giả lập cho dữ liệu mẫu. Không ghi bí mật vào mã, log hoặc báo cáo.

## Review Focus

- A1 — Tham số thiếu runId hoặc actor do client khai phải bị từ chối trước khi mở kết nối.
- A2 — Đổi thứ tự nhóm và đi qua tháng 2 năm nhuận vẫn ra cùng danh mục.
- A3 — Máy chủ đúng tên nhưng khác phiên bản schema hoặc không đủ đĩa chỉ cho đọc.
- A4 — Bản ghi có cùng email khác hoa thường hay có mã ngoài registry phải được bảo toàn.
- A7 — Tham chiếu vừa được team tạo sau bước xem trước phải chặn thao tác trước lần ghi đầu.

---

## Bản đồ tệp

Đường dẫn trong phần A tính từ `scripts/sample-data/`. Chạy lệnh tại gốc repo. `src/cli.mjs` chỉ đọc tham số và trả mã thoát, `src/manifest.mjs` là hàm thuần, `src/store/` quản lý DB, `src/engine/` quyết định thao tác. Các kiểm thử tích hợp dùng PostgreSQL 16 tạm qua Testcontainers với sentinel ngoài bộ mẫu. Không đọc .env.production.

Mọi kiểm thử Node dùng `node:test` và `node:assert/strict`. Các biểu thức trong bước 1 là phần khẳng định của ca kiểm thử, dữ liệu đầu vào dựng trong tệp test tương ứng. Từ A3 dùng chung fixture `withDb(fn: (pool: Pool) => Promise<void>): Promise<void>` cho mỗi test. Chạy `npm ci --prefix scripts/sample-data` sau khi có lockfile.

**Kiểu dữ liệu dùng chung** (ghi JSDoc trong `src/types.mjs`)

- `Request` gồm env (local/ec2/demo/staging), action, scope (shared/run), group (demo/testing/bulk/all), size (compact/full), dryRun, scenario?, runId?, requestId?, anchor? (YYYY-MM-DD). `Actor` gồm subject, environments, permissions từ trình điều phối tin cậy.
- `Manifest` gồm version, seed, anchor, size, items. `Item` gồm key, kind, group, dependsOn (mảng key), data. `Entry` lưu thêm realId, fingerprint, version, scopeId và generation. `Plan` gồm orderedOps, conflicts, digest. `Report` gồm counts, conflicts, version, runId?, generation?, elapsedMs, bytes, phase, exitCode.
- Mỗi bộ chuyển đổi `Adapter` có `inspect(ctx,item): Promise<Observed>`, `apply(ctx,op): Promise<Receipt>`, `verify(ctx,entry): Promise<Finding[]>`. `Observed` giữ bản ghi tìm theo ID và khóa tự nhiên, dấu kiểm, liên kết ngoài. `Receipt` giữ ID, dấu kiểm và vị trí tệp nếu có. `ctx` cấp client giao dịch, kho tệp, client nội bộ, khóa logic sang ID và phạm vi. Không cho dữ liệu nhập tự chọn bảng hay đường dẫn.

### Task A1 — Giao diện lệnh an toàn

**Files**

- Create: `package.json`, `package-lock.json`, `src/types.mjs`, `src/cli.mjs`, `src/request.mjs`
- Test: `test/request.test.mjs`

**Interfaces**

- Consumes: `argv: string[]`, cấu hình đích có sẵn, `Actor`.
- Produces: `parseRequest(argv, actor): Request`, `main(argv, actor, execute): Promise<number>`.

- [ ] 1. Viết kiểm thử `missingRunNeverMeansShared` với `assert.throws(() => parseRequest(['reset','--env=ec2','--scope=run'], owner), /RUN_ID_REQUIRED/)`. Kiểm thêm `assert.equal(parseRequest(['seed','--env=local'], owner).dryRun, true)` và từ chối `--actor`, URL DB, ngày không hợp lệ.
- [ ] 2. Chạy `node --test scripts/sample-data/test/request.test.mjs`. Mong đợi lỗi chưa có parseRequest.
- [ ] 3. Tạo package ESM private Node 24, script test `node --test "test/*.test.mjs"` (không tự dò test/live), khóa dependency `pg`, `@testcontainers/postgresql` cho test và lockfile. Khai báo kiểu ở trên.
- [ ] 4. Đọc tham số bằng `node:util.parseArgs` strict. Chỉ `--apply` tắt xem trước. Mặc định shared/all, compact trên local, full trên đích khác. Seed run cần scenario và requestId, các lệnh run khác cần runId. Ngày mới chỉ cho lần tạo hoặc reset bộ chung. Tách quyền xem, ghi chung, quản lý run.
- [ ] 5. Xuất JSON đã lọc, mã 0 thành công, 2 sai yêu cầu, 3 xung đột, 4 không đủ điều kiện, 5 thao tác dở hoặc verify lỗi. Chuẩn hóa Report.counts gồm created, updated, deleted, preserved, expected, actual theo loại. Không bắt đầu kết nối khi kiểm tra thất bại.
- [ ] 6. Chạy lại lệnh bước 2. Các ca trên đạt và spy execute nhận 0 lần gọi với input lỗi.
- [ ] 7. Chỉ stage các tệp nêu trên. `git commit -m "feat(NT-09): validate sample data commands"`.

### Task A2 — Danh mục lặp lại được

**Files**

- Create: `src/manifest.mjs`, `src/quotas.mjs`
- Test: `test/manifest.test.mjs`

**Interfaces**

- Consumes: `Request`, `version: string`, `seed: string`, `anchor: string`.
- Produces: `buildManifest(req, {version,seed,anchor}): Manifest`, `toposort(items: Item[]): Item[]`.

- [ ] 1. Viết kiểm thử `stableAcrossGroups` với `assert.deepEqual(union(bulk, demo, testing), all.items)` sau sắp khóa. `assert.deepEqual(full.levels,[300,200,250,150,80,20])`. Kiểm tra tổng cả hai cấu hình và 12 tháng khác nhau khi mốc 2028-02-29.
- [ ] 2. Chạy `node --test scripts/sample-data/test/manifest.test.mjs`. Mong đợi lỗi thiếu manifest.
- [ ] 3. Tạo khóa `vùng/loại/thứ-tự` cố định, không gắn phiên bản vào danh tính. Sinh lựa chọn theo seed và từng khóa, luôn phân bổ toàn bộ trước khi lọc. Dùng bảng chỉ tiêu ở kế hoạch tổng. Cán bộ dùng chung chỉ tạo một lần.
- [ ] 4. Tạo phụ thuộc theo nhóm, giữ tham chiếu nền chỉ đọc, từ chối chu trình/khóa lặp/thiếu. Lấy 12 tháng lịch kết thúc ở tháng mốc, chặn ngày vượt cuối tháng. Lưu mốc khi tạo mới và đọc lại khi chạy lại. Bổ sung nội dung nghiệp vụ qua phần B.
- [ ] 5. Chạy lại lệnh bước 2. Mọi hoán vị cho cùng tập khóa, tổng và ngày. Không phát sinh thêm khi thay version.
- [ ] 6. Chỉ stage các tệp nêu trên. `git commit -m "feat(NT-09): generate stable sample manifests"`.

### Task A3 — Điều kiện chạy và registry

**Files**

- Create: `sql/001-registry.sql`, `src/store/registry.mjs`, `src/preflight.mjs`, `test/support/db.mjs`
- Test: `test/registry.test.mjs`

**Interfaces**

- Consumes: `Pool`, `Request`, `Target` cố định chứa release, schema, cờ và nơi lưu.
- Produces: `preflight(target,req): Promise<Check[]>`, `installRegistry(client): Promise<void>`, `record(client,entry): Promise<void>`.

- [ ] 1. Viết kiểm thử `noSideEffects` với `assert.equal(await schemaExists("sample_data"), false)` sau dry-run đầu tiên. Kiểm thêm `assert.equal(result.exitCode,4)` khi sai Flyway, thiếu dung lượng hoặc demo mail không an toàn. Ép lỗi sau ghi sentinel và yêu cầu cả hai bản ghi rollback.
- [ ] 2. Chạy `node --test scripts/sample-data/test/registry.test.mjs`. Mong đợi lỗi thiếu schema và hàm preflight.
- [ ] 3. Dùng fixture withDb và file SQL riêng tạo schema `sample_data` với bảng datasets, entries, edges, operations, runs. Ràng buộc duy nhất (env,scope_id,generation,key) và (env,scope_id,generation,kind,real_id). Thêm khóa duy nhất trên (env,scope_id,generation,operation_key) cho operations. Lưu version, seed, mốc, phụ thuộc, dấu kiểm, trạng thái và lỗi đã lọc. Chỉ cài khi apply đầu tiên sau kiểm tra và khóa.
- [ ] 4. So release và fingerprint Flyway theo từng schema với danh sách tương thích đã đóng gói. Kiểm tra cờ cho phép ghi, health, cổng nội bộ, Campus, MailHog, mock, volume, dung lượng dự trù và công cụ backup. Lỗi vẫn cho status đọc chẩn đoán. Dùng giao dịch READ ONLY cho kiểm tra, không chạy DDL ngầm.
- [ ] 5. Ghi bản ghi SQL và registry bằng cùng client và giao dịch. Không dùng giao dịch riêng bên trong record.
- [ ] 6. Chạy lại lệnh bước 2. Không còn dữ liệu thử sau rollback, status không tạo bảng, cài lặp giữ nguyên schema.
- [ ] 7. Chỉ stage các tệp nêu trên. `git commit -m "feat(NT-09): track sample ownership and preflight checks"`.

### Task A4 — Chênh lệch và bảo vệ liên kết

**Files**

- Create: `src/engine/plan.mjs`, `src/store/references.mjs`
- Test: `test/plan.test.mjs`

**Interfaces**

- Consumes: `Manifest`, `Request`, `Entry[]`, `Adapter.inspect`.
- Produces: `plan(req,manifest,entries,observed): Plan`, `references(client,entry,rules): Promise<Edge[]>`.

- [ ] 1. Viết kiểm thử `preserveTeam` với `assert.equal(p.orderedOps.length,0)` và `assert.deepEqual(conflictCodes(p),["UNOWNED"])` khi khác nhau duy nhất hoa/thường ở email. Lặp với ID trùng, sửa nội dung, khóa ngoại cascade, tệp lệch và liên kết không FK.
- [ ] 2. Chạy `node --test scripts/sample-data/test/plan.test.mjs`. Mong đợi lỗi chưa phân biệt nguồn gốc.
- [ ] 3. Đối chiếu khóa tự nhiên và ID kể cả email chuẩn hóa, mã LMS. Tính dấu kiểm từ trường nghiệp vụ lưu thật theo thứ tự chuẩn, loại trường vận hành do service tự cập nhật bằng danh sách tường minh. Ghép FK từ pg_catalog với danh sách tham chiếu liên miền, Campus, tệp và phụ thuộc bản sao. Thiếu quy tắc thì chặn.
- [ ] 4. Seed chỉ bù thiếu. Update đổi trường còn nguyên khi khác phiên bản, giữ dư. Reset dựng lại phần sở hữu còn nguyên. Clean duyệt ngược đồ thị. Giữ nền đang dùng. Xung đột ảnh hưởng nhóm thì dừng toàn yêu cầu ghi, không force. Digest gồm đầu vào, phiên bản đích, dấu kiểm và các liên kết.
- [ ] 5. Chạy lại lệnh bước 2. Kiểm đủ sáu lệnh, cả trường hợp clean all giữ mọi run và login cũ.
- [ ] 6. Chỉ stage các tệp nêu trên. `git commit -m "feat(NT-09): block unsafe changes to linked sample data"`.

### Task A5 — Tiếp tục khi gián đoạn

**Files**

- Create: `src/engine/journal.mjs`, `src/engine/apply.mjs`
- Test: `test/recovery.test.mjs`

**Interfaces**

- Consumes: `Plan`, `Adapter`, `record`, `ctx` và operation key.
- Produces: `applyPlan(ctx,plan,adapters): Promise<Report>`, `reconcile(ctx,op): Promise<"done"|"absent"|"ambiguous">`.

- [ ] 1. Viết kiểm thử `lostReply` với `assert.equal(fakeApi.creates,1)` sau timeout ngay khi API đã ghi rồi chạy lại. `assert.equal(ambiguous.exitCode,5)`. Lặp khi ngắt trước/sau commit SQL và đổi tên tệp.
- [ ] 2. Chạy `node --test scripts/sample-data/test/recovery.test.mjs`. Mong đợi lỗi thiếu nhật ký.
- [ ] 3. Chia lô theo phụ thuộc, ban đầu 50 hàng và tối đa hai yêu cầu ngoài DB cùng lúc. SQL dùng transaction kèm registry. Với API và tệp ghi ý định bền vững trước thao tác, rồi biên nhận. Đặt khóa theo thao tác, phạm vi, thế hệ, phiên bản và item.
- [ ] 4. Khi tiếp tục, kiểm tra cùng phiên bản, đối chiếu theo mã nghiệp vụ và bằng chứng thao tác. Nhận kết quả đã xác minh, thử lại chỉ khi biết chắc chưa ghi. Nếu mơ hồ, lưu trạng thái cần xử lý. Dùng tệp tạm cùng volume, kiểm tra checksum trước công bố.
- [ ] 5. Chạy lại lệnh bước 2. Chạy lại cùng yêu cầu không nhân đôi, không nhận bản ghi của team làm của mình.
- [ ] 6. Chỉ stage các tệp nêu trên. `git commit -m "feat(NT-09): recover interrupted sample operations"`.

### Task A6 — Bản sao dự phòng nhất quán

**Files**

- Create: `src/engine/backup.mjs`, `scripts/snapshot.sh`
- Test: `test/backup.test.mjs`

**Interfaces**

- Consumes: `ctx`, danh mục volume và API snapshot Campus do B1 cung cấp, fake ở A6.
- Produces: `snapshot(ctx,scope): Promise<Backup>`, `validateBackup(backup): Promise<void>`, `compensate(ctx,backup,receipts): Promise<void>`.

- [ ] 1. Viết kiểm thử `brokenSnapshot` với `await assert.rejects(validateBackup(missingCampus),/INCOMPLETE/)` và `assert.equal(writes,0)`. Tạo tệp CV sai checksum, dump lỗi và thiếu volume.
- [ ] 2. Chạy `node --test scripts/sample-data/test/backup.test.mjs`. Mong đợi lỗi thiếu snapshot.
- [ ] 3. Dùng pg_dump custom từ container postgres theo cách của `scripts/deploy/backup-db.sh` tại gốc repo, gồm registry. Kiểm tra bằng pg_restore -l. Chụp tệp profile_files, company_uploads, recruitment_cvs, mock và cả trạng thái Campus đang được phục vụ. Lưu bên ngoài các volume nguồn, quyền hạn chế, manifest SHA-256 và mã phiên bản.
- [ ] 4. Chỉ hoàn thành khi mọi nguồn khớp và đã kiểm tra. Khôi phục thử vào DB và volume tạm, kiểm đủ sentinel SQL, ảnh, CV, ghi danh. Bù trừ theo chiều ngược nhật ký với kiểm tra lại ownership và dấu kiểm. Không tự restore cả DB chung. `scripts/snapshot.sh` chỉ thao tác trên nguồn đã được host cấp, không gọi docker từ trong container.
- [ ] 5. Chạy lại lệnh bước 2. Bản thiếu bị chặn, bản tốt có thể khôi phục cô lập và đối tượng ngoài phạm vi không đổi.
- [ ] 6. Chỉ stage các tệp nêu trên. `git commit -m "feat(NT-09): validate sample backups and scoped recovery"`.

### Task A7 — Ghép sáu lệnh và khóa ghi

**Files**

- Create: `src/engine/execute.mjs`, `src/engine/verify.mjs`, `src/store/guard.mjs`, `test/support/fixture-adapter.mjs`
- Modify: `src/cli.mjs`
- Test: `test/lifecycle.test.mjs`

**Interfaces**

- Consumes: A1–A6, `adapters: Map<string,Adapter>`, `withLock(scope, fn): Promise<Report>` do fixture cấp trong A/B, C5 nối khóa máy.
- Produces: `execute(ctx,req,adapters): Promise<Report>`, `verify(ctx,entries,adapters): Promise<Finding[]>`.

- [ ] 1. Viết kiểm thử `lateReference` với `assert.equal(report.exitCode,3)` và `assert.equal(removed,0)` khi chèn liên kết ngay sau preview. `assert.equal(second.counts.created,0)` sau seed hai lần.
- [ ] 2. Chạy `node --test scripts/sample-data/test/lifecycle.test.mjs`. Mong đợi lỗi chưa nối execute.
- [ ] 3. Tách status/verify và dry-run sang đường chỉ đọc, không đăng nhập. Gắn kết quả dự kiến, thực tế, cảnh báo lịch qua hạn, kích thước, giai đoạn và lỗi. Kiểm tra digest đã duyệt nếu có. Không gọi adapter ghi chưa đăng ký.
- [ ] 4. Trước update/reset/clean, lấy khóa, chặn ghi Campus và tệp liên quan, lấy khóa bảng theo thứ tự cố định cho cả nguồn tham chiếu SQL trong giao dịch bảo vệ, cho phép đọc dump. Đọc lại kế hoạch, kiểm tra lại sau khi chặn rồi mới sao lưu. Giới hạn thời gian khóa, dừng an toàn khi bận. Tách tác vụ cần kết nối ghi khác khỏi giao dịch giữ khóa.
- [ ] 5. Chỉ xóa/sửa có kiểm điều kiện phiên bản trong giao dịch. Ghi ý định bền trước khi chuyển bước ngoài DB. Xác minh sau từng bước, bù trừ hoặc đánh dấu dở khi lỗi, luôn nhả chặn trong finally. Chạy vòng đời đầy đủ với adapter fixture trên DB tạm.
- [ ] 6. Chạy lại lệnh bước 2. `npm test --prefix scripts/sample-data` đạt. Kiểm tra dry-run và apply cùng đầu vào cho số lượng giống nhau, không khôi phục tự động bản ghi đã bị người khác sửa.
- [ ] 7. Chỉ stage các tệp nêu trên. `git commit -m "feat(NT-09): orchestrate safe sample data lifecycle"`.
