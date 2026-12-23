package com.reglementation.discipline.application;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.reglementation.discipline.domain.commun.AccesRefuseException;
import com.reglementation.discipline.domain.commun.EtatInvalideException;
import com.reglementation.discipline.domain.commun.IntrouvableException;
import com.reglementation.discipline.domain.commun.RegleMetierException;
import com.reglementation.discipline.domain.dossier.CibleContestee;
import com.reglementation.discipline.domain.dossier.Deposant;
import com.reglementation.discipline.domain.dossier.DossierDeReclamation;
import com.reglementation.discipline.domain.dossier.RoleDeposant;
import com.reglementation.discipline.domain.dossier.TypeDossier;
import com.reglementation.discipline.domain.match.MatchJoue;
import com.reglementation.discipline.domain.port.DossierRepository;
import com.reglementation.discipline.domain.port.EffectifsEquipes;
import com.reglementation.discipline.domain.port.EventPublisher;
import com.reglementation.discipline.domain.port.FaitsDeMatch;
import com.reglementation.discipline.domain.port.JournalDossier;
import com.reglementation.discipline.domain.port.ReglesLocales;
import com.reglementation.discipline.domain.regles.Delais;

/** What the clubs do on a dossier: file, defend, appeal, read. Each act is checked against the club's members. */
@Service
public class DeposerDossier {

    private record Recevable(TypeDossier type, Instant limite) {
    }

    private final DossierRepository dossiers;
    private final FaitsDeMatch faits;
    private final EffectifsEquipes effectifs;
    private final ReglesLocales regles;
    private final JournalDossier journal;
    private final EventPublisher events;
    private final Clock clock;

    public DeposerDossier(DossierRepository dossiers, FaitsDeMatch faits, EffectifsEquipes effectifs,
                          ReglesLocales regles, JournalDossier journal, EventPublisher events, Clock clock) {
        this.dossiers = dossiers;
        this.faits = faits;
        this.effectifs = effectifs;
        this.regles = regles;
        this.journal = journal;
        this.events = events;
        this.clock = clock;
    }

    @Transactional
    public DossierDeReclamation deposer(Deposant deposant, UUID matchId, CibleContestee cible, String motif) {
        exigerMembre(deposant);
        var match = match(matchId);
        if (match.clotureeLe() == null) {
            throw new EtatInvalideException("La feuille de match n'est pas encore clôturée");
        }
        if (!match.equipes().contains(deposant.equipeId())) {
            throw new RegleMetierException("Cette équipe n'a pas joué ce match");
        }
        if (dossiers.existsByMatchIdAndEquipeDeposanteIdAndCibleTypeAndCibleId(matchId, deposant.equipeId(),
                cible.type(), cible.id())) {
            throw new EtatInvalideException("Votre club a déjà ouvert un dossier sur ce point");
        }
        var recevable = verifierCible(cible, match, deposant.equipeId());
        var maintenant = clock.instant();
        var dossier = DossierDeReclamation.deposer(deposant, match, recevable.type(), cible, motif, recevable.limite(),
                maintenant);
        return enregistrer(dossier, "DEPOT", deposant.utilisateurId(), motif, maintenant);
    }

    /** From the referee's report event. */
    @Transactional
    public void ouvrirSurRapport(UUID matchId, String arbitreId, String texte, Instant le) {
        // Not IntrouvableException: the kick-off event may still be on its way, Kafka delivers this one again.
        var match = faits.match(matchId)
                .orElseThrow(() -> new IllegalStateException("Match pas encore reçu : " + matchId));
        enregistrer(DossierDeReclamation.ouvrirSurRapport(arbitreId, match, texte, le), "RAPPORT", arbitreId, texte, le);
    }

    @Transactional
    public DossierDeReclamation defendre(UUID dossierId, Deposant auteur, String texte) {
        exigerMembre(auteur);
        var dossier = dossier(dossierId);
        var maintenant = clock.instant();
        dossier.defendre(auteur.equipeId(), auteur.utilisateurId(), texte, match(dossier.getMatchId()), maintenant);
        return enregistrer(dossier, "DEFENSE", auteur.utilisateurId(), texte, maintenant);
    }

    @Transactional
    public DossierDeReclamation faireAppel(UUID dossierId, Deposant auteur, String motif) {
        exigerMembre(auteur);
        var dossier = dossier(dossierId);
        var maintenant = clock.instant();
        dossier.faireAppel(auteur.equipeId(), maintenant);
        return enregistrer(dossier, "APPEL", auteur.utilisateurId(), motif, maintenant);
    }

