package com.reglementation.reglement.application;

import java.time.Clock;
import java.time.LocalDate;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.reglementation.reglement.domain.commun.IntrouvableException;
import com.reglementation.reglement.domain.contenu.ContenuReglement;
import com.reglementation.reglement.domain.port.EventPublisher;
import com.reglementation.reglement.domain.port.ReglementRepository;
import com.reglementation.reglement.domain.reglement.Reglement;

/** Use cases of the rule author. Each method is one transaction on one Reglement. */
@Service
public class GererReglement {

    private final ReglementRepository reglements;
    private final EventPublisher events;
    private final Clock clock;

    public GererReglement(ReglementRepository reglements, EventPublisher events, Clock clock) {
        this.reglements = reglements;
        this.events = events;
        this.clock = clock;
    }

    @Transactional
    public Reglement creer(String nom, String sport) {
        return reglements.save(Reglement.creer(nom, sport));
    }

    @Transactional
    public int creerBrouillon(UUID reglementId, LocalDate dateEffet, ContenuReglement contenu) {
        var reglement = charger(reglementId);
        int numero = reglement.creerBrouillon(dateEffet, contenu).getNumero();
        reglements.save(reglement);
        return numero;
    }

    @Transactional
    public void modifierBrouillon(UUID reglementId, int numero, LocalDate dateEffet, ContenuReglement contenu) {
        var reglement = charger(reglementId);
        reglement.modifierBrouillon(numero, dateEffet, contenu);
        reglements.save(reglement);
    }

    @Transactional
    public void publier(UUID reglementId, int numero) {
        var reglement = charger(reglementId);
        reglement.publier(numero, clock.instant());
        reglements.save(reglement);
        events.publish(reglement.pullEvents()); // VersionReglementPubliee goes to the outbox, same transaction
    }

    @Transactional(readOnly = true)
    public Reglement consulter(UUID reglementId) {
        return charger(reglementId);
    }

    private Reglement charger(UUID reglementId) {
        return reglements.findById(reglementId)
                .orElseThrow(() -> new IntrouvableException("Règlement inconnu : " + reglementId));
    }
}
