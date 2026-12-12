export interface GoogleOAuthSettings {
  enabled: boolean; clientId: string | null; secretConfigured: boolean; ready: boolean;
  redirectUri: string; revision: number; credentialGeneration: number; updatedAt: string;
}
export interface GoogleOAuthSettingsInput {
  expectedRevision: number; enabled: boolean; clientId: string; clientSecret?: string;
}
export interface CompanyGoogleConnection {
  status: "NOT_CONNECTED" | "CONNECTED" | "RECONNECT_REQUIRED" | "PLATFORM_DISABLED";
  email: string | null; version: number; connectedAt: string | null; updatedAt: string | null; canDisconnect: boolean;
}
export type GoogleConnectMode = "CONNECT" | "RECONNECT" | "REPLACE";
export interface GoogleAuthorization { authorizationUrl: string; state: string; expiresAt: string }
export interface GoogleBrowserAttempt { state: string; actorId: string; companyId: string; expiresAt: string }
