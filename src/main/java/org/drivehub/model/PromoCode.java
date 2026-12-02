package org.drivehub.model;

import lombok.Builder;
import lombok.Getter;
import lombok.ToString;
import org.drivehub.exception.InvalidPromoCodeException;

import java.time.LocalDate;
import java.util.regex.Pattern;

@Getter
@ToString
public class PromoCode {
    private static final Pattern CODE_PATTERN = Pattern.compile("^[A-Za-z0-9_-]+$");

    private final String code;
    private final double discountPercent;
    private final LocalDate expirationDate;

    // Конструктор с проверками оставлен вручную; @Builder на конструкторе
    // даёт удобное создание, но при этом проверки всё равно выполняются.
    @Builder
    public PromoCode(String code, double discountPercent, LocalDate expirationDate) {
        if (code == null || !CODE_PATTERN.matcher(code).matches()) {
            throw new InvalidPromoCodeException("Промокод пустой или содержит недопустимые символы: \"" + code + "\"");
        }
        if (discountPercent < 0 || discountPercent > 100) {
            throw new InvalidPromoCodeException("Скидка должна быть от 0 до 100%! Передано: " + discountPercent);
        }
        if (expirationDate == null) {
            throw new InvalidPromoCodeException("У промокода должна быть дата окончания действия!");
        }
        this.code = code;
        this.discountPercent = discountPercent;
        this.expirationDate = expirationDate;
    }

    public boolean isExpired() {
        return expirationDate.isBefore(LocalDate.now());
    }
}
