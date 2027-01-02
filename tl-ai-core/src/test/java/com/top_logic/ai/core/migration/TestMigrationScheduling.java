/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.migration;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import junit.framework.Test;

import test.com.top_logic.ModuleLicenceTestSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.Log;
import com.top_logic.basic.Protocol;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.dsa.DataAccessService;
import com.top_logic.knowledge.service.migration.MigrationConfig;
import com.top_logic.knowledge.service.migration.MigrationUtil;
import com.top_logic.knowledge.service.migration.Version;

/**
 * Asks the engine which {@code tl-ai-core} migrations it schedules on the databases that exist in
 * the field, rather than trusting the dependency list of a migration file.
 *
 * <p>
 * The order the engine computes is not a plain topological sort of the dependencies written in the
 * files: {@code MigrationUtil.getMigrations} moves a dependency up when it is too old for the other
 * dependencies of the same migration, and then counts every migration reachable from the stored
 * versions as already applied. A {@code tl-ai-core} migration that names an older engine version
 * than the applications that build on it is therefore skipped, without an error, on exactly the
 * databases it was written for (#594). The consistency check the applications run does not see
 * this: it looks at a database with no stored version.
 * </p>
 *
 * <p>
 * Each case here is a database state some installation has. In most cases, the stored versions are
 * what tl-ai 2.0.4 on 8.0.0-alpha8 wrote, and the application's own migration is modelled after the
 * ones an application wrote on 2.0.4 and after its move to {@code Issue_487} on 2.0.5.
 * {@link #testApplicationMigrationOn81Alpha3()} and the cases after it start from the versions of the
 * 8.1.0 preview releases.
 * </p>
 */
public class TestMigrationScheduling extends BasicTestCase {

	private static final String MODULE = "tl-ai-core";

	/** The migration module of the application that builds on {@code tl-ai-core}. */
	private static final String APP = "test-app";

	private static final String ISSUE_230 = "Issue_230_remove_module_tl_ai_chat";

	private static final String ISSUE_487 = "Issue_487_remove_agent_session_memory";

	private static final String ISSUE_594 = "Issue_594_complete_agent_session_memory_removal";

	private static final String TICKET_30054 = "Ticket_30054_delete_screenshots_without_session";

	private static final String TICKET_30357 = "Ticket_30357_delete_cookie_pool_without_browser";

	private static final String TICKET_30367 = "Ticket_30367_access_tokens_to_tl_accounts";

	private static final String TICKET_30375 = "Ticket_30375_rename_ai_packages";

	private static final String TICKET_30419 = "Ticket_30419_create_ai_models";

	private static final String TICKET_30617 = "Ticket_30617_delete_agent_endpoint_tokens";

	private static final String TICKET_30618 = "Ticket_30618_rename_shipped_skills";

	private static final String TICKET_30681 = "Ticket_30681_create_mcp_sign_in";

	private static final String TICKET_30681_SIGN_IN = "Ticket_30681_create_sign_in_interaction";

	/** The migration of the model annotations that configure their script directly. */
	private static final String TICKET_30084 = "Ticket_30084_direct_script_annotations";

	/** The migration that writes which parts of the model the full text and the search index take in. */
	private static final String TICKET_30712 = "Ticket_30712_fulltext_relevant";

	/** The migration that records the turns of a conversation as objects and deletes the recorded sessions. */
	private static final String TICKET_30801 = "Ticket_30801_turn_objects";

	private static final String AGENT_DOCUMENTS ="Ticket_30783_create_generated_document";

	private static final String REMOVE_HTML_PAGES = "Ticket_30783_remove_generated_html_pages";

	private static final String REMOVE_RESEARCH_RUNS = "Ticket_30783_remove_research_runs";

	private static final String RENAME_HTML_SKILL = "Ticket_30783_rename_html_skill";

	/** The migration of the model of the AI administration. */
	private static final String TICKET_30831 = "Ticket_30831_ai_administration";

