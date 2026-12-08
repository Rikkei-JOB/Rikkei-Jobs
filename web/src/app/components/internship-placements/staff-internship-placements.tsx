"use client";
import {useState} from 'react';
import {useQuery,useMutation,useQueryClient} from '@tanstack/react-query';
import {internshipPlacementService as service} from '@/services/internship-placement.service';
import {getErrorMessage} from '@/services/api';
import {useAuthStore} from '@/hooks/use-auth-store';
import {Button} from '@/app/components/ui/button';
import {TaskBanner} from '@/app/components/ui/task-banner';
const control='mt-2 w-full rounded-lg border border-input bg-background p-3 text-sm focus-visible:ring-2 focus-visible:ring-ring';
export function StaffInternshipPlacements(){
  const userId=useAuthStore(s=>s.user?.id);
  const [page,setPage]=useState(1),[candidatePage,setCandidatePage]=useState(1),[historyPage,setHistoryPage]=useState(1);
  const [jobId,setJob]=useState(''),[user,setUser]=useState(''),[batchId,setBatch]=useState(''),[message,setMessage]=useState('');
  const client=useQueryClient();const key=['tt02',userId];
  const demands=useQuery({queryKey:[...key,'demands',page],queryFn:({signal})=>service.demands({page},signal)});
  const selectedJob=demands.isSuccess&&demands.data.items.some(j=>j.jobId===jobId);
  const candidates=useQuery({queryKey:[...key,'candidates',jobId,candidatePage],enabled:!!jobId&&selectedJob,queryFn:({signal})=>service.candidates(jobId,{page:candidatePage},signal)});
  const batches=useQuery({queryKey:[...key,'batches'],queryFn:({signal})=>service.batches(signal)});
  const history=useQuery({queryKey:[...key,'placements',historyPage],queryFn:({signal})=>service.placements({page:historyPage},signal)});
  const selectedBatch=batches.isSuccess&&batches.data.some(b=>b.batchId===batchId);
  const selectedCandidate=candidates.data?.items.some(c=>c.userId===user);
  const place=useMutation({mutationFn:()=>service.place({jobId,userId:user,batchId}),onSuccess:()=>{setMessage('Ghép thành công.');setUser('');void client.invalidateQueries({queryKey:key});}});
  const cancel=useMutation({mutationFn:service.cancel,onSuccess:()=>{setMessage('Đã hủy phân công doanh nghiệp. Ứng viên vẫn thuộc đợt IOC.');void client.invalidateQueries({queryKey:key});}});
  const busy=place.isPending||cancel.isPending;
  // Reconcile local selections when a successful external catalog snapshot removes an option.
  if(jobId&&demands.isSuccess&&!selectedJob){setJob('');setUser('');setCandidatePage(1);}
  if(batchId&&batches.isSuccess&&!selectedBatch)setBatch('');
  const changeJob=(id:string)=>{setJob(id);setUser('');setCandidatePage(1);setMessage('');place.reset();};
  return <div className="space-y-6 p-4 md:p-6">
    <TaskBanner eyebrow="Điều phối IOC" title="Ghép thực tập" description="Chọn ứng viên đã nhận việc để phân công vào đợt IOC và doanh nghiệp." illustration="interns"/>
    <section className="space-y-5 rounded-xl border bg-card p-5" aria-label="Ghép ứng viên">
      <Button variant="outline" disabled={busy} onClick={()=>client.invalidateQueries({queryKey:key})}>Tải lại dữ liệu</Button>
      <div className="flex flex-wrap items-center justify-between gap-3"><h2 className="text-xl font-semibold">Nhu cầu thực tập</h2><span className="text-sm text-muted-foreground">{demands.data?.total??0} nhu cầu đã duyệt</span></div>
      {demands.isPending?<p>Đang tải nhu cầu…</p>:demands.error?<p role="alert">{getErrorMessage(demands.error)} <Button onClick={()=>demands.refetch()}>Thử lại</Button></p>:!demands.data?.items.length?<p>Chưa có nhu cầu thực tập đã duyệt.</p>:<>
        <label className="block text-sm font-medium">Nhu cầu thực tập<select className={control} value={selectedJob?jobId:''} disabled={busy} onChange={e=>changeJob(e.target.value)}><option value="">Chọn nhu cầu</option>{demands.data.items.map(j=><option key={j.jobId} value={j.jobId}>{j.title} · {j.companyName} · {j.waitingCandidateCount} chờ ghép</option>)}</select></label>
        {demands.data.items.filter(j=>j.jobId===jobId).map(j=><p key={j.jobId} className="text-sm text-muted-foreground">Đợt mong muốn: {j.preferredBatch||'Chưa có'} · Thời lượng: {j.durationWeeks?`${j.durationWeeks} tuần`:'Chưa có'}</p>)}
      </>}
      {demands.data&&!demands.error&&<div className="flex gap-2"><Button variant="outline" disabled={page===1||busy} onClick={()=>{setPage(page-1);changeJob('');}}>Trang trước</Button><Button variant="outline" disabled={page*20>=demands.data.total||busy} onClick={()=>{setPage(page+1);changeJob('');}}>Trang sau</Button></div>}
      {jobId&&<div>{candidates.isPending?<p>Đang tải ứng viên…</p>:candidates.error?<p role="alert">{getErrorMessage(candidates.error)} <Button onClick={()=>candidates.refetch()}>Thử lại</Button></p>:<>
        <label className="block text-sm font-medium">Ứng viên đã nhận việc<select className={control} value={selectedCandidate?user:''} disabled={busy} onChange={e=>{setUser(e.target.value);place.reset();}}><option value="">Chọn ứng viên HIRED</option>{candidates.data?.items.map(c=><option key={c.applicationId} value={c.userId}>{c.fullName}</option>)}</select></label>
        {!candidates.data?.items.length&&<p className="mt-2 text-sm text-muted-foreground">Không có ứng viên đã nhận việc chờ ghép.</p>}
        <div className="mt-3 flex gap-2"><Button variant="outline" disabled={candidatePage===1||busy} onClick={()=>{setCandidatePage(candidatePage-1);setUser('');}}>Ứng viên trước</Button><Button variant="outline" disabled={candidatePage*20>=(candidates.data?.total??0)||busy} onClick={()=>{setCandidatePage(candidatePage+1);setUser('');}}>Ứng viên sau</Button></div>
      </>}</div>}
      <label className="block text-sm font-medium">Đợt IOC<select className={control} value={selectedBatch?batchId:''} disabled={busy||batches.isPending||!!batches.error} onChange={e=>{setBatch(e.target.value);place.reset();}}><option value="">Chọn đợt IOC</option>{batches.data?.map(b=><option key={b.batchId} value={b.batchId}>{b.batchName}</option>)}</select></label>
      {batches.error&&<p role="alert">{getErrorMessage(batches.error)} <Button onClick={()=>batches.refetch()}>Thử lại</Button></p>}
      {!batches.isPending&&!batches.error&&!batches.data?.length&&<p>Chưa có đợt IOC để chọn.</p>}
      <Button disabled={busy||!selectedJob||!selectedCandidate||!selectedBatch||demands.isFetching||candidates.isFetching||batches.isFetching||!!demands.error||!!candidates.error||!!batches.error} onClick={()=>{setMessage('');place.mutate();}}>{place.isPending?'Đang ghép…':'Ghép'}</Button>
      {(place.error||cancel.error)&&<p role="alert" className="text-destructive">{getErrorMessage(place.error||cancel.error)}</p>}
      {message&&<p role="status">{message}</p>}
    </section>
    <section className="space-y-4 rounded-xl border bg-card p-5"><h2 className="text-xl font-semibold">Lịch sử phân công</h2>
      <p className="text-sm text-muted-foreground">Hủy phân công doanh nghiệp giữ nguyên thành viên, task, mentor và điểm IOC.</p>
      {history.isPending?<p>Đang tải lịch sử…</p>:history.error?<p role="alert">{getErrorMessage(history.error)} <Button onClick={()=>history.refetch()}>Thử lại</Button></p>:!history.data?.items.length?<p>Chưa có bản ghép.</p>:<ul className="divide-y">{history.data.items.map(p=><li key={p.id} className="flex flex-wrap items-center justify-between gap-3 py-4"><div className="min-w-0"><p className="break-all font-medium">{p.batchId}</p><p className="break-all text-sm text-muted-foreground">Ứng viên: {p.userId}</p><span className="text-sm">{p.status==='PLACED'?'Đang phân công':'Đã hủy'}</span></div>{p.status==='PLACED'&&<Button variant="destructive" disabled={busy} onClick={()=>{if(window.confirm('Hủy phân công doanh nghiệp? Ứng viên vẫn thuộc đợt IOC.'))cancel.mutate(p.id);}}>Hủy phân công doanh nghiệp</Button>}</li>)}</ul>}
      <div className="flex gap-2"><Button variant="outline" disabled={historyPage===1} onClick={()=>setHistoryPage(historyPage-1)}>Lịch sử trước</Button><Button variant="outline" disabled={historyPage*20>=(history.data?.total??0)} onClick={()=>setHistoryPage(historyPage+1)}>Lịch sử sau</Button></div>
    </section>
  </div>;
}
