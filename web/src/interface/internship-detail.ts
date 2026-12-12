import type { Internship } from "./internship";
export type InternshipCard = Omit<Internship, "mentorEmail"> & {
  mentorEmail?: string | null;
  mentorName?: string | null;
};
export type InternshipSource =
  | { kind: "profile"; userId: string; id: string }
  | { kind: "public"; token: string; id: string }
  | { kind: "company"; userId: string };
export interface InternshipDetail extends Omit<InternshipCard, "acceptedTaskCount"> {
  status: "IN_PROGRESS" | "COMPLETED";
  verifiedSource: "lms-pm";
  summary: { acceptedTaskCount: number; provisionalScore: number | null };
  weeklyAcceptedTasks: { weekStart: string; acceptedTaskCount: number }[];
  tasks: {
    items: {
      id: string;
      title: string;
      acceptedScore: number | null;
      acceptedAt: string;
    }[];
    total: number;
    page: number;
    size: number;
  };
  mentorFeedback: {
    status: "AVAILABLE" | "UNLINKED" | "UNAVAILABLE";
    items: {
      mentorName: string;
      overallComment: string;
      submittedAt: string;
    }[];
  };
}
export interface CompanyInternDetail {
  placementId: string;
  userId: string;
  fullName: string;
  jobTitle: string;
  batchId: string;
  progressStatus: "AVAILABLE" | "NOT_SYNCED" | "UNAVAILABLE";
  progress: InternshipDetail | null;
}
