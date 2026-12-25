"use client";

import { env } from "@/config/env";
import { useRouter } from "next/navigation";
import { useQueryClient } from "@tanstack/react-query";
import { useAuthStore } from "@/hooks/use-auth-store";

/** Đăng xuất: xoá phiên và cache truy vấn để người đăng nhập sau không thấy dữ liệu của người trước. */
export function useLogout(): () => void {
  const router = useRouter();
  const queryClient = useQueryClient();
  return () => {
    const { token, clear } = useAuthStore.getState();
    if (token) {
      void fetch(env.apiUrl + "/auth/logout", {
        method: "POST", credentials: "include", headers: { Authorization: "Bearer " + token }, keepalive: true,
      }).catch(() => undefined);
    }
    clear();
    queryClient.clear();
    router.replace("/login");
  };
}
