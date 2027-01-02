import { env } from "@/config/env"

const key = "rikkei-lms-demo-state"
const lifetime = 10 * 60_000

/** Only for the optional mock LMS. Never take a destination from a URL parameter. */
export function startPortal() {
  const url = new URL("/lms-demo/login", env.lmsLoginUrl || window.location.origin)
  const localRun = url.origin === window.location.origin &&
    /^jobs-[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}-g[1-9]\d{0,9}\.localhost$/.test(url.hostname)
  const loopback = localRun || ["localhost", "127.0.0.1"].includes(url.hostname)
  if (url.protocol !== "https:" && !(url.protocol === "http:" && loopback)) {
    throw new Error("Invalid LMS origin")
  }
  const state = Array.from(crypto.getRandomValues(new Uint8Array(16)), b => b.toString(16).padStart(2, "0")).join("")
  sessionStorage.setItem(key, JSON.stringify({ state, expires: Date.now() + lifetime }))
  url.searchParams.set("state", state)
  window.location.assign(url.href)
}

/** A fragment keeps the ticket out of HTTP paths and proxy access logs. */
export function takePortalTicket(): string | null {
  const result = new URLSearchParams(window.location.hash.slice(1))
  window.history.replaceState(window.history.state, "", window.location.pathname)
  try {
    const expected = JSON.parse(sessionStorage.getItem(key) ?? "null")
    if (!expected?.state || expected.state !== result.get("state") || !(expected.expires > Date.now())) return null
    sessionStorage.removeItem(key)
    const ticket = result.get("ticket")
    return ticket && /^[0-9a-f]{32}$/.test(ticket) ? ticket : null
  } catch {
    return null
  }
}
