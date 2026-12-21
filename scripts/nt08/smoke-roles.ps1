# NT-08: kiểm nhanh 5 vai trò trên stack thật (qua API gateway), dùng để điền cột Đạt/Không đạt của docs/test-plan.md.
# Cần: stack đang chạy (profile dev, LMS_DEV_TICKETS_ENABLED=true) và seed NT-16 (scripts/nt16/seed.sql).
#   powershell -ExecutionPolicy Bypass -File scripts\nt08\smoke-roles.ps1
# Máy hạn chế RAM: -Phase Core (identity/profile/company/recruitment/gateway),
# sau đó -Phase Extended (identity/assessment/learning/ai/gateway). Mặc định All.
param(
    [string]$BaseUrl = 'http://localhost:8080/api/v1',
    [string]$HrPassword = 'Test@123',
    [string]$OutDir = '',
    [ValidateSet('All', 'Core', 'Extended')]
    [string]$Phase = 'All'
)
$ErrorActionPreference = 'Stop'
$BaseUrl = $BaseUrl.TrimEnd('/')
$script:passed = 0
$script:failed = 0

function Check([bool]$ok, [string]$label) {
    if ($ok) { $script:passed++; Write-Output "ĐẠT       $label" }
    else { $script:failed++; Write-Output "KHÔNG ĐẠT $label" }
}
function Call([string]$method, [string]$path, [string]$token = '', $body = $null, [hashtable]$headers = @{}) {
    $h = @{} + $headers
    if ($token) { $h.Authorization = "Bearer $token" }
    $p = @{ Method = $method; Uri = "$BaseUrl$path"; Headers = $h; UseBasicParsing = $true }
    # PowerShell 7 returns HttpResponseMessage on error. Keep the response body for status and privacy checks.
    if ($PSVersionTable.PSVersion.Major -ge 7) { $p.SkipHttpErrorCheck = $true }
    if ($null -ne $body) { $p.ContentType = 'application/json; charset=utf-8'; $p.Body = [Text.Encoding]::UTF8.GetBytes((ConvertTo-Json -Depth 10 -InputObject $body)) }
    try { $r = Invoke-WebRequest @p; return [pscustomobject]@{ Status = [int]$r.StatusCode; Body = $r.Content; Headers = $r.Headers; Raw = $r } }
    catch {
        if (-not $_.Exception.Response) { throw }
        $resp = $_.Exception.Response
        $text = ''
        try { $text = (New-Object IO.StreamReader($resp.GetResponseStream())).ReadToEnd() } catch { }
        return [pscustomobject]@{ Status = [int]$resp.StatusCode; Body = $text; Headers = @{}; Raw = $null }
    }
}
function Json($r) { if ($r.Body -is [byte[]]) { return $null }; try { $r.Body | ConvertFrom-Json } catch { $null } }
function Sso([string]$lmsId) {
    $ticket = Json (Call POST '/auth/dev/sso-ticket' '' @{ lmsUserId = $lmsId })
    (Json (Call POST '/auth/sso' '' @{ ticket = $ticket.ticket })).accessToken
}
function Login([string]$email) { (Json (Call POST '/auth/login' '' @{ email = $email; password = $HrPassword })).accessToken }
function SeedUuid([string]$text) {
    $md5 = [Security.Cryptography.MD5]::Create().ComputeHash([Text.Encoding]::UTF8.GetBytes($text))
    $hex = -join ($md5 | ForEach-Object { $_.ToString('x2') })
    "$($hex.Substring(0,8))-$($hex.Substring(8,4))-$($hex.Substring(12,4))-$($hex.Substring(16,4))-$($hex.Substring(20))"
}
$contact = '(?i)"(email|phone|phoneNumber)"\s*:\s*"[^"]+"|[A-Z0-9._%+-]+@[A-Z0-9.-]+\.[A-Z]{2,}|(?<![\dA-Za-z-])(?:\+?84|0)(?:[\s.]?\d){9}(?![\dA-Za-z])'
$job = SeedUuid 'nt16-job-1'

