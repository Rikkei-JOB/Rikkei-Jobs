# Sơ đồ cơ sở dữ liệu (ERD)

Cập nhật file này trong cùng PR mỗi khi thêm hoặc đổi bảng. Nét liền là khoá ngoại thật; nét đứt là tham chiếu
giữa hai service (chỉ lưu id, **không có khoá ngoại vật lý**).

## Sơ đồ

```mermaid
erDiagram
    companies ||..o{ users : "company_id (HR)"
    users ||--o{ password_reset_tokens : "user_id"
    companies ||--o{ company_hr : "company_id"
    companies ||--o{ company_branch : "company_id"
    evaluation_templates ||--o{ evaluation_criteria : "template_id"
    evaluation_templates ||--o{ evaluations : "template_id"
    evaluation_templates ||--o{ self_assessments : "template_id"
    evaluations ||--o{ evaluation_scores : "evaluation_id"
    evaluation_criteria ||--o{ evaluation_scores : "criterion_id"
    self_assessments ||--o{ self_assessment_scores : "assessment_id (ON DELETE CASCADE)"
    users ||..o{ self_assessments : "user_id (không FK)"
    users ||..o| self_assessment_locks : "user_id (không FK)"
    skills ||..o{ self_assessment_scores : "skill_id (profile-service, không FK)"
    companies ||--o{ jobs : "company_id"
    company_branch |o--o{ jobs : "branch_id (tuỳ chọn)"
    jobs ||--o{ job_skills : "job_id (ON DELETE CASCADE)"
    jobs ||--o{ job_views : "job_id (ON DELETE CASCADE)"
    users ||..o{ job_views : "user_id (không FK, NULL = khách)"
    companies ||--o{ company_actions : "company_id"
    jobs ||..o{ company_actions : "target_id (*_JD, không FK)"
    skills ||..o{ job_skills : "skill_id (profile-service)"
    users ||..o| company_hr : "user_id (HR)"
    users ||..o{ skill_evidences : "user_id"
    users ||..o{ skill_scores : "user_id"
    users ||..o{ external_records : "user_id"
    users ||..o| skill_profile_states : "user_id"
    users ||..o| candidate_profiles : "user_id"
    users ||..o{ educations : "user_id"
    users ||..o{ certificates : "user_id"
    users ||..o{ uploaded_files : "user_id"
    skills ||--o{ skill_mappings : "skill_id"
    skills ||--o{ skill_evidences : "skill_id"
    skills ||--o{ skill_scores : "skill_id"
    users ||..o{ score_adjustments : "user_id (không FK)"
    skills ||--o{ score_adjustments : "skill_id"
    users ||..o{ user_badges : "user_id (không FK)"
    badges ||--o{ user_badges : "badge_id"
    external_records ||--o{ skill_evidences : "external_record_id"
    external_records ||--o{ manual_overrides : "record_id"
    skill_evidences ||--o{ data_reports : "evidence_id (ON DELETE SET NULL)"
    evaluation_templates ||--o{ evaluation_criteria : "template_id (ON DELETE CASCADE)"
    users ||..o{ sync_runs : "user_id"
    target_positions ||--o{ position_skills : "position_id"
    target_positions ||--o{ candidate_targets : "position_id (NULL nếu chọn JD)"

    companies {
        UUID id PK
        VARCHAR name "NOT NULL"
        VARCHAR tax_code UK "10 hoặc 13 chữ số"
        VARCHAR industry
        VARCHAR size "1-50 | 51-200 | 201-1000 | 1000+"
        VARCHAR address
        VARCHAR city
        VARCHAR website
        VARCHAR logo_url
        TEXT description
        VARCHAR status "ACTIVE | LOCKED"
        UUID created_by "STAFF tạo"
        TIMESTAMPTZ created_at
        TIMESTAMPTZ updated_at
    }

    company_hr {
        UUID user_id PK "HR (identity users.id)"
        UUID company_id FK
        TIMESTAMPTZ locked_at "DN-05, bản sao từ identity"
        TIMESTAMPTZ created_at
        TIMESTAMPTZ updated_at
    }

    company_branch {
        UUID id PK
        UUID company_id FK
        VARCHAR name "NOT NULL, tối đa 255"
        VARCHAR name_lower "UK cùng company_id, chữ thường"
        VARCHAR city "NOT NULL, tối đa 100"
        VARCHAR address "NOT NULL, tối đa 255"
        VARCHAR status "ACTIVE | INACTIVE"
        TIMESTAMPTZ created_at
        TIMESTAMPTZ updated_at
    }

    jobs {
        UUID id PK
        UUID company_id FK
        VARCHAR title "NOT NULL"
        VARCHAR position
        VARCHAR level "INTERN | FRESHER | JUNIOR | MIDDLE | SENIOR"
        VARCHAR type "FULLTIME | PARTTIME | INTERNSHIP"
        INT quantity ">= 1"
        VARCHAR city
        VARCHAR address
        UUID branch_id FK "company_branch.id, NULL cho JD cũ hoặc chưa gắn chi nhánh, DN-02"
        VARCHAR work_mode "ONSITE | REMOTE | HYBRID"
        BIGINT salary_min "VND, >= 0, <= salary_max"
        BIGINT salary_max "VND, >= 0"
        TEXT description
        TEXT requirements "Yêu cầu khác"
        TEXT benefits
        DATE deadline "giờ Asia/Ho_Chi_Minh"
        VARCHAR status "DRAFT | PENDING | APPROVED | REJECTED | CLOSED"
        UUID reviewed_by "cán bộ xử lý gần nhất (DN-07)"
        TIMESTAMPTZ reviewed_at "DN-07; V6 backfill = updated_at"
        VARCHAR reject_reason "chỉ khi REJECTED"
        UUID created_by "HR tạo"
        TIMESTAMPTZ created_at
        TIMESTAMPTZ updated_at
        BIGINT version "khoá lạc quan"
    }

    company_actions {
        UUID id PK
        UUID company_id FK
        VARCHAR action "LOCK | UNLOCK | APPROVE_JD | REJECT_JD | CLOSE_JD"
        UUID target_id "jobs.id với *_JD; NULL với LOCK/UNLOCK"
        VARCHAR reason "1..1000; bắt buộc ở API với LOCK, REJECT_JD, CLOSE_JD"
        UUID staff_id "cán bộ (identity users.id)"
        TIMESTAMPTZ created_at
    }

    job_skills {
        UUID job_id PK "FK jobs.id"
        UUID skill_id PK "skills.id của profile-service, không FK"
        BOOLEAN required "bắt buộc | ưu tiên"
        INT min_score "1..100"
    }

    job_views {
        UUID id PK
        UUID job_id FK "jobs.id, ON DELETE CASCADE"
        UUID user_id "identity UUID, NULL = khách"
        TIMESTAMPTZ viewed_at
    }

    target_positions {
        UUID id PK
        VARCHAR code UK "UNIQUE"
        VARCHAR name
        VARCHAR description "tối đa 1000, nullable"
    }

    position_skills {
        UUID position_id PK "FK target_positions.id"
        UUID skill_id PK "skills.id của profile-service, không FK"
        BOOLEAN mandatory "bắt buộc | ưu tiên"
        INT min_score "1..100"
    }

    candidate_targets {
        UUID user_id PK "identity users.id, không FK; mỗi ứng viên một dòng"
        UUID position_id FK "target_positions.id, NULL nếu chọn JD"
        UUID job_id "company jobs.id, không FK, NULL nếu chọn vị trí"
        TIMESTAMPTZ chosen_at "CHECK đúng một trong position_id/job_id khác NULL"
    }

    gap_results {
        UUID user_id PK "identity users.id, không FK"
        VARCHAR target_type PK "POSITION | JOB"
        UUID target_id PK "target_positions.id hoặc jobs.id, không FK"
        UUID skill_id PK "skills.id của profile-service, không FK"
        BOOLEAN mandatory
        INT required "mức yêu cầu (min_score)"
        NUMERIC current "5,2"
        NUMERIC gap "5,2, CHECK gap >= 0"
        TIMESTAMPTZ computed_at
    }

    skill_course_mappings {
        UUID id PK
        UUID skill_id UK "skills.id của profile-service, không FK; UNIQUE (skill_id, lms_course_id)"
        VARCHAR lms_course_id UK "100, mã khoá học bên LMS"
        VARCHAR course_name "255, tên dự phòng khi mock không trả lời"
        VARCHAR lesson_hint "500"
        VARCHAR level_from "BASIC | FAIR | GOOD | EXCELLENT"
        VARCHAR level_to "cùng tập giá trị, level_from <= level_to theo thứ tự bậc"
    }

    enrollments {
        UUID id PK
        UUID user_id UK "identity users.id, không FK; UNIQUE (user_id, lms_course_id)"
        VARCHAR lms_course_id UK "100"
        UUID skill_id "skills.id của profile-service, không FK"
        VARCHAR status "ENROLLED | IN_PROGRESS | COMPLETED"
        INT progress "0..100, mặc định 0"
        NUMERIC score "5,2, thang 100, nullable"
        TIMESTAMPTZ enrolled_at
        TIMESTAMPTZ completed_at "nullable"
        TIMESTAMPTZ evidence_synced_at "nullable; chỉ đặt khi đã ghi bằng chứng; trống = còn nợ bằng chứng (gồm cả COMPLETED chưa có điểm hợp lệ), lần sau thử lại"
    }

    learning_paths {
        UUID id PK
        UUID user_id "identity users.id, không FK"
        VARCHAR target_type "POSITION | JOB"
        UUID target_id "id vị trí hoặc tin tuyển dụng, không FK"
        INT readiness_at_start "0..100, chụp lúc tạo"
        VARCHAR status "ACTIVE | ARCHIVED"
        TIMESTAMPTZ created_at
        TIMESTAMPTZ archived_at "nullable; chỉ có khi ARCHIVED"
        UUID active_user_id UK "bằng user_id khi ACTIVE, NULL khi ARCHIVED; UNIQUE"
    }

    learning_path_steps {
        UUID path_id PK "FK learning_paths.id, ON DELETE CASCADE"
        INT step_order PK ">= 1"
        UUID skill_id "skills.id của profile-service, không FK"
        VARCHAR lms_course_id UK "100; UNIQUE (path_id, lms_course_id)"
        BOOLEAN mandatory
        VARCHAR status "TODO | DOING | DONE"
        TIMESTAMPTZ done_at "nullable; chỉ có khi DONE"
    }

    learning_paths ||--o{ learning_path_steps : "có các bước"

    candidate_cohorts {
        UUID user_id PK "identity users.id, không FK; bản sao từ profile-service, không có FK liên service"
        VARCHAR full_name "255"
        VARCHAR class_code "100; chỉ mục (class_code, course_name)"
        VARCHAR course_name "255"
        TIMESTAMPTZ synced_at "thời điểm đồng bộ cuối"
    }

    uploaded_files {
        UUID id PK
        UUID user_id "identity UUID"
        VARCHAR content_type "PDF, JPEG, PNG"
        BIGINT size_bytes "1..5242880"
        TIMESTAMPTZ created_at
    }

    educations {
        UUID id PK
        UUID user_id "identity UUID"
        VARCHAR school
        VARCHAR major
        DATE from_date
        DATE to_date
        NUMERIC gpa "0..10, optional"
        VARCHAR note
    }

    certificates {
        UUID id PK
        UUID user_id "identity UUID"
        VARCHAR name
        VARCHAR issuer
        DATE issued_at
        DATE expires_at
        VARCHAR file_url "owned upload; optional"
        VARCHAR file_type "derived MIME"
    }

    candidate_profiles {
        UUID user_id PK "identity users.id; không FK xuyên service"
        VARCHAR full_name
        DATE dob
        VARCHAR gender "MALE | FEMALE | OTHER"
        VARCHAR phone "10 chữ số, bắt đầu bằng 0"
        VARCHAR email "không đổi email đăng nhập"
        VARCHAR address
        VARCHAR avatar_url
        VARCHAR headline
        VARCHAR summary
        VARCHAR program "LMS; chỉ đọc"
        VARCHAR class_code "LMS; chỉ đọc"
        VARCHAR course_name "LMS; chỉ đọc"
        VARCHAR visibility "mặc định PRIVATE"
        TIMESTAMPTZ updated_at
    }

    skills {
        UUID id PK
        VARCHAR code UK "JAVA, SQL..."
        VARCHAR name
        VARCHAR skill_group
        BOOLEAN active "NT-12: tắt thì không chọn mới, dữ liệu cũ giữ"
    }

    skill_mappings {
        UUID id PK
        VARCHAR source "LMS | EXAM | PM"
        VARCHAR source_code "JAVA01..."
        UUID skill_id FK
        NUMERIC weight
    }

    external_records {
        UUID id PK
        UUID user_id
        VARCHAR source "LMS | EXAM | PM"
        VARCHAR source_code
        VARCHAR source_ref "UK cùng user_id, source"
        VARCHAR title
        NUMERIC score
        NUMERIC score_max
        TIMESTAMPTZ recorded_at
        BOOLEAN verified
        VARCHAR source_key "UK cùng source (NT-05)"
        JSONB payload "bản ghi gốc từ mock"
        TIMESTAMPTZ synced_at
    }

    manual_overrides {
        UUID id PK
        UUID record_id FK
        VARCHAR field "score | title"
        VARCHAR value
        VARCHAR reason "NOT NULL"
        UUID staff_id
        TIMESTAMPTZ created_at
    }

    sync_runs {
        UUID id PK
        VARCHAR trigger "NIGHTLY | ON_OPEN | MANUAL"
        UUID user_id "NULL khi job đêm lỗi sớm"
        VARCHAR status "SUCCESS | FAILED"
        TIMESTAMPTZ started_at
        TIMESTAMPTZ finished_at
        VARCHAR error
        JSONB counts
        UUID triggered_by
    }

    skill_evidences {
        UUID id PK
        UUID user_id
        UUID skill_id FK
        VARCHAR source "LMS | EXAM | INTERNSHIP | MENTOR | SELF"
        VARCHAR source_ref
        VARCHAR title
        NUMERIC score "0-100"
        NUMERIC weight
        TIMESTAMPTZ recorded_at
        BOOLEAN verified
        UUID external_record_id FK "NULL nếu không từ nguồn ngoài"
    }

    skill_scores {
        UUID user_id PK
        UUID skill_id PK
        NUMERIC verified_score "NULL nếu chỉ tự khai"
        NUMERIC self_score
        VARCHAR level "BASIC | FAIR | GOOD | EXCELLENT"
        TIMESTAMPTZ updated_at
    }

    score_weights {
        VARCHAR source PK "LMS | EXAM | INTERNSHIP | MENTOR"
        NUMERIC weight "0-100, tổng 4 nguồn = 100; mặc định 30/20/25/25 (V23, DG-03)"
        UUID updated_by "ADMIN"
        TIMESTAMPTZ updated_at
    }

    score_adjustments {
        UUID id PK
        UUID user_id "identity users.id, không FK"
        UUID skill_id FK "skills.id"
        NUMERIC old_score "20,6; NULL hoặc 0..100"
        NUMERIC new_score "20,6; CHECK 0..100"
        VARCHAR reason "1000, CHECK LENGTH(TRIM(reason)) > 0"
        UUID admin_id "ADMIN (identity users.id, không FK)"
        TIMESTAMPTZ created_at
        TIMESTAMPTZ removed_at "NULL = đang hiệu lực"
        UUID removed_by "admin đã gỡ/thay thế; NULL khi đang hiệu lực"
    }

    badges {
        UUID id PK
        VARCHAR code UK "50, UNIQUE (JAVA_PROFICIENT, IOC_COMPLETED)"
        VARCHAR name "200"
        VARCHAR icon "100, nullable"
        JSONB rule "JSON quy tắc"
    }

    user_badges {
        UUID id PK
        UUID user_id "identity users.id, không FK"
        UUID badge_id FK "badges.id"
        TIMESTAMPTZ granted_at
        TIMESTAMPTZ revoked_at "NULL = đang hiệu lực; CHECK >= granted_at"
    }

    evaluation_templates {
        UUID id PK
        VARCHAR name UK
        VARCHAR description
        BOOLEAN active
        TIMESTAMPTZ created_at
        TIMESTAMPTZ updated_at
    }

    evaluation_criteria {
        UUID id PK
        UUID template_id FK
        VARCHAR name
        VARCHAR description
        NUMERIC weight "0-100"
        INT max_score "1-100"
        INT sort_order
    }

    change_logs {
        UUID id PK
        VARCHAR entity "SKILL | SCORE_WEIGHT | EVALUATION_TEMPLATE | PROFILE | EVIDENCE | DATA_REPORT | SCORE_ADJUSTMENT (V24)"
        VARCHAR entity_id
        VARCHAR field
        VARCHAR old_value
        VARCHAR new_value
        VARCHAR reason "bắt buộc khi sửa hồ sơ, bằng chứng, đặt điểm chỉnh tay"
        UUID admin_id
        TIMESTAMPTZ created_at
    }

    data_reports {
        UUID id PK
        UUID user_id "ứng viên báo"
        UUID evidence_id FK "NULL nếu bằng chứng đã bị xoá"
        VARCHAR evidence_title "chụp lại lúc báo"
        VARCHAR skill_name
        VARCHAR content
        VARCHAR status "OPEN | RESOLVED | REJECTED"
        VARCHAR resolution
        UUID resolved_by
        TIMESTAMPTZ resolved_at
        TIMESTAMPTZ created_at
    }

    skill_profile_states {
        UUID user_id PK
        BOOLEAN consented "ứng viên đồng ý công khai"
        BOOLEAN approved "cán bộ đã duyệt"
    }

    users {
        UUID id PK
        VARCHAR email UK "chữ thường"
        VARCHAR password_hash "NULL với user SSO"
        VARCHAR full_name "NOT NULL"
        VARCHAR role "CANDIDATE | HR | MENTOR | STAFF | ADMIN"
        VARCHAR lms_user_id UK "NULL với HR"
        UUID company_id "chỉ HR, trỏ companies.id"
        BOOLEAN must_change_password
        INT failed_login_count
        TIMESTAMPTZ locked_until
        TIMESTAMPTZ locked_at "DN-05, cán bộ khoá riêng"
        VARCHAR locked_reason "DN-05"
        TIMESTAMPTZ company_locked_at "DN-07, khoá theo công ty"
        VARCHAR status "ACTIVE | LOCKED"
        TIMESTAMPTZ created_at
    }

    password_reset_tokens {
        UUID id PK
        UUID user_id FK
        VARCHAR token_hash UK "chỉ lưu hash"
        TIMESTAMPTZ expires_at
        TIMESTAMPTZ used_at
    }

    used_sso_tickets {
        VARCHAR ticket PK
        TIMESTAMPTZ used_at
    }

    evaluation_templates {
        UUID id PK
        VARCHAR name
        VARCHAR position "vị trí/ngành áp dụng, có thể NULL"
        VARCHAR context "INTERNSHIP | INTERVIEW"
        BOOLEAN active
        VARCHAR target_position_code "mã vị trí của learning-service, không FK, có thể NULL"
    }

    evaluation_criteria {
        UUID id PK
        UUID template_id FK
        VARCHAR skill_code "mã kỹ năng của profile-service, không FK"
        VARCHAR description
        NUMERIC weight "> 0"
    }

    evaluations {
        UUID id PK
        UUID template_id FK
        UUID user_id "ứng viên (identity users.id), không FK"
        UUID mentor_id "mentor tạo phiếu (identity users.id), không FK"
        VARCHAR context "INTERNSHIP | INTERVIEW"
        UUID batch_id "đợt thực tập, chưa kiểm ở DG-01"
        UUID interview_round_id "vòng phỏng vấn, chưa kiểm ở DG-01"
        VARCHAR status "DRAFT | SUBMITTED"
        TEXT overall_comment
        TIMESTAMPTZ submitted_at
        TIMESTAMPTZ created_at
        TIMESTAMPTZ updated_at
    }

    evaluation_scores {
        UUID evaluation_id PK "FK evaluations.id, ON DELETE CASCADE"
        UUID criterion_id PK "FK evaluation_criteria.id"
        INT score "0..100"
        TEXT comment
    }

    self_assessments {
        UUID id PK
        UUID user_id "ứng viên (identity users.id), không FK"
        UUID template_id FK
        TIMESTAMPTZ submitted_at
    }

    self_assessment_scores {
        UUID assessment_id PK,FK "FK self_assessments.id, ON DELETE CASCADE"
        UUID skill_id PK "id danh mục của profile-service, không FK"
        INT score "0..100, CHECK"
        TEXT note
    }

    self_assessment_locks {
        UUID user_id PK "khoá một dòng mỗi ứng viên để tuần tự hoá lần gửi"
    }
```

