export type RecruitmentStep = "VIEW" | "APPLICATION" | "INTERVIEW" | "OFFER" | "HIRED";

export interface RecruitmentCounts {
  views: number;
  applications: number;
  interviews: number;
  offers: number;
  hires: number;
}

export interface RecruitmentFilters {
  from: string;
  to: string;
  companyId?: string;
  jobId?: string;
  courseName?: string;
}

export interface RecruitmentReport {
  totals: RecruitmentCounts;
  funnel: { step: RecruitmentStep; count: number; rate: number | null }[];
  conversions: {
    fromStep: RecruitmentStep;
    toStep: RecruitmentStep;
    numerator: number;
    denominator: number;
    rate: number | null;
    unit: "PERCENT" | "APPLICATIONS_PER_100_VIEWS";
  }[];
  byJob: { jobId: string; jobTitle: string; companyId: string; companyName: string; counts: RecruitmentCounts }[];
  byCompany: { companyId: string; companyName: string; counts: RecruitmentCounts }[];
  byDay: { day: string; counts: RecruitmentCounts }[];
}
