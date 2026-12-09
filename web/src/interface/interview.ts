export interface InterviewSlot { id: string; roundId: string; proposalId: string; startAt: string; endAt: string; status: "OPEN" | "PICKED" | "CANCELLED"; createdBy?: string | null; cancelledAt?: string | null; cancelledBy?: string | null; cancelReason?: string | null; replacedBy?: string | null }
export interface InterviewSchedule { id: string; roundId: string; slotId: string; startAt: string; endAt: string; meetUrl: string | null; status: "SCHEDULED" | "DONE" | "CANCELLED"; cancelledAt?: string | null; cancelledBy?: string | null; cancelReason?: string | null }
export interface InterviewProposal { proposalId: string; roundId: string; slots: InterviewSlot[]; mutationId?: string | null }
export interface InterviewInvitation { roundId: string; roundName: string; jobTitle: string; companyName: string; interviewerEmail: string; slots: InterviewSlot[]; schedule: InterviewSchedule | null }
export interface InterviewCalendarItem { schedule: InterviewSchedule; candidateId: string; candidateName: string; jobTitle: string; roundName: string; interviewerEmail: string }
export interface InterviewPage<T> { items: T[]; total: number; page: number; size: number }
export interface SlotInput { startAt: string; endAt: string }
export interface ManageInterviewSlots { mutationId: string; expectedMutationId: string | null; expectedScheduleId: string | null; slots: (SlotInput & { id?: string })[]; reason: string | null; confirmEmpty: boolean }
