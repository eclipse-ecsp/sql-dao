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

package org.eclipse.ecsp.sql.dao.constants;

/**
 * Constants for Liquibase migration support.
 */
public final class MigrationConstants {

    /** Prefix of all Liquibase migration properties. */
    public static final String LIQUIBASE_PREFIX = "sqldao.liquibase";

    /** Master switch for Liquibase migration support. */
    public static final String LIQUIBASE_ENABLED = LIQUIBASE_PREFIX + ".enabled";

    /** Shared schema targeted by Phase 1. */
    public static final String LIQUIBASE_PUBLIC_SCHEMA = LIQUIBASE_PREFIX + ".public-schema";

    /** Default shared schema. */
    public static final String DEFAULT_PUBLIC_SCHEMA = "public";

    /** Spring Boot property that must stay {@code false} while Liquibase migration support is enabled. */
    public static final String DEFER_DATASOURCE_INITIALIZATION = "spring.jpa.defer-datasource-initialization";

    /** Value of the {@code enabled} property name segment. */
    public static final String ENABLED_PROPERTY_NAME = "enabled";

    /** Value that switches a conditional property on. */
    public static final String TRUE_VALUE = "true";

    /** Bean name of the tenant properties map. */
    public static final String TENANT_CONFIG_MAP_BEAN = "tenantConfigMap";

    /** Bean name of the tenant pools map. */
    public static final String TARGET_DATA_SOURCES_BEAN = "targetDataSources";

    /** Expression that reads the multitenancy flag, {@code false} when unset. */
    public static final String MULTITENANCY_ENABLED_EXPRESSION =
            "${" + MultitenantConstants.MULTITENANCY_ENABLED + ":false}";

    /** Property holding the tenant changelog. */
    public static final String CHANGE_LOG_PROPERTY = LIQUIBASE_PREFIX + ".change-log";

    /** Property holding the shared changelog. */
    public static final String PUBLIC_CHANGE_LOG_PROPERTY = LIQUIBASE_PREFIX + ".public-change-log";

    /** Property holding the number of tenant workers. */
    public static final String PARALLELISM_PROPERTY = LIQUIBASE_PREFIX + ".parallelism";

    /** Property holding the number of attempts per migration. */
    public static final String RETRY_MAX_ATTEMPTS_PROPERTY = LIQUIBASE_PREFIX + ".retry.max-attempts";

    /** Property holding the delay between attempts. */
    public static final String RETRY_DELAY_MS_PROPERTY = LIQUIBASE_PREFIX + ".retry.delay-ms";

    /** Prefix of the admin datasource properties. */
    public static final String ADMIN_PROPERTY_PREFIX = LIQUIBASE_PREFIX + ".admin.";

    /** Empty string. */
    public static final String EMPTY = "";

    /** Path separator in a JDBC URL. */
    public static final String SLASH = "/";

    /** Start of the query part of a JDBC URL. */
    public static final String QUERY_SEPARATOR = "?";

    /** Separator of hosts in a JDBC URL. */
    public static final String COMMA = ",";

    /** Separator of host and port. */
    public static final String COLON = ":";

    /** Start of a bracketed IPv6 host. */
    public static final String OPEN_BRACKET = "[";

    /** Thread name of the {@code async} startup migration. */
    public static final String MIGRATION_THREAD_NAME = "sqldao-liquibase-migration";

    /** Thread name prefix of the tenant migration workers. */
    public static final String WORKER_THREAD_PREFIX = "sqldao-liquibase-tenant-";

    /** Pool name prefix of the migration admin pools. */
    public static final String ADMIN_POOL_PREFIX = "sqldao-migration-admin-";

    /** JDBC URL prefix of PostgreSQL. */
    public static final String POSTGRES_PREFIX = "jdbc:postgresql:";

    /** Start of the authority part of a JDBC URL. */
    public static final String AUTHORITY_PREFIX = "//";

    /** Prefix that Liquibase strips from a changelog path. */
    public static final String CLASSPATH_PREFIX = "classpath:";

    /** Advisory lock statement. */
    public static final String TRY_LOCK_SQL = "SELECT pg_try_advisory_lock(?, hashtext(?))";

    /** Advisory unlock statement. */
    public static final String UNLOCK_SQL = "SELECT pg_advisory_unlock(?, hashtext(?))";

