package com.reglementation.arbitrage.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.reglementation.arbitrage.application.ArbitrerMatch;
import com.reglementation.arbitrage.application.CloturerMatch;
import com.reglementation.arbitrage.application.PreparerMatch;
import com.reglementation.arbitrage.domain.commun.AccesRefuseException;
import com.reglementation.arbitrage.domain.commun.EtatInvalideException;
import com.reglementation.arbitrage.domain.commun.RegleMetierException;
import com.reglementation.arbitrage.domain.feuille.FeuilleDeMatch;
import com.reglementation.arbitrage.domain.regles.VersionReglementRef;
import com.reglementation.arbitrage.infrastructure.security.SecurityConfig;

@WebMvcTest(FeuilleDeMatchController.class)
@Import(SecurityConfig.class)
class FeuilleDeMatchControllerSecurityTest {

    @Autowired
    MockMvc mvc;
    @MockitoBean
    PreparerMatch preparer;
    @MockitoBean
    ArbitrerMatch arbitrer;
    @MockitoBean
    CloturerMatch cloturer;
    @MockitoBean
    JwtDecoder jwtDecoder; // tokens are injected by jwt(); no Auth server needed

    final String ouverture = """
            {"matchId":"%s","competitionId":"%s","equipeDomicileId":"%s","equipeExterieurId":"%s",
             "reglementId":"%s","versionReglement":1}"""
            .formatted(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());

    static org.springframework.test.web.servlet.request.RequestPostProcessor role(String role) {
        return jwt().jwt(j -> j.subject("user-1")).authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    @Test
    void sans_jeton_401() throws Exception {
        mvc.perform(post("/feuilles").contentType(MediaType.APPLICATION_JSON).content(ouverture))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void un_entraineur_ne_peut_pas_ouvrir_une_feuille_403() throws Exception {
        mvc.perform(post("/feuilles").contentType(MediaType.APPLICATION_JSON).content(ouverture).with(role("ENTRAINEUR")))
                .andExpect(status().isForbidden());
    }

    @Test
    void l_arbitre_ouvre_la_feuille_201() throws Exception {
        given(preparer.ouvrir(any())).willReturn(FeuilleDeMatch.ouvrir(UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), UUID.randomUUID(), new VersionReglementRef(UUID.randomUUID(), 1), "user-1", Instant.now()));
        mvc.perform(post("/feuilles").contentType(MediaType.APPLICATION_JSON).content(ouverture).with(role("ARBITRE")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.statut").value("PREPAREE"));
    }

    @Test
    void un_arbitre_ne_depose_pas_de_composition_403() throws Exception {
        mvc.perform(put("/feuilles/{id}/compositions/{e}", UUID.randomUUID(), UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"titulaires\":[\"%s\"],\"capitaineId\":\"%s\"}".formatted(UUID.randomUUID(), UUID.randomUUID()))
                        .with(role("ARBITRE")))
                .andExpect(status().isForbidden());
    }

    @Test
    void l_entraineur_d_une_autre_equipe_403() throws Exception {
        willThrow(new AccesRefuseException("pas son équipe")).given(preparer).deposerComposition(any(), anyString(), any());
        mvc.perform(put("/feuilles/{id}/compositions/{e}", UUID.randomUUID(), UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"titulaires\":[\"%s\"],\"capitaineId\":\"%s\"}".formatted(UUID.randomUUID(), UUID.randomUUID()))
                        .with(role("ENTRAINEUR")))
                .andExpect(status().isForbidden());
    }

    @Test
    void sanction_hors_reglement_422() throws Exception {
        given(arbitrer.appliquerSanction(any(), any(), any(), any(), any(), any(), org.mockito.ArgumentMatchers.anyInt(), any()))
                .willThrow(new RegleMetierException("Sanction absente du règlement"));
        mvc.perform(post("/feuilles/{id}/sanctions", UUID.randomUUID()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"equipeId\":\"%s\",\"personneId\":\"%s\",\"codeSanction\":\"CARTON_BLEU\",\"minute\":10}"
                                .formatted(UUID.randomUUID(), UUID.randomUUID()))
                        .with(role("ARBITRE")))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void deuxieme_coup_envoi_409() throws Exception {
        given(preparer.donnerCoupEnvoi(any(), any())).willThrow(new EtatInvalideException("déjà en cours"));
        mvc.perform(post("/feuilles/{id}/coup-envoi", UUID.randomUUID()).with(role("ARBITRE")))
                .andExpect(status().isConflict());
    }

    @Test
    void requete_invalide_400() throws Exception {
        mvc.perform(post("/feuilles").contentType(MediaType.APPLICATION_JSON).content("{}").with(role("ARBITRE")))
                .andExpect(status().isBadRequest());
    }
}
