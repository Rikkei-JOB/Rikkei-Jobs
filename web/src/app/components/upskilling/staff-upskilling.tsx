"use client";

import { CandidatePathDrawer } from "@/app/components/upskilling/candidate-path-drawer";
import { UpskillingExportButton } from "@/app/components/upskilling/upskilling-export-button";
import { UpskillingFilterBar } from "@/app/components/upskilling/upskilling-filter-bar";
import { UpskillingSummaryCards } from "@/app/components/upskilling/upskilling-summary-cards";
import { UpskillingTopSkillsChart } from "@/app/components/upskilling/upskilling-top-skills-chart";
import { UpskillingTable } from "@/app/components/upskilling/upskilling-table";
import { useUpskillingFilters } from "@/app/components/upskilling/use-upskilling-filters";

/** Màn "Đào tạo bổ sung" của cán bộ: thẻ số, biểu đồ, bộ lọc, bảng ứng viên và ngăn kéo lộ trình. */
export function StaffUpskilling() {
  // Bộ lọc nằm trong URL; nút xuất Excel dùng đúng bộ lọc đang áp.
  const { filters } = useUpskillingFilters();

  return (
    <div className="mx-auto w-full max-w-6xl space-y-6 px-4 py-6">
      <header className="flex flex-wrap items-start justify-between gap-3">
        <div className="space-y-1">
          <h1 className="text-2xl font-semibold">Đào tạo bổ sung</h1>
          <p className="text-sm text-muted-foreground">
            Theo dõi ứng viên đang học khoá bổ sung, kỹ năng còn thiếu và mức sẵn sàng.
          </p>
        </div>
        <UpskillingExportButton filters={filters} />
      </header>
      <UpskillingSummaryCards />
      <UpskillingTopSkillsChart />
      <UpskillingFilterBar />
      <UpskillingTable />
      <CandidatePathDrawer />
    </div>
  );
}