    /** Check that a schema exists. */
    public static final String SCHEMA_EXISTS_SQL = "SELECT 1 FROM pg_namespace WHERE nspname = ?";

    /** Start of the statement that creates a schema. */
    public static final String CREATE_SCHEMA_SQL_PREFIX = "CREATE SCHEMA IF NOT EXISTS ";

    /** SQL state of a schema that already exists. */
    public static final String SQL_STATE_DUPLICATE_SCHEMA = "42P06";

    /** SQL state of a unique violation. */
    public static final String SQL_STATE_UNIQUE_VIOLATION = "23505";

    /** Allowed schema names. */
    public static final String SCHEMA_NAME_REGEX = "^[a-z_][a-z0-9_]{0,62}$";

    /** Prefix that PostgreSQL reserves for its schemas. */
    public static final String RESERVED_SCHEMA_PREFIX = "pg_";

    /** Schema that PostgreSQL reserves. */
    public static final String INFORMATION_SCHEMA = "information_schema";

    /** SQL identifier quote. */
    public static final String QUOTE = "\"";

    /** Escaped SQL identifier quote. */
    public static final String ESCAPED_QUOTE = "\"\"";

    /** Key of a schema in a database. */
    public static final String DATABASE_SCHEMA_KEY_FORMAT = "%s/%s";

    /** Description of a tenant target. */
    public static final String TARGET_TENANT_FORMAT = "tenant %s";

    /** Description of the shared schema target. */
    public static final String TARGET_SHARED_SCHEMA = "shared schema";

    /** Description of a target with a schema. */
    public static final String TARGET_WITH_SCHEMA_FORMAT = "%s (schema %s)";

    /** Retry target of the shared schema of a database. */
    public static final String RETRY_TARGET_SHARED_SCHEMA_FORMAT = "shared schema of database %s";

    /** Header of the configuration error report. */
    public static final String INVALID_CONFIGURATION_HEADER = "Invalid Liquibase migration configuration:";

    /** Prefix of each configuration error line. */
    public static final String ERROR_LINE_PREFIX = " - ";

    /** Missing changelog. */
    public static final String ERR_CHANGE_LOG_REQUIRED = CHANGE_LOG_PROPERTY + " is required when "
            + LIQUIBASE_ENABLED + "=true";

    /** Deferred datasource initialization. */
    public static final String ERR_DEFER_DATASOURCE_INITIALIZATION = DEFER_DATASOURCE_INITIALIZATION
            + "=true is not supported: it makes Hibernate initialize before the Liquibase migrations";

    /** Invalid parallelism. */
    public static final String ERR_PARALLELISM = PARALLELISM_PROPERTY + " must be at least 1 but is %s";

    /** Invalid attempts. */
    public static final String ERR_RETRY_MAX_ATTEMPTS = RETRY_MAX_ATTEMPTS_PROPERTY + " must be at least 1 but is %s";

    /** Invalid retry delay. */
    public static final String ERR_RETRY_DELAY = RETRY_DELAY_MS_PROPERTY + " must not be negative but is %s";

    /** Admin alias without URL. */
    public static final String ERR_ADMIN_URL_REQUIRED = ADMIN_PROPERTY_PREFIX + "%s.jdbc-url is required";

    /** Admin alias with an unusable URL. */
    public static final String ERR_ADMIN_URL_INVALID = ADMIN_PROPERTY_PREFIX + "%s.jdbc-url is invalid: %s";

    /** Two admin aliases for one database. */
    public static final String ERR_ADMIN_SAME_DATABASE = ADMIN_PROPERTY_PREFIX + "%s and " + ADMIN_PROPERTY_PREFIX
            + "%s point to the same database";

    /** Database without admin alias, reported at startup. */
    public static final String ERR_NO_ADMIN_ALIAS_FOR_DATABASE = PUBLIC_CHANGE_LOG_PROPERTY
            + " is set, but no admin alias resolves for database %s (tenants %s); Phase 1 never runs on a tenant pool";

    /** Database without admin alias, reported at migration time. */
    public static final String MSG_NO_ADMIN_ALIAS_FOR_DATABASE =
            "No admin alias resolves for database %s; Phase 1 never runs on a tenant pool";

