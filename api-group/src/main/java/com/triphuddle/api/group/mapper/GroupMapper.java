package com.triphuddle.api.group.mapper;

import com.triphuddle.api.group.dto.CreateGroupRequest;
import com.triphuddle.api.group.dto.GroupResponse;
import com.triphuddle.api.group.dto.UpdateGroupRequest;
import com.triphuddle.api.group.entity.Group;
import com.triphuddle.common.mapper.BaseMapper;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

/**
 * Maps {@link Group} to and from its request and response DTOs.
 */
@Mapper(componentModel = "spring")
public interface GroupMapper extends BaseMapper<Group, CreateGroupRequest, UpdateGroupRequest, GroupResponse> {

    // The picture's signed URLs are filled in by GroupPictureService.
    @Override
    @Mapping(target = "pictureUrl", ignore = true)
    @Mapping(target = "pictureSizes", ignore = true)
    GroupResponse toResponse(Group group);

    @Override
    @Mapping(target = "createdByUserId", ignore = true)
    void createEntityFromRequest(@MappingTarget Group group, CreateGroupRequest request);

    // The entity was loaded by this ID; copying it again could only ever re-key the row.
    @Override
    @Mapping(target = "createdByUserId", ignore = true)
    @Mapping(target = "id", ignore = true)
    void updateEntityFromRequest(@MappingTarget Group group, UpdateGroupRequest request);
}
