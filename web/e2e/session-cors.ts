// Credentialed browser sessions need the actual Playwright origin, including its port.
export function sessionCors(baseURL: string | undefined) {
  if (!baseURL) throw new Error("Playwright baseURL is required for session fixtures");
  return {
    "Access-Control-Allow-Origin": new URL(baseURL).origin,
    "Access-Control-Allow-Credentials": "true",
    "Access-Control-Allow-Headers": "Authorization,Content-Type,X-Web-Session,Cache-Control,Pragma",
    "Access-Control-Allow-Methods": "GET,POST,OPTIONS",
  };
}
