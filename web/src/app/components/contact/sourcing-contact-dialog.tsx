"use client";

import { Dialog } from "@base-ui/react/dialog";
import type { RefObject } from "react";
import type { CandidateCard } from "@/interface/sourcing";
import { Button } from "@/app/components/ui/button";
import { CandidateContactPanel } from "./candidate-contact-panel";

export function SourcingContactDialog({ candidate, jobId, jobTitle, onClose, returnFocus }: {
  candidate: CandidateCard;
  jobId: string;
  jobTitle: string;
  onClose(): void;
  returnFocus: RefObject<HTMLElement | null>;
}) {
  return <Dialog.Root open onOpenChange={open => { if (!open) onClose(); }}>
    <Dialog.Portal>
      <Dialog.Backdrop className="fixed inset-0 z-50 bg-black/45" />
      <Dialog.Popup finalFocus={returnFocus} className="fixed left-1/2 top-1/2 z-50 max-h-[90dvh] w-[calc(100%-2rem)] max-w-lg -translate-x-1/2 -translate-y-1/2 overflow-y-auto rounded-2xl border bg-background p-4 shadow-xl md:p-6">
        <Dialog.Title className="break-words text-xl font-semibold">Liên hệ · {candidate.fullName ?? "Ứng viên"}</Dialog.Title>
        <Dialog.Description className="mt-2 break-words text-sm text-muted-foreground">JD: {jobTitle}</Dialog.Description>
        <CandidateContactPanel userId={candidate.userId} jobId={jobId} />
        <div className="mt-4 flex justify-end"><Dialog.Close render={<Button variant="outline" className="min-h-11" />}>Đóng</Dialog.Close></div>
      </Dialog.Popup>
    </Dialog.Portal>
  </Dialog.Root>;
}
