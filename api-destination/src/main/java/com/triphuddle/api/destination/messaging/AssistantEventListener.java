package com.triphuddle.api.destination.messaging;

import com.triphuddle.amqp.chat.AssistantRequestedContract;
import com.triphuddle.amqp.chat.AssistantRequestedEvent;
import com.triphuddle.api.destination.trip.AssistantService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/**
 * Takes questions to Huddle AI from group chats.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AssistantEventListener {

    private final AssistantService assistantService;

    /**
     * Answer a question, or say why it can't be.
     *
     * @param event the question
     */
    @RabbitListener(queues = AssistantRequestedContract.ASSISTANT_REQUESTED_QUEUE_NAME,
            containerFactory = "simpleRabbitListenerContainerFactory")
    public void onRequested(AssistantRequestedEvent event) {
        log.info("Received Huddle AI request [requestId={}, groupId={}]", event.requestId(), event.groupId());
        assistantService.onRequested(event);
    }
}
