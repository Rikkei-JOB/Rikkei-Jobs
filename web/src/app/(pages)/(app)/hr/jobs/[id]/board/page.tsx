import { Suspense } from "react";
import { RecruitmentBoardView } from "@/app/components/recruitment-board/recruitment-board";
export default async function Page({params}: {params: Promise<{id:string}>}) {const {id}=await params;return <Suspense fallback={<p>Đang tải bảng…</p>}><RecruitmentBoardView jobId={id} role="HR"/></Suspense>;}
