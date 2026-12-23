package com.reglementation.discipline.domain.port;

import java.util.UUID;

/** Local projection of the platform Players service: licences and team staff. */
public interface EffectifsEquipes {

    boolean estLicencie(UUID joueurId, UUID equipeId);

    boolean entraine(String entraineurId, UUID equipeId);
}
