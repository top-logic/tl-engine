/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.a2a.migration;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import junit.framework.Test;

import test.com.top_logic.ModuleLicenceTestSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.Log;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.dsa.DataAccessService;
import com.top_logic.knowledge.service.migration.MigrationConfig;
import com.top_logic.knowledge.service.migration.MigrationUtil;
import com.top_logic.knowledge.service.migration.Version;

/**
 * Asks the engine in which order it schedules the first migration of {@code tl-ai-a2a} and the
 * {@code tl-ai-core} migration it builds on.
 *
 * <p>
 * The first migration of {@code tl-ai-a2a} creates the model {@code tl.ai.a2a}, whose contexts
 * reference the sessions of {@code tl-ai-core}. It runs on an existing database only when the
 * application lists {@code tl-ai-a2a} in the minimum-modules of the MigrationService; the database
 * then stores its initial version. It must run after {@code Ticket_30801_turn_objects}, which drops
 * the JSON attribute metadata of the sessions that held the contexts before.
 * </p>
 */
public class TestA2AMigrationScheduling extends BasicTestCase {

	private static final String MODULE = "tl-ai-a2a";

	private static final String CORE = "tl-ai-core";

	private static final String FIRST = "Ticket_30801_tl_ai_a2a_migration_module";

	private static final String TURN_OBJECTS = "Ticket_30801_turn_objects";

	/**
	 * A database before both migrations, with {@code tl-ai-a2a} in the minimum-modules: both run,
	 * the one of {@code tl-ai-core} first.
	 */
	public void testFirstMigrationRunsAfterTheCoreMigration() throws Exception {
		List<String> modules = MigrationUtil.getMigrationModules();
		assertTrue("Not a migration module in this setup: " + modules, modules.contains(MODULE));

		BufferingProtocol readLog = new BufferingProtocol();
		Map<String, Map<Version, MigrationConfig>> scripts = readMigrationScripts(readLog, modules);
		readLog.checkErrors();

		MigrationConfig first = migration(scripts, MODULE, FIRST);
		Version turnObjects = first.getDependencies().get(CORE);
		assertEquals("The first migration of " + MODULE + " builds on the migration that drops the metadata.",
			TURN_OBJECTS, turnObjects.getName());
		MigrationConfig core = migration(scripts, CORE, TURN_OBJECTS);

		// The database is at the dependencies of the core migration: it and the first migration of
		// tl-ai-a2a are pending, followed by the migrations of tl-ai-core that build on it.
		Map<String, Version> dbVersion = new HashMap<>(core.getDependencies());
		dbVersion.put(MODULE, MigrationUtil.initialVersion(MODULE));

		BufferingProtocol log = new BufferingProtocol();
		List<MigrationConfig> migrations = MigrationUtil.getMigrations(log, scripts,
			MigrationUtil.getVersionsByModule(log, scripts), dbVersion, modules);
		log.checkErrors();

		List<String> pending = migrations.stream()
			.map(MigrationConfig::getVersion)
			.filter(v -> MODULE.equals(v.getModule()) || CORE.equals(v.getModule()))
			.map(v -> v.getModule() + ":" + v.getName())
			.collect(Collectors.toList());
		assertTrue("Pending: " + pending, pending.size() >= 2);
		assertEquals(List.of(CORE + ":" + TURN_OBJECTS, MODULE + ":" + FIRST), pending.subList(0, 2));
	}

	private static MigrationConfig migration(Map<String, Map<Version, MigrationConfig>> scripts, String module,
			String name) {
		Map<Version, MigrationConfig> migrations = scripts.get(module);
		assertNotNull("No migrations of " + module + ": " + scripts.keySet(), migrations);
		for (MigrationConfig migration : migrations.values()) {
			if (name.equals(migration.getVersion().getName())) {
				return migration;
			}
		}
		fail("No migration " + name + " of " + module + ".");
		return null;
	}

	/**
	 * The migration scripts exactly as the migration service reads them, synthesized initial
	 * versions included.
	 *
	 * <p>
	 * {@code MigrationUtil.readMigrationScripts} is private; reading the files again here would
	 * test a copy of it instead.
	 * </p>
	 */
	@SuppressWarnings("unchecked")
	private static Map<String, Map<Version, MigrationConfig>> readMigrationScripts(Log log, List<String> modules)
			throws Exception {
		Method read = MigrationUtil.class.getDeclaredMethod("readMigrationScripts", Log.class, List.class);
		read.setAccessible(true);
		return (Map<String, Map<Version, MigrationConfig>>) read.invoke(null, log, modules);
	}

	/**
	 * The suite, with the services the migration scripts are read with.
	 */
	public static Test suite() {
		Test test = ServiceTestSetup.createSetup(null, TestA2AMigrationScheduling.class,
			DataAccessService.Module.INSTANCE, TypeIndex.Module.INSTANCE);
		return ModuleLicenceTestSetup.setupModule(test);
	}

}
