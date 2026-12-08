package com.usiu.feedback.survey.config;

import java.net.URI;
import jakarta.mail.internet.InternetAddress;
import org.springframework.boot.context.properties.ConfigurationProperties;
import com.usiu.feedback.survey.exception.InvitationConfigurationException;

@ConfigurationProperties(prefix = "feedback.invitation")
public record InvitationProperties(String from, String frontendBaseUrl) {
    public String validatedBaseUrl() {
        try {
            if (from == null || from.isBlank() || from.contains("\r") || from.contains("\n")) throw new IllegalArgumentException();
            new InternetAddress(from, true).validate();
            var uri = URI.create(frontendBaseUrl);
            if (!("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                    || uri.getHost() == null || uri.getRawQuery() != null || uri.getRawFragment() != null
                    || uri.getUserInfo() != null) throw new IllegalArgumentException();
            return frontendBaseUrl.replaceAll("/+$", "");
        } catch (Exception exception) {
            throw new InvitationConfigurationException("Configure a valid MAIL_FROM and HTTP(S) SURVEY_FRONTEND_BASE_URL before sending invitations");
        }
    }
}
