export type BranchStatus = "ACTIVE" | "INACTIVE";

/** BranchResponse của company-service (GET/POST/PUT/PATCH /companies/me/branches). */
export interface Branch {
  id: string;
  name: string;
  city: string;
  address: string;
  status: BranchStatus;
  createdAt: string;
  updatedAt: string;
}

/** Body POST /companies/me/branches và PUT /companies/me/branches/{id}. */
export interface BranchPayload {
  name: string;
  city: string;
  address: string;
}
