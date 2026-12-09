"use client";

import * as React from "react";
import Link from "next/link";
import { ArrowLeft } from "lucide-react";
import { useAuthStore } from "@/hooks/use-auth-store";
import { ROLE_HOME } from "@/config/roles";
import { SkillProfile } from "@/app/components/skills/skill-profile";
import { MentorEvaluations } from "@/app/components/evaluations/mentor-evaluations";
import { Portfolio } from "@/app/components/profile/portfolio";
import { IocInternships } from "@/app/components/profile/ioc-internships";

/**
 * Xem hồ sơ kỹ năng của một ứng viên (chỉ đọc, HS-01).
 */
export default function CandidateProfilePage({
  params,
}: {
  params: Promise<{ userId: string }>;
}) {
  const { userId } = React.use(params);
  const user = useAuthStore((s) => s.user);
  if (!user) return null;

  return (
    <div className="ptit-page max-w-6xl">
      <Link
        href={ROLE_HOME[user.role] ?? "/"}
        className="inline-flex w-fit items-center gap-1.5 text-sm font-semibold text-primary hover:underline"
      >
        <ArrowLeft className="size-4" aria-hidden="true" />
        <span>Quay lại trang chủ</span>
      </Link>
      <SkillProfile userId={userId} readOnly={true} />
      <MentorEvaluations userId={userId} />
      <IocInternships key={userId} userId={userId} />
      <Portfolio userId={userId} />
    </div>
  );
}
