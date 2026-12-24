package com.example.homework;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.ConfigurableApplicationContext;

/** 高校学生课程作业提交批改系统启动入口 */
@SpringBootApplication
@MapperScan("com.example.homework.mapper")
public class HomeworkApplication {
    public static void main(String[] args) {
        ConfigurableApplicationContext context = SpringApplication.run(HomeworkApplication.class, args);
        String port = context.getEnvironment().getProperty("server.port", "9090");
        System.out.println("\n==================================================");
        System.out.println("  系统已启动，请在浏览器打开：http://localhost:" + port + "/");
        System.out.println("  账号密码均为 123456（admin / teacher1~teacher4 / 20240101~20240110）");
        System.out.println("==================================================\n");
    }
}
