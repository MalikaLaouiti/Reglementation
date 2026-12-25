package com.reglementation.arbitrage.domain.effectif;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import com.reglementation.arbitrage.domain.commun.RegleMetierException;
import com.reglementation.arbitrage.domain.regles.ReglesDuMatch;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Embeddable;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;

/**
 * The team sheets of both teams and who is on the pitch now (Law 3).
 * Part of the FeuilleDeMatch aggregate: only the root changes it.
 */
@Embeddable
public class Effectifs {

    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "feuille_id", nullable = false)
    private List<Inscription> inscriptions = new ArrayList<>();
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "feuille_id", nullable = false)
    private List<Remplacement> remplacements = new ArrayList<>();

    /** Filing again replaces the team's previous sheet. */
    public void deposer(UUID equipeId, List<UUID> titulaires, List<UUID> remplacants, List<UUID> officiels,
                        UUID capitaineId, ReglesDuMatch regles) {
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
    }

    /** Within the maximum, a sent-off player is never replaced, a replaced player returns only if allowed. */
    public void remplacer(UUID equipeId, UUID sortantId, UUID entrantId, int minute, ReglesDuMatch regles) {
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
    }

    public void exclure(UUID equipeId, UUID personneId) {
        inscrit(equipeId, personneId).exclure();
    }

    /** A sending-off overturned on review: the person is back where they were. */
    public void reintegrer(UUID equipeId, UUID personneId, boolean etaitSurTerrain) {
        inscrit(equipeId, personneId).reintegrer(etaitSurTerrain);
    }

    /**
     * Whether this person is on the pitch. Refuses a person who is not on the team sheet, or who was sent off:
     * a sent-off person can receive no new fact.
     */
    public boolean actifSurTerrain(UUID equipeId, UUID personneId) {
        return inscritActif(equipeId, personneId).isSurTerrain();
    }

    public long joueursSurTerrain(UUID equipeId) {
        return inscriptions.stream().filter(i -> i.getEquipeId().equals(equipeId) && i.isSurTerrain()).count();
    }

    /** Empty until the team files its sheet. */
    public Optional<UUID> capitaineDe(UUID equipeId) {
        return inscriptions.stream().filter(i -> i.getEquipeId().equals(equipeId) && i.isCapitaine())
                .map(Inscription::getPersonneId).findFirst();
    }

    /** The team of this captain; empty for anyone else. */
    public Optional<UUID> equipeDuCapitaine(UUID personneId) {
        return inscriptions.stream().filter(i -> i.isCapitaine() && i.getPersonneId().equals(personneId))
                .map(Inscription::getEquipeId).findFirst();
    }

    public List<Remplacement> remplacements() {
        return List.copyOf(remplacements);
    }

    public List<Inscription> inscriptions() {
        return List.copyOf(inscriptions);
    }

    private Inscription inscrit(UUID equipeId, UUID personneId) {
        return inscriptions.stream()
                .filter(i -> i.getEquipeId().equals(equipeId) && i.getPersonneId().equals(personneId)).findFirst()
                .orElseThrow(() -> new RegleMetierException("Cette personne ne figure pas sur la feuille de cette équipe"));
    }

    private Inscription inscritActif(UUID equipeId, UUID personneId) {
        var inscrit = inscrit(equipeId, personneId);
        if (inscrit.isExclu()) {
            throw new RegleMetierException("Cette personne a été exclue du match");
        }
        return inscrit;
    }
}
