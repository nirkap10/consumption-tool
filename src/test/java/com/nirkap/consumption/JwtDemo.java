package com.nirkap.consumption;

import io.jsonwebtoken.Jwts;
import java.security.KeyPair;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Date;

/** Builds a JWT and signs it locally, for calling the API until there is a real issuer. */
public class JwtDemo {

    public static void main(String[] args) {
        // A new key pair on every run, kept only in memory
        KeyPair keys = Jwts.SIG.RS256.keyPair().build();

        Instant expiration = Instant.now().plus(1, ChronoUnit.HOURS);

        String token = Jwts.builder()
                .subject("nir")
                .issuer("consumption-tool")
                .expiration(Date.from(expiration))
                .signWith(keys.getPrivate(), Jwts.SIG.RS256)
                .compact();

        System.out.println("Token:");
        System.out.println(token);

        // Anyone with the public key can check the signature, but cannot create tokens
        System.out.println("\nPublic key:");
        System.out.println("-----BEGIN PUBLIC KEY-----");
        System.out.println(Base64.getMimeEncoder().encodeToString(keys.getPublic().getEncoded()));
        System.out.println("-----END PUBLIC KEY-----");
    }
}
