package com.simlect.component;

import com.simlect.biz.RagDocumentService;
import com.simlect.constants.RabbitMQConfig;
import com.simlect.entity.dto.RagDocumentMqDTO;
import com.simlect.exception.BusinessException;
import com.rabbitmq.client.Channel;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * 文档知识库解析消费者。
 */
@Component
@Slf4j
public class RagDocumentParseListenerComponent {

    @Resource
    private RagDocumentService ragDocumentService;
    @Resource
    private MqListenerHelper mqListenerHelper;
    @Resource
    private MqConsumeFailureRecorder mqConsumeFailureRecorder;

    @RabbitListener(queues = RabbitMQConfig.RAG_DOC_PARSE_QUEUE, ackMode = "MANUAL")
    public void handleParse(RagDocumentMqDTO dto, Channel channel, Message message) throws IOException {
        long deliveryTag = message.getMessageProperties().getDeliveryTag();
        if (!mqListenerHelper.tryBeginConsume(message, MqListenerHelper.CONSUME_IDEMPOTENCY_TTL_HIGH_SECONDS)) {
            channel.basicAck(deliveryTag, false);
            return;
        }
        if (dto == null || dto.getDocId() == null) {
            mqConsumeFailureRecorder.record(RabbitMQConfig.RAG_DOC_PARSE_QUEUE, message, dto,
                    new BusinessException("文档解析消息体为空"));
            channel.basicNack(deliveryTag, false, false);
            return;
        }
        try {
            ragDocumentService.parseDocument(dto.getDocId());
            mqListenerHelper.clearConsumeRetry(RabbitMQConfig.RAG_DOC_PARSE_QUEUE, message);
            channel.basicAck(deliveryTag, false);
        } catch (Exception e) {
            log.error("文档解析失败 docId={}", dto.getDocId(), e);
            try {
                ragDocumentService.markParseFailed(dto.getDocId(), e.getMessage());
            } catch (Exception updateError) {
                log.error("更新文档解析失败状态异常 docId={}", dto.getDocId(), updateError);
            }
            mqListenerHelper.nackWithRetryOrDlq(channel, deliveryTag, message,
                    RabbitMQConfig.RAG_DOC_PARSE_QUEUE, dto, e);
        }
    }

    @RabbitListener(queues = RabbitMQConfig.RAG_DOC_PARSE_DEAD_QUEUE, ackMode = "MANUAL")
    public void handleParseDead(RagDocumentMqDTO dto, Channel channel, Message message) throws IOException {
        long deliveryTag = message.getMessageProperties().getDeliveryTag();
        try {
            mqConsumeFailureRecorder.record(RabbitMQConfig.RAG_DOC_PARSE_DEAD_QUEUE, message, dto,
                    new BusinessException("文档解析重试耗尽，进入死信队列"));
            channel.basicAck(deliveryTag, false);
        } catch (Exception e) {
            log.error("文档解析死信处理异常", e);
            channel.basicNack(deliveryTag, false, false);
        }
    }
}
