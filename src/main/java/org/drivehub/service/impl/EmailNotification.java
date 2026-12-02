package org.drivehub.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.drivehub.exception.InvalidEmailException;
import org.drivehub.service.NotificationService;

// @Slf4j на этапе компиляции добавляет: private static final Logger log = LoggerFactory.getLogger(EmailNotification.class);
@Slf4j
public class EmailNotification implements NotificationService {
    @Override
    public void sendNotification(String message, String recipient) {
        if (recipient == null || !recipient.contains("@") || !recipient.contains(".")) {
            throw new InvalidEmailException("Некорректный email <" + recipient + ">, письмо не отправлено");
        }
        log.info("[EMAIL] На адрес <{}> отправлено письмо: {}", recipient, message);
    }
}
