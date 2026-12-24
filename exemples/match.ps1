# Joue un match complet par la gateway, sans JWT (profil sans-jwt).
# Avant : docker compose --profile arbitrage up --build -d
# Les services Arbitres et Joueurs de la plateforme n'existent pas ici : le script publie leurs evenements dans Kafka.
# Option -Suspension : ouvre ensuite le match suivant et verifie que le joueur exclu y est refuse (discipline-service lance).
# Option -Preparer : s'arrete apres le coup d'envoi, affiche les identifiants et ouvre Swagger deja rempli.
param([string]$Url = 'http://127.0.0.1:18085', [switch]$Preparer, [switch]$Suspension)
$ErrorActionPreference = 'Stop'
$OutputEncoding = [Text.Encoding]::ASCII   # pas de BOM vers Kafka
Set-Location (Split-Path $PSScriptRoot)    # docker compose a besoin de la racine du projet

function Appel($methode, $chemin, $corps) {
    $p = @{ Method = $methode; Uri = "$Url$chemin"; ContentType = 'application/json' }
    if ($null -ne $corps) { $p.Body = $corps | ConvertTo-Json -Depth 10 }
    try { Invoke-RestMethod @p } catch { throw "$methode $chemin : $($_.Exception.Message) $($_.ErrorDetails.Message)" }
}

# Les evenements Kafka arrivent apres un court delai : on reessaie.
function Attendre($quoi, [scriptblock]$action) {
    Write-Host "... $quoi"
    $fin = (Get-Date).AddSeconds(90)
    while ($true) {
        try { return & $action } catch { if ((Get-Date) -gt $fin) { throw }; Start-Sleep 2 }
    }
}

function Publier($topic, $evenements) {
    docker compose exec -T kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka:29092 --create --if-not-exists --topic $topic --partitions 6 | Out-Null
    if ($LASTEXITCODE) { throw "Creation du topic $topic impossible" }
    $evenements | docker compose exec -T kafka /opt/kafka/bin/kafka-console-producer.sh --bootstrap-server kafka:29092 --topic $topic | Out-Null
    if ($LASTEXITCODE) { throw "Publication dans $topic impossible" }
}

function Id { [guid]::NewGuid().ToString() }
function Evenement($type, $matchId, $payload) {
    @{ eventId = Id; type = $type; schemaVersion = 1; occurredAt = (Get-Date).ToUniversalTime().ToString('yyyy-MM-ddTHH:mm:ssZ')
       producer = 'exemple'; aggregateId = Id; matchId = $matchId; correlationId = Id; payload = $payload } | ConvertTo-Json -Compress
}

$match = Id; $competition = Id; $domicile = Id; $exterieur = Id
$joueursDom = 1..11 | ForEach-Object { Id }
$joueursExt = 1..11 | ForEach-Object { Id }

Write-Host '1. Reglement : creation, brouillon, publication'
$reglement = Attendre 'demarrage des services' { Appel Post '/reglement/reglements' @{ nom = 'Ligue U19'; sport = 'FOOTBALL' } }
Appel Post "/reglement/reglements/$($reglement.id)/versions" @{
    dateEffet = '2027-01-01'
    contenu = @{
        structure = @{ nombrePeriodes = 2; dureePeriodeMinutes = 45; joueursSurTerrain = 11; joueursMinimum = 7
                       remplacantsInscritsMax = 12; remplacementsMax = 5; retourRemplacementAutorise = $false }
        modeleScore = 'BUTS'; format = 'CHAMPIONNAT'
        departage = @{ methode = 'AUCUNE'; nombrePeriodesProlongation = 0; dureePeriodeProlongationMinutes = 0 }
        decisionsDeJeu = @(@{ code = 'PENALTY'; libelle = 'Coup de pied de reparation' })
        sanctions = @(@{ code = 'AVERTISSEMENT'; libelle = 'Carton jaune' }, @{ code = 'EXCLUSION'; libelle = 'Carton rouge' })
        avertissementsPourExclusion = 2
        bareme = @(@{ codeSanction = 'EXCLUSION'; motif = 'Exclusion'; matchsSuspension = 1 })
        cumulAvertissements = @{ seuil = 3; matchsSuspension = 1 }
        varUtilisee = $true
        scoreForfait = @{ vainqueur = 3; perdant = 0 }
        delais = @{ confirmationReserveJoursOuvres = 2; reclamationJoursOuvres = 2; appelJours = 7 }
        regles = @()
    }
} | Out-Null
Appel Post "/reglement/reglements/$($reglement.id)/versions/1/publication" | Out-Null

Write-Host '2. Plateforme : arbitre, entraineurs et licences'
Publier 'arbitre.evenements.v1' (Evenement 'ArbitreDesigne' $match @{ matchId = $match; arbitreId = 'utilisateur-test' })
$effectifs = @($domicile, $exterieur | ForEach-Object { Evenement 'EntraineurAffecte' $null @{ entraineurId = 'utilisateur-test'; equipeId = $_ } })
$effectifs += $joueursDom | ForEach-Object { Evenement 'LicenceValidee' $null @{ joueurId = $_; equipeId = $domicile } }
$effectifs += $joueursExt | ForEach-Object { Evenement 'LicenceValidee' $null @{ joueurId = $_; equipeId = $exterieur } }
$effectifs += Evenement 'ContactMisAJour' $null @{ personneId = 'utilisateur-test'; email = 'entraineur@exemple.test' }
$effectifs += 0..10 | ForEach-Object {
    Evenement 'ContactMisAJour' $null @{ personneId = $joueursDom[$_]; email = "domicile$($_ + 1)@exemple.test" }
    Evenement 'ContactMisAJour' $null @{ personneId = $joueursExt[$_]; email = "exterieur$($_ + 1)@exemple.test" } }
