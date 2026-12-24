"use client";

import * as React from "react";

/**
 * Trả về `value` sau khi nó đứng yên đủ `delay` ms (NT-16: ô tìm 300ms). Gõ liên tục thì chỉ giá trị cuối được dùng,
 * nên request chỉ đi khi người dùng ngừng gõ; React Query huỷ request cũ (AbortSignal) khi khoá truy vấn đổi.
 */
export function useDebouncedValue<T>(value: T, delay = 300): T {
  const [debounced, setDebounced] = React.useState(value);
  React.useEffect(() => {
    const timer = window.setTimeout(() => setDebounced(value), delay);
    return () => window.clearTimeout(timer);
  }, [value, delay]);
  return debounced;
}
