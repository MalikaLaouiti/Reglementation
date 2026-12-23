package com.reglementation.arbitrage.domain;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import com.reglementation.arbitrage.domain.event.ButAnnule;
import com.reglementation.arbitrage.domain.event.ButEnregistre;
import com.reglementation.arbitrage.domain.event.CompositionDeposee;
import com.reglementation.arbitrage.domain.event.FauteSifflee;
import com.reglementation.arbitrage.domain.event.FeuilleDeMatchCloturee;
import com.reglementation.arbitrage.domain.event.MatchArrete;
import com.reglementation.arbitrage.domain.event.MatchDemarre;
import com.reglementation.arbitrage.domain.event.PeriodeTerminee;
import com.reglementation.arbitrage.domain.event.RapportDeMatchDepose;
import com.reglementation.arbitrage.domain.event.RemplacementEffectue;
import com.reglementation.arbitrage.domain.event.ReserveFormulee;
import com.reglementation.arbitrage.domain.event.RevisionVideoRendue;
import com.reglementation.arbitrage.domain.event.SanctionAnnulee;
import com.reglementation.arbitrage.domain.event.SanctionAppliquee;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.AttributeOverrides;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * The official match sheet, kept by the assigned referee from the team sheets to the signatures.
 * Aggregate root: every change goes through these methods, which apply the Laws of the Game with the
 * values of the pinned rule version (ReglesDuMatch). States: PREPAREE -> EN_COURS -> TERMINEE -> CLOTUREE.
 * The score lives here too, as on a real match sheet: the tie-break and "no goal on a finished match" are
 * decided in one transaction, with no round trip between services.
 */
@Entity
@Table(name = "feuille_de_match")
public class FeuilleDeMatch extends AggregateRoot {

    @Id
    private UUID id;
    @Column(name = "match_id", nullable = false, unique = true)
    private UUID matchId;
    @Column(name = "competition_id", nullable = false)
    private UUID competitionId;
    @Column(name = "equipe_domicile_id", nullable = false)
    private UUID equipeDomicileId;
    @Column(name = "equipe_exterieur_id", nullable = false)
    private UUID equipeExterieurId;
    @Column(name = "arbitre_id", nullable = false)
    private String arbitreId;

    @Embedded
    @AttributeOverrides({
            @AttributeOverride(name = "reglementId", column = @Column(name = "reglement_id", nullable = false)),
            @AttributeOverride(name = "numero", column = @Column(name = "version_reglement", nullable = false))
    })
    private VersionReglementRef versionReglement;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private StatutFeuille statut;
    @Enumerated(EnumType.STRING)
    private Phase phase;
    @Column(name = "periode_courante", nullable = false)
    private int periodeCourante;
    @Enumerated(EnumType.STRING)
    @Column(name = "motif_fin")
    private MotifFin motifFin;

