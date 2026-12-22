# NT-08: chạy bộ kiểm thử bảo mật xuyên suốt 7 module bằng một lệnh.
#   .\scripts\nt08\test-security.ps1          # bộ chính và hồi quy (nt08, nt08-bug), phải xanh
#   .\scripts\nt08\test-security.ps1 -Bugs    # chỉ test tái hiện lỗi đã biết (tag nt08-bug)
# Cần JDK 21, Maven 3.9+ và Docker (recruitment-service chạy PostgreSQL bằng Testcontainers).
param([switch]$Bugs)
$ErrorActionPreference = 'Stop'

$root = Resolve-Path (Join-Path $PSScriptRoot '..\..')
$modules = 'api-gateway,libs/common-core,services/identity-service,services/profile-service,services/company-service,' +
    'services/recruitment-service,services/assessment-service,services/learning-service,services/ai-service'
$arguments = @('-pl', $modules, '-am', '--fail-at-end', 'package', '-Dsurefire.failIfNoSpecifiedTests=false')
if ($Bugs) {
    $arguments += @('-Dgroups=nt08-bug', '-DexcludedGroups=none')
} else {
    $arguments += '-Dgroups=nt08,nt08-bug'
}

Push-Location (Join-Path $root 'server')
try {
    & mvn @arguments
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
} finally {
    Pop-Location
}
Write-Output ''
Write-Output 'Báo cáo chi tiết: server/<module>/target/surefire-reports/*Nt08*.txt'
