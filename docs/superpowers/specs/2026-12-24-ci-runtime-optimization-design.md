# Tối ưu thời gian chạy CI của Rikkei Jobs

## Mục tiêu

Giảm thời gian từ lúc PR kích hoạt CI đến khi toàn bộ required checks có kết quả. Giữ phạm vi kiểm thử hiện tại trên PR và trên các lượt push vào `test` và `main`. Chỉ phát hành image từ commit trên `main` đã vượt qua toàn bộ kiểm tra trong cùng workflow.

## Số liệu hiện tại

Mẫu gồm bốn lượt mà cả job frontend và backend đều thành công, lấy từ log ngày 23–24/12/2026. Thời gian trong bảng tính từ đầu đến cuối log của job hoặc bước tương ứng, chưa gồm thời gian xếp hàng. Số liệu Git conventions, mock và release scripts lấy từ các job được liên kết ở cuối bảng.

| Job hoặc bước | Thời gian quan sát |
| --- | --- |
| Frontend, gồm type-check, lint, build và E2E | 12m41s–20m39s |
| Playwright, 2 workers | 9m12s–13m36s |
| `npm ci` cho web, với npm cache hit | Khoảng 2–4 phút |
| Backend, gồm khởi động PostgreSQL và Maven | 6m49s–8m36s |
| Git conventions | 3m29s, phần lớn dành cho `npm ci` |
| Mock contracts và release script tests | Khoảng 10 giây mỗi job |

