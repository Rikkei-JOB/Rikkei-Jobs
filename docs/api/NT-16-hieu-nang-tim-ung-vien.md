# NT-16 · Hiệu năng tìm ứng viên: dưới 1 giây với 1.000 hồ sơ

| Mục | Giá trị |
| --- | --- |
| Mã task | T02319B |
| Nhánh | `feature/NT-16-hieu-nang-tim-ung-vien` |
| Phụ thuộc | DN-03 (màn tìm ứng viên), DN-06 (bộ đệm điểm khớp `match_scores`) |
| Backend | `company-service` (bản sao ứng viên công khai, bộ đệm điểm khớp, API tìm), `profile-service` (API "thay đổi từ thời điểm X", chỉ mục), `common-core` (header `X-Response-Time`) |
| Frontend | `web/src/app/(pages)/(app)/hr/jobs/[id]/candidates/page.tsx`, `web/src/hooks/use-debounced-value.ts` |
| Script | `scripts/nt16/` (seed, đo, EXPLAIN, kiểm tra đổi kỹ năng JD, chụp ảnh) |

Xem [phép đo 20 VU khi khởi động và sau khi chạy ổn định](NT-08/load-report.md) ngày 24/12/2026. Khi tính lại điểm, chỉ lấy điểm kỹ năng của JD hiện tại. Các kỹ năng khác vẫn nằm trong chỉ mục để phục vụ JD khác và bộ lọc.

## 1. Vấn đề trước NT-16

`GET /api/v1/jobs/{jobId}/candidates` (DN-03) mỗi lần tìm:

1. gọi profile-service lấy **toàn bộ** ứng viên công khai kèm điểm kỹ năng (trần 500 người);
2. tính điểm khớp cho từng người trong bộ nhớ, sắp xếp rồi mới cắt trang;
3. hỏi recruitment-service quyền mời của các thẻ trên trang.

Với 1.000 hồ sơ công khai: trung bình **2.679 ms**, p95 7.454 ms, và **kết quả sai** (`total = 500`, `truncated = true`, một nửa hồ sơ không được xếp hạng). Lời gọi sang profile-service hay quá thời gian chờ 5 giây, khi đó API trả 503.

## 2. Thiết kế

```
profile-service ──"ai thay đổi từ mốc X"──▶ company-service
                                              ├─ candidate_index (+ _skills): bản sao ứng viên công khai
                                              ├─ match_scores (DN-06): bộ đệm điểm khớp, cờ stale
                                              └─ 1 truy vấn SQL/trang: WHERE job_id ORDER BY score DESC LIMIT size
```

- **Bản sao ứng viên công khai** (`candidate_index`, `candidate_index_skills`) trong schema `company`, chỉ gồm các trường của thẻ (không có email, số điện thoại, ngày sinh, địa chỉ: UT-03).
  - Đồng bộ qua `GET /internal/profiles/public-candidates/changes?since=&afterUserId=&limit=` theo keyset (thời điểm thay đổi, user_id).
  - Mỗi lần tối đa một lượt trong `sync-interval` (2s). Khi đã có bản sao, lượt đồng bộ chạy nền nên lần tìm không chờ profile-service.
- **Thời điểm thay đổi của ứng viên** lấy giá trị muộn hơn trong hai mốc:
  - `candidate_profiles.updated_at`: sửa hồ sơ, công khai, rút, duyệt;
  - `skill_profile_states.skills_changed_at` (cột mới): đặt mỗi lần tính lại điểm kỹ năng, kể cả khi kỹ năng bị xoá hẳn.
- **Bộ đệm điểm khớp = `match_scores` của DN-06.** Dùng cùng định dạng `detail` với `MatchServiceImpl` (lớp `MatchDetail` giữ đúng tên trường JSON), nên màn chi tiết điểm khớp dùng lại được dòng do màn tìm ghi. Ghi qua `BatchMatchWriter` của DN-04: giữ dòng JD và so `version` (JD đổi kỹ năng giữa lúc tính thì bỏ lượt ghi, các dòng vẫn stale), chỉ ghi khi bản mới hơn bản đang có.
  - Mỗi lần tìm **chỉ tính lại dòng stale hoặc chưa có** của JD đó, rồi đọc đúng một trang.
  - JD đổi kỹ năng: DN-02 đã đánh dấu stale cả JD (`markStaleByJobId`).
  - Điểm kỹ năng của ứng viên đổi: lúc đồng bộ, mọi dòng của người đó bị đánh dấu stale.
  - Người gỡ hồ sơ: bị xoá khỏi bản sao nên biến khỏi kết quả.
