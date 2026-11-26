package hei.school.school;

import org.springframework.stereotype.Component;

@Component
public class ConsoleSmsSender implements SmsSender {

    @Override
    public void send(String phoneNumber, String message) {
        System.out.println("[SMS] " + phoneNumber + " : " + message);
    }
}
