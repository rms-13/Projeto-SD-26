$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Split-Path -Parent $MyInvocation.MyCommand.Path)).Path
$jar = Join-Path $root 'target\googol-0.0.1-SNAPSHOT.jar'
$runtime = Join-Path $root 'runtime'
$logs = Join-Path $runtime 'logs'
$manifest = Join-Path $runtime 'processes.json'
New-Item -ItemType Directory -Force -Path $runtime,$logs | Out-Null
if (-not (Test-Path -LiteralPath $jar)) { throw "JAR não encontrado. Executa primeiro .\mvnw.cmd package" }

if ($env:JAVA_HOME) {
    $java = Join-Path $env:JAVA_HOME 'bin\java.exe'
    if (-not (Test-Path -LiteralPath $java)) { throw "JAVA_HOME não aponta para um JDK válido: $env:JAVA_HOME" }
} else {
    $javaCommand = Get-Command java.exe -ErrorAction SilentlyContinue
    if ($javaCommand) {
        $java = $javaCommand.Source
    } else {
        $adoptiumRoot = Join-Path $env:LOCALAPPDATA 'Programs\Eclipse Adoptium'
        $jdk = Get-ChildItem -LiteralPath $adoptiumRoot -Directory -Filter 'jdk-25*' -ErrorAction SilentlyContinue |
            Sort-Object Name -Descending | Select-Object -First 1
        if (-not $jdk) { throw 'Não encontrei java.exe. Instala o JDK 25 e define JAVA_HOME.' }
        $java = Join-Path $jdk.FullName 'bin\java.exe'
    }
}
$versionProcess = New-Object System.Diagnostics.ProcessStartInfo
$versionProcess.FileName = $java
$versionProcess.Arguments = '-version'
$versionProcess.UseShellExecute = $false
$versionProcess.CreateNoWindow = $true
$versionProcess.RedirectStandardOutput = $true
$versionProcess.RedirectStandardError = $true
$versionReader = [System.Diagnostics.Process]::Start($versionProcess)
$versionStdout = $versionReader.StandardOutput.ReadToEnd()
$versionStderr = $versionReader.StandardError.ReadToEnd()
$versionReader.WaitForExit()
$versionText = $versionStdout + $versionStderr
if ($versionText -notmatch 'version "(?<major>\d+)') { throw "Não foi possível identificar a versão Java: $versionText" }
$javaMajor = [int]$Matches.major
if ($javaMajor -lt 25) { throw "O projeto requer JDK 25 ou superior. Encontrado: $javaMajor." }

function Assert-PortFree([int]$port) {
    $listener = [System.Net.Sockets.TcpListener]::new([System.Net.IPAddress]::Any,$port)
    try { $listener.Start() }
    catch { throw "A porta TCP $port já está ocupada. Para evitar misturar processos, executa primeiro .\stop-local.ps1 ou identifica a aplicação que a está a usar." }
    finally { try { $listener.Stop() } catch { } }
}

function Test-TcpPort([int]$port) {
    $client = [System.Net.Sockets.TcpClient]::new()
    $pending = $null
    try {
        $pending = $client.BeginConnect('127.0.0.1',$port,$null,$null)
        if (-not $pending.AsyncWaitHandle.WaitOne(500)) { return $false }
        $client.EndConnect($pending)
        return $true
    } catch { return $false }
    finally {
        if ($pending) { $pending.AsyncWaitHandle.Close() }
        $client.Dispose()
    }
}

function Get-StartupLog([string]$name) {
    $path = Join-Path $logs "$name.out.log"
    if (Test-Path -LiteralPath $path) { return (Get-Content -LiteralPath $path -Tail 24 | Out-String) }
    return '(sem log de saída)'
}

$started = New-Object 'System.Collections.Generic.List[object]'
function Save-Manifest {
    $lines = @()
    foreach ($record in $started.ToArray()) { $lines += (ConvertTo-Json -InputObject $record -Compress -Depth 4) }
    $encoding = New-Object System.Text.UTF8Encoding($false)
    [System.IO.File]::WriteAllLines($manifest,[string[]]$lines,$encoding)
}

