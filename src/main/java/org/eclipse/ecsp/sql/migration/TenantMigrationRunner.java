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

import org.apache.commons.lang3.StringUtils;
import org.eclipse.ecsp.sql.dao.constants.MigrationConstants;
import org.eclipse.ecsp.sql.migration.MigrationDataSourceResolver.MigrationSession;
import org.eclipse.ecsp.sql.migration.MigrationException.MigrationErrorCode;
import org.eclipse.ecsp.sql.multitenancy.TenantDatabaseProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import javax.sql.DataSource;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Phases 2 and 3: provisions (opt-in) and migrates each tenant schema under its per-schema advisory lock.
 *
 * <p>An in-JVM per-tenant lock ensures that startup migration, runtime onboarding, and removal of the same tenant
 * never overlap; across pods the advisory lock does the same.
 *
 * <p>At startup, tenants are migrated one at a time, or by {@code sqldao.liquibase.parallelism} workers when that is
 * greater than one. Parallel workers never share a schema: tenants that declare the same schema are migrated once,
 * and the per-schema advisory lock serializes any that still collide.
 */
@Component
@ConditionalOnLiquibaseEnabled
public class TenantMigrationRunner {

    private static final Logger LOGGER = LoggerFactory.getLogger(TenantMigrationRunner.class);

    private final SqlDaoLiquibaseProperties properties;
    private final MigrationDataSourceResolver resolver;
    private final SchemaMigrationLock schemaLock;
    private final SchemaProvisioningService provisioningService;
    private final LiquibaseMigrationService liquibaseService;
    private final InfrastructureMigrationRunner infrastructureRunner;
    private final MigrationRetryExecutor retryExecutor;
    private final Map<String, DataSource> targetDataSources;
    private final Map<String, TenantDatabaseProperties> tenantConfigMap;
    private final ConcurrentMap<String, ReentrantLock> tenantLocks = new ConcurrentHashMap<>();

    /**
     * Creates the runner.
     *
     * @param properties the Liquibase migration properties
     * @param resolver the migration datasource resolver
     * @param schemaLock the per-schema advisory lock
     * @param provisioningService the schema provisioning service
     * @param liquibaseService the Liquibase command runner
     * @param infrastructureRunner the Phase 1 runner, used for runtime onboarding
     * @param retryExecutor retries an attempt that failed
     * @param targetDataSources the tenant pools by tenant identifier
     * @param tenantConfigMap the tenant properties by tenant identifier
     */
    public TenantMigrationRunner(SqlDaoLiquibaseProperties properties, MigrationDataSourceResolver resolver,
            SchemaMigrationLock schemaLock, SchemaProvisioningService provisioningService,
            LiquibaseMigrationService liquibaseService, InfrastructureMigrationRunner infrastructureRunner,
            MigrationRetryExecutor retryExecutor,
            @Qualifier(MigrationConstants.TARGET_DATA_SOURCES_BEAN) Map<String, DataSource> targetDataSources,
            @Qualifier(MigrationConstants.TENANT_CONFIG_MAP_BEAN)
            Map<String, TenantDatabaseProperties> tenantConfigMap) {
        this.properties = properties;
        this.resolver = resolver;
        this.schemaLock = schemaLock;
        this.provisioningService = provisioningService;
        this.liquibaseService = liquibaseService;
        this.infrastructureRunner = infrastructureRunner;
        this.retryExecutor = retryExecutor;
        this.targetDataSources = targetDataSources;
        this.tenantConfigMap = tenantConfigMap;
    }

    /**
     * Returns the in-JVM lock of a tenant.
     *
     * @param tenantId the tenant identifier
     * @return the tenant's reentrant lock
     */
    public Lock tenantLock(String tenantId) {
        return this.tenantLocks.computeIfAbsent(tenantId, id -> new ReentrantLock());
    }

