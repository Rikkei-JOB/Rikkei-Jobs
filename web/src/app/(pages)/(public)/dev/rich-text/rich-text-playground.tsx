"use client";

import { useState } from "react";
import { Controller, useForm, useWatch } from "react-hook-form";
import { Button } from "@/app/components/ui/button";
import { RichTextEditor } from "@/app/components/rich-text/rich-text-editor";
import { RichTextView } from "@/app/components/rich-text/rich-text-view";

interface PlaygroundForm {
  body: string;
}

const LEGACY_BODY = "Dòng một\n\nDòng hai\n- a\n- b";
const EVIL_BODY =
  '<p>An toàn</p><script>window.__xss=1</script><img src=x onerror="window.__xss=1"><a href="javascript:window.__xss=1">bấm</a>';

/** Sân thử RichTextEditor/RichTextView cho người dùng và Playwright. */
export function RichTextPlayground() {
  const { control, reset, formState } = useForm<PlaygroundForm>({
    defaultValues: { body: "" },
  });
  const [disabled, setDisabled] = useState(false);
  const [invalid, setInvalid] = useState(false);
  const body = useWatch({ control, name: "body" });

  return (
    <main className="mx-auto max-w-3xl space-y-6 p-6">
      <h1 className="text-xl font-semibold">Thử trình soạn thảo văn bản</h1>

      <div className="flex flex-wrap gap-2">
        <Button type="button" variant="outline" data-testid="btn-legacy" onClick={() => reset({ body: LEGACY_BODY })}>
          Nạp nội dung cũ
        </Button>
        <Button type="button" variant="outline" data-testid="btn-evil" onClick={() => reset({ body: EVIL_BODY })}>
          Nạp HTML độc hại
        </Button>
        <Button type="button" variant="outline" data-testid="btn-disabled" onClick={() => setDisabled((v) => !v)}>
          {disabled ? "Bật lại soạn thảo" : "Tắt soạn thảo"}
        </Button>
        <Button type="button" variant="outline" data-testid="btn-invalid" onClick={() => setInvalid((v) => !v)}>
          {invalid ? "Bỏ trạng thái lỗi" : "Bật trạng thái lỗi"}
        </Button>
      </div>

      <p className="text-sm">
        Form đã thay đổi: <span data-testid="dirty-flag">{String(formState.isDirty)}</span>
      </p>

      <div data-testid="editor-main">
        <Controller
          name="body"
          control={control}
          render={({ field }) => (
            <RichTextEditor
              id="playground-body"
              label="Mô tả thử"
              value={field.value}
              onChange={field.onChange}
              onBlur={field.onBlur}
              maxLength={100}
              disabled={disabled}
              invalid={invalid}
            />
          )}
        />
      </div>

      <section className="space-y-2">
        <h2 className="text-sm font-medium">HTML thô</h2>
        <pre data-testid="raw-output" className="overflow-x-auto rounded-md border bg-muted/40 p-3 text-xs whitespace-pre-wrap">
          {body}
        </pre>
      </section>

      <section className="space-y-2">
        <h2 className="text-sm font-medium">Hiển thị</h2>
        <div data-testid="live-view" className="rounded-md border p-3">
          <RichTextView value={body} />
        </div>
      </section>
    </main>
  );
}
