package org.drivehub.exception;

import lombok.experimental.StandardException;

/**
 * Непроверяемое исключение слоя доступа к данным: оборачивает технические SQLException,
 * чтобы бизнес-логика (billing) не зависела от JDBC.
 */
@StandardException
public class DataAccessException extends RuntimeException {
}
