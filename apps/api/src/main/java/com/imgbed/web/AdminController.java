package com.imgbed.web;

import com.imgbed.security.AuthUser;
import com.imgbed.service.AdminService;
import com.imgbed.service.ImageService;
import com.imgbed.service.RankService;
import com.imgbed.web.dto.Dtos.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminController {

    private final AdminService adminService;
    private final ImageService imageService;
    private final RankService rankService;

    @GetMapping("/stats")
    public ResponseEntity<StatsRes> stats() {
        return ResponseEntity.ok(adminService.stats());
    }

    @GetMapping("/users")
    public ResponseEntity<PageRes<UserDto>> users(@RequestParam(required = false) String keyword,
                                                  @RequestParam(defaultValue = "1") int page,
                                                  @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(adminService.listUsers(keyword, page, size));
    }

    @GetMapping("/users/{id}")
    public ResponseEntity<UserDto> user(@PathVariable Long id) {
        return ResponseEntity.ok(adminService.user(id));
    }

    @PatchMapping("/users/{id}")
    public ResponseEntity<UserDto> updateUser(@AuthenticationPrincipal AuthUser actor, @PathVariable Long id,
                                              @Valid @RequestBody AdminUserUpdateReq req) {
        return ResponseEntity.ok(adminService.updateUser(actor.id(), id, req));
    }

    @DeleteMapping("/users/{id}")
    public ResponseEntity<AdminUserDeleteRes> deleteUser(@AuthenticationPrincipal AuthUser actor,
                                                         @PathVariable Long id) {
        return ResponseEntity.ok(adminService.deleteUser(actor.id(), id));
    }

    @GetMapping("/images")
    public ResponseEntity<PageRes<ImageDto>> images(@RequestParam(required = false) Long ownerId,
                                                    @RequestParam(required = false) String keyword,
                                                    @RequestParam(defaultValue = "1") int page,
                                                    @RequestParam(defaultValue = "24") int size) {
        return ResponseEntity.ok(imageService.adminList(ownerId, keyword, page, size));
    }

    @GetMapping("/logs")
    public ResponseEntity<PageRes<AccessLogDto>> logs(@RequestParam(required = false) Long ownerId,
                                                      @RequestParam(defaultValue = "1") int page,
                                                      @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(adminService.logs(ownerId, page, size));
    }

    @GetMapping("/ranks")
    public ResponseEntity<RanksRes> ranks(@RequestParam(defaultValue = "180") int days,
                                          @RequestParam(defaultValue = "20") int limit,
                                          @RequestParam(required = false) Long from,
                                          @RequestParam(required = false) Long to) {
        return ResponseEntity.ok(rankService.ranks(days, limit, from, to));
    }
}
