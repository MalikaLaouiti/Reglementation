package com.reglementation.arbitrage.api;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.reglementation.arbitrage.application.ArbitrerMatch;
import com.reglementation.arbitrage.application.CloturerMatch;
import com.reglementation.arbitrage.application.PreparerMatch;
import com.reglementation.arbitrage.domain.feuille.FeuilleDeMatch;
import com.reglementation.arbitrage.domain.feuille.StatutFeuille;
import com.reglementation.arbitrage.domain.regles.VersionReglementRef;
import com.reglementation.arbitrage.domain.reserve.TypeReserve;
import com.reglementation.arbitrage.domain.score.TypeBut;
import com.reglementation.arbitrage.domain.video.DecisionRevision;
import com.reglementation.arbitrage.domain.video.TypeRevision;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** The match sheet API (README section K). Roles here; assignment and team ownership in the use cases. */
@RestController
@RequestMapping("/feuilles")
class FeuilleDeMatchController {

    record OuvrirFeuilleRequest(@NotNull UUID matchId, @NotNull UUID competitionId, @NotNull UUID equipeDomicileId,
                                @NotNull UUID equipeExterieurId, @NotNull UUID reglementId,
                                @Positive int versionReglement) {
    }

    record CompositionRequest(@NotEmpty List<UUID> titulaires, List<UUID> remplacants, List<UUID> officiels,
                              @NotNull UUID capitaineId) {
    }

    record FauteRequest(@NotNull UUID equipeId, @NotNull UUID auteurId, @Min(0) int minute,
                        @NotBlank String codeDecision, boolean avantage, String description) {
    }

    record SanctionRequest(@NotNull UUID equipeId, @NotNull UUID personneId, @NotBlank String codeSanction,
                           UUID fauteId, @Min(0) int minute, String motif) {
    }

    record RemplacementRequest(@NotNull UUID equipeId, @NotNull UUID sortantId, @NotNull UUID entrantId,
                               @Min(0) int minute) {
    }

    record InterruptionRequest(@Min(0) int minute, @NotBlank String motif, @Min(0) int dureeSecondes) {
    }

    record TempsAdditionnelRequest(@Min(0) int minutes) {
    }

    record ButRequest(@NotNull UUID equipeCrediteeId, @NotNull UUID buteurId, @Min(0) int minute,
                      @NotNull TypeBut typeBut) {
    }

    record AnnulationButRequest(@NotBlank String motif) {
    }

    record TirAuButRequest(@NotNull UUID equipeId, @NotNull UUID tireurId, boolean reussi) {
    }

    record ArretRequest(@NotBlank String motif, UUID equipeEnCauseId) {
    }

    record ReserveRequest(@NotNull TypeReserve type, @NotNull UUID capitaineId, @NotBlank String texte, Integer minute) {
    }

    record RevisionRequest(@NotNull TypeRevision type, UUID cibleId, @Min(0) int minute) {
    }

    record DecisionRevisionRequest(@NotNull DecisionRevision decision) {
    }

    record ClotureRequest(@NotNull UUID capitaineDomicileId, @NotNull UUID capitaineExterieurId) {
    }

    record RapportRequest(@NotBlank String texte) {
    }

    record FeuilleResponse(UUID id, UUID matchId, UUID competitionId, UUID equipeDomicileId, UUID equipeExterieurId,
                           String arbitreId, UUID reglementId, int versionReglement, String statut, String phase,
                           int periodeCourante, String motifFin, Instant coupEnvoiA, int scoreDomicile,
                           int scoreExterieur, int tirsAuButDomicile, int tirsAuButExterieur) {
        static FeuilleResponse from(FeuilleDeMatch f) {
            return new FeuilleResponse(f.getId(), f.getMatchId(), f.getCompetitionId(), f.getEquipeDomicileId(),
                    f.getEquipeExterieurId(), f.getArbitreId(), f.getVersionReglement().reglementId(),
                    f.getVersionReglement().numero(), f.getStatut().name(),
                    f.getPhase() == null ? null : f.getPhase().name(), f.getPeriodeCourante(),
                    f.getMotifFin() == null ? null : f.getMotifFin().name(), f.getCoupEnvoiA(),
                    f.scoreDomicile(), f.scoreExterieur(), f.tirsAuButReussis(f.getEquipeDomicileId()),
                    f.tirsAuButReussis(f.getEquipeExterieurId()));
        }
    }

    record InscriptionResponse(UUID equipeId, UUID personneId, String role, boolean capitaine, boolean surTerrain,
                               boolean exclu, String nom, Integer numero, String nomEquipe) {
        static InscriptionResponse from(PreparerMatch.Inscrit inscrit) {
            var i = inscrit.inscription();
            return new InscriptionResponse(i.getEquipeId(), i.getPersonneId(), i.getRole().name(), i.isCapitaine(),
                    i.isSurTerrain(), i.isExclu(), inscrit.nom(), inscrit.numero(), inscrit.nomEquipe());
        }
    }

