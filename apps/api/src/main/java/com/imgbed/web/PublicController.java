package com.imgbed.web;

import com.imgbed.config.AppProperties;
import com.imgbed.service.AuthService;
import com.imgbed.service.SsoService;
import com.imgbed.service.TurnstileService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/public")
@RequiredArgsConstructor
public class PublicController {

    private final AppProperties props;
    private final TurnstileService turnstile;
    private final SsoService sso;
    private final AuthService authService;

    @GetMapping("/config")
    public ResponseEntity<Map<String, Object>> config() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("siteName", props.getSiteName());
        body.put("siteLogo", props.getSiteLogo());
        body.put("maxFileMb", props.getUpload().getMaxFileMb());
        body.put("allowedTypes", props.getUpload().getAllowedTypes().split(","));
        body.put("defaultQuotaMb", props.getUpload().getDefaultQuotaMb());
        // registration flow hints for the SPA
        body.put("turnstileEnabled", turnstile.enabled());
        body.put("turnstileSiteKey", turnstile.enabled() ? props.getTurnstile().getSiteKey() : "");
        body.put("emailCodeRequired", props.getRegister().isEmailCodeRequired());
        body.put("codeResendSeconds", props.getRegister().getResendSeconds());
        body.put("allowedEmailDomains", authService.allowedEmailDomains());
        // third-party single sign-on
        body.put("ssoEnabled", sso.ready());
        body.put("ssoName", sso.label());
        return ResponseEntity.ok(body);
    }
}
