// NT-16: đo API tìm ứng viên cho một JD (DN-03), mặc định 10 lần, in bảng Markdown để dán vào PR.
//
//   node scripts/nt16/bench.mjs                 # JD seed số 1, 10 lần, trang 1, size 20
//   node scripts/nt16/bench.mjs --job 7 --runs 10 --size 50 --label "sau chỉ mục"
//
// Biến môi trường: NT16_API (mặc định http://localhost:8080/api/v1), NT16_HR_EMAIL, NT16_HR_PASSWORD.
// Lần gọi đầu tiên được ghi riêng (bộ đệm điểm khớp có thể phải tính lần đầu); trung bình tính trên cả 10 lần
// đúng như tiêu chí nghiệm thu, kèm trung bình của các lần sau để so.
import { createHash } from "node:crypto";
import os from "node:os";

const args = Object.fromEntries(process.argv.slice(2).reduce((pairs, value, index, all) => {
  if (value.startsWith("--")) pairs.push([value.slice(2), all[index + 1]]);
  return pairs;
}, []));
const api = process.env.NT16_API ?? "http://localhost:8080/api/v1";
const jobNumber = Number(args.job ?? 1);
const runs = Number(args.runs ?? 10);
const size = Number(args.size ?? 20);
const label = args.label ?? "";

/** Cùng công thức với seed.sql: md5('nt16-job-' || i)::uuid. */
function seedUuid(text) {
  const hex = createHash("md5").update(text).digest("hex");
  return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
}

async function login() {
  const response = await fetch(`${api}/auth/login`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({
      email: process.env.NT16_HR_EMAIL ?? "hr1@rikkeijobs.test",
      password: process.env.NT16_HR_PASSWORD ?? "Test@123",
    }),
  });
  if (!response.ok) throw new Error(`Đăng nhập HR thất bại: ${response.status} ${await response.text()}`);
  return (await response.json()).accessToken;
}

const percentile = (values, p) => {
  const sorted = [...values].sort((a, b) => a - b);
  return sorted[Math.min(sorted.length - 1, Math.ceil((p / 100) * sorted.length) - 1)];
};
const ms = (value) => `${value.toFixed(0)} ms`;

const token = await login();
const jobId = seedUuid(`nt16-job-${jobNumber}`);
const url = `${api}/jobs/${jobId}/candidates?page=1&size=${size}`;
const rows = [];
for (let run = 1; run <= runs; run++) {
  const started = performance.now();
  const response = await fetch(url, { headers: { Authorization: `Bearer ${token}` } });
  const body = await response.json().catch(() => ({}));
  const elapsed = performance.now() - started;
  // Lỗi (ví dụ 503 do quá thời gian chờ) vẫn được ghi lại: đó cũng là số đo.
  rows.push({
    run, elapsed, status: response.status, total: body.total ?? body.code ?? "–", items: body.items?.length ?? 0,
    truncated: body.truncated ?? "–", server: response.headers.get("x-response-time"),
  });
}

const times = rows.map((row) => row.elapsed);
const average = times.reduce((sum, value) => sum + value, 0) / times.length;
const warm = times.slice(1);
const warmAverage = warm.length ? warm.reduce((sum, value) => sum + value, 0) / warm.length : average;

console.log(`### Tìm ứng viên cho JD seed #${jobNumber}${label ? ` (${label})` : ""}\n`);
console.log(`\`GET /jobs/${jobId}/candidates?page=1&size=${size}\` qua gateway, ${runs} lần liên tiếp.\n`);
console.log("| Lần | Thời gian (client) | X-Response-Time | HTTP | Tổng ứng viên | Trên trang | truncated |");
console.log("|---|---|---|---|---|---|---|");
for (const row of rows) {
  console.log(`| ${row.run} | ${ms(row.elapsed)} | ${row.server ?? "–"} | ${row.status} | ${row.total} | ${row.items} | ${row.truncated} |`);
}
console.log(`\n**Trung bình ${runs} lần: ${ms(average)}** · lần đầu ${ms(times[0])} · trung bình các lần sau ${ms(warmAverage)}`
  + ` · p95 ${ms(percentile(times, 95))} · nhỏ nhất ${ms(Math.min(...times))} · lớn nhất ${ms(Math.max(...times))}`);
const failed = rows.filter((row) => row.status !== 200).length;
if (failed) console.log(`\n${failed}/${runs} lần lỗi (HTTP khác 200).`);
console.log(`\nĐạt tiêu chí (< 1 giây trung bình, mọi lần 200): **${average < 1000 && !failed ? "ĐẠT" : "CHƯA ĐẠT"}**`);
const cpu = os.cpus()[0];
console.log(`\nMáy đo: ${os.type()} ${os.release()} · CPU ${cpu?.model?.trim()} × ${os.cpus().length} luồng`
  + ` · RAM ${(os.totalmem() / 1024 ** 3).toFixed(1)} GB · Node ${process.version}`
  + ` · backend chạy bằng Docker Desktop (scripts/dev-up.ps1).`);
