import type { Page } from "@playwright/test";
import type { MatchScore } from "../src/interface/hr-application";
import type { JobLevel, JobSkill, JobType, WorkMode } from "../src/interface/job";
import type { Skill } from "../src/interface/skill";
import type { BoardCompany } from "../src/services/job-board.service";
import { apiFixtures, signIn, jobId } from "./ut01-fixtures";

/** Danh mục kỹ năng cố định cho các kịch bản kiểm thử bảng việc làm. */
export const fixtureSkills: Skill[] = [
  { id: "60000000-0000-0000-0000-000000000001", code: "JAVA", name: "Java", group: "Backend", active: true },
  { id: "60000000-0000-0000-0000-000000000002", code: "REACT", name: "React", group: "Frontend", active: true },
  { id: "60000000-0000-0000-0000-000000000003", code: "SQL", name: "SQL", group: "Dữ liệu", active: true },
];

const [javaSkill, reactSkill, sqlSkill] = fixtureSkills;

/** Dữ liệu JD công khai theo hình dạng ApiJobDetail của GET /public/jobs/{id}. */
export interface FixtureJob {
  id: string;
  title: string;
  position: string | null;
  level: JobLevel | null;
  type: JobType | null;
  quantity: number | null;
  city: string | null;
  address: string | null;
  workMode: WorkMode | null;
  salaryMin: number | null;
  salaryMax: number | null;
  description: string | null;
  requirements: string | null;
  benefits: string | null;
  deadline: string | null;
  createdAt: string;
  skills: JobSkill[];
  company: BoardCompany;
}

/** Thứ tự mảng là "Mới nhất" (createdAt giảm dần), khác hẳn thứ tự điểm khớp (React 86, Java 62, Platform 34). */
export const fixtureJobs: FixtureJob[] = [
  {
    id: "10000000-0000-0000-0000-000000000003",
    title: "Java Backend Developer",
    position: "Backend Developer",
    level: "MIDDLE",
    type: "FULLTIME",
    quantity: 3,
    city: "Hà Nội",
    address: "Tầng 21, Tháp A Sông Đà, Nam Từ Liêm, Hà Nội",
    workMode: "HYBRID",
    salaryMin: 18_000_000,
    salaryMax: 28_000_000,
    description: "- Phát triển dịch vụ backend Java Spring Boot.\n- Tối ưu truy vấn cơ sở dữ liệu quan hệ.",
    requirements: "- Nắm vững Java Core, OOP và SQL.\n- Có kinh nghiệm thiết kế REST API.",
    benefits: "- Bảo hiểm sức khoẻ và xét tăng lương định kỳ.\n- Hỗ trợ ăn trưa và gửi xe.",
    deadline: "2027-11-30",
    createdAt: "2026-11-28T09:00:00Z",
    skills: [
      { skillId: javaSkill.id, required: true, minScore: 70 },
      { skillId: sqlSkill.id, required: false, minScore: 60 },
    ],
    company: {
      id: "50000000-0000-0000-0000-000000000003",
      name: "Rikkei Solutions",
      logoUrl: null,
      industry: "Phần mềm doanh nghiệp",
      size: "200 - 500 nhân sự",
      city: "Hà Nội",
    },
  },
  {
    id: "10000000-0000-0000-0000-000000000002",
    title: "Chuyên viên phát triển nền tảng công nghệ và trải nghiệm sản phẩm số cho doanh nghiệp",
    position: "Platform Engineer",
    level: "SENIOR",
    type: "FULLTIME",
    quantity: 2,
    city: "Đà Nẵng",
    address: "Đường 2 Tháng 9, Hải Châu, Đà Nẵng",
    workMode: "REMOTE",
    salaryMin: 32_000_000,
    salaryMax: 45_000_000,
    description: "- Xây dựng nền tảng dùng chung cho các nhóm sản phẩm.\n- Cải thiện độ tin cậy và hiệu năng hệ thống.",
    requirements: "- Kinh nghiệm thiết kế hệ thống phân tán.\n- Chủ động phối hợp liên phòng ban.",
    benefits: "- Làm việc từ xa linh hoạt.\n- Thưởng hiệu suất theo quý.",
    deadline: "2027-10-31",
    createdAt: "2026-11-25T09:00:00Z",
    skills: [],
    company: {
      id: "50000000-0000-0000-0000-000000000002",
      name: "Công ty Công nghệ Đặng và Cộng sự",
      logoUrl: null,
      industry: "Nền tảng số",
      size: "50 - 200 nhân sự",
      city: "Đà Nẵng",
    },
  },
  {
    id: jobId,
    title: "Lập trình viên Frontend React",
    position: "Frontend Developer",
    level: "JUNIOR",
    type: "FULLTIME",
    quantity: 5,
    city: "Hồ Chí Minh",
    address: "Tầng 7, Toà nhà Hải Âu, Tân Bình, TP. Hồ Chí Minh",
    workMode: "ONSITE",
    salaryMin: 15_000_000,
    salaryMax: 25_000_000,
    description: "- Phát triển giao diện ứng dụng web với React và TypeScript.\n- Phối hợp cùng đội thiết kế và backend để hoàn thiện tính năng.",
    requirements: "- Nắm chắc HTML, CSS, TypeScript và React.\n- Tư duy giao diện hướng người dùng, chú trọng khả năng truy cập.",
    benefits: "- Lộ trình đào tạo và mentor đồng hành.\n- Thưởng dự án và hoạt động câu lạc bộ.",
    deadline: "2027-12-31",
    createdAt: "2026-11-20T09:00:00Z",
    skills: [{ skillId: reactSkill.id, required: true, minScore: 75 }],
    company: {
      id: "50000000-0000-0000-0000-000000000001",
      name: "Rikkei Software",
      logoUrl: null,
      industry: "Công nghệ thông tin",
      size: "Trên 1000 nhân sự",
      city: "Hồ Chí Minh",
    },
  },
];

