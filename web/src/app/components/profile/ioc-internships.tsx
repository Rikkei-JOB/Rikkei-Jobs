"use client";

import { useEffect, useState } from "react";
import { GraduationCap, RefreshCw } from "lucide-react";
import { Card, CardContent, CardHeader } from "@/app/components/ui/card";
import { Button } from "@/app/components/ui/button";
import { Alert } from "@/app/components/ui/alert";
import type { Internship } from "@/interface/internship";
import { internshipService } from "@/services/internship.service";
import { getErrorMessage } from "@/services/api";
import { META, SECONDARY_CTA } from "./display";

function date(value: string | null) {
  if (!value) return "Chưa có";
  const [year, month, day] = value.split("-");
  return `${day}/${month}/${year}`;
}

export function IocInternships({ userId }: { userId?: string }) {
  const [items, setItems] = useState<Internship[] | null>(null);
  const [error, setError] = useState("");
  const [revision, setRevision] = useState(0);
  useEffect(() => {
    let active = true;
    (userId ? internshipService.ofUser(userId) : internshipService.mine())
      .then(data => { if (active) { setItems(data); setError(""); } })
      .catch(cause => { if (active) setError(getErrorMessage(cause, "Không thể tải thông tin thực tập IOC.")); });
    return () => { active = false; };
  }, [userId, revision]);
  const latest = items?.reduce<string | null>((last, item) =>
    last === null || item.syncedAt > last ? item.syncedAt : last, null);
  return <section aria-label="Thực tập IOC">
    <Card>
      <CardHeader>
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div>
            <h2 className="text-xl leading-7 font-semibold text-heading">Thực tập IOC</h2>
            <p className={`mt-1 ${META}`}>{userId ? "Quá trình thực tập và kết quả nghiệm thu của ứng viên." : "Quá trình thực tập và kết quả nghiệm thu của bạn."}</p>
          </div>
          <Button variant="outline" className={SECONDARY_CTA} onClick={() => {
            setError(""); setRevision(value => value + 1);
          }} aria-label="Tải lại thực tập">
            <RefreshCw className="size-4" aria-hidden />Tải lại
          </Button>
        </div>
      </CardHeader>
      <CardContent className="space-y-4">
        {error ? <Alert variant="destructive">{error}</Alert> : null}
        {items === null && !error ? <p role="status" aria-label="Đang tải thực tập IOC" className={META}>Đang tải thực tập IOC…</p> : null}
        {!error && items?.length === 0 ? <div className="flex flex-col items-center gap-2 rounded-xl border border-dashed border-border p-6 text-center text-muted-foreground">
          <GraduationCap className="size-7" aria-hidden />
          <p className="text-sm font-medium">{userId ? "Ứng viên chưa có thông tin thực tập IOC" : "Bạn chưa có thông tin thực tập IOC"}</p>
        </div> : null}
        {items && items.length > 0 ? <ul className="space-y-4">{items.map(item => <li key={item.id} className="min-w-0 rounded-xl border border-border p-4">
          <h3 className="break-words text-lg leading-[26px] font-semibold text-heading">{item.batchName ?? item.batchId}</h3>
          <dl className="mt-3 grid min-w-0 gap-x-6 gap-y-3 text-sm leading-[22px] sm:grid-cols-2">
            <Field label="Nhóm" value={item.groupName ?? "Chưa có"} />
            <Field label="Đề tài" value={item.topicName ?? "Chưa có"} />
            <Field label="Mentor" value={item.mentorEmail ?? "Chưa có"} />
            <Field label="Thời gian" value={`${date(item.startDate)} – ${date(item.endDate)}`} />
            <Field label="Điểm cuối kỳ" value={item.finalScore === null ? "Chưa có" : `${item.finalScore.toLocaleString("vi-VN")} / 10`} />
            <Field label="Task" value={`${item.acceptedTaskCount} task đã nghiệm thu`} />
          </dl>
        </li>)}</ul> : null}
        {latest ? <p className={META}>Đồng bộ gần nhất: {new Date(latest).toLocaleString("vi-VN", { timeZone: "Asia/Ho_Chi_Minh" })}</p> : null}
      </CardContent>
    </Card>
  </section>;
}

function Field({ label, value }: { label: string; value: string }) {
  return <div className="min-w-0">
    <dt className={META}>{label}</dt>
    <dd className="mt-1 text-[var(--body)] [overflow-wrap:anywhere]">{value}</dd>
  </div>;
}
