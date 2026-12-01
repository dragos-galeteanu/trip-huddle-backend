package com.triphuddle.api.user.config;

import com.google.cloud.storage.Storage;
import com.triphuddle.common.config.BaseStorageConfig;
import com.triphuddle.common.picture.PictureStorage;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.IOException;

/**
 * The Cloud Storage client for profile and cover pictures, created only when a bucket is configured.
 */
@Configuration
public class StorageConfig implements BaseStorageConfig {

    /**
     * Registers the storage client for the pictures bucket as a bean.
     *
     * @param properties the picture settings
     * @return the storage client
     * @throws IOException if the application default credentials cannot be read
     */
    @Bean
    @ConditionalOnExpression("!'${app.user.pictures.bucket:}'.isBlank()")
    public Storage storage(UserPictureProperties properties) throws IOException {
        return BaseStorageConfig.super.storage(properties.pictures());
    }

    /**
     * Registers the pictures, which refuse uploads when no bucket is configured.
     *
     * @param storage the storage client, if there is one
     * @param properties the picture settings
     * @return the pictures
     */
    @Bean
    public PictureStorage pictureStorage(ObjectProvider<Storage> storage, UserPictureProperties properties) {
        return new PictureStorage(storage.getIfAvailable(), properties.pictures());
    }
}
