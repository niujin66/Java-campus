package com.csu.loop;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 校园闲置互助流转平台（Campus Loop）Spring Boot 启动入口
 */
@SpringBootApplication
@EnableScheduling
@EnableAsync
@MapperScan("com.csu.loop.mapper")
public class LoopApplication {

    public static void main(String[] args) {
        SpringApplication.run(LoopApplication.class, args);
    }
}
