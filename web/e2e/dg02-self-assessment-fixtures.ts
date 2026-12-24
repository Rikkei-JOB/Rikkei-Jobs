import type { Page } from "@playwright/test";
import type {
  SelfAssessmentCreated,
  SelfAssessmentSkill,
  SelfAssessmentTemplate,
  SubmitSelfAssessmentPayload,
} from "../src/interface/self-assessment";
import { apiFixtures, signIn } from "./ut01-fixtures";

const selfAssessmentCors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "Authorization,Content-Type",
  "Access-Control-Allow-Methods": "GET,POST,OPTIONS",
};

export const defaultTemplateId = "50000000-0000-0000-0000-000000000001";
export const targetTemplateId = "50000000-0000-0000-0000-000000000002";
export const createdAssessmentId = "51000000-0000-0000-0000-000000000001";
export const SUBMITTED_AT = "2026-12-09T12:00:00Z";
export const NEXT_ALLOWED_AT = "2026-12-16T12:00:00Z";

const unavailableError = {
  code: "EXTERNAL_UNAVAILABLE",
  message: "Dịch vụ tạm thời không khả dụng",
};

const sqlSkill: SelfAssessmentSkill = {
  skillId: "60000000-0000-0000-0000-000000000003",
  code: "SQL",
  name: "SQL",
  description: null,
};

export const defaultSkills: SelfAssessmentSkill[] = [
  {
    skillId: "60000000-0000-0000-0000-000000000001",
    code: "OOP",
    name: "Lập trình hướng đối tượng",
    description: "Đóng gói, kế thừa, đa hình và trừu tượng",
  },
  {
    skillId: "60000000-0000-0000-0000-000000000002",
    code: "DSA",
    name: "Cấu trúc dữ liệu và giải thuật",
    description: "Phân tích độ phức tạp và cấu trúc dữ liệu cơ bản",
  },
  sqlSkill,
  {
    skillId: "60000000-0000-0000-0000-000000000004",
    code: "COMMUNICATION",
    name: "Giao tiếp",
    description: "Trình bày rõ ràng trong nhóm và với mentor",
  },
  {
    skillId: "60000000-0000-0000-0000-000000000005",
    code: "TEAMWORK",
    name: "Làm việc nhóm",
    description: null,
  },
];

export const targetSkills: SelfAssessmentSkill[] = [
  {
    skillId: "60000000-0000-0000-0000-000000000006",
    code: "JAVA",
    name: "Java",
    description: "Java Core, Collections và xử lý ngoại lệ",
  },
  {
    skillId: "60000000-0000-0000-0000-000000000007",
    code: "SPRING_BOOT",
    name: "Spring Boot",
    description: "Xây dựng REST API với Spring Boot và JPA",
  },
  sqlSkill,
];

/** Mẫu khung mặc định khi ứng viên chưa đặt mục tiêu nghề nghiệp. */
export const defaultTemplate: SelfAssessmentTemplate = {
  templateId: defaultTemplateId,
  name: "Khung đánh giá mặc định",
  isDefault: true,
  target: null,
  nextAllowedAt: null,
  skills: defaultSkills,
};

/** Mẫu khung theo vị trí mục tiêu Java Backend Fresher. */
export const targetTemplate: SelfAssessmentTemplate = {
  templateId: targetTemplateId,
  name: "Khung đánh giá theo vị trí",
  isDefault: false,
  target: { type: "POSITION", name: "Java Backend Fresher" },
  nextAllowedAt: null,
  skills: targetSkills,
};

export interface SelfAssessmentFixtureOptions {
  template?: "default" | "target" | "locked" | "unavailable";
  submit?: "ok" | "tooSoon" | "unavailable";
  submitDelayMs?: number;
}

/** Đăng ký API giả cho màn tự đánh giá năng lực, ghi lại body POST và số lượt GET khung. */
export async function selfAssessmentFixtures(
  page: Page,
  options?: SelfAssessmentFixtureOptions,
) {
  const {
    template = "default",
    submit = "ok",
    submitDelayMs = 0,
  } = options ?? {};

  await signIn(page);
  await apiFixtures(page);

  const postBodies: SubmitSelfAssessmentPayload[] = [];
  let templateCalls = 0;
  let recovered = false;
  let serverNextAllowedAt: string | null =
    template === "locked" ? NEXT_ALLOWED_AT : null;

  await page.route("**/api/v1/**", async (route) => {
    const request = route.request();
    const method = request.method();
    const path = new URL(request.url()).pathname;
    const isTemplatePath = path.endsWith("/me/self-assessment/template");
    const isSubmitPath = path.endsWith("/me/self-assessments");

    if (!isTemplatePath && !isSubmitPath) {
      return route.fallback();
    }

    if (method === "OPTIONS") {
      return route.fulfill({ status: 204, headers: selfAssessmentCors });
    }

    if (isTemplatePath && method === "GET") {
      templateCalls += 1;
      if (template === "unavailable" && !recovered) {
        return route.fulfill({
          status: 503,
          headers: selfAssessmentCors,
          json: unavailableError,
        });
      }
      const baseTemplate =
        template === "target" ? targetTemplate : defaultTemplate;
      return route.fulfill({
        headers: selfAssessmentCors,
        json: {
          ...baseTemplate,
          nextAllowedAt: serverNextAllowedAt,
        } satisfies SelfAssessmentTemplate,
      });
    }

    if (isSubmitPath && method === "POST") {
      const body = request.postDataJSON() as SubmitSelfAssessmentPayload;
      postBodies.push(body);

      if (submitDelayMs > 0) {
        await new Promise((resolve) => setTimeout(resolve, submitDelayMs));
      }

      if (submit === "unavailable") {
        return route.fulfill({
          status: 503,
          headers: selfAssessmentCors,
          json: unavailableError,
        });
      }

      if (submit === "tooSoon") {
        return route.fulfill({
          status: 409,
          headers: selfAssessmentCors,
          json: {
            code: "SELF_ASSESSMENT_TOO_SOON",
            message: "Bạn chỉ được tự đánh giá một lần trong 7 ngày",
            errors: { nextAllowedAt: NEXT_ALLOWED_AT },
            nextAllowedAt: NEXT_ALLOWED_AT,
          },
        });
      }

      serverNextAllowedAt = NEXT_ALLOWED_AT;
      const created: SelfAssessmentCreated = {
        id: createdAssessmentId,
        templateId: body.templateId,
        submittedAt: SUBMITTED_AT,
        nextAllowedAt: NEXT_ALLOWED_AT,
      };
      return route.fulfill({
        status: 201,
        headers: selfAssessmentCors,
        json: created,
      });
    }

    return route.fallback();
  });

  return {
    postBodies,
    get templateCalls() {
      return templateCalls;
    },
    recover() {
      recovered = true;
    },
  };
}
