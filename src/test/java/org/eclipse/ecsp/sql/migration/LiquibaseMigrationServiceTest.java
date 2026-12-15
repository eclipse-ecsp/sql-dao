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

import org.eclipse.ecsp.sql.migration.MigrationException.MigrationErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;
import java.sql.Connection;
import java.sql.SQLException;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * Tests for {@link LiquibaseMigrationService} behavior that needs no database.
 */
class LiquibaseMigrationServiceTest {

    private SqlDaoLiquibaseProperties properties;
    private LiquibaseMigrationService service;
    private Connection connection;

    @BeforeEach
    void setUp() throws SQLException {
        properties = new SqlDaoLiquibaseProperties();
        properties.setChangeLog("db/changelog/db.changelog-tenant.xml");
        service = new LiquibaseMigrationService(properties, new DefaultResourceLoader());
        connection = mock(Connection.class);
    }

    @Test
    void stripsClasspathPrefixFromChangelogPath() {
        assertEquals("db/changelog/x.xml", LiquibaseMigrationService.changeLogPath("classpath:db/changelog/x.xml"));
        assertEquals("db/changelog/x.xml", LiquibaseMigrationService.changeLogPath(" db/changelog/x.xml "));
    }

    @Test
    void setsTenantSchemaBeforeLiquibaseAndWrapsFailures() throws SQLException {
        String changeLog = properties.getChangeLog();
        MigrationException exception = assertThrows(MigrationException.class,
                () -> service.runMigrations(connection, "t1", "tenant1", changeLog));
        verify(connection).setSchema("tenant1");
        assertEquals(MigrationErrorCode.MIGRATION_FAILED, exception.getErrorCode());
        assertEquals("t1", exception.getTenantId());
    }

    @Test
    void phaseOneUsesTheSharedSchema() throws SQLException {
        assertThrows(MigrationException.class,
                () -> service.runPublicMigrations(connection, "public", "db/changelog/db.changelog-public.xml"));
        verify(connection).setSchema("public");
    }

    @Test
    void tenantWithoutSchemaKeepsItsDefaultSchema() throws SQLException {
        String changeLog = properties.getChangeLog();
        assertThrows(MigrationException.class, () -> service.runMigrations(connection, "t1", null, changeLog));
        verify(connection, never()).setSchema(anyString());
    }

    @Test
    void rollbackFailuresUseRollbackErrorCode() {
        MigrationException exception = assertThrows(MigrationException.class,
                () -> service.rollbackMigrations(connection, "t1", "tenant1", 1));
        assertEquals(MigrationErrorCode.ROLLBACK_FAILED, exception.getErrorCode());
    }
}
