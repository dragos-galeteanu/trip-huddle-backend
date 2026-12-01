package com.triphuddle.api.user.dto;

import com.triphuddle.amqp.notification.NotificationType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Changes to which notifications a user gets; kinds and channels not mentioned stay as they are.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class UpdateNotificationSettingsRequest {

    @NotEmpty(message = "Give at least one setting")
    @Valid
    private List<Setting> settings;

    /**
     * One kind of notification: a channel left null keeps its setting.
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Setting {

        @NotNull(message = "Each setting needs a type")
        private NotificationType type;

        private Boolean isPushEnabled;

        private Boolean isEmailEnabled;
    }
}
