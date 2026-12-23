package com.reglementation.reglement.domain;

/** BROUILLON (editable) -> PUBLIEE (immutable, in force) -> ARCHIVEE (replaced, still explains old matches). */
public enum StatutVersion {
    BROUILLON,
    PUBLIEE,
    ARCHIVEE
}
