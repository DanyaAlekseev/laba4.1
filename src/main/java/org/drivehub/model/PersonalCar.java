package org.drivehub.model;

import lombok.Builder;
import lombok.ToString;

@ToString(callSuper = true)
public class PersonalCar extends Car {
    public PersonalCar(String model, double baseDailyPrice, double clientBalance) {
        super(model, baseDailyPrice, clientBalance);
    }

    // @Builder на конструкторе: PersonalCar.builder().model(...).tariff(...).build()
    // Валидация из super(...) при этом продолжает работать.
    @Builder
    public PersonalCar(String model, double baseDailyPrice, String tariff, double clientBalance) {
        super(model, baseDailyPrice, tariff, clientBalance);
    }

    @Override
    public double calculateCost() {
        return round(getBaseDailyPrice() * getTariffCoefficient());
    }

    @Override
    public double calculateBillingPrice(int days) {
        double totalPrice = calculateCost(days);
        for (PromoCode promo : getAppliedPromos()) {
            totalPrice -= totalPrice * promo.getDiscountPercent() / 100;
        }
        return round(totalPrice);
    }
}
