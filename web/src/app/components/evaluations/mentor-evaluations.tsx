"use client";

import * as React from "react";
import {
  AlertCircle,
  Calendar,
  ChevronDown,
  ChevronUp,
  ClipboardCheck,
  UserRound,
} from "lucide-react";
import { Alert } from "@/app/components/ui/alert";
import { Button } from "@/app/components/ui/button";
import { Card, CardContent, CardHeader } from "@/app/components/ui/card";
import { BADGE, CHIP, META, SECTION_TITLE, TONE } from "@/app/components/profile/display";
import type {
  EvaluationContext,
  ProfileEvaluationResponse,
  ProfileEvaluationScore,
} from "@/interface/evaluation";
import { getErrorMessage } from "@/services/api";
import { useProfileEvaluations } from "@/services/evaluation.service";

const CONTEXT_CONFIG: Record<EvaluationContext, { label: string; badgeClass: string }> = {
  INTERNSHIP: { label: "Thực tập", badgeClass: TONE.success },
  INTERVIEW: { label: "Phỏng vấn", badgeClass: TONE.info },
};

function formatSubmittedDate(iso: string): string {
  const parsed = new Date(iso);
  if (Number.isNaN(parsed.getTime())) {
    return iso.slice(0, 10) || iso;
  }
  return parsed.toLocaleDateString("vi-VN", {
    timeZone: "Asia/Ho_Chi_Minh",
    day: "2-digit",
    month: "2-digit",
    year: "numeric",
  });
}

function formatMentorCode(mentorId: string): string {
  const trimmed = mentorId.trim();
  if (!trimmed) return "";
  return trimmed.length > 8 ? trimmed.slice(0, 8) : trimmed;
}

export interface MentorEvaluationsProps {
  userId: string;
}

export function MentorEvaluations({ userId }: MentorEvaluationsProps) {
  return <MentorEvaluationsContent key={userId} userId={userId} />;
}

function MentorEvaluationsContent({ userId }: MentorEvaluationsProps) {
  const { data: evaluations, isPending, isError, error, refetch } = useProfileEvaluations(userId);
  const [expandedIds, setExpandedIds] = React.useState<Set<string>>(() => new Set());

  const toggleExpand = (evaluationId: string) => {
    setExpandedIds((prev) => {
      const next = new Set(prev);
      if (next.has(evaluationId)) {
        next.delete(evaluationId);
      } else {
        next.add(evaluationId);
      }
      return next;
    });
  };

  return (
    <Card>
      <CardHeader>
        <div>
          <h2 className={SECTION_TITLE}>
            Đánh giá từ mentor
            {evaluations ? (
              <span className="font-normal text-muted-foreground"> · {evaluations.length}</span>
            ) : null}
          </h2>
          <p className="text-xs text-muted-foreground">
            Các phiếu đánh giá năng lực đã gửi từ mentor trong kỳ thực tập và phỏng vấn.
          </p>
        </div>
      </CardHeader>

      <CardContent>
        {isPending ? (
          <div role="status" aria-label="Đang tải đánh giá từ mentor..." className="space-y-3">
            {[1, 2].map((item) => (
              <div key={item} className="animate-pulse rounded-xl border border-[#E2E8F0] p-4">
                <div className="h-4 w-1/2 rounded bg-muted" />
                <div className="mt-2 h-3 w-1/3 rounded bg-muted" />
              </div>
            ))}
          </div>
        ) : isError ? (
          <Alert variant="destructive">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="flex items-center gap-2">
                <AlertCircle className="size-4 shrink-0" aria-hidden />
                <span className="font-semibold">
                  {getErrorMessage(error, "Không thể tải đánh giá từ mentor.")}
                </span>
              </div>
              <Button variant="outline" size="sm" onClick={() => void refetch()}>
                Thử lại
              </Button>
            </div>
          </Alert>
        ) : !evaluations || evaluations.length === 0 ? (
          <div className="rounded-xl border border-dashed p-8 text-center">
            <div className="mx-auto flex size-12 items-center justify-center rounded-full bg-muted">
              <ClipboardCheck className="size-6 text-muted-foreground" aria-hidden />
            </div>
            <h3 className="mt-3 text-sm font-medium">Chưa có đánh giá</h3>
            <p className="mt-1 text-xs text-muted-foreground">
              Hồ sơ chưa ghi nhận phiếu đánh giá đã gửi nào từ mentor.
            </p>
          </div>
        ) : (
          <ul className="space-y-3" aria-label="Danh sách phiếu đánh giá từ mentor">
            {evaluations.map((evaluation) => (
              <EvaluationRow
                key={evaluation.evaluationId}
                evaluation={evaluation}
                expanded={expandedIds.has(evaluation.evaluationId)}
                onToggle={() => toggleExpand(evaluation.evaluationId)}
              />
            ))}
          </ul>
        )}
      </CardContent>
    </Card>
  );
}