	/** The migration that creates the attribute holding the system prompt of a conversation. */
	private static final String CONVERSATION_PROMPT = "Ticket_30869_conversation_prompt";

	/** The migration that creates the type of a file a user gives to the agent. */
	private static final String AGENT_FILE = "Ticket_30843_create_agent_file";

	/** The migration that creates the type of the record of what an account consumed. */
	private static final String USAGE_RECORD = "Ticket_30871_create_usage_record";

	/** The migration that stores the purpose of a usage record in a column of its table. */
	private static final String USAGE_PURPOSE_COLUMN = "Ticket_30871_usage_purpose_column";

	/** The migration that creates the reference of a session to the files of its messages. */
	private static final String SESSION_FILES = "Ticket_30751_agent_session_files";

	/** The migration that makes the runs and tasks of a session and the parts of a run compositions. */
	private static final String SESSION_COMPOSITIONS = "Ticket_30802_session_compositions";

	/** The migration that removes the status of a session and the kind of the scheduled ones. */
	private static final String SESSION_STATUS = "Ticket_30802_remove_session_status";

	/** The migration that creates the indexes of a screenshot's ID and an archived page's handle. */
	private static final String LOOKUP_INDEXES = "Ticket_30802_lookup_indexes";

	/** The migration that lets the texts of a conversation name their invisible characters. */
	private static final String VISIBLE_CHARACTERS = "Ticket_31057_visible_characters";

	/** The migration that replaces the navigation steps of the computed attributes. */
	private static final String COMPUTED_ATTRIBUTES = "Ticket_31106_computed_attributes";

	/** The migration of the engine modules that replaces the options and filters referenced by name. */
	private static final String OPTIONS_AT_ATTRIBUTE = "Ticket_31107_options_at_attribute";

	private static final String TL_ELEMENT = "tl-element";

	private static final String TL_CONTACT = "tl-contact";

	/**
	 * The engine versions a database created or last started by tl-ai 2.0.4 stores - the heads of
	 * 8.0.0-alpha8, read from such a database.
	 */
	private static final Map<String, String> ALPHA8 = alpha8();

	private static Map<String, String> alpha8() {
		Map<String, String> result = new LinkedHashMap<>();
		result.put("tl", "Ticket_29492_enlarge_layout_key");
		result.put("tl-element", "Ticket_29088_Add_PersistentView");
		result.put("tl-model-search", "Ticket_28710_Added_TLSearch");
		result.put("tl-contact", "Ticket_28557_enlarge_contact_attributes");
		result.put("tl-layout-formeditor", "Ticket_29092_multi_factor_authentication");
		result.put("tl-model-wysiwyg", "Ticket_29410_filename_binary");
		result.put("tl-doc", "Ticket_28604_changelog");
		result.put("tl-bpe", "Ticket_29037_Update_diagram_attribute");
		result.put("tl-monitoring", "Ticket_27736_Upgrade_layout");
		result.put("tl-search-lucene", "Ticket_27442_Update_lucene_version_to_8_11_2");
		return result;
	}

	/**
	 * The engine versions a database created or last started by 8.1.0-alpha3 stores: the newest
	 * migration of each engine module at the tag of this release.
	 */
	private static final Map<String, String> ALPHA3_OF_8_1 = alpha3Of81();

	private static Map<String, String> alpha3Of81() {
		Map<String, String> result = new LinkedHashMap<>();
		result.put("tl", "Ticket_29715_index_overflow");
		result.put("tl-element", "Ticket_29715_binary_attribute_values");
		result.put("tl-model-search", "Ticket_30419_changelog_storage_algorithms");
		result.put("tl-contact", TICKET_30084);
		result.put("tl-layout-formeditor", TICKET_30084);
		result.put("tl-layout-view", "Ticket_30039_delete_password_reset_input");
		result.put("tl-model-wysiwyg", "Ticket_29715_binary_inline");
		result.put("tl-monitoring", "Ticket_27736_Upgrade_layout");
		result.put("tl-security-auth-pac4j", "Ticket_30419_tl_security_auth_pac4j_migration_module");
		return result;
	}

