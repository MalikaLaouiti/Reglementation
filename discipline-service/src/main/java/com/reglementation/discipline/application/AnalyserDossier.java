package com.reglementation.discipline.application;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.reglementation.discipline.domain.analyse.Analyse;
import com.reglementation.discipline.domain.analyse.AvisParRegles;
import com.reglementation.discipline.domain.analyse.PiecesDuDossier;
import com.reglementation.discipline.domain.commun.EtatInvalideException;
import com.reglementation.discipline.domain.commun.IntrouvableException;
import com.reglementation.discipline.domain.dossier.Defense;
import com.reglementation.discipline.domain.dossier.DossierDeReclamation;
import com.reglementation.discipline.domain.dossier.StatutDossier;
import com.reglementation.discipline.domain.dossier.TypeCible;
import com.reglementation.discipline.domain.match.SanctionDeMatch;
import com.reglementation.discipline.domain.port.AssistantIA;
import com.reglementation.discipline.domain.port.DossierRepository;
import com.reglementation.discipline.domain.port.FaitsDeMatch;
import com.reglementation.discipline.domain.port.JournalDossier;
import com.reglementation.discipline.domain.port.ReglesLocales;

/**
 * Helps the committee read a dossier. It never changes the dossier: it adds one line to the journal, so everybody can
 * see later that an assistant was used and what it suggested. Not transactional: an AI answer takes seconds, and a
 * database connection must not wait for it.
 */
@Service
public class AnalyserDossier {

    private final DossierRepository dossiers;
    private final FaitsDeMatch faits;
    private final ReglesLocales regles;
    private final JournalDossier journal;
    private final AssistantIA assistant;
    private final Clock clock;

    public AnalyserDossier(DossierRepository dossiers, FaitsDeMatch faits, ReglesLocales regles, JournalDossier journal,
                           AssistantIA assistant, Clock clock) {
        this.dossiers = dossiers;
        this.faits = faits;
        this.regles = regles;
        this.journal = journal;
        this.assistant = assistant;
        this.clock = clock;
    }

    public Analyse analyser(UUID dossierId, String acteurId) {
        var dossier = dossiers.findById(dossierId)
                .orElseThrow(() -> new IntrouvableException("Dossier inconnu : " + dossierId));
        if (dossier.getStatut() != StatutDossier.DEPOSE && dossier.getStatut() != StatutDossier.INSTRUIT) {
            throw new EtatInvalideException("La décision est déjà rendue");
        }
        var sanction = dossier.getCible().type() == TypeCible.SANCTION
                ? faits.sanctionActive(dossier.getCible().id()).orElse(null) : null;
        var analyse = analyser(pieces(dossier, sanction), sanction == null ? null : sanction.personneId());
        journal.ajouter(dossierId, new JournalDossier.Ligne("ANALYSE_" + analyse.source(), acteurId,
                "Suggestion : " + analyse.verdict() + ", confiance " + analyse.confiance(), clock.instant()));
        return analyse;
    }

    private Analyse analyser(PiecesDuDossier pieces, UUID personneId) {
        String avertissement;
        if (assistant.configure()) {
            try {
                return Analyse.verifier(assistant.analyser(pieces), pieces, Analyse.Source.IA, assistant.modele(), null,
                        personneId);
            } catch (AssistantIA.IndisponibleException e) {
                avertissement = "L'IA n'a pas répondu (" + e.getMessage() + "). Analyse par règles simples, sans IA.";
            }
        } else {
            avertissement = "Aucune clé d'IA configurée. Analyse par règles simples, sans IA.";
        }
        return Analyse.verifier(AvisParRegles.donner(pieces), pieces, Analyse.Source.REGLES, null, avertissement,
                personneId);
    }

    private PiecesDuDossier pieces(DossierDeReclamation d, SanctionDeMatch sanction) {
        var match = faits.match(d.getMatchId())
                .orElseThrow(() -> new IntrouvableException("Match inconnu : " + d.getMatchId()));
        var lignes = new ArrayList<String>();
        if (sanction != null) {
            lignes.add("Sanction contestée : " + sanction.libelle());
            faits.sanctionsDuMatch(d.getMatchId()).stream()
                    .filter(s -> s.personneId().equals(sanction.personneId()) && !s.sanctionId().equals(sanction.sanctionId()))
                    .forEach(s -> lignes.add("Autre sanction du même joueur dans ce match : " + s.libelle()));
        }
        lignes.add("Déposé par : " + d.getRoleDeposant());
        List<String> precedentes = d.getDecisions().stream().map(x -> x.verdict() + " : " + x.motif()).toList();
        return new PiecesDuDossier(d.getType(), d.getInstance(), d.getMotif(),
                d.getDefenses().stream().map(Defense::texte).toList(), precedentes, List.copyOf(lignes),
                regles.articles(match.versionReglement()));
    }
}
