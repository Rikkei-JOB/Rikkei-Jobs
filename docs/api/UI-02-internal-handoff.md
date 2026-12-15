# UI-02: bàn giao thay đổi API nội bộ cho nhóm UT

Ghi chú cho thành viên làm mã UT. Đọc xong là biết phần nào của mình cần chỉnh. Hợp đồng chi tiết nằm ở `docs/api/company-openapi.yaml`.

## 1. Điều gì đổi ở JD (UI-02 M3)

- JD chọn **nhiều tỉnh/thành** (bảng `job_provinces`) thay vì HR chọn một chi nhánh.
- `jobs.branch_id` không còn do HR chọn. JD cũ vẫn giữ nguyên giá trị đã có.

## 2. `offer-location`: hình dạng không đổi, quy tắc suy ra mới

`GET /internal/jobs/{jobId}/offer-location?companyId=` giữ nguyên response (`jobId`, `companyId`, `branchId`, `branchName`, `address`, `city`, `branchStatus`). Quy tắc mới:

1. JD có `branch_id` gắn trực tiếp: trả chi nhánh đó, kể cả INACTIVE.
2. JD không có `branch_id`, có **đúng một tỉnh** và công ty có **đúng một chi nhánh ACTIVE** ở tỉnh đó: trả chi nhánh đó với `branchStatus = ACTIVE` (chỉ suy ra khi đọc, không ghi DB).
3. Mọi trường hợp còn lại (nhiều tỉnh, chưa có tỉnh, không có hoặc nhiều chi nhánh ACTIVE trong tỉnh): các field chi nhánh đều `null`.

Hệ quả: luồng offer hiện chặn gửi theo quy tắc 2 của spec 2026-12-09 khi chưa có chi nhánh, nên **JD mới nhiều tỉnh hoặc nhiều chi nhánh sẽ chưa gửi được offer cho tới khi UT chỉnh luồng offer**. Gợi ý: dùng chi nhánh của buổi phỏng vấn trực tiếp, hoặc cho HR chọn trong `interview-branches`. Quyết định thuộc nhóm UT.

## 3. `interview-branches` (mới)

- URL: `GET /internal/jobs/{jobId}/interview-branches?companyId={uuid}`. Gọi thẳng company-service (cổng 8085), **không qua gateway**; cần header `X-Internal-Key` (cùng `INTERNAL_SERVICE_KEY` như các API nội bộ khác), không dùng JWT.
- Trả chi nhánh ACTIVE của công ty trong request nằm trong các tỉnh của JD. `provinces` theo thứ tự danh mục, `branches` theo tỉnh rồi theo tên. JD chưa có tỉnh: hai mảng rỗng.

```json
{
  "jobId": "…",
  "companyId": "…",
  "provinces": [{ "code": "HA_NOI", "name": "Hà Nội" }, { "code": "DA_NANG", "name": "Đà Nẵng" }],
  "branches": [
    { "id": "…", "name": "Trụ sở Hà Nội", "address": "…", "provinceCode": "HA_NOI", "city": "Hà Nội" },
    { "id": "…", "name": "Chi nhánh Đà Nẵng", "address": "…", "provinceCode": "DA_NANG", "city": "Đà Nẵng" }
  ]
}
```

- Lỗi: 400 `BAD_REQUEST` (jobId hoặc companyId không phải UUID); 401 `INVALID_SERVICE_KEY` (thiếu hoặc sai khoá); 404 `NOT_FOUND` (JD không tồn tại hoặc thuộc công ty khác).

## 4. Việc UT cần làm

- **[bắt buộc] Gửi offer cho JD nhiều tỉnh hoặc JD có nhiều chi nhánh ACTIVE trong một tỉnh.** `server/services/recruitment-service/src/main/java/com/rikkei/jobs/recruitment/service/OfferLocationService.java`: hàm `resolve` khi `branchId == null` trả `blockedReason` "JD chưa có chi nhánh…", và `OfferCommandService` (dòng ~67-68) ném 409 khi có `blockedReason`. Cần quyết định nguồn địa điểm offer mới (ví dụ chi nhánh của buổi phỏng vấn trực tiếp gần nhất, hoặc HR chọn trong danh sách `interview-branches`) rồi sửa `resolve` và thông báo chặn. `HttpJobOfferLocationClient` và `JobOfferLocation` (dto/integration) không phải đổi vì hình dạng `offer-location` giữ nguyên.
- **[bắt buộc nếu đổi nguồn địa điểm] Form offer ở web.** `web/src/app/components/recruitment/offer-panel.tsx`: dòng ~79-88 gọi `hrApplicationService.offerLocation`, dòng ~321-327 ô địa điểm chỉ đọc với chú thích "Địa điểm lấy từ chi nhánh của JD, không thể chỉnh sửa trong offer."; cùng `web/src/services/hr-application.service.ts`. Cập nhật theo nguồn mới (có thể thêm ô chọn chi nhánh lấy từ `interview-branches`).
- **[tuỳ chọn] Lên lịch phỏng vấn trực tiếp tại chi nhánh.** Hiện phỏng vấn chỉ online: `interview_schedules.meet_url` trong `server/services/recruitment-service/src/main/java/com/rikkei/jobs/recruitment/entity/InterviewSchedule.java`, luồng ở `controller/HrInterviewController.java`, UI ở `web/src/app/components/interviews/interview-slot-manager.tsx` và `web/src/services/interview.service.ts`. Thêm hình thức trực tiếp: cột lưu `branch_id` (hoặc tên và địa chỉ chi nhánh tại thời điểm chọn), form chọn chi nhánh gọi `interview-branches`, email và thông báo cho ứng viên hiện địa chỉ.
- **Test và tài liệu của UT cần cập nhật theo:** `OfferJobBranchApiTest`, `HttpJobOfferLocationClientTest` (cùng ở `server/services/recruitment-service/src/test/java/com/rikkei/jobs/recruitment/`), `web/e2e/offer-job-branch-location.spec.ts`, `docs/api/UT-07-offer-employment.md`, `docs/api/ut07-openapi.yaml`, `docs/superpowers/specs/2026-12-09-offer-job-branch-location-design.md` (quy tắc 2 và 3 về JD chưa có chi nhánh).
- **Thử nhanh với dữ liệu dev:** JD mẫu nhiều tỉnh `HA_NOI` + `DA_NANG` của seeder: offer bị chặn vì không suy ra được một chi nhánh; `interview-branches` trả hai chi nhánh (xem `docs/api/interview-branches.http`).

## 5. Tin nhắn gửi nhóm UT

> UI-02 đã đổi JD sang chọn nhiều tỉnh/thành; `jobs.branch_id` không còn do HR chọn. `offer-location` giữ nguyên hình dạng nhưng JD mới có thể trả "chưa xác định" (các field chi nhánh null) khi nhiều tỉnh hoặc nhiều chi nhánh. Company-service có thêm endpoint nội bộ `GET /internal/jobs/{jobId}/interview-branches?companyId=` trả chi nhánh ACTIVE theo tỉnh của JD. Hai việc bắt buộc: (1) sửa `OfferLocationService.resolve` để JD nhiều tỉnh/nhiều chi nhánh vẫn gửi được offer (chọn nguồn địa điểm mới); (2) nếu đổi nguồn địa điểm thì sửa `offer-panel.tsx` và `hr-application.service.ts` cho khớp. Chi tiết xem `docs/api/UI-02-internal-handoff.md`.

## 6. Tài liệu liên quan

- `docs/api/company-openapi.yaml` (path `offer-location` và `interview-branches`)
- `docs/api/interview-branches.http`
