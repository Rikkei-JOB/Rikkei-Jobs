"use client";

import * as React from "react";
import {
  DndContext,
  KeyboardSensor,
  PointerSensor,
  TouchSensor,
  useDraggable,
  useDroppable,
  useSensor,
  useSensors,
  type Announcements,
  type DragEndEvent,
  type ScreenReaderInstructions,
  type UniqueIdentifier,
} from "@dnd-kit/core";
import { ChevronLeft, ChevronRight, Loader2, X } from "lucide-react";
import { cn } from "cn";
import { Button } from "@/app/components/ui/button";
import { MAX_INTRO_IMAGES, validateIntroImageFile } from "@/schemas/image.schema";
import { getErrorMessage } from "@/services/api";
import { CLOUDINARY_UPLOAD_FAILED, cloudinaryService } from "@/services/cloudinary.service";

export interface ImageGalleryFieldProps {
  /** id của nút "Thêm ảnh"; input file ẩn dùng data-testid={`${id}-input`}. */
  id: string;
  /** Tiền tố alt cho từng ảnh: `${altPrefix} ${i + 1}`. */
  altPrefix: string;
  value: string[];
  onChange: (next: string[]) => void;
  onBlur?: () => void;
  disabled?: boolean;
  invalid?: boolean;
  /** id phần tử mô tả thêm cho nút "Thêm ảnh", ví dụ thông báo lỗi. */
  describedBy?: string;
  /** Số ảnh tối đa, mặc định MAX_INTRO_IMAGES (8). */
  max?: number;
  onUploadingChange?: (uploading: boolean) => void;
}

/** Nơi cần đưa focus bàn phím sau khi danh sách ảnh được vẽ lại. */
type PendingFocus = { index: number; action: "left" | "right" | "remove" } | { add: true };

interface PendingUpload {
  id: string;
  previewUrl: string;
}

const TILE_ACTION_BUTTON_CLASS =
  "inline-flex size-7 cursor-pointer items-center justify-center rounded-md border border-border/80 bg-white/95 text-foreground shadow-xs transition-colors outline-none hover:bg-white hover:text-primary focus-visible:border-ring focus-visible:ring-2 focus-visible:ring-ring/40 disabled:pointer-events-none disabled:opacity-45";

/** Trả về mảng mới sau khi chuyển phần tử từ vị trí `from` sang `to`, không sửa mảng gốc. */
export function moveItem<T>(list: readonly T[], from: number, to: number): T[] {
  const next = [...list];
  if (from < 0 || from >= next.length || to < 0 || to >= next.length || from === to) {
    return next;
  }
  const [moved] = next.splice(from, 1);
  next.splice(to, 0, moved);
  return next;
}

const SCREEN_READER_INSTRUCTIONS: ScreenReaderInstructions = {
  draggable:
    "Để đổi thứ tự ảnh, nhấn Space hoặc Enter để nhấc ảnh, dùng phím mũi tên để di chuyển, nhấn Space hoặc Enter để thả, Esc để huỷ.",
};

/** Thông báo kéo thả cho trình đọc màn hình: gọi ảnh theo số thứ tự, không đọc URL. */
function dragAnnouncements(list: readonly string[]): Announcements {
  const position = (id: UniqueIdentifier) => list.indexOf(String(id)) + 1;
  return {
    onDragStart: ({ active }) => `Đã nhấc ảnh ${position(active.id)}.`,
    onDragOver: ({ active, over }) =>
      over
        ? `Ảnh ${position(active.id)} đang ở trên vị trí ${position(over.id)}.`
        : `Ảnh ${position(active.id)} không ở trên vị trí nào.`,
    onDragEnd: ({ active, over }) =>
      over
        ? `Đã chuyển ảnh ${position(active.id)} tới vị trí ${position(over.id)}.`
        : `Đã thả ảnh ${position(active.id)}.`,
    onDragCancel: ({ active }) => `Đã huỷ kéo ảnh ${position(active.id)}.`,
  };
}

