export type BranchStatus = "ACTIVE" | "INACTIVE";

/** BranchResponse của company-service (GET/POST/PUT/PATCH /companies/me/branches). */
export interface Branch {
  id: string;
  name: string;
  /** Tên tỉnh/thành do backend gán; với chi nhánh cũ là chữ nhập tay trước đây. */
  city: string;
  /** Mã tỉnh/thành; null là chi nhánh cũ chưa xác định tỉnh. */
  provinceCode: string | null;
  address: string;
  status: BranchStatus;
  createdAt: string;
  updatedAt: string;
}

/** Body POST /companies/me/branches và PUT /companies/me/branches/{id}. */
export interface BranchPayload {
  name: string;
  provinceCode: string;
  address: string;
}
