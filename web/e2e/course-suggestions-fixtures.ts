import type { Page } from "@playwright/test";
import type {
  CourseSuggestionItem,
  CourseSuggestions,
  EnrollmentRecord,
} from "../src/interface/course-suggestions";
import { apiFixtures, signIn } from "./ut01-fixtures";

const courseCors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "Authorization,Content-Type",
  "Access-Control-Allow-Methods": "GET,POST,OPTIONS",
};

export const skillIds = {
  OOP: "60000000-0000-0000-0000-000000000201",
  REST_API: "60000000-0000-0000-0000-000000000202",
  TESTING: "60000000-0000-0000-0000-000000000203",
  DOCKER: "60000000-0000-0000-0000-000000000204",
};

export const springCourseId = "LMS-C-SPRING-01";
export const springCourseName = "Spring Boot từ cơ bản";
export const orphanCourseName = "Python căn bản";

const target = { type: "POSITION" as const, id: "00000000-0000-0000-0004-000000000001", name: "Java Backend Fresher" };
const enrolledAt = "2026-12-01T01:00:00Z";

export interface CourseFixtureOptions {
  target?: "set" | "none";
  suggestionsStatus?: 200 | 503;
  enrollResult?: "ok" | "conflict" | "unavailable";
  refreshResult?: "synced" | "unsynced" | "unavailable";
  emptyItems?: boolean;
  /** Trạng thái ghi danh ban đầu của khoá Spring Boot. */
  initial?: "none" | "enrolled" | "progress";
  /** Thêm một khoá đã ghi danh không còn nằm trong danh sách gợi ý. */
  orphanEnrollment?: boolean;
}

