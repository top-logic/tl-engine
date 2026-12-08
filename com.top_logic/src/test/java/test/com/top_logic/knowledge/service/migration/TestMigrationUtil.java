/*
 * SPDX-FileCopyrightText: 2017 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.knowledge.service.migration;

import static com.top_logic.knowledge.service.migration.MigrationUtil.*;

import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;

import junit.framework.AssertionFailedError;
import junit.framework.Test;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.AssertProtocol;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.config.AbstractTypedConfigurationTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.CollectionUtil;
import com.top_logic.basic.Protocol;
import com.top_logic.basic.col.Mapping;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.dsa.DataAccessService;
import com.top_logic.knowledge.service.migration.CreateMigrationScriptTemplate;
import com.top_logic.knowledge.service.migration.MigrationConfig;
import com.top_logic.knowledge.service.migration.MigrationConfig.ModuleRef;
import com.top_logic.knowledge.service.migration.MigrationUtil;
import com.top_logic.knowledge.service.migration.Version;
import com.top_logic.knowledge.service.migration.model.VersionID;

/**
 * Test class for {@link MigrationUtil}.
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
@SuppressWarnings("javadoc")
public class TestMigrationUtil extends BasicTestCase {

	/**
	 * Dependency graph
	 * 
	 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
	 */
	private static class TestModule {
		private String _name;

		private List<TestModule> _dependencies;

		/**
		 * Creates a {@link TestMigrationUtil.TestModule}.
		 */
		public TestModule(String name, TestModule... dependencies) {
			_name = name;
			_dependencies = Arrays.asList(dependencies);
		}

		public String name() {
			return _name;
		}

		List<TestModule> getDependencies() {
			return _dependencies;
		}

		public boolean dependsOn(TestModule earlierModule) {
			List<TestModule> dependencies = _dependencies;
			boolean isDirectDependency = dependencies.contains(earlierModule);
			if (isDirectDependency) {
				return true;
			}
			for (TestModule dependency : _dependencies) {
				if (dependency.dependsOn(earlierModule)) {
					return true;
				}
			}
			return false;
		}

		@Override
		public String toString() {
			return _name + ": " + _dependencies.stream().map(TestModule::name).collect(Collectors.joining(", "));
		}
	}

	/**
	 * The latest version for each module of the simulated software product.
	 */
	private Map<TestModule, Version> _latestVersions;

	/**
	 * The latest versions of each module that was current just before the key version was created.
	 */
	private Map<Version, Map<TestModule, Version>> _latestVersionsAtVersionTime;

	/**
	 * All versions created for a simulated software product in the order they were created.
	 */
	private List<Version> _allVersions;

	/**
	 * The migration instruction for each created version in a simulated software product.
	 */
	private Map<Version, MigrationConfig> _migrationForVersion;

	/**
	 * Counter for creating unique version names in a simulated software product.
	 */
	private int _nextVersionNumber;

	private Protocol _log;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		reset();
	}

	private void reset() {
		_log = new AssertProtocol(TestMigrationUtil.class.getName());
		_nextVersionNumber = 0;
		_migrationForVersion = new HashMap<>();
		_allVersions = new ArrayList<>();
		_latestVersions = new HashMap<>();
		_latestVersionsAtVersionTime = new HashMap<>();
	}

	public void testGetAllVersions() {
		TestModule tl = new TestModule("tl");
		TestModule element = new TestModule("element", tl);
		TestModule importer = new TestModule("importer", element, tl);
		TestModule reporting = new TestModule("reporting", tl);
		TestModule ewe = new TestModule("ewe", reporting, element, tl);
		TestModule demo = new TestModule("demo", ewe, reporting, importer, element, tl);

		Version tlInitial = createInitalVersion(tl);
		@SuppressWarnings("unused")
		Version elementInitial = createInitalVersion(element);
		@SuppressWarnings("unused")
		Version importerInitial = createInitalVersion(importer);
		@SuppressWarnings("unused")
		Version eweInitial = createInitalVersion(ewe);
		@SuppressWarnings("unused")
		Version reportingInitial = createInitalVersion(reporting);
		Version demoInitial = createInitalVersion(demo);

		Version tl1 = createVersion(tl);
		Version tl2 = createVersion(tl);
		Version demo1 = createVersion(demo);
		Version tl3 = createVersion(tl);
		Version ewe1 = createVersion(ewe);
		Version demo2 = createVersion(demo);
		Version tl4 = createVersion(tl);
		{
			List<MigrationConfig> migrationByVersion = new ArrayList<>();
			migrationByVersion.add(_migrationForVersion.get(demo2));
			migrationByVersion.add(_migrationForVersion.get(demo1));
			List<Version> allVersions = MigrationUtil.getAllVersions(_log, migrationByVersion);
			assertConfigEquals(allVersions, demoInitial, demo1, demo2);
		}
		{
			List<MigrationConfig> migrationByVersion = new ArrayList<>();
			migrationByVersion.add(_migrationForVersion.get(tl4));
			migrationByVersion.add(_migrationForVersion.get(tl3));
			migrationByVersion.add(_migrationForVersion.get(tl2));
			List<Version> allButFirstVersions = MigrationUtil.getAllVersions(_log, migrationByVersion);
			assertConfigEquals(allButFirstVersions, tl1, tl2, tl3, tl4);
			migrationByVersion.add(_migrationForVersion.get(tl1));
			List<Version> allVersions = MigrationUtil.getAllVersions(_log, migrationByVersion);
			assertConfigEquals(allVersions, tlInitial, tl1, tl2, tl3, tl4);
		}
		{
			List<MigrationConfig> migrationByVersion = new ArrayList<>();
			List<Version> allVersions = MigrationUtil.getAllVersions(_log, migrationByVersion);
			assertConfigEquals(allVersions, new Version[0]);
		}
		{
			List<MigrationConfig> migrationByVersion = new ArrayList<>();
			migrationByVersion.add(_migrationForVersion.get(ewe1));
			List<Version> allVersions = MigrationUtil.getAllVersions(_log, migrationByVersion);
			assertConfigEquals(allVersions, ewe1);
		}
	}

	public void testLostDependency() {
		TestModule tl = new TestModule("tl");
		TestModule element = new TestModule("element", tl);
		TestModule importer = new TestModule("importer", element, tl);
		TestModule reporting = new TestModule("reporting", tl);
		TestModule ewe = new TestModule("ewe", reporting, element, tl);
		TestModule demo = new TestModule("demo", ewe, reporting, importer, element, tl);

		createInitalVersion(tl);
		createInitalVersion(element);
		createInitalVersion(importer);
		createInitalVersion(ewe);
		createInitalVersion(reporting);
		createInitalVersion(demo);

		createVersion(tl);
		Version demo1 = createVersion(demo);
		createVersion(tl);
		createVersion(element);
		Version demo2 = createVersion(demo);

		// simulate missing module.
		_migrationForVersion.get(demo2).getDependencies().remove(tl.name());

		List<MigrationConfig> migrationByVersion = new ArrayList<>();
		migrationByVersion.add(_migrationForVersion.get(demo1));
		migrationByVersion.add(_migrationForVersion.get(demo2));
		try {
			MigrationUtil.getAllVersions(_log, migrationByVersion);
			fail(
				"Migration " + _migrationForVersion.get(demo2) + " is not complete: Base module " + tl.name()
				+ " missing.");
		} catch (AssertionFailedError expected) {
			if (!expected.getMessage().contains("Lost module dependency: Migration for")) {
				// Unexpected message
				throw expected;
			}
		}
	}

	public void testDroppedDependency() {
		List<MigrationConfig> migrations = migrationsWithLostDependency();
		MigrationConfig followUp = migrations.get(1);
		addDroppedDependency(followUp, "tl");

		List<Version> allVersions = MigrationUtil.getAllVersions(_log, migrations);
		assertConfigEquals(allVersions, migrations.get(0).getDependencies().get("demo"),
			migrations.get(0).getVersion(), followUp.getVersion());
		assertNoWarning();
	}

	public void testDroppedDependencyDoesNotCoverOtherLoss() {
		List<MigrationConfig> migrations = migrationsWithLostDependency();
		MigrationConfig followUp = migrations.get(1);
		addDroppedDependency(followUp, "tl");
		followUp.getDependencies().remove("element");

		try {
			MigrationUtil.getAllVersions(_log, migrations);
			fail("Loss of module 'element' is not declared as dropped dependency.");
		} catch (AssertionFailedError expected) {
			String message = expected.getMessage();
			if (!message.contains("Lost module dependency: Migration for")
				|| !message.contains("Missing module dependencies: [element]")) {
				throw expected;
			}
		}
	}

	public void testDroppedDependencyNotInPredecessor() {
		List<MigrationConfig> migrations = migrationsWithLostDependency();
		MigrationConfig followUp = migrations.get(1);
		addDroppedDependency(followUp, "tl");
		addDroppedDependency(followUp, "unknown");

		List<Version> allVersions = MigrationUtil.getAllVersions(_log, migrations);
		assertConfigEquals(allVersions, migrations.get(0).getDependencies().get("demo"),
			migrations.get(0).getVersion(), followUp.getVersion());

		List<String> warnings = ((AssertProtocol) _log).getInfos().stream()
			.filter(info -> info.contains("drops dependencies to modules"))
			.collect(Collectors.toList());
		assertEquals("Expected a warning for the unknown dropped module: " + warnings, 1, warnings.size());
		assertTrue(warnings.get(0), warnings.get(0).contains("[unknown]"));
	}

	/**
	 * A migration dropping a module gets no transitive dependency to it through its predecessor,
	 * which depends on the dropped module.
	 */
	public void testDroppedDependencyNotAddedTransitively() {
		TestModule tl = new TestModule("tl");
		TestModule element = new TestModule("element", tl);
		TestModule demo = new TestModule("demo", element, tl);
		List<TestModule> modules = Arrays.asList(tl, element, demo);

		createInitalVersion(tl);
		createInitalVersion(element);
		createInitalVersion(demo);

		Version tl1 = createVersion(tl);
		Version demo1 = createVersion(demo);
		Version tl2 = createVersion(tl);
		Version element1 = createVersion(element);
		Version demo2 = createVersion(demo);

		MigrationConfig followUp = _migrationForVersion.get(demo2);
		followUp.getDependencies().remove(tl.name());
		addDroppedDependency(followUp, tl.name());
		assertEquals(tl1, _migrationForVersion.get(demo1).getDependencies().get(tl.name()));

		Map<String, Version> dbVersion = currentVersions(_latestVersionsAtVersionTime.get(demo1));
		List<MigrationConfig> migrations = migrationsPerformed(dbVersion, modules);

		List<String> transitive = ((AssertProtocol) _log).getInfos().stream()
			.filter(info -> info.contains("transitive dependency"))
			.collect(Collectors.toList());
		assertEquals(Collections.emptyList(), transitive);
		List<Version> order = migrations.stream().map(MigrationConfig::getVersion).collect(Collectors.toList());
		assertEquals(set(demo1, tl2, element1, demo2), new HashSet<>(order));
		assertTrue(order.toString(), order.indexOf(demo1) < order.indexOf(demo2));
		assertTrue(order.toString(), order.indexOf(tl2) < order.indexOf(element1));
		assertTrue(order.toString(), order.indexOf(element1) < order.indexOf(demo2));
	}

	/**
	 * A module dropped by a migration, that is present in the application and reached
	 * transitively through another dependency, is neither completed with its initial version nor
	 * upgraded, and the order follows from the transitive dependency.
	 */
	public void testDroppedDependencyPresentAndReachedTransitively() {
		TestModule tl = new TestModule("tl");
		TestModule element = new TestModule("element", tl);
		TestModule demo = new TestModule("demo", element, tl);
		List<TestModule> modules = Arrays.asList(tl, element, demo);

		Map<String, Version> initialVersions = new HashMap<>();
		initialVersions.put(tl.name(), createInitalVersion(tl));
		initialVersions.put(element.name(), createInitalVersion(element));
		initialVersions.put(demo.name(), createInitalVersion(demo));

		createVersion(tl);
		Version demo1 = createVersion(demo);
		Version tl2 = createVersion(tl);
		Version element1 = createVersion(element);
		Version demo2 = createVersion(demo);
		Version demo3 = createVersion(demo);

		MigrationConfig dropping = _migrationForVersion.get(demo2);
		dropping.getDependencies().remove(tl.name());
		addDroppedDependency(dropping, tl.name());
		MigrationConfig followUp = _migrationForVersion.get(demo3);
		followUp.getDependencies().remove(tl.name());

		MigrationUtil.addInitialDependencies(availableMigrations(), initialVersions);
		assertFalse(dropping.getDependencies().containsKey(tl.name()));
		assertFalse(followUp.getDependencies().containsKey(tl.name()));

		Map<String, Version> dbVersion = currentVersions(_latestVersionsAtVersionTime.get(demo1));
		List<MigrationConfig> migrations = migrationsPerformed(dbVersion, modules);

		List<String> transitive = ((AssertProtocol) _log).getInfos().stream()
			.filter(info -> info.contains("transitive dependency") || info.contains("Upgrading dependency"))
			.collect(Collectors.toList());
		assertEquals(Collections.emptyList(), transitive);
		assertFalse(dropping.getDependencies().containsKey(tl.name()));

		List<Version> order = migrations.stream().map(MigrationConfig::getVersion).collect(Collectors.toList());
		assertEquals(set(demo1, tl2, element1, demo2, demo3), new HashSet<>(order));
		assertTrue(order.toString(), order.indexOf(tl2) < order.indexOf(element1));
		assertTrue(order.toString(), order.indexOf(element1) < order.indexOf(demo2));
		assertTrue(order.toString(), order.indexOf(demo2) < order.indexOf(demo3));
	}

	public void testDroppedDependencyComputation() {
		MigrationConfig predecessor = migrationsWithLostDependency().get(0);
		assertEquals(set("demo", "element", "ewe", "importer", "reporting", "tl"),
			predecessor.getDependencies().keySet());

		assertEquals(Collections.emptySet(), CreateMigrationScriptTemplate.droppedDependencies(predecessor,
			Arrays.asList("tl", "element", "importer", "reporting", "ewe", "demo", "additional")));
		assertEquals(Arrays.asList("importer", "reporting"),
			new ArrayList<>(CreateMigrationScriptTemplate.droppedDependencies(predecessor,
				Arrays.asList("tl", "element", "ewe", "demo"))));
	}

	public void testAddedDependencyComputation() {
		MigrationConfig predecessor = migrationsWithLostDependency().get(0);
		assertEquals(set("demo", "element", "ewe", "importer", "reporting", "tl"),
			predecessor.getDependencies().keySet());

		assertEquals(Collections.emptySet(), CreateMigrationScriptTemplate.addedDependencies(predecessor,
			Arrays.asList("tl", "element", "importer", "reporting", "ewe", "demo")));
		assertEquals(Arrays.asList("ai", "chat"),
			new ArrayList<>(CreateMigrationScriptTemplate.addedDependencies(predecessor,
				Arrays.asList("tl", "element", "chat", "ewe", "ai", "demo"))));

		MigrationConfig first = TypedConfiguration.newConfigItem(MigrationConfig.class);
		first.setVersion(MigrationUtil.newVersion("app", "first"));
		assertEquals(Arrays.asList("tl"),
			new ArrayList<>(CreateMigrationScriptTemplate.addedDependencies(first, Arrays.asList("app", "tl"))));
	}

	public void testDroppedDependencySerialization() throws Exception {
		MigrationConfig followUp = migrationsWithLostDependency().get(1);
		addDroppedDependency(followUp, "tl");

		StringWriter out = new StringWriter();
		MigrationUtil.dumpMigrationConfig(out, followUp);
		String xml = out.toString();
		assertTrue(xml, xml.contains("<" + MigrationConfig.DROPPED_DEPENDENCIES_PROPERTY + ">"));
		assertTrue(xml, xml.contains("<" + MigrationConfig.MODULE_ENTRY + " name=\"tl\""));

		MigrationConfig read = readMigration(xml);
		assertEquals(set("tl"), read.getDroppedDependencies().keySet());
		AbstractTypedConfigurationTestCase.assertEquals(followUp, read);

		// A migration without dropped dependencies, as all scripts written before the property existed.
		MigrationConfig plain = migrationsWithLostDependency().get(0);
		StringWriter withoutDropped = new StringWriter();
		MigrationUtil.dumpMigrationConfig(withoutDropped, plain);
		assertFalse(withoutDropped.toString(),
			withoutDropped.toString().contains(MigrationConfig.DROPPED_DEPENDENCIES_PROPERTY));
		assertEquals(Collections.emptySet(), readMigration(withoutDropped.toString()).getDroppedDependencies().keySet());
	}

	/**
	 * A module adopted by the application, that has an older migration history of its own, without
	 * {@link MigrationConfig#getAddedDependencies() added dependencies}: The older migrations of the
	 * application get an implicit dependency on the initial version of the adopted module, which
	 * is too old for them.
	 */
	public void testAdoptedModuleWithoutAddedDependency() {
		AdoptionScenario scenario = new AdoptionScenario();

		MigrationUtil.addInitialDependencies(availableMigrations(), scenario._initialVersions);
		assertEquals(MigrationUtil.initialVersion(scenario._ai.name()),
			_migrationForVersion.get(scenario._p1).getDependencies().get(scenario._ai.name()));

		migrationsPerformed(scenario.dbVersion(), scenario.modules());

		List<String> tooOld = infos("is to old since");
		assertFalse("Expected the too old dependency to be reported.", tooOld.isEmpty());
		for (String warning : tooOld) {
			assertTrue(warning, warning.contains(MigrationConfig.ADDED_DEPENDENCIES_PROPERTY));
			assertTrue(warning, warning.contains("'" + scenario._ai.name() + "'"));
		}
	}

	/**
	 * A module adopted by the application, that has an older migration history of its own, listed
	 * in the {@link MigrationConfig#getAddedDependencies() added dependencies} of the first
	 * application migration depending on it: The older migrations of the application get no
	 * dependency on the adopted module.
	 */
	public void testAdoptedModuleWithAddedDependency() {
		AdoptionScenario scenario = new AdoptionScenario();
		MigrationConfig adopting = _migrationForVersion.get(scenario._p3);
		addAddedDependency(adopting, scenario._ai.name());

		MigrationUtil.addInitialDependencies(availableMigrations(), scenario._initialVersions);
		String ai = scenario._ai.name();
		assertFalse(_migrationForVersion.get(scenario._p1).getDependencies().containsKey(ai));
		assertFalse(_migrationForVersion.get(scenario._p2).getDependencies().containsKey(ai));
		assertFalse(_migrationForVersion.get(scenario._appInitial).getDependencies().containsKey(ai));
		assertEquals(scenario._a2, adopting.getDependencies().get(ai));

		List<MigrationConfig> migrations = migrationsPerformed(scenario.dbVersion(), scenario.modules());

		assertEquals(Collections.emptyList(),
			infos("transitive dependency", "Upgrading dependency", "adds dependencies to modules"));
		assertFalse(_migrationForVersion.get(scenario._p1).getDependencies().containsKey(ai));
		assertFalse(_migrationForVersion.get(scenario._p2).getDependencies().containsKey(ai));
		assertEquals(Arrays.asList(scenario._p3), versions(migrations));
	}

	/**
	 * The migrations of a module adopted by the application run before the application migration
	 * listing it in its {@link MigrationConfig#getAddedDependencies() added dependencies}.
	 */
	public void testAdoptedModuleOrder() {
		AdoptionScenario scenario = new AdoptionScenario();
		addAddedDependency(_migrationForVersion.get(scenario._p3), scenario._ai.name());
		MigrationUtil.addInitialDependencies(availableMigrations(), scenario._initialVersions);

		Map<String, Version> dbVersion = new HashMap<>();
		dbVersion.put(scenario._tl.name(), scenario._t0);
		dbVersion.put(scenario._ai.name(), scenario._a1);
		dbVersion.put(scenario._app.name(), scenario._appInitial);
		List<Version> order = versions(migrationsPerformed(dbVersion, scenario.modules()));

		assertEquals(set(scenario._t1, scenario._t2, scenario._t3, scenario._p1, scenario._p2, scenario._a2,
			scenario._p3), new HashSet<>(order));
		assertTrue(order.toString(), order.indexOf(scenario._t3) < order.indexOf(scenario._p1));
		assertTrue(order.toString(), order.indexOf(scenario._p1) < order.indexOf(scenario._p2));
		assertTrue(order.toString(), order.indexOf(scenario._t3) < order.indexOf(scenario._a2));
		assertTrue(order.toString(), order.indexOf(scenario._a2) < order.indexOf(scenario._p3));
		assertTrue(order.toString(), order.indexOf(scenario._p2) < order.indexOf(scenario._p3));
	}

	public void testAddedDependencyAlreadyInPredecessor() {
		List<MigrationConfig> migrations = migrationsWithLostDependency();
		MigrationConfig followUp = migrations.get(1);
		addDroppedDependency(followUp, "tl");
		addAddedDependency(followUp, "element");

		MigrationUtil.getAllVersions(_log, migrations);

		List<String> warnings = infos("adds dependencies to modules");
		assertEquals("Expected a warning for the added module already depended on: " + warnings, 1,
			warnings.size());
		assertTrue(warnings.get(0), warnings.get(0).contains("[element]"));
		assertTrue(warnings.get(0), warnings.get(0).contains("already depends on"));
	}

	public void testAddedDependencyNotInOwnDependencies() {
		List<MigrationConfig> migrations = migrationsWithLostDependency();
		MigrationConfig followUp = migrations.get(1);
		addDroppedDependency(followUp, "tl");
		addAddedDependency(followUp, "unknown");

		MigrationUtil.getAllVersions(_log, migrations);

		List<String> warnings = infos("adds dependencies to modules");
		assertEquals("Expected a warning for the added module not depended on: " + warnings, 1,
			warnings.size());
		assertTrue(warnings.get(0), warnings.get(0).contains("[unknown]"));
		assertTrue(warnings.get(0), warnings.get(0).contains("it does not depend on"));
	}

	public void testAddedDependencySerialization() throws Exception {
		MigrationConfig followUp = migrationsWithLostDependency().get(1);
		addAddedDependency(followUp, "ai");

		StringWriter out = new StringWriter();
		MigrationUtil.dumpMigrationConfig(out, followUp);
		String xml = out.toString();
		assertTrue(xml, xml.contains("<" + MigrationConfig.ADDED_DEPENDENCIES_PROPERTY + ">"));
		assertTrue(xml, xml.contains("<" + MigrationConfig.MODULE_ENTRY + " name=\"ai\""));

		MigrationConfig read = readMigration(xml);
		assertEquals(set("ai"), read.getAddedDependencies().keySet());
		AbstractTypedConfigurationTestCase.assertEquals(followUp, read);

		MigrationConfig plain = migrationsWithLostDependency().get(0);
		StringWriter withoutAdded = new StringWriter();
		MigrationUtil.dumpMigrationConfig(withoutAdded, plain);
		assertFalse(withoutAdded.toString(),
			withoutAdded.toString().contains(MigrationConfig.ADDED_DEPENDENCIES_PROPERTY));
		assertEquals(Collections.emptySet(), readMigration(withoutAdded.toString()).getAddedDependencies().keySet());
	}

	/**
	 * An application module "app" adopting the module "ai", whose first migration is older than the
	 * first migrations of "app".
	 * 
	 * <p>
	 * The modules have implicit initial versions without own migration as read from the
	 * application. The migrations of "app" before {@link #_p3} do not depend on "ai".
	 * </p>
	 */
	private class AdoptionScenario {
		final TestModule _tl = new TestModule("tl");

		final TestModule _ai = new TestModule("ai", _tl);

		final TestModule _app = new TestModule("app", _ai, _tl);

		final Map<String, Version> _initialVersions = new HashMap<>();

		final Version _appInitial;

		final Version _t0;

		final Version _a1;

		final Version _t1;

		final Version _t2;

		final Version _t3;

		final Version _p1;

		final Version _p2;

		final Version _a2;

		final Version _p3;

		AdoptionScenario() {
			createImplicitInitialVersion(_tl, _initialVersions);
			createImplicitInitialVersion(_ai, _initialVersions);
			_appInitial = createImplicitInitialVersion(_app, _initialVersions);

			_t0 = createVersion(_tl);
			_a1 = createVersion(_ai);
			_t1 = createVersion(_tl);
			_t2 = createVersion(_tl);
			_t3 = createVersion(_tl);
			_p1 = createVersion(_app);
			_migrationForVersion.get(_p1).getDependencies().remove(_ai.name());
			_p2 = createVersion(_app);
			_migrationForVersion.get(_p2).getDependencies().remove(_ai.name());
			_a2 = createVersion(_ai);
			_p3 = createVersion(_app);
		}

		List<TestModule> modules() {
			return Arrays.asList(_tl, _ai, _app);
		}

		/**
		 * The version of a database of the application before adopting "ai".
		 */
		Map<String, Version> dbVersion() {
			Map<String, Version> result = new HashMap<>();
			result.put(_tl.name(), _t3);
			result.put(_app.name(), _p2);
			return result;
		}
	}

	/**
	 * An application migration whose dependency on a foreign module is raised to a migration that
	 * adopts another module: Neither the application migration nor its predecessors get a
	 * dependency on the adopted module, and the migration order stays acyclic.
	 */
	public void testAdoptedByRaisedDependency() {
		InsertedMigrationScenario scenario = new InsertedMigrationScenario();
		scenario.addInitialDependencies();

		List<Version> order = versions(migrationsPerformed(scenario.dbVersion(), scenario.modules()));

		assertEquals(set(scenario._s2, scenario._eIns, scenario._e2, scenario._p1, scenario._a2, scenario._app2),
			new HashSet<>(order));
		assertTrue(order.toString(), order.indexOf(scenario._p1) < order.indexOf(scenario._a2));
		assertTrue(order.toString(), order.indexOf(scenario._eIns) < order.indexOf(scenario._a2));
		assertTrue(order.toString(), order.indexOf(scenario._e2) < order.indexOf(scenario._app2));
		assertTrue(order.toString(), order.indexOf(scenario._a2) < order.indexOf(scenario._app2));
		assertEquals(Collections.emptyList(), infos("Adding missing transitive dependency of '"
			+ VersionID.of(scenario._app2) + "' to '" + VersionID.of(scenario._p1) + "'"));
		assertEquals(Collections.emptyList(), infos("If module '" + scenario._p.name() + "' was added"));
	}

	/**
	 * An application migration that itself depends on the module adopted by the migration its
	 * dependency is raised to: The adopted module is not exempted.
	 */
	public void testAdoptedByRaisedDependencyNotExemptedForDependent() {
		InsertedMigrationScenario scenario = new InsertedMigrationScenario();
		_migrationForVersion.get(scenario._app2).getDependencies().put(scenario._p.name(), scenario._pInitial);
		scenario.addInitialDependencies();

		scenario.assertNotExempted(versions(migrationsPerformed(scenario.dbVersion(), scenario.modules())));
	}

	/**
	 * An application migration whose predecessor depends on the module adopted by the migration its
	 * dependency is raised to: The adopted module is not exempted.
	 */
	public void testAdoptedByRaisedDependencyNotExemptedForDependentPredecessor() {
		InsertedMigrationScenario scenario = new InsertedMigrationScenario();
		_migrationForVersion.get(scenario._app1).getDependencies().put(scenario._p.name(), scenario._pInitial);
		_migrationForVersion.get(scenario._app2).getDependencies().put(scenario._p.name(), scenario._pInitial);
		scenario.addInitialDependencies();

		scenario.assertNotExempted(versions(migrationsPerformed(scenario.dbVersion(), scenario.modules())));
	}

	/**
	 * An application chain created against an engine version, into which a later engine version
	 * inserts migrations.
	 *
	 * <p>
	 * The base module "e" gets the migration {@link #_eIns} inserted between {@link #_e1} and
	 * {@link #_e2}. The module "a" continues with {@link #_a2}, which depends on {@link #_eIns}, on
	 * the module "s" and on the module "p" new to "a", listed in its
	 * {@link MigrationConfig#getAddedDependencies() added dependencies}. The application migration
	 * {@link #_app2} was created when {@link #_s1}, {@link #_a1} and {@link #_e2} were the latest
	 * migrations of their modules, its predecessor {@link #_app1} depends on "s" only.
	 * </p>
	 */
	private class InsertedMigrationScenario {
		final TestModule _s = new TestModule("s");

		final TestModule _e = new TestModule("e");

		final TestModule _p = new TestModule("p", _s);

		final TestModule _a = new TestModule("a", _e, _s, _p);

		final TestModule _app = new TestModule("app", _s, _a, _e);

		final Map<String, Version> _initialVersions = new HashMap<>();

		final Version _pInitial;

		final Version _s1;

		final Version _e1;

		final Version _a1;

		final Version _app1;

		final Version _e2;

		final Version _app2;

		final Version _s2;

		final Version _eIns;

		final Version _p1;

		final Version _a2;

		InsertedMigrationScenario() {
			Map<String, Version> initial = _initialVersions;
			Version sInitial = createImplicitInitialVersion(_s, initial);
			Version eInitial = createImplicitInitialVersion(_e, initial);
			_pInitial = createImplicitInitialVersion(_p, initial);
			Version aInitial = createImplicitInitialVersion(_a, initial);
			Version appInitial = createImplicitInitialVersion(_app, initial);

			_s1 = migration(_s, "s1", sInitial);
			_e1 = migration(_e, "e1", eInitial);
			_a1 = migration(_a, "a1", aInitial, _e1, _s1);
			_app1 = migration(_app, "app1", appInitial, _s1);
			_eIns = newVersion(_e.name(), "eIns");
			_e2 = migration(_e, "e2", _eIns);
			_app2 = migration(_app, "app2", _app1, _s1, _a1, _e2);
			_s2 = migration(_s, "s2", _s1);
			_migrationForVersion.put(_eIns, newMigration(_eIns, Arrays.asList(_e1)));
			_p1 = migration(_p, "p1", _pInitial, _s2);
			_a2 = migration(_a, "a2", _a1, _eIns, _s2, _p1);
			addAddedDependency(_migrationForVersion.get(_a2), _p.name());
		}

		/**
		 * Completes the migrations with the dependencies on initial versions, as done when reading
		 * them from the application.
		 */
		void addInitialDependencies() {
			MigrationUtil.addInitialDependencies(availableMigrations(), _initialVersions);
		}

		/**
		 * Checks that {@link #_app2} depends on {@link #_p1} through its dependency on
		 * {@link #_pInitial}.
		 */
		void assertNotExempted(List<Version> order) {
			assertFalse(infos("Upgrading transitive dependency of '" + VersionID.of(_app2) + "' from '"
				+ VersionID.of(_pInitial) + "' to '" + VersionID.of(_p1) + "'").isEmpty());
			assertTrue(order.toString(), order.indexOf(_p1) < order.indexOf(_app2));
		}

		private Version migration(TestModule module, String name, Version... dependencies) {
			Version version = newVersion(module.name(), name);
			_migrationForVersion.put(version, newMigration(version, Arrays.asList(dependencies)));
			return version;
		}

		List<TestModule> modules() {
			return Arrays.asList(_s, _e, _p, _a, _app);
		}

		/**
		 * The version of a database of the application before updating the engine.
		 */
		Map<String, Version> dbVersion() {
			Map<String, Version> result = new HashMap<>();
			result.put(_s.name(), _s1);
			result.put(_e.name(), _e1);
			result.put(_p.name(), _pInitial);
			result.put(_a.name(), _a1);
			result.put(_app.name(), _app1);
			return result;
		}
	}

	/**
	 * Simulates the implicit initial version without migration of the given module, as read from
	 * the application.
	 */
	private Version createImplicitInitialVersion(TestModule module, Map<String, Version> initialVersions) {
		Version initial = MigrationUtil.initialVersion(module.name());
		_migrationForVersion.put(initial, newMigration(initial, Collections.emptyList()));
		initialVersions.put(module.name(), initial);
		return initial;
	}

	private List<String> infos(String... fragments) {
		return ((AssertProtocol) _log).getInfos().stream()
			.filter(info -> Arrays.stream(fragments).anyMatch(info::contains))
			.collect(Collectors.toList());
	}

	private static void addAddedDependency(MigrationConfig migration, String module) {
		ModuleRef entry = TypedConfiguration.newConfigItem(ModuleRef.class);
		entry.setName(module);
		migration.getAddedDependencies().put(module, entry);
	}

	private MigrationConfig readMigration(String xml) throws Exception {
		ConfigurationDescriptor descriptor = TypedConfiguration.getConfigurationDescriptor(MigrationConfig.class);
		ConfigurationReader reader = new ConfigurationReader(InstantiationContext.toContext(_log),
			Collections.singletonMap(MigrationUtil.ROOT_TAG_NAME, descriptor));
		return (MigrationConfig) reader.setSources(CharacterContents.newContent(xml)).read();
	}

	private void assertNoWarning() {
		List<String> warnings = ((AssertProtocol) _log).getInfos().stream()
			.filter(info -> info.contains("drops dependencies to modules"))
			.collect(Collectors.toList());
		assertEquals(Collections.emptyList(), warnings);
	}

	private static void addDroppedDependency(MigrationConfig migration, String module) {
		ModuleRef entry = TypedConfiguration.newConfigItem(ModuleRef.class);
		entry.setName(module);
		migration.getDroppedDependencies().put(module, entry);
	}

	/**
	 * Two consecutive migrations of module "demo", the second without dependency to "tl".
	 */
	private List<MigrationConfig> migrationsWithLostDependency() {
		TestModule tl = new TestModule("tl");
		TestModule element = new TestModule("element", tl);
		TestModule importer = new TestModule("importer", element, tl);
		TestModule reporting = new TestModule("reporting", tl);
		TestModule ewe = new TestModule("ewe", reporting, element, tl);
		TestModule demo = new TestModule("demo", ewe, reporting, importer, element, tl);

		createInitalVersion(tl);
		createInitalVersion(element);
		createInitalVersion(importer);
		createInitalVersion(ewe);
		createInitalVersion(reporting);
		createInitalVersion(demo);

		createVersion(tl);
		Version demo1 = createVersion(demo);
		createVersion(tl);
		createVersion(element);
		Version demo2 = createVersion(demo);

		_migrationForVersion.get(demo2).getDependencies().remove(tl.name());

		List<MigrationConfig> migrations = new ArrayList<>();
		migrations.add(_migrationForVersion.get(demo1));
		migrations.add(_migrationForVersion.get(demo2));
		return migrations;
	}

	public void testCorrectMigrationOrder() {
		TestModule tl = new TestModule("tl");
		TestModule element = new TestModule("element", tl);
		TestModule importer = new TestModule("importer", element, tl);
		TestModule reporting = new TestModule("reporting", tl);
		TestModule ewe = new TestModule("ewe", reporting, element, tl);
		TestModule demo = new TestModule("demo", ewe, reporting, importer, element, tl);

		createInitalVersion(tl);
		createInitalVersion(element);
		createInitalVersion(importer);
		createInitalVersion(ewe);
		createInitalVersion(reporting);
		createInitalVersion(demo);

		List<Version> versions = new ArrayList<>();
		versions.add(createVersion(tl));
		versions.add(createVersion(tl));
		versions.add(createVersion(element));
		versions.add(createVersion(demo));
		versions.add(createVersion(ewe));
		versions.add(createVersion(element));
		versions.add(createVersion(importer));
		checkMigrationOrder(versions, Arrays.asList(tl, element, importer, reporting, ewe, demo));
	}

	/**
	 * Test upgrading a system from a state before introducing automatic migration.
	 */
	public void testFullUpgrade() {
		TestModule tl = new TestModule("tl");
		TestModule element = new TestModule("element", tl);
		TestModule importer = new TestModule("importer", element, tl);
		TestModule reporting = new TestModule("reporting", tl);
		TestModule ewe = new TestModule("ewe", reporting, element, tl);
		TestModule demo = new TestModule("demo", ewe, reporting, importer, element, tl);

		List<Version> versions = new ArrayList<>();

		versions.add(createInitalVersion(tl));
		versions.add(createInitalVersion(element));
		versions.add(createInitalVersion(importer));
		versions.add(createInitalVersion(reporting));
		versions.add(createInitalVersion(ewe));
		versions.add(createInitalVersion(demo));

		versions.add(createVersion(tl));
		versions.add(createVersion(tl));
		versions.add(createVersion(element));
		versions.add(createVersion(demo));
		versions.add(createVersion(ewe));
		versions.add(createVersion(element));
		versions.add(createVersion(importer));

		// The version information stored in the database of the simulated software product at
		// the time the migration starts.
		Map<String, Version> currentVersions = Collections.emptyMap();

		List<TestModule> modules = Arrays.asList(tl, element, importer, reporting, ewe, demo);
		List<MigrationConfig> migrations = migrationsPerformed(currentVersions, modules);
		checkMigrationOrder(modules, versions, migrations);
	}

	public void testCorrectMigrationOrder2() {
		TestModule tl = new TestModule("tl");
		TestModule element = new TestModule("element", tl);
		TestModule importer = new TestModule("importer", element, tl);
		TestModule reporting = new TestModule("reporting", tl);
		TestModule ewe = new TestModule("ewe", reporting, element, tl);
		TestModule demo = new TestModule("demo", ewe, reporting, importer, element, tl);

		createInitalVersion(tl);
		createInitalVersion(element);
		createInitalVersion(importer);
		createInitalVersion(ewe);
		createInitalVersion(reporting);
		createInitalVersion(demo);

		List<Version> versions = new ArrayList<>();
		versions.add(createVersion(reporting));
		versions.add(createVersion(ewe));
		versions.add(createVersion(importer));
		versions.add(createVersion(demo));
		versions.add(createVersion(tl));

		// The version information stored in the database of the simulated software product at
		// the time the migration starts.
		Map<String, Version> currentVersions = currentVersions(_latestVersionsAtVersionTime.get(versions.get(0)));

		List<TestModule> modules = Arrays.asList(tl, element, importer, reporting, ewe, demo);
		List<MigrationConfig> migrations = migrationsPerformed(currentVersions, modules);
		checkMigrationOrder(modules, versions, migrations);
	}

	public void testSimple() {
		TestModule m1 = new TestModule("m1");
		TestModule m2 = new TestModule("m2", m1);

		createInitalVersion(m1);
		createInitalVersion(m2);

		Version b0 = createVersion(m2, "b");
		Version a1 = createVersion(m1, "a");
		Version b2 = createVersion(m2, "b");

		List<TestModule> modules = Arrays.asList(m1, m2);
		List<Version> versions = Arrays.asList(b0, a1, b2);

		List<MigrationConfig> migrations =
			migrationsPerformed(currentVersions(_latestVersionsAtVersionTime.get(b0)), modules);

		printMigrations(migrations);

		checkMigrationOrder(modules, versions, migrations);
	}

	public void testDependencyFirst() {
		TestModule m1 = new TestModule("m1");
		TestModule m2 = new TestModule("m2", m1);

		createInitalVersion(m1);
		createInitalVersion(m2);

		Version b0 = createVersion(m2, "b");
		Version b1 = createVersion(m2, "b");
		Version a2 = createVersion(m1, "a");
		Version a3 = createVersion(m1, "a");
		Version a4 = createVersion(m1, "a");
		Version a5 = createVersion(m1, "a");

		List<TestModule> modules = Arrays.asList(m1, m2);
		List<Version> versions = Arrays.asList(b0, b1, a2, a3, a4, a5);

		List<MigrationConfig> migrations =
			migrationsPerformed(currentVersions(_latestVersionsAtVersionTime.get(b0)), modules);

		printMigrations(migrations);

		checkMigrationOrder(modules, versions, migrations);
	}

	public void testDependencyLast() {
		TestModule m1 = new TestModule("m1");
		TestModule m2 = new TestModule("m2", m1);

		createInitalVersion(m1);
		createInitalVersion(m2);

		Version a0 = createVersion(m1, "a");
		Version a1 = createVersion(m1, "a");
		Version a2 = createVersion(m1, "a");
		Version a3 = createVersion(m1, "a");
		Version b4 = createVersion(m2, "b");
		Version b5 = createVersion(m2, "b");

		List<TestModule> modules = Arrays.asList(m1, m2);
		List<Version> versions = Arrays.asList(a0, a1, a2, a3, b4, b5);

		List<MigrationConfig> migrations =
			migrationsPerformed(currentVersions(_latestVersionsAtVersionTime.get(a0)), modules);

		printMigrations(migrations);

		checkMigrationOrder(modules, versions, migrations);
	}

	public void testTail() {
		TestModule m1 = new TestModule("m1");
		TestModule m2 = new TestModule("m2", m1);

		createInitalVersion(m1);
		createInitalVersion(m2);
		
		//
		// m1:       i1       <- a2       <- a5 <- a6 <- a7
		//           ^           ^
		// m2: i2 <- b0 <- b1 <- b3 <- b4 
		//

		Version b0 = createVersion(m2, "b");
		Version b1 = createVersion(m2, "b");
		Version a2 = createVersion(m1, "a");
		Version b3 = createVersion(m2, "b");
		Version b4 = createVersion(m2, "b");
		Version a5 = createVersion(m1, "a");
		Version a6 = createVersion(m1, "a");
		Version a7 = createVersion(m1, "a");

		List<TestModule> modules = Arrays.asList(m1, m2);
		List<Version> versions = Arrays.asList(b0, b1, a2, b3, b4, a5, a6, a7);

		List<MigrationConfig> migrations =
			migrationsPerformed(currentVersions(_latestVersionsAtVersionTime.get(b0)), modules);

		printMigrations(migrations);

		checkMigrationOrder(modules, versions, migrations);
	}

	public void testDynamic() {
		Random rnd = new Random(42);

		for (int n = 0; n < 100; n++) {
			int moduleCnt = 3 + rnd.nextInt(50);
			int versionCnt = 2 + rnd.nextInt(100);

			testDynamic(rnd, moduleCnt, versionCnt);
			reset();
		}
	}

	private void testDynamic(Random rnd, int moduleCnt, int versionCnt) {
		List<TestModule> modules = new ArrayList<>();

		// Create modules.
		for (int n = 0; n < moduleCnt; n++) {
			int cntDependencies = Math.min(n, 1 + rnd.nextInt(3));

			Set<TestModule> directDependencies = new HashSet<>();
			while (directDependencies.size() < cntDependencies) {
				directDependencies.add(modules.get(rnd.nextInt(modules.size())));
			}

			Set<TestModule> dependencies = new HashSet<>();
			dependencies.addAll(directDependencies);
			for (TestModule dependency : directDependencies) {
				dependencies.addAll(dependency.getDependencies());
			}

			TestModule module = new TestModule("m" + n, dependencies.toArray(new TestModule[0]));
			modules.add(module);

			// System.out.println(module);
		}

		// System.out.println();

		// Create initial versions.
		List<Version> versions = new ArrayList<>();
		for (TestModule m : modules) {
			createInitalVersion(m);
		}

		// Create versions.
		for (int n = 0; n < versionCnt; n++) {
			Version version = createVersion(modules.get(rnd.nextInt(modules.size())));
			versions.add(version);

			printVersion(version);
		}


		// System.out.println();

		// The version information stored in the database of the simulated software product at
		// the time the migration starts.
		Map<String, Version> dbVersion = currentVersions(_latestVersionsAtVersionTime.get(versions.get(0)));

		List<MigrationConfig> migrations = migrationsPerformed(dbVersion, modules);

		// printMigrations(migrations);

		checkMigrationOrder(modules, versions, migrations);
	}

	private void printMigrations(List<MigrationConfig> migrations) {
		for (MigrationConfig migration : migrations) {
			printVersion(migration.getVersion());
		}
	}

	private void printVersion(Version version) {
		MigrationConfig migration = _migrationForVersion.get(version);

		System.out.println(toString(version) + ": " + migration.getDependencies().values().stream()
			.map((Version v) -> toString(v)).collect(Collectors.joining(", ")));
	}

	/**
	 * The migration order is acceptable, if no migration happens before an earlier migration of a
	 * dependency and no later migration of a dependency happens before the depending migration.
	 */
	private void checkMigrationOrder(List<TestModule> modules, List<Version> versions,
			List<MigrationConfig> migrations) {
		Set<Version> migrationsDone = new HashSet<>();
		for (MigrationConfig migration : migrations) {
			Version version = migration.getVersion();

			// For all versions in version create order that were created before the current one:
			int index = 0;
			for (; true; index++) {
				Version earlier = versions.get(index);
				if (earlier.equals(version)) {
					// The current migration has been reached.
					break;
				}

				// "Earlier" is a version that was actually created before "version".
				if (migrationsDone.contains(earlier)) {
					// Migration already performed, this is OK.
					continue;
				}

				// The earlier migration was not scheduled to be executed before the current
				// "version". This is only OK, if the module of the current version does not depend
				// on the module of the earlier version.
				// Check whether the missing migration is one of a dependency.
				TestModule versionModule = module(modules, version.getModule());
				TestModule earlierModule = module(modules, earlier.getModule());

				if (versionModule.dependsOn(earlierModule)) {
					fail("Invalid migration order: Version " + toString(version) + " depends on " + toString(earlier)
						+ " but is executed before.");
				}
			}

			// Check versions created later.
			for (index++; index < versions.size(); index++) {
				Version later = versions.get(index);

				if (migrationsDone.contains(later)) {
					// The version created later was executed before this one. This is only OK, if
					// the version's module does not depend on the later versions module. Otherwise,
					// the current migration sees changes it does not expect.
					TestModule versionModule = module(modules, version.getModule());
					TestModule laterModule = module(modules, later.getModule());
					if (versionModule.dependsOn(laterModule)) {
						fail("Invalid migration order: Version " + toString(later) + " executed before "
							+ toString(version) + " but was created after it.");
					}
				}
			}

			migrationsDone.add(version);
		}
	}

	private static String toString(Version version) {
		return version.getName() + "(" + version.getModule() + ")";
	}

	private TestModule module(List<TestModule> modules, String name) {
		return modules.stream().filter(m -> m.name().equals(name)).findFirst().get();
	}

	private void checkMigrationOrder(List<Version> versions, List<TestModule> modules) {
		for (int skip = 0; skip < versions.size(); skip++) {
			// Simulate that i versions have been dropped from the software product (are no longer
			// part of the delivered artifacts).
			List<Version> suffixList = versions.subList(skip, versions.size());

			// The version information stored in the database of the simulated software product at
			// the time the migration starts.
			Map<String, Version> currentVersions = currentVersions(_latestVersionsAtVersionTime.get(suffixList.get(0)));

			assertConfigEquals("Wrong migrations when skipping " + skip + " versions.", expectedMigrations(suffixList),
				migrationsPerformed(currentVersions, modules));
		}
	}

	private List<MigrationConfig> migrationsPerformed(Map<String, Version> currentVersions, List<TestModule> modules) {
		Map<String, Map<Version, MigrationConfig>> availableMigrations = availableMigrations();
		Map<String, List<Version>> versionsByModule = getVersionsByModule(_log, availableMigrations);

		// Check total order of migration instructions for each module.
		for (Entry<String, List<Version>> entry : versionsByModule.entrySet()) {
			String module = entry.getKey();
			List<Version> moduleVersions = entry.getValue();

			for (int n = 1; n < moduleVersions.size(); n++) {
				Version version = moduleVersions.get(n);
				MigrationConfig migration = _migrationForVersion.get(version);
				Version predecessor = migration.getDependencies().get(module);
				assertNotNull("Non-initial version " + toString(version) + " has no predecessor.", predecessor);

				assertEquals("Wrong predecessor/invalid total version order in module '" + module + "'.", predecessor,
					moduleVersions.get(n - 1));
			}
		}

		return getMigrations(_log, availableMigrations, versionsByModule, currentVersions,
			moduleDependencies(modules));
	}

	/**
	 * The list of migrations that are expected to be performed for upgrading the given versions.
	 */
	List<MigrationConfig> expectedMigrations(List<Version> versionsToUpgrade) {
		List<MigrationConfig> migrations = new ArrayList<>();
		for (Version v : versionsToUpgrade) {
			migrations.add(_migrationForVersion.get(v));
		}
		return migrations;
	}


	private List<String> moduleDependencies(List<TestModule> modules) {
		List<TestModule> c = CollectionUtil.topsort(new Mapping<TestModule, Iterable<? extends TestModule>>() {
			@Override
			public Iterable<? extends TestModule> map(TestModule input) {
				return input.getDependencies();
			}
		}, modules, false);
		List<String> result = new ArrayList<>(c.size());
		for (TestModule module : c) {
			result.add(module.name());
		}
		return result;
	}

	/**
	 * All migration scripts read from the simulated software product indexed by module.
	 */
	private Map<String, Map<Version, MigrationConfig>> availableMigrations() {
		Map<String, Map<Version, MigrationConfig>> result = new HashMap<>();

		// The version information read from the modules of the simulated software product in a
		// stable but otherwise arbitrary order.
		List<Version> discoveredVersions = new ArrayList<>(_migrationForVersion.keySet());
		Collections.shuffle(discoveredVersions, new Random(47));

		for (Version version : discoveredVersions) {
			result
				.computeIfAbsent(version.getModule(), x -> new HashMap<>())
				.put(version, _migrationForVersion.get(version));
		}
		return result;
	}

	private static void assertConfigEquals(List<? extends ConfigurationItem> actual, ConfigurationItem... expected) {
		assertEquals("Unexpected number of versions.", expected.length, actual.size());
		for (int i = 0; i < actual.size(); i++) {
			AbstractTypedConfigurationTestCase.assertEquals(expected[i], actual.get(i));
		}
	}

	private static Map<String, Version> currentVersions(Map<TestModule, Version> latestVersions) {
		HashMap<String, Version> result = new HashMap<>();
		for (Entry<TestModule, Version> entry : latestVersions.entrySet()) {
			result.put(entry.getKey().name(), entry.getValue());
		}
		return result;
	}

	private static MigrationConfig newMigration(Version version, Iterable<? extends Version> dependencies) {
		MigrationConfig migration = TypedConfiguration.newConfigItem(MigrationConfig.class);
		migration.setVersion(version);
		for (Version dependency : dependencies) {
			migration.getDependencies().put(dependency.getModule(), dependency);
		}
		return migration;
	}

	/**
	 * Simulates creating the implicit initial version for the given module.
	 */
	private Version createInitalVersion(TestModule module) {
		return createVersion(module, "initial");
	}

	/**
	 * Simulates creating a new version in the given module.
	 */
	private Version createVersion(TestModule module) {
		return createVersion(module, "v");
	}

	private Version createVersion(TestModule module, String name) {
		Version newVersion = MigrationUtil.newVersion(module.name(), name + Integer.toString(_nextVersionNumber++));
		MigrationConfig migrationForVersion = newMigration(newVersion, dependentVersions(module));
		_latestVersionsAtVersionTime.put(newVersion, new HashMap<>(_latestVersions));
		_latestVersions.put(module, newVersion);
		_migrationForVersion.put(newVersion, migrationForVersion);
		_allVersions.add(newVersion);
		return newVersion;
	}

	/**
	 * All versions, an newly created version in the given module would depend on.
	 */
	private Collection<Version> dependentVersions(TestModule module) {
		List<Version> result = new ArrayList<>();
		addLatestVersion(result, module);
		for (TestModule dependencyModule : module.getDependencies()) {
			addLatestVersion(result, dependencyModule);
		}
		return result;
	}

	private void addLatestVersion(List<Version> versions, TestModule module) {
		Version latestVersion = _latestVersions.get(module);
		if (latestVersion != null) {
			versions.add(latestVersion);
		}
	}

	/**
	 * a cumulative {@link Test} for all Tests in {@link TestMigrationUtil}.
	 */
	public static Test suite() {
		Test test = ServiceTestSetup.createSetup(null, TestMigrationUtil.class, TypeIndex.Module.INSTANCE,
			DataAccessService.Module.INSTANCE);
		return TLTestSetup.createTLTestSetup(test);
	}

}

