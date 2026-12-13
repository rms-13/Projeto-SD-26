$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$manifest = Join-Path $root 'runtime\processes.json'
$items = New-Object 'System.Collections.Generic.List[object]'
function Add-ManifestItem($value, $list) {
    if ($null -eq $value) { return }
    if ($value -is [System.Array]) {
        foreach ($child in $value) { Add-ManifestItem $child $list }
        return
    }
    $list.Add($value)
}

if (Test-Path -LiteralPath $manifest) {
    # The starter writes one JSON object per line. Also accept the JSON array used
    # by earlier releases, including Windows PowerShell 5.1 array wrapping.
    $raw = Get-Content -Raw -LiteralPath $manifest
    if ($raw.TrimStart().StartsWith('[')) {
        $decoded = ConvertFrom-Json -InputObject $raw
        Add-ManifestItem $decoded $items
    } else {
        foreach ($line in ($raw -split "`r?`n")) {
            if (-not [string]::IsNullOrWhiteSpace($line)) {
                $decoded = ConvertFrom-Json -InputObject $line
                Add-ManifestItem $decoded $items
            }
        }
    }
} else {
    Write-Host 'Manifesto não encontrado; vou procurar processos Googol associados a esta pasta.'
}

$stoppedIds = New-Object 'System.Collections.Generic.HashSet[int]'
foreach ($item in $items.ToArray()) {
    try {
        $id = [int]($item.id)
        $expectedStart = [long]($item.startTicks)
        $process = Get-Process -Id $id -ErrorAction SilentlyContinue
        $startDifference = if ($process) { [Math]::Abs([double]$process.StartTime.ToUniversalTime().Ticks - [double]$expectedStart) } else { [double]::MaxValue }
        if ($process -and $startDifference -le [TimeSpan]::TicksPerSecond) {
            Stop-Process -Id $process.Id
            try { Wait-Process -Id $process.Id -Timeout 5 -ErrorAction SilentlyContinue } catch { }
            Write-Host "Parado: $($item.name) (PID $id)"
            [void]$stoppedIds.Add($id)
        }
    } catch {
        Write-Warning "Não foi possível parar o processo registado '$($item.name)': $($_.Exception.Message)"
    }
}

# Recover processes left by earlier runs whose manifest was overwritten or lost.
# The exact JAR path and Googol role must both match before a process is stopped.
$jarArgument = '"' + [System.IO.Path]::GetFullPath((Join-Path $root 'target\googol-0.0.1-SNAPSHOT.jar')) + '"'
$orphaned = Get-CimInstance -ClassName Win32_Process -Filter "Name='java.exe'" -ErrorAction SilentlyContinue |
    Where-Object { $_.CommandLine -and $_.CommandLine.IndexOf($jarArgument,[StringComparison]::OrdinalIgnoreCase) -ge 0 -and $_.CommandLine -match '--googol\.role=(barrel|gateway|downloader)(\s|$)' }
foreach ($candidate in $orphaned) {
    $id = [int]$candidate.ProcessId
    if ($stoppedIds.Contains($id)) { continue }
    try {
        Stop-Process -Id $id
        try { Wait-Process -Id $id -Timeout 5 -ErrorAction SilentlyContinue } catch { }
        Write-Host "Parado processo Googol sem manifesto (PID $id)"
        [void]$stoppedIds.Add($id)
    } catch { Write-Warning "Não foi possível parar o processo Googol PID ${id}: $($_.Exception.Message)" }
}
if (Test-Path -LiteralPath $manifest) { Remove-Item -LiteralPath $manifest -Force }
Write-Host "Processos Googol terminados: $($stoppedIds.Count)"