	/** The engine versions a database created or last started by 8.1.0-alpha4 stores. */
	private static final Map<String, String> ALPHA4_OF_8_1 = alpha4Of81();

	private static Map<String, String> alpha4Of81() {
		Map<String, String> result = new LinkedHashMap<>(ALPHA3_OF_8_1);
		result.put("tl", "Ticket_29721_widen_flex_varchar");
		return result;
	}

	/** The engine versions a database created or last started by 8.1.0-alpha5 stores. */
	private static final Map<String, String> ALPHA5_OF_8_1 = alpha5Of81();

	private static Map<String, String> alpha5Of81() {
		Map<String, String> result = new LinkedHashMap<>(ALPHA4_OF_8_1);
		result.put("tl", "Ticket_30973_Generic_type_of_stored_layouts");
		result.put("tl-element", TICKET_30712);
		result.put("tl-model-search", TICKET_30712);
		result.put("tl-layout-view", "Ticket_30712_delete_reindexing");
		result.put("tl-security-auth-pac4j", TICKET_30712);
		return result;
	}

	/**
	 * The engine versions a migration written on the engine this builds on depends on.
	 */
	private static final Map<String, String> CURRENT = current();

	private static Map<String, String> current() {
		Map<String, String> result = new LinkedHashMap<>(ALPHA5_OF_8_1);
		result.put(TL_ELEMENT, OPTIONS_AT_ATTRIBUTE);
		result.put(TL_CONTACT, OPTIONS_AT_ATTRIBUTE);
		return result;
	}

	/** The engine versions of a database whose last migration was {@link #COMPUTED_ATTRIBUTES}. */
	private static Map<String, String> beforeOptionsAtAttribute() {
		Map<String, String> result = new LinkedHashMap<>(CURRENT);
		result.put(TL_ELEMENT, COMPUTED_ATTRIBUTES);
		result.put(TL_CONTACT, COMPUTED_ATTRIBUTES);
		return result;
	}

	/**
	 * The case of #594: an application wrote a migration of its own on tl-ai 2.0.4, and the database
	 * has not started on anything newer yet. Before the fix the engine took {@code Issue_487} for
	 * applied because of that application migration and ran nothing.
	 */
	public void testApplicationMigrationOnIssue230() throws Exception {
		List<String> pending = pending(ISSUE_230, ISSUE_230);

		assertEquals(List.of(ISSUE_487, ISSUE_594, TICKET_30054, TICKET_30357, TICKET_30367, TICKET_30375, TICKET_30419, TICKET_30617, TICKET_30618, TICKET_30084, TICKET_30681, TICKET_30681_SIGN_IN, TICKET_30801, AGENT_DOCUMENTS, REMOVE_HTML_PAGES, REMOVE_RESEARCH_RUNS, RENAME_HTML_SKILL, TICKET_30831, CONVERSATION_PROMPT, AGENT_FILE, TICKET_30712, USAGE_RECORD, USAGE_PURPOSE_COLUMN, SESSION_FILES, SESSION_COMPOSITIONS, SESSION_STATUS, LOOKUP_INDEXES, VISIBLE_CHARACTERS, COMPUTED_ATTRIBUTES), pending);
	}

	/**
	 * A database that did start on tl-ai 2.0.5 with the old {@code Issue_487} and skipped it, and
	 * whose application then moved its migrations to depend on {@code Issue_487}. The
	 * stored {@code tl-ai-core} version is still {@code Issue_230}, but the application's own
	 * version now reaches {@code Issue_487}, so only the migrations after it run there.
	 */
	public void testApplicationMovedToIssue487() throws Exception {
		List<String> pending = pending(ISSUE_230, ISSUE_487);

		assertEquals(List.of(ISSUE_594, TICKET_30054, TICKET_30357, TICKET_30367, TICKET_30375, TICKET_30419, TICKET_30617, TICKET_30618, TICKET_30084, TICKET_30681, TICKET_30681_SIGN_IN, TICKET_30801, AGENT_DOCUMENTS, REMOVE_HTML_PAGES, REMOVE_RESEARCH_RUNS, RENAME_HTML_SKILL, TICKET_30831, CONVERSATION_PROMPT, AGENT_FILE, TICKET_30712, USAGE_RECORD, USAGE_PURPOSE_COLUMN, SESSION_FILES, SESSION_COMPOSITIONS, SESSION_STATUS, LOOKUP_INDEXES, VISIBLE_CHARACTERS, COMPUTED_ATTRIBUTES), pending);
	}

