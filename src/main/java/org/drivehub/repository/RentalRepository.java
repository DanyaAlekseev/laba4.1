package org.drivehub.repository;

import org.drivehub.exception.DataAccessException;
import org.drivehub.exception.PromoCodeExpiredException;
import org.drivehub.model.Car;
import org.drivehub.model.CorporateCar;
import org.drivehub.model.Insurance;
import org.drivehub.model.PersonalCar;
import org.drivehub.model.PromoCode;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.Date;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Слой доступа к данным (паттерн Repository). Весь SQL и вся работа с java.sql
 * находятся только здесь: model и billing про базу данных ничего не знают.
 *
 * Правила: только PreparedStatement (никакой конкатенации строк в SQL), а Connection,
 * PreparedStatement и ResultSet всегда закрываются через try-with-resources.
 */
public class RentalRepository {
    private static final String TYPE_PERSONAL = "PERSONAL";
    private static final String TYPE_CORPORATE = "CORPORATE";

    private final String jdbcUrl;
    private final String user;
    private final String password;

    public RentalRepository(String jdbcUrl, String user, String password) {
        this.jdbcUrl = jdbcUrl;
        this.user = user;
        this.password = password;
    }

    private Connection getConnection() throws SQLException {
        return DriverManager.getConnection(jdbcUrl, user, password);
    }

    // ===================== Инициализация =====================

    /** Читает schema.sql из resources и выполняет скрипт (CREATE TABLE IF NOT EXISTS ...). */
    public void initDatabase() {
        try (InputStream is = getClass().getClassLoader().getResourceAsStream("schema.sql")) {
            if (is == null) {
                throw new DataAccessException("Файл schema.sql не найден в папке resources");
            }
            String script = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))
                    .lines()
                    .collect(Collectors.joining("\n"));