    /** The committee, the filer and the members of both clubs may read a dossier. */
    @Transactional(readOnly = true)
    public DossierDeReclamation consulter(UUID dossierId, String utilisateurId, boolean administration) {
        var dossier = dossier(dossierId);
        if (administration || utilisateurId.equals(dossier.getDeposantId())
                || match(dossier.getMatchId()).equipes().stream().anyMatch(e -> effectifs.entraine(utilisateurId, e)
                        || estLicencie(utilisateurId, e))) {
            return dossier;
        }
        throw new AccesRefuseException("Ce dossier ne concerne pas votre club");
    }

    /** The target must exist, belong to this match and concern this club. It gives the kind of dossier and its deadline. */
    private Recevable verifierCible(CibleContestee cible, MatchJoue match, UUID equipeId) {
        var delais = delais(match);
        var fuseau = clock.getZone();
        var cloture = match.clotureeLe();
        var adversaire = match.adversaireDe(equipeId);
        return switch (cible.type()) {
            case SANCTION -> {
                var sanction = faits.sanctionActive(cible.id()).filter(s -> s.matchId().equals(match.matchId()))
                        .orElseThrow(() -> new IntrouvableException("Sanction inconnue dans ce match, ou déjà annulée"));
                exiger(sanction.equipeId().equals(equipeId), "Un club conteste seulement les sanctions de son équipe");
                yield new Recevable(TypeDossier.APPEL_SANCTION, delais.finAppel(cloture, fuseau));
            }
            case RESERVE -> {
                var reserve = faits.reserve(cible.id()).filter(r -> r.matchId().equals(match.matchId()))
                        .orElseThrow(() -> new IntrouvableException("Réserve inconnue dans ce match"));
                exiger(reserve.equipeId().equals(equipeId), "Seul le club qui a formulé la réserve la confirme");
                yield new Recevable(reserve.technique() ? TypeDossier.RESERVE_TECHNIQUE : TypeDossier.RESERVE_QUALIFICATION,
                        delais.finConfirmationReserve(cloture, fuseau));
            }
            case MATCH -> {
                exiger(cible.id().equals(match.matchId()), "La cible doit être le match du dossier");
                yield new Recevable(TypeDossier.RECLAMATION, delais.finReclamation(cloture, fuseau));
            }
            case EQUIPE -> {
                exiger(cible.id().equals(adversaire), "La cible doit être l'équipe adverse");
                yield new Recevable(TypeDossier.RECLAMATION, delais.finReclamation(cloture, fuseau));
            }
            case JOUEUR -> {
                exiger(effectifs.estLicencie(cible.id(), adversaire), "La cible doit être un joueur de l'équipe adverse");
                yield new Recevable(TypeDossier.RECLAMATION, delais.finReclamation(cloture, fuseau));
            }
        };
    }

    private static void exiger(boolean condition, String refus) {
        if (!condition) throw new RegleMetierException(refus);
    }

    private void exigerMembre(Deposant d) {
        boolean membre = d.role() == RoleDeposant.ENTRAINEUR
                ? effectifs.entraine(d.utilisateurId(), d.equipeId())
                : estLicencie(d.utilisateurId(), d.equipeId());
        if (!membre) throw new AccesRefuseException("Vous n'êtes pas " + d.role() + " de cette équipe");
    }

    /** Players are known by a UUID: any other user id is not a player. */
    private boolean estLicencie(String utilisateurId, UUID equipeId) {
        try {
            return effectifs.estLicencie(UUID.fromString(utilisateurId), equipeId);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private Delais delais(MatchJoue match) {
        return regles.pour(match.versionReglement()).orElseThrow(() -> new IllegalStateException(
                "Version de règlement absente : " + match.versionReglement())).delais();
    }

    private MatchJoue match(UUID matchId) {
        return faits.match(matchId).orElseThrow(() -> new IntrouvableException("Match inconnu : " + matchId));
    }

    private DossierDeReclamation dossier(UUID id) {
        return dossiers.findById(id).orElseThrow(() -> new IntrouvableException("Dossier inconnu : " + id));
    }

    private DossierDeReclamation enregistrer(DossierDeReclamation dossier, String action, String acteurId,
                                             String detail, Instant le) {
        dossiers.save(dossier);
        journal.ajouter(dossier.getId(), new JournalDossier.Ligne(action, acteurId, detail, le));
        events.publish(dossier.pullEvents());
        return dossier;
    }
}
