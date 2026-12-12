"use client";
import Link from "next/link";
import {useState} from 'react';
import {useQuery} from '@tanstack/react-query';
import {TaskBanner} from '@/app/components/ui/task-banner';
import {Button} from '@/app/components/ui/button';
import {useAuthStore} from '@/hooks/use-auth-store';
import {internshipPlacementService} from '@/services/internship-placement.service';
import {getErrorMessage} from '@/services/api';
import './hr-dashboard.css';
const score=new Intl.NumberFormat('vi-VN',{minimumFractionDigits:2,maximumFractionDigits:2});
export function HrInterns(){
  const userId=useAuthStore(s=>s.user?.id);const [page,setPage]=useState(1);
  const query=useQuery({queryKey:['hr-interns',userId,page],queryFn:({signal})=>internshipPlacementService.myInterns({page},signal)});
  return <div className="hr-page hrd space-y-6">
    <TaskBanner eyebrow="Theo dõi IOC" title="Thực tập sinh của tôi" illustration="interns" description="Các ứng viên đang được phân công cho doanh nghiệp và tiến độ từ kỳ IOC tương ứng."/>
    <section className="hrd-panel" aria-label="Danh sách thực tập sinh">
      <div className="hrd-panel-head"><h2>Đang phân công</h2><span>{query.data?.total??0} thực tập sinh</span></div>
      <div className="hrd-panel-body">
        {query.isPending?<p>Đang tải thực tập sinh…</p>:query.error?<div role="alert"><p>{getErrorMessage(query.error)}</p><Button onClick={()=>query.refetch()}>Thử lại</Button></div>:!query.data?.items.length?<p>Chưa có thực tập sinh được phân công cho doanh nghiệp.</p>:<><div className="space-y-4 md:hidden">{query.data.items.map(i=><article key={i.id} className="rounded-lg border p-4"><h3 className="font-semibold">{i.fullName}</h3><Link className="mt-2 inline-flex min-h-11 items-center font-medium text-primary hover:underline" href={`/hr/interns/${i.userId}`}>Xem chi tiết</Link><p className="mt-1 text-sm text-muted-foreground">{i.jobTitle}</p><dl className="mt-4 space-y-3 text-sm"><div><dt className="text-muted-foreground">Đợt IOC</dt><dd>{i.batchName||i.batchId}</dd></div><div><dt className="text-muted-foreground">Mentor</dt><dd className="break-all">{i.mentorEmail||'Chưa có thông tin'}</dd></div><div className="flex justify-between gap-4"><dt>Task nghiệm thu</dt><dd>{i.acceptedTaskCount??'—'}</dd></div><div className="flex justify-between gap-4"><dt>Điểm tạm</dt><dd>{i.provisionalScore==null?'Chưa có điểm':score.format(i.provisionalScore)}</dd></div></dl>{i.progressStatus!=='AVAILABLE'&&<p className="mt-3 text-xs text-muted-foreground">{i.progressStatus==='UNAVAILABLE'?'Tiến độ tạm thời không khả dụng':'Chưa đồng bộ tiến độ'}</p>}</article>)}</div><div className="hidden overflow-x-auto md:block"><table className="w-full text-left text-sm"><caption className="sr-only">Tiến độ thực tập sinh của công ty</caption><thead><tr className="border-b">{['Họ tên','Đợt IOC','Mentor','Task nghiệm thu','Điểm tạm'].map(t=><th key={t} scope="col" className="px-3 py-4 font-semibold">{t}</th>)}</tr></thead><tbody>{query.data.items.map(i=><tr key={i.id} className="border-b last:border-0"><td className="px-3 py-4"><Link className="font-semibold text-primary hover:underline" href={`/hr/interns/${i.userId}`}>{i.fullName}</Link><p className="mt-1 text-xs text-muted-foreground">{i.jobTitle}</p></td><td className="px-3 py-4">{i.batchName||i.batchId}{i.progressStatus!=='AVAILABLE'&&<p className="mt-1 text-xs text-muted-foreground">{i.progressStatus==='UNAVAILABLE'?'Tiến độ tạm thời không khả dụng':'Chưa đồng bộ tiến độ'}</p>}</td><td className="break-all px-3 py-4">{i.mentorEmail||'Chưa có thông tin'}</td><td className="px-3 py-4">{i.acceptedTaskCount??'—'}</td><td className="px-3 py-4">{i.provisionalScore==null?'Chưa có điểm':score.format(i.provisionalScore)}</td></tr>)}</tbody></table></div></>}
        <p className="mt-4 text-xs text-muted-foreground">Điểm tạm là trung bình các task đã nghiệm thu có điểm, theo thang 10.</p>
        <div className="mt-4 flex flex-wrap gap-2"><Button variant="outline" disabled={page===1||query.isFetching} onClick={()=>setPage(page-1)}>Trang trước</Button><Button variant="outline" disabled={page*20>=(query.data?.total??0)||query.isFetching} onClick={()=>setPage(page+1)}>Trang sau</Button><Button variant="ghost" onClick={()=>query.refetch()} disabled={query.isFetching}>Tải lại</Button></div>
      </div>
    </section>
  </div>;
}
