package ru.poker;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;

import java.util.TimeZone;

/** Гостевым сессиям не нужен стандартный пользователь Spring с паролем в журнале запуска. */
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class PokerApplication {
    public static void main(String[] args) {
        // Сроки ходов и сессий должны одинаково интерпретироваться на любом хосте.
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        SpringApplication.run(PokerApplication.class, args);
    }
}