interface GalleryImageItemProps {
  url: string;
  index: number;
  total: number;
  altPrefix: string;
  disabled: boolean;
  dragDisabled: boolean;
  onMoveLeft: (index: number) => void;
  onMoveRight: (index: number) => void;
  onRemove: (index: number) => void;
}

function GalleryImageItem({
  url,
  index,
  total,
  altPrefix,
  disabled,
  dragDisabled,
  onMoveLeft,
  onMoveRight,
  onRemove,
}: GalleryImageItemProps) {
  const [failedForUrl, setFailedForUrl] = React.useState<string | null>(null);
  const failed = failedForUrl === url;

  const {
    attributes,
    listeners,
    setNodeRef: setDraggableRef,
    setActivatorNodeRef,
    transform,
    isDragging,
  } = useDraggable({
    id: url,
    disabled: dragDisabled,
  });
  const { setNodeRef: setDroppableRef, isOver } = useDroppable({
    id: url,
    disabled: dragDisabled,
  });

  const setTileRef = React.useCallback(
    (node: HTMLLIElement | null) => {
      setDraggableRef(node);
      setDroppableRef(node);
    },
    [setDraggableRef, setDroppableRef],
  );

  return (
    <li
      ref={setTileRef}
      data-image-tile
      style={
        transform
          ? {
              transform: `translate3d(${transform.x}px, ${transform.y}px, 0)`,
              zIndex: 10,
            }
          : undefined
      }
      className={cn(
        "relative aspect-[4/3] overflow-hidden rounded-lg border bg-muted transition-colors",
        isOver ? "border-ring ring-2 ring-ring/25" : "border-border",
        isDragging && "opacity-80 shadow-md",
      )}
    >
      {/* Chỉ đặt listeners kéo thả lên vùng ảnh để các nút bên dưới không kích hoạt kéo. */}
      <div
        ref={setActivatorNodeRef}
        {...attributes}
        {...listeners}
        aria-label={`Kéo để đổi vị trí ${altPrefix} ${index + 1}`}
        className={cn(
          "size-full outline-none focus-visible:ring-2 focus-visible:ring-ring focus-visible:ring-inset",
          !dragDisabled && "cursor-grab active:cursor-grabbing",
        )}
      >
        {failed ? (
          <div className="flex size-full items-center justify-center p-2 text-center text-xs text-muted-foreground">
            Không hiển thị được ảnh
          </div>
        ) : (
          /* eslint-disable-next-line @next/next/no-img-element */
          <img
            src={url}
            alt={`${altPrefix} ${index + 1}`}
            loading="lazy"
            draggable={false}
            onError={() => setFailedForUrl(url)}
            className="size-full object-cover select-none"
          />
        )}
      </div>

      {index === 0 ? (
        <span className="pointer-events-none absolute top-1.5 left-1.5 rounded-md bg-black/70 px-2 py-0.5 text-[11px] font-medium text-white">
          Ảnh đại diện
        </span>
      ) : null}

      <div className="absolute right-1.5 bottom-1.5 flex items-center gap-1">
        <button
          type="button"
          aria-label={`Đưa ảnh ${index + 1} sang trái`}
          data-action="left"
          disabled={disabled || index === 0}
          onClick={() => onMoveLeft(index)}
          className={TILE_ACTION_BUTTON_CLASS}
        >
          <ChevronLeft className="size-4" aria-hidden="true" />
        </button>
        <button
          type="button"
          aria-label={`Đưa ảnh ${index + 1} sang phải`}
          data-action="right"
          disabled={disabled || index === total - 1}
          onClick={() => onMoveRight(index)}
          className={TILE_ACTION_BUTTON_CLASS}
        >
          <ChevronRight className="size-4" aria-hidden="true" />
        </button>
        <button
          type="button"
          aria-label={`Xoá ảnh ${index + 1}`}
          data-action="remove"
          disabled={disabled}
          onClick={() => onRemove(index)}
          className={cn(
            TILE_ACTION_BUTTON_CLASS,
            "hover:border-destructive/30 hover:bg-[#FEF2F2] hover:text-destructive",
          )}
        >
          <X className="size-4" aria-hidden="true" />
        </button>
      </div>
    </li>
  );
}