if ($Phase -ne 'Extended') {
    Write-Output "== Ứng viên (lms-sv-001)"
    $candidate = Sso 'lms-sv-001'
    Check ($null -ne $candidate) 'C1 đăng nhập qua LMS'
    Check ((Json (Call GET '/auth/me' $candidate)).role -eq 'CANDIDATE') 'C1 /auth/me trả CANDIDATE'
    $me = Call GET '/profiles/me' $candidate
    Check ($me.Status -eq 200) 'C2 xem hồ sơ của mình (200)'
    Check ((Call GET '/recruitment/hr/applications' $candidate).Status -eq 403) 'C8 gọi API của HR → 403'
    Check ((Call GET '/admin/users' $candidate).Status -eq 403) 'C8 gọi API quản trị → 403'
    Check ((Call GET "/jobs/$job/candidates" $candidate).Status -eq 403) 'C8 tìm ứng viên (API HR) → 403'

    Write-Output "== HR (hr1, hr2)"
    $hr1 = Login 'hr1@rikkeijobs.test'
    $hr2 = Login 'hr2@rikkeijobs.test'
    Check ($null -ne $hr1 -and $null -ne $hr2) 'H1 đăng nhập email/mật khẩu'
    $search = Call GET "/jobs/$job/candidates?size=50" $hr1
    $found = Json $search
    Check ($search.Status -eq 200 -and $found.total -gt 0) "H2 tìm ứng viên JD seed NT-16 (total=$($found.total))"
    Check ($search.Body -notmatch $contact) 'H2 kết quả tìm không có email/SĐT'
    $sqli = Json (Call GET "/jobs/$job/candidates?q=$([uri]::EscapeDataString("' OR '1'='1"))" $hr1)
    Check ($sqli.total -eq 0) 'H3 SQL injection ở ô tìm → 0 kết quả'
    $export = Call GET "/jobs/$job/candidates/export" $hr1
    Check ($export.Status -eq 200) 'H4 xuất Excel (200)'
    if ($export.Raw) {
        $ctype = [string]$export.Raw.Headers['Content-Type']
        Check ($ctype -like '*spreadsheetml*') 'H4 file đúng định dạng .xlsx'
        # Windows PowerShell trả chuỗi, PowerShell 7 có thể trả mảng chuỗi.
        $rowHeader = @($export.Raw.Headers['X-Export-Rows'])[0]
        $exported = 0
        Check ([int]::TryParse($rowHeader, [ref]$exported) -and $exported -eq [Math]::Min([int]$found.total, 1000)) "H4 số dòng = số ứng viên tìm được ($rowHeader)"
        if ($OutDir) { [IO.File]::WriteAllBytes((Join-Path $OutDir 'ung-vien-nt16-job-1.xlsx'), $export.Raw.RawContentStream.ToArray()) }
    }
    Check ((Call GET "/jobs/$job/candidates/export" $hr2).Status -eq 404) 'H7 HR công ty B xuất Excel JD của công ty A → 404'
    Check ((Call GET "/jobs/$job/candidates" $hr2).Status -eq 404) 'H7 HR công ty B tìm ứng viên JD của công ty A → 404'
    $board = Call GET "/jobs/$job/board" $hr1
    Check ($board.Status -eq 200 -and $board.Body -notmatch $contact) 'H5 kanban không có email/SĐT'
    $first = $found.items | Select-Object -First 1
    if ($first) {
        $locked = Call GET "/candidates/$($first.userId)/contact" $hr1
        Check ($locked.Status -eq 403 -and $locked.Body -match 'CONTACT_LOCKED' -and $locked.Body -notmatch $contact) 'H6 xem liên hệ ứng viên chưa mở → 403 CONTACT_LOCKED'
    }
    Check ((Call GET '/staff/companies' $hr1).Status -eq 403) 'H8 gọi API cán bộ → 403'
    Check ((Call GET '/staff/jobs?page=999999999&size=100' $hr1).Status -eq 403) 'H8 HR gọi /staff/jobs → 403'

    Write-Output "== Cán bộ (lms-st-001)"
    $staff = Sso 'lms-st-001'
    Check ($null -ne $staff) 'S1 đăng nhập qua LMS'
    Check ((Call GET '/staff/jobs?status=PENDING' $staff).Status -eq 200) 'S2 xem JD chờ duyệt'
    Check ((Call GET '/recruitment/staff/applications' $staff).Status -eq 200) 'S3 xem đơn ứng tuyển toàn hệ thống'
    Check ((Call GET '/staff/contact-requests' $staff).Status -eq 200) 'S4 xem yêu cầu mở liên hệ'
    Check ((Call GET '/staff/contact-access-logs' $staff).Status -eq 200) 'S5 xem nhật ký xem liên hệ'
    Check ((Call GET '/admin/skills' $staff).Status -eq 403) 'S7 gọi API quản trị kỹ năng → 403'
    Check ((Call GET '/companies/me' $staff).Status -eq 403) 'S9 gọi API của HR → 403'
    Check ((Call GET '/staff/jobs?page=999999999&size=100' $staff).Status -eq 400) 'S10 page rất lớn → 400 (BUG-03)'
}

