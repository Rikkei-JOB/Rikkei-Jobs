"use client";

import { useCallback, useMemo } from "react";
import { usePathname, useRouter, useSearchParams } from "next/navigation";
import type { UpskillingEnrollmentStatus, UpskillingFilters } from "@/interface/upskilling";

const STATUSES: readonly UpskillingEnrollmentStatus[] = ["ENROLLED", "IN_PROGRESS", "COMPLETED"];
const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const MAX_PAGE = 2147483647;

function parsePage(raw: string | null): number {
  if (raw === null || !/^\d+$/.test(raw)) return 1;
  const n = Number(raw);
  return Number.isSafeInteger(n) && n >= 1 && n <= MAX_PAGE ? n : 1;
}

/** Bộ lọc, trang và ứng viên đang chọn của màn "Đào tạo bổ sung", giữ trong URL. */
export function useUpskillingFilters() {
  const router = useRouter();
  const pathname = usePathname();
  const params = useSearchParams();
  const search = params.toString();

  const { filters, page, candidateId } = useMemo(() => {
    const sp = new URLSearchParams(search);
    const text = (key: string) => sp.get(key)?.trim() || undefined;
    const status = sp.get("status");
    const skillId = text("skillId");
    const candidate = sp.get("candidate");
    const f: UpskillingFilters = {
      courseName: text("courseName"),
      classCode: text("classCode"),
      status: STATUSES.includes(status as UpskillingEnrollmentStatus)
        ? (status as UpskillingEnrollmentStatus)
        : undefined,
      skillId,
    };
    return {
      filters: f,
      page: parsePage(sp.get("page")),
      candidateId: candidate && UUID_RE.test(candidate) ? candidate : null,
    };
  }, [search]);

  const replace = useCallback(
    (mutate: (sp: URLSearchParams) => void) => {
      const sp = new URLSearchParams(search);
      mutate(sp);
      const qs = sp.toString();
      router.replace(qs ? `${pathname}?${qs}` : pathname, { scroll: false });
    },
    [router, pathname, search],
  );

  const setFilters = useCallback(
    (partial: Partial<UpskillingFilters>) =>
      replace((sp) => {
        for (const [key, value] of Object.entries(partial)) {
          const v = typeof value === "string" ? value.trim() : "";
          if (v) sp.set(key, v);
          else sp.delete(key);
        }
        sp.delete("page");
        sp.delete("candidate");
      }),
    [replace],
  );

  const setPage = useCallback(
    (n: number) =>
      replace((sp) => {
        if (Number.isInteger(n) && n > 1) sp.set("page", String(n));
        else sp.delete("page");
      }),
    [replace],
  );

  const selectCandidate = useCallback(
    (id: string | null) =>
      replace((sp) => {
        if (id) sp.set("candidate", id);
        else sp.delete("candidate");
      }),
    [replace],
  );

  return { filters, page, candidateId, setFilters, setPage, selectCandidate };
}
