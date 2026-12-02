package org.drivehub.model;

import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.drivehub.exception.InsufficientFundsException;
import org.drivehub.exception.InvalidCarException;
import org.drivehub.exception.PromoCodeExpiredException;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

@Getter
@ToString
public abstract class Car {
    private static final double ECONOMY_COEFFICIENT = 1.0;
    private static final double COMFORT_COEFFICIENT = 1.4;
    private static final double BUSINESS_COEFFICIENT = 2.2;
    private static final double PREMIER_COEFFICIENT = 22;
    private static final String DEFAULT_TARIFF = "ECONOMY";

    private static final Pattern EMPTY_PATTERN = Pattern.compile("^\\s*$");
    private static final Pattern TARIFF_PATTERN = Pattern.compile("^(ECONOMY|COMFORT|BUSINESS|PREMIER)$");

    private final String model;
    private final double baseDailyPrice;
    private final String tariff;
    private double clientBalance;

    // Имя клиента/компании: необязательное поле, поэтому в конструктор не входит
    @Setter
    private String clientName = "не указан";

    // Контакты клиента: email - ключ записи в БД, phone - номер для SMS-уведомлений.
    // При чтении из БД репозиторий заполняет оба поля.
    @Setter
    private String email = "не указан";
    @Setter
    private String phone = "не указан";

    private final List<Insurance> appliedInsurances = new ArrayList<>();
    private final List<PromoCode> appliedPromos = new ArrayList<>();

    public Car(String model, double baseDailyPrice, double clientBalance) {
        this(model, baseDailyPrice, DEFAULT_TARIFF, clientBalance);
    }

    // Конструктор с валидацией остаётся ручным: @AllArgsConstructor проверки делать не умеет
    public Car(String model, double baseDailyPrice, String tariff, double clientBalance) {
        if (baseDailyPrice <= 0) {
            throw new InvalidCarException("Базовая цена должна быть больше нуля. Передано: " + baseDailyPrice);
        }
        if (model == null || EMPTY_PATTERN.matcher(model).matches()) {
            throw new InvalidCarException("Название модели не может быть пустым.");
        }
        if (tariff == null || !TARIFF_PATTERN.matcher(tariff.toUpperCase()).matches()) {
            throw new InvalidCarException("Неизвестный тариф: " + tariff);
        }
        this.model = model;
        this.baseDailyPrice = baseDailyPrice;
        this.tariff = tariff.toUpperCase();
        this.clientBalance = clientBalance;
    }

    public abstract double calculateCost();

    public abstract double calculateBillingPrice(int days);

    public void addInsurance(Insurance insurance) {
        if (insurance == null) {
            throw new IllegalArgumentException("Нельзя добавить пустую страховку (null)!");
        }
        appliedInsurances.add(insurance);
    }

    public void addPromo(PromoCode promo) throws PromoCodeExpiredException {
        if (promo == null) {
            throw new IllegalArgumentException("Нельзя добавить пустой промокод (null)!");
        }
        if (promo.isExpired()) {
            throw new PromoCodeExpiredException("Срок действия промокода " + promo.getCode()
                    + " истек " + promo.getExpirationDate());
        }
        appliedPromos.add(promo);
    }

    public void withdraw(double amount) throws InsufficientFundsException {
        if (amount > clientBalance) {
            throw new InsufficientFundsException(String.format(
                    "Недостаточно средств: нужно %.2f руб., на балансе %.2f руб.", amount, clientBalance));
        }
        clientBalance -= amount;
    }

    public double calculateCost(int days) {
        if (days <= 0) {
            throw new IllegalArgumentException("Количество дней должно быть больше нуля. Передано: " + days);
        }
        return round(getDailyTotal() * days);
    }

    // Суточная стоимость с учётом страховок (сумма страховок считается через Stream API)
    private double getDailyTotal() {
        double insurancesPerDay = appliedInsurances.stream()
                .mapToDouble(Insurance::getPricePerDay)
                .sum();
        return round(calculateCost() + insurancesPerDay);
    }

    protected double getTariffCoefficient() {
        return switch (tariff) {
            case "ECONOMY" -> ECONOMY_COEFFICIENT;
            case "COMFORT" -> COMFORT_COEFFICIENT;
            case "BUSINESS" -> BUSINESS_COEFFICIENT;
            case "PREMIER" -> PREMIER_COEFFICIENT;
            default -> throw new InvalidCarException("Неизвестный тариф: " + tariff);
        };
    }

    protected static double round(double value) {
        return Math.round(value * 100) / 100.0;
    }
}
