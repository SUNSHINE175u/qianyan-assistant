package com.qianyan.assistant.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 异步执行器。Java 17 环境使用固定线程池（虚拟线程需 JDK 21，升级后可替换）。
 */
@Configuration
public class AsyncConfig {

    /** 双路并行召回 + 评测并发。 */
    @Bean(destroyMethod = "shutdown")
    public ExecutorService retrievalExecutor() {
        return Executors.newFixedThreadPool(8, r -> {
            Thread t = new Thread(r, "retrieval-");
            t.setDaemon(true);
            return t;
        });
    }

    /** 评测专用单线程执行器：避免与召回线程池互相占用导致死锁。 */
    @Bean(destroyMethod = "shutdown")
    public ExecutorService evalExecutor() {
        return Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "eval-");
            t.setDaemon(true);
            return t;
        });
    }
}
