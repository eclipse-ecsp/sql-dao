/*
 *
 *
 *   ******************************************************************************
 *
 *    Copyright (c) 2023-24 Harman International
 *
 *
 *
 *    Licensed under the Apache License, Version 2.0 (the "License");
 *
 *    you may not use this file except in compliance with the License.
 *
 *    You may obtain a copy of the License at
 *
 *
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 *
 *    Unless required by applicable law or agreed to in writing, software
 *
 *    distributed under the License is distributed on an "AS IS" BASIS,
 *
 *    WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *
 *    See the License for the specific language governing permissions and
 *
 *    limitations under the License.
 *
 *
 *
 *    SPDX-License-Identifier: Apache-2.0
 *
 *    *******************************************************************************
 *
 *
 */

package org.eclipse.ecsp.sql.migration;

import com.zaxxer.hikari.HikariDataSource;
import org.apache.commons.lang3.StringUtils;
import org.eclipse.ecsp.sql.dao.constants.MigrationConstants;
import org.eclipse.ecsp.sql.migration.MigrationException.MigrationErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.concurrent.TimeUnit;

/**
 * Per-schema PostgreSQL advisory lock, held for the whole migration of one schema.
 *
 * <p>The lock is session-level and taken on the migration connection itself, keyed on
 * {@code (namespace, hashtext(schema))}. Advisory locks are scoped to the current database. The connection is
 * evicted from its pool afterwards, which ends the session and releases the lock even if the explicit unlock
 * fails, including when the pod is killed.
 */
@Component
@ConditionalOnLiquibaseEnabled
public class SchemaMigrationLock {

    /** Fixed first key ("SQLD") so that sql-dao locks cannot collide with other advisory-lock users. */
    static final int LOCK_NAMESPACE = 0x53514C44;

    private static final Logger LOGGER = LoggerFactory.getLogger(SchemaMigrationLock.class);
    private static final long POLL_INTERVAL_MILLIS = 500L;
    private static final int NAMESPACE_PARAMETER = 1;
    private static final int SCHEMA_PARAMETER = 2;

    /**
     * Work executed on a migration connection while its schema's advisory lock is held.
     */
    @FunctionalInterface
    public interface LockedWork {

        /**
         * Runs the work.
         *
         * @param connection the locked migration connection
         * @throws SQLException on a database access failure
         */
        void execute(Connection connection) throws SQLException;
    }

    /**
     * Borrows a connection, locks the schema on it, runs the work, then releases the lock and evicts the
     * connection instead of returning it to the pool.
     *
     * @param dataSource the migration datasource
     * @param tenantId the tenant identifier, or {@code null} for shared-schema migrations
     * @param schema the schema to lock; {@code null} locks the connection's {@code current_schema()}
     * @param timeoutSeconds how long to wait for the lock
     * @param work the work to run
     * @throws MigrationException if the lock cannot be acquired or the work fails
     */
    public void withLockedConnection(DataSource dataSource, String tenantId, String schema, int timeoutSeconds,
            LockedWork work) {
        Connection connection = borrow(dataSource, tenantId);
        try {
            String lockSchema = schema != null ? schema : StringUtils.defaultString(connection.getSchema());
            acquire(connection, tenantId, lockSchema, timeoutSeconds);
            try {
                work.execute(connection);
            } finally {
                release(connection, lockSchema);
            }
        } catch (MigrationException e) {
            throw e;
        } catch (Exception e) {
            throw new MigrationException(String.format(MigrationConstants.MSG_MIGRATION_FAILED_FOR,
                    describe(tenantId, schema), e.getMessage()), tenantId, MigrationErrorCode.MIGRATION_FAILED, e);
        } finally {
            evict(dataSource, connection);
        }
    }

    /**
     * Acquires the schema's advisory lock, polling {@code pg_try_advisory_lock} because
     * {@code pg_advisory_lock} cannot time out.
     *
     * @param connection the migration connection
     * @param tenantId the tenant identifier, or {@code null}
     * @param schema the schema to lock
     * @param timeoutSeconds how long to wait
     * @throws MigrationException with {@link MigrationErrorCode#LOCK_ACQUISITION_FAILED} on timeout or error
     */
    public void acquire(Connection connection, String tenantId, String schema, int timeoutSeconds) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(Math.max(0, timeoutSeconds));
        try {
            while (!tryLock(connection, schema)) {
                long remainingMillis = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
                if (remainingMillis <= 0) {
                    throw new MigrationException(String.format(MigrationConstants.MSG_LOCK_TIMEOUT, timeoutSeconds,
                            describe(tenantId, schema)), tenantId, MigrationErrorCode.LOCK_ACQUISITION_FAILED);
                }
                Thread.sleep(Math.min(POLL_INTERVAL_MILLIS, remainingMillis));
            }
            LOGGER.debug(MigrationConstants.LOG_LOCK_ACQUIRED, describe(tenantId, schema));
        } catch (SQLException e) {
            throw new MigrationException(
                    String.format(MigrationConstants.MSG_LOCK_ACQUISITION_FAILED, describe(tenantId, schema)),
                    tenantId, MigrationErrorCode.LOCK_ACQUISITION_FAILED, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new MigrationException(
                    String.format(MigrationConstants.MSG_LOCK_WAIT_INTERRUPTED, describe(tenantId, schema)),
                    tenantId, MigrationErrorCode.LOCK_ACQUISITION_FAILED, e);
        }
    }

    /**
     * Releases the schema's advisory lock. Never throws: evicting the connection ends the session anyway.
     *
     * @param connection the migration connection
     * @param schema the locked schema
     */
    public void release(Connection connection, String schema) {
        try {
            if (!connection.getAutoCommit()) {
                connection.rollback();
            }
            try (PreparedStatement statement = connection.prepareStatement(MigrationConstants.UNLOCK_SQL)) {
                statement.setInt(NAMESPACE_PARAMETER, LOCK_NAMESPACE);
                statement.setString(SCHEMA_PARAMETER, schema);
                statement.execute();
            }
        } catch (SQLException e) {
            LOGGER.warn(MigrationConstants.LOG_LOCK_RELEASE_FAILED, schema, e);
        }
    }

    private static boolean tryLock(Connection connection, String schema) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(MigrationConstants.TRY_LOCK_SQL)) {
            statement.setInt(NAMESPACE_PARAMETER, LOCK_NAMESPACE);
            statement.setString(SCHEMA_PARAMETER, schema);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() && resultSet.getBoolean(1);
            }
        }
    }

    private static Connection borrow(DataSource dataSource, String tenantId) {
        try {
            return dataSource.getConnection();
        } catch (SQLException e) {
            throw new MigrationException(
                    String.format(MigrationConstants.MSG_CONNECTION_FAILED, describe(tenantId, null)),
                    tenantId, MigrationErrorCode.MIGRATION_FAILED, e);
        }
    }

    private static void evict(DataSource dataSource, Connection connection) {
        try {
            if (dataSource instanceof HikariDataSource hikariDataSource) {
                hikariDataSource.evictConnection(connection);
            } else {
                connection.close();
            }
        } catch (Exception e) {
            LOGGER.warn(MigrationConstants.LOG_EVICTION_FAILED, e);
        }
    }

    static String describe(String tenantId, String schema) {
        String target = tenantId != null ? String.format(MigrationConstants.TARGET_TENANT_FORMAT, tenantId)
                : MigrationConstants.TARGET_SHARED_SCHEMA;
        return schema != null && !schema.isEmpty()
                ? String.format(MigrationConstants.TARGET_WITH_SCHEMA_FORMAT, target, schema) : target;
    }
}
