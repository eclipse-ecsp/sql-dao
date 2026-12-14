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

import org.eclipse.ecsp.sql.dao.constants.MigrationConstants;
import org.eclipse.ecsp.sql.migration.MigrationException.MigrationErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Validates schema names and creates missing tenant schemas (Phase 2).
 *
 * <p>Schema names are interpolated into DDL, because PostgreSQL accepts no bind
 * parameters for identifiers. Every name is therefore validated before it reaches a statement, and quoted.
 */
@Service
@ConditionalOnLiquibaseEnabled
public class SchemaProvisioningService {

    private static final Logger LOGGER = LoggerFactory.getLogger(SchemaProvisioningService.class);

    private static final Pattern SCHEMA_NAME = Pattern.compile(MigrationConstants.SCHEMA_NAME_REGEX);
    private static final Set<String> DUPLICATE_SQL_STATES = Set.of(MigrationConstants.SQL_STATE_DUPLICATE_SCHEMA,
            MigrationConstants.SQL_STATE_UNIQUE_VIOLATION);

    private final SqlDaoLiquibaseProperties properties;

    /**
     * Creates the service.
     *
     * @param properties the Liquibase migration properties
     */
    public SchemaProvisioningService(SqlDaoLiquibaseProperties properties) {
        this.properties = properties;
    }

    /**
     * Validates a tenant schema name. In addition to the shared-schema rules, a tenant schema must not equal the
     * configured {@code public-schema}.
     *
     * @param schema the tenant schema name
     * @throws MigrationException with {@link MigrationErrorCode#INVALID_CONFIGURATION} if the name is rejected
     */
    public void validateSchemaName(String schema) {
        validateSharedSchemaName(schema);
        if (schema.equals(this.properties.getPublicSchema())) {
            throw invalid(String.format(MigrationConstants.MSG_SCHEMA_IS_SHARED, schema));
        }
    }

    /**
     * Validates a schema name: lower-case, at most 63 characters, not reserved by PostgreSQL.
     *
     * @param schema the schema name
     * @throws MigrationException with {@link MigrationErrorCode#INVALID_CONFIGURATION} if the name is rejected
     */
    public void validateSharedSchemaName(String schema) {
        if (schema == null || !SCHEMA_NAME.matcher(schema).matches()) {
            throw invalid(String.format(MigrationConstants.MSG_SCHEMA_NAME_MISMATCH, schema, SCHEMA_NAME.pattern()));
        }
        if (schema.startsWith(MigrationConstants.RESERVED_SCHEMA_PREFIX)) {
            throw invalid(String.format(MigrationConstants.MSG_SCHEMA_NAME_RESERVED_PREFIX, schema));
        }
        if (MigrationConstants.INFORMATION_SCHEMA.equals(schema)) {
            throw invalid(String.format(MigrationConstants.MSG_SCHEMA_NAME_RESERVED, schema));
        }
    }

    /**
     * Creates the tenant schema if it does not exist. Callers hold the schema's advisory lock; a concurrent
     * creation that still slips through ({@code 42P06} or {@code 23505}) is treated as success.
     *
     * @param connection the migration connection
     * @param tenantId the tenant identifier
     * @param schema the tenant schema
     * @throws MigrationException with {@link MigrationErrorCode#SCHEMA_CREATION_FAILED} on failure
     */
    public void ensureSchema(Connection connection, String tenantId, String schema) {
        validateSchemaName(schema);
        try {
            if (schemaExists(connection, schema)) {
                LOGGER.debug(MigrationConstants.LOG_SCHEMA_EXISTS, schema, tenantId);
                return;
            }
            try (Statement statement = connection.createStatement()) {
                String sql = MigrationConstants.CREATE_SCHEMA_SQL_PREFIX + quote(schema);
                statement.execute(sql); // NOSONAR validated and quoted
            }
            LOGGER.info(MigrationConstants.LOG_SCHEMA_CREATED, schema, tenantId);
        } catch (SQLException e) {
            if (DUPLICATE_SQL_STATES.contains(e.getSQLState())) {
                LOGGER.info(MigrationConstants.LOG_SCHEMA_CREATED_CONCURRENTLY, schema, tenantId);
                return;
            }
            throw new MigrationException(String.format(MigrationConstants.MSG_SCHEMA_CREATION_FAILED, schema, tenantId),
                    tenantId, MigrationErrorCode.SCHEMA_CREATION_FAILED, e);
        }
    }

    /**
     * Quotes an identifier, doubling any embedded double quote so that it cannot end the identifier early.
     *
     * @param identifier the identifier
     * @return the quoted identifier
     */
    static String quote(String identifier) {
        return MigrationConstants.QUOTE + identifier.replace(MigrationConstants.QUOTE, MigrationConstants.ESCAPED_QUOTE)
                + MigrationConstants.QUOTE;
    }

    private static boolean schemaExists(Connection connection, String schema) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(MigrationConstants.SCHEMA_EXISTS_SQL)) {
            statement.setString(1, schema);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next();
            }
        }
    }

    private static MigrationException invalid(String message) {
        return new MigrationException(message, null, MigrationErrorCode.INVALID_CONFIGURATION);
    }
}
