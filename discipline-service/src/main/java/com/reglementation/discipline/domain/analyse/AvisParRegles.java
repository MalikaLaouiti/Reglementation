package com.reglementation.discipline.domain.analyse;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import com.reglementation.discipline.domain.dossier.TypeEffet;
import com.reglementation.discipline.domain.dossier.Verdict;
import com.reglementation.discipline.domain.regles.Article;

/**
 * The opinion given without any AI: simple written rules, always the same answer for the same dossier. It knows
 * whether evidence is mentioned, not whether it is true, so its confidence is always low.
 */
public final class AvisParRegles {

    private static final Pattern PREUVE = Pattern.compile("\\b(video|videos|image|images|photo|photos|temoin|temoins|certificat|enregistrement)\\b");

    private AvisParRegles() {
    }

    public static Avis donner(PiecesDuDossier p) {
        boolean preuve = PREUVE.matcher(simple(p.motif())).find();
        boolean preuveAdverse = p.defenses().stream().anyMatch(d -> PREUVE.matcher(simple(d)).find());
        var pour = new ArrayList<String>();
        var contre = new ArrayList<String>();
        pour.add("Le déposant affirme : « " + p.motif() + " »");
        if (preuve) pour.add("Le déposant cite un élément de preuve.");
        else contre.add("Le déposant ne cite aucun élément de preuve.");
        p.defenses().forEach(d -> contre.add("La défense répond : « " + d + " »"));
        if (p.defenses().isEmpty()) pour.add("L'équipe adverse n'a pas déposé de défense.");
        if (preuveAdverse) contre.add("La défense cite aussi un élément de preuve.");

        boolean fondee = preuve && !preuveAdverse;
        var possibles = p.effetsPossibles();
        return new Avis(
                "Dossier de type " + p.type().name().toLowerCase().replace('_', ' ') + ", " + p.defenses().size()
                        + " défense(s) déposée(s).",
                pour, contre, articlesUtiles(p), fondee ? Verdict.FONDEE : Verdict.NON_FONDEE,
                fondee && possibles.size() == 1 ? possibles.iterator().next() : fondee ? null : TypeEffet.AUCUN,
                fondee ? "Un élément de preuve est cité et n'est pas contredit par un autre : il doit être examiné."
                        : "Sans preuve qui contredit la feuille de match, la décision de l'arbitre est maintenue.",
                Confiance.FAIBLE);
    }

    /** Articles sharing at least two meaningful words with the texts and facts of the dossier. */
    private static List<String> articlesUtiles(PiecesDuDossier p) {
        var texte = mots(p.motif() + " " + String.join(" ", p.defenses()) + " " + String.join(" ", p.faits()) + " "
                + p.type().name().replace('_', ' '));
        return p.articles().stream().filter(a -> mots(a.libelle()).stream().filter(texte::contains).count() >= 2)
                .map(Article::article).limit(3).toList();
    }

    private static List<String> mots(String texte) {
        return Pattern.compile("[^a-z]+").splitAsStream(simple(texte)).filter(m -> m.length() > 4).distinct().toList();
    }

    private static String simple(String texte) {
        return Normalizer.normalize(texte, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase();
    }
}