Write-Output "== Mentor (lms-mt-001)"
$mentor = Sso 'lms-mt-001'
Check ($null -ne $mentor) 'M1 đăng nhập qua LMS'
if ($Phase -ne 'Core') {
    Check ((Call GET '/evaluation-templates' $mentor).Status -eq 200) 'M2 xem mẫu phiếu đánh giá'
    Check ((Call GET '/admin/evaluation-templates' $mentor).Status -eq 403) 'M7 gọi API quản trị mẫu phiếu → 403'
}
if ($Phase -ne 'Extended') {
    Check ((Call GET "/jobs/$job/board" $mentor).Status -eq 403) 'M8 xem kanban tuyển dụng → 403'
    Check ((Call GET '/staff/contact-access-logs' $mentor).Status -eq 403) 'M9 xem nhật ký liên hệ → 403'
}

Write-Output "== Quản trị (lms-ad-001)"
$admin = Sso 'lms-ad-001'
Check ($null -ne $admin) 'A1 đăng nhập qua LMS'
if ($Phase -ne 'Extended') {
    $users = Json (Call GET "/admin/users?q=$([uri]::EscapeDataString("' OR 1=1--"))" $admin)
    Check ($users.total -eq 0) 'A2 SQL injection ở ô tìm người dùng → 0 kết quả'
}
if ($Phase -ne 'Core') {
    Check ((Call GET '/admin/ai-config' $admin).Status -eq 200) 'A5 xem cấu hình AI'
    Check ((Call GET '/admin/ai-logs' $admin).Status -eq 200) 'A6 xem nhật ký AI'
    Check ((Call GET '/me/target' $admin).Status -eq 403) 'A8 gọi API của ứng viên → 403'
}
if ($Phase -ne 'Extended') {
    Check ((Call GET "/internal/users/$([guid]::NewGuid())" '' $null @{ 'X-Internal-Key' = 'dev-internal-key' }).Status -in 401, 403, 404) 'A9 API nội bộ không mở qua gateway'

    Write-Output "== Token xấu (mọi vai trò)"
    $parts = $hr1.Split('.')
    $payload = [Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($parts[1].Replace('-', '+').Replace('_', '/').PadRight([Math]::Ceiling($parts[1].Length / 4) * 4, '=')))
    $forged = $payload -replace '"role":"HR"', '"role":"ADMIN"'
    $forgedPart = [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($forged)).TrimEnd('=').Replace('+', '-').Replace('/', '_')
    Check ((Call GET '/admin/users' "$($parts[0]).$forgedPart.$($parts[2])").Status -eq 401) 'T1 sửa vai trò trong token → 401'
    Check ((Call GET '/companies/me' 'abc.def.ghi').Status -eq 401) 'T2 token sai định dạng → 401'
}

Write-Output ''
Write-Output "Tổng: $($script:passed) đạt, $($script:failed) không đạt"
if ($script:failed -gt 0) { exit 1 }
