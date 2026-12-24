"use client";

import Link from "next/link";
import { useParams } from "next/navigation";
import * as React from "react";
import { ChevronLeft, ChevronRight, Download, Search, X } from "lucide-react";
import { CandidateCardItem } from "@/app/components/sourcing/candidate-card";
import { InviteDialog } from "@/app/components/sourcing/invite-dialog";
import { SourcingContactDialog } from "@/app/components/contact/sourcing-contact-dialog";
import { useAuthStore } from "@/hooks/use-auth-store";
import { Alert } from "@/app/components/ui/alert";
import { Button } from "@/app/components/ui/button";
import { Input } from "@/app/components/ui/input";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/app/components/ui/tabs";
import { useDebouncedValue } from "@/hooks/use-debounced-value";
import { useJobCandidates, useJobShortlist, useInviteCandidate, useToggleShortlist } from "@/hooks/use-job-candidates";
import { useJob } from "@/hooks/use-my-jobs";
import { useSkillCatalog } from "@/hooks/use-skill-catalog";
import type { CandidateCard, CandidateSearchResult } from "@/interface/sourcing";
import { getErrorMessage } from "@/services/api";
import { sourcingService } from "@/services/sourcing.service";

const PAGE_SIZE = 20;
/** NT-16: chỉ gửi request khi người dùng ngừng gõ 300ms. */
const DEBOUNCE_MS = 300;