/** Ô nhập danh sách ảnh giới thiệu dùng chung cho hồ sơ công ty và JD (ký backend + tải thẳng lên Cloudinary). */
export function ImageGalleryField({
  id,
  altPrefix,
  value,
  onChange,
  onBlur,
  disabled = false,
  invalid = false,
  describedBy,
  max = MAX_INTRO_IMAGES,
  onUploadingChange,
}: ImageGalleryFieldProps) {
  const inputRef = React.useRef<HTMLInputElement>(null);
  const containerRef = React.useRef<HTMLDivElement>(null);
  const pendingFocusRef = React.useRef<PendingFocus | null>(null);
  const [pendingUploads, setPendingUploads] = React.useState<PendingUpload[]>([]);
  const [error, setError] = React.useState<string | null>(null);

  // Luôn giữ tham chiếu mới nhất để khi lượt tải bất đồng bộ hoàn tất không làm mất thao tác xoá/sắp xếp của HR.
  const valueRef = React.useRef<string[]>(value);
  const onChangeRef = React.useRef(onChange);
  const onUploadingChangeRef = React.useRef(onUploadingChange);
  React.useEffect(() => {
    valueRef.current = value;
  }, [value]);
  React.useEffect(() => {
    onChangeRef.current = onChange;
    onUploadingChangeRef.current = onUploadingChange;
  });

  const controllerRef = React.useRef<AbortController | null>(null);
  const mountedRef = React.useRef(false);
  const uploadingCountRef = React.useRef(0);
  const nextPendingIdRef = React.useRef(0);
  const activePreviewUrlsRef = React.useRef<Set<string>>(new Set());

  React.useEffect(() => {
    mountedRef.current = true;
    const controller = new AbortController();
    controllerRef.current = controller;
    const activeUrls = activePreviewUrlsRef.current;

    return () => {
      mountedRef.current = false;
      controller.abort();
      for (const previewUrl of activeUrls) {
        URL.revokeObjectURL(previewUrl);
      }
      activeUrls.clear();
      if (uploadingCountRef.current > 0) {
        uploadingCountRef.current = 0;
        onUploadingChangeRef.current?.(false);
      }
    };
  }, []);

  const sensors = useSensors(
    useSensor(PointerSensor, { activationConstraint: { distance: 8 } }),
    useSensor(TouchSensor, { activationConstraint: { delay: 200, tolerance: 6 } }),
    useSensor(KeyboardSensor),
  );

  function commitChange(next: string[]) {
    valueRef.current = next;
    onChangeRef.current(next);
  }

  // Đổi thứ tự/xoá làm nút đang focus bị di chuyển, khoá hoặc gỡ khỏi DOM nên phải đặt lại focus.
  // - Đổi thứ tự: focus nút cùng hướng của ảnh vừa chuyển; nếu nút đó bị khoá (ảnh tới mép) thì nút hướng ngược lại.
  // - Xoá: focus nút Xoá của ô vừa dồn vào vị trí đó, nếu không có thì ô liền trước, cuối cùng là nút Thêm ảnh.
  React.useLayoutEffect(() => {
    const pending = pendingFocusRef.current;
    const container = containerRef.current;
    if (!pending || !container) return;
    pendingFocusRef.current = null;

    const addButton = container.querySelector<HTMLButtonElement>("[data-gallery-add]");
    if ("add" in pending) {
      addButton?.focus();
      return;
    }

    const tiles = container.querySelectorAll("li[data-image-tile]");
    const button = (action: "left" | "right" | "remove") =>
      tiles[pending.index]?.querySelector<HTMLButtonElement>(`[data-action="${action}"]`);
    let target = button(pending.action);
    if (target?.disabled && pending.action !== "remove") {
      target = button(pending.action === "left" ? "right" : "left");
    }
    target?.focus();
  }, [value]);

  function handleMoveLeft(index: number) {
    if (disabled || index <= 0) return;
    pendingFocusRef.current = { index: index - 1, action: "left" };
    commitChange(moveItem(value, index, index - 1));
  }

  function handleMoveRight(index: number) {
    if (disabled || index >= value.length - 1) return;
    pendingFocusRef.current = { index: index + 1, action: "right" };
    commitChange(moveItem(value, index, index + 1));
  }

  function handleRemove(index: number) {
    if (disabled) return;
    const remaining = value.length - 1;
    pendingFocusRef.current =
      remaining > 0 ? { index: Math.min(index, remaining - 1), action: "remove" } : { add: true };
    commitChange(value.filter((_, idx) => idx !== index));
  }

  function handleDragEnd({ active, over }: DragEndEvent) {
    if (disabled || pendingUploads.length > 0 || !over) return;
    const from = value.indexOf(String(active.id));
    const to = value.indexOf(String(over?.id));
    if (from >= 0 && to >= 0 && from !== to) {
      commitChange(moveItem(value, from, to));
    }
  }

  async function uploadBatch(files: File[]) {
    let controller = controllerRef.current;
    if (!controller || controller.signal.aborted) {
      controller = new AbortController();
      controllerRef.current = controller;
    }

    const batchPending: PendingUpload[] = files.map((file) => {
      nextPendingIdRef.current += 1;
      const previewUrl = URL.createObjectURL(file);
      activePreviewUrlsRef.current.add(previewUrl);
      return { id: `pending-${nextPendingIdRef.current}`, previewUrl };
    });

    const wasUploading = uploadingCountRef.current > 0;
    uploadingCountRef.current += batchPending.length;
    if (!wasUploading) {
      onUploadingChangeRef.current?.(true);
    }
    setPendingUploads((prev) => [...prev, ...batchPending]);

    const revokeBatchUrls = () => {
      for (const item of batchPending) {
        if (activePreviewUrlsRef.current.delete(item.previewUrl)) {
          URL.revokeObjectURL(item.previewUrl);
        }
      }
    };

    const finishBatchPending = () => {
      uploadingCountRef.current = Math.max(0, uploadingCountRef.current - batchPending.length);
      const batchIds = new Set(batchPending.map((item) => item.id));
      setPendingUploads((prev) => prev.filter((item) => !batchIds.has(item.id)));
      if (uploadingCountRef.current === 0) {
        onUploadingChangeRef.current?.(false);
      }
    };

    let signature;
    try {
      signature = await cloudinaryService.sign();
    } catch (signError) {
      revokeBatchUrls();
      if (!mountedRef.current || controller.signal.aborted) return;
      finishBatchPending();
      setError(getErrorMessage(signError));
      return;
    }

    if (!mountedRef.current || controller.signal.aborted) {
      revokeBatchUrls();
      return;
    }

    const results = await Promise.allSettled(
      files.map((file) => cloudinaryService.upload(file, signature, controller.signal)),
    );

    revokeBatchUrls();
    if (!mountedRef.current || controller.signal.aborted) return;

    const uploadedUrls: string[] = [];
    let hasUploadFailure = false;
    for (const result of results) {
      if (result.status === "fulfilled") {
        uploadedUrls.push(result.value);
      } else {
        const reason: unknown = result.reason;
        const isAbort = reason instanceof DOMException && reason.name === "AbortError";
        if (!isAbort) {
          hasUploadFailure = true;
        }
      }
    }

    if (uploadedUrls.length > 0) {
      commitChange([...valueRef.current, ...uploadedUrls]);
    }
    if (hasUploadFailure) {
      setError(CLOUDINARY_UPLOAD_FAILED);
    }
    finishBatchPending();
  }

  function handleFileChange(event: React.ChangeEvent<HTMLInputElement>) {
    const selected = Array.from(event.target.files ?? []);
    // Xoá giá trị để chọn lại cùng một tệp vẫn kích hoạt onChange.
    event.target.value = "";
    if (disabled || selected.length === 0) return;

    const remaining = Math.max(0, max - valueRef.current.length - uploadingCountRef.current);
    const validFiles: File[] = [];
    let firstInvalidError: string | null = null;

    for (const file of selected) {
      const invalidMessage = validateIntroImageFile(file);
      if (invalidMessage) {
        if (firstInvalidError === null) {
          firstInvalidError = `${file.name}: ${invalidMessage}`;
        }
      } else {
        validFiles.push(file);
      }
    }

    let selectionError = firstInvalidError;
    let filesToUpload = validFiles;
    if (validFiles.length > remaining) {
      filesToUpload = validFiles.slice(0, remaining);
      if (selectionError === null) {
        selectionError = `Tối đa ${max} ảnh`;
      }
    }

    setError(selectionError);
    if (filesToUpload.length === 0) return;

    void uploadBatch(filesToUpload);
  }

  const announcements = React.useMemo(() => dragAnnouncements(value), [value]);
  const isUploading = pendingUploads.length > 0;
  const hasTiles = value.length > 0 || isUploading;

  return (
    <div
      ref={containerRef}
      className={cn(
        "space-y-3 rounded-lg border p-3",
        invalid ? "border-destructive" : "border-border",
      )}
    >
      <input
        ref={inputRef}
        type="file"
        accept="image/jpeg,image/png"
        multiple
        disabled={disabled}
        className="hidden"
        onChange={handleFileChange}
        data-testid={`${id}-input`}
      />

      {hasTiles ? (
        <DndContext
          id={`${id}-dnd`}
          sensors={sensors}
          onDragEnd={handleDragEnd}
          accessibility={{ announcements, screenReaderInstructions: SCREEN_READER_INSTRUCTIONS }}
        >
          <ul className="grid grid-cols-2 gap-2 sm:grid-cols-4">
            {value.map((url, index) => (
              <GalleryImageItem
                key={value.indexOf(url) === index ? url : `${url}#${index}`}
                url={url}
                index={index}
                total={value.length}
                altPrefix={altPrefix}
                disabled={disabled}
                dragDisabled={disabled || isUploading}
                onMoveLeft={handleMoveLeft}
                onMoveRight={handleMoveRight}
                onRemove={handleRemove}
              />
            ))}
            {pendingUploads.map((pending) => (
              <li
                key={pending.id}
                className="relative aspect-[4/3] overflow-hidden rounded-lg border border-border bg-muted"
              >
                {/* eslint-disable-next-line @next/next/no-img-element */}
                <img
                  src={pending.previewUrl}
                  alt="Ảnh xem trước đang tải"
                  className="size-full object-cover opacity-60"
                />
                <div className="absolute inset-0 flex items-center justify-center bg-black/25">
                  <Loader2 className="size-6 animate-spin text-white" aria-hidden="true" />
                </div>
              </li>
            ))}
          </ul>
        </DndContext>
      ) : null}

      <div className="space-y-1.5">
        {value.length < max ? (
          <Button
            type="button"
            variant="outline"
            size="sm"
            id={id}
            data-gallery-add
            // Nhãn của FormField trỏ tới nút này; giữ tên truy cập đúng với chữ hiển thị.
            aria-label="Thêm ảnh"
            aria-describedby={[`${id}-hint`, describedBy].filter(Boolean).join(" ")}
            disabled={disabled}
            aria-invalid={invalid}
            onBlur={onBlur}
            onClick={() => inputRef.current?.click()}
          >
            Thêm ảnh
          </Button>
        ) : (
          <p className="text-xs font-medium text-muted-foreground">{`Đã đủ ${max} ảnh`}</p>
        )}

        <p id={`${id}-hint`} className="text-xs text-muted-foreground">
          {`JPG hoặc PNG, tối đa 2MB mỗi ảnh, tối đa ${max} ảnh. Ảnh đầu tiên là ảnh đại diện. Kéo thả hoặc dùng nút mũi tên để đổi thứ tự.`}
        </p>

        {isUploading ? (
          <p role="status" className="text-xs text-muted-foreground">
            {`Đang tải ${pendingUploads.length} ảnh...`}
          </p>
        ) : null}

        {error ? (
          <p role="alert" className="text-xs/relaxed text-destructive">
            {error}
          </p>
        ) : null}
      </div>
    </div>
  );
}
