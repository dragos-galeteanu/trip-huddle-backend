package com.triphuddle.api.group.security;

import com.triphuddle.api.group.dto.CreateGroupRequest;
import com.triphuddle.api.group.dto.UpdateGroupRequest;
import com.triphuddle.common.security.BaseAuthorizationPolicy;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Any signed-in user can create a group; members see it, its Admins change it, staff oversee all.
 */
@Component("GroupPolicy")
@RequiredArgsConstructor
public class GroupAuthorizationPolicy implements BaseAuthorizationPolicy<CreateGroupRequest, UpdateGroupRequest, UUID> {

    private final GroupAccess groupAccess;

    @Override
    public boolean canCreate(Authentication authentication, CreateGroupRequest createGroupRequest) {
        return isAuthenticated(authentication);
    }

    @Override
    public boolean canGetById(Authentication authentication, UUID id) {
        return isAdminOrSupportOrInspector(authentication) || groupAccess.isGroupMember(authentication, id);
    }

    @Override
    public boolean canGetAll(Authentication authentication) {
        return isAdminOrSupportOrInspector(authentication);
    }

    /**
     * Check if the user can list the groups they belong to.
     *
     * @param authentication the authentication object
     * @return true if the user is signed in, false otherwise
     */
    public boolean canGetMine(Authentication authentication) {
        return isAuthenticated(authentication);
    }

    @Override
    public boolean canUpdate(Authentication authentication, UpdateGroupRequest updateGroupRequest) {
        return isAdminOrSupport(authentication) || groupAccess.isGroupAdmin(authentication, updateGroupRequest.getId());
    }

    /**
     * Check if the user may set the group's picture: its Admins.
     *
     * @param authentication the authentication object
     * @param id the ID of the group
     * @return true for an Admin of the group
     */
    public boolean canManagePicture(Authentication authentication, UUID id) {
        return groupAccess.isGroupAdmin(authentication, id);
    }

    /**
     * Check if the user may remove the group's picture: its Admins, and Admin and Support for moderation.
     *
     * @param authentication the authentication object
     * @param id the ID of the group
     * @return true for them
     */
    public boolean canRemovePicture(Authentication authentication, UUID id) {
        return isAdminOrSupport(authentication) || groupAccess.isGroupAdmin(authentication, id);
    }

    @Override
    public boolean canDelete(Authentication authentication, UUID id) {
        return groupAccess.isGroupAdmin(authentication, id);
    }
}