- **Không N+1:** đọc và ghi theo lô (IN theo khối 500, `batchUpdate`).
  - Trang kết quả là một truy vấn JOIN `match_scores` với `candidate_index`, chỉ lấy cột của thẻ.
  - Quyền mời (recruitment) vẫn hỏi một lần cho cả trang như DN-03.
- **Đọc chồng an toàn:** đọc lại `sync-overlap` (5s) trước lần kiểm tra trước để không sót transaction commit muộn. Dòng đọc lại mà bản sao đã có cùng thời điểm thì bỏ qua, không ghi thừa và không làm stale điểm khớp.
- **Tính sẵn ở nền** (`CandidateScoreWarmer`): cứ 10 giây, tác vụ nền tìm JD đang tuyển (APPROVED, có kỹ năng) còn dòng điểm khớp chưa có hoặc stale rồi tính trước. Áp dụng cho JD mới duyệt, JD đổi kỹ năng, ứng viên mới công khai hay đổi điểm. HR không phải chờ lần tính đầu (khoảng 1.000 dòng). Nếu HR tìm trước khi tác vụ kịp chạy, lần tìm tự tính như trước, nên kết quả luôn đúng.
  - Ghi DB theo lô với `reWriteBatchedInserts=true`.
  - Khoá tính điểm theo từng JD: nền đang tính JD A thì lần tìm JD B không phải chờ.
- **Mời ứng viên** (`POST /jobs/{id}/invite/{candidateId}`) vẫn kiểm tra trực tiếp với profile-service, vì là thao tác ghi cần biết chắc ứng viên còn công khai ngay lúc đó.

## 3. Cơ sở dữ liệu

| Service | Migration | Nội dung |
| --- | --- | --- |
| company | `V10__nt16_candidate_index.sql` | Bảng `candidate_index`, `candidate_index_skills`, `candidate_sync_state`. Chỉ mục `match_scores(job_id, score DESC, user_id)`, `match_scores(user_id)`, `candidate_index_skills(skill_id, user_id)` |
| profile | `V19__nt16_candidate_search.sql` | Cột `skill_profile_states.skills_changed_at`. Chỉ mục `skill_scores(skill_id, verified_score)`, `candidate_profiles(updated_at)`, `skill_profile_states(skills_changed_at)` |

Đối chiếu với chỉ mục đặc tả yêu cầu:

| Chỉ mục yêu cầu | Cách đáp ứng |
| --- | --- |
| `skill_scores(skill_id, verified_score)` | Thêm mới `ix_skill_scores_skill_verified` |
| `candidate_profiles(visibility)` | Đã có `ix_candidate_profiles_visibility_updated_at` (visibility đứng đầu) từ V11, không tạo trùng |
| `job_skills(job_id)` | Khoá chính `pk_job_skills (job_id, skill_id)` đã có job_id đứng đầu; EXPLAIN (3b) cho thấy dùng được. Bảng nhỏ (292 dòng) nên Postgres chọn Seq Scan, không cần tạo trùng |
| `match_scores(job_id, score desc)` | Thêm mới `ix_match_scores_job_score (job_id, score DESC, user_id)` |

## 4. API

| Method | Đường dẫn | Thay đổi |
| --- | --- | --- |
| GET | `/api/v1/jobs/{jobId}/candidates` | Thêm `q`: tìm theo tên hoặc headline, không phân biệt hoa thường và dấu, tối đa 100 ký tự. `skillIds`: ứng viên phải **đạt mọi kỹ năng đã chọn**; kỹ năng JD yêu cầu thì điểm xác thực ≥ điểm tối thiểu của JD, kỹ năng khác chỉ cần có điểm xác thực (DN-03 trước đây là "có ít nhất một kỹ năng, bất kể điểm", nên người chưa đạt vẫn hiện và bị ghi "Thiếu"). Bắt buộc phân trang: `page` từ 1, `size` 1–50 (trước là 100). `truncated` luôn `false`. Thứ tự và thẻ giữ như DN-03; thẻ trên web ghi thêm điểm, ví dụ "ReactJS 28/50" |
| GET | `/api/v1/jobs/{jobId}/shortlist` | Cùng nguồn dữ liệu mới, `size` tối đa 50 |
| GET | `/internal/profiles/public-candidates/changes` | Mới, nội bộ (gateway không mở). Khoá `X-Internal-Key` và token; trả `{items:[{userId, changedAt, publicCandidate, fullName, avatarUrl, headline, program, className, skills}], hasMore}` |
| mọi API servlet | – | Header `X-Response-Time` (ví dụ `37ms`): thời gian xử lý ở service. Request chậm hơn 1 giây ghi log WARN |

