import type {Metadata} from 'next';
import {Suspense} from 'react';
import {StaffInternshipPlacements} from '@/app/components/internship-placements/staff-internship-placements';
export const metadata:Metadata={title:'Ghép thực tập | Rikkei Jobs'};
export default function Page(){return <Suspense fallback={<p className="p-6">Đang tải màn ghép thực tập…</p>}><StaffInternshipPlacements/></Suspense>;}
