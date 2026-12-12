"use client";
import { useRef, useState } from "react";
import { Dialog } from "@base-ui/react/dialog";
import { BadgeCheck, X } from "lucide-react";
import { Button } from "@/app/components/ui/button";
import { InternshipDetail } from "./internship-detail";
import type {
  InternshipCard,
  InternshipSource,
} from "@/interface/internship-detail";
export function IocInternshipCards({
  items,
  source,
}: {
  items: InternshipCard[];
  source: (id: string) => InternshipSource;
}) {
  const [selected, setSelected] = useState<string | null>(null);
  const trigger = useRef<HTMLButtonElement | null>(null);
  return (
    <>
      <ul className="space-y-4">
        {items.map((item) => (
          <li
            key={item.id}
            className="min-w-0 rounded-xl border border-border bg-card p-4 md:p-6"
          >
            <span className="inline-flex items-center gap-1.5 rounded-full bg-primary/5 px-3 py-1 text-xs font-medium text-primary">
              <BadgeCheck className="size-4" aria-hidden />
              Đã xác thực từ lms-pm
            </span>
            <h3 className="mt-3 break-words text-lg leading-[26px] font-semibold text-heading">
              {item.batchName || item.batchId}
            </h3>
            <dl className="mt-3 grid min-w-0 gap-x-6 gap-y-3 text-sm leading-[22px] sm:grid-cols-2">
              <Field label="Nhóm" value={item.groupName || "Chưa có"} />
              <Field label="Đề tài" value={item.topicName || "Chưa có"} />
              <Field
                label="Mentor"
                value={
                  item.mentorName ||
                  item.mentorEmail ||
                  "Chưa có thông tin mentor"
                }
              />
              <Field
                label="Thời gian"
                value={`${date(item.startDate)} – ${date(item.endDate)}`}
              />
              <Field
                label="Điểm cuối kỳ"
                value={
                  item.finalScore == null
                    ? "Đang thực tập"
                    : `${item.finalScore.toLocaleString("vi-VN")} / 10`
                }
              />
              <Field
                label="Task"
                value={`${item.acceptedTaskCount} task đã nghiệm thu`}
              />
            </dl>
            <Button
              variant="outline"
              className="mt-4 min-h-11"
              onClick={(e) => {
                trigger.current = e.currentTarget;
                setSelected(item.id);
              }}
            >
              Xem task đã nghiệm thu
            </Button>
          </li>
        ))}
      </ul>
      <Dialog.Root
        open={selected !== null}
        onOpenChange={(open) => {
          if (!open) setSelected(null);
        }}
      >
        <Dialog.Portal>
          <Dialog.Backdrop className="fixed inset-0 z-50 bg-black/45" />
          <Dialog.Popup
            finalFocus={() => trigger.current}
            className="fixed left-1/2 top-1/2 z-50 max-h-[90dvh] w-[calc(100%-2rem)] max-w-3xl -translate-x-1/2 -translate-y-1/2 overflow-y-auto rounded-2xl border border-border bg-background p-4 shadow-xl md:p-6"
          >
            <div className="mb-4 flex items-start justify-between gap-4">
              <div>
                <Dialog.Title className="text-xl font-semibold text-heading">
                  Chi tiết thực tập IOC
                </Dialog.Title>
                <Dialog.Description className="mt-1 text-sm text-muted-foreground">
                  Kết quả nghiệm thu và nhận xét theo đợt thực tập.
                </Dialog.Description>
              </div>
              <Dialog.Close
                render={
                  <Button
                    variant="ghost"
                    size="icon"
                    aria-label="Đóng chi tiết thực tập"
                  />
                }
              >
                <X className="size-5" aria-hidden />
              </Dialog.Close>
            </div>
            {selected && (
              <InternshipDetail key={selected} source={source(selected)} />
            )}
          </Dialog.Popup>
        </Dialog.Portal>
      </Dialog.Root>
    </>
  );
}
function date(value: string | null) {
  if (!value) return "Chưa có";
  const [y, m, d] = value.split("-");
  return `${d}/${m}/${y}`;
}
function Field({ label, value }: { label: string; value: string }) {
  return (
    <div className="min-w-0">
      <dt className="text-xs text-muted-foreground">{label}</dt>
      <dd className="mt-1 [overflow-wrap:anywhere]">{value}</dd>
    </div>
  );
}
