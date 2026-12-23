package com.reglementation.discipline.domain.commun;

/** A competition rule refuses the action: 422. The rule version applied is the one pinned on the match. */
public class RegleMetierException extends RuntimeException {

    public RegleMetierException(String message) {
        super(message);
    }
}
