package org.drivehub.util;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import net.datafaker.Faker;
import org.drivehub.billing.RentalManager;
import org.drivehub.exception.DuplicateRentalException;
import org.drivehub.exception.InvalidEmailException;
import org.drivehub.exception.PromoCodeExpiredException;
import org.drivehub.model.Car;
import org.drivehub.model.CorporateCar;
import org.drivehub.model.Insurance;
import org.drivehub.model.PersonalCar;
import org.drivehub.model.PromoCode;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

/**
 * Генератор тестовых клиентов на основе Datafaker.
 * Только для тестовых данных: настоящие персональные данные так генерировать нельзя.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class RentalDataGenerator {
    // Имена и названия компаний - на русском, email - на английском (чтобы прошёл проверку формата)
    private static final Faker FAKER_RU = new Faker(Locale.forLanguageTag("ru"));
    private static final Faker FAKER_EN = new Faker(Locale.ENGLISH);

    private static final String[] TARIFFS = {"ECONOMY", "COMFORT", "BUSINESS", "PREMIER"};
    private static final String[] MODELS = {
            "Lada Vesta", "Kia Rio", "Hyundai Solaris", "Toyota Camry", "Skoda Octavia",
            "BMW 5 Series", "Mercedes E-Class", "Changan UNI-V", "Haval Jolion", "Geely Coolray"
    };

    private static final List<Insurance> INSURANCE_CATALOG = List.of(
            new Insurance("КАСКО", 1000),
            new Insurance("ОСАГО", 300),
            new Insurance("Страховка стекол", 150),
            new Insurance("Страховка шин", 200));

    private static final LocalDate PROMO_EXPIRATION = LocalDate.now().plusYears(1);
    private static final List<PromoCode> PROMO_CATALOG = List.of(
            new PromoCode("SUMMER10", 10, PROMO_EXPIRATION),
            new PromoCode("FRIEND5", 5, PROMO_EXPIRATION),
            new PromoCode("WELCOME15", 15, PROMO_EXPIRATION));

    /**
     * Регистрирует (то есть сохраняет в БД) ещё count уникальных клиентов со случайными машинами,
     * тарифами, страховками и промокодами. Каждый пятый клиент - корпоративный.
     */
    public static void generate(RentalManager manager, int count) {
        int created = 0;
        while (created < count) {
            String email = FAKER_EN.internet().emailAddress();
            boolean corporate = created % 5 == 0;
            try {
                manager.registerRental(email, createRandomCar(corporate));
                created++;
            } catch (DuplicateRentalException | InvalidEmailException e) {
                // Случайно получили повтор (в том числе из прошлых запусков) или неподходящий email - пробуем ещё раз
            }
        }
    }

    private static Car createRandomCar(boolean corporate) {
        String model = pick(MODELS);
        String tariff = pick(TARIFFS);
        double basePrice = FAKER_RU.number().numberBetween(1500, 5000);
        double balance = FAKER_RU.number().numberBetween(500_000, 5_000_000);

        if (corporate) {
            Car car = CorporateCar.builder()
                    .model(model)
                    .baseDailyPrice(basePrice)
                    .tariff(tariff)
                    .activeCarsCount(FAKER_RU.number().numberBetween(2, 11))
                    .clientBalance(balance)
                    .build();
            car.setClientName(FAKER_RU.company().name());
            car.setPhone(randomPhone());
            addRandomInsurances(car);
            return car;
        }

        Car car = PersonalCar.builder()
                .model(model)
                .baseDailyPrice(basePrice)
                .tariff(tariff)
                .clientBalance(balance)
                .build();
        car.setClientName(FAKER_RU.name().fullName());
        car.setPhone(randomPhone());
        addRandomInsurances(car);
        addRandomPromos(car);
        return car;
    }

    private static void addRandomInsurances(Car car) {
        for (Insurance insurance : INSURANCE_CATALOG) {
            if (FAKER_RU.bool().bool()) {
                car.addInsurance(insurance);
            }
        }
    }

    private static void addRandomPromos(Car car) {
        for (PromoCode promo : PROMO_CATALOG) {
            if (FAKER_RU.bool().bool()) {
                try {
                    car.addPromo(promo);
                } catch (PromoCodeExpiredException e) {
                    // Промокоды из каталога действуют год вперёд, сюда попасть нельзя
                    throw new IllegalStateException(e);
                }
            }
        }
    }

    /** Российский мобильный номер в формате +79XXXXXXXXX. */
    private static String randomPhone() {
        return "+79" + FAKER_RU.number().digits(9);
    }

    private static String pick(String[] values) {
        return values[FAKER_RU.random().nextInt(values.length)];
    }
}