## Bảng theo service

| Service | Schema | Bảng | Migration | Task |
| --- | --- | --- | --- | --- |
| identity-service | `public` | `users`, `used_sso_tickets`, `password_reset_tokens` | `V1__identity_init.sql` | NT-01 |
| company-service | `company` | `companies`, `company_hr` | `V1__company_init.sql` | DN-01 |
| company-service | `company` | thêm `locked_at` vào `company_hr` | `V2__company_hr_lock.sql` | DN-05 |
| company-service | `company` | `jobs`, `job_skills` | `V3__jobs.sql` | DN-02 |
| company-service | `company` | `company_actions` (lịch sử thao tác của cán bộ, chỉ thêm); chỉ mục `idx_jobs_status_deadline (status, deadline)`; backfill `jobs.reviewed_at` | `V6__job_review.sql` | DN-07 |
| company-service | `company` | chỉ mục `idx_jobs_city (city)` và `idx_job_skills_skill_id (skill_id)` | `V8__job_board_indexes.sql` | DN-04 |
| company-service | `company` | `job_views` (lượt xem chi tiết JD) và chỉ mục `idx_job_views_job_viewed (job_id, viewed_at)` | `V9__job_views.sql` | DN-04 |
| company-service | `company` | `company_branch` (chi nhánh công ty, `UNIQUE (company_id, name_lower)`) và chỉ mục `ix_company_branch_company (company_id, status)` | `V11__company_branches.sql` | DN-01 |
| company-service | `company` | thêm `jobs.branch_id` (nullable, không backfill), khoá ngoại `fk_jobs_branch` tới `company_branch(id)` và chỉ mục `idx_jobs_branch (branch_id)` | `V12__job_branch.sql` | DN-02 |
| identity-service | `public` | thêm `company_locked_at` vào `users` (khoá theo công ty, tách khỏi `locked_at` khoá riêng) | `V3__company_lock.sql` | DN-07 |
| profile-service | `profile` | `skills`, `skill_mappings`, `skill_evidences`, `skill_scores`, `external_records`, `skill_profile_states` | `V1__skill_profile.sql` → `V3__external_records_and_profile_state.sql` | HS-01 |
| profile-service | `profile` | `manual_overrides`, `sync_runs`; thêm `source_key`, `payload`, `synced_at` vào `external_records` | `V8__nt05_external_sync.sql` | NT-05 |
| profile-service | `profile` | `score_weights` (DG-03 dùng), `evaluation_templates`, `evaluation_criteria` (DG-01 dùng), `change_logs`, `data_reports`; thêm `active` vào `skills` | `V17__nt12_admin.sql` | NT-12 |
| profile-service | `profile` | đặt lại trọng số mặc định `score_weights` thành LMS 30, EXAM 20, INTERNSHIP 25, MENTOR 25 khi chưa có dòng nào bị sửa (`updated_by IS NOT NULL`) | `V23__default_score_weights.sql` | DG-03 |
| profile-service | `profile` | `score_adjustments` (điểm chỉnh tay của admin, CHECK `old_score`/`new_score` 0..100 và `LENGTH(TRIM(reason)) > 0`, chỉ mục `idx_score_adjustments_user_skill_created`, `idx_score_adjustments_user`); mở rộng CHECK `ck_change_logs_entity` của `change_logs` thêm `SCORE_ADJUSTMENT` | `V24__score_adjustments.sql` | DG-03 |
| profile-service | `profile` | `badges` (danh mục huy hiệu, quy tắc `JSONB`), `user_badges` (CHECK `revoked_at IS NULL OR revoked_at >= granted_at`, chỉ mục `idx_user_badges_user_badge`, `idx_user_badges_badge`); seed hai huy hiệu `JAVA_PROFICIENT` ("Java Thành thạo") và `IOC_COMPLETED` ("Hoàn thành IOC") | `V25__badges.sql` | DG-03 |
| recruitment-service | `recruitment` | `applications`, `application_status_history`, `application_notification_outbox`, `interview_rounds`, `interview_round_revisions`, `application_status_notification_outbox` | `V1__applications.sql` → `V3__status_notification_outbox.sql` | UT-01, UT-02 |
| assessment-service | `assessment` | `evaluation_templates`, `evaluation_criteria`, `evaluations`, `evaluation_scores` | `V1__evaluations.sql` | DG-01 |
| assessment-service | `assessment` | seed 2 mẫu phiếu ban đầu (Java Backend – Thực tập, Phỏng vấn kỹ thuật chung; V5 nâng tổng lên 5 mẫu) | `V2__seed_templates.sql` | DG-01 |
| assessment-service | `assessment` | thêm `target_position_code` vào `evaluation_templates` và chỉ mục `idx_evaluation_templates_target_position_code (target_position_code)`; bảng `self_assessments` kèm chỉ mục `idx_self_assessments_user_submitted (user_id, submitted_at DESC)`, `self_assessment_scores` (`CHECK (score BETWEEN 0 AND 100)`, FK `ON DELETE CASCADE`), `self_assessment_locks` | `V4__self_assessments.sql` | DG-02 |
| assessment-service | `assessment` | `UPDATE` gắn `JAVA_BACKEND_FRESHER` cho mẫu Java Backend – Thực tập; seed 3 mẫu bối cảnh `INTERNSHIP` kèm tiêu chí: Frontend ReactJS – Thực tập (`FRONTEND_REACT_FRESHER`), Tester – Thực tập (`TESTER`), Fullstack – Thực tập (`FULLSTACK`) | `V5__seed_position_templates.sql` | DG-02 |
| learning-service | `learning` | `target_positions`, `position_skills`, `candidate_targets`, `gap_results` | `V1__gap_analysis.sql` | DT-01 |
| learning-service | `learning` | seed 4 vị trí mẫu và kỹ năng yêu cầu của từng vị trí | `V2__seed_positions.sql` | DT-01 |
| learning-service | `learning` | `skill_course_mappings` (ánh xạ kỹ năng - khoá học LMS, `UNIQUE (skill_id, lms_course_id)`), `enrollments` (ghi danh khoá học, `UNIQUE (user_id, lms_course_id)`) và chỉ mục `idx_enrollments_status (status)` | `V3__course_enrollments.sql` | DT-02 |
| learning-service | `learning` | seed 10 ánh xạ kỹ năng - khoá học LMS | `V4__seed_course_mappings.sql` | DT-02 |
| learning-service | `learning` | `learning_paths` (lộ trình theo mục tiêu, kèm `active_user_id` `UNIQUE`, chỉ mục `idx_learning_paths_user_created (user_id, created_at DESC)`), `learning_path_steps` (PK `(path_id, step_order)`, `UNIQUE (path_id, lms_course_id)`, FK `ON DELETE CASCADE`) | `V5__learning_paths.sql` | DT-03 |
| learning-service | `learning` | `candidate_cohorts` (bản sao tên, lớp, khoá của ứng viên từ profile-service; `user_id` khoá chính, không FK liên service), chỉ mục `idx_candidate_cohorts_class_course (class_code, course_name)` | `V6__candidate_cohorts.sql` | DT-04 |

