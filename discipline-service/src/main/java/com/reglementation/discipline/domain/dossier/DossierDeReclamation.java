package com.reglementation.discipline.domain.dossier;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.hibernate.annotations.Fetch;
import org.hibernate.annotations.FetchMode;

import com.reglementation.discipline.domain.commun.AggregateRoot;
import com.reglementation.discipline.domain.commun.EtatInvalideException;
import com.reglementation.discipline.domain.commun.RegleMetierException;
import com.reglementation.discipline.domain.event.DecisionRendue;
import com.reglementation.discipline.domain.event.ReclamationDeposee;
import com.reglementation.discipline.domain.event.SanctionAnnuleeParDecision;
import com.reglementation.discipline.domain.match.MatchJoue;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/** A claim, a confirmed reserve, a contested sanction or a referee's report, up to its final decision. Aggregate root. */
@Entity
@Table(name = "dossier_de_reclamation")
public class DossierDeReclamation extends AggregateRoot {

    @Id
    private UUID id;
    @Column(name = "match_id", nullable = false)
    private UUID matchId;
    @Column(name = "competition_id", nullable = false)
    private UUID competitionId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TypeDossier type;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private StatutDossier statut;
    @Column(nullable = false)
    private int instance;
    @Column(name = "deposant_id")
    private String deposantId;
    @Enumerated(EnumType.STRING)
    @Column(name = "role_deposant", nullable = false)
    private RoleDeposant roleDeposant;
    @Column(name = "equipe_deposante_id")
    private UUID equipeDeposanteId;
    @Embedded
    private CibleContestee cible;
    @Column(nullable = false)
    private String motif;
    @Column(name = "depose_le", nullable = false)
    private Instant deposeLe;
    @Column(name = "appel_limite")
    private Instant appelLimite;

    // Eager: the API reads them after the transaction.
    @ElementCollection(fetch = FetchType.EAGER)
    @Fetch(FetchMode.SELECT)
    @CollectionTable(name = "defense", joinColumns = @JoinColumn(name = "dossier_id"))
    @OrderBy("deposeeLe")
    private List<Defense> defenses = new ArrayList<>();
    @ElementCollection(fetch = FetchType.EAGER)
    @Fetch(FetchMode.SELECT)
    @CollectionTable(name = "decision", joinColumns = @JoinColumn(name = "dossier_id"))
    @OrderBy("instance")
    private List<Decision> decisions = new ArrayList<>();

    @Version
    private long version;

    protected DossierDeReclamation() {
        // JPA
    }

    /** A club files after the match and before the deadline. The caller has checked that the target exists. */
    public static DossierDeReclamation deposer(Deposant deposant, MatchJoue match, TypeDossier type,
                                               CibleContestee cible, String motif, Instant limite, Instant maintenant) {
        if (!deposant.role().peutContester(cible.type())) {
            throw new RegleMetierException("Un " + deposant.role() + " ne peut pas contester : " + cible.type());
        }
        if (!match.equipes().contains(deposant.equipeId())) {
            throw new RegleMetierException("Cette équipe n'a pas joué ce match");
        }
        if (!maintenant.isBefore(limite)) {
            throw new RegleMetierException("Le délai est expiré depuis le " + limite);
        }
        return ouvrir(deposant.utilisateurId(), deposant.role(), deposant.equipeId(), match, type, cible, motif, maintenant);
    }

    /** The referee's report: no club, no deadline. */
    public static DossierDeReclamation ouvrirSurRapport(String arbitreId, MatchJoue match, String texte,
                                                        Instant maintenant) {
        return ouvrir(arbitreId, RoleDeposant.ARBITRE, null, match, TypeDossier.RAPPORT_ARBITRE,
                new CibleContestee(TypeCible.MATCH, match.matchId()), texte, maintenant);
    }

    private static DossierDeReclamation ouvrir(String deposantId, RoleDeposant role, UUID equipeId, MatchJoue match,
                                               TypeDossier type, CibleContestee cible, String motif, Instant maintenant) {
        var d = new DossierDeReclamation();
        d.id = UUID.randomUUID();
        d.matchId = match.matchId();
        d.competitionId = match.competitionId();
        d.type = Objects.requireNonNull(type, "type");
        d.statut = StatutDossier.DEPOSE;
        d.instance = 1;
        d.deposantId = deposantId;
        d.roleDeposant = role;
        d.equipeDeposanteId = equipeId;
        d.cible = cible;
        d.motif = Objects.requireNonNull(motif, "motif");
        d.deposeLe = Objects.requireNonNull(maintenant, "maintenant");
        d.publierDepot(maintenant);
        return d;
    }

