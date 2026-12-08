package com.usiu.feedback.response.controller;

import io.swagger.v3.oas.annotations.Hidden;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** A same-origin respondent page, not a management UI or a separate deployment. */
@Hidden
@RestController
public class RespondentFormController {
    @GetMapping(value = {"/survey/{token}", "/survey/{token}/", "/survey", "/survey/"}, produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<Resource> form() {
        return ResponseEntity.ok().contentType(MediaType.TEXT_HTML).cacheControl(CacheControl.noStore())
                .header("Referrer-Policy", "no-referrer")
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "default-src 'none'; script-src 'self'; style-src 'self'; connect-src 'self'; base-uri 'none'; frame-ancestors 'none'; form-action 'self'")
                .body(new ClassPathResource("static/respondent/index.html"));
    }
}
