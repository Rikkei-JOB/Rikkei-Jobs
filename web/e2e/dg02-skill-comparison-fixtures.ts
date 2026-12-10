import type { Page } from "@playwright/test";
import type { SkillComparisonItem } from "../src/interface/skill-comparison";
import { apiFixtures, signIn } from "./ut01-fixtures";

const skillComparisonCors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "Authorization,Content-Type",
  "Access-Control-Allow-Methods": "GET,OPTIONS",
};

const unavailableError = {
  code: "EXTERNAL_UNAVAILABLE",
  message: "Dịch vụ tạm thời không khả dụng",
};

/** Danh sách dòng so sánh mẫu bao phủ đủ các nhánh: MATCH, OVER, UNDER, biên 15, điểm 0, số lẻ và chưa có điểm đo. */
export const skillComparisonItems: SkillComparisonItem[] = [
  {
    skill: {
      id: "61000000-0000-0000-0000-000000000001",
      code: "JAVA",
      name: "Java",
    },
    measured: 82,
    self: 70,
    gap: -12,
    flag: "MATCH",
  },
  {
    skill: {
      id: "61000000-0000-0000-0000-000000000002",
      code: "SQL",
      name: "SQL",
    },
    measured: 60,
    self: 90,
    gap: 30,
    flag: "OVER",
  },
  {
    skill: {
      id: "61000000-0000-0000-0000-000000000003",
      code: "GIT",
      name: "Git",
    },
    measured: 60,
    self: 20,
    gap: -40,
    flag: "UNDER",
  },
  {
    skill: {
      id: "61000000-0000-0000-0000-000000000004",
      code: "REACTJS",
      name: "ReactJS",
    },
    measured: null,
    self: 50,
    gap: null,
    flag: null,
  },
  {
    skill: {
      id: "61000000-0000-0000-0000-000000000005",
      code: "TESTING",
      name: "Kiểm thử phần mềm",
    },
    measured: 0,
    self: 0,
    gap: 0,
    flag: "MATCH",
  },
  {
    skill: {
      id: "61000000-0000-0000-0000-000000000006",
      code: "DOCKER",
      name: "Docker",
    },
    measured: 45,
    self: 60,
    gap: 15,
    flag: "MATCH",
  },
  {
    skill: {
      id: "61000000-0000-0000-0000-000000000007",
      code: "SPRING_BOOT",
      name: "Spring Boot",
    },
    measured: 80,
    self: 100,
    gap: 20,
    flag: "OVER",
  },
  {
    skill: {
      id: "61000000-0000-0000-0000-000000000008",
      code: "AGILE",
      name: "Agile/Scrum",
    },
    measured: 30,
    self: 0,
    gap: -30,
    flag: "UNDER",
  },
  {
    skill: {
      id: "61000000-0000-0000-0000-000000000009",
      code: "HTML_CSS",
      name: "HTML/CSS",
    },
    measured: 55.5,
    self: 82.5,
    gap: 27,
    flag: "OVER",
  },
];

export interface SkillComparisonFixtureOptions {
  mode?: "data" | "empty" | "unavailable";
}

/** Đăng ký API giả cho màn so sánh tự đánh giá với kết quả đo, ghi lại số lượt gọi GET /me/skill-comparison. */
export async function skillComparisonFixtures(
  page: Page,
  options?: SkillComparisonFixtureOptions,
) {
  const { mode = "data" } = options ?? {};

  await signIn(page);
  await apiFixtures(page);

  let calls = 0;
  let recovered = false;

  await page.route("**/api/v1/**", async (route) => {
    const request = route.request();
    const method = request.method();
    const path = new URL(request.url()).pathname;
    const isComparisonPath = path.endsWith("/me/skill-comparison");

    if (!isComparisonPath) {
      return route.fallback();
    }

    if (method === "OPTIONS") {
      return route.fulfill({ status: 204, headers: skillComparisonCors });
    }

    if (method === "GET") {
      calls += 1;
      if (mode === "unavailable" && !recovered) {
        return route.fulfill({
          status: 503,
          headers: skillComparisonCors,
          json: unavailableError,
        });
      }
      if (mode === "empty") {
        return route.fulfill({
          headers: skillComparisonCors,
          json: [] satisfies SkillComparisonItem[],
        });
      }
      return route.fulfill({
        headers: skillComparisonCors,
        json: skillComparisonItems,
      });
    }

    return route.fallback();
  });

  return {
    get calls() {
      return calls;
    },
    recover() {
      recovered = true;
    },
  };
}
