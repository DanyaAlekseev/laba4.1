package org.drivehub.repository;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;

/** Вспомогательный класс для тестов: чистая in-memory база H2 для каждого теста. */
public final class TestDb {
    /** In-memory БД: не создаёт файлов и не трогает рабочую базу ./data/drivehub_db. */
    public static final String URL = "jdbc:h2:mem:testdb;DB_CLOSE_DELAY=-1";
    public static final String USER = "sa";
    public static final String PASSWORD = "";

    private TestDb() {
    }

    /** Удаляет все таблицы (DB_CLOSE_DELAY=-1 держит базу живой между тестами), затем создаёт их заново. */
    public static RentalRepository freshRepository() {
        try (Connection conn = DriverManager.getConnection(URL, USER, PASSWORD);
             PreparedStatement stmt = conn.prepareStatement("DROP ALL OBJECTS")) {
            stmt.execute();
        } catch (SQLException e) {
            throw new IllegalStateException("Не удалось очистить тестовую БД", e);
        }
        RentalRepository repository = new RentalRepository(URL, USER, PASSWORD);
        repository.initDatabase();
        return repository;
    }
}
