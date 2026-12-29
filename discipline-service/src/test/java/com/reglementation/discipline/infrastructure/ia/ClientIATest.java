package com.reglementation.discipline.infrastructure.ia;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.reglementation.discipline.domain.analyse.PiecesDuDossier;
import com.reglementation.discipline.domain.dossier.TypeDossier;
import com.reglementation.discipline.domain.dossier.Verdict;
import com.reglementation.discipline.domain.port.AssistantIA.IndisponibleException;
import com.reglementation.discipline.domain.regles.Article;
import com.sun.net.httpserver.HttpServer;

/** Against a local fake provider: no network, no key. */
class ClientIATest {

    static final String AVIS = """
            {"resume":"r","pour":["p"],"contre":[],"articles":["Art. 1"],"verdict":"NON_FONDEE","effet":"AUCUN",
             "justification":"j","confiance":"MOYENNE"}""";

    final ObjectMapper json = new ObjectMapper();
    final AtomicReference<JsonNode> recu = new AtomicReference<>();
    final AtomicReference<String> autorisation = new AtomicReference<>();
    HttpServer serveur;
    int code = 200;
    long attente = 0;
    String corps;
    String corpsSuivant; // when set, answers every request after the first one, with code 200
    int appels = 0;

    @BeforeEach
    void demarrer() throws Exception {
        serveur = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        serveur.createContext("/", e -> {
            recu.set(json.readTree(e.getRequestBody().readAllBytes()));
            autorisation.set(e.getRequestHeaders().getFirst("Authorization"));
            try {
                Thread.sleep(attente);
            } catch (InterruptedException x) {
                Thread.currentThread().interrupt();
            }
            if (++appels > 1 && corpsSuivant != null) {
                corps = corpsSuivant;
                code = 200;
            }
            var octets = corps.getBytes(StandardCharsets.UTF_8);
            e.sendResponseHeaders(code, octets.length);
            e.getResponseBody().write(octets);
            e.close();
        });
        serveur.start();
    }

    @AfterEach
    void arreter() {
        serveur.stop(0);
    }

    ClientIA client(String cle) {
        return new ClientIA(json, "http://127.0.0.1:" + serveur.getAddress().getPort() + "/v1/chat/completions", cle,
                "modele-test", Duration.ofMillis(700));
    }

    String reponse(String texte) throws Exception {
        return json.writeValueAsString(Map.of("choices", List.of(Map.of("message", Map.of("content", texte)))));
    }

    PiecesDuDossier pieces() {
        return new PiecesDuDossier(TypeDossier.APPEL_SANCTION, 1, "La vidéo", List.of(), List.of(), List.of("fait"),
                List.of(new Article("Art. 1", "Règle")));
    }

    @Test
    void lit_la_reponse_meme_entouree_de_texte() throws Exception {
        corps = reponse("Voici :\n```json\n" + AVIS + "\n```");
        var avis = client("cle-test").analyser(pieces());

        assertThat(avis.verdict()).isEqualTo(Verdict.NON_FONDEE);
        assertThat(avis.articles()).containsExactly("Art. 1");
        assertThat(autorisation.get()).isEqualTo("Bearer cle-test");
        assertThat(recu.get().path("model").asText()).isEqualTo("modele-test");
        var dossier = json.readTree(recu.get().path("messages").path(1).path("content").asText());
        assertThat(dossier.path("motif").asText()).isEqualTo("La vidéo");
        assertThat(dossier.path("effetsPossibles").path(0).asText()).isEqualTo("ANNULER_SANCTION");
    }

    @Test
    void ignore_le_brouillon_d_un_modele_qui_raisonne() throws Exception {
        corps = reponse("<think>\nJe pense à {\"verdict\":\"FONDEE\"}\n</think>\n" + AVIS);
        assertThat(client("k").analyser(pieces()).verdict()).isEqualTo(Verdict.NON_FONDEE);
    }

    @Test
    void une_reponse_inutilisable_est_une_indisponibilite() throws Exception {
        for (var texte : List.of("Je ne sais pas", "{\"resume\":", "{\"verdict\":\"PEUT_ETRE\",\"resume\":\"r\"}", "{}")) {
            corps = reponse(texte);
            assertThatThrownBy(() -> client("k").analyser(pieces())).as(texte).isInstanceOf(IndisponibleException.class);
        }
        corps = "<html>";
        assertThatThrownBy(() -> client("k").analyser(pieces())).isInstanceOf(IndisponibleException.class);
    }

    @Test
    void reessaie_une_fois_apres_un_json_casse_ou_une_surcharge() throws Exception {
        corps = reponse(AVIS.replace("\"contre\":", "")); // seen with gemini-flash-lite-latest
        corpsSuivant = reponse(AVIS);
        assertThat(client("k").analyser(pieces()).verdict()).isEqualTo(Verdict.NON_FONDEE);
        assertThat(appels).isEqualTo(2);
        assertThat(recu.get().path("response_format").path("type").asText()).isEqualTo("json_object");

        appels = 0;
        code = 503;
        assertThat(client("k").analyser(pieces()).verdict()).isEqualTo(Verdict.NON_FONDEE);
        assertThat(appels).isEqualTo(2);

        appels = 0;
        corpsSuivant = null;
        code = 429;
        assertThatThrownBy(() -> client("k").analyser(pieces())).hasMessage("quota gratuit atteint");
        assertThat(appels).isEqualTo(1);
    }

    @Test
    void quota_cle_refusee_et_lenteur_sont_expliques_sans_montrer_la_cle() {
        corps = "{\"error\":\"secret-key\"}";
        code = 429;
        assertThatThrownBy(() -> client("secret-key").analyser(pieces())).hasMessage("quota gratuit atteint");
        code = 401;
        assertThatThrownBy(() -> client("secret-key").analyser(pieces())).hasMessage("clé refusée");
        code = 200;
        attente = 1500;
        assertThatThrownBy(() -> client("secret-key").analyser(pieces())).hasMessage("service injoignable");
    }

    @Test
    void sans_cle_l_assistant_est_eteint() {
        assertThat(client(" ").configure()).isFalse();
        assertThat(client("k").configure()).isTrue();
    }
}
