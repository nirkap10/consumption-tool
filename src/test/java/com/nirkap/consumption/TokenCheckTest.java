package com.nirkap.consumption;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Date;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import io.jsonwebtoken.Jwts;

// The token check in front of /api/v1. Needs the docker-compose Postgres, like
// UsageFlowTest.
@SpringBootTest
@AutoConfigureMockMvc
class TokenCheckTest {

    static final String ISSUER = "consumption-tool";

    @Autowired
    private MockMvc mvc;

    @Test
    void validTokenIsAccepted() throws Exception {
        mvc.perform(get("/api/v1/ping").header("Authorization", bearer(ISSUER, inOneHour())))
                .andExpect(status().isOk());
    }

    @Test
    void missingHeaderIs401() throws Exception {
        mvc.perform(get("/api/v1/ping"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void textThatIsNotAJwtIs401() throws Exception {
        mvc.perform(get("/api/v1/ping").header("Authorization", "Bearer not.a.jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Token is not a valid JWT"));
    }

    @Test
    void wrongIssuerIs401() throws Exception {
        mvc.perform(get("/api/v1/ping").header("Authorization", bearer("someone-else", inOneHour())))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Token has the wrong issuer"));
    }

    @Test
    void expiredTokenIs401() throws Exception {
        mvc.perform(get("/api/v1/ping").header("Authorization", bearer(ISSUER, Instant.now().minusSeconds(60))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Token is expired or has no expiration"));
    }

    @Test
    void tokenWithoutExpirationIs401() throws Exception {
        mvc.perform(get("/api/v1/ping").header("Authorization", bearer(ISSUER, null)))
                .andExpect(status().isUnauthorized());
    }

    static Instant inOneHour() {
        return Instant.now().plusSeconds(3600);
    }

    // Any key works: the app does not check the signature yet.
    static String bearer(String issuer, Instant expiration) {
        return "Bearer " + Jwts.builder()
                .subject("employee-1")
                .issuer(issuer)
                .expiration(expiration == null ? null : Date.from(expiration))
                .signWith(Jwts.SIG.HS256.key().build())
                .compact();
    }
}
