package com.example.toyauth.app.config;

import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.retry.annotation.EnableRetry;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * 비동기/재시도 설정
 *
 * @EnableAsync(order = HIGHEST_PRECEDENCE) 로 @Async 프록시가 가장 바깥쪽에 위치하도록 강제.
 * → @Async → @Retryable → 실제 메서드 순으로 호출되어, 호출 스레드는 즉시 반환되고
 *   재시도는 mailExecutor 스레드에서 수행됨.
 */
@Configuration
@EnableAsync(order = Ordered.HIGHEST_PRECEDENCE)
@EnableRetry
public class AsyncConfig {

    @Bean(name = "mailExecutor")
    public Executor mailExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(4);
        executor.setMaxPoolSize(16);
        executor.setQueueCapacity(500);
        executor.setKeepAliveSeconds(60);
        executor.setThreadNamePrefix("mail-async-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.initialize();
        return executor;
    }
}
