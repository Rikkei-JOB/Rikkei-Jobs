// NT-16, tiêu chí "đổi kỹ năng JD → lần tìm sau điểm khớp cập nhật đúng", kiểm trên stack dev thật.
//
//   node scripts/nt16/verify-jd-change.mjs            # dùng JD seed #50, không đụng JD #1 dùng để đo
//
// 1. Tìm lần đầu (bộ đệm match_scores được tính theo kỹ năng cũ).
// 2. Thay kỹ năng JD qua PUT /jobs/{id}/skills (DN-02): chỉ còn một kỹ năng bắt buộc, điểm tối thiểu 90.
// 3. Tìm lại: điểm khớp của 5 người đầu phải đúng bằng min(1, điểm kỹ năng / 90) × 100, đối chiếu với DB.
// 4. Trả lại kỹ năng cũ bằng SQL (JD đã duyệt đổi kỹ năng thì DN-02 chuyển sang chờ duyệt, không sửa qua API được nữa).
import { createHash } from "node:crypto";
import { execFileSync } from "node:child_process";

const api = process.env.NT16_API ?? "http://localhost:8080/api/v1";
const jobNumber = Number(process.argv[2] ?? 50);
const uuid = (text) => {
  const hex = createHash("md5").update(text).digest("hex");
  return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
};
const sql = (query) => execFileSync("docker", ["exec", "rikkei-postgres", "psql", "-U", "postgres", "-d", "rikkei_jobs",
  "-At", "-F", "|", "-c", query], { encoding: "utf8" }).trim();

const login = await fetch(`${api}/auth/login`, {
  method: "POST", headers: { "Content-Type": "application/json" },
  body: JSON.stringify({ email: "hr1@rikkeijobs.test", password: "Test@123" }),
});
const headers = { Authorization: `Bearer ${(await login.json()).accessToken}`, "Content-Type": "application/json" };
const jobId = uuid(`nt16-job-${jobNumber}`);
const search = async () => {
  const response = await fetch(`${api}/jobs/${jobId}/candidates?page=1&size=5`, { headers });
  if (!response.ok) throw new Error(`Tìm lỗi ${response.status}: ${await response.text()}`);
  return response.json();
};

const original = sql(`select skill_id, required, min_score from company.job_skills where job_id = '${jobId}'`)
  .split("\n").filter(Boolean).map((line) => {
    const [skillId, required, minScore] = line.split("|");
    return { skillId, required: required === "t", minScore: Number(minScore) };
  });
// Kỹ năng mới: một kỹ năng đang bật mà JD chưa yêu cầu.
const used = new Set(original.map((s) => s.skillId));
const candidates = sql("select id from profile.skills where coalesce((to_jsonb(skills) ->> 'active')::boolean, true) order by code")
  .split("\n").filter((id) => id && !used.has(id));
const target = candidates[0];

const before = await search();
console.log(`JD seed #${jobNumber}: trước khi đổi, 5 người đầu có điểm ${before.items.map((c) => c.matchScore).join(", ")}`);

const put = async (skills) => {
  const response = await fetch(`${api}/jobs/${jobId}/skills`, { method: "PUT", headers, body: JSON.stringify(skills) });
  if (!response.ok) throw new Error(`Đổi kỹ năng lỗi ${response.status}: ${await response.text()}`);
};
await put([{ skillId: target, required: true, minScore: 90 }]);
try {
  const after = await search();
  let ok = after.total > 0;
  console.log("| Ứng viên | Điểm kỹ năng mới (DB) | Điểm khớp mong đợi | Điểm khớp API |\n|---|---|---|---|");
  for (const card of after.items) {
    const raw = sql(`select verified_score from profile.skill_scores where user_id = '${card.userId}' and skill_id = '${target}'`);
    const verified = raw ? Number(raw) : 0;
    const expected = Math.round(Math.min(1, verified / 90) * 100);
    ok &&= expected === card.matchScore;
    console.log(`| ${card.fullName} | ${raw || "chưa có"} | ${expected} | ${card.matchScore} |`);
  }
  console.log(`\nĐổi kỹ năng JD → lần tìm sau cập nhật đúng: **${ok ? "ĐẠT" : "CHƯA ĐẠT"}**`);
  if (!ok) process.exitCode = 1;
} finally {
  restore();
}

/** Chỉ cho dữ liệu seed trên máy dev: trả kỹ năng, trạng thái đã duyệt và làm stale bộ đệm như khi HR sửa JD. */
function restore() {
  const values = original.map((s) => `('${jobId}', '${s.skillId}', ${s.required}, ${s.minScore})`).join(", ");
  sql(`begin; delete from company.job_skills where job_id = '${jobId}';`
    + ` insert into company.job_skills (job_id, skill_id, required, min_score) values ${values};`
    + ` update company.jobs set status = 'APPROVED' where id = '${jobId}';`
    + ` update company.match_scores set stale = true where job_id = '${jobId}'; commit;`);
}
