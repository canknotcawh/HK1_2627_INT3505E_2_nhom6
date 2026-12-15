package com.soa.gr6.lms;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;
import java.util.TimeZone;

@SpringBootApplication
@EnableScheduling
public class LmsApplication {

    public static void main(String[] args) throws java.io.IOException {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Ho_Chi_Minh"));
        var options = new org.springframework.boot.DefaultApplicationArguments(args);
        if (options.containsOption("preview.index-pdf")) {
            try (var app = SpringApplication.run(LmsApplication.class, args)) {
                var book = java.util.UUID.fromString(options.getOptionValues("preview.book-id").getFirst());
                var pdf = java.nio.file.Path.of(options.getOptionValues("preview.index-pdf").getFirst());
                app.getBean(com.soa.gr6.lms.service.imple.PreviewPreparation.class).index(book, pdf);
            }
        } else {
            SpringApplication.run(LmsApplication.class, args);
        }
    }
}
