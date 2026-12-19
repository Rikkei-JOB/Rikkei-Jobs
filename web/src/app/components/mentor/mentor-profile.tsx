import { WorkProfilePage } from "@/app/components/work-profile/work-profile";

export function MentorProfilePage() {
  return <WorkProfilePage role={{
    roleLabel: "Mentor",
    badge: "Mentor hội đồng chuyên môn",
    suggestions: "skills",
    bioPlaceholder: "Kinh nghiệm, dự án tiêu biểu, phong cách hướng dẫn thực tập…",
    stats: [],
  }} />;
}
