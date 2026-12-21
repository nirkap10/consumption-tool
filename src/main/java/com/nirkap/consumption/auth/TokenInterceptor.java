package com.nirkap.consumption.auth;

import java.io.IOException;
import java.time.Instant;
import java.util.Base64;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.HandlerInterceptor;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

// Runs before every /api/v1 controller and checks the JWT in the header
// "Authorization: Bearer <token>": the issuer is ours and it has not expired.
//
// NOT SECURE YET: the signature is not checked, because there is no real issuer
// whose public key we could check it with. Anyone can write a token that passes.
@Component
public class TokenInterceptor implements HandlerInterceptor {

    private static final String PREFIX = "Bearer ";

    private final ObjectMapper json;
    private final String issuer;

    public TokenInterceptor(ObjectMapper json, @Value("${consumption.jwt-issuer}") String issuer) {
        this.json = json;
        this.issuer = issuer;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.startsWith(PREFIX)) {
            throw unauthorized("Authorization header with a Bearer token is required");
        }

        JsonNode claims = readClaims(header.substring(PREFIX.length()));

        if (!issuer.equals(claims.path("iss").textValue())) {
            throw unauthorized("Token has the wrong issuer");
        }
        // exp is in seconds since 1970. A token without one is rejected too.
        JsonNode expiration = claims.path("exp");
        if (!expiration.isNumber() || expiration.longValue() <= Instant.now().getEpochSecond()) {
            throw unauthorized("Token is expired or has no expiration");
        }
        return true;
    }

    // A JWT is header.payload.signature. The claims are the payload: Base64 JSON.
    private JsonNode readClaims(String token) {
        String[] parts = token.split("\\.");
        if (parts.length != 3) {
            throw unauthorized("Token is not a valid JWT");
        }
        try {
            return json.readTree(Base64.getUrlDecoder().decode(parts[1]));
        } catch (IllegalArgumentException | IOException e) {
            throw unauthorized("Token is not a valid JWT");
        }
    }

    // ErrorHandler turns this into the usual error body.
    private ResponseStatusException unauthorized(String reason) {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, reason);
    }
}
