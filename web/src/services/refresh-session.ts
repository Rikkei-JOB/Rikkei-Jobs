import { env } from "@/config/env";
import { useAuthStore } from "@/hooks/use-auth-store";

// Only a generation marker is shared between tabs. Both credentials stay HttpOnly.
const KEY = "rikkei-jobs-refresh";
const pending = new Map<string, Promise<number>>();

export function generation(): string | null {
  if (typeof window === "undefined") return null;
  try { return localStorage.getItem(KEY); } catch { return null; }
}

export function refreshSession(ref: string, before: string | null): Promise<number> {
  if (!ref.startsWith("web-") || useAuthStore.getState().token !== ref) return Promise.resolve(401);
  const running = pending.get(ref);
  if (running) return running;

  const rotate = async () => {
    if (useAuthStore.getState().token !== ref) return 401;
    const current = generation();
    // Another request or tab already replaced the cookie while we waited.
    if (current !== before && current?.startsWith(ref + ":")) return 200;
    const response = await fetch(env.apiUrl + "/auth/refresh", {
      method: "POST", credentials: "include", cache: "no-store",
      headers: { Authorization: "Bearer " + ref },
      signal: AbortSignal.timeout(15000),
    });
    if (!response.ok) return response.status;
    if ((await response.json()).accessToken !== ref || useAuthStore.getState().token !== ref) return 401;
    try { localStorage.setItem(KEY, ref + ":" + crypto.randomUUID()); } catch { /* storage disabled */ }
    return 200;
  };
  const job = (navigator.locks ? navigator.locks.request("refresh:" + ref, rotate) : rotate())
    .catch(() => 0)
    .finally(() => pending.delete(ref));
  pending.set(ref, job);
  return job;
}
