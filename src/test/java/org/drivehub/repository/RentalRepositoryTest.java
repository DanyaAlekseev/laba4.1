package org.drivehub.repository;

import org.drivehub.exception.DataAccessException;
import org.drivehub.exception.PromoCodeExpiredException;
import org.drivehub.model.Car;
import org.drivehub.model.CorporateCar;
import org.drivehub.model.Insurance;
import org.drivehub.model.PersonalCar;
import org.drivehub.model.PromoCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Интеграционные тесты слоя Repository на in-memory H2 (jdbc:h2:mem:testdb;DB_CLOSE_DELAY=-1). */
class RentalRepositoryTest {
    private RentalRepository repository;

    @BeforeEach
    void setUp() {
        repository = TestDb.freshRepository();
    }

    @Test
    @DisplayName("12. Save & Load: PersonalCar с двумя страховками и промокодами - цена совпала")
    void shouldSaveAndLoadPersonalCarWithInsurancesAndPromos() throws PromoCodeExpiredException {
        // Arrange: 1000 * 1.4 = 1400 в день; страховки 100 + 200 -> 1700; 2 дня -> 3400; промокоды -10%, -5% -> 2907
        Car original = PersonalCar.builder()
                .model("Kia Rio").baseDailyPrice(1000).tariff("COMFORT").clientBalance(50_000)
                .build();
        original.setClientName("Иван Петров");
        original.setPhone("+79991234567");
        original.addInsurance(new Insurance("КАСКО", 100));
        original.addInsurance(new Insurance("ОСАГО", 200));
        LocalDate nextYear = LocalDate.now().plusYears(1);
        original.addPromo(new PromoCode("SUMMER10", 10, nextYear));
        original.addPromo(new PromoCode("FRIEND5", 5, nextYear));
        double expectedPrice = original.calculateBillingPrice(2);

        // Act
        repository.save("ivan@mail.ru", original);
        Optional<Car> loaded = repository.findByEmail("ivan@mail.ru");

        // Assert
        assertTrue(loaded.isPresent());
        Car car = loaded.get();
        assertInstanceOf(PersonalCar.class, car);
        assertEquals("Иван Петров", car.getClientName());
        assertEquals("+79991234567", car.getPhone());
        assertEquals("ivan@mail.ru", car.getEmail());
        assertEquals("Kia Rio", car.getModel());
        assertEquals("COMFORT", car.getTariff());
        assertEquals(50_000.0, car.getClientBalance(), 0.001);
        assertEquals(2, car.getAppliedInsurances().size());
        assertEquals(2, car.getAppliedPromos().size());
        assertEquals(2907.0, expectedPrice, 0.01);
        assertEquals(expectedPrice, car.calculateBillingPrice(2), 0.01);
    }

    @Test
    @DisplayName("13. Save & Load: CorporateCar восстанавливается как CorporateCar с числом машин")
    void shouldSaveAndLoadCorporateCar() {
        // Arrange: 1000 * 1.0 * 3 машины = 3000 + страховка 100 = 3100 в день; 2 дня -> 6200
        Car original = CorporateCar.builder()
                .model("Lada Vesta").baseDailyPrice(1000).tariff("ECONOMY")
                .activeCarsCount(3).clientBalance(100_000)
                .build();
        original.setClientName("ООО Вектор");
        original.setPhone("89990001122");
        original.addInsurance(new Insurance("КАСКО", 100));

        // Act
        repository.save("corp@vector.ru", original);
        Car loaded = repository.findByEmail("corp@vector.ru").orElseThrow();

        // Assert
        assertInstanceOf(CorporateCar.class, loaded);
        assertEquals(3, ((CorporateCar) loaded).getActiveCarsCount());
        assertEquals("ООО Вектор", loaded.getClientName());
        assertEquals(6200.0, loaded.calculateBillingPrice(2), 0.01);
    }

    @Test
    @DisplayName("14. findByEmail: несуществующий email -> пустой Optional")
    void shouldReturnEmptyWhenEmailNotFound() {
        assertTrue(repository.findByEmail("ghost@mail.ru").isEmpty());
        assertFalse(repository.existsByEmail("ghost@mail.ru"));
    }

