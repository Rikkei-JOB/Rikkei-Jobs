"use client";

import { useRef, useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useQuery } from "@tanstack/react-query";
import { Button, buttonVariants } from "@/app/components/ui/button";
import { useAuthStore } from "@/hooks/use-auth-store";
import { ApplyDialog } from "./apply-dialog";
import { clearApplicationCvReturn, useApplicationCvReturn } from "./application-cv-return";
import { rememberNextPath } from "@/helper/next-path";
import { activeApplicationsByJob } from "@/services/application.service";

export function ApplyButton({ jobId, acceptingApplications, jobTitle, companyName, className = "", mobile = false, loginReturnTo }: {
  jobId: string; acceptingApplications: boolean; jobTitle?: string; companyName?: string; className?: string; mobile?: boolean;
  loginReturnTo?: string;
}) {
  const [manuallyOpened, setOpen] = useState(false);
  const triggerRef = useRef<HTMLButtonElement>(null);
  const user = useAuthStore(s => s.user);
  const token = useAuthStore(s => s.token);
  const hydrated = useAuthStore(s => s.hasHydrated);
  const router = useRouter();
  const source = mobile ? "mobile" : "job";
  const cvReturn = useApplicationCvReturn(jobId, source);
  const candidate = hydrated && user?.role === "CANDIDATE" && !user.mustChangePassword;
  const applications = useQuery({
    queryKey: ["candidate-applications", user?.id, token, "active-by-job"],
    queryFn: ({ signal }) => activeApplicationsByJob(signal),
    enabled: candidate,
    staleTime: 30_000,
    retry: false,
  });
  const existing = applications.data?.get(jobId);
  const canApply = candidate && acceptingApplications && !applications.isLoading;
  const open = canApply && (manuallyOpened || Boolean(cvReturn));
  function changeOpen(value: boolean) {
    if (!value && cvReturn) clearApplicationCvReturn(cvReturn);
    setOpen(value);
  }
  const buttonClass = `career-primary h-11 px-5 ${className}`;
  if (hydrated && !user) return <Button render={<Link href="/login" onNavigate={() =>
    rememberNextPath(loginReturnTo ?? `/jobs/${encodeURIComponent(jobId)}`)} />} nativeButton={false}
    className={buttonClass}>Đăng nhập để ứng tuyển</Button>;
  if (candidate && existing) return <Link href={`/candidate/applications/${existing.id}`}
    className={buttonVariants({ className: buttonClass })}>Xem đơn đã nộp</Link>;
  return <>
    <Button ref={triggerRef} data-application-open={open ? "" : undefined} aria-haspopup="dialog" aria-expanded={open}
      disabled={!canApply}
      onClick={() => setOpen(true)} className={buttonClass}>{acceptingApplications ? "Ứng tuyển" : "Đã đóng nhận hồ sơ"}</Button>
    <ApplyDialog jobId={jobId} jobTitle={jobTitle} companyName={companyName} returnFocus={triggerRef}
      source={source} cvReturn={cvReturn} open={open} onOpenChange={changeOpen}
      onApplied={a => { changeOpen(false); router.push(`/candidate/applications/${a.id}`); }} />
  </>;
}
