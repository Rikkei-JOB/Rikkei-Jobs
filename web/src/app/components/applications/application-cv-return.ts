import { create } from "zustand";
import { usePathname } from "next/navigation";
import { useAuthStore } from "@/hooks/use-auth-store";
import { applicationLinks } from "@/config/application-status";

export type ApplicationSource = "job" | "mobile" | "entry";

interface CvReturn {
  jobId: string;
  source: ApplicationSource;
  token: string;
  coverLetter: string;
  returnTo: string;
  selectedCvId: string;
  createdCvId?: string;
}

// Keep the letter in this tab's memory during client-side navigation.
const useCvReturn = create<{ draft: CvReturn | null }>(() => ({ draft: null }));

export function applicationCvsHref(jobId: string) {
  return `${applicationLinks.cvs}?${new URLSearchParams({ fromApplication: jobId })}`;
}

export function rememberApplication(jobId: string, source: ApplicationSource, coverLetter: string, selectedCvId: string) {
  const { token } = useAuthStore.getState();
  if (!token) return;
  const { pathname, search } = window.location;
  useCvReturn.setState({ draft: { jobId, source, token, coverLetter, selectedCvId, returnTo: pathname + search } });
}

export function applicationAwaitingCv(jobId: string | null) {
  const { draft } = useCvReturn.getState();
  if (draft?.jobId === jobId && !draft.createdCvId && draft.token === useAuthStore.getState().token) return draft;
}

export function useApplicationAwaitingCv(jobId: string | null) {
  const token = useAuthStore(state => state.token);
  return useCvReturn(({ draft }) => draft?.jobId === jobId && !draft.createdCvId && draft.token === token ? draft : null);
}

export function finishApplicationCv(draft: CvReturn, createdCvId: string) {
  if (draft !== applicationAwaitingCv(draft.jobId)) return;
  useCvReturn.setState({ draft: { ...draft, createdCvId } });
  return draft.returnTo;
}

export function useApplicationCvReturn(jobId: string | null, source: ApplicationSource) {
  const token = useAuthStore(state => state.token);
  const pathname = usePathname();
  return useCvReturn(({ draft }) =>
    draft?.jobId === jobId && draft.source === source && draft.token === token
      && draft.returnTo.split("?")[0] === pathname
      ? draft
      : null,
  );
}

export function clearApplicationCvReturn(draft: CvReturn) {
  if (useCvReturn.getState().draft === draft) useCvReturn.setState({ draft: null });
}
