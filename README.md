# DriveHub

Система учёта и тарификации проката автомобилей (Лабораторная работа №4, часть 1:
слой персистентности, JDBC + H2).
Java 17, Maven, JDBC, H2, Lombok, Datafaker, Stream API, JUnit 5.

## Сборка и запуск

```bash
mvn clean test      # очистка + модульные и интеграционные тесты (H2 in-memory)
mvn package         # сборка fat-jar: target/drivehub-1.0.jar
java -jar target/drivehub-1.0.jar
```

Если в Windows-консоли вместо русских букв «кракозябры»:

```bash
chcp 65001
java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -jar target/drivehub-1.0.jar
```

## Демонстрация персистентности

* **Первый запуск**: база пуста, генерируется 30 клиентов (Datafaker), они сохраняются в файл
  `./data/drivehub_db.mv.db`, выводится статистика.
* **Второй запуск**: клиенты читаются из файла БД, генерация пропускается, статистика та же самая.
  (Чтобы увидеть «с нуля» - удалите папку `data/`.)

## IntelliJ IDEA

* Установить плагин **Lombok** (обычно уже есть в комплекте).
* Settings -> Build, Execution, Deployment -> Compiler -> Annotation Processors -> **Enable annotation processing**.

## Структура

```
src/main/java/org/drivehub
  Main.java                  - запуск: БД, аналитика, оплата, уведомления, демо ошибок
  billing/RentalManager      - бизнес-логика, работает через RentalRepository
  repository/RentalRepository- весь SQL и JDBC (PreparedStatement + try-with-resources)
  model/                     - Car, PersonalCar, CorporateCar, Insurance, PromoCode
  exception/                 - исключения (@StandardException), в т.ч. DataAccessException
  service/, service/impl/    - уведомления (email, SMS)
  util/RentalDataGenerator   - Datafaker
src/main/resources/schema.sql - DDL: rentals, rental_insurances, rental_promos
src/test/java/org/drivehub
  repository/RentalRepositoryTest - Save & Load, PK, каскад, SQL-инъекция (jdbc:h2:mem:testdb)
  billing/RentalManagerTest       - Stream API, исключения, оплата, валидация перед записью в БД
  model/CarPricingTest            - расчёт цен, исключения
```

## Схема БД

* `rentals` (PK `email`): client_name, **phone**, car_type (PERSONAL/CORPORATE), model, tariff,
  base_daily_price, cars_count, client_balance
* `rental_insurances` (FK -> rentals.email): insurance_name, price_per_day
* `rental_promos` (FK -> rentals.email): promo_code, discount_percent, expiration_date

Связи 1-ко-многим, `ON DELETE CASCADE`.