    public void defendre(UUID equipeId, String auteurId, String texte, MatchJoue match, Instant maintenant) {
        if (statut != StatutDossier.DEPOSE && statut != StatutDossier.INSTRUIT) {
            throw new EtatInvalideException("La décision est déjà rendue");
        }
        if (!match.equipes().contains(equipeId) || equipeId.equals(equipeDeposanteId)) {
            throw new RegleMetierException("Seule l'équipe mise en cause dépose une défense");
        }
        defenses.add(new Defense(equipeId, auteurId, texte, maintenant));
    }

    public void instruire() {
        exiger(StatutDossier.DEPOSE);
        statut = StatutDossier.INSTRUIT;
    }

    /**
     * An upheld claim needs one of the effects of its type; a refused claim has none, and the club may appeal once.
     * ponytail: the club that loses an upheld claim cannot appeal, because the effect is applied at once;
     * allowing it means undoing that effect.
     */
    public void decider(Verdict verdict, EffetDecide effet, String motifDecision, String decideurId, MatchJoue match,
                        Instant limiteAppel, Instant maintenant) {
        exiger(StatutDossier.INSTRUIT);
        if (verdict == Verdict.FONDEE && !type.effets().contains(effet.type())) {
            throw new RegleMetierException("Effets possibles pour " + type + " : " + type.effets());
        }
        if (verdict != Verdict.FONDEE && effet.type() != TypeEffet.AUCUN) {
            throw new RegleMetierException("Une réclamation refusée n'a pas d'effet");
        }
        if (effet.equipeId() != null && !match.equipes().contains(effet.equipeId())) {
            throw new RegleMetierException("L'équipe sanctionnée n'a pas joué ce match");
        }
        if (effet.type() == TypeEffet.FORFAIT && effet.equipeId().equals(equipeDeposanteId)) {
            throw new RegleMetierException("Le forfait vise l'équipe adverse du déposant");
        }
        decisions.add(new Decision(instance, verdict, effet.type(), effet.equipeId(), effet.personneId(),
                effet.matchsSuspension(), motifDecision, decideurId, maintenant));
        boolean definitive = verdict == Verdict.FONDEE || instance == 2 || equipeDeposanteId == null;
        statut = definitive ? StatutDossier.CLOS : StatutDossier.DECIDE;
        appelLimite = definitive ? null : limiteAppel;
        record(new DecisionRendue(id, matchId, competitionId, type.name(), instance, verdict.name(),
                effet.type().name(), definitive, cible.type().name(), cible.id(), equipeDeposanteId,
                effet.equipeId(), effet.personneId(), effet.matchsSuspension(), motifDecision, maintenant));
        if (effet.type() == TypeEffet.ANNULER_SANCTION) {
            record(new SanctionAnnuleeParDecision(id, matchId, competitionId, cible.id(), motifDecision, maintenant));
        }
    }

    /** The club whose claim was refused asks for a second and last instance. */
    public void faireAppel(UUID equipeId, Instant maintenant) {
        exiger(StatutDossier.DECIDE);
        if (!equipeId.equals(equipeDeposanteId)) {
            throw new RegleMetierException("Seul le club déposant peut faire appel");
        }
        if (!maintenant.isBefore(appelLimite)) {
            throw new RegleMetierException("Le délai d'appel est expiré depuis le " + appelLimite);
        }
        instance = 2;
        statut = StatutDossier.DEPOSE;
        appelLimite = null;
        publierDepot(maintenant);
    }

    /** No appeal in time: the decision is final. */
    public void cloreSansAppel(Instant maintenant) {
        exiger(StatutDossier.DECIDE);
        if (maintenant.isBefore(appelLimite)) throw new EtatInvalideException("Le délai d'appel court encore");
        statut = StatutDossier.CLOS;
    }

    private void exiger(StatutDossier attendu) {
        if (statut != attendu) {
            throw new EtatInvalideException("Le dossier est " + statut + ", il doit être " + attendu);
        }
    }

    private void publierDepot(Instant maintenant) {
        record(new ReclamationDeposee(id, matchId, competitionId, type.name(), instance, roleDeposant.name(),
                equipeDeposanteId, cible.type().name(), cible.id(), maintenant));
    }

    public UUID getId() { return id; }
    public UUID getMatchId() { return matchId; }
    public TypeDossier getType() { return type; }
    public StatutDossier getStatut() { return statut; }
    public int getInstance() { return instance; }
    public String getDeposantId() { return deposantId; }
    public RoleDeposant getRoleDeposant() { return roleDeposant; }
    public UUID getEquipeDeposanteId() { return equipeDeposanteId; }
    public CibleContestee getCible() { return cible; }
    public String getMotif() { return motif; }
    public Instant getDeposeLe() { return deposeLe; }
    public Instant getAppelLimite() { return appelLimite; }
    public List<Defense> getDefenses() { return List.copyOf(defenses); }
    public List<Decision> getDecisions() { return List.copyOf(decisions); }
}
