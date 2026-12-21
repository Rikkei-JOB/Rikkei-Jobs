"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { WifiOff } from "lucide-react";
import { api, ApiError } from "@/services/api";
import { isProxyUnavailable, useApiConnection } from "@/hooks/use-api-connection";

const RETRY_MS = 5000;

/**
 * NT-09: thanh thông báo khi mất kết nối API (máy chủ không phản hồi) hoặc trình duyệt mất mạng.
 * Trong lúc mất kết nối, cứ 5 giây thử gọi một API công khai nhẹ. Khi kết nối lại, chỉ tải lại truy vấn bị lỗi kết nối.
 * Dữ liệu người dùng đang nhập trên trang không bị đụng tới.
 */
export function ApiConnectionBanner() {
  const unreachable = useApiConnection((s) => s.unreachable);
  const [browserOffline, setBrowserOffline] = useState(false);
  const [checking, setChecking] = useState(false);
  const queryClient = useQueryClient();
  const wasDown = useRef(false);

  useEffect(() => {
    const update = () => setBrowserOffline(!navigator.onLine);
    update();
    window.addEventListener("online", update);
    window.addEventListener("offline", update);
    return () => {
      window.removeEventListener("online", update);
      window.removeEventListener("offline", update);
    };
  }, []);

  const probe = useCallback(async () => {
    setChecking(true);
    try {
      // Kết quả không quan trọng: interceptor của api tự đánh dấu đã kết nối lại khi có response.
      await api.get("/public/jobs", { params: { page: 1, size: 1 }, timeout: 8000 });
    } catch {
      // Vẫn mất kết nối hoặc lỗi khác: interceptor đã cập nhật trạng thái.
    } finally {
      setChecking(false);
    }
  }, []);

  const down = unreachable || browserOffline;

  useEffect(() => {
    if (!down) {
      if (wasDown.current) {
        wasDown.current = false;
        // Tải lại cả bảng sẽ ghi đè các trang vừa được ghép vào bộ nhớ đệm.
        void queryClient.refetchQueries({
          type: "active",
          fetchStatus: "idle",
          predicate: ({ state: { error } }) =>
            error instanceof ApiError && (error.status === 0 || isProxyUnavailable(error.status)),
        });
      }
      return;
    }
    wasDown.current = true;
    if (browserOffline) {
      return;
    }
    const timer = window.setInterval(() => void probe(), RETRY_MS);
    return () => window.clearInterval(timer);
  }, [down, browserOffline, probe, queryClient]);

  if (!down) {
    return null;
  }

  return (
    <div
      role="alert"
      data-testid="api-connection-banner"
      className="fixed inset-x-0 bottom-0 z-[100] border-t border-[#FDE68A] bg-[#FFFBEB] px-4 py-3 text-[#92400E] shadow-lg sm:bottom-4 sm:left-1/2 sm:right-auto sm:w-[min(36rem,calc(100%-2rem))] sm:-translate-x-1/2 sm:rounded-xl sm:border"
    >
      <div className="flex items-start gap-3">
        <WifiOff className="mt-0.5 size-5 shrink-0" aria-hidden="true" />
        <div className="min-w-0 flex-1 text-sm leading-relaxed">
          <p className="font-semibold">{browserOffline ? "Thiết bị đang mất mạng" : "Mất kết nối tới máy chủ"}</p>
          <p>
            {browserOffline
              ? "Kiểm tra Wi-Fi hoặc dữ liệu di động. Trang sẽ tự cập nhật khi có mạng trở lại."
              : "Thao tác vừa rồi có thể chưa được lưu. Hệ thống đang tự thử kết nối lại mỗi 5 giây."}
          </p>
        </div>
        {browserOffline ? null : (
          <button
            type="button"
            onClick={() => void probe()}
            disabled={checking}
            className="min-h-11 shrink-0 rounded-lg border border-[#F59E0B]/50 bg-white px-3 text-sm font-semibold text-[#92400E] hover:bg-[#FEF3C7] disabled:opacity-60"
          >
            {checking ? "Đang thử…" : "Thử lại"}
          </button>
        )}
      </div>
    </div>
  );
}
