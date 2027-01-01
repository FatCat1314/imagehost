package com.imgbed.service;

import com.imgbed.config.AppProperties;
import com.imgbed.web.ApiException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

import java.util.Map;

/**
 * Cloudflare Turnstile server-side verification.
 * Docs: https://developers.cloudflare.com/turnstile/get-started/server-side-validation/
 *
 * <p>Effective config comes from {@link SettingsService} (admin-panel values override the
 * environment defaults), so the site key / secret key can be rotated without a restart.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TurnstileService {

    private final AppProperties props;
    private final SettingsService settings;
    private final RestClient restClient = RestClient.create();

    public boolean enabled() {
        SettingsService.EffectiveTurnstile cfg = settings.effectiveTurnstile();
        return cfg.enabled() && !cfg.secretKey().isBlank();
    }

    /**
     * @throws ApiException 400 when the challenge is missing, expired, already used, or failed
     */
    @SuppressWarnings("unchecked")
    public void verify(String token, String remoteIp) {
        if (!enabled()) {
            return;
        }
        if (token == null || token.isBlank()) {
            throw ApiException.badRequest("请先完成人机验证");
        }
        SettingsService.EffectiveTurnstile cfg = settings.effectiveTurnstile();
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("secret", cfg.secretKey());
        form.add("response", token);
        if (remoteIp != null && !remoteIp.isBlank()) {
            form.add("remoteip", remoteIp);
        }
        try {
            Map<String, Object> body = restClient.post()
                    .uri(props.getTurnstile().getVerifyUrl())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(Map.class);
            boolean success = body != null && Boolean.TRUE.equals(body.get("success"));
            if (!success) {
                Object codes = body == null ? null : body.get("error-codes");
                log.warn("[turnstile] verification failed: {}", codes);
                throw ApiException.badRequest("人机验证未通过，请刷新后重试");
            }
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            log.error("[turnstile] verify request error: {}", e.getMessage());
            throw new ApiException(503, "人机验证服务暂时不可用，请稍后重试");
        }
    }
}