[Lượt PR #99](https://github.com/Rikkei-JOB/Rikkei-Jobs/actions/runs/51413657524) · [Push lên `test` sau PR #98](https://github.com/Rikkei-JOB/Rikkei-Jobs/actions/runs/51479729233) · [Push lên `test` sau PR #99](https://github.com/Rikkei-JOB/Rikkei-Jobs/actions/runs/51479819331) · [Push lên `main`](https://github.com/Rikkei-JOB/Rikkei-Jobs/actions/runs/51486689923) · [Log Git conventions](https://github.com/Rikkei-JOB/Rikkei-Jobs/actions/runs/51489330043/job/159120967708)

## Giai đoạn 1 · Tách frontend và hủy lượt PR cũ

Trong [CI Pipeline](../../../.github/workflows/ci.yml), chạy các job sau song song với backend, mock contracts và release script tests. Các job mới dùng runner `ubuntu-latest` và Node.js 24.

| Job | Trách nhiệm |
| --- | --- |
| `frontend-static` | Chạy `npm ci`, `npm run type-check`, `npm run lint` và `npm run build` trong `web/`. |
| `frontend-e2e` | Ma trận 2 shard với `fail-fast: false`. Mỗi shard chạy `npm ci`, `npx playwright install --with-deps chromium`, rồi `npm run test:e2e -- --shard=<index>/2 --workers=2`. |
| `frontend-build` | Giữ tên check `Build & Lint Frontend`. Dùng `needs` cho cả hai job trên và `if: ${{ always() }}`. Chỉ thành công khi cả hai kết quả `needs.*.result` đều là `success`. |

- Dùng [cấu hình Playwright](../../../web/playwright.config.ts) hiện tại cho `fullyParallel`, retry, Chromium và `next dev`. Mỗi shard có web server riêng trên runner của nó. Giữ fixture development hiện tại vì một số bài test dùng [fixture xác thực](../../../web/src/hooks/use-auth-store.ts) phụ thuộc vào `NODE_ENV=development`. Giữ production build trong `frontend-static` để kiểm tra riêng đầu ra phát hành. [Playwright sharding](https://playwright.dev/docs/test-sharding)
- Giữ npm cache theo `web/package-lock.json` trên từng job frontend. Dùng log bước để đo riêng `npm ci`, cài Chromium và chạy test trên mỗi shard. Khi có test lỗi, lưu trace hiện có bằng artifact có tên chứa số shard và run attempt để tra cứu.
- Đối chiếu tên check đang được yêu cầu trong ruleset của `test` và `main` trước khi merge. Giữ `publish-images` phụ thuộc `frontend-build`, `backend-build`, `mock-contracts` và `cd-contracts`. Luồng publish tiếp tục nhận SHA của lượt push lên `main` đã qua kiểm tra.
- Đặt `concurrency` ở cấp workflow. Dùng nhóm theo tên workflow và số PR cho `pull_request`, bật `cancel-in-progress` cho sự kiện này. Với push, dùng nhóm riêng theo `run_id` để các lần push được xử lý độc lập theo luồng hiện tại. Áp dụng quy tắc tương tự cho [Git conventions](../../../.github/workflows/git-conventions.yml) với nhóm riêng của workflow đó. [GitHub Actions concurrency](https://docs.github.com/en/actions/how-tos/write-workflows/choose-when-workflows-run/control-workflow-concurrency)

## Giai đoạn 2 · Thu gọn cài đặt cho Git conventions

- Thêm package private tại `scripts/commitlint/` với `package.json` và `package-lock.json` chứa `@commitlint/cli` và `@commitlint/config-conventional`. Bắt đầu với cùng phiên bản đã khóa ở web. Đặt npm cache của job theo lockfile mới và chạy `npm ci --ignore-scripts` trong package này.
- Trong CI, sao chép [cấu hình commitlint dùng chung](../../../web/commitlint.config.mjs) vào thư mục package trước khi chạy CLI. Cấu hình được nạp từ đó để `extends` phân giải qua dependencies của package CI. Hook [commit-msg](../../../web/.husky/commit-msg) tiếp tục dùng cấu hình gốc và CLI đã cài ở `web/`.
- Giữ lịch sử checkout đầy đủ và truyền đúng `PR_BASE_SHA`, `PR_HEAD_SHA` như hiện tại. Xác nhận hai cách chạy cho cùng kết quả trên commit hợp lệ, commit sai format và commit vi phạm giới hạn độ dài body hoặc footer.

## Giai đoạn 3 · Thử song song Maven nếu backend trở thành job chậm nhất

Thử `mvn -B -ntp -T 2 clean test` trên cùng SHA với lệnh tuần tự của [job backend](../../../.github/workflows/ci.yml). Giữ JDK 21, PostgreSQL, các biến `UT01_TEST_DB_*` và cài dependencies cho Meet mock. Đối chiếu báo cáo Surefire theo module, số test chạy, số test skip và lỗi qua nhiều lượt. Chỉ áp dụng khi thời gian backend giảm và các test dùng PostgreSQL, Testcontainers hoặc Meet mock cho kết quả ổn định. Chạy đủ Maven reactor trong đợt tối ưu này.

## Nghiệm thu và triển khai

1. **Kiểm tra độ phủ.** Trên cùng SHA, đối chiếu danh sách test và số lượng pass, skip, fail của lượt chạy một job với tổng hai shard. Một lỗi ở shard hoặc production build phải làm check `Build & Lint Frontend` thất bại. Kiểm tra thêm trường hợp shard bị hủy hoặc bỏ qua để check tổng hợp chỉ xanh khi tất cả đầu vào thành công.
2. **Kiểm tra trigger.** Push hai commit liên tiếp lên một PR trong lúc lượt đầu đang chạy và xác nhận CI cũ bị hủy. Kiểm tra PR khác và lượt push `test` tiếp tục chạy độc lập. Xác nhận `publish-images` chỉ được phép bắt đầu sau khi toàn bộ job phụ thuộc thành công trên push `main`. Kiểm tra điều kiện này qua workflow và lượt phát hành thông thường.
3. **Đo hiệu quả.** Lấy 10–20 lượt PR hoàn tất trước và sau khi bật 2 shard, ghép theo loại thay đổi và trạng thái cache khi có thể. Ghi riêng thời gian xếp hàng, thời gian từ trigger đến khi required check cuối cùng hoàn tất, tổng phút thực thi các job và số test cần retry. Với lượt bị hủy, ghi riêng phút đã chạy để đo hiệu quả của concurrency. Báo cáo p50 và p90 cho thời gian chờ.
4. **Ngưỡng đề xuất.** Giữ cấu hình 2 shard nếu p50 thời gian chờ giảm ít nhất 25%, p90 và tỷ lệ retry không tăng, tổng phút runner trung vị trên PR hoàn tất tăng tối đa 35%, và bộ test đáp ứng kiểm tra độ phủ. Dùng các ngưỡng này như tiêu chí thử nghiệm, rồi xem lại cùng số phút runner thực tế trước khi mở rộng.
5. **Hoàn tác.** Triển khai phần frontend, concurrency và commitlint bằng các thay đổi riêng để có thể hoàn tác từng phần. Nếu thử nghiệm shard không đạt, đưa các bước frontend về cùng job `frontend-build` dưới tên check hiện tại. Nếu thử nghiệm Maven không đạt, khôi phục lệnh tuần tự.
