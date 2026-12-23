package com.reglementation.discipline.api;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.reglementation.discipline.application.GererSuspensions;
import com.reglementation.discipline.domain.suspension.Suspension;

/** Open to every authenticated role: clubs and referees check who may play. */
@RestController
@RequestMapping("/suspensions")
class SuspensionController {

    record SuspensionResponse(UUID id, UUID joueurId, UUID equipeId, UUID competitionId, UUID matchOrigineId,
                              String motif, int matchsPrononces, int matchsRestants, Instant prononceeLe) {
        static SuspensionResponse from(Suspension s) {
            return new SuspensionResponse(s.getId(), s.getPersonneId(), s.getEquipeId(), s.getCompetitionId(),
                    s.getMatchOrigineId(), s.getMotif().name(), s.getMatchsPrononces(), s.matchsRestants(),
                    s.getPrononceeLe());
        }
    }

    private final GererSuspensions suspensions;

    SuspensionController(GererSuspensions suspensions) {
        this.suspensions = suspensions;
    }

    @GetMapping
    List<SuspensionResponse> enCours(@RequestParam UUID joueurId) {
        return suspensions.enCours(joueurId).stream().map(SuspensionResponse::from).toList();
    }
}
