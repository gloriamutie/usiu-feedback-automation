package com.usiu.feedback.survey.service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import jakarta.mail.MessagingException;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;
import com.usiu.feedback.survey.config.InvitationProperties;
import com.usiu.feedback.survey.model.Survey;

@Service
public class InvitationEmailService {
    private final JavaMailSender sender;
    private final InvitationProperties properties;
    private final String template;

    public InvitationEmailService(JavaMailSender sender, InvitationProperties properties) throws IOException {
        this.sender = sender;
        this.properties = properties;
        this.template = new ClassPathResource("templates/survey-invitation.html").getContentAsString(StandardCharsets.UTF_8);
    }

    public void send(Survey survey, String email, String url) throws MessagingException {
        var message = sender.createMimeMessage();
        var helper = new MimeMessageHelper(message, false, StandardCharsets.UTF_8.name());
        helper.setFrom(properties.from());
        helper.setTo(email);
        helper.setSubject("USIU-Africa Feedback Survey: " + survey.getTitle().replaceAll("[\r\n]", " "));
        var title = HtmlUtils.htmlEscape(survey.getTitle());
        var description = HtmlUtils.htmlEscape(survey.getDescription() == null ? "" : survey.getDescription());
        var link = HtmlUtils.htmlEscape(url);
        helper.setText(template.formatted(title, description, link, link), true);
        sender.send(message);
    }
}