    @Test
    @DisplayName("15. findAll и count: возвращают все сохранённые аренды")
    void shouldFindAllSavedRentals() {
        // Arrange
        repository.save("a@mail.ru", withPhone(new PersonalCar("Lada Vesta", 1000, "ECONOMY", 1000)));
        repository.save("b@mail.ru", withPhone(new PersonalCar("Kia Rio", 1500, "COMFORT", 1000)));
        repository.save("c@mail.ru", withPhone(new CorporateCar("BMW 5", 3000, "PREMIER", 2, 1000)));

        // Act
        List<Car> all = repository.findAll();

        // Assert
        assertEquals(3, repository.count());
        assertEquals(3, all.size());
        assertEquals(List.of("a@mail.ru", "b@mail.ru", "c@mail.ru"), all.stream().map(Car::getEmail).toList());
    }

    @Test
    @DisplayName("16. Исключение: повторный INSERT того же email -> DataAccessException, данные не портятся")
    void shouldThrowDataAccessExceptionOnDuplicatePrimaryKey() {
        // Arrange
        Car first = withPhone(new PersonalCar("Lada Vesta", 1000, "ECONOMY", 1000));
        first.addInsurance(new Insurance("КАСКО", 100));
        repository.save("dup@mail.ru", first);

        // Act + Assert: PRIMARY KEY нарушен, транзакция откатывается
        Car second = withPhone(new PersonalCar("Kia Rio", 2000, "COMFORT", 1000));
        second.addInsurance(new Insurance("ОСАГО", 300));
        assertThrows(DataAccessException.class, () -> repository.save("dup@mail.ru", second));

        Car stored = repository.findByEmail("dup@mail.ru").orElseThrow();
        assertEquals("Lada Vesta", stored.getModel());
        assertEquals(1, stored.getAppliedInsurances().size());
        assertEquals("КАСКО", stored.getAppliedInsurances().get(0).getName());
    }

    @Test
    @DisplayName("17. updateBalance: новый баланс сохраняется в БД")
    void shouldPersistUpdatedBalance() {
        // Arrange
        repository.save("pay@mail.ru", withPhone(new PersonalCar("Lada Vesta", 1000, "ECONOMY", 10_000)));

        // Act
        repository.updateBalance("pay@mail.ru", 7000);

        // Assert
        assertEquals(7000.0, repository.findByEmail("pay@mail.ru").orElseThrow().getClientBalance(), 0.001);
    }

    @Test
    @DisplayName("18. deleteByEmail: страховки и промокоды удаляются каскадом")
    void shouldDeleteRentalWithChildren() {
        // Arrange
        Car car = withPhone(new PersonalCar("Lada Vesta", 1000, "ECONOMY", 1000));
        car.addInsurance(new Insurance("КАСКО", 100));
        repository.save("del@mail.ru", car);

        // Act
        repository.deleteByEmail("del@mail.ru");

        // Assert (повторное сохранение того же email возможно только если дочерние строки тоже удалены)
        assertTrue(repository.findByEmail("del@mail.ru").isEmpty());
        assertEquals(0, repository.count());
        repository.save("del@mail.ru", withPhone(new PersonalCar("Kia Rio", 1000, "ECONOMY", 1000)));
        assertEquals(0, repository.findByEmail("del@mail.ru").orElseThrow().getAppliedInsurances().size());
    }

    @Test
    @DisplayName("19. Защита от SQL-инъекции: опасная строка в email воспринимается как обычные данные")
    void shouldTreatSqlInjectionAsPlainData() {
        // Arrange
        repository.save("safe@mail.ru", withPhone(new PersonalCar("Lada Vesta", 1000, "ECONOMY", 1000)));

        // Act + Assert: с PreparedStatement такая строка просто не находит ничего, таблица остаётся целой
        assertTrue(repository.findByEmail("x' OR '1'='1").isEmpty());
        assertEquals(1, repository.count());
    }

    private static Car withPhone(Car car) {
        car.setPhone("+79990001122");
        return car;
    }
}
