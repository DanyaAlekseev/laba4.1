-- Основная таблица: одна строка = одна аренда (клиент идентифицируется по email)
CREATE TABLE IF NOT EXISTS rentals (
    email            VARCHAR(255)     PRIMARY KEY,
    client_name      VARCHAR(255)     NOT NULL,
    phone            VARCHAR(20)      NOT NULL,
    car_type         VARCHAR(20)      NOT NULL,
    model            VARCHAR(100)     NOT NULL,
    tariff           VARCHAR(20)      NOT NULL,
    base_daily_price DOUBLE PRECISION NOT NULL,
    cars_count       INT              NOT NULL DEFAULT 1,
    client_balance   DOUBLE PRECISION NOT NULL
);

-- Страховки аренды: связь 1-ко-многим (у одной аренды может быть несколько страховок)
CREATE TABLE IF NOT EXISTS rental_insurances (
    id             INT AUTO_INCREMENT PRIMARY KEY,
    rental_email   VARCHAR(255)     NOT NULL,
    insurance_name VARCHAR(255)     NOT NULL,
    price_per_day  DOUBLE PRECISION NOT NULL,
    FOREIGN KEY (rental_email) REFERENCES rentals(email) ON DELETE CASCADE
);

-- Промокоды аренды: связь 1-ко-многим (к аренде можно применить несколько промокодов)
CREATE TABLE IF NOT EXISTS rental_promos (
    id               INT AUTO_INCREMENT PRIMARY KEY,
    rental_email     VARCHAR(255)     NOT NULL,
    promo_code       VARCHAR(100)     NOT NULL,
    discount_percent DOUBLE PRECISION NOT NULL,
    expiration_date  DATE             NOT NULL,
    FOREIGN KEY (rental_email) REFERENCES rentals(email) ON DELETE CASCADE
);
