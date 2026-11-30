"use client";

import Link from "next/link";
import { useParams } from "next/navigation";
import * as React from "react";
import { CandidateCardItem } from "@/app/components/sourcing/candidate-card";
import { InviteDialog } from "@/app/components/sourcing/invite-dialog";
import { Alert } from "@/app/components/ui/alert";
import { Button } from "@/app/components/ui/button";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/app/components/ui/tabs";
import { useJobCandidates, useJobShortlist, useInviteCandidate, useToggleShortlist } from "@/hooks/use-job-candidates";
import { useJob } from "@/hooks/use-my-jobs";
import { useSkillCatalog } from "@/hooks/use-skill-catalog";
import type { CandidateCard } from "@/interface/sourcing";
import { getErrorMessage } from "@/services/api";
import { sourcingService } from "@/services/sourcing.service";

export default function JobCandidatesPage() {
  const params = useParams<{ id: string }>();
  const jobId = params.id;

  const [minScore, setMinScore] = React.useState(50);
  const [skillIds, setSkillIds] = React.useState<string[]>([]);
  const [inviting, setInviting] = React.useState<CandidateCard | null>(null);
  const [feedback, setFeedback] = React.useState<string | null>(null);
  const [tab, setTab] = React.useState("suggested");

  const job = useJob(jobId);
  const skills = useSkillCatalog();
  const search = useJobCandidates(jobId, { minScore, skillIds, page: 1 }, tab === "suggested");
  const shortlist = useJobShortlist(jobId, 1, tab === "shortlist");
  const toggleShortlist = useToggleShortlist(jobId);
  const invite = useInviteCandidate(jobId);

  const [stats, setStats] = React.useState<{ invited: number; applied: number } | null>(null);
  React.useEffect(() => {
    const controller = new AbortController();
    sourcingService
      .applicationStats(controller.signal)
      .then((data) => {
        const row = data.items.find((item) => item.jobId === jobId);
        // Số của chính HR này. Nhìn thấy tỉ lệ là đủ để tự điều chỉnh, không cần hệ thống trừng phạt.
        if (row) setStats({ invited: row.invitedCount, applied: row.appliedFromInviteCount });
      })
      .catch(() => undefined);
    return () => controller.abort();
  }, [jobId]);

  const current = tab === "suggested" ? search.data : shortlist.data;
  const items = current?.items ?? [];

  async function onToggleShortlist(candidate: CandidateCard) {
    setFeedback(null);
    try {
      await toggleShortlist.mutateAsync({ candidateId: candidate.userId, shortlisted: candidate.shortlisted });
    } catch (cause) {
      setFeedback(getErrorMessage(cause));
    }
  }

  return (
    <div className="hr-page">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="min-w-0">
          <Button render={<Link href={`/hr/jobs/${jobId}`} />} variant="ghost" size="sm" nativeButton={false}>
            ‹ Quay lại JD
          </Button>
          <h1 className="mt-1 text-xl font-bold break-words">{job.data?.title ?? "Tìm ứng viên"}</h1>
          <p className="text-xs text-muted-foreground">
            Chỉ hiện ứng viên đã công khai hồ sơ. Không có email hay số điện thoại ở màn này.
          </p>
        </div>
        {stats ? (
          <p className="text-xs text-muted-foreground">
            Đã mời {stats.invited} · Được ứng tuyển {stats.applied}
          </p>
        ) : null}
      </div>

      {feedback ? (
        <Alert variant="destructive" className="mt-4">
          {feedback}
        </Alert>
      ) : null}

      <Tabs value={tab} onValueChange={setTab} className="mt-4">
        <TabsList>
          <TabsTrigger value="suggested">Gợi ý{search.data ? ` (${search.data.total})` : ""}</TabsTrigger>
          <TabsTrigger value="shortlist">Quan tâm{shortlist.data ? ` (${shortlist.data.total})` : ""}</TabsTrigger>
        </TabsList>

        {tab === "suggested" ? (
          <div className="flex flex-wrap items-start gap-4 rounded-xl border bg-background p-4">
            <label className="flex items-center gap-2 py-1 text-sm" htmlFor="min-score">
              Điểm khớp tối thiểu
              <input
                id="min-score"
                data-testid="min-score"
                type="number"
                min={0}
                max={100}
                value={minScore}
                onChange={(event) => setMinScore(Number(event.target.value))}
                className="w-20 rounded-md border px-2 py-1 text-sm"
              />
            </label>
            <label className="flex items-start gap-2 text-sm" htmlFor="skill-filter">
              Kỹ năng
              <select
                id="skill-filter"
                multiple
                value={skillIds}
                onChange={(event) =>
                  setSkillIds(Array.from(event.target.selectedOptions, (option) => option.value))
                }
                size={4}
                className="min-w-40 rounded-md border px-2 py-1 text-sm"
              >
                {(skills.data ?? []).map((skill) => (
                  <option key={skill.id} value={skill.id}>
                    {skill.name}
                  </option>
                ))}
              </select>
            </label>
          </div>
        ) : null}

        <TabsContent value={tab} className="mt-4 space-y-3">
          {current?.noSkills ? (
            <div className="rounded-xl border bg-background p-6 text-center">
              <p className="font-medium">JD chưa có kỹ năng bắt buộc</p>
              <p className="mt-1 text-xs text-muted-foreground">
                Mọi ứng viên sẽ đều 0% cho tới khi JD có kỹ năng để so.
              </p>
              <Link
                href={`/hr/jobs/${jobId}`}
                className="mt-3 inline-flex items-center rounded-lg bg-primary px-4 py-2 text-sm font-semibold text-primary-foreground"
              >
                Thêm kỹ năng cho JD
              </Link>
            </div>
          ) : null}

          {current?.truncated ? (
            <Alert>Có quá nhiều ứng viên công khai để xếp hạng hết. Thu hẹp bộ lọc kỹ năng để kết quả chính xác hơn.</Alert>
          ) : null}

          {!current?.noSkills && items.length === 0 ? (
            <p className="rounded-xl border bg-background p-6 text-center text-sm text-muted-foreground">
              {tab === "shortlist" ? "Chưa có ứng viên nào trong danh sách quan tâm." : "Chưa tìm thấy ứng viên phù hợp."}
            </p>
          ) : null}

          {items.map((candidate) => (
            <CandidateCardItem
              key={candidate.userId}
              candidate={candidate}
              busy={toggleShortlist.isPending || invite.isPending}
              onToggleShortlist={() => void onToggleShortlist(candidate)}
              onInvite={() => setInviting(candidate)}
            />
          ))}
        </TabsContent>
      </Tabs>

      {inviting ? (
        <InviteDialog
          candidateName={inviting.fullName ?? "ứng viên"}
          jobTitle={job.data?.title ?? ""}
          onSend={(message) => invite.mutateAsync({ candidateId: inviting.userId, message })}
          onClose={() => setInviting(null)}
        />
      ) : null}
    </div>
  );
}
