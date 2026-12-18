package dev.youssef.employees;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
    "spring.datasource.url=${TEST_DB_URL:jdbc:h2:mem:test;MODE=PostgreSQL}",
    "spring.datasource.password=test", "JWT_SECRET=test-only-signing-material-at-least-32-bytes",
    "EDITOR_KEY=test-only-editor-key", "VIEWER_KEY=test-only-viewer-key"
})
@AutoConfigureMockMvc
class DirectoryTest {
    @Autowired MockMvc api;
    @Autowired ObjectMapper json;
    static final String BODY = """
        {"name":"Sam","email":"Sam@example.test","department":"Sales"}
        """;

    String token(String role) throws Exception {
        var result = api.perform(post("/token").header("X-Client-Key", "test-only-" + role + "-key"))
            .andExpect(status().isOk()).andReturn();
        return "Bearer " + json.readTree(result.getResponse().getContentAsString()).get("accessToken").asText();
    }

    @Test void accessBoundaries() throws Exception {
        api.perform(post("/token")).andExpect(status().isUnauthorized());
        api.perform(get("/employees")).andExpect(status().isUnauthorized());
        api.perform(get("/employees").header("Authorization", "Bearer invalid")).andExpect(status().isUnauthorized());
        api.perform(post("/employees").header("Authorization", token("viewer"))
            .contentType("application/json").content(BODY)).andExpect(status().isForbidden());
        api.perform(get("/employees").header("Authorization", token("viewer"))).andExpect(status().isOk());
    }

    @Test void invalidInput() throws Exception {
        var key = token("editor");
        api.perform(post("/employees").header("Authorization",key).contentType("application/json")
            .content(BODY.replace("Sam@example.test","bad"))).andExpect(status().isBadRequest());
        api.perform(get("/employees?size=101").header("Authorization",key)).andExpect(status().isBadRequest());
        api.perform(get("/employees/" + java.util.UUID.randomUUID()).header("Authorization",key))
            .andExpect(status().isNotFound());
    }

    @Test void employeeLifecycle() throws Exception {
        var key = token("editor");
        var path = api.perform(post("/employees").header("Authorization",key).contentType("application/json")
            .content(BODY)).andExpect(status().isCreated()).andExpect(jsonPath("$.version").value(1))
            .andReturn().getResponse().getHeader("Location");
        api.perform(post("/employees").header("Authorization",key).contentType("application/json")
            .content(BODY.toLowerCase())).andExpect(status().isConflict());
        api.perform(put(path+"?version=1").header("Authorization",key).contentType("application/json")
            .content(BODY.replace("Sales","Support"))).andExpect(jsonPath("$.department").value("Support"));
        api.perform(put(path+"?version=1").header("Authorization",key).contentType("application/json")
            .content(BODY)).andExpect(status().isConflict());
        api.perform(delete(path+"?version=2").header("Authorization",key)).andExpect(jsonPath("$.active").value(false));
        api.perform(get("/employees").header("Authorization",key)).andExpect(jsonPath("$.length()").value(0));
        api.perform(get("/employees?includeInactive=true").header("Authorization",key))
            .andExpect(jsonPath("$[0].version").value(3));
    }
}
