package com.reglementation.reglement.domain.port;

import java.util.Optional;
import java.util.UUID;

import com.reglementation.reglement.domain.Reglement;

public interface ReglementRepository {

    Optional<Reglement> findById(UUID id);

    <S extends Reglement> S save(S reglement);
}