Bảng `job_views` thuộc schema `company` (DN-04 ghi mỗi lần mở `GET /public/jobs/{id}` với `track=true`, phục vụ thống kê UT-05; `user_id` không đặt khoá ngoại chéo schema và nhận `NULL` với khách).

Bảng `gap_results` (schema `learning`) là ảnh chụp kết quả mỗi lần phân tích: xoá rồi chèn lại theo `(user_id, target_type, target_id)`, lưu cả kỹ năng đã đạt (`gap = 0`) để dựng lại readiness; DT-02 lấy kết quả khoảng thiếu qua `GapAnalysisService.analyze` (không đọc trực tiếp bảng `gap_results`) và DT-03 sẽ đọc bảng này. `candidate_targets` mỗi ứng viên một dòng, đổi mục tiêu là ghi đè; `user_id`, `job_id` và các cột `*_id` của `gap_results` chỉ lưu id, không có khoá ngoại chéo service.

Bảng `enrollments` (schema `learning`, DT-02) có khoá duy nhất `(user_id, lms_course_id)`: mỗi ứng viên ghi danh một khoá đúng một lần, kể cả khi khác `skill_id`. `evidence_synced_at` trống nghĩa là còn nợ bằng chứng (đã `COMPLETED` nhưng chưa ghi sang profile-service, lần đồng bộ sau ghi bù). `score` lưu thang 100 (điểm LMS thang 10 nhân 10). `skill_course_mappings` có `UNIQUE (skill_id, lms_course_id)`, `level_from` ≤ `level_to` theo thứ tự bậc và `course_name` chỉ là tên dự phòng khi LMS không trả lời. `user_id`, `skill_id` chỉ lưu id, không có khoá ngoại chéo service; `lms_course_id` là mã khoá học bên LMS.

