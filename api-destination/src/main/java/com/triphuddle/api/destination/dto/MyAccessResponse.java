package com.triphuddle.api.destination.dto;

import java.util.List;

/**
 * The caller's access to the service, on their own and through each of their groups.
 *
 * @param self their own license's access and quota
 * @param groups each group they are a member of, with the group's license's access and quota
 */
public record MyAccessResponse(
        AccessResponse self,
        List<AccessResponse> groups
) {
}
