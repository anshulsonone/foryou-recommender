package io.github.anshulsonone.foryou;

import io.github.anshulsonone.foryou.demo.Catalog;
import io.github.anshulsonone.foryou.engine.ForYouFeed;
import io.github.anshulsonone.foryou.engine.InterestModel;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class ForYouApplication {

    public static void main(String[] args) {
        SpringApplication.run(ForYouApplication.class, args);
    }

    @Bean
    ForYouFeed forYouFeed() {
        return new ForYouFeed(Catalog.build(), new InterestModel(InterestModel.DEFAULT_LAMBDA), 6, 3);
    }
}
