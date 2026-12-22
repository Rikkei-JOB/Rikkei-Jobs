import { create } from "zustand";

/**
 * NT-09: trạng thái kết nối tới API. axios (services/api.ts) báo mất kết nối khi request không nhận được response
 * hoặc nhận 502/504 từ proxy (gateway/máy chủ không phản hồi), và báo đã kết nối lại khi có response bất kỳ.
 */
interface ApiConnectionState {
  /** true khi request gần nhất tới API không tới được máy chủ. */
  unreachable: boolean;
  /** Thời điểm (ms) bắt đầu mất kết nối, để hiển thị và để biết vừa kết nối lại. */
  since: number | null;
  markUnreachable: () => void;
  markReachable: () => void;
}

export const useApiConnection = create<ApiConnectionState>()((set, get) => ({
  unreachable: false,
  since: null,
  markUnreachable: () => {
    if (!get().unreachable) {
      set({ unreachable: true, since: Date.now() });
    }
  },
  markReachable: () => {
    if (get().unreachable) {
      set({ unreachable: false, since: null });
    }
  },
}));

/** Mã từ proxy đứng trước API: gateway hoặc service phía sau không trả lời. 503 do service tự trả (kèm mã lỗi) thì không tính. */
export function isProxyUnavailable(status: number) {
  return status === 502 || status === 504;
}
