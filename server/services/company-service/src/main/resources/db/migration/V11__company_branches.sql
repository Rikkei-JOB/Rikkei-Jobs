-- DN-01: chi nhánh (địa điểm làm việc) của công ty. HR quản lý chung cho cả công ty, không phân quyền theo chi nhánh.
-- Chỉ dùng cú pháp chạy được trên cả PostgreSQL lẫn H2 MODE=PostgreSQL.

CREATE TABLE company_branch (
    id         UUID                     NOT NULL,
    company_id UUID                     NOT NULL,
    name       VARCHAR(255)             NOT NULL,
    -- Tên viết thường (đã strip + toLowerCase) gán ở entity; không dùng LOWER(name) trong index vì H2 không chạy được.
    name_lower VARCHAR(255)             NOT NULL,
    -- Cùng giới hạn với jobs.city/jobs.address để chụp sang JD (M2) không tràn cột.
    city       VARCHAR(100)             NOT NULL,
    address    VARCHAR(255)             NOT NULL,
    status     VARCHAR(16)              NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_company_branch PRIMARY KEY (id),
    CONSTRAINT fk_company_branch_company FOREIGN KEY (company_id) REFERENCES companies (id),
    -- Tên duy nhất trong cùng công ty, không phân biệt hoa thường (qua name_lower).
    CONSTRAINT uq_company_branch_name UNIQUE (company_id, name_lower),
    CONSTRAINT ck_company_branch_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);

-- Liệt kê chi nhánh của một công ty, lọc theo trạng thái.
CREATE INDEX ix_company_branch_company ON company_branch (company_id, status);
