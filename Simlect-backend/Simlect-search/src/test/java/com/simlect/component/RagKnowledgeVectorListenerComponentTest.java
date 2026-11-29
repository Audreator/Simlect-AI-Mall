package com.simlect.component;

import com.simlect.biz.RagDocumentService;
import com.simlect.constants.RabbitMQConfig;
import com.simlect.entity.dto.RagDocumentMqDTO;
import com.rabbitmq.client.Channel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RagKnowledgeVectorListenerComponentTest {

    @Mock
    private RagDocumentService ragDocumentService;
    @Mock
    private MqListenerHelper mqListenerHelper;
    @Mock
    private MqConsumeFailureRecorder mqConsumeFailureRecorder;

    @InjectMocks
    private RagKnowledgeVectorListenerComponent listener;

    private Message message() {
        MessageProperties properties = new MessageProperties();
        properties.setDeliveryTag(9L);
        return new Message(new byte[0], properties);
    }

    @Test
    void handleVectorSuccessAcks() throws Exception {
        Channel channel = mock(Channel.class);
        Message message = message();
        when(mqListenerHelper.tryBeginConsume(eq(message), anyLong())).thenReturn(true);

        listener.handleVector(new RagDocumentMqDTO("d1", "c1"), channel, message);

        verify(ragDocumentService).vectorizeChunk("d1", "c1");
        verify(mqListenerHelper).clearConsumeRetry(RabbitMQConfig.RAG_KNOWLEDGE_VECTOR_QUEUE, message);
        verify(channel).basicAck(9L, false);
    }

    @Test
    void handleVectorDuplicateAcksWithoutWork() throws Exception {
        Channel channel = mock(Channel.class);
        Message message = message();
        when(mqListenerHelper.tryBeginConsume(eq(message), anyLong())).thenReturn(false);

        listener.handleVector(new RagDocumentMqDTO("d1", "c1"), channel, message);

        verify(ragDocumentService, never()).vectorizeChunk(any(), any());
        verify(channel).basicAck(9L, false);
    }

    @Test
    void handleVectorMissingChunkIdGoesToDlq() throws Exception {
        Channel channel = mock(Channel.class);
        Message message = message();
        when(mqListenerHelper.tryBeginConsume(eq(message), anyLong())).thenReturn(true);

        listener.handleVector(new RagDocumentMqDTO("d1", null), channel, message);

        verify(mqConsumeFailureRecorder).record(eq(RabbitMQConfig.RAG_KNOWLEDGE_VECTOR_QUEUE), eq(message),
                any(), any(Exception.class));
        verify(channel).basicNack(9L, false, false);
    }

    @Test
    void handleVectorFailureMarksChunkAndNacks() throws Exception {
        Channel channel = mock(Channel.class);
        Message message = message();
        when(mqListenerHelper.tryBeginConsume(eq(message), anyLong())).thenReturn(true);
        org.mockito.Mockito.doThrow(new IllegalStateException("embedding down"))
                .when(ragDocumentService).vectorizeChunk("d1", "c1");

        listener.handleVector(new RagDocumentMqDTO("d1", "c1"), channel, message);

        verify(ragDocumentService).markVectorFailed(eq("d1"), eq("c1"), any());
        verify(mqListenerHelper).nackWithRetryOrDlq(eq(channel), eq(9L), eq(message),
                eq(RabbitMQConfig.RAG_KNOWLEDGE_VECTOR_QUEUE), any(), any(Exception.class));
    }

    @Test
    void handleVectorDeadRecordsAndAcks() throws Exception {
        Channel channel = mock(Channel.class);
        Message message = message();

        listener.handleVectorDead(new RagDocumentMqDTO("d1", "c1"), channel, message);

        verify(mqConsumeFailureRecorder).record(eq(RabbitMQConfig.RAG_KNOWLEDGE_VECTOR_DEAD_QUEUE), eq(message),
                any(), any(Exception.class));
        verify(channel).basicAck(9L, false);
    }
}
