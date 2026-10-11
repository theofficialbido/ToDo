<#
  Extracts the Hands-on Cyber Study Plan PDF (ReportLab generated) into the JSON the app bundles.

  Usage:  powershell -File tools\extract_plan.ps1 -Pdf <plan.pdf> [-Out app\src\main\assets\study_plan.json]

  Prints a validation report (day rows, per-week hour sums, reference codes). Exits 1 if a check fails.
#>
param(
    [Parameter(Mandatory = $true)][string]$Pdf,
    [string]$Out
)
$ErrorActionPreference = 'Stop'
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
if (-not $Out) { $Out = Join-Path $here '..\app\src\main\assets\study_plan.json' }
$inv = [Globalization.CultureInfo]::InvariantCulture

Add-Type -TypeDefinition (Get-Content (Join-Path $here 'PdfText.cs') -Raw)
$latin1 = [Text.Encoding]::GetEncoding(28591)
$win1252 = [Text.Encoding]::GetEncoding(1252)
function Fix([string]$s) { $win1252.GetString($latin1.GetBytes($s)) }

# ---- pages -> lines; blocks keep their "§ x y" marker lines --------------------------------------
$rawPages = [PdfText]::Pages((Resolve-Path $Pdf).Path)
$pages = @($rawPages | ForEach-Object { , @(($_ -split "`n") | ForEach-Object { (Fix $_).Trim() } | Where-Object { $_ -ne '' }) })
$problems = New-Object System.Collections.Generic.List[string]
function Problem([string]$m) { $script:problems.Add($m); Write-Warning $m }

function ParseDate([string]$d, [string]$m, [int]$y) {
    [datetime]::ParseExact("$d $m $y", 'd MMM yyyy', $inv)
}
function IsoDate([datetime]$d) { $d.ToString('yyyy-MM-dd', $inv) }
$dayNames = 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'
$dowIndex = @{ Mon = 1; Tue = 2; Wed = 3; Thu = 4; Fri = 5; Sat = 6; Sun = 0 }

function Page-Lines($p) { $p | Where-Object { $_ -notmatch '^§' -and $_ -notmatch '^Hands-on Cyber Study Plan v2 \|' -and $_ -notmatch '^Page \d+$' } }

# ---- phases (pages 4-5) ----------------------------------------------------------------------------
$phaseLines = @(Page-Lines $pages[3]) + @(Page-Lines $pages[4])
$phases = New-Object System.Collections.ArrayList
$keys = 'Goal', 'Hands-on', 'Study material', 'Split', 'Cost', 'Proof of work', 'Fallback'
$cur = $null; $curKey = $null
for ($i = 0; $i -lt $phaseLines.Count; $i++) {
    $l = $phaseLines[$i]
    if ($l -match '^(P\d) (.+?)(?: \| )?$' -and ($i + 1 -lt $phaseLines.Count)) {
        $rest = $l; $next = $phaseLines[$i + 1]
        $dateLine = $null
        if ($l -match '^(P\d) (.+?) \| (\w{3} \d+ \w{3} \d{4}) - (\w{3} \d+ \w{3} \d{4})$') { $dateLine = $l }
        elseif ($next -match '^\| ?(\w{3} \d+ \w{3} \d{4}) - (\w{3} \d+ \w{3} \d{4})$' -or $next -match '^(\w{3} \d+ \w{3} \d{4}) - (\w{3} \d+ \w{3} \d{4})$') { $dateLine = "$l | $($next.TrimStart('| ').Trim())"; $i++ }
        if ($dateLine -and $dateLine -match '^(P\d) (.+?)\s*\|\s*\w{3} (\d+) (\w{3}) (\d{4}) - \w{3} (\d+) (\w{3}) (\d{4})$') {
            $cur = [ordered]@{
                id = $Matches[1]; name = $Matches[2].Trim()
                start = IsoDate (ParseDate $Matches[3] $Matches[4] ([int]$Matches[5]))
                end = IsoDate (ParseDate $Matches[6] $Matches[7] ([int]$Matches[8]))
                goal = ''; handsOn = ''; materialRefs = ''; plannedHours = 0; practicePercent = 0
                cost = ''; proofOfWork = ''; fallback = ''
            }
            [void]$phases.Add($cur); $curKey = $null
            continue
        }
    }
    if ($null -eq $cur) { continue }
    if ($keys -contains $l) { $curKey = $l; continue }
    if ($null -eq $curKey) { continue }
    switch ($curKey) {
        'Goal' { $cur.goal = ("$($cur.goal) $l").Trim() }
        'Hands-on' { $cur.handsOn = ("$($cur.handsOn) $l").Trim() }
        'Study material' { $cur.materialRefs = ("$($cur.materialRefs) $l" -replace '\(see References and Material\)', '').Trim() }
        'Split' {
            if ($l -match '^(\d+) h: .*\((\d+)% practice\)') { $cur.plannedHours = [int]$Matches[1]; $cur.practicePercent = [int]$Matches[2] }
        }
        'Cost' { $cur.cost = ("$($cur.cost) $l").Trim() }
        'Proof of work' { $cur.proofOfWork = ("$($cur.proofOfWork) $l").Trim() }
        'Fallback' { $cur.fallback = ("$($cur.fallback) $l").Trim() }
    }
}
if ($phases.Count -ne 8) { Problem "expected 8 phases, found $($phases.Count)" }