    /**
     * Migrates every tenant, in tenant-ID order when sequential, whether or not Phase 1 succeeded for its
     * database. Tenants that declare the same schema in the same database are migrated once. With
     * {@code sqldao.liquibase.parallelism} above one, up to that many tenants are migrated at the same time, and
     * this method returns only after every started migration has finished. A failed tenant is logged and the rest
     * are still migrated; the method does not throw for migration failures.
     *
     * @param tenants the tenants by identifier
     * @param session the migration session that owns the admin pools
     * @return identifiers of tenants that failed or were skipped
     */
    public Set<String> migrateAllTenants(Map<String, TenantDatabaseProperties> tenants, MigrationSession session) {
        Set<String> failedTenants = new TreeSet<>();
        Map<String, TenantDatabaseProperties> toMigrate = selectTenants(tenants, failedTenants);
        if (!toMigrate.isEmpty()) {
            int workers = Math.min(this.properties.getParallelism(), toMigrate.size());
            failedTenants.addAll(migrateInParallel(toMigrate, workers, session));
        }
        return failedTenants;
    }

    /**
     * Migrates a tenant that is being onboarded at runtime, before its route is published. Runs Phase 1 for its
     * database first when a public changelog is set; the tenant is migrated even when Phase 1 failed. Never throws
     * for migration failures.
     *
     * @param tenantId the tenant identifier
     * @param tenant the tenant properties
     * @param tenantPool the tenant's new, not yet registered pool
     * @return {@code true} if the tenant's own migration succeeded
     */
    public boolean migrateTenant(String tenantId, TenantDatabaseProperties tenant, DataSource tenantPool) {
        Lock lock = tenantLock(tenantId);
        lock.lock();
        try (MigrationSession session = this.resolver.openSession()) {
            boolean runPhaseOne = StringUtils.isNotBlank(this.properties.getPublicChangeLog());
            if (runPhaseOne && !this.infrastructureRunner.migrateDatabase(
                    this.resolver.databaseOf(tenantId, tenant), session)) {
                LOGGER.error(MigrationConstants.LOG_PHASE_ONE_FAILED_FOR_TENANT_DATABASE, tenantId);
            }
            migrateSchema(tenantId, tenant, tenantPool, session);
            return true;
        } catch (RuntimeException e) {
            LOGGER.error(MigrationConstants.LOG_TENANT_MIGRATION_FAILED, tenantId, e.getMessage(), e);
            return false;
        } finally {
            lock.unlock();
        }
    }

