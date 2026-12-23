package com.reglementation.reglement.api;

import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.reglementation.reglement.application.GererReglement;
import com.reglementation.reglement.domain.contenu.ContenuReglement;
import com.reglementation.reglement.domain.reglement.Reglement;
import com.reglementation.reglement.domain.reglement.VersionReglement;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

@RestController
@RequestMapping("/reglements")
class ReglementController {

    record CreerReglementRequest(@NotBlank String nom, @NotBlank String sport) {
    }

    record VersionRequest(@NotNull LocalDate dateEffet, @NotNull @Valid ContenuReglement contenu) {
    }

    record VersionResponse(UUID reglementId, int numero, String statut, LocalDate dateEffet, Instant publieeLe,
                           ContenuReglement contenu) {
        static VersionResponse from(UUID reglementId, VersionReglement v) {
            return new VersionResponse(reglementId, v.getNumero(), v.getStatut().name(), v.getDateEffet(),
                    v.getPublieeLe(), v.getContenu());
        }
    }

    record ReglementResponse(UUID id, String nom, String sport, List<VersionResume> versions) {
        record VersionResume(int numero, String statut, LocalDate dateEffet) {
        }

        static ReglementResponse from(Reglement r) {
            return new ReglementResponse(r.getId(), r.getNom(), r.getSport(), r.getVersions().stream()
                    .map(v -> new VersionResume(v.getNumero(), v.getStatut().name(), v.getDateEffet())).toList());
        }
    }

    private final GererReglement gerer;

    ReglementController(GererReglement gerer) {
        this.gerer = gerer;
    }

    @PostMapping
    @PreAuthorize("hasRole('AUTEUR_REGLEMENT')")
    ResponseEntity<ReglementResponse> creer(@Valid @RequestBody CreerReglementRequest req) {
        var r = gerer.creer(req.nom(), req.sport());
        return ResponseEntity.created(URI.create("/reglements/" + r.getId())).body(ReglementResponse.from(r));
    }

    @PostMapping("/{id}/versions")
    @PreAuthorize("hasRole('AUTEUR_REGLEMENT')")
    ResponseEntity<VersionResponse> creerBrouillon(@PathVariable UUID id, @Valid @RequestBody VersionRequest req) {
        int numero = gerer.creerBrouillon(id, req.dateEffet(), req.contenu());
        return ResponseEntity.created(URI.create("/reglements/" + id + "/versions/" + numero))
                .body(VersionResponse.from(id, gerer.consulter(id).version(numero)));
    }

    @PutMapping("/{id}/versions/{numero}")
    @PreAuthorize("hasRole('AUTEUR_REGLEMENT')")
    VersionResponse modifierBrouillon(@PathVariable UUID id, @PathVariable int numero,
                                      @Valid @RequestBody VersionRequest req) {
        gerer.modifierBrouillon(id, numero, req.dateEffet(), req.contenu());
        return VersionResponse.from(id, gerer.consulter(id).version(numero));
    }

    @PostMapping("/{id}/versions/{numero}/publication")
    @PreAuthorize("hasRole('AUTEUR_REGLEMENT')")
    VersionResponse publier(@PathVariable UUID id, @PathVariable int numero) {
        gerer.publier(id, numero);
        return VersionResponse.from(id, gerer.consulter(id).version(numero));
    }

    /** Open to every authenticated role: referees, coaches and the administration read the rules. */
    @GetMapping("/{id}")
    ReglementResponse consulter(@PathVariable UUID id) {
        return ReglementResponse.from(gerer.consulter(id));
    }

    @GetMapping("/{id}/versions/{numero}")
    VersionResponse version(@PathVariable UUID id, @PathVariable int numero) {
        return VersionResponse.from(id, gerer.consulter(id).version(numero));
    }
}
