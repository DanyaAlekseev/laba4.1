package org.drivehub.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.drivehub.exception.InsufficientFundsException;
import org.drivehub.exception.InvalidCarException;
import org.drivehub.exception.PromoCodeExpiredException;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CarPricingTest {

    @Test
    @DisplayName("1. Расчет цены: тариф COMFORT + 2 страховки + 2 промокода")
    void shouldCalculatePriceWithInsurancesAndPromos() throws PromoCodeExpiredException {
        // Arrange: 1000 * 1.4 = 1400 в день; страховки 100 + 200 -> 1700 в день; 2 дня -> 3400
        Car car = PersonalCar.builder()
                .model("Kia Rio").baseDailyPrice(1000).tariff("COMFORT").clientBalance(100_000)
                .build();
        car.addInsurance(Insurance.builder().name("КАСКО").pricePerDay(100).build());
        car.addInsurance(Insurance.builder().name("ОСАГО").pricePerDay(200).build());
        LocalDate nextYear = LocalDate.now().plusYears(1);
        car.addPromo(new PromoCode("SUMMER10", 10, nextYear));   // 3400 -> 3060
        car.addPromo(new PromoCode("FRIEND5", 5, nextYear));     // 3060 -> 2907

        // Act
        double price = car.calculateBillingPrice(2);

        // Assert
        assertEquals(2907.0, price, 0.01);
    }

    @Test
    @DisplayName("2. Исключение: отрицательная цена при создании машины")
    void shouldThrowWhenPriceIsNegative() {
        // Arrange
        double invalidPrice = -500;

        // Act + Assert
        assertThrows(InvalidCarException.class,
                () -> new PersonalCar("Test car", invalidPrice, 1000));
    }

    @Test
    @DisplayName("3. Корпоративная машина: цена умножается на количество машин")
    void shouldMultiplyCorporatePriceByCarsCount() {
        // Arrange: 1000 * 1.0 * 3 машины = 3000 + страховка 100 = 3100 в день; 2 дня -> 6200
        Car car = CorporateCar.builder()
                .model("Lada Vesta").baseDailyPrice(1000).tariff("ECONOMY")
                .activeCarsCount(3).clientBalance(100_000)
                .build();
        car.addInsurance(new Insurance("КАСКО", 100));

        // Act
        double price = car.calculateBillingPrice(2);

        // Assert
        assertEquals(6200.0, price, 0.01);
    }

    @Test
    @DisplayName("4. Исключение: просроченный промокод нельзя добавить")
    void shouldThrowWhenPromoIsExpired() {
        // Arrange
        Car car = new PersonalCar("Kia Rio", 1000, 10_000);
        PromoCode expired = new PromoCode("OLD2020", 30, LocalDate.now().minusDays(1));

        // Act + Assert
        assertThrows(PromoCodeExpiredException.class, () -> car.addPromo(expired));
    }

    @Test
    @DisplayName("5. Исключение: при нехватке денег баланс не меняется")
    void shouldThrowAndKeepBalanceWhenFundsAreInsufficient() {
        // Arrange
        Car car = new PersonalCar("Kia Rio", 1000, 100);

        // Act + Assert
        assertThrows(InsufficientFundsException.class, () -> car.withdraw(500));
        assertEquals(100.0, car.getClientBalance(), 0.001);
    }
}
