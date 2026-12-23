package com.reglementation.arbitrage.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.reglementation.arbitrage.application.ArbitrerMatch;
import com.reglementation.arbitrage.application.CloturerMatch;
import com.reglementation.arbitrage.application.PreparerMatch;
import com.reglementation.arbitrage.infrastructure.security.SecurityConfig;

/** Profile for local tests: no token needed, and the use case still receives a user. */
@WebMvcTest(FeuilleDeMatchController.class)
@Import(SecurityConfig.class)
@ActiveProfiles("sans-jwt")
class SansJwtTest {

    @Autowired
    MockMvc mvc;
    @MockitoBean
    PreparerMatch preparer;
    @MockitoBean
    ArbitrerMatch arbitrer;
    @MockitoBean
    CloturerMatch cloturer;

    @Test
    void l_utilisateur_de_test_agit_sans_jeton() throws Exception {
        var id = UUID.randomUUID();
        mvc.perform(post("/feuilles/{id}/rapport", id).contentType(MediaType.APPLICATION_JSON)
                .content("{\"texte\":\"RAS\"}")).andExpect(status().isNoContent());
        verify(cloturer).deposerRapport(eq(id), eq("utilisateur-test"), any());
    }
}
