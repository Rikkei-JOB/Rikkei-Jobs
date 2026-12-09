param(
    [string]$ApiUrl = 'http://localhost:8080/api/v1',
    [string]$MockUrl = 'http://localhost:9000',
    [string]$ServiceKey = 'dev-key',
    [string]$DatabaseContainer = 'rikkei-postgres',
    [string]$Database = 'rikkei_jobs',
    [string]$DatabaseUser = 'postgres'
)
$ErrorActionPreference = 'Stop'
Get-Content -Raw -LiteralPath (Join-Path $PSScriptRoot 'seed.sql') |
    docker exec -i $DatabaseContainer psql -v ON_ERROR_STOP=1 -U $DatabaseUser -d $Database
if ($LASTEXITCODE -ne 0) { throw 'TT-02 database seed failed' }
$ticket = Invoke-RestMethod -Method Post -Uri "$MockUrl/lms/sso/tickets" -Headers @{'X-Service-Key'=$ServiceKey} -ContentType 'application/json' -Body '{"lmsUserId":"lms-st-001"}'
$auth = Invoke-RestMethod -Method Post -Uri "$ApiUrl/auth/sso" -ContentType 'application/json' -Body (@{ticket=$ticket.ticket}|ConvertTo-Json)
$headers = @{Authorization="Bearer $($auth.accessToken)"}
foreach ($entry in @(
    @{job='82000000-0000-0000-0000-000000000001'; app='83000000-0000-0000-0000-000000000001'; lms='lms-sv-001'; batch='IOC-JB-2026-09'},
    @{job='82000000-0000-0000-0000-000000000002'; app='83000000-0000-0000-0000-000000000003'; lms='lms-sv-003'; batch='IOC-JB-2026-12'}
)) {
    # Reconcile even existing placements after a mock restart; never recreate DB placements.
    $member = Invoke-WebRequest -Method Post -Uri "$MockUrl/pm/batches/$($entry.batch)/members" -Headers @{'X-Service-Key'=$ServiceKey} -ContentType 'application/json' -Body (@{lmsUserId=$entry.lms}|ConvertTo-Json) -SkipHttpErrorCheck
    if ($member.StatusCode -ne 201 -and -not ($member.StatusCode -eq 409 -and ($member.Content|ConvertFrom-Json).code -eq 'ALREADY_MEMBER')) {
        throw "Could not reconcile demo PM membership: $($entry.lms)"
    }
    $rows = Invoke-RestMethod -Uri "$ApiUrl/staff/internship-demands/$($entry.job)/candidates?size=100" -Headers $headers
    $candidate = $rows.items | Where-Object applicationId -EQ $entry.app
    if ($candidate) {
        Invoke-RestMethod -Method Post -Uri "$ApiUrl/staff/internship-placements" -Headers $headers -ContentType 'application/json' -Body (@{jobId=$entry.job;userId=$candidate.userId;batchId=$entry.batch}|ConvertTo-Json) | Select-Object id,status,batchId
    }
}
Write-Output 'TT-02 demo seed ready. candidate2 remains HIRED and waiting; candidate3 has an OFFER for company A and a placement for B.'