Cấu hình company-service (`app.search.*`): `sync-interval` (mặc định 2s), `sync-overlap` (5s), `sync-async` (true), `warm-enabled` (true), `warm-interval-ms` (10000). URL DB mặc định có `reWriteBatchedInserts=true`; nếu đặt `COMPANY_DB_URL` riêng thì nên thêm tham số này.

OpenAPI: Swagger UI `http://localhost:8080/api/docs`, chọn **company-service**, API "Tìm ứng viên phù hợp với JD" có mô tả tham số mới.

## 5. Cách chạy

```sh
# 1. Stack dev (backend Docker) và frontend
powershell -ExecutionPolicy Bypass -File scripts/dev-up.ps1
cd web && npm run dev                                            # http://localhost:3000

# 2. Seed 1.000 ứng viên PUBLIC và 50 JD (chạy lại được, chỉ đụng dữ liệu NT-16)
docker exec -i rikkei-postgres psql -U postgres -d rikkei_jobs -v ON_ERROR_STOP=1 < scripts/nt16/seed.sql

# 3. Đo API tìm cho JD seed #1, 10 lần (in bảng Markdown kèm cấu hình máy)
node scripts/nt16/bench.mjs --job 1 --runs 10

# 4. EXPLAIN trước/sau chỉ mục (sau khi đã gọi API tìm cho JD #1 ít nhất một lần)
docker exec -i rikkei-postgres psql -U postgres -d rikkei_jobs -v ON_ERROR_STOP=1 < scripts/nt16/explain.sql

# 5. Đổi kỹ năng JD rồi tìm lại, đối chiếu điểm khớp với DB (dùng JD #50)
node scripts/nt16/verify-jd-change.mjs

# 6. Ảnh màn hình và nhật ký request khi gõ (cần frontend ở :3000)
cd web && node ../scripts/nt16/capture.mjs ../docs/api/screenshots/NT-16
```

Đăng nhập `hr1@rikkeijobs.test` / `Test@123` (tab Doanh nghiệp), vào **Tin tuyển dụng**, mở một JD "(NT-16 #…)", bấm **Tìm ứng viên**.

## 6. Dữ liệu mẫu

`scripts/nt16/seed.sql`, id sinh từ `md5` và `setseed(0.16)` nên lần nào cũng ra cùng bộ:

| Mục | Số lượng |
| --- | --- |
| Ứng viên PUBLIC (đã đồng ý công khai), email `nt16.ungvien.NNNN@nt16.seed.rikkeijobs.test` | 1.000 |
| Dòng điểm kỹ năng xác thực (5–15 kỹ năng/người, điểm 20–100) | 10.124 |
| JD đã duyệt của Công ty A (`hr1`), tiêu đề "… (NT-16 #i)" | 50 |
| Kỹ năng yêu cầu của JD (3–8/JD, ~60% bắt buộc, điểm tối thiểu 50–80) | 292 |

## 7. Kết quả đo

Máy đo: Windows 11 (10.0.26200), AMD Ryzen 5 5500U (12 luồng), RAM 7,3 GB, backend chạy trên Docker Desktop cùng 13 container khác.

`GET /jobs/{JD seed #1}/candidates?page=1&size=20` qua gateway, 10 lần liên tiếp, đo ở client:

| | Trung bình 10 lần | p95 | Nhỏ nhất | Lớn nhất | `total` | Kết quả |
| --- | --- | --- | --- | --- | --- | --- |
| Trước (DN-03 gốc) | 2.679 ms | 7.454 ms | 927 ms | 7.454 ms | 500 (`truncated`) | Sai thứ hạng |
| Sau (NT-16) | **400 ms** | 647 ms | 258 ms | 647 ms | 1.000 | Đúng |

Bảng đầy đủ từng lần, kèm `X-Response-Time`: [bench-truoc.md](NT-16/bench-truoc.md), [bench-sau.md](NT-16/bench-sau.md).

