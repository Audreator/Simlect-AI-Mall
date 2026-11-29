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
 * 文档知识库分片向量化消费者。
 */
@Component
@Slf4j
public class RagKnowledgeVectorListenerComponent {

    @Resource
    private RagDocumentService ragDocumentService;
    @Resource
    private MqListenerHelper mqListenerHelper;
    @Resource
    private MqConsumeFailureRecorder mqConsumeFailureRecorder;

    @RabbitListener(queues = RabbitMQConfig.RAG_KNOWLEDGE_VECTOR_QUEUE, ackMode = "MANUAL")
    public void handleVector(RagDocumentMqDTO dto, Channel channel, Message message) throws IOException {
        long deliveryTag = message.getMessageProperties().getDeliveryTag();
        if (!mqListenerHelper.tryBeginConsume(message, MqListenerHelper.CONSUME_IDEMPOTENCY_TTL_HIGH_SECONDS)) {
            channel.basicAck(deliveryTag, false);
            return;
        }
        if (dto == null || dto.getDocId() == null || dto.getChunkId() == null) {
            mqConsumeFailureRecorder.record(RabbitMQConfig.RAG_KNOWLEDGE_VECTOR_QUEUE, message, dto,
                    new BusinessException("知识库向量消息体为空"));
            channel.basicNack(deliveryTag, false, false);
            return;
        }
        try {
            ragDocumentService.vectorizeChunk(dto.getDocId(), dto.getChunkId());
            mqListenerHelper.clearConsumeRetry(RabbitMQConfig.RAG_KNOWLEDGE_VECTOR_QUEUE, message);
            channel.basicAck(deliveryTag, false);
        } catch (Exception e) {
            log.error("知识库分片向量化失败 docId={}, chunkId={}", dto.getDocId(), dto.getChunkId(), e);
            try {
                ragDocumentService.markVectorFailed(dto.getDocId(), dto.getChunkId(), e.getMessage());
            } catch (Exception updateError) {
                log.error("更新分片向量化失败状态异常 chunkId={}", dto.getChunkId(), updateError);
            }
            mqListenerHelper.nackWithRetryOrDlq(channel, deliveryTag, message,
                    RabbitMQConfig.RAG_KNOWLEDGE_VECTOR_QUEUE, dto, e);
        }
    }

    @RabbitListener(queues = RabbitMQConfig.RAG_KNOWLEDGE_VECTOR_DEAD_QUEUE, ackMode = "MANUAL")
    public void handleVectorDead(RagDocumentMqDTO dto, Channel channel, Message message) throws IOException {
        long deliveryTag = message.getMessageProperties().getDeliveryTag();
        try {
            mqConsumeFailureRecorder.record(RabbitMQConfig.RAG_KNOWLEDGE_VECTOR_DEAD_QUEUE, message, dto,
                    new BusinessException("知识库向量化重试耗尽，进入死信队列"));
            channel.basicAck(deliveryTag, false);
        } catch (Exception e) {
            log.error("知识库向量化死信处理异常", e);
            channel.basicNack(deliveryTag, false, false);
        }
    }
}
