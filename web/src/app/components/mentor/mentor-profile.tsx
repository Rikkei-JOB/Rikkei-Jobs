"use client";

import { useMemo } from "react";
import { WorkProfilePage } from "@/app/components/work-profile/work-profile";
import { useMentorRounds } from "@/hooks/use-mentor-rounds";

/** Hồ sơ Mentor: trang hồ sơ nghề nghiệp chung, số liệu lấy từ các vòng phỏng vấn được mời. */
export function MentorProfilePage() {
  const rounds = useMentorRounds();
  const stats = useMemo(() => {
    if (!rounds.data) return { total: null, evaluated: null, passed: null };
    const items = rounds.data.items;
    return {
      total: items.length,
      evaluated: items.filter(item => item.round.result !== "PENDING").length,
      passed: items.filter(item => item.round.result === "PASS").length,
    };
  }, [rounds.data]);

  return <WorkProfilePage role={{
    roleLabel: "Mentor",
    badge: "Mentor hội đồng chuyên môn",
    suggestions: "skills",
    bioPlaceholder: "Kinh nghiệm, dự án tiêu biểu, phong cách đánh giá phỏng vấn…",
    stats: [
      { label: "Vòng được mời", value: stats.total },
      { label: "Đã đánh giá", value: stats.evaluated },
      { label: "Vòng đạt", value: stats.passed },
    ],
  }} />;
}
