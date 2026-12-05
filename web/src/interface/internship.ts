export interface Internship {
  id: string;
  batchId: string;
  batchName: string | null;
  groupName: string | null;
  topicName: string | null;
  mentorEmail: string | null;
  startDate: string | null;
  endDate: string | null;
  finalScore: number | null;
  acceptedTaskCount: number;
  syncedAt: string;
}
