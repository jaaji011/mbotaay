package sn.mbotaay;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class MbotaayApplication {
    public static void main(String[] args) {
        if (args.length == 1 && "--migrate-only".equals(args[0])) {
            org.flywaydb.core.Flyway.configure()
                    .dataSource(requiredEnv("DB_URL"), requiredEnv("DB_OWNER_USER"), requiredEnv("DB_OWNER_PASSWORD"))
                    .locations("classpath:db/migration")
                    .load().migrate();
            return;
        }
        SpringApplication.run(MbotaayApplication.class, args);
    }

    private static String requiredEnv(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Variable requise : " + name);
        }
        return value;
    }}