    @Column(name = "ouverte_le", nullable = false)
    private Instant ouverteLe;
    @Column(name = "coup_envoi_a")
    private Instant coupEnvoiA;
    @Column(name = "terminee_le")
    private Instant termineeLe;
    @Column(name = "cloturee_le")
    private Instant clotureeLe;
    private String rapport;

    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "feuille_id", nullable = false)
    private List<Inscription> inscriptions = new ArrayList<>();
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "feuille_id", nullable = false)
    private List<Faute> fautes = new ArrayList<>();
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "feuille_id", nullable = false)
    private List<Sanction> sanctions = new ArrayList<>();
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "feuille_id", nullable = false)
    private List<Remplacement> remplacements = new ArrayList<>();
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "feuille_id", nullable = false)
    private List<Interruption> interruptions = new ArrayList<>();
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "feuille_id", nullable = false)
    private List<TempsAdditionnel> tempsAdditionnels = new ArrayList<>();
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "feuille_id", nullable = false)
    private List<Reserve> reserves = new ArrayList<>();
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "feuille_id", nullable = false)
    private List<RevisionVideo> revisions = new ArrayList<>();
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "feuille_id", nullable = false)
    private List<But> buts = new ArrayList<>();
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "feuille_id", nullable = false)
    private List<TirAuBut> tirsAuBut = new ArrayList<>();

    @Version
    private long version;

    protected FeuilleDeMatch() {
        // JPA
    }

    // ---------------------------------------------------------------- before the match

    /** The assigned referee opens the sheet before the match; the rule version is pinned here. */
    public static FeuilleDeMatch ouvrir(UUID matchId, UUID competitionId, UUID equipeDomicileId,
                                        UUID equipeExterieurId, VersionReglementRef versionReglement,
                                        String arbitreId, Instant maintenant) {
        if (Objects.equals(equipeDomicileId, equipeExterieurId)) {
            throw new RegleMetierException("Un match oppose deux équipes différentes");
        }
        var f = new FeuilleDeMatch();
        f.id = UUID.randomUUID();
        f.matchId = Objects.requireNonNull(matchId, "matchId");
        f.competitionId = Objects.requireNonNull(competitionId, "competitionId");
        f.equipeDomicileId = Objects.requireNonNull(equipeDomicileId, "equipeDomicileId");
        f.equipeExterieurId = Objects.requireNonNull(equipeExterieurId, "equipeExterieurId");
        f.versionReglement = Objects.requireNonNull(versionReglement, "versionReglement");
        f.arbitreId = Objects.requireNonNull(arbitreId, "arbitreId");
        f.ouverteLe = Objects.requireNonNull(maintenant, "maintenant");
        f.statut = StatutFeuille.PREPAREE;
        return f;
    }

    /**
     * A club files its team sheet before kick-off (Law 3). Filing again before kick-off replaces it.
     * Licences and suspensions are checked by the use case, which has that data.
     */
    public void deposerComposition(UUID equipeId, List<UUID> titulaires, List<UUID> remplacants,
                                   List<UUID> officiels, UUID capitaineId, ReglesDuMatch regles,
                                   Instant maintenant) {
        exigerStatut(StatutFeuille.PREPAREE, "déposer une composition");
        exigerEquipeDuMatch(equipeId);
        var tous = Stream.of(titulaires, remplacants, officiels).flatMap(List::stream).toList();
        if (new HashSet<>(tous).size() != tous.size()) {
            throw new RegleMetierException("Une personne ne peut figurer qu'une fois sur la feuille");
        }
        if (inscriptions.stream().anyMatch(i -> !i.getEquipeId().equals(equipeId) && tous.contains(i.getPersonneId()))) {
            throw new RegleMetierException("Une personne figure déjà dans l'équipe adverse");
        }
        if (titulaires.size() > regles.joueursSurTerrain() || titulaires.size() < regles.joueursMinimum()) {
            throw new RegleMetierException("Il faut entre " + regles.joueursMinimum() + " et "
                    + regles.joueursSurTerrain() + " titulaires (Loi 3)");
        }
        if (remplacants.size() > regles.remplacantsInscritsMax()) {
            throw new RegleMetierException("Au plus " + regles.remplacantsInscritsMax() + " remplaçants inscrits");
        }
        if (!titulaires.contains(capitaineId)) {
            throw new RegleMetierException("Le capitaine doit être un des titulaires");
        }
        inscriptions.removeIf(i -> i.getEquipeId().equals(equipeId));
        titulaires.forEach(p -> inscriptions.add(new Inscription(equipeId, p, RoleInscription.TITULAIRE, p.equals(capitaineId))));
        remplacants.forEach(p -> inscriptions.add(new Inscription(equipeId, p, RoleInscription.REMPLACANT, false)));
        officiels.forEach(p -> inscriptions.add(new Inscription(equipeId, p, RoleInscription.OFFICIEL, false)));
        record(new CompositionDeposee(id, matchId, equipeId, List.copyOf(titulaires), List.copyOf(remplacants),
                List.copyOf(officiels), capitaineId, maintenant));
    }

    /** Kick-off: both team sheets are filed; the pinned rule version is announced to the other services. */
    public void donnerCoupEnvoi(String arbitre, Instant maintenant) {
        exigerArbitreDuMatch(arbitre);
        exigerStatut(StatutFeuille.PREPAREE, "donner le coup d'envoi");
        if (capitaine(equipeDomicileId).isEmpty() || capitaine(equipeExterieurId).isEmpty()) {
            throw new RegleMetierException("Les deux équipes doivent avoir déposé leur composition (Loi 3)");
        }
        statut = StatutFeuille.EN_COURS;
        phase = Phase.REGLEMENTAIRE;
        periodeCourante = 1;
        coupEnvoiA = maintenant;
        record(new MatchDemarre(id, matchId, competitionId, equipeDomicileId, equipeExterieurId,
                versionReglement.reglementId(), versionReglement.numero(), arbitreId, maintenant));
    }

    // ---------------------------------------------------------------- during the match

    /** A foul gives a game decision from the catalogue, even when the referee plays the advantage (Law 12). */
    public UUID signalerFaute(String arbitre, UUID equipeId, UUID auteurId, int minute, String codeDecision,
                              boolean avantage, String description, ReglesDuMatch regles, Instant maintenant) {
        exigerMatchEnJeu(arbitre, "signaler une faute");
        var auteur = inscritActif(equipeId, auteurId);
        if (!regles.decisionsDeJeu().contains(codeDecision)) {
            throw new RegleMetierException("Décision de jeu absente du règlement : " + codeDecision);
        }
        var faute = new Faute(equipeId, auteur.getPersonneId(), minute, codeDecision, avantage, description);
        fautes.add(faute);
        record(new FauteSifflee(id, matchId, faute.getId(), equipeId, auteurId, minute, codeDecision, avantage, maintenant));
        return faute.getId();
    }

    /**
     * The referee decides a sanction; it is never automatic. Substitutes and team officials can be sanctioned too.
     * A second caution in the same match adds a sending-off. A team below the minimum number of players stops the match.
     */
    public UUID appliquerSanction(String arbitre, UUID equipeId, UUID personneId, String code, UUID fauteId,
                                  int minute, String motif, ReglesDuMatch regles, Instant maintenant) {
        exigerMatchEnJeu(arbitre, "appliquer une sanction");
        var personne = inscritActif(equipeId, personneId);
        if (!regles.sanctions().contains(code)) {
            throw new RegleMetierException("Sanction absente du règlement : " + code);
        }
        if (fauteId != null && fautes.stream().noneMatch(f -> f.getId().equals(fauteId))) {
            throw new IntrouvableException("Faute inconnue sur cette feuille : " + fauteId);
        }
        var sanction = ajouterSanction(personne, code, fauteId, minute, motif, maintenant);
        if (ReglesDuMatch.AVERTISSEMENT.equals(code)
                && avertissementsActifs(personneId) >= regles.avertissementsPourExclusion()) {
            ajouterSanction(personne, ReglesDuMatch.EXCLUSION, fauteId, minute,
                    "Deuxième avertissement dans le même match", maintenant);
        }
        verifierEffectifMinimum(equipeId, regles, maintenant);
        return sanction.getId();
    }

    /** Law 3: within the maximum, a sent-off player is never replaced, a replaced player returns only if allowed. */
    public void remplacer(String arbitre, UUID equipeId, UUID sortantId, UUID entrantId, int minute,
                          ReglesDuMatch regles, Instant maintenant) {
        exigerMatchEnJeu(arbitre, "effectuer un remplacement");
        var sortant = inscritActif(equipeId, sortantId);
        var entrant = inscritActif(equipeId, entrantId);
        if (!sortant.isSurTerrain()) {
            throw new RegleMetierException("Le joueur sortant n'est pas sur le terrain");
        }
        if (entrant.isSurTerrain() || entrant.getRole() == RoleInscription.OFFICIEL) {
            throw new RegleMetierException("Le joueur entrant doit être un remplaçant hors du terrain");
        }
        if (entrant.isAJoue() && !regles.retourRemplacementAutorise()) {
            throw new RegleMetierException("Un joueur remplacé ne peut pas revenir sur le terrain");
        }
        long faits = remplacements.stream().filter(r -> r.getEquipeId().equals(equipeId)).count();
        if (faits >= regles.remplacementsMax()) {
            throw new RegleMetierException("Nombre maximum de remplacements atteint (" + regles.remplacementsMax() + ")");
        }
        sortant.sortir();
        entrant.entrer();
        remplacements.add(new Remplacement(equipeId, sortantId, entrantId, minute));
        record(new RemplacementEffectue(id, matchId, equipeId, sortantId, entrantId, minute, maintenant));
    }

    public void signalerInterruption(String arbitre, int minute, String motif, int dureeSecondes) {
        exigerMatchEnJeu(arbitre, "signaler une interruption");
        if (dureeSecondes < 0) throw new RegleMetierException("Durée négative");
        interruptions.add(new Interruption(phase, periodeCourante, minute, motif, dureeSecondes));
    }

    /** Time lost in the current period, from which the referee decides the added time (Law 7). */
    public int secondesPerduesPeriodeCourante() {
        return interruptions.stream().filter(i -> i.getPhase() == phase && i.getPeriode() == periodeCourante)
                .mapToInt(Interruption::getDureeSecondes).sum();
    }

    public void annoncerTempsAdditionnel(String arbitre, int minutes) {
        exigerMatchEnJeu(arbitre, "annoncer le temps additionnel");
        if (minutes < 0) throw new RegleMetierException("Temps additionnel négatif");
        tempsAdditionnels.removeIf(t -> t.getPhase() == phase && t.getPeriode() == periodeCourante);
        tempsAdditionnels.add(new TempsAdditionnel(phase, periodeCourante, minutes));
    }

    /**
     * End of a period (Law 10). A league match ends after regulation time, even when level. A level knockout
     * match goes on with the tie-break method of the rule version: extra time, then kicks from the penalty mark.
     */
    public void terminerPeriode(String arbitre, ReglesDuMatch regles, Instant maintenant) {
        exigerMatchEnJeu(arbitre, "terminer la période");
        if (phase == Phase.TIRS_AU_BUT) {
            throw new EtatInvalideException("Les tirs au but n'ont pas de période : ils finissent sur un vainqueur");
        }
        int derniere = phase == Phase.REGLEMENTAIRE ? regles.nombrePeriodes() : regles.nombrePeriodesProlongation();
        boolean finDePhase = periodeCourante >= derniere;
        record(new PeriodeTerminee(id, matchId, phase.name(), periodeCourante, finDePhase, maintenant));
        if (!finDePhase) {
            periodeCourante++;
            return;
        }
        var suivante = scoreDomicile() == scoreExterieur() && regles.format() == ReglesDuMatch.Format.COUPE
                ? phaseDeDepartage(regles) : null;
        if (suivante == null) {
            terminer(MotifFin.NORMALE, maintenant);
        } else {
            phase = suivante;
            periodeCourante = 1;
        }
    }

    /** A goal awarded by the referee. An own goal is scored by a player of the other team (Law 10). */
    public UUID enregistrerBut(String arbitre, UUID equipeCrediteeId, UUID buteurId, int minute, TypeBut type,
                               Instant maintenant) {
        exigerMatchEnJeu(arbitre, "enregistrer un but");
        if (phase == Phase.TIRS_AU_BUT) {
            throw new EtatInvalideException("Les tirs au but ne comptent pas dans le score du match");
        }
        exigerEquipeDuMatch(equipeCrediteeId);
        var equipeDuButeur = type == TypeBut.CONTRE_SON_CAMP ? adversaire(equipeCrediteeId) : equipeCrediteeId;
        if (!inscritActif(equipeDuButeur, buteurId).isSurTerrain()) {
            throw new RegleMetierException("Le buteur doit être sur le terrain");
        }
        var but = new But(equipeCrediteeId, buteurId, minute, type, phase);
        buts.add(but);
        record(new ButEnregistre(id, matchId, but.getId(), equipeCrediteeId, buteurId, minute, type.name(),
                phase.name(), scoreDomicile(), scoreExterieur(), maintenant));
        return but.getId();
    }

    /** The referee goes back on a goal before the restart. After a VAR review, see deciderApresRevision. */
    public void annulerBut(String arbitre, UUID butId, String motif, Instant maintenant) {
        exigerMatchEnJeu(arbitre, "annuler un but");
        annuler(butActif(butId).orElseThrow(() -> new IntrouvableException("But actif inconnu : " + butId)),
                motif, maintenant);
    }

    /**
     * Kicks from the penalty mark (Law 10): teams kick in turn, by players on the pitch at the end of the match.
     * Over 5 kicks each, it stops once one team cannot catch up; then sudden death, pair by pair.
     */
    public void tirerAuBut(String arbitre, UUID equipeId, UUID tireurId, boolean reussi, Instant maintenant) {
        exigerMatchEnJeu(arbitre, "enregistrer un tir au but");
        if (phase != Phase.TIRS_AU_BUT) {
            throw new EtatInvalideException("La séance de tirs au but n'est pas ouverte");
        }
        if (!inscritActif(equipeId, tireurId).isSurTerrain()) {
            throw new RegleMetierException("Seul un joueur sur le terrain à la fin du match peut tirer");
        }
        long miens = tirs(equipeId, false), siens = tirs(adversaire(equipeId), false);
        if (miens > siens || (miens == siens && !tirsAuBut.isEmpty() && !tirsAuBut.get(0).getEquipeId().equals(equipeId))) {
            throw new RegleMetierException("C'est à l'équipe adverse de tirer");
        }
        // ponytail: "every player kicks once before anyone kicks twice" is not checked; add it if a referee asks.
        tirsAuBut.add(new TirAuBut(equipeId, tireurId, tirsAuBut.size() + 1, reussi));
        if (seanceDecidee()) {
            terminer(MotifFin.NORMALE, maintenant);
        }
    }

    /** Abandonment by the referee (weather, crowd, a team leaving the pitch). Discipline decides the result. */
    public void arreter(String arbitre, String motif, UUID equipeEnCauseId, Instant maintenant) {
        exigerArbitreDuMatch(arbitre);
        exigerStatut(StatutFeuille.EN_COURS, "arrêter le match");
        if (equipeEnCauseId != null) exigerEquipeDuMatch(equipeEnCauseId);
        arreterMatch(motif, equipeEnCauseId, maintenant);
    }

    /**
     * Reserves are lodged by a captain and written down by the referee: on eligibility before or during the match,
     * a technical reserve only during the match. They are aimed at the opposing team.
     */
    public UUID formulerReserve(String arbitre, TypeReserve type, UUID capitaineId, String texte, Integer minute,
                                Instant maintenant) {
        exigerArbitreDuMatch(arbitre);
        if (type == TypeReserve.TECHNIQUE) {
            exigerStatut(StatutFeuille.EN_COURS, "formuler une réserve technique");
        } else if (statut != StatutFeuille.PREPAREE && statut != StatutFeuille.EN_COURS) {
            throw new EtatInvalideException("Une réserve se formule avant ou pendant le match");
        }
        var capitaine = inscriptions.stream().filter(i -> i.isCapitaine() && i.getPersonneId().equals(capitaineId))
                .findFirst()
                .orElseThrow(() -> new RegleMetierException("Seul un capitaine inscrit peut formuler une réserve"));
        var reserve = new Reserve(type, capitaineId, capitaine.getEquipeId(), adversaire(capitaine.getEquipeId()),
                texte, minute);
        reserves.add(reserve);
        record(new ReserveFormulee(id, matchId, reserve.getId(), type.name(), capitaineId, reserve.getEquipeId(),
                reserve.getEquipeViseeId(), texte, minute, maintenant));
        return reserve.getId();
    }

    /** VAR, if the competition uses it, only for the 4 match-changing situations. */
    public UUID demanderRevisionVideo(String arbitre, TypeRevision type, UUID cibleId, int minute, ReglesDuMatch regles) {
        exigerMatchEnJeu(arbitre, "demander une révision vidéo");
        if (!regles.varUtilisee()) {
            throw new RegleMetierException("Cette compétition n'utilise pas la VAR");
        }
        boolean surSanction = type == TypeRevision.CARTON_ROUGE_DIRECT || type == TypeRevision.ERREUR_IDENTITE;
        if (surSanction && sanctionActive(cibleId).filter(s -> ReglesDuMatch.EXCLUSION.equals(s.getCode())
                || type == TypeRevision.ERREUR_IDENTITE).isEmpty()) {
            throw new RegleMetierException("La révision doit viser une sanction active de cette feuille");
        }
        if (type == TypeRevision.BUT && butActif(cibleId).isEmpty()) {
            throw new RegleMetierException("La révision doit viser un but actif de cette feuille");
        }
        var revision = new RevisionVideo(type, cibleId, minute);
        revisions.add(revision);
        return revision.getId();
    }

    /** The VAR recommends, the referee decides. An overturned sanction is cancelled before play restarts. */
    public void deciderApresRevision(String arbitre, UUID revisionId, DecisionRevision decision, Instant maintenant) {
        exigerMatchEnJeu(arbitre, "décider après révision");
        var revision = revisions.stream().filter(r -> r.getId().equals(revisionId)).findFirst()
                .orElseThrow(() -> new IntrouvableException("Révision inconnue : " + revisionId));
        if (revision.getDecision() != null) {
            throw new EtatInvalideException("Cette révision a déjà été décidée");
        }
        revision.decider(decision);
        record(new RevisionVideoRendue(id, matchId, revisionId, revision.getType().name(), revision.getCibleId(),
                decision.name(), maintenant));
        boolean surSanction = revision.getType() == TypeRevision.CARTON_ROUGE_DIRECT
                || revision.getType() == TypeRevision.ERREUR_IDENTITE;
        if (decision == DecisionRevision.INFIRMEE && surSanction) {
            annuler(sanctionActive(revision.getCibleId()).orElseThrow(), "Infirmée après révision vidéo", maintenant);
        }
        if (decision == DecisionRevision.INFIRMEE && revision.getType() == TypeRevision.BUT) {
            annuler(butActif(revision.getCibleId()).orElseThrow(), "Refusé après révision vidéo", maintenant);
        }
    }

    // ---------------------------------------------------------------- after the match

    /** The referee and both captains sign; reserves must be written before the signatures. */
    public void cloturer(String arbitre, UUID capitaineDomicileId, UUID capitaineExterieurId, Instant maintenant) {
        exigerArbitreDuMatch(arbitre);
        exigerStatut(StatutFeuille.TERMINEE, "clôturer la feuille");
        if (!capitaine(equipeDomicileId).equals(Optional.of(capitaineDomicileId))
                || !capitaine(equipeExterieurId).equals(Optional.of(capitaineExterieurId))) {
            throw new RegleMetierException("La feuille doit être signée par les capitaines inscrits");
        }
        statut = StatutFeuille.CLOTUREE;
        clotureeLe = maintenant;
        boolean seance = !tirsAuBut.isEmpty();
        record(new FeuilleDeMatchCloturee(id, matchId, competitionId, equipeDomicileId, equipeExterieurId,
                motifFin.name(), scoreDomicile(), scoreExterieur(),
                seance ? (int) tirs(equipeDomicileId, true) : null, seance ? (int) tirs(equipeExterieurId, true) : null,
                vainqueur(), maintenant));
    }

    /** The referee's report, including incidents not dealt with on the pitch. */
    public void deposerRapport(String arbitre, String texte, Instant maintenant) {
        exigerArbitreDuMatch(arbitre);
        if (statut != StatutFeuille.TERMINEE && statut != StatutFeuille.CLOTUREE) {
            throw new EtatInvalideException("Le rapport se dépose après le match");
        }
        if (rapport != null) {
            throw new EtatInvalideException("Le rapport de ce match a déjà été déposé");
        }
        rapport = Objects.requireNonNull(texte, "texte");
        record(new RapportDeMatchDepose(id, matchId, competitionId, texte, maintenant));
    }

    // ---------------------------------------------------------------- internals

    private Sanction ajouterSanction(Inscription personne, String code, UUID fauteId, int minute, String motif,
                                     Instant maintenant) {
        var sanction = new Sanction(personne.getEquipeId(), personne.getPersonneId(), code, fauteId, minute, motif,
                personne.isSurTerrain());
        sanctions.add(sanction);
        if (ReglesDuMatch.EXCLUSION.equals(code)) {
            personne.exclure();
        }
        record(new SanctionAppliquee(id, matchId, competitionId, sanction.getId(), personne.getEquipeId(),
                personne.getPersonneId(), code, fauteId, minute, motif, maintenant));
        return sanction;
    }

    private void annuler(Sanction sanction, String motif, Instant maintenant) {
        sanction.annuler();
        if (ReglesDuMatch.EXCLUSION.equals(sanction.getCode())) {
            inscrit(sanction.getEquipeId(), sanction.getPersonneId()).reintegrer(sanction.isEtaitSurTerrain());
        }
        record(new SanctionAnnulee(id, matchId, competitionId, sanction.getId(), sanction.getPersonneId(),
                sanction.getCode(), motif, maintenant));
    }

    private void annuler(But but, String motif, Instant maintenant) {
        but.annuler();
        record(new ButAnnule(id, matchId, but.getId(), motif, scoreDomicile(), scoreExterieur(), maintenant));
    }

    private Optional<But> butActif(UUID butId) {
        return buts.stream().filter(b -> !b.isAnnule() && b.getId().equals(butId)).findFirst();
    }

    private Phase phaseDeDepartage(ReglesDuMatch regles) {
        if (phase == Phase.PROLONGATION) return Phase.TIRS_AU_BUT;
        return switch (regles.methodeDepartage()) {
            case PROLONGATION_PUIS_TIRS_AU_BUT -> Phase.PROLONGATION;
            case TIRS_AU_BUT -> Phase.TIRS_AU_BUT;
            case AUCUNE -> null; // e.g. a first leg: the draw stands
        };
    }

    private long tirs(UUID equipeId, boolean reussisSeulement) {
        return tirsAuBut.stream().filter(t -> t.getEquipeId().equals(equipeId) && (!reussisSeulement || t.isReussi())).count();
    }

    /** ponytail: 5 kicks per team is fixed by Law 10; move it to ReglesDuMatch if another sport needs shoot-outs. */
    private static final int TIRS_PAR_EQUIPE = 5;

    private boolean seanceDecidee() {
        long nd = tirs(equipeDomicileId, false), ne = tirs(equipeExterieurId, false);
        long gd = tirs(equipeDomicileId, true), ge = tirs(equipeExterieurId, true);
        if (nd <= TIRS_PAR_EQUIPE && ne <= TIRS_PAR_EQUIPE
                && (gd > ge + TIRS_PAR_EQUIPE - ne || ge > gd + TIRS_PAR_EQUIPE - nd)) {
            return true;
        }
        return nd == ne && nd >= TIRS_PAR_EQUIPE && gd != ge;
    }

    private int buts(UUID equipeId) {
        return (int) buts.stream().filter(b -> !b.isAnnule() && b.getEquipeCrediteeId().equals(equipeId)).count();
    }

    /** Null for a draw or an abandoned match: Discipline decides the result of an abandoned match. */
    private UUID vainqueur() {
        if (motifFin != MotifFin.NORMALE) return null;
        long d = scoreDomicile(), e = scoreExterieur();
        if (d == e) {
            d = tirs(equipeDomicileId, true);
            e = tirs(equipeExterieurId, true);
        }
        return d == e ? null : d > e ? equipeDomicileId : equipeExterieurId;
    }

    private long avertissementsActifs(UUID personneId) {
        return sanctions.stream().filter(s -> !s.isAnnulee() && s.getPersonneId().equals(personneId)
                && ReglesDuMatch.AVERTISSEMENT.equals(s.getCode())).count();
    }

    private void verifierEffectifMinimum(UUID equipeId, ReglesDuMatch regles, Instant maintenant) {
        long surTerrain = inscriptions.stream().filter(i -> i.getEquipeId().equals(equipeId) && i.isSurTerrain()).count();
        if (surTerrain < regles.joueursMinimum()) {
            arreterMatch("Moins de " + regles.joueursMinimum() + " joueurs sur le terrain (Loi 3)", equipeId, maintenant);
        }
    }

    private void arreterMatch(String motif, UUID equipeEnCauseId, Instant maintenant) {
        record(new MatchArrete(id, matchId, motif, equipeEnCauseId, maintenant));
        terminer(MotifFin.ARRET, maintenant);
    }

    private void terminer(MotifFin motif, Instant maintenant) {
        statut = StatutFeuille.TERMINEE;
        motifFin = motif;
        termineeLe = maintenant;
    }

    private Optional<Sanction> sanctionActive(UUID sanctionId) {
        return sanctions.stream().filter(s -> !s.isAnnulee() && s.getId().equals(sanctionId)).findFirst();
    }

    private Inscription inscrit(UUID equipeId, UUID personneId) {
        return inscriptions.stream()
                .filter(i -> i.getEquipeId().equals(equipeId) && i.getPersonneId().equals(personneId)).findFirst()
                .orElseThrow(() -> new RegleMetierException("Cette personne ne figure pas sur la feuille de cette équipe"));
    }

    /** On the team sheet and not sent off: a sent-off person can receive no new fact. */
    private Inscription inscritActif(UUID equipeId, UUID personneId) {
        exigerEquipeDuMatch(equipeId);
        var inscrit = inscrit(equipeId, personneId);
        if (inscrit.isExclu()) {
            throw new RegleMetierException("Cette personne a été exclue du match");
        }
        return inscrit;
    }

    private Optional<UUID> capitaine(UUID equipeId) {
        return inscriptions.stream().filter(i -> i.getEquipeId().equals(equipeId) && i.isCapitaine())
                .map(Inscription::getPersonneId).findFirst();
    }

    private UUID adversaire(UUID equipeId) {
        return equipeId.equals(equipeDomicileId) ? equipeExterieurId : equipeDomicileId;
    }

    private void exigerMatchEnJeu(String arbitre, String action) {
        exigerArbitreDuMatch(arbitre);
        exigerStatut(StatutFeuille.EN_COURS, action);
    }

    private void exigerEquipeDuMatch(UUID equipeId) {
        if (!equipeDomicileId.equals(equipeId) && !equipeExterieurId.equals(equipeId)) {
            throw new RegleMetierException("Cette équipe ne joue pas ce match");
        }
    }

    private void exigerArbitreDuMatch(String arbitre) {
        if (!arbitreId.equals(arbitre)) {
            throw new AccesRefuseException("Seul l'arbitre désigné pour ce match peut tenir la feuille");
        }
    }

    private void exigerStatut(StatutFeuille attendu, String action) {
        if (statut != attendu) {
            throw new EtatInvalideException("Impossible de " + action + " : feuille " + statut);
        }
    }

    // ---------------------------------------------------------------- read

    public UUID getId() { return id; }
    public UUID getMatchId() { return matchId; }
    public UUID getCompetitionId() { return competitionId; }
    public UUID getEquipeDomicileId() { return equipeDomicileId; }
    public UUID getEquipeExterieurId() { return equipeExterieurId; }
    public String getArbitreId() { return arbitreId; }
    public VersionReglementRef getVersionReglement() { return versionReglement; }
    public StatutFeuille getStatut() { return statut; }
    public Phase getPhase() { return phase; }
    public int getPeriodeCourante() { return periodeCourante; }
    public int scoreDomicile() { return buts(equipeDomicileId); }
    public int scoreExterieur() { return buts(equipeExterieurId); }
    public int tirsAuButReussis(UUID equipeId) { return (int) tirs(equipeId, true); }
    public MotifFin getMotifFin() { return motifFin; }
    public Instant getCoupEnvoiA() { return coupEnvoiA; }
    public List<Inscription> getInscriptions() { return List.copyOf(inscriptions); }
    public List<Sanction> getSanctions() { return List.copyOf(sanctions); }
    public List<Reserve> getReserves() { return List.copyOf(reserves); }
}
