package com.reglementation.arbitrage.domain.port;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.reglementation.arbitrage.domain.effectif.Identite;

/** Local projection of the platform Players service: licences and team staff. */
public interface EffectifsEquipes {

    boolean estLicencie(UUID joueurId, UUID equipeId);

    boolean entraine(String entraineurId, UUID equipeId);

    /** Names and shirt numbers of the licensed players of these teams. */
    List<Identite> identites(List<UUID> equipeIds);

    /** Known team names, by team id. */
    Map<UUID, String> nomsEquipes(List<UUID> equipeIds);
}