    /** Unknown admin alias. */
    public static final String MSG_UNKNOWN_ADMIN_ALIAS = "Unknown admin alias '%s' (" + ADMIN_PROPERTY_PREFIX
            + "%s.jdbc-url is not set)";

    /** Admin pool creation failure. */
    public static final String MSG_ADMIN_POOL_CREATION_FAILED =
            "Failed to create the migration admin pool for alias '%s'";

    /** Admin credentials failure. */
    public static final String MSG_ADMIN_CREDENTIALS_FAILED = "Failed to load admin credentials for alias '%s'";

    /** Tenant without pool. */
    public static final String MSG_TENANT_WITHOUT_DATASOURCE =
            "Tenant %s has no datasource to migrate with, because its datasource failed to initialize";

    /** Unusable JDBC URL. */
    public static final String MSG_INVALID_JDBC_URL = "Invalid JDBC URL '%s': %s; host and port are required";

    /** Reason: URL without host and port. */
    public static final String REASON_NO_HOST_AND_PORT = "it has no host and port";

    /** Reason: host without port. */
    public static final String REASON_HOST_WITHOUT_PORT = "host '%s' has no port";

    /** Reason: malformed host and port. */
    public static final String REASON_MALFORMED_HOST_AND_PORT = "'%s' must be a host and a port";

    /** Schema equal to the shared schema. */
    public static final String MSG_SCHEMA_IS_SHARED = "Schema '%s' is the shared schema (" + LIQUIBASE_PUBLIC_SCHEMA
            + ") and cannot be used as a tenant schema";

    /** Schema name that does not match the pattern. */
    public static final String MSG_SCHEMA_NAME_MISMATCH = "Invalid schema name '%s': it must match %s";

    /** Schema name with the reserved prefix. */
    public static final String MSG_SCHEMA_NAME_RESERVED_PREFIX =
            "Invalid schema name '%s': names starting with pg_ are reserved";

    /** Schema name reserved by PostgreSQL. */
    public static final String MSG_SCHEMA_NAME_RESERVED = "Invalid schema name '%s': it is reserved by PostgreSQL";

    /** Schema creation failure. */
    public static final String MSG_SCHEMA_CREATION_FAILED = "Failed to create schema %s for tenant %s";

    /** Migration failure of a target. */
    public static final String MSG_MIGRATION_FAILED_FOR = "Migration failed for %s: %s";

    /** Lock timeout. */
    public static final String MSG_LOCK_TIMEOUT = "Timed out after %ss waiting for the migration lock of %s";

    /** Lock failure. */
    public static final String MSG_LOCK_ACQUISITION_FAILED = "Failed to acquire the migration lock of %s";

    /** Interrupted lock wait. */
    public static final String MSG_LOCK_WAIT_INTERRUPTED = "Interrupted while waiting for the migration lock of %s";

    /** Connection failure. */
    public static final String MSG_CONNECTION_FAILED = "Failed to obtain a migration connection for %s";

    /** Liquibase failure. */
    public static final String MSG_LIQUIBASE_RUN_FAILED = "Liquibase run failed for %s: %s";

    /** Interrupted retry delay. */
    public static final String MSG_RETRY_INTERRUPTED = "Interrupted while waiting to retry the migration of %s";

    /** Invalid rollback request. */
    public static final String MSG_ROLLBACK_REQUEST_INVALID =
            "Rollback requires a tenant identifier and a positive changeset count";

    /** Unknown tenant. */
    public static final String MSG_TENANT_CONFIG_NOT_FOUND = "No configuration found for tenant %s";

    /** Log: tenant left out of Phase 1. */
    public static final String LOG_TENANT_LEFT_OUT_OF_PHASE_ONE = "Tenant {} is left out of Phase 1: {}";

    /** Log: admin pool created. */
    public static final String LOG_ADMIN_POOL_CREATED =
            "Created migration admin pool for alias {} (max {} connections)";

    /** Log: admin alias without match. */
    public static final String LOG_ADMIN_ALIAS_CANNOT_MATCH = "Admin alias {} cannot match any database: {}";

    /** Log: Phase 1 done. */
    public static final String LOG_PHASE_ONE_COMPLETED = "Phase 1 completed for database {}";

