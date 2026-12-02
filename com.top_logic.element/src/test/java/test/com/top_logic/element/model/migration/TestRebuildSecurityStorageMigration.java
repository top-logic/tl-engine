/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.model.migration;

import java.util.List;

import junit.framework.Test;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.BasicTestCase;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.knowledge.service.migration.MigrationConfig;
import com.top_logic.knowledge.service.migration.MigrationProcessor;
import com.top_logic.knowledge.service.migration.MigrationUtil;
import com.top_logic.knowledge.service.migration.processors.InvalidateSecurityStorageProcessor;

/**
 * Test of the migration <code>Ticket_30600_rebuild_security_storage</code> of the module
 * <code>tl-element</code>.
 */
public class TestRebuildSecurityStorageMigration extends BasicTestCase {

	private static final String MIGRATION_MODULE = "tl-element";

	private static final String MIGRATION_FILE =
		"Ticket_30600_rebuild_security_storage" + MigrationUtil.MIGRATION_FILE_SUFFIX;

	/**
	 * The migration marks the security storage dirty, so that it is rebuilt at the next startup.
	 */
	public void testMarksSecurityStorageDirty() {
		BufferingProtocol log = new BufferingProtocol();
		MigrationConfig migration = MigrationUtil.readMigration(log, MIGRATION_MODULE, MIGRATION_FILE);
		assertNotNull("Migration '" + MIGRATION_FILE + "' of module '" + MIGRATION_MODULE + "' not found.",
			migration);
		assertFalse("Reading the migration failed: " + log.getErrors(), log.hasErrors());

		List<PolymorphicConfiguration<? extends MigrationProcessor>> processors = migration.getProcessors();
		assertEquals(1, processors.size());
		assertTrue(processors.get(0) instanceof InvalidateSecurityStorageProcessor.Config);
	}

	/**
	 * Suite of this test.
	 */
	public static Test suite() {
		return TLTestSetup.createTLTestSetup(TestRebuildSecurityStorageMigration.class);
	}

}
