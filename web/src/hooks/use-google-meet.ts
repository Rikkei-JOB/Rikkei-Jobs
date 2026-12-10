"use client";
import { useQuery } from "@tanstack/react-query";
import { useAuthStore } from "@/hooks/use-auth-store";
import { googleMeetService } from "@/services/google-meet.service";
export function useGoogleSettings() {
  const user = useAuthStore(s => s.user);
  return useQuery({ queryKey: ["google-oauth-settings", user?.id], queryFn: googleMeetService.settings,
    enabled: user?.role === "ADMIN", retry: false });
}
export function useCompanyGoogleConnection() {
  const user = useAuthStore(s => s.user);
  return useQuery({ queryKey: ["company-google", user?.id, user?.companyId], queryFn: googleMeetService.connection,
    enabled: user?.role === "HR" && Boolean(user.companyId), retry: false });
}
