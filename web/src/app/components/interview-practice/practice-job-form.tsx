"use client";

import * as React from "react";
import { MessageSquareText } from "lucide-react";
import { Alert } from "@/app/components/ui/alert";
import { Button } from "@/app/components/ui/button";
import { Label } from "@/app/components/ui/label";
import { SelectMenu, type SelectOption } from "@/app/components/ui/select-menu";
import { PRIMARY_CTA } from "@/app/components/profile/display";
import { getErrorMessage } from "@/services/api";
import { EMPTY_FILTERS, jobBoardService } from "@/services/job-board.service";

/** Chọn JD rồi bắt đầu luyện: dùng ở trang Luyện phỏng vấn (AI-03) và trợ lý AI (AI-04). */
export function PracticeJobForm({ pending, error, onStart }: { pending: boolean; error: unknown; onStart: (jobId: string) => void }) {
  const [jobs, setJobs] = React.useState<SelectOption[]>([]);
  const [jobsError, setJobsError] = React.useState(false);
  const [jobId, setJobId] = React.useState("");

  React.useEffect(() => {
    let ignore = false;
    jobBoardService.search({ ...EMPTY_FILTERS, sort: "match" }, 1, 50, []).then(page => {
      if (!ignore) setJobs(page.items.map(j => ({ value: j.id, label: `${j.title} · ${j.company.name}` })));
    }).catch(() => { if (!ignore) setJobsError(true); });
    return () => { ignore = true; };
  }, []);

  return <>
    <div className="space-y-1.5">
      <Label htmlFor="practice-job">Tin tuyển dụng</Label>
      <SelectMenu id="practice-job" value={jobId} onValueChange={setJobId} disabled={pending}
        options={[{ value: "", label: jobs.length ? "Chọn tin tuyển dụng" : "Đang tải tin tuyển dụng…" }, ...jobs]} />
      {jobsError && <p className="text-sm text-[#B91C1C]">Không tải được danh sách tin tuyển dụng, vui lòng tải lại trang.</p>}
    </div>
    {Boolean(error) && <Alert variant="destructive">{getErrorMessage(error, "Không tạo được câu hỏi. Vui lòng thử lại.")}</Alert>}
    <Button className={PRIMARY_CTA} disabled={!jobId || pending} onClick={() => onStart(jobId)}>
      <MessageSquareText aria-hidden="true" />{pending ? "AI đang soạn câu hỏi…" : "Bắt đầu luyện"}
    </Button>
  </>;
}
