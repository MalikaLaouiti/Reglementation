package com.reglementation.discipline.domain.dossier;

/** DEPOSE -> INSTRUIT -> DECIDE (appeal possible) -> CLOS. An appeal goes back to DEPOSE, second instance. */
public enum StatutDossier { DEPOSE, INSTRUIT, DECIDE, CLOS }