export const reactJob = fixtureJobs.find(job => job.id === jobId)!;

const matchScores: Record<string, number> = {
  "10000000-0000-0000-0000-000000000003": 62,
  "10000000-0000-0000-0000-000000000002": 34,
  [jobId]: 86,
};

/** Điểm khớp chi tiết nhất quán với `matchScores` ở danh sách và kỹ năng khai báo trong `fixtureJobs`. */
const matchDetails: Record<string, MatchScore> = {
  "10000000-0000-0000-0000-000000000003": {
    score: 62,
    belowMinimum: false,
    met: [{ skill: "Java", required: true, minScore: 70, candidateScore: 72 }],
    missing: [{ skill: "SQL", required: false, minScore: 60, candidateScore: 30 }],
  },
  "10000000-0000-0000-0000-000000000002": {
    score: 34,
    belowMinimum: true,
    met: [],
    missing: [],
  },
  [jobId]: {
    score: 86,
    belowMinimum: false,
    met: [{ skill: "React", required: true, minScore: 75, candidateScore: 90 }],
    missing: [],
  },
};

export const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "Authorization,Content-Type",
  "Access-Control-Allow-Methods": "GET,POST,OPTIONS",
};

/** Chuẩn hoá không dấu, chữ thường để mô phỏng tìm kiếm tiếng Việt. */
function fold(text: string) {
  return text.normalize("NFD").replace(/[\u0300-\u036f]/g, "").replace(/[đĐ]/g, "d").toLowerCase();
}

function splitCsv(raw: string | null): string[] {
  return (raw ?? "").split(",").map(item => item.trim()).filter(Boolean);
}

