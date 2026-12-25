package com.reglementation.discipline.domain.port;

import com.reglementation.discipline.domain.analyse.Avis;
import com.reglementation.discipline.domain.analyse.PiecesDuDossier;

/** An AI model that reads a dossier and gives an opinion. Optional: the service works without one. */
public interface AssistantIA {

    class IndisponibleException extends RuntimeException {
        public IndisponibleException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    boolean configure();

    String modele();

    /** @throws IndisponibleException no usable answer: network, quota, or an answer that cannot be read */
    Avis analyser(PiecesDuDossier pieces);
}
