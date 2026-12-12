param(
 [string]$ApiUrl='http://localhost:8080/api/v1', [string]$MockUrl='http://localhost:9000',
 [string]$ServiceKey='dev-key', [string]$DatabaseContainer='rikkei-postgres',
 [string]$Database='rikkei_jobs',[string]$DatabaseUser='postgres',[switch]$PrepareMockOnly
)
$ErrorActionPreference='Stop'
$repo=Split-Path (Split-Path $PSScriptRoot -Parent) -Parent
$runtime=Join-Path $repo '.runtime/tt03'
New-Item -ItemType Directory -Path $runtime -Force | Out-Null
$fixture=Get-Content -Raw (Join-Path $repo 'mock/data.json') | ConvertFrom-Json -AsHashtable
$overlay=Get-Content -Raw (Join-Path $PSScriptRoot 'fixtures.json') | ConvertFrom-Json -AsHashtable
foreach($lms in $overlay.internships.Keys){$fixture.internships[$lms]=$overlay.internships[$lms]}
$fixturePath=Join-Path $runtime 'mock-data.json'
$fixture | ConvertTo-Json -Depth 30 | Set-Content -LiteralPath $fixturePath -Encoding utf8
if($PrepareMockOnly){Write-Output $fixturePath;return}
Invoke-RestMethod -Method Post -Uri "$MockUrl/mock/reload" | Out-Null
$pending=Invoke-RestMethod -Uri "$MockUrl/pm/students/lms-sv-003/internships" -Headers @{'X-Service-Key'=$ServiceKey}
if(-not ($pending | Where-Object batchId -EQ 'IOC-JB-2026-12')){throw "Start mock with MOCK_DATA_FILE=$fixturePath before seeding TT-03"}
& (Join-Path $repo 'scripts/tt02/seed.ps1') -ApiUrl $ApiUrl -MockUrl $MockUrl -ServiceKey $ServiceKey -DatabaseContainer $DatabaseContainer -Database $Database -DatabaseUser $DatabaseUser
Get-Content -Raw (Join-Path $PSScriptRoot 'seed.sql') | docker exec -i $DatabaseContainer psql -v ON_ERROR_STOP=1 -U $DatabaseUser -d $Database
if($LASTEXITCODE-ne0){throw 'TT-03 mapping seed failed'}
function Sso([string]$lms){
 $ticket=Invoke-RestMethod -Method Post -Uri "$MockUrl/lms/sso/tickets" -Headers @{'X-Service-Key'=$ServiceKey} -ContentType 'application/json' -Body (@{lmsUserId=$lms}|ConvertTo-Json)
 Invoke-RestMethod -Method Post -Uri "$ApiUrl/auth/sso" -ContentType 'application/json' -Body (@{ticket=$ticket.ticket}|ConvertTo-Json)
}
function Call([string]$method,[string]$path,$auth,$body=$null){
 $options=@{TimeoutSec=20;Method=$method;Uri="$ApiUrl$path";Headers=@{Authorization="Bearer $($auth.accessToken)"}}
 if($null-ne$body){$options.ContentType='application/json';$options.Body=$body|ConvertTo-Json -Depth 20}
 try {$result=Invoke-RestMethod @options; return $result} catch {throw "$method $path failed: $($_.Exception.Message)"}
}
$staff=Sso 'lms-st-001';$mentor=Sso 'lms-mt-001';$c1=Sso 'lms-sv-001';$c3=Sso 'lms-sv-003'
foreach($candidate in @($c1,$c3)){
 $profile=Call GET '/profiles/me' $candidate
 $sync=Call POST "/staff/sync/$($profile.userId)" $staff
 if($sync.status-ne'SUCCESS'){throw "Sync failed: $($sync.error)"}
}
$profile=Call GET '/profiles/me' $c1
if($profile.visibility-in@('PRIVATE','REJECTED')){Call POST '/profiles/me/publish' $c1 @{consent=$true}|Out-Null;$profile=Call GET '/profiles/me' $c1}
if($profile.visibility-eq'PENDING'){Call POST "/staff/profiles/$($profile.userId)/approve" $staff|Out-Null}
$cv=Call GET '/profile/cvs' $c1 | Where-Object name -EQ 'TT-03 — Hồ sơ thực tập IOC' | Select-Object -First 1
if(-not$cv){$cv=Call POST '/profile/cvs' $c1 @{name='TT-03 — Hồ sơ thực tập IOC'}}
# Resume an existing demo draft after interruption; never duplicate submitted evidence.
$evaluationId=("SELECT id FROM assessment.evaluations WHERE user_id='$($profile.userId)' AND batch_id='85000000-0000-0000-0000-000000000001' AND overall_comment='TT-03: Hoàn thành tốt đề tài và phối hợp nhóm.' ORDER BY created_at LIMIT 1;" | docker exec -i $DatabaseContainer psql -tA -U $DatabaseUser -d $Database | Out-String).Trim()
if(-not$evaluationId){
 $templates=Call GET '/evaluation-templates?context=INTERNSHIP' $mentor
 $template=$templates | Where-Object id -EQ 'a1000000-0000-0000-0000-000000000001'
 if(-not$template){throw 'DG-01 demo template is missing'}
 $scores=@($template.criteria | ForEach-Object {@{criterionId=$_.id;score=85;comment='Đạt yêu cầu thực tập'}})
 $evaluation=Call POST '/evaluations' $mentor @{templateId='a1000000-0000-0000-0000-000000000001';userId=$profile.userId;context='INTERNSHIP';batchId='85000000-0000-0000-0000-000000000001';overallComment='TT-03: Hoàn thành tốt đề tài và phối hợp nhóm.';scores=$scores}
 $evaluationId=$evaluation.id
}
$evaluation=Call GET "/evaluations/$evaluationId" $mentor
if($evaluation.status-eq'DRAFT'){Call POST "/evaluations/$evaluationId/submit" $mentor|Out-Null}
$state=@{candidate1=@{token=$c1.accessToken;user=$c1.user};candidate3=@{token=$c3.accessToken;user=$c3.user};publicUrl=$cv.publicUrl;userId=$profile.userId;evaluationId=$evaluationId}
$state | ConvertTo-Json -Depth 15 | Set-Content (Join-Path $runtime 'sessions.json') -Encoding utf8
Write-Output "TT-03 ready: candidate1 3 tasks / mean 8.50 / final 8.5; candidate3 3 accepted / mean 3.50 / final null. Public: $($cv.publicUrl)"

