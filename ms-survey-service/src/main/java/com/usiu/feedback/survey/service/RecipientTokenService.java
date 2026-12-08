package com.usiu.feedback.survey.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import org.springframework.stereotype.Component;

@Component
public class RecipientTokenService {
    private final SecureRandom random = new SecureRandom();

    public TokenMaterial generate() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        return new TokenMaterial(raw, hash(raw));
    }

    public String hash(String rawToken) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(rawToken.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    // Transient only: never attach this object to a MongoDB entity or API response.
    public record TokenMaterial(String rawToken, String tokenHash) {
        @Override public String toString() { return "TokenMaterial[redacted]"; }
    }
}
