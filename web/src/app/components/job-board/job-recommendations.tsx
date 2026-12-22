"use client";

import Link from "next/link";
import { Briefcase, MapPin, RefreshCw, Sparkles } from "lucide-react";
import { CompanyLogo } from "@/app/components/job-board/job-parts";
import { jobHref } from "@/app/components/job-board/job-detail";
import { WORK_MODE_LABEL } from "@/app/components/job/job-labels";
import { useAiStatus } from "@/hooks/use-ai";
import { useJobRecommendations, useRefreshJobRecommendations } from "@/hooks/use-job-recommendations";
import type { JobRecommendation } from "@/services/job-recommendation.service";

/** AI-01: khối "Việc làm phù hợp với bạn" ở trang chủ ứng viên. */
export function JobRecommendations() {
  const query = useJobRecommendations(true);
  const refresh = useRefreshJobRecommendations();
  const items = query.data ?? [];
  const busy = query.isFetching || refresh.isPending;
  // AI-05: quản trị tắt AI thì danh sách vẫn có, lời giải thích là câu mặc định; báo rõ để người dùng không chờ AI.
  const aiOff = useAiStatus().data?.enabled === false;

  return (
    <section className="jb-container jb-section" aria-labelledby="recommend-title" aria-busy={busy}>
      <div className="jb-section-head">
        <div><p className="jb-eyebrow">Dựa trên hồ sơ năng lực</p><h2 id="recommend-title">Việc làm phù hợp với bạn</h2></div>
        <button type="button" className="jb-link jb-rec-refresh" onClick={() => refresh.mutate()} disabled={busy}>
          <RefreshCw aria-hidden="true" className={busy ? "jb-spin" : undefined} />{refresh.isPending ? "Đang làm mới…" : "Làm mới"}
        </button>
      </div>
      {aiOff && <p className="jb-rec-off" role="status"><Sparkles aria-hidden="true" />AI đang tạm tắt. Lời giải thích bên dưới được dựng tự động từ dữ liệu khớp.</p>}
      {query.isPending ? (
        <div className="jb-grid jb-grid-3" role="status" aria-label="Đang tải gợi ý">{[0, 1, 2].map((i) => <div key={i} className="jb-skeleton" />)}</div>
      ) : query.error || refresh.error ? (
        <p className="jb-empty" role="alert">Chưa thể tải gợi ý việc làm.{" "}
          <button type="button" className="jb-link" disabled={busy}
            onClick={() => refresh.error ? refresh.mutate() : void query.refetch()}>Thử lại</button>
        </p>
      ) : items.length === 0 ? (
        <p className="jb-empty">Chưa có việc làm phù hợp. Hãy <Link href="/candidate/profile" className="jb-link">bổ sung hồ sơ năng lực</Link> để nhận gợi ý.</p>
      ) : (
        <div className="jb-grid jb-grid-3">{items.map((item) => <RecommendationCard key={item.jobId} item={item} />)}</div>
      )}
    </section>
  );
}

function RecommendationCard({ item }: { item: JobRecommendation }) {
  return (
    <article className="jb-card jb-rec-card">
      <div className="jb-card-top">
        <span className="jb-rec-score" aria-label={`Khớp ${item.score}%`}>Khớp {item.score}%</span>
      </div>
      <h3 className="jb-card-title"><Link href={jobHref("/jobs", item.jobId)} className="jb-card-link">{item.title}</Link></h3>
      {item.companyName && (
        <div className="jb-card-company"><CompanyLogo company={{ name: item.companyName, logoUrl: item.companyLogoUrl }} /><span>{item.companyName}</span></div>
      )}
      <div className="jb-card-divider" />
      <div className="jb-meta">
        {item.workMode && <span><Briefcase aria-hidden="true" />{WORK_MODE_LABEL[item.workMode]}</span>}
        {item.city && <span><MapPin aria-hidden="true" />{item.city}</span>}
      </div>
      <p className="jb-rec-explain">
        {item.aiGenerated && <span className="jb-rec-ai"><Sparkles aria-hidden="true" />Do AI tạo</span>}
        {item.explanation}
      </p>
      {item.missingSkills.length > 0 && (
        <div className="jb-tags" aria-label="Kỹ năng còn thiếu">
          {item.missingSkills.slice(0, 4).map((skill) => <span key={skill} className="jb-tag jb-rec-missing">Thiếu {skill}</span>)}
        </div>
      )}
    </article>
  );
}