# ---- milestones (page 3) -----------------------------------------------------------------------------
$ml = @(Page-Lines $pages[2])
$start = [array]::IndexOf($ml, ($ml | Where-Object { $_ -like 'Milestones*' } | Select-Object -First 1))
$milestones = New-Object System.Collections.ArrayList
$m = $null
for ($i = $start + 1; $i -lt $ml.Count; $i++) {
    $l = $ml[$i]
    if ($l -match '^(M\d+|GATE|EXAM)$') {
        $m = [ordered]@{ id = $Matches[1]; due = $null; week = 0; doneWhen = '' }
        [void]$milestones.Add($m); continue
    }
    if ($null -eq $m) { continue }
    if ($null -eq $m.due -and $l -match '^\w{3} (\d+) (\w{3}) (\d{4})$') { $m.due = IsoDate (ParseDate $Matches[1] $Matches[2] ([int]$Matches[3])); continue }
    if ($m.week -eq 0 -and $l -match '^\d+$') { $m.week = [int]$l; continue }
    if ($l -in 'ID', 'Due', 'Week', 'Done when') { continue }
    $m.doneWhen = ("$($m.doneWhen) $l").Trim()
}
if ($milestones.Count -ne 10) { Problem "expected 10 milestone rows (M1-M8, GATE, EXAM), found $($milestones.Count)" }

# ---- weeks (pages 7-17) -----------------------------------------------------------------------------------
$weekLines = New-Object System.Collections.Generic.List[string]
for ($p = 6; $p -le 16; $p++) { foreach ($l in (Page-Lines $pages[$p])) { $weekLines.Add($l) } }

$weeks = New-Object System.Collections.ArrayList
$week = $null; $day = $null; $item = $null
$phaseId = 'P0'; $skip = 0
$kindRx = '^(STUDY|LAB|PROJECT|PRACTICE|REVIEW|LIGHT|EXAM)(?: ([\d.]+) ?h)?$'
$dayRx = '^(Mon|Tue|Wed|Thu|Fri|Sat|Sun) (\d+) (\w{3})$'
$rangeRx = '^\|? ?(Mon|Tue|Wed|Thu|Fri|Sat|Sun) (\d+) (\w{3}) - (Mon|Tue|Wed|Thu|Fri|Sat|Sun) (\d+) (\w{3}) (\d{4})$'
$dayRows = 0

function Close-Item { if ($script:item) { $script:item.text = ($script:item.text -replace '\s+', ' ').Trim(); $script:item = $null } }

foreach ($l in $weekLines) {
    if ($l -match '^Phase (P\d): ') { Close-Item; $phaseId = $Matches[1]; continue }
    if ($l -match '^Week (\d+)$') {
        Close-Item
        $week = [ordered]@{ n = [int]$Matches[1]; start = $null; end = $null; title = $null; hours = 0; phaseId = $phaseId; items = (New-Object System.Collections.ArrayList) }
        [void]$weeks.Add($week); $day = $null; continue
    }
    if ($null -eq $week) { continue }
    if ($null -eq $week.start -and $l -match $rangeRx) {
        $endD = ParseDate $Matches[5] $Matches[6] ([int]$Matches[7])
        $sd = $null
        foreach ($y in ($endD.Year - 1), $endD.Year) {
            $cand = ParseDate $Matches[2] $Matches[3] $y
            if ($cand -le $endD -and ($endD - $cand).Days -le 7) { $sd = $cand }
        }
        if ($null -eq $sd) { Problem "week $($week.n): cannot resolve start date from '$l'"; continue }
        $week.start = IsoDate $sd; $week.end = IsoDate $endD; continue
    }
    if ($null -eq $week.title -and $l -match '^(.*) \| ([\d.]+) h$') {
        $week.title = $Matches[1].Trim(); $week.hours = [double]$Matches[2]; continue
    }
    if ($l -match $dayRx) {
        Close-Item
        $wd = $Matches[1]; $dd = [int]$Matches[2]; $mm = $Matches[3]
        $found = $null
        for ($d = [datetime]$week.start; $d -le [datetime]$week.end; $d = $d.AddDays(1)) {
            if ($d.Day -eq $dd -and $d.ToString('MMM', $inv) -eq $mm -and $d.ToString('ddd', $inv) -eq $wd) { $found = $d }
        }
        if ($null -eq $found) { Problem "week $($week.n): day '$l' not inside $($week.start)..$($week.end)"; $day = $null; continue }
        $day = $found
        if ($wd -ne 'Fri') { $dayRows++ }   # Fridays are always off
        continue
    }
    if ($null -eq $day) { continue }
    if ($l -match '^([\d.]+) h$' -or $l -eq '-' -or $l -eq 'OFF') { continue }
    if ($l -match $kindRx) {
        Close-Item
        $idx = 0; foreach ($prev in $week.items) { if ($prev.date -eq (IsoDate $day)) { $idx++ } }
        $item = [ordered]@{
            id = ('w{0:00}-{1}-{2}' -f $week.n, (IsoDate $day), $idx)
            date = IsoDate $day; kind = $Matches[1]
            minutes = $(if ($Matches[2]) { [int][Math]::Round([double]::Parse($Matches[2], $inv) * 60) } else { 0 })
            text = ''; refs = @()
        }
        [void]$week.items.Add($item); continue
    }
    if ($item) { $item.text = "$($item.text) $l" }
}
Close-Item

