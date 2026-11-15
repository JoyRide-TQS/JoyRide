package ua.tqs.joyride;

import org.springframework.boot.SpringApplication;

public class TestJoyrideApplication {

    public static void main(String[] args) {
        SpringApplication.from(JoyrideApplication::main).with(TestcontainersConfiguration.class).run(args);
    }

}
