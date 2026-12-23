package com.reglementation.reglement.domain.commun;

/** Action not allowed in the aggregate's current state: 409. */
public class EtatInvalideException extends RuntimeException {
    public EtatInvalideException(String message) {
        super(message);
    }
}