Bảng `learning_paths` và `learning_path_steps` (schema `learning`, DT-03): một người chỉ có một lộ trình `ACTIVE` nhờ cột `active_user_id` (bằng `user_id` khi `ACTIVE`, NULL khi `ARCHIVED`, có `UNIQUE`; dùng cột này thay cho chỉ mục riêng phần vì H2 dùng cho test không hỗ trợ). `readiness_at_start` chụp lúc tạo lộ trình; `archived_at` chỉ có khi `ARCHIVED`. `mandatory` lưu ngay trên bước để `GET` không phụ thuộc profile-service; `done_at` có đúng khi `status = 'DONE'`. `user_id`, `target_id`, `skill_id`, `lms_course_id` chỉ lưu id, không có khoá ngoại chéo service (chỉ `learning_path_steps.path_id` có FK nội bộ tới `learning_paths.id`).

Bảng `candidate_cohorts` (schema `learning`, DT-04) là bản sao họ tên, mã lớp và tên khoá của ứng viên từ `profile.candidate_profiles`, không có khoá ngoại liên service. learning-service ghi bản sao khi ứng viên ghi danh khoá học và `EnrollmentRefreshJob` bù cho người đã ghi danh mà chưa có bản sao; màn "Đào tạo bổ sung" của cán bộ lọc theo lớp và khoá trên bảng này (một truy vấn gộp, không gọi profile-service).

