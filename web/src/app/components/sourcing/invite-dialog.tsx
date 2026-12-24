"use client";

import { Dialog } from "@base-ui/react/dialog";
import * as React from "react";
import { Button } from "@/app/components/ui/button";
import { getErrorMessage } from "@/services/api";

const MIN = 50;
const MAX = 500;

interface InviteDialogProps {
  candidateName: string;
  jobTitle: string;
  onSend: (message: string) => Promise<unknown>;
  onClose: () => void;
}

/**
 * DN-03: lời mời phải do người viết.
 *
 * Bắt buộc 50–500 ký tự, đếm theo ký tự chứ không phải byte — "Chào bạn…" 50 ký tự tiếng Việt là hơn 70 byte,
 * đếm nhầm sẽ chặn oan. Không có nút mời hàng loạt ở đâu cả: đó là chủ ý, không phải thiếu sót.
 */
export function InviteDialog({ candidateName, jobTitle, onSend, onClose }: InviteDialogProps) {
  const [message, setMessage] = React.useState("");
  const [error, setError] = React.useState<string | null>(null);
  const [pending, setPending] = React.useState(false);

  const length = [...message].length;

  async function submit() {
    if (length < MIN || length > MAX) {
      setError(`Lời nhắn phải từ ${MIN} đến ${MAX} ký tự.`);
      return;
    }
    setError(null);
    setPending(true);
    try {
      await onSend(message);
      onClose();
    } catch (cause) {
      setError(getErrorMessage(cause));
    } finally {
      setPending(false);
    }
  }

  return (
    <Dialog.Root
      open
      onOpenChange={(value) => {
        if (!value && !pending) onClose();
      }}
    >
      <Dialog.Portal>
        <Dialog.Backdrop className="fixed inset-0 z-50 bg-black/45" />
        <Dialog.Popup className="fixed left-1/2 top-1/2 z-50 w-[calc(100%-2rem)] max-w-lg -translate-x-1/2 -translate-y-1/2 rounded-2xl border bg-background p-6 shadow-xl">
          <Dialog.Title className="text-base font-semibold">Mời {candidateName} ứng tuyển</Dialog.Title>
          <Dialog.Description className="mb-4 mt-2 text-xs/relaxed text-muted-foreground">
            Ứng viên sẽ đọc đúng những chữ bạn viết dưới đây, kèm tên vị trí “{jobTitle}”.
          </Dialog.Description>

          <label className="text-sm font-medium" htmlFor="invite-message">
            Lời nhắn
          </label>
          <textarea
            id="invite-message"
            data-testid="invite-message"
            rows={5}
            value={message}
            disabled={pending}
            onChange={(event) => setMessage(event.target.value)}
            className="mt-1 w-full rounded-lg border bg-background p-3 text-sm outline-none focus-visible:ring-2 focus-visible:ring-ring/30"
            placeholder="Vì sao bạn nghĩ ứng viên này hợp với vị trí?"
          />
          <p className="mt-1 text-xs text-muted-foreground">
            {length}/{MAX} ký tự · tối thiểu {MIN}
          </p>
          {error ? <p className="mt-2 text-xs text-red-600">{error}</p> : null}

          <div className="mt-4 flex justify-end gap-2">
            <Dialog.Close disabled={pending} render={<Button type="button" variant="outline" />}>
              Huỷ
            </Dialog.Close>
            <Button type="button" data-testid="invite-submit" disabled={pending} onClick={() => void submit()}>
              {pending ? "Đang gửi..." : "Gửi lời mời"}
            </Button>
          </div>
        </Dialog.Popup>
      </Dialog.Portal>
    </Dialog.Root>
  );
}
