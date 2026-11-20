package com.lowell.servicerequest;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("bootstrap")
class ServiceRequestWorkflowApplicationTests {

    @Autowired
    private MockMvc mvc;

    @Test
    void contextLoadsWithoutDatabase() {
    }

    @Test
    void bootstrapDoesNotExposeDemoLoginOrTickets() throws Exception {
        mvc.perform(get("/")).andExpect(status().isNotFound());
        mvc.perform(get("/login")).andExpect(status().isNotFound());
        mvc.perform(get("/api/tickets/1005")).andExpect(status().isForbidden());
    }
}