	/**
	 * An application without migrations of its own on tl-ai 2.0.4, such as tl-ai-demo: nothing
	 * moves a dependency up, and every migration since runs.
	 */
	public void testNoApplicationMigration() throws Exception {
		List<String> pending = pending(ISSUE_230, null);

		assertEquals(List.of(ISSUE_487, ISSUE_594, TICKET_30054, TICKET_30357, TICKET_30367, TICKET_30375, TICKET_30419, TICKET_30617, TICKET_30618, TICKET_30084, TICKET_30681, TICKET_30681_SIGN_IN, TICKET_30801, AGENT_DOCUMENTS, REMOVE_HTML_PAGES, REMOVE_RESEARCH_RUNS, RENAME_HTML_SKILL, TICKET_30831, CONVERSATION_PROMPT, AGENT_FILE, TICKET_30712, USAGE_RECORD, USAGE_PURPOSE_COLUMN, SESSION_FILES, SESSION_COMPOSITIONS, SESSION_STATUS, LOOKUP_INDEXES, VISIBLE_CHARACTERS, COMPUTED_ATTRIBUTES), pending);
	}

	/**
	 * A database on which {@code Issue_487} did run: the follow-up is left, whose processors then
	 * find nothing to remove, and the migrations after it.
	 */
	public void testIssue487Applied() throws Exception {
		List<String> pending = pending(ISSUE_487, ISSUE_487);

		assertEquals(List.of(ISSUE_594, TICKET_30054, TICKET_30357, TICKET_30367, TICKET_30375, TICKET_30419, TICKET_30617, TICKET_30618, TICKET_30084, TICKET_30681, TICKET_30681_SIGN_IN, TICKET_30801, AGENT_DOCUMENTS, REMOVE_HTML_PAGES, REMOVE_RESEARCH_RUNS, RENAME_HTML_SKILL, TICKET_30831, CONVERSATION_PROMPT, AGENT_FILE, TICKET_30712, USAGE_RECORD, USAGE_PURPOSE_COLUMN, SESSION_FILES, SESSION_COMPOSITIONS, SESSION_STATUS, LOOKUP_INDEXES, VISIBLE_CHARACTERS, COMPUTED_ATTRIBUTES), pending);
	}

	/**
	 * A database tl-ai 2.0.5 or later left on 8.0.0-alpha8, started on the engine this builds on:
	 * the engine's own migrations since alpha8 run, and of {@code tl-ai-core} only the deletion of
	 * the screenshots without a session (#30054), of the cookie pools of an application without
	 * {@code tl-ai-browser} (#30357), the move of the access tokens (#30367) and the renaming of the
	 * AI packages in the model (#30375) are left - nothing is moved, with or without an application
	 * migration written on alpha8.
	 */
	public void testAlpha8DatabaseOnAlpha9() throws Exception {
		assertEquals(List.of(TICKET_30054, TICKET_30357, TICKET_30367, TICKET_30375, TICKET_30419, TICKET_30617, TICKET_30618, TICKET_30084, TICKET_30681, TICKET_30681_SIGN_IN, TICKET_30801, AGENT_DOCUMENTS, REMOVE_HTML_PAGES, REMOVE_RESEARCH_RUNS, RENAME_HTML_SKILL, TICKET_30831, CONVERSATION_PROMPT, AGENT_FILE, TICKET_30712, USAGE_RECORD, USAGE_PURPOSE_COLUMN, SESSION_FILES, SESSION_COMPOSITIONS, SESSION_STATUS, LOOKUP_INDEXES, VISIBLE_CHARACTERS, COMPUTED_ATTRIBUTES), pending(ISSUE_594, null));
		assertEquals(List.of(TICKET_30054, TICKET_30357, TICKET_30367, TICKET_30375, TICKET_30419, TICKET_30617, TICKET_30618, TICKET_30084, TICKET_30681, TICKET_30681_SIGN_IN, TICKET_30801, AGENT_DOCUMENTS, REMOVE_HTML_PAGES, REMOVE_RESEARCH_RUNS, RENAME_HTML_SKILL, TICKET_30831, CONVERSATION_PROMPT, AGENT_FILE, TICKET_30712, USAGE_RECORD, USAGE_PURPOSE_COLUMN, SESSION_FILES, SESSION_COMPOSITIONS, SESSION_STATUS, LOOKUP_INDEXES, VISIBLE_CHARACTERS, COMPUTED_ATTRIBUTES),
			pending(ISSUE_594, ISSUE_594));
	}

