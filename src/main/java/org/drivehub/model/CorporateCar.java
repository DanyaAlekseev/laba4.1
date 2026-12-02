package org.drivehub.model;

import lombok.Builder;
import lombok.Getter;
import lombok.ToString;
import org.drivehub.exception.InvalidCarException;

@Getter
@ToString(callSuper = true)
public class CorporateCar extends Car {
    private final int activeCarsCount;

    @Builder
    public CorporateCar(String model, double baseDailyPrice, String tariff, int activeCarsCount, double clientBalance) {
        super(model, baseDailyPrice, tariff, clientBalance);
        if (activeCarsCount < 1) {
            throw new InvalidCarException("Количество машин не может быть меньше 1! Передано: " + activeCarsCount);
        }
        this.activeCarsCount = activeCarsCount;
    }

    @Override
    public double calculateCost() {
        return round(getBaseDailyPrice() * getTariffCoefficient() * activeCarsCount);
    }

    @Override
    public double calculateBillingPrice(int days) {
        return calculateCost(days);
    }
}
