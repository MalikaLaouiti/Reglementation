package com.reglementation.discipline.api;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.reglementation.discipline.application.AnalyserDossier;
import com.reglementation.discipline.application.DeposerDossier;
import com.reglementation.discipline.application.JugerDossier;
import com.reglementation.discipline.domain.analyse.Analyse;
import com.reglementation.discipline.domain.commun.AccesRefuseException;
import com.reglementation.discipline.domain.dossier.CibleContestee;
import com.reglementation.discipline.domain.dossier.Decision;
import com.reglementation.discipline.domain.dossier.Defense;
import com.reglementation.discipline.domain.dossier.Deposant;
import com.reglementation.discipline.domain.dossier.DossierDeReclamation;
import com.reglementation.discipline.domain.dossier.EffetDecide;
import com.reglementation.discipline.domain.dossier.RoleDeposant;
import com.reglementation.discipline.domain.dossier.StatutDossier;
import com.reglementation.discipline.domain.dossier.TypeCible;
import com.reglementation.discipline.domain.dossier.TypeEffet;
import com.reglementation.discipline.domain.dossier.Verdict;
import com.reglementation.discipline.domain.port.JournalDossier;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@RestController
@RequestMapping("/dossiers")
class DossierController {

    private static final String CLUB = "hasAnyRole('JOUEUR', 'CAPITAINE', 'ENTRAINEUR')";
    private static final String COMMISSION = "hasRole('ADMINISTRATION')";

    record CibleRequest(@NotNull TypeCible type, @NotNull UUID id) {
    }

    record DepotRequest(@NotNull UUID matchId, @NotNull RoleDeposant role, @NotNull UUID equipeId,
                        @NotNull @Valid CibleRequest cible, @NotBlank @Size(max = 5000) String motif) {
    }

    record TexteClubRequest(@NotNull RoleDeposant role, @NotNull UUID equipeId,
                            @NotBlank @Size(max = 5000) String texte) {
    }

    record InstructionRequest(@NotBlank @Size(max = 5000) String note) {
    }

    record DecisionRequest(@NotNull Verdict verdict, TypeEffet effet, UUID equipeId, UUID personneId,
                           Integer matchsSuspension, @NotBlank @Size(max = 5000) String motif) {
    }

    record DossierResponse(UUID id, UUID matchId, String type, String statut, int instance, String roleDeposant,
                           UUID equipeDeposanteId, CibleContestee cible, String motif, Instant deposeLe,
                           Instant appelLimite, List<Defense> defenses, List<Decision> decisions) {
        static DossierResponse from(DossierDeReclamation d) {
            return new DossierResponse(d.getId(), d.getMatchId(), d.getType().name(), d.getStatut().name(),
                    d.getInstance(), d.getRoleDeposant().name(), d.getEquipeDeposanteId(), d.getCible(), d.getMotif(),
                    d.getDeposeLe(), d.getAppelLimite(), d.getDefenses(), d.getDecisions());
        }
    }

    private final DeposerDossier deposer;
    private final JugerDossier juger;
    private final AnalyserDossier analyser;

    DossierController(DeposerDossier deposer, JugerDossier juger, AnalyserDossier analyser) {
        this.deposer = deposer;
        this.juger = juger;
        this.analyser = analyser;
    }

    @PostMapping
    @PreAuthorize(CLUB)
    ResponseEntity<DossierResponse> deposer(@Valid @RequestBody DepotRequest req, @AuthenticationPrincipal Jwt jwt) {
        var dossier = deposer.deposer(deposant(req.role(), req.equipeId(), jwt), req.matchId(),
                new CibleContestee(req.cible().type(), req.cible().id()), req.motif());
        return ResponseEntity.created(URI.create("/dossiers/" + dossier.getId())).body(DossierResponse.from(dossier));
    }

    @PostMapping("/{id}/defenses")
    @PreAuthorize(CLUB)
    DossierResponse defendre(@PathVariable UUID id, @Valid @RequestBody TexteClubRequest req,
                             @AuthenticationPrincipal Jwt jwt) {
        return DossierResponse.from(deposer.defendre(id, deposant(req.role(), req.equipeId(), jwt), req.texte()));
    }

    @PostMapping("/{id}/appel")
    @PreAuthorize(CLUB)
    DossierResponse faireAppel(@PathVariable UUID id, @Valid @RequestBody TexteClubRequest req,
                               @AuthenticationPrincipal Jwt jwt) {
        return DossierResponse.from(deposer.faireAppel(id, deposant(req.role(), req.equipeId(), jwt), req.texte()));
    }

    @GetMapping("/{id}")
    DossierResponse consulter(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return DossierResponse.from(deposer.consulter(id, jwt.getSubject(), aLeRole("ADMINISTRATION")));
    }

    @GetMapping
    @PreAuthorize(COMMISSION)
    List<DossierResponse> lister(@RequestParam StatutDossier statut) {
        return juger.lister(statut).stream().map(DossierResponse::from).toList();
    }

    /** An opinion only: the dossier does not change, the committee decides. */
    @PostMapping("/{id}/analyse")
    @PreAuthorize(COMMISSION)
    Analyse analyser(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return analyser.analyser(id, jwt.getSubject());
    }

    @PostMapping("/{id}/instruction")
    @PreAuthorize(COMMISSION)
    DossierResponse instruire(@PathVariable UUID id, @Valid @RequestBody InstructionRequest req,
                              @AuthenticationPrincipal Jwt jwt) {
        return DossierResponse.from(juger.instruire(id, jwt.getSubject(), req.note()));
    }

    @PostMapping("/{id}/decision")
    @PreAuthorize(COMMISSION)
    DossierResponse decider(@PathVariable UUID id, @Valid @RequestBody DecisionRequest req,
                            @AuthenticationPrincipal Jwt jwt) {
        var effet = new EffetDecide(req.effet() == null ? TypeEffet.AUCUN : req.effet(), req.equipeId(),
                req.personneId(), req.matchsSuspension());
        return DossierResponse.from(juger.decider(id, req.verdict(), effet, req.motif(), jwt.getSubject()));
    }

    @GetMapping("/{id}/journal")
    @PreAuthorize(COMMISSION)
    List<JournalDossier.Ligne> journal(@PathVariable UUID id) {
        return juger.journal(id);
    }

    /** The body says in which role the user acts; the token must hold that role. */
    private static Deposant deposant(RoleDeposant role, UUID equipeId, Jwt jwt) {
        if (!aLeRole(role.name())) throw new AccesRefuseException("Vous n'avez pas le rôle " + role);
        return new Deposant(jwt.getSubject(), role, equipeId);
    }

    private static boolean aLeRole(String role) {
        return SecurityContextHolder.getContext().getAuthentication().getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_" + role));
    }
}