**Lần tìm đầu tiên của một JD.** Trước khi có tác vụ tính sẵn, lần tìm đầu phải tính 1.000 điểm khớp: đo được 0,8–3,9 giây trên máy này (JD #7–#12). Sau khi có tác vụ nền, điểm được tính sẵn trong vòng khoảng 20 giây kể từ khi service khởi động (57 JD đang tuyển). Lần tìm đầu tiên của HR trên các JD chưa ai tìm:

| JD seed | #20 | #21 | #22 | #23 | #24 | #25 | #26 | #27 | #30 | #40 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Lần tìm đầu (ms) | 434 | 483 | 356 | 266 | 255 | 596 | 374 | 252 | 379 | 353 |

EXPLAIN (ANALYZE, BUFFERS) cùng dữ liệu, trước khi tạo (bỏ tạm trong transaction) và sau khi có chỉ mục NT-16. Bản đầy đủ: [explain.txt](NT-16/explain.txt).

| Truy vấn | Trước | Sau |
| --- | --- | --- |
| (1) Trang 20 ứng viên điểm cao nhất của JD | Index Scan theo khoá chính đọc 1.000 dòng, rồi top-N heapsort: 3,81 ms | Index Scan `ix_match_scores_job_score` đọc 21 dòng, Incremental Sort: 0,43 ms |
| (2) Như (1), thêm điểm ≥ 70 và lọc "có kỹ năng X" | 2,06 ms | Điều kiện điểm nằm trong chỉ mục, Index Only Scan `ix_candidate_index_skills_skill`: 0,47 ms |
| (3) Kỹ năng yêu cầu của JD | Seq Scan 292 dòng: 0,06 ms | Không đổi (khoá chính dùng được, xem 3b) |
| (4) profile: ứng viên có điểm ở kỹ năng X | Seq Scan `skill_scores`: 4,09 ms | Bitmap Index Scan `ix_skill_scores_skill_verified`: 1,61 ms |

## 8. Kịch bản nghiệm thu

| Tiêu chí | Cách kiểm | Kết quả |
| --- | --- | --- |
| Seed đủ 1.000 hồ sơ PUBLIC và 50 JD | `seed.sql` in bảng đếm ở cuối | Đạt (1.000 / 50) |
| Gọi API tìm cho 1 JD 10 lần, trung bình < 1 giây | `bench.mjs`; lần tìm đầu của JD mới cũng dưới 1 giây nhờ tính sẵn | Đạt (400 ms) |
| EXPLAIN trước/sau chỉ mục | `explain.sql` | Có, mục 7 |
| Đổi kỹ năng JD thì lần tìm sau cập nhật điểm khớp đúng | `verify-jd-change.mjs`: thay kỹ năng JD #50 qua `PUT /jobs/{id}/skills`, so điểm API với điểm tính từ DB. Kết quả: [doi-ky-nang-jd.md](NT-16/doi-ky-nang-jd.md) | Đạt |
| Giao diện không gửi request theo từng phím | Gõ "nguyen van" (10 phím, mỗi phím 60ms) trên stack thật: 1 request `q=nguyen van` ([typing-requests.md](screenshots/NT-16/typing-requests.md)). E2E `dn03-hr-sourcing` ca NT-16 kiểm ô tìm và ô điểm | Đạt |

Test tự động:
- company-service `JobCandidateSearchApiTest`:
  - các ca DN-03 cũ chạy qua bản sao, bộ đệm và SQL thật;
  - ca NT-16: tìm không dấu, `q` quá dài, `size` > 50, lọc kỹ năng theo mức JD và đạt tất cả kỹ năng đã chọn, đổi kỹ năng JD, chỉ tính lại người thay đổi, người gỡ hồ sơ biến mất, profile-service lỗi sau lần đồng bộ đầu vẫn trả kết quả, tác vụ tính sẵn chỉ tính JD đang tuyển, header `X-Response-Time`.
- profile-service `PublicCandidateChangesApiTest`: lọc theo mốc, phân trang khi trùng thời điểm, nhận ra thay đổi điểm kỹ năng, mốc được ghi khi tính lại, không lộ trường liên hệ, sai khoá trả 401.
- Web `e2e/dn03-hr-sourcing.spec.ts`, ca "NT-16 ô tìm và điểm tối thiểu chỉ gửi request khi ngừng gõ".

## 9. Ảnh màn hình

| Màn | Ảnh |
| --- | --- |
| Kết quả tìm (1.000 ứng viên, phân trang) | ![](screenshots/NT-16/results.png) |
| Tìm theo tên không dấu "nguyen van"; thẻ ghi điểm kỹ năng đạt/thiếu | ![](screenshots/NT-16/search-by-name.png) |
| Skeleton khi đang tải | ![](screenshots/NT-16/loading-skeleton.png) |
| Màn hình hẹp (390px) | ![](screenshots/NT-16/mobile.png) |