    private final PreparerMatch preparer;
    private final ArbitrerMatch arbitrer;
    private final CloturerMatch cloturer;

    FeuilleDeMatchController(PreparerMatch preparer, ArbitrerMatch arbitrer, CloturerMatch cloturer) {
        this.preparer = preparer;
        this.arbitrer = arbitrer;
        this.cloturer = cloturer;
    }

    // ---------------------------------------------------------------- before the match

    @PostMapping
    @PreAuthorize("hasRole('ARBITRE')")
    ResponseEntity<FeuilleResponse> ouvrir(@Valid @RequestBody OuvrirFeuilleRequest req, @AuthenticationPrincipal Jwt jwt) {
        var feuille = preparer.ouvrir(new PreparerMatch.Ouverture(req.matchId(), req.competitionId(),
                req.equipeDomicileId(), req.equipeExterieurId(),
                new VersionReglementRef(req.reglementId(), req.versionReglement()), jwt.getSubject()));
        return ResponseEntity.created(URI.create("/feuilles/" + feuille.getId())).body(FeuilleResponse.from(feuille));
    }

    @PutMapping("/{id}/compositions/{equipeId}")
    @PreAuthorize("hasRole('ENTRAINEUR')")
    ResponseEntity<Void> deposerComposition(@PathVariable UUID id, @PathVariable UUID equipeId,
                                            @Valid @RequestBody CompositionRequest req, @AuthenticationPrincipal Jwt jwt) {
        preparer.deposerComposition(id, jwt.getSubject(), new PreparerMatch.Composition(equipeId, req.titulaires(),
                orEmpty(req.remplacants()), orEmpty(req.officiels()), req.capitaineId()));
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/coup-envoi")
    @PreAuthorize("hasRole('ARBITRE')")
    FeuilleResponse coupEnvoi(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return FeuilleResponse.from(preparer.donnerCoupEnvoi(id, jwt.getSubject()));
    }

    // ---------------------------------------------------------------- during the match

    @PostMapping("/{id}/fautes")
    @PreAuthorize("hasRole('ARBITRE')")
    ResponseEntity<Map<String, UUID>> faute(@PathVariable UUID id, @Valid @RequestBody FauteRequest req,
                                            @AuthenticationPrincipal Jwt jwt) {
        var fauteId = arbitrer.signalerFaute(id, jwt.getSubject(), req.equipeId(), req.auteurId(), req.minute(),
                req.codeDecision(), req.avantage(), req.description());
        return ResponseEntity.status(201).body(Map.of("fauteId", fauteId));
    }

    @PostMapping("/{id}/sanctions")
    @PreAuthorize("hasRole('ARBITRE')")
    ResponseEntity<Map<String, UUID>> sanction(@PathVariable UUID id, @Valid @RequestBody SanctionRequest req,
                                               @AuthenticationPrincipal Jwt jwt) {
        var sanctionId = arbitrer.appliquerSanction(id, jwt.getSubject(), req.equipeId(), req.personneId(),
                req.codeSanction(), req.fauteId(), req.minute(), req.motif());
        return ResponseEntity.status(201).body(Map.of("sanctionId", sanctionId));
    }

    @PostMapping("/{id}/remplacements")
    @PreAuthorize("hasRole('ARBITRE')")
    ResponseEntity<Void> remplacement(@PathVariable UUID id, @Valid @RequestBody RemplacementRequest req,
                                      @AuthenticationPrincipal Jwt jwt) {
        arbitrer.remplacer(id, jwt.getSubject(), req.equipeId(), req.sortantId(), req.entrantId(), req.minute());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/interruptions")
    @PreAuthorize("hasRole('ARBITRE')")
    ResponseEntity<Void> interruption(@PathVariable UUID id, @Valid @RequestBody InterruptionRequest req,
                                      @AuthenticationPrincipal Jwt jwt) {
        arbitrer.signalerInterruption(id, jwt.getSubject(), req.minute(), req.motif(), req.dureeSecondes());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/temps-additionnel")
    @PreAuthorize("hasRole('ARBITRE')")
    ResponseEntity<Void> tempsAdditionnel(@PathVariable UUID id, @Valid @RequestBody TempsAdditionnelRequest req,
                                          @AuthenticationPrincipal Jwt jwt) {
        arbitrer.annoncerTempsAdditionnel(id, jwt.getSubject(), req.minutes());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/fin-periode")
    @PreAuthorize("hasRole('ARBITRE')")
    FeuilleResponse finPeriode(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return FeuilleResponse.from(arbitrer.terminerPeriode(id, jwt.getSubject()));
    }

    @PostMapping("/{id}/buts")
    @PreAuthorize("hasRole('ARBITRE')")
    ResponseEntity<Map<String, UUID>> but(@PathVariable UUID id, @Valid @RequestBody ButRequest req,
                                          @AuthenticationPrincipal Jwt jwt) {
        var butId = arbitrer.enregistrerBut(id, jwt.getSubject(), req.equipeCrediteeId(), req.buteurId(),
                req.minute(), req.typeBut());
        return ResponseEntity.status(201).body(Map.of("butId", butId));
    }

    @PostMapping("/{id}/buts/{butId}/annulation")
    @PreAuthorize("hasRole('ARBITRE')")
    ResponseEntity<Void> annulationBut(@PathVariable UUID id, @PathVariable UUID butId,
                                       @Valid @RequestBody AnnulationButRequest req, @AuthenticationPrincipal Jwt jwt) {
        arbitrer.annulerBut(id, jwt.getSubject(), butId, req.motif());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/tirs-au-but")
    @PreAuthorize("hasRole('ARBITRE')")
    FeuilleResponse tirAuBut(@PathVariable UUID id, @Valid @RequestBody TirAuButRequest req,
                             @AuthenticationPrincipal Jwt jwt) {
        return FeuilleResponse.from(arbitrer.tirerAuBut(id, jwt.getSubject(), req.equipeId(), req.tireurId(),
                req.reussi()));
    }

    @PostMapping("/{id}/arret")
    @PreAuthorize("hasRole('ARBITRE')")
    FeuilleResponse arret(@PathVariable UUID id, @Valid @RequestBody ArretRequest req, @AuthenticationPrincipal Jwt jwt) {
        return FeuilleResponse.from(arbitrer.arreter(id, jwt.getSubject(), req.motif(), req.equipeEnCauseId()));
    }

    @PostMapping("/{id}/reserves")
    @PreAuthorize("hasRole('ARBITRE')")
    ResponseEntity<Map<String, UUID>> reserve(@PathVariable UUID id, @Valid @RequestBody ReserveRequest req,
                                              @AuthenticationPrincipal Jwt jwt) {
        var reserveId = arbitrer.formulerReserve(id, jwt.getSubject(), req.type(), req.capitaineId(), req.texte(),
                req.minute());
        return ResponseEntity.status(201).body(Map.of("reserveId", reserveId));
    }

    @PostMapping("/{id}/revisions-video")
    @PreAuthorize("hasRole('ARBITRE')")
    ResponseEntity<Map<String, UUID>> revision(@PathVariable UUID id, @Valid @RequestBody RevisionRequest req,
                                               @AuthenticationPrincipal Jwt jwt) {
        var revisionId = arbitrer.demanderRevisionVideo(id, jwt.getSubject(), req.type(), req.cibleId(), req.minute());
        return ResponseEntity.status(201).body(Map.of("revisionId", revisionId));
    }

    @PostMapping("/{id}/revisions-video/{revisionId}/decision")
    @PreAuthorize("hasRole('ARBITRE')")
    ResponseEntity<Void> decisionRevision(@PathVariable UUID id, @PathVariable UUID revisionId,
                                          @Valid @RequestBody DecisionRevisionRequest req, @AuthenticationPrincipal Jwt jwt) {
        arbitrer.deciderApresRevision(id, jwt.getSubject(), revisionId, req.decision());
        return ResponseEntity.noContent().build();
    }

    // ---------------------------------------------------------------- after the match

    @PostMapping("/{id}/cloture")
    @PreAuthorize("hasRole('ARBITRE')")
    FeuilleResponse cloture(@PathVariable UUID id, @Valid @RequestBody ClotureRequest req, @AuthenticationPrincipal Jwt jwt) {
        return FeuilleResponse.from(cloturer.cloturer(id, jwt.getSubject(), req.capitaineDomicileId(),
                req.capitaineExterieurId()));
    }

    @PostMapping("/{id}/rapport")
    @PreAuthorize("hasRole('ARBITRE')")
    ResponseEntity<Void> rapport(@PathVariable UUID id, @Valid @RequestBody RapportRequest req,
                                 @AuthenticationPrincipal Jwt jwt) {
        cloturer.deposerRapport(id, jwt.getSubject(), req.texte());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}")
    FeuilleResponse consulter(@PathVariable UUID id) {
        return FeuilleResponse.from(preparer.consulter(id));
    }

    /** Open to every authenticated role, like one sheet. Latest first, 50 at most. */
    @GetMapping
    List<FeuilleResponse> lister(@RequestParam StatutFeuille statut) {
        return preparer.lister(statut).stream().map(FeuilleResponse::from).toList();
    }

    @GetMapping("/{id}/inscriptions")
    List<InscriptionResponse> inscriptions(@PathVariable UUID id) {
        return preparer.inscriptions(id).stream().map(InscriptionResponse::from).toList();
    }

    /** Goals, cards and substitutions of the match, by minute. */
    @GetMapping("/{id}/faits")
    List<PreparerMatch.Fait> faits(@PathVariable UUID id) {
        return preparer.faits(id);
    }

    private static List<UUID> orEmpty(List<UUID> l) {
        return l == null ? List.of() : l;
    }
}
