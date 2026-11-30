package com.simlect.monolith;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.context.annotation.FullyQualifiedAnnotationBeanNameGenerator;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 电商单体启动入口。
 *
 * <p>复用原有各领域模块的 Controller / Service / Mapper，不依赖 Nacos 注册中心。
 * 服务间 Feign 调用通过 SimpleDiscoveryClient 指回本进程 8080，保持原有 /internal/** 契约。</p>
 */
@SpringBootApplication
@ComponentScan(basePackages = {
        "com.simlect.monolith",
        "com.simlect.annotation",
        "com.simlect.api",
        "com.simlect.aspect",
        "com.simlect.biz",
        "com.simlect.captcha",
        "com.simlect.compensation",
        "com.simlect.component",
        "com.simlect.config",
        "com.simlect.constants",
        "com.simlect.controller",
        "com.simlect.document",
        "com.simlect.domain",
        "com.simlect.entity",
        "com.simlect.exception",
        "com.simlect.interceptor",
        "com.simlect.mappers",
        "com.simlect.redis",
        "com.simlect.service",
        "com.simlect.state",
        "com.simlect.support",
        "com.simlect.task",
        "com.simlect.utils",
        "com.simlect.valid",
        "com.simlect.web"
}, nameGenerator = FullyQualifiedAnnotationBeanNameGenerator.class)
@MapperScan("com.simlect.mappers")
@EnableFeignClients(basePackages = "com.simlect.api",
        defaultConfiguration = com.simlect.api.feign.SimlectFeignConfiguration.class)
@EnableAspectJAutoProxy(exposeProxy = true)
@EnableScheduling
public class MonolithApplication {

    public static void main(String[] args) {
        SpringApplication.run(MonolithApplication.class, args);
    }
}