/** Đăng ký route cho bảng việc làm công khai (/skills, /public/jobs, /public/jobs/{id}, /jobs/{id}/match/me) và ghi lại các request. */
export async function boardFixtures(
  page: Page,
  options?: { signedIn?: boolean; failMatch?: boolean; failMatchDetail?: boolean },
) {
  const { signedIn = true, failMatch = false, failMatchDetail = false } = options ?? {};
  if (signedIn) await signIn(page);
  await apiFixtures(page);
  await page.route("**/api/v1/recruitment/me/applications?**", route => {
    const url = new URL(route.request().url());
    if (url.searchParams.get("size") !== "100" || route.request().method() !== "GET") return route.fallback();
    return route.fulfill({ headers: cors, json: { items: [], total: 0, page: 1, size: 100 } });
  });

  const listRequests: URL[] = [];
  const detailRequests: URL[] = [];
  const matchRequests: URL[] = [];
  let failMatchOnce = failMatchDetail;

  await page.route("**/api/v1/skills", route => {
    if (route.request().method() === "OPTIONS") return route.fulfill({ status: 204, headers: cors });
    return route.fulfill({ headers: cors, json: fixtureSkills });
  });

  await page.route(/\/api\/v1\/jobs\/[^/?]+\/match\/me(\?.*)?$/, route => {
    if (route.request().method() === "OPTIONS") return route.fulfill({ status: 204, headers: cors });
    const url = new URL(route.request().url());
    matchRequests.push(url);

    if (!route.request().headers()["authorization"]) {
      return route.fulfill({
        status: 401,
        headers: cors,
        json: { code: "UNAUTHORIZED", message: "Chưa đăng nhập." },
      });
    }

    const id = decodeURIComponent(url.pathname.split("/").at(-3) ?? "");
    const job = fixtureJobs.find(item => item.id === id);
    if (!job) {
      return route.fulfill({
        status: 404,
        headers: cors,
        json: { code: "NOT_FOUND", message: "Không tìm thấy việc làm." },
      });
    }

    if (failMatchOnce) {
      failMatchOnce = false;
      return route.fulfill({
        status: 503,
        headers: cors,
        json: {
          code: "EXTERNAL_UNAVAILABLE",
          message: "Không lấy được điểm kỹ năng của ứng viên, vui lòng thử lại.",
        },
      });
    }

    return route.fulfill({
      headers: cors,
      json: matchDetails[job.id] ?? { score: matchScores[job.id] ?? 0, belowMinimum: false, met: [], missing: [] },
    });
  });

  await page.route(/\/api\/v1\/public\/jobs\/[^/?]+(\?.*)?$/, route => {
    if (route.request().method() === "OPTIONS") return route.fulfill({ status: 204, headers: cors });
    const url = new URL(route.request().url());
    detailRequests.push(url);
    const id = decodeURIComponent(url.pathname.split("/").at(-1) ?? "");
    const job = fixtureJobs.find(item => item.id === id);
    if (!job) {
      return route.fulfill({
        status: 404,
        headers: cors,
        json: { code: "NOT_FOUND", message: "Không tìm thấy việc làm." },
      });
    }
    return route.fulfill({ headers: cors, json: job });
  });

  await page.route(/\/api\/v1\/public\/jobs(\?.*)?$/, route => {
    if (route.request().method() === "OPTIONS") return route.fulfill({ status: 204, headers: cors });
    const url = new URL(route.request().url());
    listRequests.push(url);

    const hasAuth = Boolean(route.request().headers()["authorization"]);
    const params = url.searchParams;
    const sort = params.get("sort") ?? "newest";

    if (hasAuth && failMatch && sort === "match") {
      return route.fulfill({
        status: 503,
        headers: cors,
        json: {
          code: "EXTERNAL_UNAVAILABLE",
          message: "Không lấy được điểm kỹ năng của ứng viên, vui lòng thử lại.",
        },
      });
    }

    const q = (params.get("q") ?? "").trim();
    const qSkillIds = splitCsv(params.get("qSkillIds"));
    const position = (params.get("position") ?? "").trim();
    const skillIds = splitCsv(params.get("skillIds"));
    const city = (params.get("city") ?? "").trim();
    const level = params.get("level");
    const workMode = params.get("workMode");
    const type = params.get("type");
    const salaryFrom = params.get("salaryFrom");
    const salaryTo = params.get("salaryTo");
    const companyId = params.get("companyId");

    const filtered = fixtureJobs.filter(job => {
      if (q || qSkillIds.length > 0) {
        const needle = fold(q);
        const byText = needle !== "" && [job.title, job.company.name].some(text => fold(text).includes(needle));
        const bySkill = qSkillIds.length > 0 && job.skills.some(skill => qSkillIds.includes(skill.skillId));
        if (!byText && !bySkill) return false;
      }
      if (position && (!job.position || !fold(job.position).includes(fold(position)))) return false;
      if (skillIds.length > 0 && !job.skills.some(skill => skillIds.includes(skill.skillId))) return false;
      if (city && (!job.city || !fold(job.city).includes(fold(city)))) return false;
      if (level && job.level !== level) return false;
      if (workMode && job.workMode !== workMode) return false;
      if (type && job.type !== type) return false;
      if (companyId && job.company.id !== companyId) return false;
      if (salaryFrom !== null || salaryTo !== null) {
        const top = job.salaryMax ?? job.salaryMin;
        const bottom = job.salaryMin ?? job.salaryMax;
        if (top == null || bottom == null) return false;
        if (salaryFrom !== null && top < Number(salaryFrom)) return false;
        if (salaryTo !== null && bottom > Number(salaryTo)) return false;
      }
      return true;
    });

    const sorted = [...filtered];
    if (sort === "match" && hasAuth) {
      sorted.sort((a, b) => (matchScores[b.id] ?? 0) - (matchScores[a.id] ?? 0));
    } else if (sort === "salary") {
      sorted.sort((a, b) => (b.salaryMax ?? b.salaryMin ?? 0) - (a.salaryMax ?? a.salaryMin ?? 0));
    }

    const pageNumber = Math.max(1, Number(params.get("page") ?? 1));
    const size = Math.max(1, Number(params.get("size") ?? 20));
    const total = sorted.length;
    const slice = sorted.slice((pageNumber - 1) * size, pageNumber * size);
    const items = slice.map(job => (hasAuth ? { ...job, matchScore: matchScores[job.id] ?? 0 } : job));

    return route.fulfill({ headers: cors, json: { items, total, page: pageNumber, size } });
  });

  return { listRequests, detailRequests, matchRequests };
}

export async function careerFixtures(page: Page) {
  return boardFixtures(page);
}

/** Giữ tạm để `npm run type-check` pass trước khi Task 9 viết lại `candidate-career.spec.ts`. */
export const closedJobId = "10000000-0000-0000-0000-000000000002";
export const jobsApiPattern = /\/api\/v1\/public\/jobs(\?.*)?$/;
