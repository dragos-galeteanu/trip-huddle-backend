package com.triphuddle.api.chat.controller;

import com.triphuddle.api.chat.dto.ContactResponse;
import com.triphuddle.api.chat.service.ContactService;
import com.triphuddle.common.dto.CursorPaginated;
import com.triphuddle.common.filter.CursorPaginationFilter;
import com.triphuddle.common.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The people the caller may start a private chat with, under {@code /api/v1/chats/contacts}.
 */
@RestController
@RequestMapping("/api/v1/chats/contacts")
@RequiredArgsConstructor
@Tag(name = "Contacts")
public class ContactController {

    private final ContactService contactService;

    /**
     * Get a page of the caller's contacts: everyone who shares one of their groups' chats.
     *
     * @param filter the cursor and page size
     * @param authentication the caller
     * @return a page of contacts, by user ID
     */
    @GetMapping
    @Operation(summary = "Get the people I may start a private chat with")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<CursorPaginated<ContactResponse>> mine(@Valid @ModelAttribute CursorPaginationFilter filter,
                                                                 Authentication authentication) {
        return ResponseEntity.ok(contactService.contactsOf(SecurityUtils.extractUserId(authentication), filter));
    }
}
