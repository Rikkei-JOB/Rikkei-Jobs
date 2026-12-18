import type { Page } from "@playwright/test";
import type { LearningPath, LearningPathHistoryItem, PathStep, StepStatus } from "../src/interface/learning-path";
import { apiFixtures, signIn } from "./ut01-fixtures";

const pathCors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "Authorization,Content-Type",
  "Access-Control-Allow-Methods": "GET,POST,OPTIONS",
};

export const pathSkillIds = {
  OOP: "60000000-0000-0000-0000-000000000201",
  REST_API: "60000000-0000-0000-0000-000000000202",
  TESTING: "60000000-0000-0000-0000-000000000203",
  DOCKER: "60000000-0000-0000-0000-000000000204",
};

export const pathCourses = {
  OOP: { id: "LMS-C-JAVA-02", name: "Java nâng cao" },
  REST_API: { id: "LMS-C-SPRING-01", name: "Spring Boot từ cơ bản" },
  DOCKER: { id: "LMS-C-DOCKER-01", name: "Docker căn bản" },
};

const target = { type: "POSITION" as const, id: "00000000-0000-0000-0004-000000000001", name: "Java Backend Fresher" };
const doneAt = "2026-12-10T01:00:00Z";

export interface LearningPathFixtureOptions {
  /** Trạng thái lộ trình ban đầu: chưa có, đang học (cả ba bước chưa học) hoặc đã xong cả ba bước. */
  initial?: "none" | "active" | "complete";
  radar?: "ok" | "null";
  synced?: boolean;
  /** Mức sẵn sàng hiện tại; mặc định 40 khi đang học, 60 khi hoàn thành. */
  readinessCurrent?: number | null;
  /** GET /me/learning-path trả 404 TARGET_NOT_SET. */
  targetNotSet?: boolean;
  enrollResult?: "ok" | "conflict" | "unavailable";
  createResult?: "ok" | "noSteps";
  history?: LearningPathHistoryItem[];
  /** Ghi đè trạng thái ba bước ban đầu (mặc định theo `initial`). */
  stepStatuses?: StepStatus[];
}

export const historyItem: LearningPathHistoryItem = {
  id: "90000000-0000-0000-0000-000000000001",
  target: { type: "POSITION", id: "00000000-0000-0000-0004-000000000002", name: "Frontend Fresher" },
  createdAt: "2026-11-01T01:00:00Z",
  archivedAt: "2026-12-01T01:00:00Z",
  readinessAtStart: 35,
  progress: { done: 2, total: 3, percent: 67 },
};

