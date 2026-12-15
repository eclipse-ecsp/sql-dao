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
import org.eclipse.ecsp.sql.dao.constants.MultitenantConstants;
import org.eclipse.ecsp.sql.migration.MigrationDataSourceResolver.MigrationSession;
import org.eclipse.ecsp.sql.migration.SqlDaoLiquibaseProperties.StartupMode;
import org.eclipse.ecsp.sql.multitenancy.TenantDatabaseProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Runs the startup migration phases.
 *
 * <p>In {@code blocking} mode the phases run in {@link #afterPropertiesSet()}. This bean is reported as a
 * database initializer by {@link MigrationDatabaseInitializerDetector}, so the {@code EntityManagerFactory}, JDBC
 * templates, and {@code @DependsOnDatabaseInitialization} beans are created only after migrations complete. In
 * {@code async} mode the phases run on a single background thread that starts from {@link #afterPropertiesSet()}, so
 * the migrations overlap with the rest of the application startup; startup code that touches tenant tables may then
 * run before they are migrated. Configuration checks always run in {@link #afterPropertiesSet()} and always fail
 * startup. A migration failure never does: it is retried, then logged, and the application continues without that
 * tenant migrated.
 */
@Component
@ConditionalOnLiquibaseEnabled
public class MigrationStartupCoordinator implements InitializingBean, DisposableBean {

    private static final Logger LOGGER = LoggerFactory.getLogger(MigrationStartupCoordinator.class);

    private final SqlDaoLiquibaseProperties properties;
    private final MigrationConfigurationValidator validator;
    private final MigrationDataSourceResolver resolver;
    private final InfrastructureMigrationRunner infrastructureRunner;
    private final TenantMigrationRunner tenantRunner;
    private final Map<String, TenantDatabaseProperties> tenantConfigMap;
    private final boolean multitenancyEnabled;
    private final AtomicReference<ExecutorService> executor = new AtomicReference<>();

    /**
     * Creates the coordinator.
     *
     * @param properties the Liquibase migration properties
     * @param validator the configuration validator
     * @param resolver the migration datasource resolver
     * @param infrastructureRunner the Phase 1 runner
     * @param tenantRunner the Phase 2 and 3 runner
     * @param tenantConfigMap the configured tenants
     * @param multitenancyEnabled whether multitenancy is enabled
     */
    public MigrationStartupCoordinator(SqlDaoLiquibaseProperties properties, MigrationConfigurationValidator validator,
            MigrationDataSourceResolver resolver, InfrastructureMigrationRunner infrastructureRunner,
            TenantMigrationRunner tenantRunner,
            @Qualifier(MigrationConstants.TENANT_CONFIG_MAP_BEAN) Map<String, TenantDatabaseProperties> tenantConfigMap,
            @Value(MigrationConstants.MULTITENANCY_ENABLED_EXPRESSION) boolean multitenancyEnabled) {
        this.properties = properties;
        this.validator = validator;
        this.resolver = resolver;
        this.infrastructureRunner = infrastructureRunner;
        this.tenantRunner = tenantRunner;
        this.tenantConfigMap = tenantConfigMap;
        this.multitenancyEnabled = multitenancyEnabled;
    }

    /**
     * Validates the configuration, then runs the startup phases: in {@code blocking} mode before returning, in
     * {@code async} mode on a background thread.
     *
     * @throws MigrationException on invalid configuration
     */
    @Override
    public void afterPropertiesSet() {
        Map<String, TenantDatabaseProperties> tenants = snapshot();
        this.validator.validate(tenants);
        if (this.properties.getStartupMode() == StartupMode.BLOCKING) {
            runPhases(tenants);
        } else {
            LOGGER.info(MigrationConstants.LOG_STARTUP_IN_BACKGROUND);
            startBackgroundMigration(tenants);
        }
    }

    private void startBackgroundMigration(Map<String, TenantDatabaseProperties> tenants) {
        ExecutorService migrationExecutor = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, MigrationConstants.MIGRATION_THREAD_NAME);
            thread.setDaemon(true);
            return thread;
        });
        this.executor.set(migrationExecutor);
        migrationExecutor.execute(() -> runPhases(tenants));
    }

    /**
     * Stops the {@code async} migration thread.
     */
    @Override
    public void destroy() {
        ExecutorService current = this.executor.getAndSet(null);
        if (current != null) {
            current.shutdownNow();
        }
    }

    /**
     * Runs the phases. A failure is logged and never propagates, so the application keeps starting.
     */
    private void runPhases(Map<String, TenantDatabaseProperties> tenants) {
        long start = System.currentTimeMillis();
        LOGGER.info(MigrationConstants.LOG_RUNNING_MIGRATIONS, tenants.size());
        try (MigrationSession session = this.resolver.openSession()) {

            Set<String> failedDatabases = new TreeSet<>();
            if (StringUtils.isBlank(this.properties.getPublicChangeLog())) {
                LOGGER.info(MigrationConstants.LOG_PHASE_ONE_SKIPPED);
            } else {
                failedDatabases = this.infrastructureRunner.runInfrastructureMigrations(tenants, session);
            }
            // irrespective of failure in phase 1, continue with tenant migrations for phase 2 and 3
            Set<String> failedTenants = this.tenantRunner.migrateAllTenants(tenants, session);
            if (failedDatabases.isEmpty() && failedTenants.isEmpty()) {
                LOGGER.info(MigrationConstants.LOG_MIGRATIONS_COMPLETED, System.currentTimeMillis() - start);
            } else {
                LOGGER.error(MigrationConstants.LOG_MIGRATIONS_DEGRADED, failedDatabases, failedTenants);
            }
        } catch (RuntimeException e) {
            LOGGER.error(MigrationConstants.LOG_STARTUP_MIGRATIONS_FAILED, e.getMessage(), e);
        }
    }

    /**
     * Copies the tenants, so that concurrent runtime onboarding cannot disturb iteration. The tenant map is a
     * {@code ConcurrentHashMap}, so copying it while it is mutated is safe. Only the default tenant has a pool
     * when multitenancy is disabled.
     */
    private Map<String, TenantDatabaseProperties> snapshot() {
        Map<String, TenantDatabaseProperties> copy = new TreeMap<>(this.tenantConfigMap);
        if (!this.multitenancyEnabled) {
            copy.keySet().retainAll(Set.of(MultitenantConstants.DEFAULT_TENANT_ID));
        }
        return Collections.unmodifiableMap(copy);
    }
}
