import type { Page } from "@playwright/test";
import type { LearningPath } from "../src/interface/learning-path";
import type { UpskillingRow, UpskillingSummary } from "../src/interface/upskilling";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "Authorization,Content-Type",
  "Access-Control-Allow-Methods": "GET,POST,OPTIONS",
  "Access-Control-Expose-Headers": "Content-Disposition,X-Export-Rows",
};

export type UpskillingRole = "STAFF" | "HR" | "CANDIDATE";

export const skillIds = {
  JAVA: "60000000-0000-4000-8000-000000000301",
  SQL: "60000000-0000-4000-8000-000000000302",
  DOCKER: "60000000-0000-4000-8000-000000000303",
  REST: "60000000-0000-4000-8000-000000000304",
  GIT: "60000000-0000-4000-8000-000000000305",
};
const skillNames: Record<string, string> = {
  [skillIds.JAVA]: "Java",
  [skillIds.SQL]: "SQL",
  [skillIds.DOCKER]: "Docker",
  [skillIds.REST]: "REST API",
  [skillIds.GIT]: "Git",
};

export const HTML_NAME = "<img src=x onerror=alert(1)>";
export const LONG_NAME = `Nguyễn ${"Văn Thuỷ Tiên ".repeat(14)}Anh`;
export const NO_TARGET_NAME = "Phạm Không Mục Tiêu";
// Giao diện chỉ nhận `candidate` là UUID nên mã ứng viên giả cũng phải là UUID.
export const NO_PATH_USER_ID = "50000000-0000-4000-8000-000000000999";
export const FIRST_USER_ID = "50000000-0000-4000-8000-000000000000";
export const FIRST_NAME = "Ứng viên Mẫu 00";
export const SERVER_EXPORT_FILE = "upskilling-20261220.xlsx";
export const TOO_MANY_MESSAGE = "Có hơn 5000 ứng viên, hãy thu hẹp bộ lọc trước khi xuất";

/** 25 ứng viên: 15 lớp JAVA-01 (chỉ số 0-14), 10 lớp WEB-02 (15-24). */
function buildRows(): UpskillingRow[] {
  return Array.from({ length: 25 }, (_, i) => {
    const id = String(i).padStart(2, "0");
    const status = (["ENROLLED", "IN_PROGRESS", "COMPLETED"] as const)[i % 3];
    let fullName = `Ứng viên Mẫu ${id}`;
    if (i === 3) fullName = NO_TARGET_NAME;
    if (i === 5) fullName = LONG_NAME;
    if (i === 7) fullName = HTML_NAME;
    const missing = i % 2 === 0 ? [skillIds.JAVA, skillIds.SQL] : [skillIds.DOCKER];
    const noTarget = i === 3;
    return {
      candidate: { userId: i === 9 ? NO_PATH_USER_ID : `50000000-0000-4000-8000-0000000000${id}`, fullName },
      classCode: i < 15 ? "JAVA-01" : "WEB-02",
      courseName: i < 15 ? "Java nền tảng" : "Web cơ bản",
      target: noTarget ? null : { type: "POSITION", id: "00000000-0000-0000-0004-000000000001", name: "Java Backend Fresher" },
      missingSkills: noTarget ? [] : missing.map((skillId) => ({ skillId, name: skillNames[skillId], gap: 20 })),
      enrollments: [{ course: { lmsCourseId: `LMS-${id}`, name: "Java nâng cao" }, progress: 40, score: null, status }],
      readiness: noTarget ? null : 50 + i,
    };
  });
}

export const summaryData: UpskillingSummary = {
  learningCount: 17,
  completedCount: 8,
  topMissingSkills: [
    { skillId: skillIds.JAVA, name: "Java", candidateCount: 13 },
    { skillId: skillIds.SQL, name: "SQL", candidateCount: 9 },
    { skillId: skillIds.DOCKER, name: "Docker", candidateCount: 6 },
  ],
};

const doneAt = "2026-12-10T01:00:00Z";
function buildPath(): LearningPath {
  const defs = [
    { id: skillIds.JAVA, code: "JAVA", name: "Java", course: "Java nâng cao" },
    { id: skillIds.SQL, code: "SQL", name: "SQL", course: "SQL căn bản" },
    { id: skillIds.DOCKER, code: "DOCKER", name: "Docker", course: "Docker căn bản" },
  ];
  return {
    id: "70000000-0000-0000-0000-000000000001",
    status: "ACTIVE",
    target: { type: "POSITION", id: "00000000-0000-0000-0004-000000000001", name: "Java Backend Fresher" },
    createdAt: doneAt,
    progress: { done: 0, total: 3, percent: 0 },
    readiness: { atStart: 30, current: 40 },
    steps: defs.map((d, i) => ({
      order: i + 1,
      skill: { id: d.id, code: d.code, name: d.name },
      mandatory: i === 0,
      course: { lmsCourseId: `LMS-C-${d.code}`, name: d.course, lessonHint: null },
      status: "TODO" as const,
      doneAt: null,
      enrollment: null,
    })),
    uncovered: [],
    radar: null,
    synced: null,
  };
}

