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
import org.eclipse.ecsp.sql.migration.MigrationDataSourceResolver.DatabaseTarget;
import org.eclipse.ecsp.sql.migration.MigrationException.MigrationErrorCode;
import org.eclipse.ecsp.sql.multitenancy.TenantDatabaseProperties;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Configuration checks that always fail startup, whatever the {@code startup-mode} is.
 */
@Component
@ConditionalOnLiquibaseEnabled
public class MigrationConfigurationValidator {

    private final SqlDaoLiquibaseProperties properties;
    private final MigrationDataSourceResolver resolver;
    private final Environment environment;

    /**
     * Creates the validator.
     *
     * @param properties the Liquibase migration properties
     * @param resolver the migration datasource resolver
     * @param environment the Spring environment
     */
    public MigrationConfigurationValidator(SqlDaoLiquibaseProperties properties, MigrationDataSourceResolver resolver,
            Environment environment) {
        this.properties = properties;
        this.resolver = resolver;
        this.environment = environment;
    }

    /**
     * Validates the global configuration and every database.
     *
     * @param tenants the tenants by identifier
     * @throws MigrationException with {@link MigrationErrorCode#INVALID_CONFIGURATION} listing every problem
     */
    public void validate(Map<String, TenantDatabaseProperties> tenants) {
        List<String> errors = new ArrayList<>(validateGlobal());
        errors.addAll(validateDatabases(tenants));
        if (!errors.isEmpty()) {
            throw new MigrationException(MigrationConstants.INVALID_CONFIGURATION_HEADER + System.lineSeparator()
                    + MigrationConstants.ERROR_LINE_PREFIX + String.join(
                            System.lineSeparator() + MigrationConstants.ERROR_LINE_PREFIX, errors), null,
                    MigrationErrorCode.INVALID_CONFIGURATION);
        }
    }

    private List<String> validateGlobal() {
        List<String> errors = new ArrayList<>();
        if (StringUtils.isBlank(this.properties.getChangeLog())) {
            errors.add(MigrationConstants.ERR_CHANGE_LOG_REQUIRED);
        }
        if (Boolean.TRUE.equals(
                this.environment.getProperty(MigrationConstants.DEFER_DATASOURCE_INITIALIZATION, Boolean.class))) {
            errors.add(MigrationConstants.ERR_DEFER_DATASOURCE_INITIALIZATION);
        }
        if (this.properties.getParallelism() < 1) {
            errors.add(String.format(MigrationConstants.ERR_PARALLELISM, this.properties.getParallelism()));
        }
        if (this.properties.getRetry().getMaxAttempts() < 1) {
            errors.add(String.format(MigrationConstants.ERR_RETRY_MAX_ATTEMPTS,
                    this.properties.getRetry().getMaxAttempts()));
        }
        if (this.properties.getRetry().getDelayMs() < 0) {
            errors.add(String.format(MigrationConstants.ERR_RETRY_DELAY,
                    this.properties.getRetry().getDelayMs()));
        }
        errors.addAll(validateAdminAliases());
        return errors;
    }

    private List<String> validateAdminAliases() {
        List<String> errors = new ArrayList<>();
        Map<String, String> aliasByDatabase = new HashMap<>();
        new TreeMap<>(this.properties.getAdmin()).forEach((alias, admin) -> {
            if (StringUtils.isBlank(admin.getJdbcUrl())) {
                errors.add(String.format(MigrationConstants.ERR_ADMIN_URL_REQUIRED, alias));
                return;
            }
            String database;
            try {
                database = MigrationDataSourceResolver.normalizeJdbcUrl(admin.getJdbcUrl());
            } catch (MigrationException e) {
                errors.add(String.format(MigrationConstants.ERR_ADMIN_URL_INVALID, alias, e.getMessage()));
                return;
            }
            String other = aliasByDatabase.putIfAbsent(database, alias);
            if (other != null) {
                errors.add(String.format(MigrationConstants.ERR_ADMIN_SAME_DATABASE, other, alias));
            }
        });
        return errors;
    }

    private List<String> validateDatabases(Map<String, TenantDatabaseProperties> tenants) {
        List<String> errors = new ArrayList<>();
        if (StringUtils.isBlank(this.properties.getPublicChangeLog())) {
            return errors;
        }
        for (DatabaseTarget target : this.resolver.distinctDatabases(tenants)) {
            if (target.adminAlias() == null) {
                errors.add(String.format(MigrationConstants.ERR_NO_ADMIN_ALIAS_FOR_DATABASE, target.key(),
                        target.tenantIds()));
            }
        }
        return errors;
    }
}
