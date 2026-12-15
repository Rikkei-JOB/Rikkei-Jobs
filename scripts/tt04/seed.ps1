param(
    [string] $FixturePath = (Join-Path ([System.IO.Path]::GetTempPath()) "tt04-mock-data.json"),
    [string] $DatabaseContainer,
    [string] $DatabaseUser = "postgres",
    [string] $Database = "rikkei_jobs"
)
$ErrorActionPreference = "Stop"
$repo = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$FixturePath = [System.IO.Path]::GetFullPath($FixturePath)
$source = Join-Path $repo "mock/data.json"
if ($FixturePath -eq $source) { throw "Chọn đường dẫn khác để giữ nguyên fixture dùng chung." }

$fixture = Get-Content -LiteralPath $source -Raw | ConvertFrom-Json -AsHashtable
$internships = $fixture.internships["lms-sv-001"]
$secondBatch = "IOC-JB-2026-12"
if (-not ($internships | Where-Object batchId -EQ $secondBatch)) {
    $fixture.internships["lms-sv-001"] = @($internships) + @(@{
        batchId = $secondBatch
        batchName = "IOC Java Backend 12/2026"
        groupName = "Nhóm TT-04"
        topicCode = "JAVA_BACKEND"
        topicName = "Theo dõi đánh giá thực tập"
        mentorEmail = "mentor1@rikkeijobs.test"
        startDate = "2026-12-01"
        endDate = "2026-12-14"
        finalScore = $null
        tasks = @()
    })
}
[IO.Directory]::CreateDirectory((Split-Path -Parent $FixturePath)) | Out-Null
[IO.File]::WriteAllText($FixturePath, ($fixture | ConvertTo-Json -Depth 50), [Text.UTF8Encoding]::new($false))
Write-Output "MOCK_DATA_FILE=$FixturePath"

if ($DatabaseContainer) {
    @"
INSERT INTO assessment.internship_batch_links (evaluation_batch_id, pm_batch_id, template_id)
VALUES
  ('85000000-0000-0000-0000-000000000001', 'IOC-JB-2026-09', 'a1000000-0000-0000-0000-000000000001'),
  ('85000000-0000-0000-0000-000000000002', 'IOC-JB-2026-12', 'a1000000-0000-0000-0000-000000000001')
ON CONFLICT (pm_batch_id) DO UPDATE
SET template_id = COALESCE(internship_batch_links.template_id, EXCLUDED.template_id);
"@ | docker exec -i $DatabaseContainer psql -v ON_ERROR_STOP=1 -U $DatabaseUser -d $Database
    if ($LASTEXITCODE -ne 0) { throw "Không tạo được ánh xạ đợt TT-04." }
}
