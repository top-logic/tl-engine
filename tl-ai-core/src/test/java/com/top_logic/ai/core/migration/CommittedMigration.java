/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.migration;

import java.util.Collections;
import java.util.List;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.migration.MigrationConfig;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.knowledge.service.migration.MigrationProcessor;
import com.top_logic.knowledge.service.migration.MigrationUtil;

/**
 * Runs migration processors on the database of a test and commits their changes, as a processor that
 * changes a table does anyway.
 */
class CommittedMigration {

	/** An access to the database during a migration. */
	interface Step {
		void run(MigrationContext context, BufferingProtocol log, PooledConnection connection) throws Exception;
	}

	/** Runs the processors of the given version of the module {@code tl-ai-core}. */
	static void runVersion(String version) throws Exception {
		run(TestDeleteRecordedSessions.readMigration(version).getProcessors());
	}

	/** Runs the given processors, written as in a migration file. */
	static void runProcessors(String processors) throws Exception {
		InstantiationContext context = new DefaultInstantiationContext(CommittedMigration.class);
		MigrationConfig migration = (MigrationConfig) new ConfigurationReader(context,
			Collections.singletonMap(MigrationUtil.ROOT_TAG_NAME,
				TypedConfiguration.getConfigurationDescriptor(MigrationConfig.class)))
					.setSource(CharacterContents.newContent("<" + MigrationUtil.ROOT_TAG_NAME
						+ "><version name='test' module='test'/><processors>" + processors + "</processors></"
						+ MigrationUtil.ROOT_TAG_NAME + ">"))
					.read();
		context.checkErrors();
		run(migration.getProcessors());
	}

	private static void run(List<PolymorphicConfiguration<? extends MigrationProcessor>> processors)
			throws Exception {
		for (PolymorphicConfiguration<? extends MigrationProcessor> config : processors) {
			withConnection((context, log, connection) -> TypedConfigUtil.createInstance(config)
				.doMigration(context, log, connection));
		}
	}

	/** Performs the given step on a write connection. */
	static void withConnection(Step step) throws Exception {
		ConnectionPool pool = KBUtils.getConnectionPool(PersistencyLayer.getKnowledgeBase());
		PooledConnection connection = pool.borrowWriteConnection();
		try {
			BufferingProtocol log = new BufferingProtocol();
			step.run(new MigrationContext(log, connection), log, connection);
			log.checkErrors();
			connection.commit();
		} finally {
			// Cached statements do not know the changed table.
			pool.invalidateWriteConnection(connection);
		}
	}

}
