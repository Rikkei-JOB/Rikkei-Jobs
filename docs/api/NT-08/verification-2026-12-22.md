# NT-11 · Kết quả chạy lại NT-08 ngày 22/12/2026

[Backlog và commit từng lỗi](../../bugs.md) · [PR #89](https://github.com/Rikkei-JOB/Rikkei-Jobs/pull/89) · [Kiểm tra giao diện](../NT-11.md)

Chạy trong môi trường phát triển với JDK 21, Maven và Docker. Kết quả lấy từ báo cáo Surefire của hai lượt riêng. Mỗi lớp dưới đây có 0 thất bại, 0 lỗi thực thi và 0 ca bỏ qua. Hai lượt trùng một phần ở kiểm tra phân công và quyền mời, vì vậy không cộng thành tổng số ca độc lập.

## Bộ NT-08 mặc định · 139 ca đạt

```sh
sh scripts/nt08/test-security.sh
```

| Lớp | Đạt |
|---|---:|
| `Nt08ConfigKnownBugsTest` | 1 |
| `Nt08JwtAttackTest` | 10 |
| `Nt08SessionTest` | 1 |
| `Nt08BrowserSessionTest` | 4 |
| `Nt08IdentityKnownBugsTest` | 2 |
| `Nt08IdentitySecurityTest` | 14 |
| `Nt08ProfileKnownBugsTest` | 1 |
| `Nt08ProfileSecurityTest` | 19 |
| `Nt08CompanyKnownBugsTest` | 3 |
| `Nt08CompanySecurityTest` | 20 |
| `Nt08AssessmentKnownBugsTest` | 1 |
| `Nt08AssessmentSecurityTest` | 14 |
| `Nt08LearningSecurityTest` | 12 |
| `InternalInvitationApiTest` | 1 |
| `Nt08RecruitmentKnownBugsTest` | 3 |
| `Nt08RecruitmentSecurityTest` | 21 |
| `Nt08AiSecurityTest` | 12 |

## Kiểm thử bổ sung · 80 ca đạt

```sh
cd server
mvn test "-Dtest=AdminLockAuthTest,AdminUserApiTest,AuthFlowIntegrationTest,DevFeaturesDefaultOffTest,MockLmsSsoIntegrationTest,Nt08AssessmentKnownBugsTest,CandidateApplicationApiTest,InternalInvitationApiTest" -Dsurefire.failIfNoSpecifiedTests=false
```

| Lớp | Đạt |
|---|---:|
| `AdminLockAuthTest` | 8 |
| `AdminUserApiTest` | 4 |
| `AuthFlowIntegrationTest` | 21 |
| `DevFeaturesDefaultOffTest` | 2 |
| `MockLmsSsoIntegrationTest` | 7 |
| `Nt08AssessmentKnownBugsTest` | 1 |
| `CandidateApplicationApiTest` | 11 |
| `InternalInvitationApiTest` | 26 |

## Kiểm tra qua gateway với dữ liệu dev

Chạy [smoke-roles.ps1](../../../scripts/nt08/smoke-roles.ps1) theo hai đợt trên cùng DB thử nghiệm đã nạp seed NT-16. Đợt Core gồm identity, profile, company, recruitment và gateway. Đợt Extended giữ identity và gateway, chạy assessment, learning và AI. Cả hai dùng cùng mock LMS. Lặp lại đăng nhập mentor và quản trị ở đợt sau.

| Kịch bản | Kết quả |
|---|---|
| Core | 35/35 đạt, gồm S10 trả 400 cho trang quá lớn và H6 trả 403 với mã CONTACT_LOCKED |
| Extended | 7/7 đạt, gồm mẫu phiếu của mentor, cấu hình và nhật ký AI, phân quyền mục tiêu |
| Tổng sau khi loại hai bước đăng nhập trùng | 40/40 đạt |

```powershell
pwsh -File scripts/nt08/smoke-roles.ps1 -Phase Core
pwsh -File scripts/nt08/smoke-roles.ps1 -Phase Extended
```

Trên PowerShell 7, script giữ nội dung HTTP 4xx để kiểm tra H6. Lượt trước khi sửa script không đọc được mã lỗi. Các điều kiện kiểm tra trạng thái, mã lỗi và thông tin liên hệ không thay đổi.

## Đối chiếu các lỗi

- BUG-01 đến BUG-05, BUG-08 đến BUG-11 có 11 ca trong các lớp `KnownBugsTest`. Lượt bổ sung kiểm tra cả trường hợp mentor bị từ chối và không có bản ghi phiếu mới.
- BUG-06 và BUG-07 có kiểm tra phiên trình duyệt, phiên bị thu hồi, khóa tài khoản và đổi mật khẩu. Playwright kiểm tra CSP, chặn nhúng trang và loại bỏ token cũ khỏi bộ nhớ trình duyệt.
- BUG-12 kiểm tra số truy vấn ở 1.000 ứng viên trong `InternalInvitationApiTest` với kết quả 7 câu SQL. [X3 trên seed NT-16](load-report.md) có 0 lỗi HTTP. Lượt đầu p95 2.067 ms, lượt thứ hai 804,2 ms.
- BUG-13 đã sửa trong NT-08. Nhóm company khởi tạo thành công, 20 ca bảo mật và 3 ca hồi quy đều đạt.
- [Bảng số liệu ngày 20/12](regression-2026-12-20.json) lưu riêng cho lần chạy trước. Các bước smoke và đo tải trong [báo cáo ngày 09/12](verification-2026-12-09.md) thuộc phiên bản cũ.
