// NT-08: kiểm thử tải API tìm ứng viên (DN-03) với 20 người dùng đồng thời trên 1.000 hồ sơ seed của NT-16.
//
// Chạy riêng theo docs/api/NT-08/load-report.md với scripts/nt08/compose.load.yaml rồi seed NT-16:
//   docker exec -i rikkei-postgres psql -U postgres -d rikkei_jobs -v ON_ERROR_STOP=1 < scripts/nt16/seed.sql
// Chạy (không cần cài k6, dùng image Docker):
//   docker run --rm -i --add-host=host.docker.internal:host-gateway -v "$PWD/scripts/nt08:/nt08" \
//     -e API=http://host.docker.internal:8080/api/v1 grafana/k6 run /nt08/load-search.js
// Hoặc có k6 trên máy: k6 run scripts/nt08/load-search.js
//
// Biến môi trường: API (mặc định http://localhost:8080/api/v1), HR_EMAIL, HR_PASSWORD, VUS (20), DURATION (60s).
// Kết quả ghi ra /nt08/load-summary.json (khi chạy bằng Docker) để chép vào docs/api/NT-08/load-report.md.
import http from "k6/http";
import { check } from "k6";
import crypto from "k6/crypto";
import { Counter, Trend } from "k6/metrics";

const API = __ENV.API || "http://localhost:8080/api/v1";
const VUS = Number(__ENV.VUS || 20);
const DURATION = __ENV.DURATION || "60s";

export const options = {
  scenarios: {
    search: { executor: "constant-vus", vus: VUS, duration: DURATION },
  },
  thresholds: {
    // Mục tiêu NT-08: p95 dưới 1 giây và không có request lỗi khi 20 HR cùng tìm.
    "http_req_duration{api:search}": ["p(95)<1000"],
    "http_req_failed{api:search}": ["rate==0"],
    checks: ["rate==1"],
  },
  summaryTrendStats: ["avg", "min", "med", "p(90)", "p(95)", "p(99)", "max"],
};

const limited = new Counter("search_rate_limited");
const searchErrors = new Counter("search_errors");
const searchTime = new Trend("search_duration", true);

/** Cùng công thức với scripts/nt16/seed.sql: md5('nt16-job-' || i)::uuid. */
function seedUuid(text) {
  const hex = crypto.md5(text, "hex");
  return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
}

export function setup() {
  const response = http.post(`${API}/auth/login`, JSON.stringify({
    email: __ENV.HR_EMAIL || "hr1@rikkeijobs.test",
    password: __ENV.HR_PASSWORD || "Test@123",
  }), { headers: { "Content-Type": "application/json" } });
  if (response.status !== 200) {
    throw new Error(`Đăng nhập HR thất bại: ${response.status}`);
  }
  const jobs = Array.from({ length: 10 }, (_, i) => seedUuid(`nt16-job-${i + 1}`));
  return { token: response.json("accessToken"), jobs };
}

// Mỗi lượt chọn ngẫu nhiên JD, trang, ngưỡng điểm và từ khoá để không chỉ đo bộ đệm của một truy vấn.
const QUERIES = ["", "", "", "Nguyễn", "Java", "Linh", "an"];
const MIN_SCORES = [undefined, 0, 30, 50, 70];

const CONTACT_KEY = /"(email|phone|phoneNumber|mobile)"\s*:\s*"[^"]/i;
const EMAIL = /[A-Z0-9._%+-]+@[A-Z0-9.-]+\.[A-Z]{2,}/i;
const PHONE = /(?:^|[^\dA-Za-z-])(?:\+?84|0)(?:[\s.]?\d){9}(?![\dA-Za-z])/;

/** Quét khoá JSON và các trường chữ của thẻ (không quét UUID, vốn có thể chứa dãy số giống số điện thoại). */
function noContact(r) {
  if (r.status !== 200) return true;
  if (CONTACT_KEY.test(r.body)) return false;
  const items = r.json("items") || [];
  return items.every((c) => {
    const text = [c.fullName, c.headline, c.program, c.className].filter(Boolean).join(" | ");
    return !EMAIL.test(text) && !PHONE.test(text);
  });
}

export default function (data) {
  const job = data.jobs[Math.floor(Math.random() * data.jobs.length)];
  const params = [`page=${1 + Math.floor(Math.random() * 5)}`, "size=20"];
  const minScore = MIN_SCORES[Math.floor(Math.random() * MIN_SCORES.length)];
  if (minScore !== undefined) params.push(`minScore=${minScore}`);
  const q = QUERIES[Math.floor(Math.random() * QUERIES.length)];
  if (q) params.push(`q=${encodeURIComponent(q)}`);

  const response = http.get(`${API}/jobs/${job}/candidates?${params.join("&")}`, {
    headers: { Authorization: `Bearer ${data.token}` },
    tags: { api: "search" },
  });
  limited.add(response.status === 429 ? 1 : 0);
  searchTime.add(response.timings.duration);
  const ok = check(response, {
    "status 200": (r) => r.status === 200,
    "có items": (r) => r.status === 200 && Array.isArray(r.json("items")),
    "không lộ email/SĐT": (r) => noContact(r),
  });
  if (!ok) searchErrors.add(1);
}

export function handleSummary(data) {
  const d = data.metrics["http_req_duration{api:search}"] || data.metrics.http_req_duration;
  const failed = data.metrics["http_req_failed{api:search}"] || data.metrics.http_req_failed;
  const reqs = data.metrics.http_reqs;
  // For http_req_failed the rate sample is true (passes) on HTTP failure.
  const summary = {
    vus: VUS,
    duration: DURATION,
    requests: reqs.values.count,
    rps: Number(reqs.values.rate.toFixed(1)),
    avgMs: Number(d.values.avg.toFixed(1)),
    medMs: Number(d.values.med.toFixed(1)),
    p90Ms: Number(d.values["p(90)"].toFixed(1)),
    p95Ms: Number(d.values["p(95)"].toFixed(1)),
    p99Ms: Number(d.values["p(99)"].toFixed(1)),
    maxMs: Number(d.values.max.toFixed(1)),
    searchRequests: failed.values.passes + failed.values.fails,
    failedRequests: failed.values.passes,
    rateLimited: data.metrics.search_rate_limited?.values.count || 0,
    checkErrors: data.metrics.search_errors ? data.metrics.search_errors.values.count : 0,
    checks: Object.fromEntries((data.root_group.checks || []).map((c) => [c.name, { pass: c.passes, fail: c.fails }])),
  };
  const text = Object.entries(summary)
    .map(([k, v]) => `${k}: ${typeof v === "object" ? JSON.stringify(v) : v}`).join("\n");
  return {
    stdout: `\nNT-08 · tìm ứng viên\n${text}\n`,
    "/nt08/load-summary.json": JSON.stringify(summary, null, 2),
  };
}
