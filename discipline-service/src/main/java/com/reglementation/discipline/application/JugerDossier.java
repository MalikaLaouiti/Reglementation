package com.reglementation.discipline.application;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.reglementation.discipline.domain.commun.IntrouvableException;
import com.reglementation.discipline.domain.dossier.DossierDeReclamation;
import com.reglementation.discipline.domain.dossier.EffetDecide;
import com.reglementation.discipline.domain.dossier.StatutDossier;
import com.reglementation.discipline.domain.dossier.Verdict;
import com.reglementation.discipline.domain.port.DossierRepository;
import com.reglementation.discipline.domain.port.EventPublisher;
import com.reglementation.discipline.domain.port.FaitsDeMatch;
import com.reglementation.discipline.domain.port.JournalDossier;
import com.reglementation.discipline.domain.port.ReglesLocales;

/** What the disciplinary committee does: investigate, decide, and close when nobody appeals. */
@Service
public class JugerDossier {

    private final DossierRepository dossiers;
    private final FaitsDeMatch faits;
    private final ReglesLocales regles;
    private final GererSuspensions suspensions;
    private final JournalDossier journal;
    private final EventPublisher events;
    private final Clock clock;

    public JugerDossier(DossierRepository dossiers, FaitsDeMatch faits, ReglesLocales regles,
                        GererSuspensions suspensions, JournalDossier journal, EventPublisher events, Clock clock) {
        this.dossiers = dossiers;
        this.faits = faits;
        this.regles = regles;
        this.suspensions = suspensions;
        this.journal = journal;
        this.events = events;
        this.clock = clock;
    }

    @Transactional
    public DossierDeReclamation instruire(UUID dossierId, String acteurId, String note) {
        var dossier = dossier(dossierId);
        dossier.instruire();
        return enregistrer(dossier, "INSTRUCTION", acteurId, note, clock.instant());
    }

    /**
     * Suspensions belong to this service, so they change in the same transaction as the decision.
     * REJOUER_MATCH and FORFAIT are only announced (DecisionRendue): the score belongs to arbitrage-service.
     */
    @Transactional
    public DossierDeReclamation decider(UUID dossierId, Verdict verdict, EffetDecide effet, String motif,
                                        String decideurId) {
        var dossier = dossier(dossierId);
        var match = faits.match(dossier.getMatchId()).orElseThrow();
        var maintenant = clock.instant();
        var limiteAppel = regles.pour(match.versionReglement()).orElseThrow().delais()
                .finAppel(maintenant, clock.getZone());
        dossier.decider(verdict, effet, motif, decideurId, match, limiteAppel, maintenant);
        enregistrer(dossier, "DECISION", decideurId, verdict + " / " + effet.type() + " : " + motif, maintenant);
        switch (effet.type()) {
            case ANNULER_SANCTION -> suspensions.sanctionAnnulee(dossier.getCible().id(), motif, maintenant);
            case SUSPENDRE -> suspensions.suspendreParDecision(match, effet, maintenant);
            case AUCUN, REJOUER_MATCH, FORFAIT -> { }
        }
        return dossier;
    }

    @Transactional(readOnly = true)
    public List<DossierDeReclamation> lister(StatutDossier statut) {
        return dossiers.findByStatutOrderByDeposeLe(statut);
    }

    @Transactional(readOnly = true)
    public List<JournalDossier.Ligne> journal(UUID dossierId) {
        return journal.lire(dossier(dossierId).getId());
    }

    @Scheduled(cron = "0 0 * * * *")
    @Transactional
    public void cloreSansAppel() {
        var maintenant = clock.instant();
        dossiers.findByStatutAndAppelLimiteLessThanEqual(StatutDossier.DECIDE, maintenant).forEach(d -> {
            d.cloreSansAppel(maintenant);
            enregistrer(d, "CLOTURE", null, "Délai d'appel expiré", maintenant);
        });
    }

    private DossierDeReclamation dossier(UUID id) {
        return dossiers.findById(id).orElseThrow(() -> new IntrouvableException("Dossier inconnu : " + id));
    }

    private DossierDeReclamation enregistrer(DossierDeReclamation dossier, String action, String acteurId,
                                             String detail, Instant le) {
        dossiers.save(dossier);
        journal.ajouter(dossier.getId(), new JournalDossier.Ligne(action, acteurId, detail, le));
        events.publish(dossier.pullEvents());
        return dossier;
    }
}