Bảng `self_assessment_locks` (schema `assessment`) giữ tối đa một dòng mỗi ứng viên (`user_id`), dùng để khoá mức dòng trong transaction nhằm tuần tự hoá các lần gửi tự đánh giá đồng thời và bảo đảm cửa sổ trượt 7 ngày (DG-02). Các cột `user_id` (trỏ `users.id` của identity-service) và `skill_id` trong `self_assessment_scores` (trỏ `skills.id` của profile-service) chỉ lưu id tham chiếu, không đặt khoá ngoại chéo service.

Bảng `score_adjustments`, `badges` và `user_badges` (schema `profile`, DG-03): các tham chiếu chéo service (`user_id`, `admin_id` trỏ `users.id` của identity-service; và `skill_id` khi dùng ở service khác ngoài profile-service) không đặt khoá ngoại chéo service (trong cùng schema `profile`, `score_adjustments.skill_id` có FK nội bộ tới `skills.id` và `user_badges.badge_id` có FK tới `badges.id`). Ràng buộc tối đa một dòng hiệu lực (`removed_at IS NULL` ở `score_adjustments`, `revoked_at IS NULL` ở `user_badges`) cho mỗi cặp được tầng service bảo đảm dưới khoá hồ sơ, không do chỉ mục (vì H2 dùng cho test không hỗ trợ chỉ mục riêng phần).

