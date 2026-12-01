package com.triphuddle.api.user.security;

import com.triphuddle.common.security.BaseAuthorizationPolicy;
import com.triphuddle.api.user.dto.RegisterRequest;
import com.triphuddle.api.user.dto.UpdateUserRequest;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * A user is readable by any signed-in user and listed by staff; a user is changed by themselves or by Admin or Support.
 */
@Component("UserPolicy")
public class UserAuthorizationPolicy implements BaseAuthorizationPolicy<RegisterRequest, UpdateUserRequest, UUID> {

    @Override
    public boolean canCreate(Authentication authentication, RegisterRequest registerRequest) {
        return false;
    }

    @Override
    public boolean canGetById(Authentication authentication, UUID id) {
        return true;
    }

    /**
     * Only staff list every user's users: others find people through the groups and chats they share.
     *
     * @param authentication the caller
     * @return true for Admin, Support and Inspector
     */
    @Override
    public boolean canGetAll(Authentication authentication) {
        return isAdminOrSupportOrInspector(authentication);
    }

    /**
     * Any signed-in user may look up names and pictures, as they may read single users.
     *
     * @param authentication the caller
     * @return true if the caller is signed in
     */
    public boolean canGetSummaries(Authentication authentication) {
        return isAuthenticated(authentication);
    }

    /**
     * Any signed-in user manages their own pictures.
     *
     * @param authentication the caller
     * @return true if the caller is signed in
     */
    public boolean canManageOwnPictures(Authentication authentication) {
        return isAuthenticated(authentication);
    }

    /**
     * Admin and Support remove anyone's pictures, for moderation.
     *
     * @param authentication the caller
     * @return true for Admin and Support
     */
    public boolean canModeratePictures(Authentication authentication) {
        return isAdminOrSupport(authentication);
    }

    @Override
    public boolean canUpdate(Authentication authentication, UpdateUserRequest updateUserRequest) {
        return isAdminOrSupport(authentication) || isCurrentUser(authentication, updateUserRequest.getId());
    }

    @Override
    public boolean canDelete(Authentication authentication, UUID id) {
        return isCurrentUser(authentication, id);
    }
}
