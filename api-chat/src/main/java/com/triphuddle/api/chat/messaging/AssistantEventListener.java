package com.triphuddle.api.chat.messaging;

import com.triphuddle.amqp.destination.AssistantRepliedContract;
import com.triphuddle.amqp.destination.AssistantRepliedEvent;
import com.triphuddle.api.chat.service.AssistantService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/**
 * Takes Huddle AI's answers from api-destination.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AssistantEventListener {

    private final AssistantService assistantService;

    /**
     * Fill in Huddle AI's message with its answer.
     *
     * @param event the answer
     */
    @RabbitListener(queues = AssistantRepliedContract.ASSISTANT_REPLIED_QUEUE_NAME,
            containerFactory = "simpleRabbitListenerContainerFactory")
    public void onReplied(AssistantRepliedEvent event) {
        log.info("Received Huddle AI answer [requestId={}, status={}]", event.requestId(), event.status());
        assistantService.onReplied(event);
    }
}
