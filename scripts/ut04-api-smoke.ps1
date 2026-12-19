param(
    [string]$BaseUrl = 'http://localhost:1880/api/v1',
    [string]$JobId = '00000000-0000-0000-0003-000000000003',
    [string]$HrEmail = 'hr1@rikkeijobs.test',
    [string]$HrPassword = 'Test@123',
    [switch]$ExerciseWorkflow
)
$ErrorActionPreference = 'Stop'
$BaseUrl = $BaseUrl.TrimEnd('/')
$checks = 0
function Check([bool]$condition, [string]$label) {
    if (-not $condition) { throw "FAIL: $label" }
    $script:checks++
    Write-Output "PASS: $label"
}
function Api([string]$method, [string]$path, [string]$token = '', $body = $null) {
    $parameters = @{ Method=$method; Uri="$BaseUrl$path"; ContentType='application/json' }
    if ($token) { $parameters.Headers = @{ Authorization="Bearer $token" } }
    if ($null -ne $body) { $parameters.Body = ConvertTo-Json -Depth 10 -InputObject $body }
    Invoke-RestMethod @parameters
}
function Sso([string]$lmsId) {
    $ticket = Api POST '/auth/dev/sso-ticket' '' @{ lmsUserId=$lmsId }
    Api POST '/auth/sso' '' @{ ticket=$ticket.ticket }
}
function ExpectStatus([int]$expected, [scriptblock]$request, [string]$label) {
    $actual = 200
    try { $null = & $request } catch {
        if (-not $_.Exception.Response) { throw }
        $actual = [int]$_.Exception.Response.StatusCode
    }
    Check ($actual -eq $expected) "$label (HTTP $actual)"
}

$hr = Api POST '/auth/login' '' @{ email=$HrEmail; password=$HrPassword }
$staff = Sso 'lms-st-001'
$candidate = Sso 'lms-sv-001'
$boardPath = "/jobs/$JobId/board"
$board = Api GET $boardPath $hr.accessToken
Check (-not $board.readOnly) 'Owner HR can edit the board'
Check (($board.columns.status -join ',') -eq 'SUBMITTED,SCREENING,INTERVIEW,OFFER,HIRED,REJECTED') 'Six ordered columns, including empty columns'
Check (@($board.columns.items | Where-Object { $_ }).Count -le 180) 'Initial payload limited to 30 cards per column'
Check (@($board.columns | Where-Object { $_.status -eq 'WITHDRAWN' }).Count -eq 0) 'Withdrawn excluded from the six columns'
$readonly = Api GET $boardPath $staff.accessToken
Check ([bool]$readonly.readOnly) 'STAFF board is read-only'
ExpectStatus 403 { Api GET $boardPath $candidate.accessToken } 'Candidate cannot read HR board'
$withdrawn = Api GET "${boardPath}?status=WITHDRAWN" $hr.accessToken
Check (@($withdrawn.columns | Where-Object status -eq 'WITHDRAWN').Count -eq 1) 'Withdrawn available separately'
$refresh = Api POST "$boardPath/matches/refresh?limit=100" $hr.accessToken
Check ($refresh.processed -ge 0 -and $refresh.total -ge $refresh.processed) 'Refresh reports processed and total'
$reloaded = Api GET $boardPath $hr.accessToken
Check ([bool]$reloaded.matchDataAvailable) 'Real company bulk cache endpoint is available'

if ($ExerciseWorkflow) {
    # Run this option against a disposable verification database: it advances a real application.
    $rows = @($reloaded.columns | Where-Object status -eq 'SUBMITTED').items
    $application = $null
    foreach ($row in $rows) {
        $detail = Api GET "/recruitment/applications/$($row.applicationId)" $hr.accessToken
        if ($detail.candidate.userId -eq $candidate.user.id) { $application = $detail; break }
    }
    if (-not $application) { throw 'Need a SUBMITTED application belonging to demo candidate lms-sv-001.' }
    $applicationPath = "/recruitment/applications/$($application.id)"
    ExpectStatus 409 { Api POST "$applicationPath/transition" $hr.accessToken @{ toStatus='OFFER' } } 'SUBMITTED cannot skip to OFFER'
    ExpectStatus 403 { Api POST "$applicationPath/transition" $staff.accessToken @{ toStatus='SCREENING' } } 'STAFF cannot transition'
    $null = Api POST "$applicationPath/transition" $hr.accessToken @{ toStatus='SCREENING' }
    Check ((Api GET $applicationPath $hr.accessToken).status -eq 'SCREENING') 'Valid transition persists after reload'
    $null = Api POST "$applicationPath/transition" $hr.accessToken @{ toStatus='INTERVIEW' }
    $interviewers = @(Api GET '/companies/me/interviewers' $hr.accessToken)
    $interviewer = $interviewers | Where-Object id -eq $hr.user.id | Select-Object -First 1
    Check ([bool]$interviewer.id) 'Current HR is an eligible interviewer'
    $round = Api POST "$applicationPath/rounds" $hr.accessToken @{ name='UT-04 verification'; interviewerId=$interviewer.id }
    $start = [DateTimeOffset]::UtcNow.AddDays(2)
    $proposal = Api POST "/recruitment/rounds/$($round.id)/slots" $hr.accessToken @(@{ startAt=$start.ToString('o'); endAt=$start.AddHours(1).ToString('o') })
    Check (@($proposal.slots).Count -eq 1) 'UT-06 schedule proposal succeeds'
    $null = Api POST "/recruitment/me/interviews/$($round.id)/pick" $candidate.accessToken @{ slotId=$proposal.slots[0].id }
    $scheduled = Api GET $boardPath $hr.accessToken
    $scheduledCard = @($scheduled.columns | Where-Object status -eq 'INTERVIEW').items | Where-Object applicationId -eq $application.id
    Check ([bool]$scheduledCard.nextInterviewAt) 'Next confirmed interview appears on board'
    $null = Api PUT "$applicationPath/rounds/$($round.id)" $hr.accessToken @{ result='PASS'; score=85; note='UT-04 disposable database verification' }
    Check ((Api GET $applicationPath $hr.accessToken).rounds[0].result -eq 'PASS') 'UT-02 interview result persists'
    $location = Api GET "$applicationPath/offer-location" $hr.accessToken
    $selectedBranch = $location.defaultBranchId
    if (-not $selectedBranch) { $selectedBranch = ($location.branches | Select-Object -First 1).id }
    Check ([bool]$selectedBranch) 'JD has an eligible offer branch'
    $offer = Api POST "$applicationPath/offer" $hr.accessToken @{ position='Java Developer'; salary=20000000; startDate=$start.AddDays(14).ToString('yyyy-MM-dd'); branchId=$selectedBranch; responseDeadline=$start.AddDays(1).ToString('o'); note='UT-04 verification' }
    Check ((Api GET $applicationPath $hr.accessToken).status -eq 'OFFER') 'UT-07 sends offer and moves application'
    ExpectStatus 409 { Api POST "$applicationPath/transition" $hr.accessToken @{ toStatus='HIRED' } } 'HR cannot bypass candidate offer response'
    $null = Api POST "/recruitment/me/offers/$($offer.id)/accept" $candidate.accessToken
    Check ((Api GET $applicationPath $hr.accessToken).status -eq 'HIRED') 'Candidate acceptance owns HIRED transition'
    $employment = Api POST "$applicationPath/offer/confirm-onboard" $hr.accessToken
    Check ([bool]$employment.confirmedAt) 'HR confirms onboarding after acceptance'
}
Write-Output "$checks assertions passed against $BaseUrl"