function Start-GoogolProcess([string]$name,[int]$heapMb,[string[]]$arguments) {
    $outFile = Join-Path $logs "$name.out.log"
    $errFile = Join-Path $logs "$name.err.log"
    $jvmArguments = @('-Xms32m',"-Xmx${heapMb}m",'-XX:ActiveProcessorCount=2','-Djava.rmi.server.hostname=127.0.0.1')
    $allArguments = $jvmArguments + @('-jar',"`"$jar`"") + $arguments
    $process = Start-Process -FilePath $java -ArgumentList $allArguments -WorkingDirectory $root `
        -RedirectStandardOutput $outFile -RedirectStandardError $errFile -WindowStyle Hidden -PassThru
    $record = [pscustomobject]@{ name=$name; id=[int]$process.Id; startTicks=[long]$process.StartTime.ToUniversalTime().Ticks }
    $started.Add($record)
    Save-Manifest
    return $record
}

function Wait-ForPort([int]$port,[object]$record) {
    $deadline = (Get-Date).AddSeconds(40)
    while ((Get-Date) -lt $deadline) {
        $process = Get-Process -Id $record.id -ErrorAction SilentlyContinue
        if (-not $process) { throw "O processo $($record.name) terminou antes de abrir a porta $port.`n$(Get-StartupLog $record.name)" }
        if (Test-TcpPort $port) { return }
        Start-Sleep -Milliseconds 500
    }
    throw "O processo $($record.name) não abriu a porta $port a tempo.`n$(Get-StartupLog $record.name)"
}

function Wait-ForJavaApplication([object]$record) {
    $deadline = (Get-Date).AddSeconds(40)
    $logPath = Join-Path $logs "$($record.name).out.log"
    while ((Get-Date) -lt $deadline) {
        $process = Get-Process -Id $record.id -ErrorAction SilentlyContinue
        if (-not $process) { throw "O processo $($record.name) terminou durante o arranque.`n$(Get-StartupLog $record.name)" }
        if (Test-Path -LiteralPath $logPath) {
            $logText = Get-Content -Raw -LiteralPath $logPath
            if ($logText -and $logText.Contains('Started GoogolApplication')) { return }
        }
        Start-Sleep -Milliseconds 500
    }
    throw "O processo $($record.name) não terminou o arranque a tempo.`n$(Get-StartupLog $record.name)"
}

foreach ($port in @(8080,2098,2099,2100,2198,2199,2200)) { Assert-PortFree $port }
if (Test-Path -LiteralPath $manifest) { Remove-Item -LiteralPath $manifest -Force }

try {
    $barrel1 = Start-GoogolProcess 'barrel-1' 384 @('--googol.role=barrel','--spring.main.web-application-type=none','--googol.rmi.port=2099','--googol.barrel.rmi-object-port=2199','--googol.barrel.name=barrel-1','--googol.data-dir=data/barrel-1')
    Wait-ForPort 2099 $barrel1
    Wait-ForPort 2199 $barrel1

    $barrel2 = Start-GoogolProcess 'barrel-2' 384 @('--googol.role=barrel','--spring.main.web-application-type=none','--googol.rmi.port=2100','--googol.barrel.rmi-object-port=2200','--googol.barrel.name=barrel-2','--googol.data-dir=data/barrel-2')
    Wait-ForPort 2100 $barrel2
    Wait-ForPort 2200 $barrel2

    $gateway = Start-GoogolProcess 'gateway' 512 @('--googol.role=gateway','--googol.gateway.rmi-port=2098','--googol.gateway.rmi-object-port=2198','--googol.barrel-endpoints=localhost:2099,localhost:2100','--googol.data-dir=data/gateway','--server.port=8080')
    Wait-ForPort 2098 $gateway
    Wait-ForPort 2198 $gateway
    Wait-ForPort 8080 $gateway

    foreach ($i in 1..4) {
        $downloader = Start-GoogolProcess "downloader-$i" 384 @('--googol.role=downloader','--spring.main.web-application-type=none','--googol.gateway.host=localhost','--googol.gateway.rmi-port=2098',"--googol.downloader.id=downloader-$i")
        Wait-ForJavaApplication $downloader
    }
    Write-Host "Googol iniciado com sucesso usando Java ${javaMajor}: http://localhost:8080"
    Write-Host 'Barrels e Gateway RMI prontos; quatro Downloaders iniciados.'
    Write-Host "Logs: $logs"
    Write-Host 'Para terminar os processos, executa .\stop-local.ps1'
} catch {
    foreach ($record in $started.ToArray()) {
        $process = Get-Process -Id $record.id -ErrorAction SilentlyContinue
        if ($process -and $process.StartTime.ToUniversalTime().Ticks -eq $record.startTicks) {
            Stop-Process -Id $record.id -ErrorAction SilentlyContinue
        }
    }
    if (Test-Path -LiteralPath $manifest) { Remove-Item -LiteralPath $manifest -Force }
    throw
}
