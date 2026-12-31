package com.imgbed.web;

import com.imgbed.security.AuthUser;
import com.imgbed.service.TokenService;
import com.imgbed.web.dto.Dtos.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/tokens")
@RequiredArgsConstructor
public class TokenController {

    private final TokenService tokenService;

    @GetMapping
    public ResponseEntity<List<TokenDto>> list(@AuthenticationPrincipal AuthUser user) {
        return ResponseEntity.ok(tokenService.list(user.id()));
    }

    @PostMapping
    public ResponseEntity<TokenCreatedRes> create(@AuthenticationPrincipal AuthUser user,
                                                  @Valid @RequestBody TokenCreateReq req) {
        return ResponseEntity.ok(tokenService.create(user.id(), req));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Map<String, String>> delete(@AuthenticationPrincipal AuthUser user, @PathVariable Long id) {
        tokenService.delete(user.id(), id);
        return ResponseEntity.ok(Map.of("message", "Token 已删除"));
    }
}
