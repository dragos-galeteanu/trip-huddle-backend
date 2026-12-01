package com.triphuddle.common.picture;

import java.time.Instant;
import java.util.Map;

/**
 * Where and how to upload a picture, and the path to send back once it is uploaded.
 *
 * @param uploadUrl the signed URL to PUT the file to
 * @param method always PUT
 * @param requiredHeaders headers the upload must carry exactly, or Cloud Storage refuses it
 * @param objectPath the path to send back
 * @param expiresAt when the URL stops working
 */
public record PictureUploadUrl(String uploadUrl, String method, Map<String, String> requiredHeaders,
                               String objectPath, Instant expiresAt) {
}