function EvaluationRow({
  evaluation,
  expanded,
  onToggle,
}: {
  evaluation: ProfileEvaluationResponse;
  expanded: boolean;
  onToggle: () => void;
}) {
  const contextInfo = CONTEXT_CONFIG[evaluation.context] ?? {
    label: evaluation.context,
    badgeClass: TONE.neutral,
  };
  const mentorCode = formatMentorCode(evaluation.mentorId);
  const submittedDate = formatSubmittedDate(evaluation.submittedAt);
  const detailId = `evaluation-detail-${evaluation.evaluationId}`;
  const overallComment = evaluation.overallComment?.trim() ?? "";

  return (
    <li className="overflow-hidden rounded-xl border border-[#E2E8F0] bg-white transition-colors hover:border-[#B4232D]/40">
      <button
        type="button"
        onClick={onToggle}
        aria-expanded={expanded}
        aria-controls={detailId}
        className="flex min-h-11 w-full cursor-pointer flex-wrap items-center justify-between gap-3 p-4 text-left transition-colors hover:bg-[#F6F7FA]/70 focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-[#B4232D]"
      >
        <div className="min-w-0 flex-1 space-y-1.5">
          <div className="flex flex-wrap items-center gap-2">
            <span className="text-sm font-semibold text-[#18233A] break-words">
              {evaluation.templateName}
            </span>
            <span className={`${BADGE} ${contextInfo.badgeClass}`}>{contextInfo.label}</span>
          </div>

          <div className={`flex flex-wrap items-center gap-x-4 gap-y-1 ${META}`}>
            {mentorCode ? (
              <span className="inline-flex items-center gap-1" title={evaluation.mentorId}>
                <UserRound className="size-3.5" aria-hidden />
                <span>Mentor #{mentorCode}</span>
              </span>
            ) : null}
            <span className="inline-flex items-center gap-1">
              <Calendar className="size-3.5" aria-hidden />
              <span>Ngày gửi: {submittedDate}</span>
            </span>
            <span>{evaluation.scores.length} tiêu chí</span>
          </div>
        </div>

        <span className="inline-flex items-center gap-1 text-xs font-semibold text-[#B4232D]">
          {expanded ? "Thu gọn" : "Xem chi tiết"}
          {expanded ? (
            <ChevronUp className="size-4" aria-hidden />
          ) : (
            <ChevronDown className="size-4" aria-hidden />
          )}
        </span>
      </button>

      {expanded ? (
        <div id={detailId} className="space-y-4 border-t border-[#E2E8F0] bg-[#F6F7FA]/50 p-4">
          {evaluation.scores.length > 0 ? (
            <div className="space-y-2">
              <h3 className="text-xs font-semibold text-[#18233A]">Điểm theo tiêu chí</h3>
              <ul className="divide-y divide-[#E2E8F0] rounded-lg border border-[#E2E8F0] bg-white">
                {evaluation.scores.map((scoreItem, index) => (
                  <CriterionScoreRow
                    key={`${scoreItem.skillCode}-${index}`}
                    item={scoreItem}
                  />
                ))}
              </ul>
            </div>
          ) : (
            <p className={META}>Phiếu không có tiêu chí chi tiết.</p>
          )}

          <div className="rounded-lg border border-[#E2E8F0] bg-white p-3">
            <h3 className="text-xs font-semibold text-[#18233A]">Nhận xét chung</h3>
            {overallComment ? (
              <p className="mt-1 text-sm leading-relaxed whitespace-pre-line break-words text-[#334155]">
                {overallComment}
              </p>
            ) : (
              <p className={`mt-1 ${META}`}>Chưa có nhận xét chung.</p>
            )}
          </div>
        </div>
      ) : null}
    </li>
  );
}

function CriterionScoreRow({ item }: { item: ProfileEvaluationScore }) {
  const comment = item.comment?.trim() ?? "";
  return (
    <li className="space-y-1.5 p-3">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div className="min-w-0 flex-1 space-y-1">
          <div className="flex flex-wrap items-center gap-2">
            <span className="text-sm font-medium text-[#18233A] break-words">
              {item.description || item.skillCode}
            </span>
            <span className={CHIP}>{item.skillCode}</span>
          </div>
        </div>
        <span className="shrink-0 text-sm font-semibold text-[#18233A]">
          <span className="text-[#B4232D]">{item.score}</span>/100
        </span>
      </div>

      {comment ? (
        <p className="text-xs leading-relaxed whitespace-pre-line break-words text-[#475569]">
          {comment}
        </p>
      ) : null}
    </li>
  );
}