export default function JobCandidatesPage() {
  const params = useParams<{ id: string }>();
  const jobId = params.id;

  // Giá trị đang gõ (cập nhật theo từng phím) và giá trị đã "đứng yên" dùng để gọi API.
  const [queryInput, setQueryInput] = React.useState("");
  const [minScoreInput, setMinScoreInput] = React.useState("50");
  const [skillIds, setSkillIds] = React.useState<string[]>([]);
  const query = useDebouncedValue(queryInput.trim(), DEBOUNCE_MS);
  const minScoreText = useDebouncedValue(minScoreInput, DEBOUNCE_MS);
  const minScore = clampScore(minScoreText);

  // Đổi bộ lọc thì quay về trang 1: trang được gắn với "chữ ký" bộ lọc nên không cần effect đặt lại.
  const filterKey = `${query}|${minScore ?? ""}|${skillIds.join(",")}`;
  const [paging, setPaging] = React.useState({ key: filterKey, page: 1 });
  const page = paging.key === filterKey ? paging.page : 1;
  const [shortlistPage, setShortlistPage] = React.useState(1);

  const [inviting, setInviting] = React.useState<CandidateCard | null>(null);
  const [feedback, setFeedback] = React.useState<string | null>(null);
  const [exporting, setExporting] = React.useState(false);
  const [exportNote, setExportNote] = React.useState<string | null>(null);
  const [tab, setTab] = React.useState("suggested");
  const token = useAuthStore(state => state.token);
  const companyId = useAuthStore(state => state.user?.companyId);
  const contactContext = JSON.stringify([jobId, tab, queryInput, minScoreInput, skillIds, page, shortlistPage, token, companyId]);
  const [contactSelection, setContactSelection] = React.useState<{ candidate: CandidateCard; context: string } | null>(null);
  const contactTrigger = React.useRef<HTMLElement | null>(null);

  const job = useJob(jobId);
  const skills = useSkillCatalog();
  const search = useJobCandidates(jobId, { minScore, skillIds, q: query, page, size: PAGE_SIZE }, tab === "suggested");
  const shortlist = useJobShortlist(jobId, shortlistPage, tab === "shortlist");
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

  const active = tab === "suggested" ? search : shortlist;
  const current = active.data;
  const items = current?.items ?? [];
  const typing = queryInput.trim() !== query || minScoreInput !== minScoreText;
  const contactDisabled = typing || active.isFetching || active.isPlaceholderData || Boolean(active.error);
  // Previous-data rows belong to the old query, and a refreshed result may remove a selected candidate.
  if (contactSelection && (contactSelection.context !== contactContext ||
    (!active.isFetching && !active.isPlaceholderData && !items.some(candidate => candidate.userId === contactSelection.candidate.userId)))) {
    setContactSelection(null);
  }

  async function onToggleShortlist(candidate: CandidateCard) {
    setFeedback(null);
    try {
      await toggleShortlist.mutateAsync({ candidateId: candidate.userId, shortlisted: candidate.shortlisted });
    } catch (cause) {
      setFeedback(getErrorMessage(cause));
    }
  }

  /** NT-08: tải .xlsx theo đúng bộ lọc đang áp dụng; file không có email/số điện thoại. */
  async function exportExcel() {
    if (exporting) return;
    setExporting(true);
    setFeedback(null);
    setExportNote(null);
    try {
      const file = await sourcingService.exportExcel(jobId, { minScore, skillIds, q: query });
      const url = URL.createObjectURL(file.blob);
      const link = document.createElement("a");
      link.href = url;
      link.download = `ung-vien-${jobId}.xlsx`;
      link.click();
      setTimeout(() => URL.revokeObjectURL(url), 1000);
      setExportNote(file.truncated
        ? `Đã xuất ${file.rows} ứng viên đầu tiên (tối đa 1.000). Thu hẹp bộ lọc để xuất phần còn lại.`
        : `Đã xuất ${file.rows} ứng viên.`);
    } catch (err) {
      setFeedback(getErrorMessage(err, "Không xuất được file Excel. Vui lòng thử lại."));
    } finally {
      setExporting(false);
    }
  }

  function toggleSkill(id: string) {
    setSkillIds((prev) => (prev.includes(id) ? prev.filter((value) => value !== id) : [...prev, id]));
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
            Chỉ hiện ứng viên đã công khai hồ sơ. Xem liên hệ khi có quyền; mỗi lần xem đều được ghi nhật ký.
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
          <div className="mt-4 grid gap-4 rounded-xl border bg-background p-4">
            <div className="flex flex-wrap items-end gap-4">
              <label className="grid w-full min-w-0 gap-1.5 text-sm font-medium sm:w-auto sm:min-w-72 sm:flex-1" htmlFor="candidate-query">
                Tìm theo tên hoặc headline
                <span className="relative block">
                  <Search className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-muted-foreground" aria-hidden="true" />
                  <Input
                    id="candidate-query"
                    data-testid="candidate-query"
                    type="search"
                    value={queryInput}
                    maxLength={100}
                    onChange={(event) => setQueryInput(event.target.value)}
                    placeholder="VD: Nguyễn Văn, Java Backend"
                    className="pl-9!"
                  />
                </span>
              </label>
              <label className="grid gap-1.5 text-sm font-medium" htmlFor="min-score">
                Điểm khớp tối thiểu
                <Input
                  id="min-score"
                  data-testid="min-score"
                  type="number"
                  inputMode="numeric"
                  min={0}
                  max={100}
                  value={minScoreInput}
                  onChange={(event) => setMinScoreInput(event.target.value)}
                  className="w-28"
                />
              </label>
              <div className="grid gap-1.5 sm:ml-auto">
                <Button
                  variant="outline"
                  data-testid="export-excel"
                  disabled={exporting || typing || !search.data?.total}
                  onClick={() => void exportExcel()}
                >
                  <Download aria-hidden="true" />
                  {exporting ? "Đang xuất…" : "Xuất Excel"}
                </Button>
              </div>
            </div>
            {exportNote ? (
              <p role="status" className="text-xs text-muted-foreground">
                {exportNote}
              </p>
            ) : null}
            <div className="grid gap-2">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <span className="grid gap-0.5">
                  <span id="skill-filter-label" className="text-sm font-medium">
                    Lọc theo kỹ năng{skillIds.length ? ` · đã chọn ${skillIds.length}` : ""}
                  </span>
                  <span className="text-xs text-muted-foreground">
                    Ứng viên phải có đủ các kỹ năng đã chọn. Kỹ năng trong JD: điểm phải đạt mức JD yêu cầu. Kỹ năng ngoài
                    JD: chỉ cần có.
                  </span>
                </span>
                {skillIds.length ? (
                  <Button variant="ghost" size="sm" onClick={() => setSkillIds([])}>
                    <X aria-hidden="true" />
                    Bỏ chọn
                  </Button>
                ) : null}
              </div>
              <div className="flex flex-wrap gap-2" role="group" aria-labelledby="skill-filter-label">
                {(skills.data ?? []).map((skill) => {
                  const selected = skillIds.includes(skill.id);
                  return (
                    <button
                      key={skill.id}
                      type="button"
                      aria-pressed={selected}
                      onClick={() => toggleSkill(skill.id)}
                      className={`min-h-9 rounded-full border px-3 text-sm font-medium transition-colors ${
                        selected
                          ? "border-primary bg-primary/10 text-primary"
                          : "border-border bg-background text-foreground hover:border-muted-foreground"
                      }`}
                    >
                      {skill.name}
                    </button>
                  );
                })}
              </div>
            </div>
          </div>
        ) : null}

        <TabsContent value={tab} className="mt-4 space-y-3">
          {active.error ? (
            <Alert variant="destructive">
              {getErrorMessage(active.error)}{" "}
              <Button variant="outline" size="sm" onClick={() => void active.refetch()}>
                Thử lại
              </Button>
            </Alert>
          ) : null}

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

          {active.isPending && !active.error ? (
            <CandidateSkeletons />
          ) : (
            <div
              className={`space-y-3 transition-opacity ${active.isFetching || typing ? "opacity-60" : ""}`}
              aria-busy={active.isFetching || typing}
              data-testid="candidate-results"
            >
              {!current?.noSkills && items.length === 0 && !active.error ? (
                <p className="rounded-xl border bg-background p-6 text-center text-sm text-muted-foreground">
                  {tab === "shortlist"
                    ? "Chưa có ứng viên nào trong danh sách quan tâm."
                    : query || skillIds.length
                      ? "Không có ứng viên khớp bộ lọc."
                      : "Chưa tìm thấy ứng viên phù hợp."}
                </p>
              ) : null}

              {items.map((candidate) => (
                <CandidateCardItem
                  key={candidate.userId}
                  candidate={candidate}
                  busy={toggleShortlist.isPending || invite.isPending}
                  onToggleShortlist={() => void onToggleShortlist(candidate)}
                  onInvite={() => setInviting(candidate)}
                  contactDisabled={contactDisabled}
                  onContact={trigger => {
                    if (contactDisabled) return;
                    contactTrigger.current = trigger;
                    setContactSelection({ candidate, context: contactContext });
                  }}
                />
              ))}
            </div>
          )}

          {current ? (
            <Pager
              result={current}
              onPage={(next) =>
                tab === "suggested" ? setPaging({ key: filterKey, page: next }) : setShortlistPage(next)
              }
            />
          ) : null}
        </TabsContent>
      </Tabs>

      {contactSelection && contactSelection.context === contactContext ? <SourcingContactDialog
        candidate={contactSelection.candidate} jobId={jobId} jobTitle={job.data?.title ?? "Tin tuyển dụng"}
        returnFocus={contactTrigger} onClose={() => setContactSelection(null)}
      /> : null}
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

