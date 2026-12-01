package com.triphuddle.api.chat.security;

import com.triphuddle.common.security.BaseAuthorizationPolicy;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

/**
 * Every signed-in user reads their own activity feed, and only theirs: the feed is filtered by the caller.
 */
@Component("ActivityPolicy")
public class ActivityAuthorizationPolicy implements BaseAuthorizationPolicy<Void, Void, String> {

    @Override
    public boolean canCreate(Authentication authentication, Void request) {
        return false;
    }

    @Override
    public boolean canGetById(Authentication authentication, String id) {
        return false;
    }

    /**
     * Check if the user may read their own feed.
     *
     * @param authentication the authentication object
     * @return true if they are signed in
     */
    @Override
    public boolean canGetAll(Authentication authentication) {
        return isAuthenticated(authentication);
    }

    @Override
    public boolean canUpdate(Authentication authentication, Void request) {
        return false;
    }

    @Override
    public boolean canDelete(Authentication authentication, String id) {
        return false;
    }

    @Override
    public boolean canDisable(Authentication authentication) {
        return false;
    }
}
