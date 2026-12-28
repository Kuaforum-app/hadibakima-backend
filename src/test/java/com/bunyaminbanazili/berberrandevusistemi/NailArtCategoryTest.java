package com.bunyaminbanazili.berberrandevusistemi;

import com.bunyaminbanazili.berberrandevusistemi.util.StaffTitles;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Nail art işletme türü: kayıtta kabul edilir, listede döner, sitemap'te adresleri vardır. */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application.properties",
        properties = "app.email-verification-required=false")
class NailArtCategoryTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Test
    void nailArtCategoryAcceptedAndListed() throws Exception {
        long n = System.nanoTime();
        String body = "{\"businessName\":\"Tirnak Atolye " + n + "\",\"fullName\":\"Zeynep Demir\","
                + "\"email\":\"zeynep" + n + "@nailart.com\",\"password\":\"nail-art-sifre-1\","
                + "\"phoneNumber\":\"05391112277\",\"category\":\"NAIL_ART\",\"audience\":\"KADIN\"}";
        JsonNode reg = read(mvc.perform(post("/api/auth/register-business")
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated()).andReturn()
                .getResponse().getContentAsString(StandardCharsets.UTF_8));
        String slug = reg.get("businessSlug").asText();

        JsonNode list = read(mvc.perform(get("/api/public/businesses")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        JsonNode item = null;
        for (JsonNode node : list) if (node.get("slug").asText().equals(slug)) item = node;
        assertThat(item).isNotNull();
        assertThat(item.get("category").asText()).isEqualTo("NAIL_ART");
    }

    @Test
    void sitemapContainsCategoryAddresses() throws Exception {
        String xml = mvc.perform(get("/paylas/sitemap.xml")).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(xml).contains("/kuafor</loc>");
        assertThat(xml).contains("/guzellik-salonu</loc>");
        assertThat(xml).contains("/spa-masaj</loc>");
        assertThat(xml).contains("/nail-art</loc>");
    }

    @Test
    void berberTitleNormalizesToKuafor() {
        assertThat(StaffTitles.normalize("Berber", false)).isEqualTo("Kuaför");
        assertThat(StaffTitles.normalize("berber", false)).isEqualTo("Kuaför");
        assertThat(StaffTitles.ALLOWED).doesNotContain("Berber");
    }

    private JsonNode read(String s) throws Exception {
        return json.readTree(s);
    }
}
