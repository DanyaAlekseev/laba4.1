package org.drivehub.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.drivehub.service.NotificationService;

@Slf4j
public class SmsNotification implements NotificationService {
    @Override
    public void sendNotification(String message, String recipient) {
        if (recipient == null || !(recipient.startsWith("+7") || recipient.startsWith("8")) || recipient.length() < 11) {
            throw new IllegalArgumentException("Некорректный номер телефона [" + recipient + "], SMS не отправлено");
        }
        log.info("[SMS] На номер [{}] отправлено сообщение: {}", recipient, message);
    }
}
