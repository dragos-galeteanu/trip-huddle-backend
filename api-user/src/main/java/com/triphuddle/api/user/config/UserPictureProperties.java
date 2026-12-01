package com.triphuddle.api.user.config;

import com.triphuddle.common.config.StorageBucketProperties;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings under {@code app.user}: the bucket profile and cover pictures are uploaded to.
 *
 * @param pictures the bucket, the largest upload (a cover's) and how long its URLs last
 */
@ConfigurationProperties(prefix = "app.user")
public record UserPictureProperties(StorageBucketProperties pictures) {
}
