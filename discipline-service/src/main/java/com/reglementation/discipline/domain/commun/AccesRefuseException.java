package com.reglementation.discipline.domain.commun;

/** Right role, but not this match or this team (ownership): 403. */
public class AccesRefuseException extends RuntimeException {
    public AccesRefuseException(String message) {
        super(message);
    }
}