export interface UpskillingFixtureOptions {
  /** Phản hồi của endpoint xuất: ok, 400 vượt 5000, hoặc ok nhưng thiếu header Content-Disposition. */
  exportMode?: "ok" | "tooMany" | "noHeader";
  /** Danh sách trả 500 cho tới khi test đặt `failList = false` (để kiểm "Thử lại"). */
  failList?: boolean;
  /** Độ trễ (ms) của endpoint xuất, để bấm đúp được. */
  exportDelayMs?: number;
  /** Họ tên người đăng nhập; mặc định là tên ngắn. Tên dài kiểm header không tràn. */
  fullName?: string;
}

/** Tên đủ dài để chip tài khoản chạm giới hạn 150px (bị cắt bằng dấu ba chấm). */
export const VERY_LONG_USER_NAME = "Nguyễn Thị Phương Thảo Anh Minh Khôi";

/** Đăng nhập giả và giả toàn bộ API của màn Đào tạo bổ sung, ghi lại mọi yêu cầu. */
export async function upskillingFixtures(page: Page, role: UpskillingRole = "STAFF", options: UpskillingFixtureOptions = {}) {
  const user = { id: `${role.toLowerCase()}-dt04`, fullName: options.fullName ?? "Hoàng Thu Hà", email: "staff@rikkeijobs.test", role, companyId: role === "HR" ? "company-a" : null, mustChangePassword: false };
  await page.addInitScript(
    (u) => localStorage.setItem("rikkei-jobs-auth", JSON.stringify({ state: { token: "test-token", user: u }, version: 0 })),
    user,
  );

  const rows = buildRows();
  const state = {
    options,
    listUrls: [] as URL[],
    exportUrls: [] as URL[],
    pathUrls: [] as URL[],
    meUrls: [] as string[],
    failList: options.failList ?? false,
  };

  await page.route("**/api/v1/**", async (route) => {
    const request = route.request();
    if (request.method() === "OPTIONS") return route.fulfill({ status: 204, headers: cors });
    const url = new URL(request.url());
    const path = url.pathname;
    if (/\/me(\/|$)/.test(path.replace(/\/auth\/me$/, ""))) state.meUrls.push(path);

    if (path.endsWith("/auth/me")) return route.fulfill({ headers: cors, json: user });
    if (path.endsWith("/skills")) {
      return route.fulfill({
        headers: cors,
        json: Object.entries(skillNames).map(([id, name]) => ({ id, code: name.toUpperCase().replace(/\s/g, "_"), name, group: "Kỹ thuật", active: true })),
      });
    }
    if (path.endsWith("/staff/upskilling/summary")) return route.fulfill({ headers: cors, json: summaryData });
    if (path.endsWith("/staff/upskilling/export")) {
      state.exportUrls.push(url);
      if (options.exportDelayMs) await new Promise((resolve) => setTimeout(resolve, options.exportDelayMs));
      if (options.exportMode === "tooMany") {
        return route.fulfill({ status: 400, headers: cors, json: { code: "BAD_REQUEST", message: TOO_MANY_MESSAGE } });
      }
      const headers: Record<string, string> = {
        ...cors,
        "Content-Type": "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "X-Export-Rows": "15",
      };
      if (options.exportMode !== "noHeader") headers["Content-Disposition"] = `attachment; filename="${SERVER_EXPORT_FILE}"`;
      else headers["Access-Control-Expose-Headers"] = "X-Export-Rows";
      return route.fulfill({ status: 200, headers, body: Buffer.from("PK\u0003\u0004giả-lập-xlsx") });
    }
    const pathMatch = /\/staff\/upskilling\/([^/]+)\/learning-path$/.exec(path);
    if (pathMatch) {
      state.pathUrls.push(url);
      if (decodeURIComponent(pathMatch[1]) === NO_PATH_USER_ID) {
        return route.fulfill({ status: 404, headers: cors, json: { code: "NOT_FOUND", message: "Ứng viên chưa có lộ trình học" } });
      }
      return route.fulfill({ headers: cors, json: buildPath() });
    }
    if (path.endsWith("/staff/upskilling")) {
      state.listUrls.push(url);
      if (state.failList) {
        return route.fulfill({ status: 500, headers: cors, json: { code: "INTERNAL_ERROR", message: "Lỗi máy chủ" } });
      }
      const q = url.searchParams;
      const classCode = q.get("classCode");
      const courseName = q.get("courseName");
      const status = q.get("status");
      const skillId = q.get("skillId");
      const filtered = rows.filter(
        (r) =>
          (!classCode || r.classCode === classCode) &&
          (!courseName || r.courseName.includes(courseName)) &&
          (!status || r.enrollments.some((e) => e.status === status)) &&
          (!skillId || r.missingSkills.some((s) => s.skillId === skillId)),
      );
      const size = Number(q.get("size") ?? 20);
      const pageNo = Number(q.get("page") ?? 1);
      return route.fulfill({
        headers: cors,
        json: { items: filtered.slice((pageNo - 1) * size, pageNo * size), total: filtered.length, page: pageNo, size },
      });
    }
    return route.fulfill({ headers: cors, json: {} });
  });

  return state;
}
