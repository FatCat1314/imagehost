package com.imgbed.web;

import com.imgbed.security.AuthUser;
import com.imgbed.service.AlbumService;
import com.imgbed.web.dto.Dtos.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/albums")
@RequiredArgsConstructor
public class AlbumController {

    private final AlbumService albumService;

    @GetMapping
    public ResponseEntity<List<AlbumDto>> list(@AuthenticationPrincipal AuthUser user) {
        return ResponseEntity.ok(albumService.list(user.id()));
    }

    @PostMapping
    public ResponseEntity<AlbumDto> create(@AuthenticationPrincipal AuthUser user,
                                           @Valid @RequestBody AlbumReq req) {
        return ResponseEntity.ok(albumService.create(user.id(), req));
    }

    @PatchMapping("/{id}")
    public ResponseEntity<AlbumDto> update(@AuthenticationPrincipal AuthUser user, @PathVariable Long id,
                                           @Valid @RequestBody AlbumReq req) {
        return ResponseEntity.ok(albumService.update(user.id(), id, req));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Map<String, String>> delete(@AuthenticationPrincipal AuthUser user, @PathVariable Long id) {
        albumService.delete(user.id(), id);
        return ResponseEntity.ok(Map.of("message", "相册已删除"));
    }
}
