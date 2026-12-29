# Joue un match complet par la gateway, sans JWT (profil sans-jwt).
# Avant : docker compose --profile arbitrage up --build -d
# Les services Arbitres et Joueurs de la plateforme n'existent pas ici : le script publie leurs evenements dans Kafka.
# Option -Suspension : ouvre ensuite le match suivant et verifie que le joueur exclu y est refuse (discipline-service lance).
# Option -Preparer : s'arrete apres le coup d'envoi, affiche les identifiants et ouvre Swagger deja rempli.
# Option -Vocal : comme -Preparer, mais ouvre la page de l'arbitre vocal.
param([string]$Url = 'http://127.0.0.1:18085', [switch]$Preparer, [switch]$Vocal, [switch]$Suspension)
$ErrorActionPreference = 'Stop'
$OutputEncoding = [Text.Encoding]::ASCII   # pas de BOM vers Kafka
Set-Location (Split-Path $PSScriptRoot)    # docker compose a besoin de la racine du projet

# Les accents deviennent \u00e9... : PowerShell 5 ne les abime plus, ni vers l'API ni vers Kafka.
function EnAscii($json) { [regex]::Replace($json, '[^\x00-\x7F]', { param($c) '\u{0:x4}' -f [int]$c.Value[0] }) }

function Appel($methode, $chemin, $corps) {
    $p = @{ Method = $methode; Uri = "$Url$chemin"; ContentType = 'application/json' }
    if ($null -ne $corps) { $p.Body = EnAscii ($corps | ConvertTo-Json -Depth 10) }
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
    EnAscii (@{ eventId = Id; type = $type; schemaVersion = 1; occurredAt = (Get-Date).ToUniversalTime().ToString('yyyy-MM-ddTHH:mm:ssZ')
       producer = 'exemple'; aggregateId = Id; matchId = $matchId; correlationId = Id; payload = $payload } | ConvertTo-Json -Compress)
}

$match = Id; $competition = Id; $domicile = Id; $exterieur = Id
# Joueurs fictifs : le numero est la place dans la liste, les 11 premiers sont titulaires.
# Affiche tiree au sort : les matchs se distinguent dans les listes.
$nomDom, $nomExt = (Get-Random @('Lions de Byrsa|Aigles du Cap', 'Étoile du Lac|Racing des Oliviers', 'Union du Port|Faucons du Sud', 'Olympique des Dunes|Sporting de la Médina', 'Avenir du Golfe|Dauphins du Nord')) -split '\|'
$nomsDom = 'Anis Mabrouk', 'Sami Jlassi', 'Karim Zouari', 'Nader Ferjani', 'Walid Chebbi', 'Hatem Rezgui', 'Yassine Dridi', 'Tarek Oueslati',
    'Bilel Hamdi', 'Rayen Sassi', 'Ilyes Guesmi', 'Mehdi Louati', 'Aymen Karoui', 'Slim Haddad', 'Fares Mansour', 'Zied Bahri'
$nomsExt = 'Omar Belaïd', 'Firas Mejri', 'Nizar Tlili', 'Hédi Slimani', 'Ziad Ammar', 'Malek Bouzid', 'Skander Naceur', 'Adem Khelil',
    'Wassim Gharbi', 'Seif Marzouki', 'Achref Dahmani', 'Nour Hachem', 'Rami Fakhfakh', 'Jihed Sellami', 'Amir Kammoun', 'Lotfi Zribi'
$joueursDom = $nomsDom | ForEach-Object { Id }
$joueursExt = $nomsExt | ForEach-Object { Id }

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
        regles = @(
            @{ id = 'R1'; article = 'Art. 12.1'; modalite = 'INTERDICTION'; libelle = "Un tacle qui met en danger l'intégrité physique d'un adversaire est une faute grossière, punie d'une exclusion (carton rouge)." }
            @{ id = 'R2'; article = 'Art. 12.2'; modalite = 'INTERDICTION'; libelle = "Une faute imprudente, sans danger pour l'adversaire, est punie d'un avertissement (carton jaune)." }
            @{ id = 'R3'; article = 'Art. 12.3'; modalite = 'OBLIGATION'; libelle = "Deux avertissements au même joueur dans un match entraînent son exclusion." }
            @{ id = 'R4'; article = 'Art. 20.1'; modalite = 'OBLIGATION'; libelle = "Un joueur exclu est suspendu au moins un match dans la même compétition." }
            @{ id = 'R5'; article = 'Art. 31.1'; modalite = 'AUTORISATION'; libelle = "Un club peut contester une sanction de son équipe devant la commission, dans les 7 jours." }
            @{ id = 'R6'; article = 'Art. 31.2'; modalite = 'OBLIGATION'; libelle = "La commission annule une sanction si une preuve, comme une vidéo, montre une erreur manifeste de l'arbitre." }
            @{ id = 'R7'; article = 'Art. 31.3'; modalite = 'OBLIGATION'; libelle = "Sans preuve contraire, les faits écrits par l'arbitre sur la feuille de match sont tenus pour exacts." })
    }
} | Out-Null
Appel Post "/reglement/reglements/$($reglement.id)/versions/1/publication" | Out-Null

