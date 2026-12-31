package com.imgbed.web;

import com.imgbed.security.AuthUser;
import com.imgbed.service.ImageService;
import com.imgbed.web.dto.Dtos.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/images")
@RequiredArgsConstructor
public class ImageController {

    private final ImageService imageService;

    @GetMapping
    public ResponseEntity<PageRes<ImageDto>> list(@AuthenticationPrincipal AuthUser user,
                                                  @RequestParam(required = false) Long albumId,
                                                  @RequestParam(required = false) String keyword,
                                                  @RequestParam(defaultValue = "1") int page,
                                                  @RequestParam(defaultValue = "24") int size) {
        return ResponseEntity.ok(imageService.list(user, albumId, keyword, page, size));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ImageDto> get(@AuthenticationPrincipal AuthUser user, @PathVariable Long id) {
        return ResponseEntity.ok(imageService.get(user, id));
    }

    @PatchMapping("/{id}")
    public ResponseEntity<ImageDto> update(@AuthenticationPrincipal AuthUser user, @PathVariable Long id,
                                           @Valid @RequestBody UpdateImageReq req) {
        return ResponseEntity.ok(imageService.update(user, id, req));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<DeleteRes> delete(@AuthenticationPrincipal AuthUser user, @PathVariable Long id) {
        return ResponseEntity.ok(imageService.delete(user, id));
    }

    @PostMapping("/batch-delete")
    public ResponseEntity<DeleteRes> batchDelete(@AuthenticationPrincipal AuthUser user,
                                                 @Valid @RequestBody BatchDeleteReq req) {
        return ResponseEntity.ok(imageService.batchDelete(user, req.ids()));
    }
}
