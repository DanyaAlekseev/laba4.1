package org.drivehub;

import org.drivehub.billing.RentalManager;
import org.drivehub.exception.InsufficientFundsException;
import org.drivehub.exception.RentalNotFoundException;
import org.drivehub.model.Car;
import org.drivehub.model.CorporateCar;
import org.drivehub.model.Insurance;
import org.drivehub.model.PersonalCar;
import org.drivehub.model.PromoCode;
import org.drivehub.repository.RentalRepository;
import org.drivehub.service.NotificationService;
import org.drivehub.service.impl.EmailNotification;
import org.drivehub.service.impl.SmsNotification;
import org.drivehub.util.RentalDataGenerator;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

public class Main {
    // Файловая БД H2: данные лежат в ./data/drivehub_db.mv.db и переживают перезапуск программы
    private static final String JDBC_URL = "jdbc:h2:./data/drivehub_db";
    private static final String DB_USER = "sa";
    private static final String DB_PASSWORD = "";

    private static final int USERS_COUNT = 30;
    private static final int RENTAL_DAYS = 7;
    private static final double VIP_THRESHOLD = 100_000;
    private static final int NOTIFIED_CLIENTS = 10;

    // Временный клиент для демонстрации ошибки оплаты; после демо удаляется из БД
    private static final String POOR_EMAIL = "poor@mail.ru";

    /** Действие, которое может выбросить исключение (нужно для демонстрации ошибок). */
    @FunctionalInterface
    private interface Action {
        void run() throws Exception;
    }

    public static void main(String[] args) {
        // 1. Репозиторий и создание таблиц из schema.sql (если их ещё нет)
        RentalRepository repository = new RentalRepository(JDBC_URL, DB_USER, DB_PASSWORD);
        repository.initDatabase();

        NotificationService emailService = new EmailNotification();
        NotificationService smsService = new SmsNotification();
        RentalManager manager = new RentalManager(emailService, repository);

        // 2. ПЕРВЫЙ ЗАПУСК: база пуста - генерируем клиентов и сохраняем их в БД.
        //    ВТОРОЙ ЗАПУСК: данные уже в файле ./data/drivehub_db.mv.db, генератор не вызывается.
        //    (Чтобы убедиться вручную: закомментируйте вызов generate(...) и запустите программу ещё раз.)
        if (manager.getRentalCount() == 0) {
            RentalDataGenerator.generate(manager, USERS_COUNT);
            System.out.println("[Система] Первый запуск: сгенерировано и сохранено в БД клиентов: " + manager.getRentalCount());
        } else {
            System.out.println("[Система] Данные загружены из существующего файла БД H2, генерация пропущена. Клиентов в БД: "
                    + manager.getRentalCount());
        }

        printAnalytics(manager);
        demoPayments(manager);
        demoNotifications(manager, emailService, smsService);
        demoErrors(manager, repository, emailService, smsService);
        printAllRentals(manager);
    }

    private static void printAnalytics(RentalManager manager) {
        System.out.println("\n=== АНАЛИТИКА STREAM API ИЗ БД (аренда на " + RENTAL_DAYS + " дн.) ===");
        System.out.printf("Ожидаемая выручка по всей базе: %.2f руб.%n", manager.calculateTotalRevenue(RENTAL_DAYS));
        System.out.println("Аренд тарифа PREMIER: " + manager.countByTariff("PREMIER"));

        System.out.println("\nРаспределение по тарифам:");
        manager.countsByTariff()
                .forEach((tariff, count) -> System.out.printf("  - %-9s %d шт.%n", tariff, count));

        List<Car> vipClients = manager.findVipClients(VIP_THRESHOLD, RENTAL_DAYS);
        System.out.printf("%nVIP-клиенты (чек больше %.0f руб.): %d%n", VIP_THRESHOLD, vipClients.size());
        System.out.println("Топ-5 самых дорогих аренд:");
        manager.findAllRentals().stream()
                .sorted(Comparator.comparingDouble((Car car) -> car.calculateBillingPrice(RENTAL_DAYS)).reversed())
                .limit(5)
                .forEach(car -> System.out.printf("  * %s | %s | %s - %.2f руб. (страховок: %d, промокодов: %d)%n",
                        car.getClientName(), car.getModel(), car.getTariff(), car.calculateBillingPrice(RENTAL_DAYS),
                        car.getAppliedInsurances().size(), car.getAppliedPromos().size()));
    }

    private static void demoPayments(RentalManager manager) {
        System.out.println("\n=== ОПЛАТА АРЕНДЫ (первые 3 клиента из БД) ===");
        manager.findAllRentals().stream()
                .limit(3)
                .forEach(car -> tryPay(manager, car.getEmail(), 3));
        System.out.printf("Оплачено аренд: %d, фактическая выручка: %.2f руб.%n",
                manager.getPaidOrdersCount(), manager.getPaidRevenue());
    }

