"use client";

import Link from "next/link";
import {
  LockNotice,
  formatDateTime,
} from "@/app/components/self-assessment/lock-notice";
import { SelfAssessmentForm } from "@/app/components/self-assessment/self-assessment-form";
import { Alert } from "@/app/components/ui/alert";
import { Button } from "@/app/components/ui/button";
import {
  useSelfAssessmentTemplate,
  useSubmitSelfAssessment,
} from "@/hooks/use-self-assessment";
import { getErrorMessage } from "@/services/api";
import { getNextAllowedAt } from "@/services/self-assessment.service";

const SKILL_COMPARISON_PATH = "/candidate/skill-comparison";
const GAP_ANALYSIS_PATH = "/candidate/gap-analysis";

/** Màn tự đánh giá năng lực của ứng viên với 5 trạng thái: đang tải, lỗi, đang khoá, đã gửi và form (DG-02). */
export function SelfAssessmentView() {
  const templateQuery = useSelfAssessmentTemplate();
  const submit = useSubmitSelfAssessment();

  if (templateQuery.isPending) {
    return (
      <p
        role="status"
        className="rounded-xl border border-[var(--surface-border)] bg-[var(--surface)] p-6 text-sm text-[var(--text-muted)]"
      >
        Đang tải khung tự đánh giá…
      </p>
    );
  }

  // Kiểm tra kết quả vừa gửi trước trạng thái khoá vì onSuccess của mutation đã đồng bộ nextAllowedAt vào cache template.
  if (submit.data) {
    return (
      <Alert
        variant="success"
        data-testid="submit-success"
        className="space-y-3"
      >
        <div className="space-y-1">
          <p className="font-semibold">Đã lưu tự đánh giá</p>
          <p>
            Bạn có thể gửi lại từ{" "}
            <b className="font-semibold">
              {formatDateTime(submit.data.nextAllowedAt)}
            </b>
            .
          </p>
        </div>
        <div>
          <Button
            variant="outline"
            size="lg"
            render={<Link href={SKILL_COMPARISON_PATH} />}
            nativeButton={false}
          >
            Xem so sánh với kết quả đo
          </Button>
        </div>
      </Alert>
    );
  }

  const mutationLockedAt = getNextAllowedAt(submit.error);
  const lockedNextAllowedAt = !submit.isPending
    ? (mutationLockedAt ?? templateQuery.data?.nextAllowedAt ?? null)
    : null;

  if (lockedNextAllowedAt !== null) {
    return (
      <div className="space-y-4">
        <LockNotice nextAllowedAt={lockedNextAllowedAt} />
        <div>
          <Button
            variant="outline"
            size="lg"
            render={<Link href={SKILL_COMPARISON_PATH} />}
            nativeButton={false}
          >
            Xem so sánh với kết quả đo
          </Button>
        </div>
      </div>
    );
  }

  if (templateQuery.isError) {
    return (
      <Alert
        variant="destructive"
        className="flex flex-wrap items-center justify-between gap-3"
      >
        <span>{getErrorMessage(templateQuery.error)}</span>
        <Button
          type="button"
          variant="outline"
          size="sm"
          onClick={() => void templateQuery.refetch()}
        >
          Thử lại
        </Button>
      </Alert>
    );
  }

  const template = templateQuery.data;
  const isDefaultContext = template.isDefault || template.target === null;
  const targetName = template.target?.name?.trim();

  return (
    <section className="space-y-6">
      <div className="rounded-xl border border-[var(--surface-border)] bg-[var(--surface)] p-4 shadow-[0_2px_8px_rgb(15_23_42/0.04)] md:p-6">
        <h2 className="text-xl font-semibold text-[var(--heading)] break-words">
          {template.name}
        </h2>
        {isDefaultContext ? (
          <p className="mt-1.5 text-sm leading-relaxed text-[var(--body)]">
            Bạn chưa có mục tiêu nghề nghiệp nên dùng khung mặc định.{" "}
            <Link
              href={GAP_ANALYSIS_PATH}
              className="font-semibold text-[var(--brand)] underline underline-offset-4 hover:text-[var(--brand-hover)]"
            >
              Chọn mục tiêu
            </Link>
          </p>
        ) : (
          <p className="mt-1.5 text-sm leading-relaxed text-[var(--body)] break-words">
            {targetName
              ? `Khung theo mục tiêu: ${targetName}`
              : "Khung theo mục tiêu"}
          </p>
        )}
      </div>

      {submit.isError ? (
        <Alert variant="destructive">{getErrorMessage(submit.error)}</Alert>
      ) : null}

      <SelfAssessmentForm
        template={template}
        submitting={submit.isPending}
        onSubmit={(payload) => submit.mutate(payload)}
      />
    </section>
  );
}