# Pull R-codes out of the text; derive title-ready text.
foreach ($w in $weeks) {
    foreach ($it in $w.items) {
        $refs = @([regex]::Matches($it.text, '\bR\d{2}\b') | ForEach-Object { $_.Value } | Select-Object -Unique)
        $it.refs = [string[]]$refs
        $it.text = (($it.text -replace '\bR\d{2}\b[,;]?', '') -replace '\s+', ' ').Trim()
    }
}

# ---- references (pages 19-20), by column x ----------------------------------------------------------------
$references = [ordered]@{}
$refRow = $null
foreach ($p in 18, 19) {
    $blocks = New-Object System.Collections.ArrayList
    $b = $null
    foreach ($l in $pages[$p]) {
        if ($l -match '^§ ([\d.]+) ([\d.]+)$') { $b = @{ x = [double]$Matches[1]; lines = New-Object System.Collections.ArrayList }; [void]$blocks.Add($b) }
        elseif ($b) { [void]$b.lines.Add($l) }
    }
    foreach ($b in $blocks) {
        $text = ($b.lines -join ' ').Trim()
        if ($b.x -lt 20 -and $text -match '^R\d{2}$') {
            $refRow = [ordered]@{ topic = ''; material = ''; link = ''; hours = 0 }
            $references[$text] = $refRow; continue
        }
        if ($null -eq $refRow) { continue }
        if ($b.x -lt 80) { $refRow.topic = $text }
        elseif ($b.x -lt 300) { $refRow.material = $text }
        elseif ($b.x -lt 430) { $refRow.link = $text }
        elseif ($text -match '^([\d.]+) h$') { $refRow.hours = [double]$Matches[1] }
    }
}

# ---- validation ---------------------------------------------------------------------------------------------
$totalItems = 0; $totalMin = 0
foreach ($w in $weeks) {
    $mins = 0; foreach ($it in $w.items) { $mins += $it.minutes }
    $sum = $mins / 60.0
    $totalItems += $w.items.Count; $totalMin += $mins
    if ($null -eq $w.start) { Problem "week $($w.n): no date range" }
    if ([Math]::Abs($sum - $w.hours) -gt 0.01) { Problem ("week {0}: items sum to {1} h but the week says {2} h" -f $w.n, $sum, $w.hours) }
    foreach ($it in $w.items) {
        foreach ($r in $it.refs) { if (-not $references.Contains($r)) { Problem "$($it.id): unknown reference $r" } }
        if ([string]::IsNullOrWhiteSpace($it.text)) { Problem "$($it.id): empty text" }
    }
}
if ($weeks.Count -ne 47) { Problem "expected 47 weeks (0-46), found $($weeks.Count)" }
if ($dayRows -ne 280) { Problem "expected 280 day rows, found $dayRows" }
if ($references.Count -ne 33) { Problem "expected 33 references, found $($references.Count)" }
foreach ($k in $references.Keys) { if (-not $references[$k].topic -or -not $references[$k].material) { Problem "$k has an empty topic/material" } }

$planPhaseHours = 0; foreach ($ph in $phases) { $planPhaseHours += $ph.plannedHours }
Write-Host ("weeks={0} dayRows={1} items={2} hours={3} phases={4} (phase hours {5}) milestones={6} references={7}" -f `
    $weeks.Count, $dayRows, $totalItems, ($totalMin / 60.0), $phases.Count, $planPhaseHours, $milestones.Count, $references.Count)

# ---- write -----------------------------------------------------------------------------------------------------
$plan = [ordered]@{
    title = 'Hands-on Cyber Study Plan v2'
    start = ($weeks[0].start); end = ($weeks[$weeks.Count - 1].end)
    phases = $phases; milestones = $milestones; weeks = $weeks; references = $references
}
$json = $plan | ConvertTo-Json -Depth 8
$dir = Split-Path -Parent ([IO.Path]::GetFullPath($Out))
if (-not (Test-Path $dir)) { New-Item -ItemType Directory -Path $dir | Out-Null }
[IO.File]::WriteAllText([IO.Path]::GetFullPath($Out), $json, (New-Object Text.UTF8Encoding($false)))
Write-Host "wrote $([IO.Path]::GetFullPath($Out))"
if ($problems.Count -gt 0) { Write-Host "$($problems.Count) problem(s)"; exit 1 }
