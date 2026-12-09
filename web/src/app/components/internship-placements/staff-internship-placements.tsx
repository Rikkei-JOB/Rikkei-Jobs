"use client";

import {useState} from 'react';
import {usePathname,useRouter,useSearchParams} from 'next/navigation';
import {useMutation,useQuery,useQueryClient} from '@tanstack/react-query';
import {RefreshCw} from 'lucide-react';
import {Button} from '@/app/components/ui/button';
import {ApiError,getErrorMessage} from '@/services/api';
import {Tabs,TabsContent,TabsList,TabsTrigger} from '@/app/components/ui/tabs';
import {useAuthStore} from '@/hooks/use-auth-store';
import {internshipPlacementService as service} from '@/services/internship-placement.service';
import {InternshipDemandList} from './internship-demand-list';
import {InternshipPlacementForm} from './internship-placement-form';
import {InternshipPlacementHistory} from './internship-placement-history';

const pageNumber=(value:string|null)=>value&&/^\d+$/.test(value)&&Number(value)>0&&Number(value)<=2147483647?Number(value):1;
type PlaceInput={jobId:string;userId:string;batchId:string;fullName:string;batchName:string};
export function StaffInternshipPlacements(){
  const router=useRouter(),pathname=usePathname(),params=useSearchParams();
  const userId=useAuthStore(s=>s.user?.id),client=useQueryClient(),key=['tt02',userId];
  const tab=params.get('tab')==='history'?'history':'place',q=params.get('q')??'';
  const page=pageNumber(params.get('page')),historyPage=pageNumber(params.get('historyPage'));
  const status=params.get('status')==='all'?'':params.get('status')==='CANCELLED'?'CANCELLED':'PLACED';
  const [jobId,setJob]=useState(''),[user,setUser]=useState(''),[batchId,setBatch]=useState('');
  const [candidatePage,setCandidatePage]=useState(1),[message,setMessage]=useState('');
  function navigate(values:Record<string,string|null>){
    const next=new URLSearchParams(params.toString());
    for(const [name,value] of Object.entries(values))if(value===null||value==='')next.delete(name);else next.set(name,value);
    const destination=`${pathname}${next.size?'?'+next.toString():''}`;
    const current=`${pathname}${params.size?'?'+params.toString():''}`;
    if(destination!==current)router.push(destination,{scroll:false});
  }
  const demands=useQuery({queryKey:[...key,'demands',q,page],enabled:tab==='place',queryFn:({signal})=>service.demands({page,q},signal)});
  const job=demands.data?.items.find(j=>j.jobId===jobId);
  const candidates=useQuery({queryKey:[...key,'candidates',jobId,candidatePage],enabled:tab==='place'&&!!job,queryFn:({signal})=>service.candidates(jobId,{page:candidatePage},signal)});
  const batches=useQuery({queryKey:[...key,'batches'],enabled:tab==='place',queryFn:({signal})=>service.batches(signal)});
  const history=useQuery({queryKey:[...key,'placements',status,historyPage],enabled:tab==='history',queryFn:({signal})=>service.placements({page:historyPage,status:status||undefined},signal)});
  const place=useMutation({mutationFn:(input:PlaceInput)=>service.place({jobId:input.jobId,userId:input.userId,batchId:input.batchId}),onSuccess:async(_,input)=>{
    setMessage(`Đã ghép ${input.fullName} vào ${input.batchName}.`);setUser('');
    await client.invalidateQueries({queryKey:key});
  },onError:async(error)=>{
    if(error instanceof ApiError&&error.status===409){setUser('');await client.invalidateQueries({queryKey:key});}
  }});
  const cancel=useMutation({mutationFn:service.cancel,onSuccess:async(_,id)=>{
    const name=history.data?.items.find(p=>p.id===id)?.fullName??'ứng viên';
    setMessage(`Đã hủy phân công của ${name}. Ứng viên vẫn thuộc đợt IOC.`);
    await client.invalidateQueries({queryKey:key});
  }});
  const busy=place.isPending||cancel.isPending;
  const candidate=candidates.data?.items.find(c=>c.userId===user),batch=batches.data?.find(b=>b.batchId===batchId);
  if(!busy&&jobId&&demands.isSuccess&&!job){setJob('');setUser('');setCandidatePage(1);}
  if(!busy&&batchId&&batches.isSuccess&&!batch)setBatch('');
  if(!busy&&user&&candidates.isSuccess&&!candidate)setUser('');
  const placementConflict=place.error instanceof ApiError&&place.error.status===409;
  function changeJob(id:string){setJob(id);setUser('');setCandidatePage(1);setMessage('');place.reset();}
  function submit(){
    if(!job||!candidate||!batch||busy)return;
    setMessage('');place.mutate({jobId:job.jobId,userId:candidate.userId,batchId:batch.batchId,fullName:candidate.fullName,batchName:batch.batchName});
  }
  return <div className="space-y-6 p-4 sm:p-6">
    <header className="flex flex-wrap items-start justify-between gap-4"><div><p className="mb-1 text-xs font-semibold uppercase tracking-wider text-primary">Điều phối IOC</p><h1 className="text-2xl font-bold text-heading sm:text-3xl">Ghép thực tập</h1><p className="mt-2 max-w-2xl text-sm text-muted-foreground">Chọn nhu cầu, ứng viên đã nhận việc và đợt IOC để tạo phân công.</p></div><Button variant="outline" disabled={busy||demands.isFetching||history.isFetching||batches.isFetching} onClick={()=>client.invalidateQueries({queryKey:key})}><RefreshCw className="size-4" aria-hidden="true"/>Tải lại</Button></header>
    {message&&<p role="status" className="rounded-xl border border-green-200 bg-green-50 px-4 py-3 text-sm text-green-800">{message}</p>}
    {placementConflict&&<p role="alert" className="rounded-xl border border-destructive/20 bg-destructive/5 p-4 text-sm text-destructive">{getErrorMessage(place.error)}</p>}
    <Tabs value={tab} onValueChange={value=>{if(!busy){setMessage('');navigate({tab:value==='history'?'history':null});}}}>
      <TabsList className="max-w-md"><TabsTrigger value="place" disabled={busy}>Ghép ứng viên</TabsTrigger><TabsTrigger value="history" disabled={busy}>Lịch sử phân công</TabsTrigger></TabsList>
      <TabsContent value="place"><div className="grid min-w-0 items-start gap-5 lg:grid-cols-[minmax(0,3fr)_minmax(0,2fr)]">
        <InternshipDemandList query={demands} selectedId={jobId} q={q} page={page} disabled={busy} onSelect={changeJob} onSearch={value=>{setMessage('');place.reset();navigate({q:value,page:null});}} onPage={page=>{changeJob('');navigate({page:page===1?null:String(page)});}}/>
        <InternshipPlacementForm job={job} candidates={candidates} batches={batches} userId={user} batchId={batchId} candidatePage={candidatePage} pending={busy} disabled={busy||!job||!candidate||!batch||demands.isFetching||candidates.isFetching||batches.isFetching||!!demands.error||!!candidates.error||!!batches.error} error={placementConflict?null:place.error} onUser={id=>{setUser(id);place.reset();}} onBatch={id=>{setBatch(id);place.reset();}} onPage={page=>{setCandidatePage(page);setUser('');place.reset();}} onPlace={submit}/>
      </div></TabsContent>
      <TabsContent value="history"><InternshipPlacementHistory query={history} status={status} page={historyPage} pending={busy} onStatus={status=>navigate({status:status||'all',historyPage:null})} onPage={page=>navigate({historyPage:page===1?null:String(page)})} onCancel={cancel.mutateAsync}/></TabsContent>
    </Tabs>
  </div>;
}
