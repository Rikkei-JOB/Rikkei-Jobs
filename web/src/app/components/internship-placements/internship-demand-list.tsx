"use client";

import type {UseQueryResult} from '@tanstack/react-query';
import {Building2,CalendarDays,Search,Users} from 'lucide-react';
import {Button} from '@/app/components/ui/button';
import {Input} from '@/app/components/ui/input';
import type {InternshipDemand,PlacementPage} from '@/interface/internship-placement';
import {getErrorMessage} from '@/services/api';

interface Props {
  query:UseQueryResult<PlacementPage<InternshipDemand>,Error>;
  selectedId:string;q:string;page:number;disabled:boolean;
  onSearch:(value:string)=>void;onSelect:(id:string)=>void;onPage:(page:number)=>void;
}
export function InternshipDemandList({query,selectedId,q,page,disabled,onSearch,onSelect,onPage}:Props){
  const items=query.data?.items??[];
  return <section className="min-w-0 rounded-2xl border bg-card p-4 sm:p-5" aria-labelledby="demands-title">
    <div className="mb-5 flex flex-wrap items-center justify-between gap-2"><h2 id="demands-title" className="text-lg font-semibold text-heading">Nhu cầu thực tập</h2>{query.data&&<span className="rounded-full bg-muted px-3 py-1 text-xs font-medium text-muted-foreground">{query.data.total} nhu cầu</span>}</div>
    <form key={q} className="mb-5 flex flex-wrap gap-2" onSubmit={e=>{e.preventDefault();onSearch(String(new FormData(e.currentTarget).get('q')??'').trim());}}>
      <div className="relative min-w-0 flex-1 basis-44"><Input name="q" aria-label="Tìm nhu cầu" defaultValue={q} maxLength={200} placeholder="Tìm JD hoặc doanh nghiệp…" disabled={disabled}/></div>
      <Button type="submit" variant="outline" disabled={disabled}><Search className="size-4" aria-hidden="true"/>Tìm kiếm</Button>
    </form>
    {query.isPending?<div className="space-y-3" aria-label="Đang tải nhu cầu">{[1,2,3].map(i=><div key={i} className="h-32 animate-pulse rounded-xl bg-muted"/>)}</div>:query.error?<div role="alert" className="rounded-xl border border-destructive/20 p-4 text-sm"><p>{getErrorMessage(query.error)}</p><Button variant="outline" onClick={()=>query.refetch()} className="mt-3">Thử lại</Button></div>:!items.length?<div className="rounded-xl border border-dashed px-5 py-10 text-center"><p className="font-medium">{q?'Không có nhu cầu phù hợp.':'Chưa có nhu cầu thực tập đã duyệt.'}</p><p className="mt-2 text-sm text-muted-foreground">{q?'Thử từ khóa khác hoặc xóa tìm kiếm.':'Các JD thực tập đã duyệt sẽ xuất hiện tại đây.'}</p>{q&&<Button variant="outline" className="mt-4" onClick={()=>onSearch('')} disabled={disabled}>Xóa tìm kiếm</Button>}</div>:<fieldset className="space-y-3" disabled={disabled}>
      <legend className="sr-only">Nhu cầu thực tập</legend>
      {items.map(job=><label key={job.jobId} className={`flex cursor-pointer gap-3 rounded-xl border p-4 transition-colors focus-within:ring-2 focus-within:ring-ring/40 ${selectedId===job.jobId?'border-primary bg-primary/5':'border-border hover:border-primary/40 hover:bg-muted/30'} ${disabled?'cursor-wait opacity-70':''}`}>
        <input type="radio" name="internship-demand" value={job.jobId} checked={selectedId===job.jobId} onChange={()=>onSelect(job.jobId)} className="mt-1 size-4 shrink-0 accent-primary"/>
        <div className="min-w-0 flex-1"><div className="flex flex-wrap items-start justify-between gap-2"><span className="break-words font-semibold text-heading">{job.title}</span><span className={`shrink-0 rounded-full px-2.5 py-1 text-xs font-semibold ${job.waitingCandidateCount?'bg-primary/10 text-primary':'bg-muted text-muted-foreground'}`}><Users className="mr-1 inline size-3.5" aria-hidden="true"/>{job.waitingCandidateCount} chờ ghép</span></div>
          <span className="mt-2 flex items-start gap-1.5 text-sm text-muted-foreground"><Building2 className="mt-0.5 size-4 shrink-0" aria-hidden="true"/><span className="break-words">{job.companyName}</span></span>
          <span className="mt-3 flex flex-wrap gap-x-4 gap-y-2 text-xs text-muted-foreground"><span className="flex items-start gap-1.5"><CalendarDays className="size-3.5 shrink-0" aria-hidden="true"/><span className="break-all">Đợt mong muốn: {job.preferredBatch||'Chưa có'}</span></span><span>{job.durationWeeks?`${job.durationWeeks} tuần`:'Chưa có thời lượng'}</span></span>
          {selectedId===job.jobId&&<span className="mt-3 block text-xs font-medium text-primary">Đang chọn</span>}
        </div>
      </label>)}
    </fieldset>}
    {query.data&&!query.error&&(page>1||query.data.total>20)&&<nav aria-label="Phân trang nhu cầu" className="mt-5 flex flex-wrap items-center justify-between gap-2 border-t pt-4"><Button variant="outline" disabled={disabled||page===1||query.isFetching} onClick={()=>onPage(page-1)}>Trang trước</Button><span className="text-xs text-muted-foreground">Trang {page}</span><Button variant="outline" disabled={disabled||page*20>=query.data.total||query.isFetching} onClick={()=>onPage(page+1)}>Trang sau</Button></nav>}
  </section>;
}
