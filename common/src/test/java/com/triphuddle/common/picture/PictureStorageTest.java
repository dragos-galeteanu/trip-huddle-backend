package com.triphuddle.common.picture;

import com.google.cloud.storage.Blob;
import com.google.cloud.storage.BlobId;
import com.google.cloud.storage.BlobInfo;
import com.google.cloud.storage.Storage;
import com.google.cloud.storage.StorageException;
import com.triphuddle.common.config.StorageBucketProperties;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.net.URL;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;

/**
 * Uploads are signed for picture types and sizes only, originals are checked when read back, and serving or
 * deleting never fails a request.
 */
class PictureStorageTest {

    private final Storage storage = mock(Storage.class);
    private final PictureStorage pictures = new PictureStorage(storage,
            new StorageBucketProperties("project", "pictures", 0, 15, 360));

    @Test
    void anUploadUrlIsSignedForTheDeclaredTypeAndSize() throws Exception {
        given(storage.signUrl(any(BlobInfo.class), anyLong(), any(), any(Storage.SignUrlOption[].class)))
                .willReturn(new URL("https://storage.example/upload"));

        PictureUploadUrl url = pictures.createUploadUrl("users/1/PROFILE/x", "image/png", 1000, 5000);

        assertThat(url.uploadUrl()).isEqualTo("https://storage.example/upload");
        assertThat(url.method()).isEqualTo("PUT");
        assertThat(url.requiredHeaders()).containsEntry("Content-Type", "image/png")
                .containsEntry("x-goog-content-length-range", "0,1000");
        assertThat(url.objectPath()).isEqualTo("users/1/PROFILE/x");
        assertThatThrownBy(() -> pictures.createUploadUrl("p", "image/gif", 10, 5000))
                .hasMessageContaining("JPEG, PNG or WebP");
        assertThatThrownBy(() -> pictures.createUploadUrl("p", "image/png", 5001, 5000)).hasMessageContaining("5000");
        assertThatThrownBy(() -> pictures.createUploadUrl("p", "image/png", 0, 5000)).hasMessageContaining("5000");
    }

    @Test
    void anOriginalIsReadOnlyIfItIsThereSmallEnoughAndAPicture() {
        Blob blob = mock(Blob.class);
        given(blob.getSize()).willReturn(10L);
        given(blob.getContentType()).willReturn("image/webp");
        given(blob.getContent()).willReturn(new byte[] {1, 2});
        given(storage.get(BlobId.of("pictures", "ok"))).willReturn(blob);
        Blob large = mock(Blob.class);
        given(large.getSize()).willReturn(10_000L);
        given(storage.get(BlobId.of("pictures", "large"))).willReturn(large);
        Blob text = mock(Blob.class);
        given(text.getSize()).willReturn(10L);
        given(text.getContentType()).willReturn("text/plain");
        given(storage.get(BlobId.of("pictures", "text"))).willReturn(text);
        Blob unsized = mock(Blob.class);
        given(unsized.getSize()).willReturn(null);
        given(storage.get(BlobId.of("pictures", "unsized"))).willReturn(unsized);
        Blob untyped = mock(Blob.class);
        given(untyped.getSize()).willReturn(10L);
        given(storage.get(BlobId.of("pictures", "untyped"))).willReturn(untyped);

        assertThat(pictures.readUploaded("ok", 100)).containsExactly(1, 2);
        assertThatThrownBy(() -> pictures.readUploaded("missing", 100)).hasMessageContaining("Nothing was uploaded");
        assertThatThrownBy(() -> pictures.readUploaded("large", 100)).hasMessageContaining("at most 100");
        assertThatThrownBy(() -> pictures.readUploaded("unsized", 100)).hasMessageContaining("at most 100");
        assertThatThrownBy(() -> pictures.readUploaded("text", 100)).hasMessageContaining("JPEG, PNG or WebP");
        assertThatThrownBy(() -> pictures.readUploaded("untyped", 100)).hasMessageContaining("JPEG, PNG or WebP");
    }

    @Test
    void jpegsAreStoredAsJpegsAndDeletedQuietly() {
        pictures.storeJpeg("users/1/PROFILE/a-512.jpg", new byte[] {9});
        willThrow(new StorageException(500, "down")).given(storage).delete(BlobId.of("pictures", "b"));

        pictures.deleteQuietly(Arrays.asList("a", null, "b", "c"));

        then(storage).should().create(BlobInfo.newBuilder("pictures", "users/1/PROFILE/a-512.jpg")
                .setContentType("image/jpeg").build(), new byte[] {9});
        then(storage).should().delete(BlobId.of("pictures", "a"));
        then(storage).should().delete(BlobId.of("pictures", "c"));
    }

    @Test
    void deletingAfterCommitWaitsForTheCommitAndHappensAtOnceOutsideATransaction() {
        TransactionSynchronizationManager.initSynchronization();
        try {
            pictures.deleteAfterCommit(Arrays.asList("later", null));
            then(storage).shouldHaveNoInteractions();
            TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
            then(storage).should().delete(BlobId.of("pictures", "later"));
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }

        pictures.deleteAfterCommit(List.of("now"));
        pictures.deleteAfterCommit(Arrays.asList((String) null));
        then(storage).should().delete(BlobId.of("pictures", "now"));
    }

    @Test
    void downloadUrlsAreSignedAndAFailureShowsNothing() throws Exception {
        given(storage.signUrl(any(BlobInfo.class), anyLong(), any(), any(Storage.SignUrlOption[].class)))
                .willReturn(new URL("https://storage.example/a")).willThrow(new StorageException(500, "down"));

        assertThat(pictures.downloadUrl("a")).contains("https://storage.example/a");
        assertThat(pictures.downloadUrl("b")).isEmpty();
        assertThat(pictures.downloadUrl(null)).isEmpty();
    }

    @Test
    void withoutABucketUploadsAreRefusedAndNothingIsServedOrDeleted() {
        PictureStorage off = new PictureStorage(null, new StorageBucketProperties("p", "", 0, 15, 360));
        PictureStorage noBucket = new PictureStorage(storage, new StorageBucketProperties("p", " ", 0, 15, 360));
        PictureStorage noSettings = new PictureStorage(storage, null);

        assertThat(off.isEnabled() || noBucket.isEnabled() || noSettings.isEnabled()).isFalse();
        assertThatThrownBy(() -> off.createUploadUrl("p", "image/png", 1, 2)).hasMessageContaining("not enabled");
        assertThatThrownBy(() -> off.readUploaded("p", 2)).hasMessageContaining("not enabled");
        assertThatThrownBy(() -> off.storeJpeg("p", new byte[0])).hasMessageContaining("not enabled");
        assertThat(off.downloadUrl("p")).isEmpty();
        noBucket.deleteQuietly(List.of("p"));
        then(storage).shouldHaveNoInteractions();
    }
}
