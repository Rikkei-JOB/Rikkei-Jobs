import { api } from "@/services/api";
import type { GoogleOAuthSettings, GoogleOAuthSettingsInput, CompanyGoogleConnection, GoogleConnectMode, GoogleAuthorization } from "@/interface/google-meet";
const admin = "/recruitment/admin/integrations/google-oauth";
const company = "/recruitment/companies/me/integrations/google";
export const googleMeetService = {
  settings: () => api.get<GoogleOAuthSettings>(admin).then(r => r.data),
  saveSettings: (value: GoogleOAuthSettingsInput) => api.put<GoogleOAuthSettings>(admin, value).then(r => r.data),
  connection: () => api.get<CompanyGoogleConnection>(company).then(r => r.data),
  authorize: (expectedVersion: number, mode: GoogleConnectMode, confirmReplace: boolean) =>
    api.post<GoogleAuthorization>(company + "/authorize", { expectedVersion, mode, confirmReplace }).then(r => r.data),
  complete: (code: string, state: string) => api.post<CompanyGoogleConnection>(company + "/complete", { code, state }).then(r => r.data),
  disconnect: (expectedVersion: number) => api.delete(company, { data: { expectedVersion, confirm: true } }).then(() => undefined),
};
export const GOOGLE_BROWSER_ATTEMPT = "company-google-oauth";
