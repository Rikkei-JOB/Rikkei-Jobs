"use client";

import { ListEmpty, ListError, ListLoading } from "@/app/components/ui/list-feedback";
import Link from "next/link";
import * as React from "react";
import { DeclineDialog } from "@/app/components/invitation/decline-dialog";
import { Button } from "@/app/components/ui/button";
import { useDeclineInvitation, useInvitations } from "@/hooks/use-invitations";
import type { Invitation } from "@/interface/invitation";

const STATUS_LABEL: Record<Invitation["status"], string> = {
  SENT: "Đang chờ bạn trả lời",
  APPLIED: "Bạn đã ứng tuyển",
  DECLINED: "Đã từ chối",
};

function formatDate(value: string | null) {
  if (!value) return null;
  const [year, month, day] = value.slice(0, 10).split("-");
  return `${day}/${month}/${year}`;
}

export default function CandidateInvitationsPage() {
  const [declining, setDeclining] = React.useState<Invitation | null>(null);
  const invitations = useInvitations(undefined, 1);
  const decline = useDeclineInvitation();

  const items = invitations.data?.items ?? [];

  return (
    <div className="mx-auto w-full max-w-3xl px-4 py-6">
      <h1 className="text-xl font-bold">Lời mời ứng tuyển</h1>
      <p className="mt-1 text-xs text-muted-foreground">
        Doanh nghiệp chỉ mời được khi hồ sơ của bạn đang công khai và thật sự hợp với vị trí.{" "}
        <Link href="/candidate/invitation-prefs" className="text-primary hover:underline">
          Tuỳ chọn nhận lời mời
        </Link>
      </p>

      <div className="mt-4">
      {invitations.isPending ? <ListLoading /> : invitations.isError ? (
        <ListError error={invitations.error} pending={invitations.isFetching} retry={() => void invitations.refetch()} />
      ) : invitations.data.items.length === 0 ? (
        <ListEmpty action={<Link className="font-semibold text-primary underline" href="/jobs">Tìm việc làm</Link>}>Bạn chưa có lời mời nào.</ListEmpty>
      ) : null}
      </div>

      <div className="mt-4 space-y-3">
        {items.map((invitation) => (
          <article key={invitation.id} className="rounded-xl border bg-background p-4">
            <div className="flex flex-wrap items-start justify-between gap-3">
              <div className="min-w-0">
                <p className="font-semibold break-words">{invitation.companyName}</p>
                <p className="text-sm break-words">{invitation.jobTitle}</p>
                <p className="mt-0.5 text-xs text-muted-foreground">
                  {[invitation.jobLevel, formatDate(invitation.jobDeadline) ? `Hạn nộp ${formatDate(invitation.jobDeadline)}` : null]
                    .filter(Boolean)
                    .join(" · ")}
                </p>
              </div>
              <span className="text-sm font-bold text-emerald-600">{invitation.matchScore}%</span>
            </div>

            <p className="mt-3 rounded-lg bg-muted/50 p-3 text-sm break-words">{invitation.message}</p>

            <div className="mt-3 flex flex-wrap items-center justify-between gap-2">
              <span className="text-xs text-muted-foreground">
                {invitation.expired ? "Đã hết hạn nộp" : STATUS_LABEL[invitation.status]}
              </span>
              {/*
                Lời mời hết hạn vẫn phải từ chối được: nó chiếm một chỗ trong hộp lời mời của ứng viên,
                và nếu không có nút này thì không có cách nào dọn.
              */}
              {invitation.status === "SENT" ? (
                <span className="flex gap-2">
                  <Button
                    variant="outline"
                    size="sm"
                    data-testid={`decline-${invitation.id}`}
                    onClick={() => setDeclining(invitation)}
                  >
                    Từ chối
                  </Button>
                  {invitation.expired ? null : (
                    <Link
                      href={invitation.applyHref}
                      data-testid={`apply-${invitation.id}`}
                      className="inline-flex items-center rounded-lg bg-primary px-3 py-1.5 text-sm font-semibold text-primary-foreground"
                    >
                      Ứng tuyển
                    </Link>
                  )}
                </span>
              ) : null}
            </div>
          </article>
        ))}
      </div>

      {declining ? (
        <DeclineDialog
          companyName={declining.companyName}
          onDecline={(blockCompany) => decline.mutateAsync({ id: declining.id, blockCompany })}
          onClose={() => setDeclining(null)}
        />
      ) : null}
    </div>
  );
}
