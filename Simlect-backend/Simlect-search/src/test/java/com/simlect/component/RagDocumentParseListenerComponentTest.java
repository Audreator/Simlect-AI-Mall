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
class RagDocumentParseListenerComponentTest {

    @Mock
    private RagDocumentService ragDocumentService;
    @Mock
    private MqListenerHelper mqListenerHelper;
    @Mock
    private MqConsumeFailureRecorder mqConsumeFailureRecorder;

    @InjectMocks
    private RagDocumentParseListenerComponent listener;

    private Message message() {
        MessageProperties properties = new MessageProperties();
        properties.setDeliveryTag(7L);
        return new Message(new byte[0], properties);
    }

    @Test
    void handleParseSuccessAcks() throws Exception {
        Channel channel = mock(Channel.class);
        Message message = message();
        when(mqListenerHelper.tryBeginConsume(eq(message), anyLong())).thenReturn(true);

        listener.handleParse(new RagDocumentMqDTO("d1", null), channel, message);

        verify(ragDocumentService).parseDocument("d1");
        verify(mqListenerHelper).clearConsumeRetry(RabbitMQConfig.RAG_DOC_PARSE_QUEUE, message);
        verify(channel).basicAck(7L, false);
    }

    @Test
    void handleParseDuplicateAcksWithoutWork() throws Exception {
        Channel channel = mock(Channel.class);
        Message message = message();
        when(mqListenerHelper.tryBeginConsume(eq(message), anyLong())).thenReturn(false);

        listener.handleParse(new RagDocumentMqDTO("d1", null), channel, message);

        verify(ragDocumentService, never()).parseDocument(any());
        verify(channel).basicAck(7L, false);
    }

    @Test
    void handleParseEmptyPayloadGoesToDlq() throws Exception {
        Channel channel = mock(Channel.class);
        Message message = message();
        when(mqListenerHelper.tryBeginConsume(eq(message), anyLong())).thenReturn(true);

        listener.handleParse(null, channel, message);

        verify(mqConsumeFailureRecorder).record(eq(RabbitMQConfig.RAG_DOC_PARSE_QUEUE), eq(message),
                eq(null), any(Exception.class));
        verify(channel).basicNack(7L, false, false);
    }

    @Test
    void handleParseFailureMarksDocAndNacks() throws Exception {
        Channel channel = mock(Channel.class);
        Message message = message();
        when(mqListenerHelper.tryBeginConsume(eq(message), anyLong())).thenReturn(true);
        org.mockito.Mockito.doThrow(new IllegalStateException("解析失败"))
                .when(ragDocumentService).parseDocument("d1");

        listener.handleParse(new RagDocumentMqDTO("d1", null), channel, message);

        verify(ragDocumentService).markParseFailed(eq("d1"), any());
        verify(mqListenerHelper).nackWithRetryOrDlq(eq(channel), eq(7L), eq(message),
                eq(RabbitMQConfig.RAG_DOC_PARSE_QUEUE), any(), any(Exception.class));
    }

    @Test
    void handleParseDeadRecordsAndAcks() throws Exception {
        Channel channel = mock(Channel.class);
        Message message = message();

        listener.handleParseDead(new RagDocumentMqDTO("d1", null), channel, message);

        verify(mqConsumeFailureRecorder).record(eq(RabbitMQConfig.RAG_DOC_PARSE_DEAD_QUEUE), eq(message),
                any(), any(Exception.class));
        verify(channel).basicAck(7L, false);
    }
}