	/**
	 * A database on which the deletion of the screenshots without a session (#30054) did run: of
	 * {@code tl-ai-core} only the deletion of the cookie pools of an application without
	 * {@code tl-ai-browser} (#30357), the move of the access tokens (#30367) and the renaming of the
	 * AI packages in the model (#30375) are left.
	 *
	 * <p>
	 * Without an application migration only: one that depends on {@code Ticket_30054} cannot be
	 * written on the engine heads of alpha8 this test models, because that migration depends on
	 * later ones.
	 * </p>
	 */
	public void testTicket30054Applied() throws Exception {
		assertEquals(List.of(TICKET_30357, TICKET_30367, TICKET_30375, TICKET_30419, TICKET_30617, TICKET_30618, TICKET_30084, TICKET_30681, TICKET_30681_SIGN_IN, TICKET_30801, AGENT_DOCUMENTS, REMOVE_HTML_PAGES, REMOVE_RESEARCH_RUNS, RENAME_HTML_SKILL, TICKET_30831, CONVERSATION_PROMPT, AGENT_FILE, TICKET_30712, USAGE_RECORD, USAGE_PURPOSE_COLUMN, SESSION_FILES, SESSION_COMPOSITIONS, SESSION_STATUS, LOOKUP_INDEXES, VISIBLE_CHARACTERS, COMPUTED_ATTRIBUTES), pending(TICKET_30054, null));
	}

	/**
	 * A database left on 8.1.0-alpha3 by an application whose migration written on that release has
	 * been executed (#31001): the dependencies of the application migration are not moved up, and
	 * every {@code tl-ai-core} migration since runs, starting with {@code Ticket_30843}.
	 */
	public void testApplicationMigrationOn81Alpha3() throws Exception {
		List<String> pending = pending(ALPHA3_OF_8_1, CONVERSATION_PROMPT, CONVERSATION_PROMPT);

		assertEquals(List.of(AGENT_FILE, TICKET_30712, USAGE_RECORD, USAGE_PURPOSE_COLUMN, SESSION_FILES,
			SESSION_COMPOSITIONS, SESSION_STATUS, LOOKUP_INDEXES, VISIBLE_CHARACTERS, COMPUTED_ATTRIBUTES), pending);
	}

	/**
	 * The same for an application migration written on 8.1.0-alpha4, which has a newer version of
	 * {@code tl} and the same version of {@code tl-ai-core} as 8.1.0-alpha3.
	 */
	public void testApplicationMigrationOn81Alpha4() throws Exception {
		List<String> pending = pending(ALPHA4_OF_8_1, CONVERSATION_PROMPT, CONVERSATION_PROMPT);

		assertEquals(List.of(AGENT_FILE, TICKET_30712, USAGE_RECORD, USAGE_PURPOSE_COLUMN, SESSION_FILES,
			SESSION_COMPOSITIONS, SESSION_STATUS, LOOKUP_INDEXES, VISIBLE_CHARACTERS, COMPUTED_ATTRIBUTES), pending);
	}

