
package hei.school;

import hei.school.school.ConsoleSmsSender;
import hei.school.school.SmsSender;

public class SmsTest {

    public static void main(String[] args) {

        SmsSender sms = new ConsoleSmsSender();

        sms.send(
                "+261 34 00 000 00",
                "Votre note pour Tri à bulles est disponible : 14,4/20."
        );
    }
}