    /** Log: Phase 1 failed. */
    public static final String LOG_PHASE_ONE_FAILED = "Phase 1 failed for database {}; tenants {} will not be "
            + "migrated: {}";

    /** Log: Liquibase run done. */
    public static final String LOG_LIQUIBASE_RUN_COMPLETED = "Liquibase run completed for {}";

    /** Log: stale lock released. */
    public static final String LOG_STALE_LOCK_RELEASED =
            "Releasing stale DATABASECHANGELOGLOCK for {}, held by {} since {}";

    /** Log: retries used up. */
    public static final String LOG_RETRIES_EXHAUSTED = "Giving up on {} after {} attempts";

    /** Log: retry. */
    public static final String LOG_RETRYING = "Migration of {} failed on attempt {} of {}; retrying in {} ms: {}";

    /** Log: background startup. */
    public static final String LOG_STARTUP_IN_BACKGROUND =
            "Startup migrations run in the background, in parallel to the application startup";

    /** Log: migration start. */
    public static final String LOG_RUNNING_MIGRATIONS = "Running Liquibase migrations for {} tenant(s)";

    /** Log: Phase 1 skipped. */
    public static final String LOG_PHASE_ONE_SKIPPED = "No " + PUBLIC_CHANGE_LOG_PROPERTY + " set; skipping Phase 1";

    /** Log: migrations done. */
    public static final String LOG_MIGRATIONS_COMPLETED = "Liquibase migrations completed in {} ms";

    /** Log: degraded migrations. */
    public static final String LOG_MIGRATIONS_DEGRADED = "Liquibase migrations completed in a degraded state; "
            + "failed databases: {}, failed tenants: {}";

    /** Log: startup failure. */
    public static final String LOG_STARTUP_MIGRATIONS_FAILED =
            "Startup migrations failed; continuing without them: {}";

    /** Log: lock acquired. */
    public static final String LOG_LOCK_ACQUIRED = "Acquired migration lock for {}";

    /** Log: lock release failure. */
    public static final String LOG_LOCK_RELEASE_FAILED =
            "Could not release the migration lock of schema {}; evicting the connection releases it";

    /** Log: eviction failure. */
    public static final String LOG_EVICTION_FAILED = "Could not evict the migration connection";

    /** Log: schema exists. */
    public static final String LOG_SCHEMA_EXISTS = "Schema {} already exists for tenant {}";

    /** Log: schema created. */
    public static final String LOG_SCHEMA_CREATED = "Created schema {} for tenant {}";

    /** Log: schema created by another pod. */
    public static final String LOG_SCHEMA_CREATED_CONCURRENTLY = "Schema {} for tenant {} was created concurrently";

    /** Log: Phase 1 failed for the database of a tenant. */
    public static final String LOG_PHASE_ONE_FAILED_FOR_TENANT_DATABASE =
            "Phase 1 failed for the database of tenant {}; migrating the tenant anyway";

    /** Log: tenant migration failed. */
    public static final String LOG_TENANT_MIGRATION_FAILED = "Migration of tenant {} failed: {}";

    /** Log: rollback done. */
    public static final String LOG_ROLLED_BACK = "Rolled back {} changeset(s) for tenant {}";

    /** Log: tenant skipped. */
    public static final String LOG_TENANT_SKIPPED = "Skipping migration of tenant {}: {}";

    /** Log: schema already migrated. */
    public static final String LOG_SCHEMA_ALREADY_MIGRATED =
            "Tenant {} uses schema {} of database {}, which was already migrated; skipping";

    /** Log: parallel migration. */
    public static final String LOG_MIGRATING_TENANTS = "Migrating {} tenant(s) with {} worker(s)";

    /** Log: worker failure. */
    public static final String LOG_WORKER_FAILED = "A tenant migration worker failed unexpectedly: {}";

    /** Log: interrupted. */
    public static final String LOG_MIGRATION_INTERRUPTED =
            "Interrupted while migrating tenants; the remaining tenants are not migrated";

    /** Log: tenant migrated. */
    public static final String LOG_TENANT_MIGRATED = "Migrated tenant {}";

    /**
     * Private constructor for migration constants.
     */
    private MigrationConstants() {
        throw new UnsupportedOperationException("MigrationConstants is a constants class and cannot be instantiated");
    }
}