	/**
	 * The same for an application migration written on 8.1.0-alpha5: the migrations of the usage
	 * records, of the files of a session run and of the compositions of a session.
	 */
	public void testApplicationMigrationOn81Alpha5() throws Exception {
		List<String> pending = pending(ALPHA5_OF_8_1, TICKET_30712, TICKET_30712);

		assertEquals(List.of(USAGE_RECORD, USAGE_PURPOSE_COLUMN, SESSION_FILES,
			SESSION_COMPOSITIONS, SESSION_STATUS, LOOKUP_INDEXES, VISIBLE_CHARACTERS, COMPUTED_ATTRIBUTES), pending);
	}

	/**
	 * A database that has executed all migrations since 8.1.0-alpha3: none of them runs again.
	 */
	public void testAllMigrationsExecuted() throws Exception {
		assertEquals(List.of(), pending(CURRENT, COMPUTED_ATTRIBUTES, null));
		assertEquals(List.of(), pending(CURRENT, COMPUTED_ATTRIBUTES, COMPUTED_ATTRIBUTES));
	}

	/**
	 * The options and filters referenced by name are replaced on a database of each preview release,
	 * after the computed attributes, with and without a migration of the application written on that
	 * release.
	 */
	public void testOptionsAtAttribute() throws Exception {
		for (String module : List.of(TL_ELEMENT, TL_CONTACT)) {
			for (String application : Arrays.asList(null, CONVERSATION_PROMPT)) {
				assertLast(pending(module, ALPHA3_OF_8_1, CONVERSATION_PROMPT, application));
				assertLast(pending(module, ALPHA4_OF_8_1, CONVERSATION_PROMPT, application));
			}
			for (String application : Arrays.asList(null, TICKET_30712)) {
				assertLast(pending(module, ALPHA5_OF_8_1, TICKET_30712, application));
			}
			assertLast(pending(module, ALPHA8, ISSUE_230, ISSUE_230));
		}
	}

	private static void assertLast(List<String> pending) {
		int size = pending.size();
		assertTrue("Not scheduled: " + pending, size >= 2);
		assertEquals(List.of(COMPUTED_ATTRIBUTES, OPTIONS_AT_ATTRIBUTE), pending.subList(size - 2, size));
	}

	/**
	 * On a database that has executed {@link #COMPUTED_ATTRIBUTES}, only the migration of the options
	 * is left, and no migration of {@code tl-ai-core}.
	 */
	public void testOptionsAtAttributeAfterComputedAttributes() throws Exception {
		Map<String, String> versions = beforeOptionsAtAttribute();
		for (String application : Arrays.asList(null, COMPUTED_ATTRIBUTES)) {
			assertEquals(List.of(OPTIONS_AT_ATTRIBUTE), pending(TL_ELEMENT, versions, COMPUTED_ATTRIBUTES, application));
			assertEquals(List.of(OPTIONS_AT_ATTRIBUTE), pending(TL_CONTACT, versions, COMPUTED_ATTRIBUTES, application));
			assertEquals(List.of(), pending(versions, COMPUTED_ATTRIBUTES, application));
		}
	}

	/**
	 * The {@code tl-ai-core} migrations the engine schedules on a database with the engine versions
	 * {@link #ALPHA8}.
	 *
	 * @see #pending(Map, String, String)
	 */
	private List<String> pending(String storedVersion, String appDependency) throws Exception {
		return pending(ALPHA8, storedVersion, appDependency);
	}

	/**
	 * The {@code tl-ai-core} migrations the engine schedules on a database with the given stored
	 * versions.
	 *
	 * @param engineVersions
	 *        The stored version of each engine module, which the application's migration depends on,
	 *        too.
	 * @param storedVersion
	 *        The {@code tl-ai-core} version stored in the database.
	 * @param appDependency
	 *        The {@code tl-ai-core} version the application's one migration depends on, or
	 *        {@code null} for an application without migrations. The database is at that
	 *        migration.
	 */
	private List<String> pending(Map<String, String> engineVersions, String storedVersion, String appDependency)
			throws Exception {
		return pending(MODULE, engineVersions, storedVersion, appDependency);
	}

