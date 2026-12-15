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
import org.eclipse.ecsp.sql.migration.MigrationDataSourceResolver.DatabaseTarget;
import org.eclipse.ecsp.sql.migration.MigrationDataSourceResolver.MigrationSession;
import org.eclipse.ecsp.sql.multitenancy.TenantDatabaseProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import javax.sql.DataSource;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Phase 1: applies the public changelog to the shared schema once per distinct database, on its admin pool.
 */
@Component
@ConditionalOnLiquibaseEnabled
public class InfrastructureMigrationRunner {

    private static final Logger LOGGER = LoggerFactory.getLogger(InfrastructureMigrationRunner.class);

    private final SqlDaoLiquibaseProperties properties;
    private final MigrationDataSourceResolver resolver;
    private final SchemaMigrationLock schemaLock;
    private final LiquibaseMigrationService liquibaseService;
    private final MigrationRetryExecutor retryExecutor;

    /**
     * Creates the runner.
     *
     * @param properties the Liquibase migration properties
     * @param resolver the migration datasource resolver
     * @param schemaLock the per-schema advisory lock
     * @param liquibaseService the Liquibase command runner
     * @param retryExecutor retries an attempt that failed
     */
    public InfrastructureMigrationRunner(SqlDaoLiquibaseProperties properties, MigrationDataSourceResolver resolver,
            SchemaMigrationLock schemaLock, LiquibaseMigrationService liquibaseService,
            MigrationRetryExecutor retryExecutor) {
        this.properties = properties;
        this.resolver = resolver;
        this.schemaLock = schemaLock;
        this.liquibaseService = liquibaseService;
        this.retryExecutor = retryExecutor;
    }

    /**
     * Runs Phase 1 for every distinct database of the given tenants.
     * The caller decides whether Phase 1 applies, that is, whether a public changelog is set.
     *
     * @param tenants the tenants by identifier
     * @param session the migration session that owns the admin pools
     * @return keys of databases whose Phase 1 failed; their tenants are not migrated
     */
    public Set<String> runInfrastructureMigrations(Map<String, TenantDatabaseProperties> tenants,
            MigrationSession session) {
        Set<String> failedDatabases = new TreeSet<>();
        for (DatabaseTarget target : this.resolver.distinctDatabases(tenants)) {
            if (!migrateDatabase(target, session)) {
                failedDatabases.add(target.key());
            }
        }
        return failedDatabases;
    }

    /**
     * Runs Phase 1 for one database under the shared schema's advisory lock.
     *
     * @param target the database
     * @param session the migration session that owns the admin pools
     * @return {@code true} on success, {@code false} on failure, which is logged and not thrown
     */
    public boolean migrateDatabase(DatabaseTarget target, MigrationSession session) {
        String publicSchema = this.properties.getPublicSchema();
        try {
            String retryTarget = String.format(MigrationConstants.RETRY_TARGET_SHARED_SCHEMA_FORMAT, target.key());
            this.retryExecutor.run(retryTarget, () -> {
                DataSource adminPool = session.resolveForDatabase(target);
                this.schemaLock.withLockedConnection(adminPool, null, publicSchema,
                        this.properties.getLockTimeoutSeconds(),
                        connection -> this.liquibaseService.runPublicMigrations(connection, publicSchema,
                                this.properties.getPublicChangeLog()));
            });
            LOGGER.info(MigrationConstants.LOG_PHASE_ONE_COMPLETED, target.key());
            return true;
        } catch (RuntimeException e) {
            LOGGER.error(MigrationConstants.LOG_PHASE_ONE_FAILED, target.key(),
                    target.tenantIds(), e.getMessage(), e);
            return false;
        }
    }
}
