"use client";

import { useEffect } from "react";

const MESSAGE = "Bạn còn thay đổi chưa lưu. Rời trang và bỏ các thay đổi này?";

/** Cảnh báo khi còn thay đổi chưa lưu: tải lại hoặc đóng tab, bấm liên kết trong ứng dụng, nút Back của trình duyệt. */
export function useUnsavedWarning(unsaved: boolean) {
  useEffect(() => {
    if (!unsaved) return;
    const onBeforeUnload = (event: BeforeUnloadEvent) => event.preventDefault();

    const onClick = (event: MouseEvent) => {
      if (event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
      const link = event.target instanceof Element ? event.target.closest("a[href]") : null;
      if (!(link instanceof HTMLAnchorElement) || link.target === "_blank") return;
      // Liên kết neo trong trang và liên kết ngoài (đã có beforeunload) không cần hỏi ở đây.
      if (link.origin !== window.location.origin || link.pathname === window.location.pathname) return;
      if (window.confirm(MESSAGE)) return;
      event.preventDefault();
      event.stopPropagation();
    };

    // Back/Forward: App Router đổi trang ngay trong popstate nên phải chặn sớm hơn, ở sự kiện navigate.
    // shortcut: trình duyệt chưa có Navigation API thì Back không cảnh báo; bỏ ghi chú này khi không còn hỗ trợ bản cũ.
    const navigation = "navigation" in window ? window.navigation : undefined;
    const onNavigate = (event: NavigateEvent) => {
      if (event.navigationType !== "traverse" || !event.cancelable || event.hashChange) return;
      if (!window.confirm(MESSAGE)) event.preventDefault();
    };

    window.addEventListener("beforeunload", onBeforeUnload);
    navigation?.addEventListener("navigate", onNavigate);
    document.addEventListener("click", onClick, true);
    return () => {
      window.removeEventListener("beforeunload", onBeforeUnload);
      navigation?.removeEventListener("navigate", onNavigate);
      document.removeEventListener("click", onClick, true);
    };
  }, [unsaved]);
}