	/**
	 * The migrations of the given module the engine schedules on a database with the given stored
	 * versions.
	 *
	 * @see #pending(Map, String, String)
	 */
	private List<String> pending(String scheduledModule, Map<String, String> engineVersions, String storedVersion,
			String appDependency) throws Exception {
		List<String> modules = new ArrayList<>(MigrationUtil.getMigrationModules());
		assertTrue("Not a migration module in this setup: " + modules, modules.contains(MODULE));

		BufferingProtocol readLog = new BufferingProtocol();
		Map<String, Map<Version, MigrationConfig>> scripts = readMigrationScripts(readLog, modules);
		readLog.checkErrors();

		Map<String, Version> dbVersion = new HashMap<>();
		for (String module : scripts.keySet()) {
			String name = engineVersions.get(module);
			if (name != null) {
				dbVersion.put(module, MigrationUtil.newVersion(module, name));
			}
		}
		assertTrue("The engine module is missing in this setup: " + scripts.keySet(), dbVersion.containsKey("tl"));
		dbVersion.put(MODULE, MigrationUtil.newVersion(MODULE, storedVersion));

		if (appDependency != null) {
			Version appVersion = addApplicationMigration(scripts, engineVersions, appDependency);
			modules.add(APP);
			dbVersion.put(APP, appVersion);
		}

		// Moving a dependency up is logged as a warning; count it as the failure it is here.
		BufferingProtocol log = new BufferingProtocol() {
			@Override
			public void localInfo(String message, int verbosityLevel) {
				if (verbosityLevel < Protocol.INFO) {
					super.localError(message);
				} else {
					super.localInfo(message, verbosityLevel);
				}
			}
		};
		List<MigrationConfig> migrations = MigrationUtil.getMigrations(log, scripts,
			MigrationUtil.getVersionsByModule(log, scripts), dbVersion, modules);
		log.checkErrors();

		return migrations.stream()
			.map(MigrationConfig::getVersion)
			.filter(v -> scheduledModule.equals(v.getModule()))
			.map(Version::getName)
			.collect(Collectors.toList());
	}

	/**
	 * Adds the application's one migration, as the migration template of the engine writes it: a
	 * dependency on the given {@code tl-ai-core} version and on the given version of every engine
	 * module.
	 */
	private static Version addApplicationMigration(Map<String, Map<Version, MigrationConfig>> scripts,
			Map<String, String> engineVersions, String tlAiDependency) {
		Version initial = MigrationUtil.initialVersion(APP);
		MigrationConfig none = TypedConfiguration.newConfigItem(MigrationConfig.class);
		none.setVersion(initial);

		Version version = MigrationUtil.newVersion(APP, "Migration_0001_app_step");
		MigrationConfig migration = TypedConfiguration.newConfigItem(MigrationConfig.class);
		migration.setVersion(version);
		Map<String, Version> dependencies = migration.getDependencies();
		dependencies.put(APP, initial);
		for (Map.Entry<String, String> engineVersion : engineVersions.entrySet()) {
			// Also the engine modules this setup reads no migrations of: tl-ai-core depends on them.
			dependencies.put(engineVersion.getKey(),
				MigrationUtil.newVersion(engineVersion.getKey(), engineVersion.getValue()));
		}
		dependencies.put(MODULE, MigrationUtil.newVersion(MODULE, tlAiDependency));

		Map<Version, MigrationConfig> appScripts = new HashMap<>();
		appScripts.put(initial, none);
		appScripts.put(version, migration);
		scripts.put(APP, appScripts);
		return version;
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
		Test test = ServiceTestSetup.createSetup(null, TestMigrationScheduling.class,
			DataAccessService.Module.INSTANCE, TypeIndex.Module.INSTANCE);
		return ModuleLicenceTestSetup.setupModule(test);
	}

}
