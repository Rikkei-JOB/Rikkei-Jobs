"use client";

import { Heart, Send } from "lucide-react";
import { Button } from "@/app/components/ui/button";
import type { CandidateCard as Candidate, InvitableReason } from "@/interface/sourcing";

/**
 * DN-03: một ứng viên trên màn tìm kiếm của HR.
 *
 * Lý do không mời được chia hai nhóm. Hai lý do nói về HR (điểm khớp thấp, JD hết hạn mức) được nói thẳng;
 * mọi lý do thuộc về ứng viên đều hiện đúng một câu trung tính, vì HR không được biết ứng viên đã chặn mình,
 * đang tạm nghỉ, hay đã đầy hộp lời mời.
 */
const REASON_LABEL: Record<InvitableReason, string> = {
  LOW_MATCH: "Điểm khớp chưa đủ để mời",
  UNKNOWN: "Chưa kiểm tra được quyền mời",
  QUOTA_FULL: "JD đã dùng hết hạn mức lời mời",
  NOT_ACCEPTING: "Ứng viên hiện không nhận lời mời",
  ALREADY_INVITED: "Đã mời",
  ALREADY_APPLIED: "Đã nộp đơn",
};

/** Điểm kỹ năng của ứng viên: bỏ phần lẻ để thẻ gọn (61,21 → 61). */
function formatScore(score: number) {
  return Math.round(score).toString();
}

/**
 * Điểm của kỹ năng còn thiếu: một chữ số thập phân, làm tròn xuống, để 49,78/50 không hiện thành "50/50"
 * (trông như đã đạt). Ví dụ 28 → "28", 49,78 → "49.7".
 */
function formatMissing(score: number) {
  return (Math.floor(score * 10) / 10).toString();
}

function ringColor(score: number) {
  if (score < 50) return "text-red-500";
  if (score < 80) return "text-amber-500";
  return "text-emerald-500";
}

interface CandidateCardProps {
  candidate: Candidate;
  onToggleShortlist: () => void;
  onInvite: () => void;
  onContact: (trigger: HTMLButtonElement) => void;
  contactDisabled?: boolean;
  busy?: boolean;
}

export function CandidateCardItem({ candidate, onToggleShortlist, onInvite, onContact, contactDisabled = false, busy = false }: CandidateCardProps) {
  const subline = [candidate.headline, candidate.className ? `Lớp ${candidate.className}` : null]
    .filter(Boolean)
    .join(" · ");

  return (
    <article className="rounded-xl border bg-background p-4">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="min-w-0">
          <p data-testid="candidate-name" className="font-semibold break-words">
            {candidate.fullName ?? "Ứng viên"}
          </p>
          {subline ? <p className="text-xs text-muted-foreground">{subline}</p> : null}
        </div>
        <span className={`text-lg font-bold ${ringColor(candidate.matchScore)}`}>
          {candidate.matchScore}%
        </span>
      </div>

      {candidate.met.length > 0 ? (
        <p className="mt-3 text-xs text-muted-foreground">
          <span className="font-medium text-emerald-700">Đạt:</span>{" "}
          {candidate.met.map((s) => `${s.skill} ${formatScore(s.candidateScore)}`).join(" · ")}
        </p>
      ) : null}
      {candidate.missing.length > 0 ? (
        <p className="mt-1 text-xs text-muted-foreground">
          <span className="font-medium text-red-600">Thiếu:</span>{" "}
          {candidate.missing
            .map((s) => (s.candidateScore > 0 ? `${s.skill} ${formatMissing(s.candidateScore)}/${s.minScore}` : `${s.skill} (chưa có)`))
            .join(" · ")}
        </p>
      ) : null}

      <div className="mt-4 flex flex-wrap items-center justify-end gap-2">
        <span className="mr-auto text-xs text-muted-foreground">Liên hệ: đã ẩn</span>
        <Button type="button" variant="outline" className="min-h-11" disabled={contactDisabled} onClick={event => onContact(event.currentTarget)}>Liên hệ</Button>
        <Button
          type="button"
          variant="outline"
          size="sm"
          disabled={busy}
          data-testid={`shortlist-${candidate.userId}`}
          data-shortlisted={candidate.shortlisted ? "true" : "false"}
          onClick={onToggleShortlist}
        >
          <Heart className={`size-4 ${candidate.shortlisted ? "fill-current text-primary" : ""}`} aria-hidden="true" />
          {candidate.shortlisted ? "Đã quan tâm" : "Quan tâm"}
        </Button>

        {candidate.invitable ? (
          <Button type="button" size="sm" disabled={busy} data-testid={`invite-${candidate.userId}`} onClick={onInvite}>
            <Send className="size-4" aria-hidden="true" />
            Mời
          </Button>
        ) : (
          <span className="text-xs text-muted-foreground">
            {candidate.invitableReason ? REASON_LABEL[candidate.invitableReason] : "Không mời được"}
          </span>
        )}
      </div>
    </article>
  );
}