Publier 'joueurs.evenements.v1' $effectifs

Write-Host '3. Feuille de match : ouverture, compositions, coup d''envoi'
$feuille = Attendre 'reception du reglement et de l''arbitre' { Appel Post '/arbitrage/feuilles' @{
    matchId = $match; competitionId = $competition; equipeDomicileId = $domicile; equipeExterieurId = $exterieur
    reglementId = $reglement.id; versionReglement = 1 } }
$f = "/arbitrage/feuilles/$($feuille.id)"
Attendre 'reception des licences' {
    Appel Put "$f/compositions/$domicile" @{ titulaires = $joueursDom; capitaineId = $joueursDom[0] }
    Appel Put "$f/compositions/$exterieur" @{ titulaires = $joueursExt; capitaineId = $joueursExt[0] } } | Out-Null
Appel Post "$f/coup-envoi" | Out-Null

if ($Preparer) {
    $ids = [ordered]@{
        baseUrl = $Url; reglementId = $reglement.id; feuilleId = $feuille.id; matchId = $match; competitionId = $competition
        domicileId = $domicile; exterieurId = $exterieur
        capitaineDomicileId = $joueursDom[0]; joueurDomicileId = $joueursDom[9]
        capitaineExterieurId = $joueursExt[0]; joueurExterieurId = $joueursExt[9]
    }
    $ids.GetEnumerator() | ForEach-Object { '{0,-22} {1}' -f $_.Key, $_.Value }
    Start-Process "$Url/swagger.html?$(($ids.GetEnumerator() | Where-Object Key -ne 'baseUrl' | ForEach-Object { "$($_.Key)=$($_.Value)" }) -join '&')"
    exit 0
}

Write-Host '4. Match : buts, penalty, cartons'
Appel Post "$f/buts" @{ equipeCrediteeId = $domicile; buteurId = $joueursDom[9]; minute = 12; typeBut = 'NORMAL' } | Out-Null
$faute = Appel Post "$f/fautes" @{ equipeId = $domicile; auteurId = $joueursDom[3]; minute = 30; codeDecision = 'PENALTY'; avantage = $false }
Appel Post "$f/sanctions" @{ equipeId = $domicile; personneId = $joueursDom[3]; codeSanction = 'AVERTISSEMENT'; fauteId = $faute.fauteId; minute = 30 } | Out-Null
Appel Post "$f/buts" @{ equipeCrediteeId = $exterieur; buteurId = $joueursExt[9]; minute = 31; typeBut = 'PENALTY' } | Out-Null
Appel Post "$f/fin-periode" | Out-Null
Appel Post "$f/sanctions" @{ equipeId = $domicile; personneId = $joueursDom[3]; codeSanction = 'AVERTISSEMENT'; minute = 60 } | Out-Null
Appel Post "$f/buts" @{ equipeCrediteeId = $domicile; buteurId = $joueursDom[10]; minute = 80; typeBut = 'NORMAL' } | Out-Null

Write-Host '5. Un joueur exclu ne peut plus marquer : l''API doit refuser'
$refus = $null
try { Appel Post "$f/buts" @{ equipeCrediteeId = $domicile; buteurId = $joueursDom[3]; minute = 85; typeBut = 'NORMAL' } | Out-Null }
catch { $refus = $_.Exception.Message }
if ($refus -notmatch '422') { throw "Refus 422 attendu, obtenu : $refus" }
Write-Host '   refuse (422)'

Write-Host '6. Fin du match et cloture'
Appel Post "$f/fin-periode" | Out-Null
$final = Appel Post "$f/cloture" @{ capitaineDomicileId = $joueursDom[0]; capitaineExterieurId = $joueursExt[0] }
$final | Select-Object id, statut, scoreDomicile, scoreExterieur | Format-List
if ($final.statut -ne 'CLOTUREE' -or $final.scoreDomicile -ne 2 -or $final.scoreExterieur -ne 1) { throw 'Resultat inattendu : 2-1 et CLOTUREE attendus' }

if ($Suspension) {
    Write-Host '6 bis. Match suivant : le joueur exclu doit etre refuse'
    $suivant = Id
    Publier 'arbitre.evenements.v1' (Evenement 'ArbitreDesigne' $suivant @{ matchId = $suivant; arbitreId = 'utilisateur-test' })
    $feuille2 = Attendre 'reception de l''arbitre' { Appel Post '/arbitrage/feuilles' @{
        matchId = $suivant; competitionId = $competition; equipeDomicileId = $domicile; equipeExterieurId = $exterieur
        reglementId = $reglement.id; versionReglement = 1 } }
    Attendre 'reception de la suspension' {
        $refuse = $false
        try { Appel Put "/arbitrage/feuilles/$($feuille2.id)/compositions/$domicile" @{ titulaires = $joueursDom; capitaineId = $joueursDom[0] } | Out-Null }
        catch { if ("$_" -notmatch '422') { throw }; $refuse = $true }
        if (-not $refuse) { throw 'Le joueur suspendu est accepte : discipline-service est-il lance ?' } }
    Write-Host '   refuse (422)'
}

Write-Host '7. Evenements publies dans Kafka pour ce match'
$ErrorActionPreference = 'Continue'        # le consommateur ecrit son message de fin sur stderr
docker compose exec -T kafka sh -c '/opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server kafka:29092 --topic arbitrage.evenements.v1 --from-beginning --timeout-ms 8000 2>/dev/null' |
    Where-Object { $_ -match $match } | ForEach-Object { "   $(($_ | ConvertFrom-Json).type)" }
Write-Host "Joueur exclu, a verifier avec discipline-service : GET $Url/discipline/suspensions?joueurId=$($joueursDom[3])"
Write-Host 'OK : match complet, score 2-1' -ForegroundColor Green
exit 0
