# NT-08: chạy bộ kiểm thử bảo mật xuyên suốt 7 module bằng một lệnh.
#   .\scripts\nt08\test-security.ps1          # bộ chính (tag nt08), phải xanh
#   .\scripts\nt08\test-security.ps1 -Bugs    # chỉ test tái hiện lỗi đã biết (tag nt08-bug), đỏ cho tới khi sửa
# Cần JDK 21, Maven 3.9+ và Docker (recruitment-service chạy PostgreSQL bằng Testcontainers).
param([switch]$Bugs)
$ErrorActionPreference = 'Stop'

$root = Resolve-Path (Join-Path $PSScriptRoot '..\..')
$modules = 'libs/common-core,services/identity-service,services/profile-service,services/company-service,' +
    'services/recruitment-service,services/assessment-service,services/learning-service,services/ai-service'
$arguments = @('-pl', $modules, 'test', '-Dsurefire.failIfNoSpecifiedTests=false')
if ($Bugs) {
    $arguments += @('-Dgroups=nt08-bug', '-DexcludedGroups=none', '-Dmaven.test.failure.ignore=true')
} else {
    $arguments += '-Dgroups=nt08'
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
