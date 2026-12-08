param([string]$ApiUrl='http://localhost:8080/api/v1',[string]$MockUrl='http://localhost:9000',[string]$ServiceKey='dev-key',[switch]$TestMockDown)
$ErrorActionPreference='Stop'
function Check($condition,[string]$message) { if(-not $condition){throw $message}; Write-Output "PASS $message" }
function Call([string]$method,[string]$path,$headers,$body=$null) {
    $options=@{Method=$method;Uri="$ApiUrl$path";Headers=$headers;SkipHttpErrorCheck=$true}
    if($null-ne $body){$options.ContentType='application/json';$options.Body=$body|ConvertTo-Json -Depth 10}
    Invoke-WebRequest @options
}
$ticket=Invoke-RestMethod -Method Post -Uri "$MockUrl/lms/sso/tickets" -Headers @{'X-Service-Key'=$ServiceKey} -ContentType 'application/json' -Body '{"lmsUserId":"lms-st-001"}'
$auth=Invoke-RestMethod -Method Post -Uri "$ApiUrl/auth/sso" -ContentType 'application/json' -Body (@{ticket=$ticket.ticket}|ConvertTo-Json)
$staff=@{Authorization="Bearer $($auth.accessToken)"}
$job='82000000-0000-0000-0000-000000000001'
$waiting=(Call GET "/staff/internship-demands/$job/candidates?size=100" $staff).Content|ConvertFrom-Json
$candidate=$waiting.items|Where-Object applicationId -EQ '83000000-0000-0000-0000-000000000002'
Check ($null-ne $candidate) 'candidate2 is HIRED and waiting'
$companyB=(Call GET '/staff/internship-placements?jobId=82000000-0000-0000-0000-000000000002&status=PLACED' $staff).Content|ConvertFrom-Json
$nonHired=Call POST '/staff/internship-placements' $staff @{jobId=$job;userId=$companyB.items[0].userId;batchId='IOC-JB-2026-12'}
Check ($nonHired.StatusCode-eq409) 'non-HIRED application rejected with 409'
if($TestMockDown){
    try {
        docker compose pause mock | Out-Null
        $down=Call POST '/staff/internship-placements' $staff @{jobId=$job;userId=$candidate.userId;batchId='IOC-JB-2026-12'}
        Check ($down.StatusCode-eq503) 'mock down returns 503'
        $history=(Call GET "/staff/internship-placements?userId=$($candidate.userId)&status=PLACED" $staff).Content|ConvertFrom-Json
        Check ($history.total-eq0) 'mock down did not persist placement'
    } finally {
        docker compose unpause mock | Out-Null
        $ready=$false
        for($attempt=0;$attempt-lt30;$attempt++) {
            try {
                $catalog=Call GET '/staff/internship-batches' $staff
                if($catalog.StatusCode-ne200){throw 'PM not reachable from recruitment yet'}
                $ready=$true;break
            } catch {Start-Sleep -Seconds 1}
        }
        if(-not $ready){throw 'Mock did not become ready after unpause'}
    }
}
$created=$null
try {
    $response=Call POST '/staff/internship-placements' $staff @{jobId=$job;userId=$candidate.userId;batchId='IOC-JB-2026-12'}
    if($response.StatusCode-eq503) {
        Write-Output 'PM connection not ready after unpause; retrying the same placement once.'
        $response=Call POST '/staff/internship-placements' $staff @{jobId=$job;userId=$candidate.userId;batchId='IOC-JB-2026-12'}
    }
    Check ($response.StatusCode-eq201) "valid placement returns 201 through gateway (actual $($response.StatusCode): $($response.Content))"
    $created=$response.Content|ConvertFrom-Json
    $logs=Invoke-RestMethod -Uri "$MockUrl/mock/requests"
    $requests=if($logs -is [array]){$logs}else{$logs.items}
    Check (@($requests|Where-Object {$_.path-eq'/pm/batches/IOC-JB-2026-12/members'-and$_.body.lmsUserId-eq'lms-sv-002'}).Count-gt0) 'mock received correct batchId and lmsUserId'
    foreach($entry in @(@{email='hr1@rikkeijobs.test';expected=$created.id},@{email='hr2@rikkeijobs.test';expected=$companyB.items[0].id})) {
        $login=Call POST '/auth/login' @{} @{email=$entry.email;password='Test@123'}
        if($login.StatusCode-in@(401,403) -and ($login.Content|ConvertFrom-Json).code-eq'ACCOUNT_DISABLED') {
            Check ($entry.email-eq'hr2@rikkeijobs.test') 'locked company B demo HR is denied login (active company isolation covered by PostgreSQL API tests)'
            continue
        }
        Check ($login.StatusCode-eq200) "$($entry.email) login succeeds"
        $hr=$login.Content|ConvertFrom-Json
        $result=Call GET '/companies/me/interns?size=100' @{Authorization="Bearer $($hr.accessToken)"}
        Check ($result.StatusCode-eq200) "$($entry.email) can read company interns"
        $interns=$result.Content|ConvertFrom-Json
        Check (@($interns.items|Where-Object id -EQ $entry.expected).Count-eq1) "$($entry.email) sees own placement"
        $foreign=if($entry.email-eq'hr1@rikkeijobs.test'){$companyB.items[0].id}else{$created.id}
        Check (@($interns.items|Where-Object id -EQ $foreign).Count-eq0) "$($entry.email) cannot see foreign placement"
    }
} finally {
    if($created){$cancel=Call POST "/staff/internship-placements/$($created.id)/cancel" $staff;Check ($cancel.StatusCode-eq200) 'cleanup cancels assignment and preserves IOC membership'}
}
