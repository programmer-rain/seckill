/*
 * Copyright (c) 2026 Rain的Java大神之路
 * 更多项目，请关注公众号：Rain的Java大神之路
 */
package com.rain.seckill;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class SeckillApplication {

    private static final Logger log = LoggerFactory.getLogger(SeckillApplication.class);

    public static void main(String[] args) {
        SpringApplication.run(SeckillApplication.class, args);
        System.out.println("" +
        "╔════════════════════════════════════════════════════════════╗\n" +
        "║                                                            ║\n" +
        "║   (♥◠‿◠)ﾉﾞ  Rain Boot 启动成功!  ლ(´ڡ`ლ)ﾞ                  ║\n" +
        "║                                                            ║\n" +
        "║   ┌────────────────────────────────────────────────────┐   ║\n" +
        "║   │  📱 微信公众号 : Rain的Java大神之路                    │  ║\n" +
        "║   │  🌐 技术博客   : javadashen.com                     │   ║\n" +
        "║   │  📖 专注Java技术分享与实战经验                         │  ║\n" +
        "║   └────────────────────────────────────────────────────┘  ║\n" +
        "║                                                           ║\n" +
        "║   ☕ Code is poetry, Java is art.                         ║\n" +
        "║   ✨ May the source be with you!                          ║\n" +
        "║                                                            ║\n" +
        "╚════════════════════════════════════════════════════════════╝");
    }
}