    private static void tryPay(RentalManager manager, String email, int days) {
        try {
            manager.processRentalByEmail(email, days);
        } catch (RentalNotFoundException | InsufficientFundsException e) {
            System.out.println("[ОШИБКА ОПЛАТЫ]: " + e.getMessage());
        }
    }

    /** Email и SMS - только первым NOTIFIED_CLIENTS клиентам из базы. */
    private static void demoNotifications(RentalManager manager, NotificationService emailService,
                                          NotificationService smsService) {
        System.out.println("\n=== УВЕДОМЛЕНИЯ (первые " + NOTIFIED_CLIENTS + " клиентов из БД) ===");
        manager.findAllRentals().stream()
                .limit(NOTIFIED_CLIENTS)
                .forEach(car -> {
                    String message = String.format("%s, ваша аренда %s (тариф %s) активна. Спасибо, что выбрали DriveHub!",
                            car.getClientName(), car.getModel(), car.getTariff());
                    emailService.sendNotification(message, car.getEmail());
                    smsService.sendNotification(message, car.getPhone());
                });
    }

    private static void demoErrors(RentalManager manager, RentalRepository repository,
                                   NotificationService emailService, NotificationService smsService) {
        System.out.println("\n=== ПРОВЕРКА ОБРАБОТКИ ИСКЛЮЧЕНИЙ ===");
        Car existingCar = manager.findAllRentals().get(0);
        String existingEmail = existingCar.getEmail();
        LocalDate nextYear = LocalDate.now().plusYears(1);

        runDemo("Оплата для несуществующего Email",
                () -> manager.processRentalByEmail("fake@mail.com", 3));
        runDemo("Машина с отрицательной ценой",
                () -> new PersonalCar("test car", -500, 1000));
        runDemo("Машина с пустым названием",
                () -> new PersonalCar("   ", 1000, 1000));
        runDemo("Машина с неизвестным тарифом",
                () -> new PersonalCar("test car", 1000, "VIP", 1000));
        runDemo("Корпоративная машина с количеством 0",
                () -> new CorporateCar("test car", 1000, "ECONOMY", 0, 1000));
        runDemo("Страховка с отрицательной стоимостью",
                () -> new Insurance("Плохая страховка", -10));
        runDemo("Повторная регистрация того же Email (в БД не попадёт)",
                () -> manager.registerRental(existingEmail, existingCar));
        runDemo("Регистрация с некорректным Email (в БД не попадёт)",
                () -> manager.registerRental("wrong-email.ru", existingCar));
        runDemo("Регистрация с некорректным телефоном (в БД не попадёт)", () -> {
            Car badPhoneCar = new PersonalCar("Lada Vesta", 1000, 10_000);
            badPhoneCar.setPhone("12345");
            manager.registerRental("badphone@mail.ru", badPhoneCar);
        });
        runDemo("Просроченный промокод",
                () -> existingCar.addPromo(new PromoCode("OLD2020", 30, LocalDate.now().minusDays(1))));
        runDemo("Промокод с недопустимыми символами",
                () -> new PromoCode("BAD CODE", 10, nextYear));
        runDemo("Промокод со скидкой 150%",
                () -> new PromoCode("BIGSALE", 150, nextYear));
        runDemo("Email-уведомление на некорректный адрес",
                () -> emailService.sendNotification("Тест", "no-at-sign"));
        runDemo("SMS на некорректный номер",
                () -> smsService.sendNotification("Тест", "12345"));
        runDemo("Оплата при нехватке средств (создан через Builder)", () -> {
            Car poorCar = PersonalCar.builder()
                    .model("Toyota mark II")
                    .baseDailyPrice(1500)
                    .tariff("ECONOMY")
                    .clientBalance(100)
                    .build();
            poorCar.setPhone("+79990000000");
            try {
                manager.registerRental(POOR_EMAIL, poorCar);
                manager.processRentalByEmail(POOR_EMAIL, 3);
            } finally {
                // Демо-запись не должна остаться в БД, иначе статистика второго запуска изменится
                repository.deleteByEmail(POOR_EMAIL);
            }
        });
    }

    private static void printAllRentals(RentalManager manager) {
        System.out.println("\n=== ПОЛНЫЙ СПИСОК АРЕНД В БД H2 ===");
        manager.findAllRentals().forEach(car -> System.out.printf("  %-34s | %-30s | %-16s | %-16s | %-9s | баланс %.2f%n",
                car.getEmail(), car.getClientName(), car.getPhone(), car.getModel(), car.getTariff(),
                car.getClientBalance()));
    }

    private static void runDemo(String title, Action action) {
        System.out.println("\n--- " + title + " ---");
        try {
            action.run();
            System.out.println("(исключения не было)");
        } catch (Exception e) {
            System.out.println("[ОШИБКА] " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }
}
