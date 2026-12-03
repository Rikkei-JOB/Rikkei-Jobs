import type { Page } from "@playwright/test";
import type { GapAnalysis, GapTarget, TargetPosition } from "../src/interface/gap-analysis";
import { apiFixtures, signIn } from "./ut01-fixtures";

const gapCors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "Authorization,Content-Type",
  "Access-Control-Allow-Methods": "GET,PUT,POST,OPTIONS",
};

export const javaPositionId = "00000000-0000-0000-0004-000000000001";
export const previewJobId = "70000000-0000-0000-0000-000000000007";

export const targetPositions: TargetPosition[] = [
  { id: javaPositionId, code: "JAVA_BACKEND_FRESHER", name: "Java Backend Fresher", description: "Lập trình backend Java Spring Boot", skillCount: 7 },
  { id: "00000000-0000-0000-0004-000000000002", code: "FRONTEND_REACT_FRESHER", name: "Frontend React Fresher", description: "Lập trình giao diện React", skillCount: 6 },
  { id: "00000000-0000-0000-0004-000000000003", code: "TESTER", name: "Tester", description: "Kiểm thử phần mềm", skillCount: 5 },
  { id: "00000000-0000-0000-0004-000000000004", code: "FULLSTACK", name: "Fullstack Developer", description: "Phát triển web toàn diện", skillCount: 8 },
];

const skill = (n: number, code: string, name: string) => ({ id: `60000000-0000-0000-0000-00000000010${n}`, code, name });

/** Mục tiêu là vị trí Java Backend Fresher: sẵn sàng 57, các mục đã sắp theo mức thiếu giảm dần. */
export const c1JavaBackend: GapAnalysis = {
  target: { type: "POSITION", id: javaPositionId, name: "Java Backend Fresher" },
  readiness: 57,
  items: [
    { skill: skill(1, "SPRING_BOOT", "Spring Boot"), mandatory: true, required: 70, current: 20.88, gap: 49.12, priority: "HIGH" },
    { skill: skill(2, "SQL", "SQL"), mandatory: true, required: 60, current: 35, gap: 25, priority: "MEDIUM" },
    { skill: skill(3, "GIT", "Git"), mandatory: false, required: 50, current: 45, gap: 5, priority: "LOW" },
  ],
};

/** Xem thử theo JD: sẵn sàng 40, một thiếu HIGH bắt buộc (current 20,5), một MEDIUM, một LOW. */
export const c3Jd7Preview: GapAnalysis = {
  target: { type: "JOB", id: previewJobId, name: "Java Backend Developer" },
  readiness: 40,
  items: [
    { skill: skill(4, "JAVA", "Java"), mandatory: true, required: 75.5, current: 20.5, gap: 55, priority: "HIGH" },
    { skill: skill(5, "DOCKER", "Docker"), mandatory: false, required: 55, current: 40, gap: 15, priority: "MEDIUM" },
    { skill: skill(6, "LINUX", "Linux"), mandatory: false, required: 45, current: 40, gap: 5, priority: "LOW" },
  ],
};

/** JD không còn kỹ năng nào thiếu. */
export const c2Jd7Empty: GapAnalysis = {
  target: { type: "JOB", id: previewJobId, name: "Java Backend Developer" },
  readiness: 100,
  items: [],
};

export interface GapFixtureOptions {
  target?: "none" | "position" | "job";
  failAnalysis?: boolean;
  jobMissing?: boolean;
}

/** Đăng ký API giả cho trang phân tích khoảng thiếu, ghi lại các request PUT và GET phân tích. */
export async function gapFixtures(page: Page, options?: GapFixtureOptions) {
  const { target = "none", failAnalysis = false, jobMissing = false } = options ?? {};
  await signIn(page);
  await apiFixtures(page);

  let savedTarget: GapTarget | null =
    target === "position"
      ? { type: "POSITION", id: javaPositionId, name: "Java Backend Fresher" }
      : target === "job"
        ? { type: "JOB", id: previewJobId, name: jobMissing ? null : "Java Backend Developer" }
        : null;
  let missing = jobMissing;
  const putBodies: unknown[] = [];
  const analysisRequests: URL[] = [];

  await page.route("**/api/v1/**", async (route) => {
    const request = route.request();
    const url = new URL(request.url());
    const path = url.pathname;
    const isGap = path.endsWith("/target-positions") || path.endsWith("/me/target") || path.endsWith("/me/gap-analysis");
    if (!isGap) return route.fallback();

    if (request.method() === "OPTIONS") return route.fulfill({ status: 204, headers: gapCors });

    if (path.endsWith("/target-positions")) {
      return route.fulfill({ headers: gapCors, json: targetPositions });
    }

    if (path.endsWith("/me/target")) {
      if (request.method() === "PUT") {
        const body = request.postDataJSON() as { positionId?: string; jobId?: string };
        putBodies.push(body);
        if (body.positionId) {
          const position = targetPositions.find((p) => p.id === body.positionId);
          savedTarget = { type: "POSITION", id: body.positionId, name: position?.name ?? null };
          missing = false;
        } else {
          savedTarget = { type: "JOB", id: body.jobId!, name: c3Jd7Preview.target.name };
        }
        return route.fulfill({ headers: gapCors, json: savedTarget });
      }
      if (!savedTarget) {
        return route.fulfill({ status: 404, headers: gapCors, json: { code: "TARGET_NOT_SET", message: "Bạn chưa chọn mục tiêu" } });
      }
      return route.fulfill({ headers: gapCors, json: savedTarget });
    }

    // GET /me/gap-analysis
    analysisRequests.push(url);
    const jobId = url.searchParams.get("jobId");
    if (failAnalysis) {
      return route.fulfill({ status: 503, headers: gapCors, json: { code: "EXTERNAL_UNAVAILABLE", message: "Dịch vụ tạm thời không khả dụng" } });
    }
    const notFound = () =>
      route.fulfill({ status: 404, headers: gapCors, json: { code: "NOT_FOUND", message: "Không tìm thấy JD" } });
    if (jobId) {
      if (jobMissing) return notFound();
      return route.fulfill({ headers: gapCors, json: jobId === "empty" ? c2Jd7Empty : c3Jd7Preview });
    }
    if (!savedTarget) {
      return route.fulfill({ status: 404, headers: gapCors, json: { code: "TARGET_NOT_SET", message: "Bạn chưa chọn mục tiêu" } });
    }
    if (savedTarget.type === "POSITION") return route.fulfill({ headers: gapCors, json: c1JavaBackend });
    if (missing) return notFound();
    return route.fulfill({ headers: gapCors, json: c3Jd7Preview });
  });

  return { putBodies, analysisRequests };
}
