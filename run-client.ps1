$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$jar = Join-Path $root 'target\googol-0.0.1-SNAPSHOT.jar'
if ($env:JAVA_HOME) {
    $java = Join-Path $env:JAVA_HOME 'bin\java.exe'
    if (-not (Test-Path -LiteralPath $java)) { throw "JAVA_HOME não aponta para um JDK válido: $env:JAVA_HOME" }
} else {
    $javaCommand = Get-Command java.exe -ErrorAction SilentlyContinue
    if (-not $javaCommand) { throw 'Não encontrei java.exe. Instala o JDK 25 e define JAVA_HOME.' }
    $java = $javaCommand.Source
}
if (-not (Test-Path -LiteralPath $jar)) { throw "JAR não encontrado. Executa primeiro .\mvnw.cmd package" }
& $java -Xms32m -Xmx256m -XX:ActiveProcessorCount=2 -jar $jar --googol.role=client --spring.main.web-application-type=none --googol.gateway.host=localhost --googol.gateway.rmi-port=2098
