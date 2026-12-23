package com.ridei.sessions.infrastructure.adapter.in.rest;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.ridei.sessions.application.port.in.NoticesUseCase;
import com.ridei.sessions.domain.model.NoticeType;
import com.ridei.sessions.domain.model.RiderId;

import io.swagger.v3.oas.annotations.Operation;

/** Avisos dins de l'app (C§1.12): no són notificacions push. */
@RestController
@RequestMapping("/api/v1/sessions/notices")
public class NoticeController {

    public record NoticeDTO(UUID id, NoticeType type, List<UUID> sessionIds, Instant createdAt) {}

    private final NoticesUseCase notices;

    public NoticeController(NoticesUseCase notices) {
        this.notices = notices;
    }

    @Operation(summary = "My unread notices", description = "Most recent first.")
    @GetMapping
    public List<NoticeDTO> unread(Authentication authentication) {
        return notices.unread(rider(authentication)).stream()
            .map(n -> new NoticeDTO(n.id(), n.type(), n.sessionIds().stream().map(s -> s.value()).toList(), n.createdAt()))
            .toList();
    }

    @Operation(summary = "Mark a notice as read", description = "Idempotent: 204 also if it was already read. 404 if it does not exist or is another rider's.")
    @PostMapping("/{noticeId}/ack")
    public ResponseEntity<Void> acknowledge(@PathVariable String noticeId, Authentication authentication) {
        notices.acknowledge(rider(authentication), uuid(noticeId));
        return ResponseEntity.noContent().build();
    }

    private static UUID uuid(String value) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("noticeId is not a valid UUID");
        }
    }

    private static RiderId rider(Authentication authentication) {
        return RiderId.of(authentication.getName());
    }
}
