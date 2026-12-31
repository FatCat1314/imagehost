package com.imgbed.web;

import com.imgbed.service.InternalService;
import com.imgbed.web.dto.Dtos.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * Edge-only endpoints. Reachable only with the X-Internal-Token header and never
 * exposed by the public reverse proxy.
 */
@RestController
@RequestMapping("/api/internal")
@RequiredArgsConstructor
public class InternalController {

    private final InternalService internalService;

    @PostMapping("/images/check")
    public ResponseEntity<InternalCheckRes> check(@RequestParam Long ownerId,
                                                  @Valid @RequestBody InternalCheckReq req) {
        return ResponseEntity.ok(internalService.check(ownerId, req.sha256().toLowerCase()));
    }

    @PostMapping("/images")
    public ResponseEntity<ImageDto> create(@Valid @RequestBody InternalCreateReq req) {
        return ResponseEntity.ok(internalService.create(req));
    }

    @GetMapping("/users/{id}/quota")
    public ResponseEntity<InternalQuotaRes> quota(@PathVariable Long id) {
        return ResponseEntity.ok(internalService.quota(id));
    }

    @PostMapping("/tokens/verify")
    public ResponseEntity<TokenVerifyRes> verify(@Valid @RequestBody TokenVerifyReq req) {
        return ResponseEntity.ok(internalService.verifyToken(req.token()));
    }

    @GetMapping("/images/{id}/access")
    public ResponseEntity<ImageAccessRes> access(@PathVariable Long id) {
        return ResponseEntity.ok(internalService.access(id));
    }

    @PostMapping("/images/{id}/view")
    public ResponseEntity<Map<String, String>> view(@PathVariable Long id, @RequestBody(required = false) ViewReq req) {
        internalService.view(id, req == null ? new ViewReq(null, null, null, null) : req);
        return ResponseEntity.ok(Map.of("message", "ok"));
    }
}