Write-Host '2. Plateforme : arbitre, entraineurs et licences'
Publier 'arbitre.evenements.v1' (Evenement 'ArbitreDesigne' $match @{ matchId = $match; arbitreId = 'utilisateur-test' })
$effectifs = @($domicile, $exterieur | ForEach-Object { Evenement 'EntraineurAffecte' $null @{ entraineurId = 'utilisateur-test'; equipeId = $_ } })
$effectifs += Evenement 'EquipeNommee' $null @{ equipeId = $domicile; nom = $nomDom }
$effectifs += Evenement 'EquipeNommee' $null @{ equipeId = $exterieur; nom = $nomExt }
$effectifs += 0..15 | ForEach-Object {
    Evenement 'LicenceValidee' $null @{ joueurId = $joueursDom[$_]; equipeId = $domicile; nom = $nomsDom[$_]; numero = $_ + 1 }
    Evenement 'LicenceValidee' $null @{ joueurId = $joueursExt[$_]; equipeId = $exterieur; nom = $nomsExt[$_]; numero = $_ + 1 } }
$effectifs += Evenement 'ContactMisAJour' $null @{ personneId = 'utilisateur-test'; email = 'entraineur@exemple.test' }
$effectifs += 0..15 | ForEach-Object {
    Evenement 'ContactMisAJour' $null @{ personneId = $joueursDom[$_]; email = "domicile$($_ + 1)@exemple.test" }
    Evenement 'ContactMisAJour' $null @{ personneId = $joueursExt[$_]; email = "exterieur$($_ + 1)@exemple.test" } }
Publier 'joueurs.evenements.v1' $effectifs

Write-Host '3. Feuille de match : ouverture, compositions, coup d''envoi'
$feuille = Attendre 'reception du reglement et de l''arbitre' { Appel Post '/arbitrage/feuilles' @{
    matchId = $match; competitionId = $competition; equipeDomicileId = $domicile; equipeExterieurId = $exterieur
    reglementId = $reglement.id; versionReglement = 1 } }
$f = "/arbitrage/feuilles/$($feuille.id)"
Attendre 'reception des licences' {
    Appel Put "$f/compositions/$domicile" @{ titulaires = $joueursDom[0..10]; remplacants = $joueursDom[11..15]; capitaineId = $joueursDom[0] }
    Appel Put "$f/compositions/$exterieur" @{ titulaires = $joueursExt[0..10]; remplacants = $joueursExt[11..15]; capitaineId = $joueursExt[0] } } | Out-Null
Appel Post "$f/coup-envoi" | Out-Null

if ($Vocal) {
    Write-Host "Match pret : $nomDom - $nomExt"
    Start-Process "$Url/arbitre.html?feuille=$($feuille.id)"
    exit 0
}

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
$faute = Appel Post "$f/fautes" @{ equipeId = $domicile; auteurId = $joueursDom[3]; minute = 30; codeDecision = 'PENALTY'; avantage = $false; description = 'Attaquant retenu par le maillot dans la surface' }
Appel Post "$f/sanctions" @{ equipeId = $domicile; personneId = $joueursDom[3]; codeSanction = 'AVERTISSEMENT'; fauteId = $faute.fauteId; minute = 30; motif = 'maillot tiré' } | Out-Null
Appel Post "$f/buts" @{ equipeCrediteeId = $exterieur; buteurId = $joueursExt[9]; minute = 31; typeBut = 'PENALTY' } | Out-Null
Appel Post "$f/fin-periode" | Out-Null
Appel Post "$f/sanctions" @{ equipeId = $domicile; personneId = $joueursDom[3]; codeSanction = 'AVERTISSEMENT'; minute = 60; motif = 'faute imprudente au milieu du terrain' } | Out-Null
Appel Post "$f/sanctions" @{ equipeId = $exterieur; personneId = $joueursExt[5]; codeSanction = 'EXCLUSION'; minute = 70; motif = 'tacle dangereux' } | Out-Null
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
        try { Appel Put "/arbitrage/feuilles/$($feuille2.id)/compositions/$domicile" @{ titulaires = $joueursDom[0..10]; capitaineId = $joueursDom[0] } | Out-Null }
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
