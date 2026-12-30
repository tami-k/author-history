package com.loblaw.authorhistory.web;

import static org.hamcrest.Matchers.aMapWithSize;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.containsStringIgnoringCase;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class ApiDocumentationTest {

    private static final String OPERATION = "$.paths['/authors/{author}/history'].get";

    @Autowired
    MockMvc mvc;

    @Test
    void documentsEveryResponseAndTheHtmlWarning() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(OPERATION + ".description").value(containsString("can contain HTML")))
                .andExpect(jsonPath(OPERATION + ".responses").value(aMapWithSize(6)))
                .andExpect(jsonPath(OPERATION + ".responses['200'].content['application/json'].schema.items.type")
                        .value("string"))
                .andExpect(jsonPath(OPERATION + ".responses['400'].content['application/problem+json']").exists())
                .andExpect(jsonPath(OPERATION + ".responses['500'].content['application/problem+json']").exists())
                .andExpect(jsonPath(OPERATION + ".responses['502'].content['application/problem+json']").exists())
                .andExpect(jsonPath(OPERATION + ".responses['503'].content['application/problem+json']").exists())
                .andExpect(jsonPath(OPERATION + ".responses['504'].content['application/problem+json']").exists());
    }

    @Test
    void doesNotRevealWhereTheDataComesFrom() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(content().string(not(containsStringIgnoringCase("hackerrank"))));
    }

    @Test
    void servesSwaggerUi() throws Exception {
        mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
    }
}
