package com.reglementation.arbitrage.domain.feuille;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import com.reglementation.arbitrage.domain.commun.AccesRefuseException;
import com.reglementation.arbitrage.domain.commun.AggregateRoot;
import com.reglementation.arbitrage.domain.commun.EtatInvalideException;
import com.reglementation.arbitrage.domain.commun.IntrouvableException;
import com.reglementation.arbitrage.domain.commun.RegleMetierException;
import com.reglementation.arbitrage.domain.deroulement.Interruption;
import com.reglementation.arbitrage.domain.deroulement.Phase;
import com.reglementation.arbitrage.domain.deroulement.TempsAdditionnel;
import com.reglementation.arbitrage.domain.effectif.Effectifs;
import com.reglementation.arbitrage.domain.effectif.Inscription;
import com.reglementation.arbitrage.domain.effectif.Remplacement;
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
import com.reglementation.arbitrage.domain.regles.ReglesDuMatch;
import com.reglementation.arbitrage.domain.regles.VersionReglementRef;
import com.reglementation.arbitrage.domain.reserve.Reserve;
import com.reglementation.arbitrage.domain.reserve.TypeReserve;
import com.reglementation.arbitrage.domain.sanction.Discipline;
import com.reglementation.arbitrage.domain.sanction.Sanction;
import com.reglementation.arbitrage.domain.score.But;
import com.reglementation.arbitrage.domain.score.Score;
import com.reglementation.arbitrage.domain.score.SeanceTirsAuBut;
import com.reglementation.arbitrage.domain.score.TypeBut;
import com.reglementation.arbitrage.domain.video.DecisionRevision;
import com.reglementation.arbitrage.domain.video.RevisionVideo;
import com.reglementation.arbitrage.domain.video.TypeRevision;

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

    @Embedded
    private Effectifs effectifs = new Effectifs();
    @Embedded
    private Discipline discipline = new Discipline();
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
    @Embedded
    private Score score = new Score();
    @Embedded
    private SeanceTirsAuBut seance = new SeanceTirsAuBut();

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
        effectifs.deposer(equipeId, titulaires, remplacants, officiels, capitaineId, regles);
        record(new CompositionDeposee(id, matchId, equipeId, List.copyOf(titulaires), List.copyOf(remplacants),
                List.copyOf(officiels), capitaineId, maintenant));
    }

    /** Kick-off: both team sheets are filed; the pinned rule version is announced to the other services. */
    public void donnerCoupEnvoi(String arbitre, Instant maintenant) {
        exigerArbitreDuMatch(arbitre);
        exigerStatut(StatutFeuille.PREPAREE, "donner le coup d'envoi");
        if (effectifs.capitaineDe(equipeDomicileId).isEmpty() || effectifs.capitaineDe(equipeExterieurId).isEmpty()) {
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
        actifSurTerrain(equipeId, auteurId); // refuses a person not on the sheet or sent off
        var fauteId = discipline.signalerFaute(equipeId, auteurId, minute, codeDecision, avantage, description, regles);
        record(new FauteSifflee(id, matchId, fauteId, equipeId, auteurId, minute, codeDecision, avantage, maintenant));
        return fauteId;
    }

    /**
     * The referee decides a sanction; it is never automatic. Substitutes and team officials can be sanctioned too.
     * A second caution in the same match adds a sending-off. A team below the minimum number of players stops the match.
     */
    public UUID appliquerSanction(String arbitre, UUID equipeId, UUID personneId, String code, UUID fauteId,
                                  int minute, String motif, ReglesDuMatch regles, Instant maintenant) {
        exigerMatchEnJeu(arbitre, "appliquer une sanction");
        var surTerrain = actifSurTerrain(equipeId, personneId);
        var prononcees = discipline.sanctionner(equipeId, personneId, code, fauteId, minute, motif, surTerrain, regles);
        for (var s : prononcees) {
            if (s.isExclusion()) effectifs.exclure(equipeId, personneId);
            record(new SanctionAppliquee(id, matchId, competitionId, s.getId(), equipeId, personneId, s.getCode(),
                    fauteId, minute, s.getMotif(), maintenant));
        }
        verifierEffectifMinimum(equipeId, regles, maintenant);
        return prononcees.get(0).getId();
    }

    public void remplacer(String arbitre, UUID equipeId, UUID sortantId, UUID entrantId, int minute,
                          ReglesDuMatch regles, Instant maintenant) {
        exigerMatchEnJeu(arbitre, "effectuer un remplacement");
        exigerEquipeDuMatch(equipeId);
        effectifs.remplacer(equipeId, sortantId, entrantId, minute, regles);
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
        if (!actifSurTerrain(equipeDuButeur, buteurId)) {
            throw new RegleMetierException("Le buteur doit être sur le terrain");
        }
        var butId = score.marquer(equipeCrediteeId, buteurId, minute, type, phase);
        record(new ButEnregistre(id, matchId, butId, equipeCrediteeId, buteurId, minute, type.name(),
                phase.name(), scoreDomicile(), scoreExterieur(), maintenant));
        return butId;
    }

    /** The referee goes back on a goal before the restart. After a VAR review, see deciderApresRevision. */
    public void annulerBut(String arbitre, UUID butId, String motif, Instant maintenant) {
        exigerMatchEnJeu(arbitre, "annuler un but");
        annulerBut(butId, motif, maintenant);
    }

    /** One kick of the shoot-out, by a player on the pitch at the end of the match; the match ends once it is decided. */
    public void tirerAuBut(String arbitre, UUID equipeId, UUID tireurId, boolean reussi, Instant maintenant) {
        exigerMatchEnJeu(arbitre, "enregistrer un tir au but");
        if (phase != Phase.TIRS_AU_BUT) {
            throw new EtatInvalideException("La séance de tirs au but n'est pas ouverte");
        }
        if (!actifSurTerrain(equipeId, tireurId)) {
            throw new RegleMetierException("Seul un joueur sur le terrain à la fin du match peut tirer");
        }
        seance.tirer(equipeId, adversaire(equipeId), tireurId, reussi);
        if (seance.decidee(equipeDomicileId, equipeExterieurId)) {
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
        var equipeId = effectifs.equipeDuCapitaine(capitaineId)
                .orElseThrow(() -> new RegleMetierException("Seul un capitaine inscrit peut formuler une réserve"));
        var reserve = new Reserve(type, capitaineId, equipeId, adversaire(equipeId), texte, minute);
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
        if (surSanction && discipline.active(cibleId)
                .filter(s -> s.isExclusion() || type == TypeRevision.ERREUR_IDENTITE).isEmpty()) {
            throw new RegleMetierException("La révision doit viser une sanction active de cette feuille");
        }
        if (type == TypeRevision.BUT && !score.aButActif(cibleId)) {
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
            annulerSanction(revision.getCibleId(), "Infirmée après révision vidéo", maintenant);
        }
        if (decision == DecisionRevision.INFIRMEE && revision.getType() == TypeRevision.BUT) {
            annulerBut(revision.getCibleId(), "Refusé après révision vidéo", maintenant);
        }
    }

    // ---------------------------------------------------------------- after the match

    /** The referee and both captains sign; reserves must be written before the signatures. */
    public void cloturer(String arbitre, UUID capitaineDomicileId, UUID capitaineExterieurId, Instant maintenant) {
        exigerArbitreDuMatch(arbitre);
        exigerStatut(StatutFeuille.TERMINEE, "clôturer la feuille");
        if (!effectifs.capitaineDe(equipeDomicileId).equals(Optional.of(capitaineDomicileId))
                || !effectifs.capitaineDe(equipeExterieurId).equals(Optional.of(capitaineExterieurId))) {
            throw new RegleMetierException("La feuille doit être signée par les capitaines inscrits");
        }
        statut = StatutFeuille.CLOTUREE;
        clotureeLe = maintenant;
        boolean auxTirs = seance.commencee();
        record(new FeuilleDeMatchCloturee(id, matchId, competitionId, equipeDomicileId, equipeExterieurId,
                motifFin.name(), scoreDomicile(), scoreExterieur(),
                auxTirs ? seance.reussisPar(equipeDomicileId) : null, auxTirs ? seance.reussisPar(equipeExterieurId) : null,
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

    /**
     * An appeal upheld by discipline-service. The sheet is closed: the sanction is marked cancelled, but the player
     * did leave the pitch, so the team sheet and the score stay as they were.
     */
    public void annulerSanctionSurDecision(UUID sanctionId, String motif, Instant maintenant) {
        exigerStatut(StatutFeuille.CLOTUREE, "annuler une sanction sur décision disciplinaire");
        publierAnnulation(discipline.annuler(sanctionId), motif, maintenant);
    }

    // ---------------------------------------------------------------- internals

    private void annulerSanction(UUID sanctionId, String motif, Instant maintenant) {
        var sanction = discipline.annuler(sanctionId);
        if (sanction.isExclusion()) {
            effectifs.reintegrer(sanction.getEquipeId(), sanction.getPersonneId(), sanction.isEtaitSurTerrain());
        }
        publierAnnulation(sanction, motif, maintenant);
    }

    private void publierAnnulation(Sanction sanction, String motif, Instant maintenant) {
        record(new SanctionAnnulee(id, matchId, competitionId, sanction.getId(), sanction.getPersonneId(),
                sanction.getCode(), motif, maintenant));
    }

    private void annulerBut(UUID butId, String motif, Instant maintenant) {
        score.annuler(butId);
        record(new ButAnnule(id, matchId, butId, motif, scoreDomicile(), scoreExterieur(), maintenant));
    }

    private Phase phaseDeDepartage(ReglesDuMatch regles) {
        if (phase == Phase.PROLONGATION) return Phase.TIRS_AU_BUT;
        return switch (regles.methodeDepartage()) {
            case PROLONGATION_PUIS_TIRS_AU_BUT -> Phase.PROLONGATION;
            case TIRS_AU_BUT -> Phase.TIRS_AU_BUT;
            case AUCUNE -> null; // e.g. a first leg: the draw stands
        };
    }

    /** Null for a draw or an abandoned match: Discipline decides the result of an abandoned match. */
    private UUID vainqueur() {
        if (motifFin != MotifFin.NORMALE) return null;
        return score.enTete(equipeDomicileId, equipeExterieurId)
                .or(() -> seance.enTete(equipeDomicileId, equipeExterieurId)).orElse(null);
    }

    private void verifierEffectifMinimum(UUID equipeId, ReglesDuMatch regles, Instant maintenant) {
        if (effectifs.joueursSurTerrain(equipeId) < regles.joueursMinimum()) {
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

    private boolean actifSurTerrain(UUID equipeId, UUID personneId) {
        exigerEquipeDuMatch(equipeId);
        return effectifs.actifSurTerrain(equipeId, personneId);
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
    public int scoreDomicile() { return score.butsDe(equipeDomicileId); }
    public int scoreExterieur() { return score.butsDe(equipeExterieurId); }
    public int tirsAuButReussis(UUID equipeId) { return seance.reussisPar(equipeId); }
    public MotifFin getMotifFin() { return motifFin; }
    public Instant getCoupEnvoiA() { return coupEnvoiA; }
    public List<Inscription> getInscriptions() { return effectifs.inscriptions(); }
    public List<Remplacement> getRemplacements() { return effectifs.remplacements(); }
    public List<But> getButs() { return score.buts(); }
    public List<Sanction> getSanctions() { return discipline.sanctions(); }
    public List<Reserve> getReserves() { return List.copyOf(reserves); }
}
