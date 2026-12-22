export const env = {
  apiUrl: process.env.NEXT_PUBLIC_API_URL ?? "http://localhost:8080/api/v1",
  lmsLoginUrl: process.env.NEXT_PUBLIC_LMS_LOGIN_URL ?? "",
  lmsPortal: process.env.NEXT_PUBLIC_LMS_MOCK === "portal",
  lmsMockEnabled: ["true", "protected"].includes(process.env.NEXT_PUBLIC_LMS_MOCK ?? ""),
  lmsMockProtected: process.env.NEXT_PUBLIC_LMS_MOCK === "protected",
};