### Quan hệ tuyển dụng UT-02

```mermaid
erDiagram
    applications ||--o{ application_status_history : status
    applications ||--o{ interview_rounds : rounds
    interview_rounds ||--o{ interview_round_revisions : audit
    application_status_history ||--o| application_status_notification_outbox : email
    applications ||--o{ application_notification_outbox : initial_hr_email
    applications {
      UUID id PK
      UUID job_id "JD ở company-service"
      UUID user_id "ứng viên ở identity-service"
      UUID company_id "công ty ở company-service"
      VARCHAR status
      UUID cv_id "CV ở profile-service"
    }
    interview_rounds {
      UUID id PK
      UUID application_id FK
      INT round_no "unique với application_id"
      VARCHAR result "PENDING | PASS | FAIL"
      NUMERIC score "0..100; nullable"
    }
    interview_round_revisions {
      UUID id PK
      UUID round_id FK
      UUID application_id FK
      VARCHAR old_result
      VARCHAR new_result
    }
    application_status_history {
      UUID id PK
      UUID application_id FK
      VARCHAR from_status
      VARCHAR to_status
    }
    application_status_notification_outbox {
      UUID id PK
      UUID status_history_id FK "unique"
      UUID application_id FK
      UUID user_id "email hiện hành tra từ identity"
      VARCHAR status "PENDING | PROCESSING | SENT | FAILED"
    }
```