            try (Connection conn = getConnection()) {
                for (String query : script.split(";")) {
                    if (hasSql(query)) {
                        // Даже для DDL используем PreparedStatement (без Statement вообще)
                        try (PreparedStatement stmt = conn.prepareStatement(query.trim())) {
                            stmt.execute();
                        }
                    }
                }
            }
        } catch (DataAccessException e) {
            throw e;
        } catch (Exception e) {
            throw new DataAccessException("Ошибка при инициализации базы данных", e);
        }
    }

    /** true, если в куске скрипта есть что-то кроме пустых строк и SQL-комментариев. */
    private static boolean hasSql(String chunk) {
        return chunk.lines().anyMatch(line -> !line.isBlank() && !line.trim().startsWith("--"));
    }

    // ===================== Запись =====================

    /**
     * Сохраняет аренду, её страховки и промокоды. Три INSERT выполняются в одной транзакции:
     * либо записаны все таблицы, либо (при ошибке) не записано ничего.
     */
    public void save(String email, Car car) {
        try (Connection conn = getConnection()) {
            conn.setAutoCommit(false); // начало транзакции
            try {
                insertRental(conn, email, car);
                insertInsurances(conn, email, car);
                insertPromos(conn, email, car);
                conn.commit();
            } catch (SQLException | RuntimeException e) {
                conn.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new DataAccessException("Ошибка при сохранении аренды для " + email, e);
        }
    }

    private void insertRental(Connection conn, String email, Car car) throws SQLException {
        String sql = """
                INSERT INTO rentals (email, client_name, phone, car_type, model, tariff,
                                     base_daily_price, cars_count, client_balance)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        boolean corporate = car instanceof CorporateCar;
        int carsCount = (car instanceof CorporateCar corp) ? corp.getActiveCarsCount() : 1;

        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, email);
            stmt.setString(2, car.getClientName());
            stmt.setString(3, car.getPhone());
            stmt.setString(4, corporate ? TYPE_CORPORATE : TYPE_PERSONAL);
            stmt.setString(5, car.getModel());
            stmt.setString(6, car.getTariff());
            stmt.setDouble(7, car.getBaseDailyPrice());
            stmt.setInt(8, carsCount);
            stmt.setDouble(9, car.getClientBalance());
            stmt.executeUpdate();
        }
    }

    private void insertInsurances(Connection conn, String email, Car car) throws SQLException {
        String sql = "INSERT INTO rental_insurances (rental_email, insurance_name, price_per_day) VALUES (?, ?, ?)";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            for (Insurance insurance : car.getAppliedInsurances()) {
                stmt.setString(1, email);
                stmt.setString(2, insurance.getName());
                stmt.setDouble(3, insurance.getPricePerDay());
                stmt.addBatch();
            }
            stmt.executeBatch();
        }
    }

    private void insertPromos(Connection conn, String email, Car car) throws SQLException {
        String sql = "INSERT INTO rental_promos (rental_email, promo_code, discount_percent, expiration_date) VALUES (?, ?, ?, ?)";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            for (PromoCode promo : car.getAppliedPromos()) {
                stmt.setString(1, email);
                stmt.setString(2, promo.getCode());
                stmt.setDouble(3, promo.getDiscountPercent());
                stmt.setDate(4, Date.valueOf(promo.getExpirationDate()));
                stmt.addBatch();
            }
            stmt.executeBatch();
        }
    }

    /** Сохраняет новый баланс клиента (после оплаты аренды), чтобы списание не пропало. */
    public void updateBalance(String email, double newBalance) {
        String sql = "UPDATE rentals SET client_balance = ? WHERE email = ?";
        try (Connection conn = getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setDouble(1, newBalance);
            stmt.setString(2, email);
            stmt.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("Ошибка при обновлении баланса для " + email, e);
        }
    }

    /** Удаляет аренду; страховки и промокоды удаляются каскадом (ON DELETE CASCADE). */
    public void deleteByEmail(String email) {
        String sql = "DELETE FROM rentals WHERE email = ?";
        try (Connection conn = getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, email);
            stmt.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("Ошибка при удалении аренды для " + email, e);
        }
    }

    // ===================== Чтение =====================

    /** Ищет аренду по email и подгружает страховки и промокоды из связанных таблиц. */
    public Optional<Car> findByEmail(String email) {
        String sql = "SELECT * FROM rentals WHERE email = ?";
        try (Connection conn = getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, email);
            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRowToCar(conn, rs));
                }
                return Optional.empty();
            }
        } catch (SQLException e) {
            throw new DataAccessException("Ошибка при поиске аренды по email: " + email, e);
        }
    }

    /** Все аренды из базы (для аналитики Stream API). Порядок стабильный: по email. */
    public List<Car> findAll() {
        String sql = "SELECT * FROM rentals ORDER BY email";
        List<Car> result = new ArrayList<>();
        try (Connection conn = getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql);
             ResultSet rs = stmt.executeQuery()) {
            while (rs.next()) {
                result.add(mapRowToCar(conn, rs));
            }
            return result;
        } catch (SQLException e) {
            throw new DataAccessException("Ошибка при получении списка всех аренд", e);
        }
    }

    public boolean existsByEmail(String email) {
        String sql = "SELECT 1 FROM rentals WHERE email = ?";
        try (Connection conn = getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, email);
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException e) {
            throw new DataAccessException("Ошибка при проверке email: " + email, e);
        }
    }

    public int count() {
        String sql = "SELECT COUNT(*) FROM rentals";
        try (Connection conn = getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql);
             ResultSet rs = stmt.executeQuery()) {
            rs.next();
            return rs.getInt(1);
        } catch (SQLException e) {
            throw new DataAccessException("Ошибка при подсчёте аренд", e);
        }
    }

    // ===================== Восстановление объектов из строк БД =====================

    /** Строит нужного наследника Car (PersonalCar / CorporateCar) и подгружает связанные данные. */
    private Car mapRowToCar(Connection conn, ResultSet rs) throws SQLException {
        String email = rs.getString("email");
        String model = rs.getString("model");
        String tariff = rs.getString("tariff");
        double basePrice = rs.getDouble("base_daily_price");
        double balance = rs.getDouble("client_balance");

        Car car;
        if (TYPE_CORPORATE.equalsIgnoreCase(rs.getString("car_type"))) {
            car = CorporateCar.builder()
                    .model(model)
                    .baseDailyPrice(basePrice)
                    .tariff(tariff)
                    .activeCarsCount(rs.getInt("cars_count"))
                    .clientBalance(balance)
                    .build();
        } else {
            car = PersonalCar.builder()
                    .model(model)
                    .baseDailyPrice(basePrice)
                    .tariff(tariff)
                    .clientBalance(balance)
                    .build();
        }
        car.setClientName(rs.getString("client_name"));
        car.setPhone(rs.getString("phone"));
        car.setEmail(email);

        loadInsurances(conn, email, car);
        loadPromos(conn, email, car);
        return car;
    }

    private void loadInsurances(Connection conn, String email, Car car) throws SQLException {
        String sql = "SELECT insurance_name, price_per_day FROM rental_insurances WHERE rental_email = ? ORDER BY id";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, email);
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    car.addInsurance(new Insurance(rs.getString("insurance_name"), rs.getDouble("price_per_day")));
                }
            }
        }
    }

    private void loadPromos(Connection conn, String email, Car car) throws SQLException {
        String sql = "SELECT promo_code, discount_percent, expiration_date FROM rental_promos WHERE rental_email = ? ORDER BY id";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, email);
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    PromoCode promo = new PromoCode(
                            rs.getString("promo_code"),
                            rs.getDouble("discount_percent"),
                            rs.getDate("expiration_date").toLocalDate());
                    try {
                        car.addPromo(promo);
                    } catch (PromoCodeExpiredException e) {
                        // Промокод был действителен при сохранении, но срок прошёл, пока запись лежала в БД.
                        // Просроченная скидка уже не применяется, поэтому при загрузке пропускаем его.
                    }
                }
            }
        }
    }
}
