package com.reglementation.discipline.infrastructure.messaging;

import java.util.UUID;

import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.reglementation.discipline.application.DeposerDossier;
import com.reglementation.discipline.application.GererSuspensions;
import com.reglementation.discipline.domain.match.MatchJoue;
import com.reglementation.discipline.domain.match.ReserveDeMatch;
import com.reglementation.discipline.domain.match.SanctionDeMatch;
import com.reglementation.discipline.domain.regles.VersionReglementRef;

/** Match facts from arbitrage-service. One match's events arrive in order (key matchId). */
@Component
public class ArbitrageEventsListener {

    record MatchDemarreV1(UUID matchId, UUID competitionId, UUID equipeDomicileId, UUID equipeExterieurId,
                          UUID reglementId, int versionReglement) {
    }

    record SanctionAppliqueeV1(UUID matchId, UUID competitionId, UUID sanctionId, UUID equipeId, UUID personneId,
                               String codeSanction, Integer minute, String motif) {
    }

    record SanctionAnnuleeV1(UUID sanctionId, String motif) {
    }

    record FeuilleDeMatchClotureeV1(UUID matchId, String motifFin) {
    }

    record ReserveFormuleeV1(UUID matchId, UUID reserveId, String typeReserve, UUID equipeId) {
    }

    record RapportDeMatchDeposeV1(UUID matchId, String texte) {
    }

    private final ObjectMapper json;
    private final TraitementIdempotent idempotent;
    private final GererSuspensions suspensions;
    private final DeposerDossier dossiers;

    ArbitrageEventsListener(ObjectMapper json, TraitementIdempotent idempotent, GererSuspensions suspensions,
                            DeposerDossier dossiers) {
        this.json = json;
        this.idempotent = idempotent;
        this.suspensions = suspensions;
        this.dossiers = dossiers;
    }

    @KafkaListener(topics = "${app.kafka.arbitrage-topic}")
    @Transactional
    public void on(String message) throws JsonProcessingException {
        var env = json.readValue(message, Envelope.class);
        idempotent.traiter("discipline.arbitrage-events", env, () -> {
            switch (env.type()) {
                case "MatchDemarre" -> {
                    var p = json.treeToValue(env.payload(), MatchDemarreV1.class);
                    suspensions.matchDemarre(new MatchJoue(p.matchId(), p.competitionId(), p.equipeDomicileId(),
                            p.equipeExterieurId(), new VersionReglementRef(p.reglementId(), p.versionReglement()),
                            env.occurredAt(), null));
                }
                case "SanctionAppliquee" -> {
                    var p = json.treeToValue(env.payload(), SanctionAppliqueeV1.class);
                    suspensions.sanctionAppliquee(new SanctionDeMatch(p.sanctionId(), p.matchId(), p.competitionId(),
                            p.equipeId(), p.personneId(), p.codeSanction(), p.minute(), p.motif()), env.occurredAt());
                }
                case "SanctionAnnulee" -> {
                    var p = json.treeToValue(env.payload(), SanctionAnnuleeV1.class);
                    suspensions.sanctionAnnulee(p.sanctionId(), p.motif(), env.occurredAt());
                }
                case "FeuilleDeMatchCloturee" -> {
                    var p = json.treeToValue(env.payload(), FeuilleDeMatchClotureeV1.class);
                    suspensions.feuilleCloturee(p.matchId(), "NORMALE".equals(p.motifFin()), env.occurredAt());
                }
                case "ReserveFormulee" -> {
                    var p = json.treeToValue(env.payload(), ReserveFormuleeV1.class);
                    suspensions.reserveFormulee(new ReserveDeMatch(p.reserveId(), p.matchId(), p.equipeId(),
                            "TECHNIQUE".equals(p.typeReserve())));
                }
                case "RapportDeMatchDepose" -> {
                    var p = json.treeToValue(env.payload(), RapportDeMatchDeposeV1.class);
                    dossiers.ouvrirSurRapport(p.matchId(), env.actorId(), p.texte(), env.occurredAt());
                }
                default -> { } // not used here
            }
        });
    }
}
