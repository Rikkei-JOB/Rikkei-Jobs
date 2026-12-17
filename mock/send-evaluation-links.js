// TT-04: giả lập lms-pm gọi ngược sang backend Rikkei Jobs để lấy link phiếu đánh giá cho mentor.
// Cách chạy: node send-evaluation-links.js <batchId>      (hoặc: npm run evaluation-links -- <batchId>)
// Đọc trực tiếp danh sách thành viên từ mock PM đang chạy.

const BACKEND_URL = (process.env.BACKEND_URL || 'http://localhost:8080').replace(/\/+$/, '');
const SERVICE_KEY = process.env.SERVICE_KEY || 'dev-key';
const PM_URL = (process.env.MOCK_PM_URL || 'http://localhost:9000').replace(/\/+$/, '');
const PM_KEY = process.env.MOCK_PM_SERVICE_KEY || SERVICE_KEY;
const ENDPOINT = `${BACKEND_URL}/api/v1/integrations/pm/evaluation-links`;

async function main() {
  const batchId = process.argv[2];
  if (!batchId) {
    console.error('Thiếu batchId. Ví dụ: node send-evaluation-links.js IOC-JB-2026-09');
    process.exit(1);
  }

  const roster = await fetch(`${PM_URL}/pm/batches/${encodeURIComponent(batchId)}/members`, {
    headers: { 'X-Service-Key': PM_KEY },
    signal: AbortSignal.timeout(5000),
  });
  if (!roster.ok) throw new Error(`Không tải được thành viên đợt ${batchId} (HTTP ${roster.status})`);
  const members = await roster.json();
  const interns = members.filter(({ mentorEmail }) => mentorEmail);
  const missingMentors = members.length - interns.length;
  if (missingMentors) console.log(`${missingMentors} thực tập sinh chưa có mentor`);

  if (interns.length === 0) {
    console.log(`Đợt ${batchId} chưa có thực tập sinh được phân công mentor.`);
    return;
  }

  console.log(`Gửi ${interns.length} yêu cầu tới ${ENDPOINT}\n`);
  let failed = 0;
  for (const body of interns) {
    try {
      const res = await fetch(ENDPOINT, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', 'X-Service-Key': SERVICE_KEY },
        body: JSON.stringify(body),
        signal: AbortSignal.timeout(5000),
      });
      const text = await res.text();
      let data;
      try { data = JSON.parse(text); } catch { data = text; }
      const link = data && typeof data === 'object' ? (data.link || data.url || data.evaluationLink) : undefined;
      if (!res.ok) failed++;
      console.log(`${body.lmsUserId} (mentor ${body.mentorEmail}) -> HTTP ${res.status}`);
      console.log(link ? `  Link: ${link}` : `  Phản hồi: ${typeof data === 'string' ? data : JSON.stringify(data)}`);
    } catch (err) {
      failed++;
      console.log(`${body.lmsUserId} -> không gọi được backend (${err.cause?.code || err.name}: ${err.message})`);
    }
  }
  if (failed) process.exitCode = 1;
}

main().catch((error) => {
  console.error(error.message);
  process.exitCode = 1;
});