    /**
     * Rolls back the last {@code count} changesets of a configured tenant with Liquibase {@code rollbackCount}.
     * Run it while the service is not deploying, so that a starting pod does not immediately re-apply them.
     *
     * @param tenantId the tenant identifier
     * @param count number of changesets to roll back, must be positive
     * @throws MigrationException if the tenant or count is invalid, or the rollback fails
     */
    public void rollbackTenant(String tenantId, int count) {
        if (StringUtils.isBlank(tenantId) || count < 1) {
            throw new MigrationException(MigrationConstants.MSG_ROLLBACK_REQUEST_INVALID,
                    tenantId, MigrationErrorCode.INVALID_CONFIGURATION);
        }
        TenantDatabaseProperties tenant = this.tenantConfigMap.get(tenantId);
        if (tenant == null) {
            throw new MigrationException(String.format(MigrationConstants.MSG_TENANT_CONFIG_NOT_FOUND, tenantId),
                    tenantId, MigrationErrorCode.INVALID_CONFIGURATION);
        }
        Lock lock = tenantLock(tenantId);
        lock.lock();
        try {
            try (MigrationSession session = this.resolver.openSession()) {
                DataSource dataSource = session.resolve(tenantId, tenant, this.targetDataSources.get(tenantId));
                this.schemaLock.withLockedConnection(dataSource, tenantId, tenant.getSchema(),
                        this.properties.getLockTimeoutSeconds(), connection -> this.liquibaseService
                                .rollbackMigrations(connection, tenantId, tenant.getSchema(), count));
                LOGGER.info(MigrationConstants.LOG_ROLLED_BACK, count, tenantId);
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * Picks the tenants to migrate, in tenant-ID order. Done before any worker starts, so that schema
     * de-duplication needs no shared mutable state. A tenant whose JDBC URL is unusable is added to
     * {@code failedTenants} and left out.
     */
    private Map<String, TenantDatabaseProperties> selectTenants(Map<String, TenantDatabaseProperties> tenants,
            Set<String> failedTenants) {
        Map<String, TenantDatabaseProperties> selected = new LinkedHashMap<>();
        Set<String> migratedSchemas = new HashSet<>();
        for (Map.Entry<String, TenantDatabaseProperties> entry : new TreeMap<>(tenants).entrySet()) {
            String tenantId = entry.getKey();
            TenantDatabaseProperties tenant = entry.getValue();
            String databaseKey;
            try {
                databaseKey = MigrationDataSourceResolver.normalizeJdbcUrl(tenant.getJdbcUrl());
            } catch (MigrationException e) {
                LOGGER.error(MigrationConstants.LOG_TENANT_SKIPPED, tenantId, e.getMessage());
                failedTenants.add(tenantId);
                continue;
            }
            if (tenant.getSchema() != null && !migratedSchemas.add(
                    String.format(MigrationConstants.DATABASE_SCHEMA_KEY_FORMAT, databaseKey, tenant.getSchema()))) {
                LOGGER.warn(MigrationConstants.LOG_SCHEMA_ALREADY_MIGRATED, tenantId, tenant.getSchema(),
                        databaseKey);
            } else {
                selected.put(tenantId, tenant);
            }
        }
        return selected;
    }

    private Set<String> migrateInParallel(Map<String, TenantDatabaseProperties> tenants, int workers,
            MigrationSession session) {
        LOGGER.info(MigrationConstants.LOG_MIGRATING_TENANTS, tenants.size(), workers);
        Set<String> failedTenants = ConcurrentHashMap.newKeySet();
        AtomicInteger threadNumber = new AtomicInteger();
        ExecutorService executor = Executors.newFixedThreadPool(workers, runnable -> {
            Thread thread = new Thread(runnable,
                    MigrationConstants.WORKER_THREAD_PREFIX + threadNumber.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        });
        try {
            List<Future<?>> futures = new ArrayList<>();
            tenants.forEach((tenantId, tenant) -> futures.add(executor.submit(() -> {
                if (!migrateUnderTenantLock(tenantId, tenant, session)) {
                    failedTenants.add(tenantId);
                }
            })));
            awaitAll(futures, executor);
        } finally {
            executor.shutdown();
        }
        return failedTenants;
    }

    /**
     * Waits for every submitted migration, so that no worker still uses the session's pools when the caller closes
     * it. When the waiting thread is interrupted, pending tenants are dropped and running workers are interrupted.
     */
    private static void awaitAll(List<Future<?>> futures, ExecutorService executor) {
        for (Future<?> future : futures) {
            try {
                future.get();
            } catch (ExecutionException e) {
                LOGGER.error(MigrationConstants.LOG_WORKER_FAILED, e.getCause().getMessage(),
                        e.getCause());
            } catch (InterruptedException e) {
                executor.shutdownNow();
                Thread.currentThread().interrupt();
                LOGGER.error(MigrationConstants.LOG_MIGRATION_INTERRUPTED);
                return;
            }
        }
    }

    private boolean migrateUnderTenantLock(String tenantId, TenantDatabaseProperties tenant,
            MigrationSession session) {
        Lock lock = tenantLock(tenantId);
        lock.lock();
        try {
            migrateSchema(tenantId, tenant, this.targetDataSources.get(tenantId), session);
            return true;
        } catch (RuntimeException e) {
            LOGGER.error(MigrationConstants.LOG_TENANT_MIGRATION_FAILED, tenantId, e.getMessage(), e);
            return false;
        } finally {
            lock.unlock();
        }
    }

    private void migrateSchema(String tenantId, TenantDatabaseProperties tenant, DataSource tenantPool,
            MigrationSession session) {
        String schema = tenant.getSchema();
        // One attempt resolves the datasource too, because creating an admin pool fails when the database is down.
        this.retryExecutor.run(String.format(MigrationConstants.TARGET_TENANT_FORMAT, tenantId), () -> {
            DataSource dataSource = session.resolve(tenantId, tenant, tenantPool);
            this.schemaLock.withLockedConnection(dataSource, tenantId, schema,
                    this.properties.getLockTimeoutSeconds(), connection -> {
                        if (schema != null) {
                            this.provisioningService.ensureSchema(connection, tenantId, schema);
                        }
                        this.liquibaseService.runMigrations(connection, tenantId, schema,
                                this.properties.getChangeLog());
                    });
        });
        LOGGER.info(MigrationConstants.LOG_TENANT_MIGRATED, tenantId);
    }
}
