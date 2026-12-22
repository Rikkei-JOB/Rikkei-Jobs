import type { ReactNode } from "react";
import { LoaderCircle } from "lucide-react";
import { Button } from "@/app/components/ui/button";
import { getErrorMessage } from "@/services/api";

export function ListLoading() {
  return (
    <div role="status" className="flex items-center justify-center gap-2 py-6 text-sm text-muted-foreground">
      <LoaderCircle aria-hidden="true" className="size-5 motion-safe:animate-spin" />
      Đang tải…
    </div>
  );
}

export function ListError({ error, retry, pending }: {
  error: unknown;
  retry: () => void;
  pending: boolean;
}) {
  return (
    <div role="alert" className="flex min-w-0 flex-wrap items-center justify-center gap-3 rounded-xl border bg-card p-4 text-sm">
      <p className="min-w-0 break-words text-destructive">{getErrorMessage(error, "Không tải được dữ liệu.")}</p>
      <Button type="button" variant="outline" disabled={pending} onClick={retry}>
        {pending ? "Đang tải…" : "Thử lại"}
      </Button>
    </div>
  );
}

export function ListEmpty({ children, action }: { children: ReactNode; action: ReactNode }) {
  return (
    <div className="flex flex-col items-center gap-3 rounded-xl border bg-card px-4 py-6 text-center text-sm">
      <p className="text-muted-foreground">{children}</p>
      {action}
    </div>
  );
}
