package sn.mbotaay;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class MbotaayApplication {
    public static void main(String[] args) {
        SpringApplication.run(MbotaayApplication.class, args);
    }
}
