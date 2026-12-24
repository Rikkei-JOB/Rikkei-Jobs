import { useEffect, useState } from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useAuthStore } from "@/hooks/use-auth-store";
import { candidateProfileService } from "@/services/candidate-profile.service";
import { qualificationService } from "@/services/profile-qualifications.service";

export interface AvatarData {
  fileUrl: string | null;
  blob: Blob | null;
  loadFailed: boolean;
}

/** Khoá cache ảnh đại diện theo người dùng; cache chỉ giữ Blob, không giữ chuỗi blob:. */
export const avatarQueryKey = (userId: string | null | undefined) => ["profile", "avatar", userId ?? null] as const;

export function useMyAvatar(): { src: string | null; fileUrl: string | null; isError: boolean; reload: () => void } {
  const hasHydrated = useAuthStore((s) => s.hasHydrated);
  const token = useAuthStore((s) => s.token);
  const user = useAuthStore((s) => s.user);

  const query = useQuery<AvatarData>({
    queryKey: avatarQueryKey(user?.id),
    enabled: hasHydrated && user?.role === "CANDIDATE" && Boolean(token),
    retry: false,
    staleTime: 5 * 60_000,
    queryFn: async () => {
      const profile = await candidateProfileService.getOwn();
      const fileUrl = profile.avatarUrl;
      if (!fileUrl) return { fileUrl: null, blob: null, loadFailed: false };
      try {
        const blob = await qualificationService.readFile(fileUrl);
        return { fileUrl, blob, loadFailed: false };
      } catch {
        // Không ném lỗi để nút xoá ảnh vẫn dùng được khi không đọc được tệp.
        return { fileUrl, blob: null, loadFailed: true };
      }
    },
  });

  const data = query.data;
  const blob = data?.blob ?? null;
  const [objectUrl, setObjectUrl] = useState<{ blob: Blob; url: string } | null>(null);

  // Mỗi instance tự tạo và thu hồi object URL của riêng mình.
  useEffect(() => {
    if (!blob) return;
    const url = URL.createObjectURL(blob);
    // Object URL là tài nguyên ngoài React, chỉ tạo được trong effect (để cleanup thu hồi đúng và an toàn với StrictMode).
    // eslint-disable-next-line react-hooks/set-state-in-effect
    setObjectUrl({ blob, url });
    return () => {
      URL.revokeObjectURL(url);
    };
  }, [blob]);

  // Chỉ dùng URL khi nó thuộc đúng blob hiện tại; tránh trả URL đã bị thu hồi.
  const src = blob && objectUrl?.blob === blob ? objectUrl.url : null;

  return {
    src,
    fileUrl: data?.fileUrl ?? null,
    isError: query.isError || data?.loadFailed === true,
    reload: () => void query.refetch(),
  };
}

/** Ghi thẳng kết quả mới vào cache sau khi tải lên hoặc xoá ảnh. */
export function useSetMyAvatar(): (data: AvatarData) => Promise<void> {
  const queryClient = useQueryClient();
  const userId = useAuthStore((s) => s.user?.id);
  return async (data) => {
    const queryKey = avatarQueryKey(userId);
    // Huỷ query đang chạy để kết quả cũ không ghi đè dữ liệu vừa lưu.
    await queryClient.cancelQueries({ queryKey });
    queryClient.setQueryData<AvatarData>(queryKey, data);
  };
}
