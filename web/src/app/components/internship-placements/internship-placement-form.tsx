"use client";

import type {UseQueryResult} from '@tanstack/react-query';
import {ArrowRight,UserRoundPlus} from 'lucide-react';
import {Button} from '@/app/components/ui/button';
import type {BatchOption,InternshipDemand,PlacementCandidate,PlacementPage} from '@/interface/internship-placement';
import {getErrorMessage} from '@/services/api';

interface Props {
  job?:InternshipDemand;userId:string;batchId:string;candidatePage:number;
  candidates:UseQueryResult<PlacementPage<PlacementCandidate>,Error>;batches:UseQueryResult<BatchOption[],Error>;
  pending:boolean;disabled:boolean;error:unknown;
  onUser:(id:string)=>void;onBatch:(id:string)=>void;onPage:(page:number)=>void;onPlace:()=>void;
}
const control='mt-2 min-h-11 w-full min-w-0 rounded-lg border border-input bg-background px-3 text-sm outline-none focus-visible:ring-2 focus-visible:ring-ring disabled:opacity-60';
export function InternshipPlacementForm({job,userId,batchId,candidatePage,candidates,batches,pending,disabled,error,onUser,onBatch,onPage,onPlace}:Props){
  const candidate=candidates.data?.items.find(c=>c.userId===userId),batch=batches.data?.find(b=>b.batchId===batchId);
  return <aside className="h-fit min-w-0 rounded-2xl border bg-card p-5 lg:sticky" style={{top:'var(--app-sticky-offset, 96px)'}} aria-labelledby="placement-title">
    <div className="mb-5 flex items-center gap-3"><span className="rounded-xl bg-primary/10 p-2.5 text-primary"><UserRoundPlus className="size-5" aria-hidden="true"/></span><div><h2 id="placement-title" className="text-lg font-semibold text-heading">Ghép ứng viên</h2><p className="text-xs text-muted-foreground">Phân công vào đợt IOC</p></div></div>
    {!job?<div className="rounded-xl border border-dashed p-6 text-center"><p className="font-medium">Chọn một nhu cầu để bắt đầu ghép ứng viên.</p><p className="mt-2 text-sm text-muted-foreground">Thông tin JD và các ứng viên đã nhận việc sẽ hiển thị tại đây.</p></div>:<>
      <div className="mb-5 rounded-xl bg-muted/50 p-4"><h3 className="break-words font-semibold">{job.title}</h3><p className="mt-1 break-words text-sm text-muted-foreground">{job.companyName}</p><p className="mt-3 text-xs text-muted-foreground">{job.durationWeeks?`${job.durationWeeks} tuần`:'Chưa có thời lượng'} · Đợt mong muốn: <span className="break-all">{job.preferredBatch||'Chưa có'}</span></p></div>
      {candidates.isPending?<p aria-live="polite" className="py-5 text-sm text-muted-foreground">Đang tải ứng viên…</p>:candidates.error?<div role="alert"><p className="text-sm text-destructive">{getErrorMessage(candidates.error)}</p><Button className="mt-3" variant="outline" onClick={()=>candidates.refetch()}>Thử lại</Button></div>:!candidates.data?.items.length?<div className="rounded-xl border border-dashed p-5 text-sm"><p className="font-medium">Không có ứng viên đã nhận việc chờ ghép.</p><p className="mt-2 text-muted-foreground">Chọn nhu cầu khác hoặc tải lại sau khi có ứng viên nhận việc.</p></div>:<div className="space-y-5">
        <label className="block text-sm font-medium">Ứng viên đã nhận việc<select className={control} value={candidate?userId:''} disabled={pending||candidates.isFetching} onChange={e=>onUser(e.target.value)}><option value="">Chọn ứng viên</option>{candidates.data.items.map(c=><option key={c.applicationId} value={c.userId}>{c.fullName}</option>)}</select></label>
        <p className="!mt-2 text-xs text-muted-foreground">Chỉ gồm ứng viên đã nhận việc và chưa có phân công đang hoạt động.</p>
        {(candidatePage>1||candidates.data.total>20)&&<nav aria-label="Phân trang ứng viên" className="flex flex-wrap items-center justify-between gap-2"><Button variant="outline" disabled={pending||candidatePage===1||candidates.isFetching} onClick={()=>onPage(candidatePage-1)}>Ứng viên trước</Button><span className="text-xs">Trang {candidatePage}</span><Button variant="outline" disabled={pending||candidatePage*20>=candidates.data.total||candidates.isFetching} onClick={()=>onPage(candidatePage+1)}>Ứng viên sau</Button></nav>}
        <label className="block text-sm font-medium">Đợt IOC<select className={control} value={batch?batchId:''} disabled={pending||batches.isFetching||!!batches.error} onChange={e=>onBatch(e.target.value)}><option value="">Chọn đợt IOC</option>{batches.data?.map(b=><option key={b.batchId} value={b.batchId}>{b.batchName}</option>)}</select></label>
        {batches.isPending&&<p className="text-sm text-muted-foreground">Đang tải đợt IOC…</p>}
        {batches.error&&<div role="alert"><p className="text-sm text-destructive">{getErrorMessage(batches.error)}</p><Button variant="outline" onClick={()=>batches.refetch()}>Thử lại</Button></div>}
        {batches.isSuccess&&!batches.data.length&&<p className="text-sm text-muted-foreground">Chưa có đợt IOC để chọn.</p>}
        {candidate&&batch&&<div className="rounded-xl border border-primary/20 bg-primary/5 p-4 text-sm" aria-label="Tóm tắt phân công"><p className="break-words font-semibold">{candidate.fullName}</p><p className="mt-2 flex items-start gap-2 text-muted-foreground"><ArrowRight className="mt-0.5 size-4 shrink-0" aria-hidden="true"/><span className="break-words">{job.companyName}<br/>{batch.batchName}</span></p></div>}
        <Button className="w-full" disabled={disabled||!candidate||!batch} onClick={onPlace}>{pending?'Đang ghép…':'Ghép vào đợt IOC'}</Button>
        {!!error&&<p role="alert" className="text-sm text-destructive">{getErrorMessage(error)}</p>}
      </div>}
      {candidatePage>1&&!candidates.data?.items.length&&<Button className="mt-3" variant="outline" disabled={pending} onClick={()=>onPage(candidatePage-1)}>Ứng viên trước</Button>}
    </>}
  </aside>;
}
