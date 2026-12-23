param([string] $Api = 'http://localhost:8080/api/v1')

$ErrorActionPreference = 'Stop'
function Post($Path, $Body) {
    Invoke-RestMethod "$Api/$Path" -Method Post -ContentType 'application/json' -Body ($Body | ConvertTo-Json -Compress)
}
function Assert-Equal($Actual, $Expected, [string] $Label) {
    if ($Actual -ne $Expected) { throw "$Label expected [$Expected], got [$Actual]" }
}
function Report($Auth, $Query) {
    Invoke-RestMethod "$Api/reports/recruitment?$Query" -Headers @{ Authorization = "Bearer $($Auth.accessToken)" }
}
function Read-XmlEntry($Zip, $Name) {
    $reader = [IO.StreamReader]::new($Zip.GetEntry($Name).Open())
    try { [xml] $reader.ReadToEnd() } finally { $reader.Dispose() }
}

$hr = Post 'auth/login' @{ email = 'hr1@rikkeijobs.test'; password = 'Test@123' }
$ticket = Post 'auth/dev/sso-ticket' @{ lmsUserId = 'lms-st-001' }
$staff = Post 'auth/sso' @{ ticket = $ticket.ticket }
$companyB = '00000000-0000-0000-0000-0000000000b2'
$jobA = '05000000-0000-0000-0000-000000000001'
$jobB = '05000000-0000-0000-0000-000000000002'
$period = 'from=2026-12-04&to=2026-12-06'
$hrQuery = "$period&companyId=$companyB&jobId=$jobA&courseName=unknown"
$report = Report $hr $hrQuery
Assert-Equal ((Report $hr "$period&jobId=$jobA&companyId=invalid").totals.views) 10 'HR ignores malformed company filter'
$tooLong = Invoke-WebRequest "$Api/reports/recruitment?from=2000-01-01&to=2026-12-06" -Headers @{ Authorization = "Bearer $($staff.accessToken)" } -SkipHttpErrorCheck
Assert-Equal $tooLong.StatusCode 400 'Excessive period'

foreach ($metric in @{ views = 10; applications = 5; interviews = 3; offers = 1; hires = 0 }.GetEnumerator()) {
    Assert-Equal $report.totals.($metric.Key) $metric.Value $metric.Key
}
Assert-Equal ($report.conversions.rate -join ',') '50,60,33.33,0' 'Rates'
Assert-Equal ((Report $hr "$period&jobId=$jobB").byJob.Count) 0 'HR cannot see JD B'

$cohort = Report $staff "from=2026-12-14&to=2026-12-15&companyId=$companyB&jobId=$jobB"
Assert-Equal $cohort.totals.interviews 5 'Interviews in range'
Assert-Equal $cohort.conversions[1].rate 50 'Conversion for applications in range'
Assert-Equal $cohort.byDay[1].counts.interviews 1 'Last local day'
Assert-Equal ((Report $staff "from=2026-12-14&to=2026-12-15&jobId=$jobA").totals.offers) 0 'Repeated offer excluded'
$course = Report $staff "$period&jobId=$jobA&courseName=%20ut-05%20java%20"
Assert-Equal $course.totals.views 3 'Anonymous views excluded by course'
Assert-Equal $course.totals.applications 3 'Application course filter'
$empty = Report $hr 'from=2026-01-01&to=2026-01-02'
Assert-Equal $empty.byDay.Count 2 'Empty day series'
Assert-Equal (($empty.funnel | ForEach-Object { $_.count }) -join ',') '0,0,0,0,0' 'Empty funnel'
Assert-Equal $empty.conversions[0].rate $null 'Empty denominator'
Assert-Equal (Report $hr '').byDay.Count 30 'Default day series'

$file = Join-Path ([IO.Path]::GetTempPath()) ("ut05-report-" + [guid]::NewGuid() + ".xlsx")
try {
    Invoke-WebRequest "$Api/reports/recruitment/export?$hrQuery" -Headers @{ Authorization = "Bearer $($hr.accessToken)" } -OutFile $file
    $zip = [IO.Compression.ZipFile]::OpenRead($file)
    try {
        $book = Read-XmlEntry $zip 'xl/workbook.xml'
        Assert-Equal ($book.workbook.sheets.sheet.name -join '|') 'Tổng quan|Theo JD|Theo doanh nghiệp' 'Workbook sheets'
        $labels = (Read-XmlEntry $zip 'xl/sharedStrings.xml').sst.si.t
        Assert-Equal ($labels -contains 'Đơn trên 100 lượt xem') $false 'HR workbook excludes view conversion'
        $overview = Read-XmlEntry $zip 'xl/worksheets/sheet1.xml'
        $jobs = Read-XmlEntry $zip 'xl/worksheets/sheet2.xml'
        $companies = Read-XmlEntry $zip 'xl/worksheets/sheet3.xml'
        Assert-Equal ([int] ($overview.worksheet.sheetData.row.c | Where-Object r -eq 'B7').v) $report.totals.views 'Workbook overview views'
        Assert-Equal ([decimal] ($overview.worksheet.sheetData.row.c | Where-Object r -eq 'D14').v) $report.conversions[2].rate 'Workbook conversion'
        Assert-Equal ([int] ($jobs.worksheet.sheetData.row.c | Where-Object r -eq 'C2').v) $report.byJob[0].counts.views 'Workbook JD views'
        Assert-Equal $jobs.worksheet.sheetData.row.Count 2 'Workbook one JD'
        Assert-Equal ([int] ($companies.worksheet.sheetData.row.c | Where-Object r -eq 'B2').v) $report.byCompany[0].counts.views 'Workbook company views'
        Assert-Equal $companies.worksheet.sheetData.row.Count 2 'Workbook one company'
    } finally { $zip.Dispose() }

    Invoke-WebRequest "$Api/reports/recruitment/export?$period&jobId=$jobA" -Headers @{ Authorization = "Bearer $($staff.accessToken)" } -OutFile $file
    $zip = [IO.Compression.ZipFile]::OpenRead($file)
    try {
        $labels = (Read-XmlEntry $zip 'xl/sharedStrings.xml').sst.si.t
        Assert-Equal ($labels -contains 'Đơn trên 100 lượt xem') $true 'Staff workbook includes view conversion'
    } finally { $zip.Dispose() }

    Invoke-WebRequest "$Api/reports/recruitment/export?$period&jobId=$jobB" -Headers @{ Authorization = "Bearer $($hr.accessToken)" } -OutFile $file
    $zip = [IO.Compression.ZipFile]::OpenRead($file)
    try {
        $jobs = Read-XmlEntry $zip 'xl/worksheets/sheet2.xml'
        Assert-Equal @($jobs.worksheet.sheetData.row).Count 1 'Workbook HR excludes JD B'
    } finally { $zip.Dispose() }
} finally {
    if (Test-Path -LiteralPath $file) { Remove-Item -LiteralPath $file }
}
'UT-05 verified: seeded counts, HR scoping, cohort, course, empty range, and workbook.'
