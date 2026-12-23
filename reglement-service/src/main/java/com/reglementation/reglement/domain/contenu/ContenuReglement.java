package com.reglementation.reglement.domain.contenu;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Everything a competition decides, frozen in a published version (skill reglementation-football-rules,
 * references/parametres.md). Other services read these values from their copy; they never hard-code them.
 */
public record ContenuReglement(
        StructureMatch structure,
        ModeleScore modeleScore,
        Format format,
        Departage departage,
        List<CodeLibelle> decisionsDeJeu,
        List<CodeLibelle> sanctions,
        int avertissementsPourExclusion,
        List<LigneBareme> bareme,
        CumulAvertissements cumulAvertissements,
        boolean varUtilisee,
        ScoreForfait scoreForfait,
        Delais delais,
        List<Regle> regles) {

    public ContenuReglement {
        // Missing parts are refused when the request is read (400); values are checked at publication (422).
        Objects.requireNonNull(structure, "structure");
        Objects.requireNonNull(modeleScore, "modeleScore");
        Objects.requireNonNull(format, "format");
        Objects.requireNonNull(departage, "departage");
        Objects.requireNonNull(cumulAvertissements, "cumulAvertissements");
        Objects.requireNonNull(scoreForfait, "scoreForfait");
        Objects.requireNonNull(delais, "delais");
        decisionsDeJeu = decisionsDeJeu == null ? List.of() : List.copyOf(decisionsDeJeu);
        sanctions = sanctions == null ? List.of() : List.copyOf(sanctions);
        bareme = bareme == null ? List.of() : List.copyOf(bareme);
        regles = regles == null ? List.of() : List.copyOf(regles);
    }

    public enum ModeleScore { BUTS }

    public enum Format { CHAMPIONNAT, COUPE }

    public enum MethodeDepartage { AUCUNE, PROLONGATION_PUIS_TIRS_AU_BUT, TIRS_AU_BUT }

    public enum Modalite { OBLIGATION, INTERDICTION, AUTORISATION }

    /** Laws 3 and 7: periods, players, substitutions. */
    public record StructureMatch(int nombrePeriodes, int dureePeriodeMinutes, int joueursSurTerrain,
                                 int joueursMinimum, int remplacantsInscritsMax, int remplacementsMax,
                                 boolean retourRemplacementAutorise) {
    }

    /** Law 10: extra time and kicks from the penalty mark, for knockout matches only. */
    public record Departage(MethodeDepartage methode, int nombrePeriodesProlongation,
                            int dureePeriodeProlongationMinutes) {
        public Departage {
            Objects.requireNonNull(methode, "departage.methode");
        }
    }

    public record CodeLibelle(String code, String libelle) {
    }

    /** Sanction scale: a sanction code and the matches of suspension it brings (the total, README G-18). */
    public record LigneBareme(String codeSanction, String motif, int matchsSuspension) {
    }

    /** Cautions accumulated over several matches of the competition. */
    public record CumulAvertissements(int seuil, int matchsSuspension) {
    }

    /** Forfeit score, set by regulation (3-0 under the FIFA Disciplinary Code). */
    public record ScoreForfait(int vainqueur, int perdant) {
    }

    public record Delais(int confirmationReserveJoursOuvres, int reclamationJoursOuvres, int appelJours) {
    }

    /** ponytail: conditions and derogations stay text until the expression language is chosen (README G-20). */
    public record Regle(String id, String article, String libelle, Modalite modalite) {
    }

    /** Consistency with real football, checked before a version can be published. Empty list = valid. */
    public List<String> incoherences() {
        var erreurs = new ArrayList<String>();
        if (structure.nombrePeriodes() < 1 || structure.dureePeriodeMinutes() < 1)
            erreurs.add("Le match doit avoir au moins une période de durée positive");
        if (structure.joueursMinimum() < 1 || structure.joueursMinimum() > structure.joueursSurTerrain())
            erreurs.add("Le minimum de joueurs doit être entre 1 et le nombre de joueurs sur le terrain");
        if (structure.remplacementsMax() > structure.remplacantsInscritsMax())
            erreurs.add("Les remplacements ne peuvent pas dépasser le nombre de remplaçants inscrits");
        if (format == Format.CHAMPIONNAT && departage.methode() != MethodeDepartage.AUCUNE)
            erreurs.add("Un match de championnat peut se terminer par un nul : pas de départage");
        if (format == Format.COUPE && departage.methode() == MethodeDepartage.AUCUNE)
            erreurs.add("Un match à élimination directe doit désigner un vainqueur : départage obligatoire");
        if (departage.methode() == MethodeDepartage.PROLONGATION_PUIS_TIRS_AU_BUT
                && (departage.nombrePeriodesProlongation() < 1 || departage.dureePeriodeProlongationMinutes() < 1))
            erreurs.add("La prolongation doit avoir au moins une période de durée positive");
        if (avertissementsPourExclusion < 1)
            erreurs.add("Le nombre d'avertissements menant à l'exclusion doit être au moins 1");
        Set<String> codesSanction = sanctions.stream().map(CodeLibelle::code).collect(Collectors.toSet());
        bareme.stream().filter(l -> !codesSanction.contains(l.codeSanction())).forEach(l ->
                erreurs.add("Le barème cite une sanction absente du catalogue : " + l.codeSanction()));
        if (bareme.stream().anyMatch(l -> l.matchsSuspension() < 0))
            erreurs.add("Une suspension ne peut pas être négative");
        if (cumulAvertissements.seuil() < 1 || cumulAvertissements.matchsSuspension() < 0)
            erreurs.add("Le cumul d'avertissements doit avoir un seuil d'au moins 1");
        if (scoreForfait.vainqueur() <= scoreForfait.perdant())
            erreurs.add("Le score de forfait doit donner la victoire à l'équipe non fautive");
        if (delais.confirmationReserveJoursOuvres() < 1 || delais.reclamationJoursOuvres() < 1 || delais.appelJours() < 1)
            erreurs.add("Les délais doivent être d'au moins un jour");
        return erreurs;
    }
}
