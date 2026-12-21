import { create } from "zustand";
import { persist } from "zustand/middleware";
import type { User } from "@/interface/auth";

// Older browser fixtures seed opaque labels. Never restore a JWT from browser storage.
const fixtures = process.env.NODE_ENV === "development" && process.env.NEXT_PUBLIC_PLAYWRIGHT_FIXTURES === "1";
type StoredSession = { reference?: string | null; token?: string | null; user?: User | null };
export function storedReference(data?: StoredSession | null) {
  if (data?.reference?.match(/^web-[a-f0-9-]{36}$/)) return data.reference;
  return fixtures && data?.token && !data.token.includes(".") ? data.token : null;
}

interface AuthState {
  token: string | null;
  user: User | null;
  /** true sau khi đọc xong dữ liệu lưu trong localStorage; trước đó chưa biết đã đăng nhập hay chưa. */
  hasHydrated: boolean;
  setHasHydrated: (value: boolean) => void;
  setSession: (token: string, user: User) => void;
  setUser: (user: User) => void;
  setMustChangePassword: (value: boolean) => void;
  clear: () => void;
}

export const useAuthStore = create<AuthState>()(
  persist(
    (set) => ({
      token: null,
      user: null,
      hasHydrated: false,
      setHasHydrated: (value) => set({ hasHydrated: value }),
      setSession: (token, user) => set({ token, user }),
      setUser: (user) => set({ user }),
      setMustChangePassword: (value) =>
        set((state) => (state.user ? { user: { ...state.user, mustChangePassword: value } } : state)),
      clear: () => set({ token: null, user: null }),
    }),
    {
      name: "rikkei-jobs-auth",
      // The reference works only with the matching Secure HttpOnly cookie.
      // Direct HTTP development clients keep bearer tokens in memory only.
      version: fixtures ? 0 : 2,
      migrate: (): StoredSession => ({ reference: null, user: null }),
      partialize: (state): StoredSession => {
        if (state.token?.startsWith("web-")) return { reference: state.token, user: state.user };
        if (fixtures && state.token && !state.token.includes(".")) return { token: state.token, user: state.user };
        return { reference: null, user: null };
      },
      merge: (saved, state) => {
        const data = saved as StoredSession | undefined;
        const token = storedReference(data);
        return token && data?.user ? { ...state, token, user: data.user } : { ...state, token: null, user: null };
      },
      // Không đọc localStorage khi tạo store (server không có localStorage, sẽ lệch HTML giữa server và client).
      // AuthHydrator gọi rehydrate() sau khi trang đã mount.
      skipHydration: true,
      // Dùng tham số `state` (không dùng biến useAuthStore): với localStorage đồng bộ, callback này chạy
      // ngay trong lúc store đang được tạo, lúc đó useAuthStore chưa tồn tại.
      onRehydrateStorage: () => (state) => {
        state?.setHasHydrated(true);
      },
    },
  ),
);
