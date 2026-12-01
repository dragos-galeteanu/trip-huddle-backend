package com.triphuddle.api.group.config;

import com.triphuddle.common.config.StorageBucketProperties;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings under {@code app.group}: the bucket group pictures are uploaded to.
 *
 * @param pictures the bucket, the largest upload and how long its URLs last
 */
@ConfigurationProperties(prefix = "app.group")
public record GroupPictureProperties(StorageBucketProperties pictures) {
}