/** Đăng ký API giả cho trang lộ trình học, ghi lại body ghi danh và số lần tạo lộ trình. */
export async function learningPathFixtures(page: Page, options?: LearningPathFixtureOptions) {
  const {
    initial = "none",
    radar = "ok",
    synced = true,
    readinessCurrent,
    targetNotSet = false,
    enrollResult = "ok",
    createResult = "ok",
    history = [],
    stepStatuses,
  } = options ?? {};
  await signIn(page);
  await apiFixtures(page);

  let exists = initial !== "none";
  const statuses: StepStatus[] = stepStatuses
    ? [...stepStatuses]
    : initial === "complete"
      ? ["DONE", "DONE", "DONE"]
      : ["TODO", "TODO", "TODO"];
  const enrollBodies: unknown[] = [];
  let createCount = 0;

  const defs = [
    { key: "OOP" as const, name: "OOP", mandatory: true, lessonHint: "Bài 3: Kế thừa và đa hình" },
    { key: "REST_API" as const, name: "REST API", mandatory: false, lessonHint: "Bài 5: Xây dựng REST controller" },
    { key: "DOCKER" as const, name: "Docker", mandatory: false, lessonHint: "Bài 2: Image và container" },
  ];

  const buildSteps = (): PathStep[] =>
    defs.map((def, index) => {
      const status = statuses[index];
      const course = pathCourses[def.key];
      const enrollment =
        status === "TODO"
          ? null
          : status === "DOING"
            ? { skillId: pathSkillIds[def.key], status: "ENROLLED" as const, progress: 0, score: null, enrolledAt: doneAt, completedAt: null }
            : { skillId: pathSkillIds[def.key], status: "COMPLETED" as const, progress: 100, score: 80, enrolledAt: doneAt, completedAt: doneAt };
      return {
        order: index + 1,
        skill: { id: pathSkillIds[def.key], code: def.key, name: def.name },
        mandatory: def.mandatory,
        course: { lmsCourseId: course.id, name: course.name, lessonHint: def.lessonHint },
        status,
        doneAt: status === "DONE" ? doneAt : null,
        enrollment,
      };
    });

  const buildPath = (): LearningPath => {
    const done = statuses.filter((s) => s === "DONE").length;
    return {
      id: "70000000-0000-0000-0000-000000000001",
      status: "ACTIVE",
      target,
      createdAt: "2026-12-01T01:00:00Z",
      progress: { done, total: statuses.length, percent: Math.round((done / statuses.length) * 100) },
      readiness: {
        atStart: 30,
        current: readinessCurrent !== undefined ? readinessCurrent : initial === "complete" ? 60 : 40,
      },
      steps: buildSteps(),
      uncovered: [{ skill: { id: pathSkillIds.TESTING, code: "TESTING", name: "Testing" }, reason: "NO_COURSE" }],
      radar:
        radar === "null"
          ? null
          : [
              { skill: { id: pathSkillIds.OOP, code: "OOP", name: "OOP" }, current: 30, required: 60 },
              { skill: { id: pathSkillIds.REST_API, code: "REST_API", name: "REST API" }, current: 20.5, required: 70 },
              { skill: { id: pathSkillIds.TESTING, code: "TESTING", name: "Testing" }, current: 10, required: 50 },
              { skill: { id: pathSkillIds.DOCKER, code: "DOCKER", name: "Docker" }, current: 80, required: 55 },
            ],
      synced,
    };
  };

  await page.route("**/api/v1/**", async (route) => {
    const request = route.request();
    const path = new URL(request.url()).pathname;
    const isPath =
      path.endsWith("/me/learning-path") ||
      path.endsWith("/me/learning-path/history") ||
      path.endsWith("/me/enrollments") ||
      path.endsWith("/me/enrollments/refresh");
    if (!isPath) return route.fallback();

    if (request.method() === "OPTIONS") return route.fulfill({ status: 204, headers: pathCors });

    if (path.endsWith("/me/learning-path/history")) {
      return route.fulfill({ headers: pathCors, json: { items: history } });
    }

    if (path.endsWith("/me/learning-path")) {
      if (request.method() === "POST") {
        createCount += 1;
        // Chậm lại một chút để kiểm tra bấm đúp nhanh.
        await new Promise((resolve) => setTimeout(resolve, 300));
        if (createResult === "noSteps") {
          return route.fulfill({ status: 409, headers: pathCors, json: { code: "NO_LEARNING_STEPS", message: "Không còn khoá học" } });
        }
        exists = true;
        statuses.splice(0, statuses.length, "TODO", "TODO", "TODO");
        return route.fulfill({ status: 201, headers: pathCors, json: buildPath() });
      }
      if (targetNotSet) {
        return route.fulfill({ status: 404, headers: pathCors, json: { code: "TARGET_NOT_SET", message: "Bạn chưa chọn mục tiêu" } });
      }
      if (!exists) {
        return route.fulfill({ status: 404, headers: pathCors, json: { code: "LEARNING_PATH_NOT_FOUND", message: "Chưa có lộ trình" } });
      }
      return route.fulfill({ headers: pathCors, json: buildPath() });
    }

    if (path.endsWith("/me/enrollments/refresh")) {
      statuses.forEach((s, i) => {
        if (s === "DOING") statuses[i] = "DONE";
      });
      return route.fulfill({ headers: pathCors, json: [] });
    }

    // /me/enrollments
    if (request.method() === "POST") {
      const body = request.postDataJSON() as { lmsCourseId: string; skillId: string };
      enrollBodies.push(body);
      await new Promise((resolve) => setTimeout(resolve, 300));
      if (enrollResult === "conflict") {
        return route.fulfill({ status: 409, headers: pathCors, json: { code: "CONFLICT", message: "Đã ghi danh" } });
      }
      if (enrollResult === "unavailable") {
        return route.fulfill({ status: 503, headers: pathCors, json: { code: "EXTERNAL_UNAVAILABLE", message: "LMS không phản hồi" } });
      }
      const index = defs.findIndex((def) => pathCourses[def.key].id === body.lmsCourseId);
      if (index >= 0) statuses[index] = "DOING";
      return route.fulfill({
        status: 201,
        headers: pathCors,
        json: {
          id: "80000000-0000-0000-0000-000000000001", lmsCourseId: body.lmsCourseId, courseName: body.lmsCourseId, skillId: body.skillId,
          status: "ENROLLED", progress: 0, score: null, enrolledAt: doneAt, completedAt: null, evidenceSynced: false,
        },
      });
    }
    return route.fulfill({ headers: pathCors, json: [] });
  });

  return {
    enrollBodies,
    createCalls: () => createCount,
  };
}
