package com.triphuddle.common.picture;

import com.google.cloud.storage.Blob;
import com.google.cloud.storage.BlobId;
import com.google.cloud.storage.BlobInfo;
import com.google.cloud.storage.HttpMethod;
import com.google.cloud.storage.Storage;
import com.google.cloud.storage.StorageException;
import com.triphuddle.common.config.StorageBucketProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.net.URL;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Pictures in a private Cloud Storage bucket: signed upload URLs for the originals, the processed JPEGs, and signed
 * download URLs for them. Without a bucket, uploads are refused and nothing is served.
 */
@Slf4j
public class PictureStorage {

    /** The types a picture may be uploaded as. */
    public static final Set<String> CONTENT_TYPES = Set.of("image/jpeg", "image/png", "image/webp");

    private static final String CONTENT_LENGTH_RANGE_HEADER = "x-goog-content-length-range";

    private final Storage storage;
    private final StorageBucketProperties settings;

    /**
     * Keep pictures in a bucket.
     *
     * @param storage the client, or null when no bucket is configured
     * @param settings the bucket and its URL lifetimes
     */
    public PictureStorage(Storage storage, StorageBucketProperties settings) {
        this.storage = storage;
        this.settings = settings;
    }

    /**
     * Whether pictures can be uploaded.
     *
     * @return true with a bucket
     */
    public boolean isEnabled() {
        return storage != null && settings != null && settings.isEnabled();
    }

    /**
     * Create a signed URL to upload one picture, which Cloud Storage only accepts with the declared type and at most
     * the declared size.
     *
     * @param objectPath where it goes
     * @param contentType its type, one of {@link #CONTENT_TYPES}
     * @param sizeBytes its size
     * @param maxBytes the largest allowed
     * @return the URL and what to send with it
     * @throws IllegalStateException without a bucket, or for another type or a larger file
     */
    public PictureUploadUrl createUploadUrl(String objectPath, String contentType, long sizeBytes, long maxBytes) {
        requireEnabled();
        if (!CONTENT_TYPES.contains(contentType)) {
            throw new IllegalStateException("A picture is a JPEG, PNG or WebP file");
        }
        if (sizeBytes <= 0 || sizeBytes > maxBytes) {
            throw new IllegalStateException("A picture has at most %d bytes".formatted(maxBytes));
        }
        String range = "0," + sizeBytes;
        URL url = storage.signUrl(BlobInfo.newBuilder(settings.bucket(), objectPath).setContentType(contentType).build(),
                settings.uploadUrlTtlMinutes(), TimeUnit.MINUTES,
                Storage.SignUrlOption.httpMethod(HttpMethod.PUT),
                Storage.SignUrlOption.withV4Signature(),
                Storage.SignUrlOption.withContentType(),
                Storage.SignUrlOption.withExtHeaders(Map.of(CONTENT_LENGTH_RANGE_HEADER, range)));
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Content-Type", contentType);
        headers.put(CONTENT_LENGTH_RANGE_HEADER, range);
        return new PictureUploadUrl(url.toString(), HttpMethod.PUT.name(), headers, objectPath,
                Instant.now().plus(settings.uploadUrlTtlMinutes(), ChronoUnit.MINUTES));
    }

    /**
     * Read an uploaded original.
     *
     * @param objectPath where it was uploaded
     * @param maxBytes the largest allowed
     * @return its bytes
     * @throws IllegalStateException without a bucket, or if it is missing, too large or not a picture type
     */
    public byte[] readUploaded(String objectPath, long maxBytes) {
        requireEnabled();
        Blob blob = storage.get(BlobId.of(settings.bucket(), objectPath));
        if (blob == null) {
            throw new IllegalStateException("Nothing was uploaded to %s".formatted(objectPath));
        }
        if (blob.getSize() == null || blob.getSize() > maxBytes) {
            throw new IllegalStateException("A picture has at most %d bytes".formatted(maxBytes));
        }
        // Set.of refuses to look up null, so an untyped upload is checked first.
        if (blob.getContentType() == null || !CONTENT_TYPES.contains(blob.getContentType())) {
            throw new IllegalStateException("A picture is a JPEG, PNG or WebP file");
        }
        return blob.getContent();
    }

    /**
     * Store a processed JPEG.
     *
     * @param objectPath where it goes
     * @param jpeg the picture
     */
    public void storeJpeg(String objectPath, byte[] jpeg) {
        requireEnabled();
        storage.create(BlobInfo.newBuilder(settings.bucket(), objectPath).setContentType("image/jpeg").build(), jpeg);
    }

    /**
     * Delete pictures, skipping those already gone; a failure is logged, not thrown, so it never undoes a change.
     *
     * @param objectPaths the paths; nulls are skipped
     */
    public void deleteQuietly(Collection<String> objectPaths) {
        if (!isEnabled()) {
            return;
        }
        for (String objectPath : objectPaths.stream().filter(Objects::nonNull).toList()) {
            try {
                storage.delete(BlobId.of(settings.bucket(), objectPath));
            } catch (StorageException e) {
                log.warn("Could not delete picture [objectPath={}]", objectPath, e);
            }
        }
    }

    /**
     * Delete pictures once the current transaction commits, so a rolled-back change still has its pictures; outside
     * a transaction, at once.
     *
     * @param objectPaths the paths; nulls are skipped
     */
    public void deleteAfterCommit(Collection<String> objectPaths) {
        List<String> paths = objectPaths.stream().filter(Objects::nonNull).toList();
        if (paths.isEmpty()) {
            return;
        }
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            deleteQuietly(paths);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                deleteQuietly(paths);
            }
        });
    }

    /**
     * Create a signed URL to show a picture.
     *
     * @param objectPath the path, or null
     * @return the URL, or empty without a path or a bucket, or if signing failed
     */
    public Optional<String> downloadUrl(String objectPath) {
        if (objectPath == null || !isEnabled()) {
            return Optional.empty();
        }
        try {
            return Optional.of(storage.signUrl(BlobInfo.newBuilder(settings.bucket(), objectPath).build(),
                    settings.downloadUrlTtlMinutes(), TimeUnit.MINUTES, Storage.SignUrlOption.withV4Signature())
                    .toString());
        } catch (StorageException | IllegalStateException e) {
            // One unsignable picture must not break a whole page of users.
            log.warn("Could not sign picture URL [objectPath={}]", objectPath, e);
            return Optional.empty();
        }
    }

    private void requireEnabled() {
        if (!isEnabled()) {
            throw new IllegalStateException("Picture uploads are not enabled on this server");
        }
    }
}
