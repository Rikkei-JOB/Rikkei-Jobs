/** Rebuild a local HR return URL from allowed paths and query fields. */
export function hrListReturnUrl(value: string | null) {
  const fallback = "/hr/recruitment";
  if (!value || !value.startsWith("/hr/recruitment") || value.includes("#") || value.includes("\\")) return fallback;
  const url = new URL(value, "https://internal.invalid");
  const isJob = /^\/hr\/recruitment\/jobs\/[0-9a-f-]{36}$/i.test(url.pathname);
  if (url.origin !== "https://internal.invalid" || (url.pathname !== fallback && !isJob)) return fallback;
  const query = new URLSearchParams();
  const allowed = isJob ? ["status", "page", "q", "jdStatus", "jdPage", "jdQ", "view", "minScore", "maxScore", "matchState"] : ["jobId", "status", "page", "q"];
  for (const [key, field] of url.searchParams) if (allowed.includes(key) && field) query.set(key, field);
  return `${url.pathname}${query.size ? `?${query}` : ""}`;
}
