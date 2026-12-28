# Lance un service hors Docker, sans JWT (tests locaux). Kafka et PostgreSQL doivent tourner :
#   docker compose up -d kafka postgres mailpit
# Usage : powershell -ExecutionPolicy Bypass -File lancer.ps1 reglement-service
param(
    [Parameter(Mandatory)]
    [ValidateSet('discovery-server', 'api-gateway', 'reglement-service', 'arbitrage-service', 'discipline-service', 'notification-service')]
    [string]$Service
)
$ErrorActionPreference = 'Stop'

$config = @{ POSTGRES_PORT = '15432'; KAFKA_PORT = '19092'; GATEWAY_PORT = '18085'; MAIL_PORT = '11025' }   # memes valeurs que docker-compose.yml
Get-Content "$PSScriptRoot\.env" | Where-Object { $_ -match '^\s*([A-Z_]+)=(.*)$' } | ForEach-Object { $config[$Matches[1]] = $Matches[2].Trim() }

$env:SPRING_PROFILES_ACTIVE = 'sans-jwt'
$env:KAFKA_BOOTSTRAP = "localhost:$($config.KAFKA_PORT)"
$env:SPRING_MAIL_PORT = $config.MAIL_PORT
# La gateway trouve les services par Eureka : leur port peut changer sans autre reglage.
$ports = @{ 'discovery-server' = '8761'; 'api-gateway' = $config.GATEWAY_PORT; 'reglement-service' = '18081'; 'arbitrage-service' = '18082'; 'discipline-service' = '18084'; 'notification-service' = '18086' }
$env:SERVER_PORT = $ports[$Service]
foreach ($v in 'IA_URL', 'IA_CLE', 'IA_MODELE') { if ($config[$v]) { Set-Item "env:$v" $config[$v] } }   # assistant IA, facultatif
if ($Service -like '*-service') {
    $nom = $Service -replace '-service$'
    $env:SPRING_DATASOURCE_URL = "jdbc:postgresql://localhost:$($config.POSTGRES_PORT)/${nom}_db"
    $env:SPRING_DATASOURCE_PASSWORD = $config["$($nom.ToUpper())_DB_PASSWORD"]
}

Set-Location "$PSScriptRoot\$Service"
.\mvnw.cmd spring-boot:run
