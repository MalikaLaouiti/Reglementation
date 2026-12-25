package com.reglementation.arbitrage.application;

import java.time.Clock;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.reglementation.arbitrage.domain.commun.AccesRefuseException;
import com.reglementation.arbitrage.domain.commun.EtatInvalideException;
import com.reglementation.arbitrage.domain.commun.RegleMetierException;
import com.reglementation.arbitrage.domain.effectif.Identite;
import com.reglementation.arbitrage.domain.effectif.Inscription;
import com.reglementation.arbitrage.domain.feuille.FeuilleDeMatch;
import com.reglementation.arbitrage.domain.feuille.StatutFeuille;
import com.reglementation.arbitrage.domain.port.DesignationsArbitres;
import com.reglementation.arbitrage.domain.port.EffectifsEquipes;
import com.reglementation.arbitrage.domain.port.EventPublisher;
import com.reglementation.arbitrage.domain.port.FeuilleDeMatchRepository;
import com.reglementation.arbitrage.domain.port.ReglesLocales;
import com.reglementation.arbitrage.domain.port.SuspensionsEnCours;
import com.reglementation.arbitrage.domain.regles.VersionReglementRef;

/** Before the match: open the sheet, file the team sheets, kick-off. */
@Service
public class PreparerMatch {

    public record Ouverture(UUID matchId, UUID competitionId, UUID equipeDomicileId, UUID equipeExterieurId,
                            VersionReglementRef versionReglement, String arbitreId) {
    }

    public record Composition(UUID equipeId, List<UUID> titulaires, List<UUID> remplacants, List<UUID> officiels,
                              UUID capitaineId) {
    }

    /** A person on the team sheet, with the name and number people use. All three may be null. */
    public record Inscrit(Inscription inscription, String nom, Integer numero, String nomEquipe) {
    }

    /** One line of the match story. autrePersonneId is the player coming on. */
    public record Fait(UUID id, String type, int minute, UUID equipeId, UUID personneId, UUID autrePersonneId,
                       String detail, boolean annule) {
    }

    private final FeuilleDeMatchRepository feuilles;
    private final DesignationsArbitres designations;
    private final ReglesLocales regles;
    private final EffectifsEquipes effectifs;
    private final SuspensionsEnCours suspensions;
    private final ModificationFeuille modification;
    private final EventPublisher events;
    private final Clock clock;

    public PreparerMatch(FeuilleDeMatchRepository feuilles, DesignationsArbitres designations, ReglesLocales regles,
                         EffectifsEquipes effectifs, SuspensionsEnCours suspensions, ModificationFeuille modification,
                         EventPublisher events, Clock clock) {
        this.feuilles = feuilles;
        this.designations = designations;
        this.regles = regles;
        this.effectifs = effectifs;
        this.suspensions = suspensions;
        this.modification = modification;
        this.events = events;
        this.clock = clock;
    }

    @Transactional
    public FeuilleDeMatch ouvrir(Ouverture o) {
        if (!designations.estDesigne(o.arbitreId(), o.matchId())) {
            throw new AccesRefuseException("L'arbitre n'est pas désigné pour ce match");
        }
        if (feuilles.existsByMatchId(o.matchId())) {
            throw new EtatInvalideException("Une feuille de match existe déjà pour ce match");
        }
        if (regles.pour(o.versionReglement()).isEmpty()) {
            throw new RegleMetierException("Version de règlement inconnue ou non publiée : " + o.versionReglement());
        }
        // ponytail: teams and competition come from the request; check them against Game categories once its contract is known (README G-02)
        var feuille = feuilles.save(FeuilleDeMatch.ouvrir(o.matchId(), o.competitionId(), o.equipeDomicileId(),
                o.equipeExterieurId(), o.versionReglement(), o.arbitreId(), clock.instant()));
        events.publish(feuille.pullEvents());
        return feuille;
    }

    /** Only a coach of the team files its sheet, and only with licensed players, and nobody suspended. */
    @Transactional
    public void deposerComposition(UUID feuilleId, String entraineurId, Composition c) {
        if (!effectifs.entraine(entraineurId, c.equipeId())) {
            throw new AccesRefuseException("Un entraîneur ne dépose que la composition de son équipe");
        }
        var nonLicencies = Stream.concat(c.titulaires().stream(), c.remplacants().stream())
                .filter(j -> !effectifs.estLicencie(j, c.equipeId())).toList();
        if (!nonLicencies.isEmpty()) {
            throw new RegleMetierException("Joueurs sans licence valide pour cette équipe : " + nonLicencies);
        }
        modification.modifier(feuilleId, (f, r) -> {
            var suspendus = suspensions.personnesSuspendues(f.getCompetitionId());
            var refuses = Stream.of(c.titulaires(), c.remplacants(), c.officiels()).flatMap(List::stream)
                    .filter(suspendus::contains).toList();
            if (!refuses.isEmpty()) {
                throw new RegleMetierException("Personnes suspendues dans cette compétition : " + refuses);
            }
            f.deposerComposition(c.equipeId(), c.titulaires(), c.remplacants(), c.officiels(), c.capitaineId(), r,
                    clock.instant());
            return null;
        });
    }

    @Transactional
    public FeuilleDeMatch donnerCoupEnvoi(UUID feuilleId, String arbitreId) {
        return modification.modifier(feuilleId, (f, r) -> {
            f.donnerCoupEnvoi(arbitreId, clock.instant());
            return f;
        });
    }

    @Transactional(readOnly = true)
    public FeuilleDeMatch consulter(UUID feuilleId) {
        return modification.charger(feuilleId);
    }

    /** ponytail: the 50 latest, with two queries per sheet for its score; add paging if more are ever needed. */
    @Transactional(readOnly = true)
    public List<FeuilleDeMatch> lister(StatutFeuille statut) {
        return feuilles.findTop50ByStatutOrderByOuverteLeDesc(statut);
    }

    @Transactional(readOnly = true)
    public List<Inscrit> inscriptions(UUID feuilleId) {
        var f = modification.charger(feuilleId);
        var equipes = List.of(f.getEquipeDomicileId(), f.getEquipeExterieurId());
        var noms = effectifs.nomsEquipes(equipes);
        var identites = effectifs.identites(equipes);
        return f.getInscriptions().stream().map(i -> {
            var identite = identites.stream().filter(j -> j.personneId().equals(i.getPersonneId())
                    && j.equipeId().equals(i.getEquipeId())).findFirst();
            return new Inscrit(i, identite.map(Identite::nom).orElse(null), identite.map(Identite::numero).orElse(null),
                    noms.get(i.getEquipeId()));
        }).toList();
    }

    /** Goals, cards and substitutions, by minute. Cancelled ones stay visible, marked as such. */
    @Transactional(readOnly = true)
    public List<Fait> faits(UUID feuilleId) {
        var f = modification.charger(feuilleId);
        return Stream.of(
                f.getButs().stream().map(b -> new Fait(b.getId(), "BUT", b.getMinute(), b.getEquipeCrediteeId(),
                        b.getButeurId(), null, b.getType().name(), b.isAnnule())),
                f.getSanctions().stream().map(s -> new Fait(s.getId(), s.getCode(), s.getMinute(), s.getEquipeId(),
                        s.getPersonneId(), null, s.getMotif(), s.isAnnulee())),
                f.getRemplacements().stream().map(r -> new Fait(r.getId(), "REMPLACEMENT", r.getMinute(),
                        r.getEquipeId(), r.getSortantId(), r.getEntrantId(), null, false)))
                .flatMap(s -> s).sorted(Comparator.comparingInt(Fait::minute)).toList();
    }
}