/** Ô điểm đang trống hoặc gõ dở thì chưa lọc theo điểm; ngoài 0–100 thì kẹp lại thay vì gửi request lỗi. */
function clampScore(text: string): number | undefined {
  if (text.trim() === "") return undefined;
  const value = Number(text);
  if (!Number.isFinite(value)) return undefined;
  return Math.min(100, Math.max(0, Math.round(value)));
}

function Pager({ result, onPage }: { result: CandidateSearchResult; onPage: (page: number) => void }) {
  const pages = Math.max(1, Math.ceil(result.total / result.size));
  if (result.total === 0 || pages === 1) return null;
  return (
    <nav className="flex flex-wrap items-center justify-between gap-2 text-sm text-muted-foreground" aria-label="Phân trang">
      <span>
        Trang {result.page}/{pages} · {result.total} ứng viên
      </span>
      <span className="flex gap-2">
        <Button variant="outline" size="sm" disabled={result.page <= 1} onClick={() => onPage(result.page - 1)}>
          <ChevronLeft aria-hidden="true" />
          Trước
        </Button>
        <Button variant="outline" size="sm" disabled={result.page >= pages} onClick={() => onPage(result.page + 1)}>
          Sau
          <ChevronRight aria-hidden="true" />
        </Button>
      </span>
    </nav>
  );
}

function CandidateSkeletons() {
  return (
    <div className="space-y-3" role="status" aria-label="Đang tải ứng viên" data-testid="candidate-skeleton">
      {[0, 1, 2].map((index) => (
        <div key={index} className="rounded-xl border bg-background p-4">
          <div className="flex items-start justify-between gap-3">
            <div className="grid flex-1 gap-2">
              <span className="h-4 w-48 rounded bg-muted motion-safe:animate-pulse" />
              <span className="h-3 w-64 max-w-full rounded bg-muted motion-safe:animate-pulse" />
            </div>
            <span className="h-6 w-12 rounded bg-muted motion-safe:animate-pulse" />
          </div>
          <span className="mt-4 block h-3 w-3/4 rounded bg-muted motion-safe:animate-pulse" />
        </div>
      ))}
    </div>
  );
}