Điểm khớp DN-06 không lưu trong schema recruitment. Chi tiết UT-02 đọc điểm hiện hành qua API của owner DN-06.

## Quy ước

- **Mỗi service một schema** trong database chung `rikkei_jobs`, cấu hình trong `application.yml` của service:

  ```yaml
  spring:
    jpa.properties.hibernate.default_schema: <service>
    flyway:
      schemas: <service>
      default-schema: <service>
  ```

  Bảng lịch sử Flyway nằm trong schema đó, nên các service migrate độc lập, khởi động theo thứ tự nào cũng được.
  `identity-service` đã merge trước quy ước này nên giữ schema `public`.
- **Tên migration** đánh số tăng dần, 3 chữ số: `V001__mo_ta.sql`, `V002__...`. Flyway so số theo giá trị, nên
  `V1__` của identity và company tương đương `V001`; migration tiếp theo của hai service này là `V002__`.
- **Không sửa migration đã merge.** Muốn đổi thì thêm migration mới.
- **Không đặt khoá ngoại giữa hai service.** Ví dụ `users.company_id` chỉ lưu id; tính đúng do seed và API tạo HR (DN-01) bảo đảm.
- **Seed** chỉ chạy với profile `dev` (`app.dev-data.enabled`), chạy lại không tạo trùng. ID cố định của dữ liệu mẫu:

  | Dữ liệu | ID |
  | --- | --- |
  | Công ty A (hr1, hr-new) | `00000000-0000-0000-0000-0000000000a1` |
  | Công ty B (hr2) | `00000000-0000-0000-0000-0000000000b2` |
  | 5 JD mẫu của Công ty A (DN-02) | `00000000-0000-0000-0003-000000000001` … `…000000000005` |

## Kiểm tra từ DB trống

```bash
docker compose --env-file .env -f infra/compose.yaml up -d postgres
cd server
mvn install -DskipTests
mvn -f services/identity-service/pom.xml spring-boot:run "-Dspring-boot.run.profiles=dev"   # tạo users..., seed 9 tài khoản
mvn -f services/company-service/pom.xml spring-boot:run "-Dspring-boot.run.profiles=dev"    # tạo company.*, seed A/B + liên kết HR + 5 JD mẫu
```

Test tự động chạy cùng các migration trên H2 (`mvn test`), nên migration lỗi sẽ làm test đỏ.
