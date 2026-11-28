"use client";

import { Dialog } from "@base-ui/react/dialog";
import * as React from "react";
import { Button } from "@/app/components/ui/button";
import { getErrorMessage } from "@/services/api";

interface DeclineDialogProps {
  companyName: string;
  onDecline: (blockCompany: boolean) => Promise<unknown>;
  onClose: () => void;
}

/**
 * DN-03: nói "không" phải rẻ.
 *
 * Một cú bấm là xong, không bắt nêu lý do. Ô tích duy nhất ở đây nâng mức từ chối từ "lời mời này"
 * lên "công ty này" — mức giữa trong bốn mức, để ứng viên không phải chọn giữa chịu đựng và gỡ hồ sơ.
 */
export function DeclineDialog({ companyName, onDecline, onClose }: DeclineDialogProps) {
  const [blockCompany, setBlockCompany] = React.useState(false);
  const [error, setError] = React.useState<string | null>(null);
  const [pending, setPending] = React.useState(false);

  async function submit() {
    setError(null);
    setPending(true);
    try {
      await onDecline(blockCompany);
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
        <Dialog.Popup className="fixed left-1/2 top-1/2 z-50 w-[calc(100%-2rem)] max-w-md -translate-x-1/2 -translate-y-1/2 rounded-2xl border bg-background p-6 shadow-xl">
          <Dialog.Title className="text-base font-semibold">Từ chối lời mời?</Dialog.Title>
          <Dialog.Description className="mb-4 mt-2 text-xs/relaxed text-muted-foreground">
            Bạn không cần nêu lý do. {companyName} sẽ không biết vì sao.
          </Dialog.Description>

          <label className="flex items-start gap-2 text-sm">
            <input
              type="checkbox"
              data-testid="decline-block-company"
              checked={blockCompany}
              disabled={pending}
              onChange={(event) => setBlockCompany(event.target.checked)}
              className="mt-0.5"
            />
            <span>Không nhận lời mời từ {companyName} nữa</span>
          </label>

          {error ? <p className="mt-2 text-xs text-red-600">{error}</p> : null}

          <div className="mt-4 flex justify-end gap-2">
            <Dialog.Close disabled={pending} render={<Button type="button" variant="outline" />}>
              Huỷ
            </Dialog.Close>
            <Button type="button" variant="destructive" data-testid="decline-submit" disabled={pending} onClick={() => void submit()}>
              {pending ? "Đang xử lý..." : "Từ chối"}
            </Button>
          </div>
        </Dialog.Popup>
      </Dialog.Portal>
    </Dialog.Root>
  );
}
