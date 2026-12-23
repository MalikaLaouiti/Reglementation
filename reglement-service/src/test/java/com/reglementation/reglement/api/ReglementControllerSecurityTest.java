package com.reglementation.reglement.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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

import com.reglementation.reglement.application.GererReglement;
import com.reglementation.reglement.domain.commun.EtatInvalideException;
import com.reglementation.reglement.domain.reglement.Reglement;
import com.reglementation.reglement.infrastructure.security.SecurityConfig;

@WebMvcTest(ReglementController.class)
@Import(SecurityConfig.class)
class ReglementControllerSecurityTest {

    @Autowired
    MockMvc mvc;
    @MockitoBean
    GererReglement gerer;
    @MockitoBean
    JwtDecoder jwtDecoder;

    final String creer = """
            {"nom":"Ligue régionale U19","sport":"FOOTBALL"}""";

    @Test
    void sans_jeton_401() throws Exception {
        mvc.perform(post("/reglements").contentType(MediaType.APPLICATION_JSON).content(creer))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void un_arbitre_ne_peut_pas_ecrire_le_reglement_403() throws Exception {
        mvc.perform(post("/reglements").contentType(MediaType.APPLICATION_JSON).content(creer)
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ARBITRE"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void l_auteur_cree_un_reglement_201() throws Exception {
        given(gerer.creer(any(), any())).willReturn(Reglement.creer("Ligue régionale U19", "FOOTBALL"));

        mvc.perform(post("/reglements").contentType(MediaType.APPLICATION_JSON).content(creer)
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_AUTEUR_REGLEMENT"))))
                .andExpect(status().isCreated());
    }

    @Test
    void tout_role_peut_lire_le_reglement() throws Exception {
        given(gerer.consulter(any())).willReturn(Reglement.creer("Ligue régionale U19", "FOOTBALL"));

        mvc.perform(get("/reglements/{id}", UUID.randomUUID())
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ENTRAINEUR"))))
                .andExpect(status().isOk());
    }

    @Test
    void republier_une_version_409() throws Exception {
        org.mockito.BDDMockito.willThrow(new EtatInvalideException("déjà publiée")).given(gerer).publier(any(), org.mockito.ArgumentMatchers.anyInt());

        mvc.perform(post("/reglements/{id}/versions/1/publication", UUID.randomUUID())
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_AUTEUR_REGLEMENT"))))
                .andExpect(status().isConflict());
    }

    @Test
    void contenu_incomplet_400() throws Exception {
        mvc.perform(put("/reglements/{id}/versions/1", UUID.randomUUID()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dateEffet\":\"2027-08-01\",\"contenu\":{\"varUtilisee\":true}}")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_AUTEUR_REGLEMENT"))))
                .andExpect(status().isBadRequest());
    }
}