/** Đăng ký API giả cho trang khoá học gợi ý, ghi lại body ghi danh và số lần gọi refresh. */
export async function courseSuggestionsFixtures(page: Page, options?: CourseFixtureOptions) {
  const {
    target: targetMode = "set",
    suggestionsStatus = 200,
    enrollResult = "ok",
    refreshResult = "synced",
    emptyItems = false,
    initial = "none",
    orphanEnrollment = false,
  } = options ?? {};
  await signIn(page);
  await apiFixtures(page);

  // Trạng thái ghi danh của từng khoá (theo lmsCourseId), đổi động theo thao tác.
  const records = new Map<string, EnrollmentRecord>();
  let recordSeq = 0;
  const makeRecord = (lmsCourseId: string, courseName: string, skillId: string): EnrollmentRecord => ({
    id: `80000000-0000-0000-0000-${(++recordSeq).toString().padStart(12, "0")}`,
    lmsCourseId, courseName, skillId, status: "ENROLLED", progress: 0, score: null,
    enrolledAt, completedAt: null, evidenceSynced: false,
  });
  if (initial !== "none") {
    const record = makeRecord(springCourseId, springCourseName, skillIds.REST_API);
    if (initial === "progress") Object.assign(record, { status: "IN_PROGRESS", progress: 45 });
    records.set(springCourseId, record);
  }
  if (orphanEnrollment) {
    records.set("LMS-C-PY-01", { ...makeRecord("LMS-C-PY-01", orphanCourseName, skillIds.OOP), id: "80000000-0000-0000-0000-0000000000ff", status: "IN_PROGRESS", progress: 20 });
  }

  const enrollBodies: unknown[] = [];
  let refreshCalls = 0;

  const summary = (lmsCourseId: string) => {
    const r = records.get(lmsCourseId);
    return r ? { skillId: r.skillId, status: r.status, progress: r.progress, score: r.score, enrolledAt: r.enrolledAt, completedAt: r.completedAt } : null;
  };

  const buildSuggestions = (): CourseSuggestions => {
    const items: CourseSuggestionItem[] = emptyItems ? [] : [
      {
        skill: { id: skillIds.OOP, code: "OOP", name: "OOP" }, current: 30, required: 60, gap: 30, level: "BASIC",
        courses: [{ lmsCourseId: "LMS-C-JAVA-02", name: "Java nâng cao", lessonHint: "Bài 3: Kế thừa và đa hình", levelFrom: "BASIC", levelTo: "GOOD", enrollment: summary("LMS-C-JAVA-02") }],
      },
      {
        skill: { id: skillIds.REST_API, code: "REST_API", name: "REST API" }, current: 20.5, required: 70, gap: 49.5, level: "BASIC",
        courses: [{ lmsCourseId: springCourseId, name: springCourseName, lessonHint: "Bài 5: Xây dựng REST controller", levelFrom: "BASIC", levelTo: "GOOD", enrollment: summary(springCourseId) }],
      },
      {
        skill: { id: skillIds.TESTING, code: "TESTING", name: "Testing" }, current: 10, required: 50, gap: 40, level: "BASIC",
        courses: [],
      },
      {
        skill: { id: skillIds.DOCKER, code: "DOCKER", name: "Docker" }, current: 25, required: 55, gap: 30, level: "BASIC",
        courses: [{ lmsCourseId: "LMS-C-DOCKER-01", name: "Docker căn bản", lessonHint: "Bài 2: Image và container", levelFrom: "BASIC", levelTo: "FAIR", enrollment: summary("LMS-C-DOCKER-01") }],
      },
    ];
    return { target, items };
  };

  await page.route("**/api/v1/**", async (route) => {
    const request = route.request();
    const path = new URL(request.url()).pathname;
    const isCourse =
      path.endsWith("/me/course-suggestions") || path.endsWith("/me/enrollments") || path.endsWith("/me/enrollments/refresh");
    if (!isCourse) return route.fallback();

    if (request.method() === "OPTIONS") return route.fulfill({ status: 204, headers: courseCors });

    if (path.endsWith("/me/course-suggestions")) {
      if (targetMode === "none") {
        return route.fulfill({ status: 404, headers: courseCors, json: { code: "TARGET_NOT_SET", message: "Bạn chưa chọn mục tiêu" } });
      }
      if (suggestionsStatus === 503) {
        return route.fulfill({ status: 503, headers: courseCors, json: { code: "EXTERNAL_UNAVAILABLE", message: "Dịch vụ tạm thời không khả dụng" } });
      }
      return route.fulfill({ headers: courseCors, json: buildSuggestions() });
    }

    if (path.endsWith("/me/enrollments/refresh")) {
      refreshCalls += 1;
      if (refreshResult === "unavailable") {
        return route.fulfill({ status: 503, headers: courseCors, json: { code: "EXTERNAL_UNAVAILABLE", message: "LMS không phản hồi" } });
      }
      const spring = records.get(springCourseId);
      if (spring) {
        Object.assign(spring, { status: "COMPLETED", progress: 100, score: 80, completedAt: "2026-12-10T01:00:00Z", evidenceSynced: refreshResult === "synced" });
      }
      return route.fulfill({ headers: courseCors, json: [...records.values()] });
    }

    // /me/enrollments
    if (request.method() === "POST") {
      const body = request.postDataJSON() as { lmsCourseId: string; skillId: string };
      enrollBodies.push(body);
      // Chậm lại một chút để kiểm tra bấm đúp nhanh.
      await new Promise((resolve) => setTimeout(resolve, 300));
      if (enrollResult === "conflict") {
        return route.fulfill({ status: 409, headers: courseCors, json: { code: "CONFLICT", message: "Đã ghi danh" } });
      }
      if (enrollResult === "unavailable") {
        return route.fulfill({ status: 503, headers: courseCors, json: { code: "EXTERNAL_UNAVAILABLE", message: "LMS không phản hồi" } });
      }
      const record = makeRecord(body.lmsCourseId, body.lmsCourseId === springCourseId ? springCourseName : body.lmsCourseId, body.skillId);
      records.set(body.lmsCourseId, record);
      return route.fulfill({ status: 201, headers: courseCors, json: record });
    }
    return route.fulfill({ headers: courseCors, json: [...records.values()] });
  });

  return {
    enrollBodies,
    get refreshCalls() {
      return refreshCalls;
    },
  };
}
