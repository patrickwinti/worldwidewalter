package ch.worldwidewalter.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.info.BuildProperties;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
class AppInfoControllerTest {

    @Autowired
    private MockMvc mvc;
    @MockitoBean
    private BuildProperties buildProperties;

    @Test
    void testGetVersion_200() throws Exception {
        when(buildProperties.getVersion()).thenReturn("1.0.5");
        when(buildProperties.get("revision")).thenReturn("abc1234");

        mvc.perform(get("/api/version"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value("1.0.5"))
                .andExpect(jsonPath("$.revision").value("abc1234"));
    }
}
