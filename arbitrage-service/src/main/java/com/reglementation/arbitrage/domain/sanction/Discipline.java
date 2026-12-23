package com.reglementation.arbitrage.domain.sanction;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.reglementation.arbitrage.domain.commun.IntrouvableException;
import com.reglementation.arbitrage.domain.commun.RegleMetierException;
import com.reglementation.arbitrage.domain.regles.ReglesDuMatch;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Embeddable;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;

/**
 * Fouls and sanctions decided by the referee during the match (Law 12). Claims and suspensions belong to
 * discipline-service. Part of the FeuilleDeMatch aggregate: only the root changes it, and applies the effect of
 * a sending-off on the team sheet.
 */
@Embeddable
public class Discipline {

    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "feuille_id", nullable = false)
    private List<Faute> fautes = new ArrayList<>();
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "feuille_id", nullable = false)
    private List<Sanction> sanctions = new ArrayList<>();

    public UUID signalerFaute(UUID equipeId, UUID auteurId, int minute, String codeDecision, boolean avantage,
                              String description, ReglesDuMatch regles) {
        if (!regles.decisionsDeJeu().contains(codeDecision)) {
            throw new RegleMetierException("Décision de jeu absente du règlement : " + codeDecision);
        }
        var faute = new Faute(equipeId, auteurId, minute, codeDecision, avantage, description);
        fautes.add(faute);
        return faute.getId();
    }

    /** The sanction decided, followed by the sending-off that a second caution adds. */
    public List<Sanction> sanctionner(UUID equipeId, UUID personneId, String code, UUID fauteId, int minute,
                                      String motif, boolean surTerrain, ReglesDuMatch regles) {
        if (!regles.sanctions().contains(code)) {
            throw new RegleMetierException("Sanction absente du règlement : " + code);
        }
        if (fauteId != null && fautes.stream().noneMatch(f -> f.getId().equals(fauteId))) {
            throw new IntrouvableException("Faute inconnue sur cette feuille : " + fauteId);
        }
        var prononcees = new ArrayList<Sanction>();
        prononcees.add(new Sanction(equipeId, personneId, code, fauteId, minute, motif, surTerrain));
        if (ReglesDuMatch.AVERTISSEMENT.equals(code)
                && avertissementsActifs(personneId) + 1 >= regles.avertissementsPourExclusion()) {
            prononcees.add(new Sanction(equipeId, personneId, ReglesDuMatch.EXCLUSION, fauteId, minute,
                    "Deuxième avertissement dans le même match", surTerrain));
        }
        sanctions.addAll(prononcees);
        return prononcees;
    }

    public Sanction annuler(UUID sanctionId) {
        var sanction = active(sanctionId)
                .orElseThrow(() -> new IntrouvableException("Sanction active inconnue : " + sanctionId));
        sanction.annuler();
        return sanction;
    }

    public Optional<Sanction> active(UUID sanctionId) {
        return sanctions.stream().filter(s -> !s.isAnnulee() && s.getId().equals(sanctionId)).findFirst();
    }

    public List<Sanction> sanctions() {
        return List.copyOf(sanctions);
    }

    private long avertissementsActifs(UUID personneId) {
        return sanctions.stream().filter(s -> !s.isAnnulee() && s.getPersonneId().equals(personneId)
                && ReglesDuMatch.AVERTISSEMENT.equals(s.getCode())).count();
    }
}
