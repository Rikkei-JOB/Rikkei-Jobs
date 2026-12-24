"use client";
import { useRef, useState, type FormEvent } from "react";
import Link from "next/link";
import { usePathname, useRouter, useSearchParams } from "next/navigation";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import {
  DndContext,
  PointerSensor,
  TouchSensor,
  KeyboardSensor,
  useSensor,
  useSensors,
  useDraggable,
  useDroppable,
  type DragEndEvent,
} from "@dnd-kit/core";
import { ArrowLeft, GripVertical } from "lucide-react";
import { Button, buttonVariants } from "@/app/components/ui/button";
import { SelectMenu } from "@/app/components/ui/select-menu";
import { TaskBanner } from "@/app/components/ui/task-banner";
import { ApplicationStatusBadge } from "@/app/components/applications/application-status-badge";
import { parseOnboardingFilter } from "@/app/components/recruitment/application-navigation";
import {
  APPLICATION_STATUS,
  formatApplicationDate,
  isApplicationStatus,
} from "@/config/application-status";
import { useAuthGuard } from "@/hooks/use-auth-guard";
import { useAuthStore } from "@/hooks/use-auth-store";
import type { ApplicationStatus } from "@/interface/application";
import { ApiError, getErrorMessage } from "@/services/api";
import { hrApplicationService } from "@/services/hr-application.service";
import {
  BOARD_STATUSES,
  recruitmentBoardService,
  type RecruitmentBoard,
  type BoardCard,
  type BoardColumn,
} from "@/services/recruitment-board.service";
import { BoardDrawer } from "./board-drawer";
import "./board.css";
function ApplicantCard({
  item,
  status,
  readOnly,
  busy,
  matchAvailable,
  open,
  move,
}: {
  item: BoardCard;
  status: ApplicationStatus;
  readOnly: boolean;
  busy: boolean;
  matchAvailable: boolean;
  open(id: string): void;
  move(item: BoardCard, from: ApplicationStatus, to: ApplicationStatus): void;
}) {
  const { setNodeRef, setActivatorNodeRef, listeners, attributes, transform } =
    useDraggable({
      id: item.applicationId,
      data: { item, status },
      disabled: readOnly || busy,
    });
  return (
    <article
      ref={setNodeRef}
      className="utb-card"
      aria-busy={busy}
      style={
        transform
          ? {
              transform: `translate3d(${transform.x}px,${transform.y}px,0)`,
              zIndex: 10,
              position: "relative",
            }
          : undefined
      }
    >
      <div className="utb-card-title">
        <button onClick={() => open(item.applicationId)} disabled={busy}>
          {item.candidateName}
        </button>
        {!readOnly && (
          <button
            ref={setActivatorNodeRef}
            {...listeners}
            {...attributes}
            disabled={busy}
            className="utb-handle"
            aria-label={`Kéo ${item.candidateName}`}
          >
            <GripVertical size={20} />
          </button>
        )}
      </div>
      <p className="utb-score">
        {!matchAvailable
          ? "Điểm tạm chưa tải được"
          : item.matchScore == null
            ? "Chưa có điểm"
            : `${item.matchScore}/100`}
      </p>
      {matchAvailable && item.matchComputedAt && (
        <p className="utb-meta">
          Tính lúc {formatApplicationDate(item.matchComputedAt)}
        </p>
      )}
      {item.matchStale && <p className="utb-stale">Cần cập nhật</p>}
      <p className="utb-meta">Nộp {formatApplicationDate(item.appliedAt)}</p>
      {item.nextInterviewAt && (
        <p className="utb-meta">
          Phỏng vấn {formatApplicationDate(item.nextInterviewAt)}
        </p>
      )}
      {status === "HIRED" && <p><ApplicationStatusBadge status={status} onboardConfirmedAt={item.onboardConfirmedAt} /></p>}
      {busy ? (
        <p role="status">Đang xử lý / kiểm tra…</p>
      ) : (
        !readOnly && (
          <SelectMenu
            aria-label={`Chuyển bước ${item.candidateName}`}
            value=""
            placeholder="Chuyển bước"
            onValueChange={(target) =>
              move(item, status, target as ApplicationStatus)
            }
            options={BOARD_STATUSES.filter((s) => s !== status).map((s) => ({
              value: s,
              label: APPLICATION_STATUS[s].label,
            }))}
          />
        )
      )}
    </article>
  );
}
function Column({
  column,
  children,
}: {
  column: BoardColumn;
  children: React.ReactNode;
}) {
  const { setNodeRef, isOver } = useDroppable({ id: column.status });
  return (
    <section
      ref={setNodeRef}
      data-board-column={column.status}
      className={`utb-column ${isOver ? "utb-over" : ""}`}
      aria-label={APPLICATION_STATUS[column.status].label}
    >
      <h2>
        <span className={APPLICATION_STATUS[column.status].className}>
          {APPLICATION_STATUS[column.status].label}
        </span>
        <strong>{column.count}</strong>
      </h2>
      {children}
    </section>
  );
}
export function RecruitmentBoardView(props: {
  jobId: string;
  role: "HR" | "STAFF";
  embedded?: boolean;
}) {
  const token = useAuthStore((s) => s.token);
  return <BoardSession key={`${token}:${props.jobId}`} {...props} />;
}
function BoardSession({
  jobId,
  role,
  embedded = false,
}: {
  jobId: string;
  role: "HR" | "STAFF";
  embedded?: boolean;
}) {
  const allowed = useAuthGuard({ roles: [role] }),
    token = useAuthStore((s) => s.token),
    queryClient = useQueryClient();
  const search = useSearchParams(),
    router = useRouter(),
    pathname = usePathname();
  const rawStatus = embedded ? search.get("status") : null;
  const onboarding = embedded && (!rawStatus || rawStatus === "HIRED")
    ? parseOnboardingFilter(search.get("onboarding")) : undefined;
  const statusFilter = onboarding ? "HIRED" : isApplicationStatus(rawStatus) ? rawStatus : undefined;
  const filters = {
    status: statusFilter,
    onboarding,
    q: search.get("q") || undefined,
    minScore: search.get("minScore") || undefined,
    maxScore: search.get("maxScore") || undefined,
    matchState: search.get("matchState") || "ALL",
  };
  const queryKey = ["recruitment-board", token, jobId, filters] as const;
  const board = useQuery({
    queryKey,
    queryFn: ({ signal }) =>
      recruitmentBoardService.get(jobId, filters, signal),
    enabled: allowed && !!jobId,
    retry: false,
    staleTime: 0,
    refetchOnMount: "always",
  });
  const [error, setError] = useState(""),
    [pending, setPending] = useState<Set<string>>(new Set()),
    [uncertainIds, setUncertainIds] = useState<Set<string>>(new Set()),
    [loading, setLoading] = useState<Set<string>>(new Set()),
    [progress, setProgress] = useState(""),
    [refreshing, setRefreshing] = useState(false);
  const locks = useRef(new Set<string>()),
    refreshLock = useRef(false),
    paginationGeneration = useRef(0),
    pageRequests = useRef(new Map<ApplicationStatus, symbol>());
  const sensors = useSensors(
    useSensor(PointerSensor, { activationConstraint: { distance: 8 } }),
    useSensor(TouchSensor, {
      activationConstraint: { delay: 200, tolerance: 6 },
    }),
    useSensor(KeyboardSensor),
  );
  function url(values: Record<string, string | null>, replace = false) {
    const params = new URLSearchParams(search.toString());
    Object.entries(values).forEach(([k, v]) => {
      if (v) params.set(k, v);
      else params.delete(k);
    });
    (replace ? router.replace : router.push)(`${pathname}?${params}`, {
      scroll: false,
    });
  }
  function apply(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const data = new FormData(event.currentTarget);
    url({
      ...(embedded ? {} : { q: String(data.get("q") || "") }),
      minScore: String(data.get("minScore") || ""),
      maxScore: String(data.get("maxScore") || ""),
      matchState: String(data.get("matchState") || "ALL"),
    });
  }
  function invalidatePagination() {
    paginationGeneration.current++;
    pageRequests.current.clear();
    setLoading(new Set());
  }
  async function reload() {
    invalidatePagination();
    try {
      await queryClient.invalidateQueries({
        queryKey: ["recruitment-board", token, jobId],
      });
      await queryClient.invalidateQueries({
        queryKey: ["board-detail", token, jobId],
      });
    } finally {
      // Also discard pages started while the authoritative read was in flight.
      invalidatePagination();
    }
  }
  async function readAuthoritativeBoard() {
    invalidatePagination();
    try {
      await queryClient.fetchQuery({
        queryKey,
        queryFn: () => recruitmentBoardService.get(jobId, filters),
        staleTime: 0,
      });
    } finally {
      invalidatePagination();
    }
  }
  async function reconcile() {
    setError("");
    try {
      await readAuthoritativeBoard();
      for (const id of uncertainIds) locks.current.delete(id);
      setUncertainIds((ids) => new Set([...ids].filter((id) => !uncertainIds.has(id))));
      setPending(new Set(locks.current));
    } catch (reason) {
      setError(getErrorMessage(reason));
    }
  }
  async function move(
    item: BoardCard,
    from: ApplicationStatus,
    to: ApplicationStatus,
  ) {
    if (
      locks.current.has(item.applicationId) ||
      from === to ||
      role !== "HR" ||
      board.data?.readOnly
    )
      return;
    if (from === "INTERVIEW" && to === "OFFER") {
      url({ applicationId: item.applicationId, boardTab: "offer" });
      return;
    }
    if (
      to === "HIRED" ||
      from === "HIRED" ||
      (from === "OFFER" && to !== "REJECTED")
    ) {
      setError(
        "Ứng viên chấp nhận offer sẽ chuyển sang Nhận việc. HR chỉ xác nhận đi làm trong hồ sơ đã nhận việc.",
      );
      return;
    }
    locks.current.add(item.applicationId);
    invalidatePagination();
    setPending(new Set(locks.current));
    setError("");
    await queryClient.cancelQueries({ queryKey });
    const shift = (
      data: RecruitmentBoard | undefined,
      source: ApplicationStatus,
      target: ApplicationStatus,
    ) =>
      data && {
        ...data,
        columns: data.columns.map((c) =>
          c.status === source
            ? {
                ...c,
                count: Math.max(0, c.count - 1),
                items: c.items.filter(
                  (i) => i.applicationId !== item.applicationId,
                ),
              }
            : c.status === target
              ? {
                  ...c,
                  count: c.count + 1,
                  items: [
                    item,
                    ...c.items.filter(
                      (i) => i.applicationId !== item.applicationId,
                    ),
                  ],
                }
              : c,
        ),
      };
    queryClient.setQueryData<RecruitmentBoard>(queryKey, (data) =>
      shift(data, from, to),
    );
    try {
      await hrApplicationService.transition(item.applicationId, to);
      await reload();
    } catch (reason) {
      if (reason instanceof ApiError && reason.status === 0) {
        setError(
          "Chưa rõ kết quả. Đang kiểm tra máy chủ trước khi cho gửi lại…",
        );
        try {
          await hrApplicationService.detail(item.applicationId);
          await readAuthoritativeBoard();
          setError(
            "Đã kiểm tra lại trạng thái hồ sơ. Không tự gửi lại thao tác.",
          );
        } catch {
          setError(
            "Chưa thể xác định kết quả. Tải lại bảng để kiểm tra trước khi gửi lại.",
          );
          setUncertainIds((ids) => new Set(ids).add(item.applicationId));
          return;
        }
      } else {
        queryClient.setQueryData<RecruitmentBoard>(queryKey, (data) =>
          data?.columns
            .find((c) => c.status === to)
            ?.items.some((i) => i === item)
            ? shift(data, to, from)
            : data,
        );
        setError(getErrorMessage(reason));
        if (reason instanceof ApiError && reason.status === 409) await reload();
      }
    }
    locks.current.delete(item.applicationId);
    setPending(new Set(locks.current));
  }
  async function more(status: ApplicationStatus, cursor?: string) {
    if (pageRequests.current.has(status)) return;
    const key = queryKey;
    const generation = paginationGeneration.current;
    const request = Symbol(status);
    pageRequests.current.set(status, request);
    const isCurrent = () =>
      paginationGeneration.current === generation &&
      pageRequests.current.get(status) === request;
    setLoading((v) => new Set(v).add(status));
    setError("");
    try {
      const result = await queryClient.fetchQuery({
        queryKey: [...key, "page", generation, status, cursor],
        queryFn: ({ signal }) =>
          recruitmentBoardService.get(
            jobId,
            { ...filters, status, cursor },
            signal,
          ),
        staleTime: 0,
      });
      if (!isCurrent()) return;
      const incoming = result.columns.find((c) => c.status === status);
      if (incoming)
        queryClient.setQueryData<RecruitmentBoard>(
          key,
          (data) =>
            data && {
              ...data,
              columns: [
                ...data.columns.filter((c) => c.status !== status),
                {
                  ...incoming,
                  items: cursor
                    ? [
                        ...(data.columns.find((c) => c.status === status)
                          ?.items ?? []),
                        ...incoming.items,
                      ].filter(
                        (item, index, all) =>
                          all.findIndex(
                            (i) => i.applicationId === item.applicationId,
                          ) === index,
                      )
                    : incoming.items,
                },
              ],
            },
        );
    } catch (reason) {
      if (isCurrent()) setError(getErrorMessage(reason));
    } finally {
      if (isCurrent()) {
        pageRequests.current.delete(status);
        setLoading((v) => {
          const next = new Set(v);
          next.delete(status);
          return next;
        });
      }
    }
  }
  async function refresh() {
    if (refreshLock.current) return;
    refreshLock.current = true;
    invalidatePagination();
    setRefreshing(true);
    setError("");
    let cursor: string | undefined,
      processed = 0,
      failed = 0;
    try {
      do {
        const result = await recruitmentBoardService.refresh(jobId, cursor);
        processed += result.processed;
        failed += result.failedCount;
        setProgress(
          `Đã cập nhật ${processed}/${result.total} · ${failed} chưa cập nhật`,
        );
        if (result.done) break;
        if (!result.nextCursor || result.nextCursor === cursor)
          throw new Error("Không nhận được trang cập nhật tiếp theo.");
        cursor = result.nextCursor;
      } while (useAuthStore.getState().token === token);
      await reload();
    } catch (reason) {
      setError(getErrorMessage(reason));
      await reload();
    } finally {
      refreshLock.current = false;
      setRefreshing(false);
    }
  }
  if (!allowed) return null;
  const data = board.data,
    readOnly = role !== "HR" || !!data?.readOnly;
  const renderColumn = (column: BoardColumn) => (
    <Column key={column.status} column={column}>
      {column.items.map((item) => (
        <ApplicantCard
          key={item.applicationId}
          item={item}
          status={column.status}
          readOnly={readOnly || column.status === "WITHDRAWN"}
          busy={pending.has(item.applicationId)}
          matchAvailable={data?.matchDataAvailable ?? false}
          open={(id) => url({ applicationId: id, boardTab: null })}
          move={move}
        />
      ))}
      {column.items.length === 0 && (
        <p className="utb-empty">Chưa có hồ sơ phù hợp</p>
      )}
      {column.hasMore && (
        <>
          <p className="utb-meta">
            Đang hiển thị {column.items.length}/{column.count}
          </p>
          <Button
            variant="outline"
            disabled={loading.has(column.status) || !column.nextCursor}
            onClick={() =>
              void more(column.status, column.nextCursor ?? undefined)
            }
          >
            Xem thêm {APPLICATION_STATUS[column.status].label}
          </Button>
        </>
      )}
    </Column>
  );
  return (
    <div className="utb-page">
      {role === "HR" && !embedded && (
        <div>
          <Link href={`/hr/recruitment/jobs/${encodeURIComponent(jobId)}?view=board&${search}`} className={buttonVariants({ variant: "outline", size: "sm" })}>
            <ArrowLeft aria-hidden="true" className="size-4" />
            Hồ sơ ứng tuyển
          </Link>
        </div>
      )}
      {!embedded && <TaskBanner
        eyebrow="QUẢN LÝ TUYỂN DỤNG"
        title={data?.jobTitle || "Bảng tuyển dụng"}
        description={`${data?.companyName ?? ""} · Điểm tính gần nhất`}
        illustration="applications"
        compact
      />}
      {readOnly && <p className="utb-readonly">Chỉ đọc</p>}
      <form
        key={JSON.stringify(filters)}
        onSubmit={apply}
        className="utb-toolbar"
      >
        {!embedded && <label>
          Tìm tên ứng viên
          <input name="q" defaultValue={filters.q} placeholder="Tên ứng viên" />
        </label>}
        <label>
          Điểm từ
          <input
            name="minScore"
            type="number"
            min="0"
            max="100"
            defaultValue={filters.minScore}
          />
        </label>
        <label>
          Điểm đến
          <input
            name="maxScore"
            type="number"
            min="0"
            max="100"
            defaultValue={filters.maxScore}
          />
        </label>
        <label>
          Trạng thái điểm
          <SelectMenu
            name="matchState"
            value={filters.matchState}
            onValueChange={(v) => url({ matchState: v }, true)}
            options={[
              { value: "ALL", label: "Tất cả" },
              { value: "AVAILABLE", label: "Có điểm" },
              { value: "MISSING", label: "Chưa có điểm" },
              { value: "STALE", label: "Cần cập nhật" },
            ]}
          />
        </label>
        <Button type="submit">Áp dụng bộ lọc</Button>
        <Button
          type="button"
          variant="outline"
          disabled={refreshing || !data}
          onClick={refresh}
        >
          {refreshing ? "Đang cập nhật…" : "Cập nhật điểm toàn JD"}
        </Button>
      </form>
      <p className="utb-meta">
        Điểm có thể thay đổi khi hồ sơ hoặc JD được cập nhật. Ngày tính cho biết
        lần cập nhật gần nhất.
      </p>
      {progress && <p role="status">{progress}</p>}
      {error && (
        <div role="alert" className="utb-error">
          {error}
        </div>
      )}
      {uncertainIds.size > 0 && (
        <Button variant="outline" onClick={() => void reconcile()}>
          Kiểm tra lại trạng thái
        </Button>
      )}
      {board.isPending && <p role="status">Đang tải bảng…</p>}
      {board.error && (
        <div role="alert" className="utb-error">
          {getErrorMessage(board.error)}
          <Button variant="outline" onClick={() => void board.refetch()}>
            Thử lại
          </Button>
          <Button
            variant="ghost"
            onClick={() =>
              url({ minScore: null, maxScore: null, matchState: null }, true)
            }
          >
            Bỏ lọc điểm
          </Button>
        </div>
      )}
      {data && (
        <>
          {!data.matchDataAvailable && (
            <p role="alert" className="utb-error">
              Tạm thời không tải được điểm. Các thao tác tuyển dụng vẫn sử dụng
              được.
            </p>
          )}
          <DndContext
            sensors={sensors}
            onDragEnd={(event: DragEndEvent) => {
              const source = event.active.data.current;
              if (
                source &&
                event.over &&
                BOARD_STATUSES.includes(event.over.id as ApplicationStatus)
              )
                void move(
                  source.item,
                  source.status,
                  event.over.id as ApplicationStatus,
                );
            }}
          >
            <div
              className="utb-board"
              role="region"
              aria-label="Bảng tuyển dụng"
              tabIndex={0}
            >
              <div className="utb-columns">
                {BOARD_STATUSES.filter(status => !statusFilter || statusFilter === status).map((status) =>
                  renderColumn(
                    data.columns.find((c) => c.status === status) ?? {
                      status,
                      count: 0,
                      hasMore: false,
                      nextCursor: null,
                      items: [],
                    },
                  ),
                )}
              </div>
            </div>
          </DndContext>
          {(!statusFilter || statusFilter === "WITHDRAWN") && <Button variant="outline" onClick={() => void more("WITHDRAWN")}>
            Đã rút ({data.withdrawnCount})
          </Button>}
          {(!statusFilter || statusFilter === "WITHDRAWN") && data.columns.find((c) => c.status === "WITHDRAWN") && (
            <div className="utb-withdrawn">
              {renderColumn(
                data.columns.find((c) => c.status === "WITHDRAWN")!,
              )}
            </div>
          )}
        </>
      )}
      {search.get("applicationId") && (
        <BoardDrawer
          key={`${token}:${jobId}:${search.get("applicationId")}`}
          id={search.get("applicationId")!}
          jobId={jobId}
          token={token}
          readOnly={readOnly}
          initialTab={search.get("boardTab") || "profile"}
          onClose={() => url({ applicationId: null, boardTab: null })}
          onChanged={() => void reload()}
        />
      )}
    </div>
  );
}
