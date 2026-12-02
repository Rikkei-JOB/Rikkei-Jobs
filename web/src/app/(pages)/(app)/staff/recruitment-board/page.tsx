import { Suspense } from "react";
import { StaffRecruitmentBoard } from "@/app/components/recruitment-board/staff-recruitment-board";
export default function Page(){return <Suspense fallback={<p>Đang tải bảng…</p>}><StaffRecruitmentBoard/></Suspense>;}
