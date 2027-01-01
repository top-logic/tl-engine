/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */

package test.com.top_logic.model.search.rules;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;
import test.com.top_logic.model.search.model.testScriptPathElement.Assembly;
import test.com.top_logic.model.search.model.testScriptPathElement.Assignment;
import test.com.top_logic.model.search.model.testScriptPathElement.Plant;
import test.com.top_logic.model.search.model.testScriptPathElement.Plants;
import test.com.top_logic.model.search.model.testScriptPathElement.TestScriptPathElementFactory;
import test.com.top_logic.model.search.model.testScriptPathElement.ZArea;
import test.com.top_logic.model.search.model.testScriptPathElement.ZAreaInstance;

import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.basic.xml.TagUtil;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.element.boundsec.manager.ElementSecurityUpdateManager;
import com.top_logic.element.boundsec.manager.StorageAccessManager;
import com.top_logic.element.boundsec.manager.rule.BaseObjects;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.security.SecurityStorage;
import com.top_logic.knowledge.security.SecurityStorage.StorageEntry;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.StorageException;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.UpdateEvent;
import com.top_logic.knowledge.service.UpdateListener;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.search.expr.config.ExprFormat;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.rules.PathByExpression;
import com.top_logic.model.search.rules.PathByExpression.Config;
import com.top_logic.tool.boundsec.BoundRole;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.tool.boundsec.wrap.BoundedRole;

/**
 * Tests for {@link PathByExpression}.
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class TestScriptPathElement extends BasicTestCase {

	private KnowledgeBase _kb;

	private Map<ObjectKey, KnowledgeItem> _toDelete = new HashMap<>();

	private final UpdateListener _creationListener = new UpdateListener() {

		@Override
		public void notifyUpdate(KnowledgeBase sender, UpdateEvent event) {
			_toDelete.putAll(event.getCreatedObjects());
			_toDelete.keySet().removeAll(event.getDeletedObjectKeys());
		}
	};

	private Plants _root1;

	private Plants _root2;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		_root1 = factory().getRoot1Singleton();
		_root2 = factory().getRoot2Singleton();
		_kb = PersistencyLayer.getKnowledgeBase();
		_kb.addUpdateListener(_creationListener);
	}

	@Override
	protected void tearDown() throws Exception {
		updateManager().setChangeLimits(ElementSecurityUpdateManager.MAX_CHANGED_OBJECTS,
			ElementSecurityUpdateManager.MAX_CHANGED_SHARE);
		_kb.removeUpdateListener(_creationListener);
		try (Transaction deleteTX = beginTX()) {
			KBUtils.deleteAllKI(_toDelete.values().iterator());
			deleteTX.commit();
		}
		_toDelete.clear();
		_kb = null;
		super.tearDown();
	}

	private Transaction beginTX() {
		return _kb.beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE);
	}

	private static TestScriptPathElementFactory factory() {
		return TestScriptPathElementFactory.getInstance();
	}

	/**
	 * Tests inheritance of the the configured rules.
	 */
	public void testRuleInheritance() throws RuntimeException {
		Person person1;
		Person person2;
		BoundedRole readerRole = BoundedRole.getRoleByName("TestScriptPathElement.Reader");

		Plant plant1;
		Plant plant2;
		Assignment assign1;
		Assignment assign2;
		try (Transaction tx = beginTX()) {
			plant1 = createPlant("plant1");
			plant2 = createPlant("plant2");
			ZArea z1 = createZArea("z1");

			assign1 = createAssignment("assignment1", plant1, z1);
			assign2 = createAssignment("assignment2", plant2, z1);

			person1 = TestPerson.createPerson("p1");
			person2 = TestPerson.createPerson("p2");

			assign1.addReader(person1);
			assign1.addReader(person2);

			assign2.addReader(person2);

			tx.commit();
		}

		assertTrue(hasRole(person1, readerRole, assign1));
		assertFalse(hasRole(person1, readerRole, assign2));
		assertTrue(hasRole(person2, readerRole, assign1));
		assertTrue(hasRole(person2, readerRole, assign2));

		Assembly assembly1;
		Assembly assembly2;
		try (Transaction tx = beginTX()) {
			assembly1 = createAssembly("assembly1", createZAreaInstance(assign1.getArea()), plant1);
			assembly2 = createAssembly("assembly2", createZAreaInstance(assign2.getArea()), plant2);

			tx.commit();
		}

		assertTrue(hasRole(person1, readerRole, assembly1));
		assertFalse(hasRole(person1, readerRole, assembly2));
		assertTrue(hasRole(person2, readerRole, assign1));
		assertTrue(hasRole(person2, readerRole, assign2));

		try (Transaction tx = beginTX()) {
			// Change name such that condition in rule changes
			plant1.setName(plant2.getName());
			tx.commit();
		}

		assertTrue(hasRole(person1, readerRole, assembly1));
		assertTrue(hasRole(person1, readerRole, assembly2));
		assertTrue(hasRole(person2, readerRole, assign1));
		assertTrue(hasRole(person2, readerRole, assign2));
	}

	/**
	 * Tests the incremental update of a role that is passed on by an inheritance rule whose source
	 * role is granted by a script-step inheritance rule that can not be navigated backwards.
	 *
	 * <p>
	 * The configured rule {@code Assembly_Writer} passes the writer role of an {@link Assignment}
	 * to all assemblies with the same plant. For a change of {@link Assignment#getPlant()}, its
	 * script can not determine the affected assemblies, so the rule is rebuilt completely. The rule
	 * {@code ZAreaInstance_Writer} passes the writer role of an {@link Assembly} on to its
	 * {@link ZAreaInstance} and must be rebuilt, too.
	 * </p>
	 */
	public void testChainedInheritanceAfterFullRebuild() {
		// Expression of the rule "Assembly_Writer" in TestScriptPathElement-test.config.xml.
		PathByExpression assemblyWriterPath = newPathByExpression("assembly -> all(`TestScriptPathElement:Assignment`)"
			+ ".filter(assignment -> $assignment.get(`TestScriptPathElement:Assignment#plant`)"
			+ " == $assembly.get(`TestScriptPathElement:Assembly#plant`))");
		BoundedRole writerRole = BoundedRole.getRoleByName("TestScriptPathElement.Writer");

		Person writer;
		Plant plant1;
		Plant plant2;
		Assignment assignment;
		ZAreaInstance areaInstance;
		Assembly assembly;
		try (Transaction tx = beginTX()) {
			plant1 = createPlant("plant1");
			plant2 = createPlant("plant2");
			ZArea area = createZArea("z1");
			assignment = createAssignment("assignment", plant1, area);
			areaInstance = createZAreaInstance(area);
			assembly = createAssembly("assembly", areaInstance, plant2);

			writer = TestPerson.createPerson("writer");
			assignment.addWriter(writer);

			tx.commit();
		}

		// The script can not be navigated backwards: the change of the assignment's plant
		// requires a complete rebuild of "Assembly_Writer".
		assertTrue(assemblyWriterPath.getSources(assignment).isAll());
		assertPathBaseIsAll(assemblyWriterPath, assignment, TestScriptPathElementFactory.getPlantAssignmentAttr());

		assertTrue(hasRole(writer, writerRole, assignment));
		assertFalse(hasRole(writer, writerRole, assembly));
		assertFalse(hasRole(writer, writerRole, areaInstance));

		try (Transaction tx = beginTX()) {
			assignment.setPlant(plant2);
			tx.commit();
		}

		assertTrue(hasRole(writer, writerRole, assembly));
		assertTrue(hasRole(writer, writerRole, areaInstance));

		try (Transaction tx = beginTX()) {
			assignment.setPlant(plant1);
			tx.commit();
		}

		assertFalse(hasRole(writer, writerRole, assembly));
		assertFalse(hasRole(writer, writerRole, areaInstance));
	}

	/**
	 * Tests the incremental update of a role that a created object receives and passes on over its
	 * own reference to existing objects.
	 *
	 * <p>
	 * The configured rule {@code Assembly_Viewer} grants the viewer role on each {@link Assembly}
	 * to the owners of the singleton {@code ROOT1}. Its script reads no attribute, so the role of a
	 * created assembly is determined only because the assembly is created. The rule
	 * {@code Plant_Viewer} passes the viewer role of an assembly on to its plant, and the rule
	 * {@code Assignment_Viewer} passes the viewer role of a plant on to the assignments referencing
	 * it.
	 * </p>
	 */
	public void testInheritanceFromCreatedObjectOverItsReference() {
		// Expression of the rule "Assembly_Viewer" in TestScriptPathElement-test.config.xml.
		PathByExpression assemblyViewerPath = newPathByExpression("assembly -> `TestScriptPathElement#ROOT1`");
		assertTrue(assemblyViewerPath.getRelevantParts().isEmpty());

		BoundedRole ownerRole = BoundedRole.getRoleByName("TestScriptPathElement.Owner");
		BoundedRole viewerRole = BoundedRole.getRoleByName("TestScriptPathElement.Viewer");

		// The representative group of the account is created in the transaction creating it.
		Person owner = TestPerson.createPerson("owner");
		Plant plant;
		Plant otherPlant;
		Assignment assignment;
		ZAreaInstance areaInstance;
		try (Transaction tx = beginTX()) {
			plant = createPlant("viewerPlant");
			otherPlant = createPlant("otherViewerPlant");
			ZArea area = createZArea("viewerArea");
			assignment = createAssignment("viewerAssignment", plant, area);
			areaInstance = createZAreaInstance(area);
			BoundedRole.assignRole(_root1, owner, ownerRole);
			tx.commit();
		}

		assertTrue(hasRole(owner, ownerRole, _root1));
		assertFalse(hasRole(owner, viewerRole, plant));
		assertFalse(hasRole(owner, viewerRole, assignment));

		Assembly assembly;
		try (Transaction tx = beginTX()) {
			assembly = createAssembly("viewerAssembly", areaInstance, plant);
			tx.commit();
		}

		assertTrue(hasRole(owner, viewerRole, assembly));
		assertTrue(hasRole(owner, viewerRole, plant));
		assertTrue(hasRole(owner, viewerRole, assignment));
		assertFalse(hasRole(owner, viewerRole, otherPlant));

		try (Transaction tx = beginTX()) {
			assembly.setPlant(otherPlant);
			tx.commit();
		}

		assertTrue(hasRole(owner, viewerRole, assembly));
		assertFalse(hasRole(owner, viewerRole, plant));
		assertFalse(hasRole(owner, viewerRole, assignment));
		assertTrue(hasRole(owner, viewerRole, otherPlant));
	}

	/**
	 * A rule that is computed completely passes on only the changed objects: The rules inheriting its
	 * role over two levels are not computed completely.
	 */
	public void testFewChangesArePropagatedByObject() throws StorageException {
		BoundedRole writerRole = role("Writer");

		Person writer;
		Plant plant1;
		Plant plant2;
		Assignment assignment;
		List<Assembly> assemblies = new ArrayList<>();
		try (Transaction tx = beginTX()) {
			plant1 = createPlant("plant1");
			plant2 = createPlant("plant2");
			assignment = createAssignment("assignment", plant1, createZArea("assignmentArea"));
			for (int n = 0; n < 12; n++) {
				ZAreaInstance instance = createZAreaInstance(createZArea("area" + n));
				assemblies.add(createAssembly("assembly" + n, instance, n == 0 ? plant2 : createPlant("other" + n)));
			}
			writer = TestPerson.createPerson("writer");
			assignment.addWriter(writer);
			tx.commit();
		}

		for (Plant plant : list(plant2, plant1)) {
			logHandler().fetchRounds();
			try (Transaction tx = beginTX()) {
				assignment.setPlant(plant);
				tx.commit();
			}
			assertEquals(list(set("Assembly_Writer")), logHandler().fetchRounds());

			for (Assembly assembly : assemblies) {
				boolean expected = assembly.getPlant() == plant;
				assertEquals(expected, hasRole(writer, writerRole, assembly));
				assertEquals(expected, hasRole(writer, writerRole, assembly.getArea()));
				assertEquals(expected, hasRole(writer, writerRole, assembly.getArea().getTemplate()));
			}
			assertStoredAsRebuilt();
		}
	}

	/**
	 * If the role changed on more objects than the limit, the dependent rules are computed completely.
	 */
	public void testChangesAboveLimit() throws StorageException {
		updateManager().setChangeLimits(0, 1.0);
		checkWriterChange();

		updateManager().setChangeLimits(Integer.MAX_VALUE, 0.0);
		checkWriterChange();
	}

	private void checkWriterChange() throws StorageException {
		BoundedRole writerRole = role("Writer");

		Person writer = TestPerson.createPerson("writer" + _toDelete.size());
		Plant plant1;
		Plant plant2;
		Assignment assignment;
		Assembly assembly;
		try (Transaction tx = beginTX()) {
			plant1 = createPlant("plant1");
			plant2 = createPlant("plant2");
			ZArea area = createZArea("z1");
			assignment = createAssignment("assignment", plant1, area);
			assembly = createAssembly("assembly", createZAreaInstance(area), plant2);
			assignment.addWriter(writer);
			tx.commit();
		}

		for (Plant plant : list(plant2, plant1)) {
			logHandler().fetchRounds();
			try (Transaction tx = beginTX()) {
				assignment.setPlant(plant);
				tx.commit();
			}
			assertEquals(list(set("Assembly_Writer"), set("ZAreaInstance_Writer", "ZArea_Writer")),
				logHandler().fetchRounds());

			boolean expected = plant == plant2;
			assertEquals(expected, hasRole(writer, writerRole, assembly));
			assertEquals(expected, hasRole(writer, writerRole, assembly.getArea()));
			assertEquals(expected, hasRole(writer, writerRole, assembly.getArea().getTemplate()));
			assertStoredAsRebuilt();
		}
	}

	/**
	 * A dependent rule that can not determine the objects inheriting from a changed object is computed
	 * completely in the second round.
	 */
	public void testDependentRuleNotNavigableBackwards() throws StorageException {
		updateManager().setChangeLimits(Integer.MAX_VALUE, 1.0);
		BoundedRole inspectorRole = role("Inspector");

		Person owner = TestPerson.createPerson("owner");
		Plant plant;
		ZArea area;
		ZArea otherArea;
		ZAreaInstance instance;
		Assignment assignment;
		try (Transaction tx = beginTX()) {
			plant = createPlant("inspected");
			area = createZArea("inspected");
			otherArea = createZArea("other");
			instance = createZAreaInstance(otherArea);
			assignment = createAssignment("assignment", createPlant("otherPlant"), area);
			BoundedRole.assignRole(instance, owner, role("Owner"));
			tx.commit();
		}
		assertFalse(hasRole(owner, inspectorRole, plant));

		for (ZArea template : list(area, otherArea)) {
			logHandler().fetchRounds();
			try (Transaction tx = beginTX()) {
				instance.setTemplate(template);
				tx.commit();
			}
			assertEquals(list(set("Plant_Inspector"), set("ZArea_Inspector")), logHandler().fetchRounds());

			boolean expected = template == area;
			assertEquals(expected, hasRole(owner, inspectorRole, plant));
			assertEquals(expected, hasRole(owner, inspectorRole, area));
			assertEquals(expected, hasRole(owner, inspectorRole, assignment));
			assertFalse(hasRole(owner, inspectorRole, otherArea));
			assertStoredAsRebuilt();
		}
	}

	/**
	 * A rule may have to be computed for single objects and for all objects in the same commit.
	 */
	public void testRuleAffectedPreciselyAndCompletely() throws StorageException {
		for (double share : new double[] { 0.0, 1.0 }) {
			updateManager().setChangeLimits(Integer.MAX_VALUE, share);
			BoundedRole writerRole = role("Writer");
			Person writer = TestPerson.createPerson("writer" + _toDelete.size());
			Plant plant1;
			Plant plant2;
			Assignment assignment;
			Assembly moved;
			Assembly fixed;
			try (Transaction tx = beginTX()) {
				plant1 = createPlant("plant1");
				plant2 = createPlant("plant2");
				assignment = createAssignment("assignment", plant1, createZArea("z1"));
				assignment.addWriter(writer);
				tx.commit();
			}
			try (Transaction tx = beginTX()) {
				moved = createAssembly("moved", createZAreaInstance(createZArea("z2")), plant1);
				fixed = createAssembly("fixed", createZAreaInstance(createZArea("z3")), plant1);
				tx.commit();
			}
			assertTrue(hasRole(writer, writerRole, fixed.getArea().getTemplate()));

			try (Transaction tx = beginTX()) {
				assignment.setPlant(plant2);
				moved.setPlant(plant2);
				tx.commit();
			}
			assertTrue(hasRole(writer, writerRole, moved));
			assertTrue(hasRole(writer, writerRole, moved.getArea().getTemplate()));
			assertFalse(hasRole(writer, writerRole, fixed));
			assertFalse(hasRole(writer, writerRole, fixed.getArea().getTemplate()));
			assertStoredAsRebuilt();

			try (Transaction tx = beginTX()) {
				assignment.removeWriter(writer);
				assignment.setPlant(plant1);
				tx.commit();
			}
			assertFalse(hasRole(writer, writerRole, fixed));
			assertFalse(hasRole(writer, writerRole, moved.getArea().getTemplate()));
			assertStoredAsRebuilt();
		}
	}

	/**
	 * A role appearing and disappearing at the root of a hierarchy, inherited along several levels by a
	 * rule depending on itself.
	 */
	public void testRecursiveRule() throws StorageException {
		for (double share : new double[] { 0.0, 1.0 }) {
			updateManager().setChangeLimits(Integer.MAX_VALUE, share);
			BoundedRole keeperRole = role("Keeper");
			BoundedRole ownerRole = role("Owner");

			Person owner = TestPerson.createPerson("owner" + _toDelete.size());
			List<Plants> levels = new ArrayList<>();
			Plant leaf;
			ZAreaInstance rootKey;
			ZAreaInstance middleKey;
			try (Transaction tx = beginTX()) {
				// The objects are created bottom up, so that the inheriting object comes first.
				for (int n = 5; n >= 0; n--) {
					levels.add(0, createPlants("level" + n));
				}
				leaf = createPlant("leaf");
				for (int n = 0; n < 5; n++) {
					levels.get(n).addPlant(levels.get(n + 1));
				}
				levels.get(5).addPlant(leaf);
				rootKey = createZAreaInstance("none", createZArea("z1"));
				middleKey = createZAreaInstance("none", createZArea("z2"));
				BoundedRole.assignRole(rootKey, owner, ownerRole);
				BoundedRole.assignRole(middleKey, owner, ownerRole);
				tx.commit();
			}
			checkKeeper(owner, levels, leaf, 6);

			rename(rootKey, "level0");
			checkKeeper(owner, levels, leaf, 0);
			rename(rootKey, "none");
			checkKeeper(owner, levels, leaf, 6);

			// The objects from the middle of the hierarchy on have the role for two reasons.
			rename(rootKey, "level0");
			rename(middleKey, "level3");
			checkKeeper(owner, levels, leaf, 0);
			rename(rootKey, "none");
			checkKeeper(owner, levels, leaf, 3);
			rename(middleKey, "none");
			checkKeeper(owner, levels, leaf, 6);

			// Direct assignment at the root.
			try (Transaction tx = beginTX()) {
				BoundedRole.assignRole(levels.get(0), owner, keeperRole);
				tx.commit();
			}
			checkKeeper(owner, levels, leaf, 0);
			try (Transaction tx = beginTX()) {
				BoundedRole.removeRoleAssignments(levels.get(0), keeperRole);
				tx.commit();
			}
			checkKeeper(owner, levels, leaf, 6);

			// The root is deleted.
			rename(rootKey, "level0");
			checkKeeper(owner, levels, leaf, 0);
			try (Transaction tx = beginTX()) {
				levels.remove(0).tDelete();
				tx.commit();
			}
			checkKeeper(owner, levels, leaf, 6);
		}
	}

	private void checkKeeper(Person person, List<Plants> levels, Plant leaf, int firstLevel)
			throws StorageException {
		for (int n = 0; n < levels.size(); n++) {
			assertEquals("Level " + n, n >= firstLevel, hasRole(person, role("Keeper"), levels.get(n)));
		}
		assertEquals(firstLevel < 6, hasRole(person, role("Keeper"), leaf));
		assertStoredAsRebuilt();
	}

	/**
	 * Objects inheriting a role from each other must not keep it after the object it came from lost it.
	 */
	public void testCyclicInheritance() throws StorageException {
		for (double share : new double[] { 0.0, 1.0 }) {
			updateManager().setChangeLimits(Integer.MAX_VALUE, share);
			Person owner = TestPerson.createPerson("owner" + _toDelete.size());
			Plants root;
			Plants a;
			Plants b;
			ZAreaInstance key;
			try (Transaction tx = beginTX()) {
				root = createPlants("cycleRoot");
				a = createPlants("cycleA");
				b = createPlants("cycleB");
				root.addPlant(a);
				a.addPlant(b);
				b.addPlant(a);
				key = createZAreaInstance("none", createZArea("z1"));
				BoundedRole.assignRole(key, owner, role("Owner"));
				tx.commit();
			}
			for (String name : list("cycleRoot", "none", "cycleB", "none")) {
				rename(key, name);
				boolean expected = !name.equals("none");
				assertEquals(name.equals("cycleRoot"), hasRole(owner, role("Keeper"), root));
				assertEquals(expected, hasRole(owner, role("Keeper"), a));
				assertEquals(expected, hasRole(owner, role("Keeper"), b));
				assertStoredAsRebuilt();
			}
		}
	}

	/**
	 * Two rules are computed completely in the same round, and the second one depends on the first one
	 * through a rule that is only updated in the next round.
	 *
	 * <p>
	 * The rule {@code Plants_Keeper} grants the role to the root, {@code Plant_Keeper} passes it on to the
	 * leaf, and {@code ZArea_Controller} derives a role from the role on the leaf.
	 * </p>
	 */
	public void testCompleteRuleDependingOnLaterRound() throws StorageException {
		for (double share : new double[] { 0.0, 1.0 }) {
			updateManager().setChangeLimits(Integer.MAX_VALUE, share);
			Person owner = TestPerson.createPerson("owner" + _toDelete.size());
			Plant leaf;
			ZArea area;
			ZAreaInstance key;
			try (Transaction tx = beginTX()) {
				leaf = addPlant(createPlants("controlRoot"), "oldLeaf");
				area = createZArea("oldLeaf");
				key = createZAreaInstance("none", createZArea("keyArea"));
				BoundedRole.assignRole(key, owner, role("Owner"));
				tx.commit();
			}
			assertStoredAsRebuilt();

			for (boolean granted : new boolean[] { true, false }) {
				logHandler().fetchRounds();
				String leafName = granted ? "newLeaf" : "oldLeaf";
				try (Transaction tx = beginTX()) {
					key.setName(granted ? "controlRoot" : "none");
					leaf.setName(leafName);
					area.setName(leafName);
					tx.commit();
				}
				Set<String> firstRound = logHandler().fetchRounds().get(0);
				assertTrue(firstRound.containsAll(set("Plants_Keeper", "ZArea_Controller")));
				assertFalse(firstRound.contains("Plant_Keeper"));

				assertEquals(granted, hasRole(owner, role("Keeper"), leaf));
				assertEquals(granted, hasRole(owner, role("Controller"), area));
				assertStoredAsRebuilt();
			}
		}
	}

	/**
	 * After any sequence of changes, the stored entries are the same as after a complete rebuild.
	 */
	public void testRandomChanges() throws StorageException {
		for (double share : new double[] { 0.0, ElementSecurityUpdateManager.MAX_CHANGED_SHARE, 1.0 }) {
			updateManager().setChangeLimits(Integer.MAX_VALUE, share);
			Random random = new Random(29647);
			List<String> names = list("n0", "n1", "n2", "n3", "n4");

			Person person = TestPerson.createPerson("person" + _toDelete.size());
			List<Plants> plants = new ArrayList<>();
			List<ZArea> areas = new ArrayList<>();
			List<ZAreaInstance> instances = new ArrayList<>();
			List<Assembly> assemblies = new ArrayList<>();
			List<Assignment> assignments = new ArrayList<>();
			try (Transaction tx = beginTX()) {
				for (String name : names) {
					plants.add(createPlants(name));
					areas.add(createZArea(name));
				}
				for (int n = 0; n < names.size(); n++) {
					instances.add(createZAreaInstance("none", areas.get(n)));
					assemblies.add(createAssembly("assembly" + n, instances.get(n), plants.get(n)));
					assignments.add(createAssignment("assignment" + n, plants.get(n), areas.get(n)));
				}
				tx.commit();
			}

			for (int step = 0; step < 60; step++) {
				try (Transaction tx = beginTX()) {
					for (int change = random.nextInt(3); change >= 0; change--) {
						Assignment assignment = any(random, assignments);
						ZAreaInstance instance = any(random, instances);
						switch (random.nextInt(9)) {
							case 0 -> assignment.setPlant(any(random, plants));
							case 1 -> assignment.setWriters(random.nextBoolean() ? set(person) : set());
							case 2 -> any(random, assemblies).setPlant(any(random, plants));
							case 3 -> instance.setTemplate(any(random, areas));
							case 4 -> instance.setName(random.nextBoolean() ? any(random, names) : "none");
							case 5 -> any(random, plants).setPlants(set(any(random, plants)));
							case 6 -> any(random, plants).setPlants(set());
							case 7 -> BoundedRole.assignRole(instance, person, role("Owner"));
							default -> BoundedRole.removeRoleAssignments(instance, role("Owner"));
						}
					}
					tx.commit();
				}
				assertStoredAsRebuilt();
			}
		}
	}

	/**
	 * Results kept while a thread updates the storage are neither used nor modified by other threads, which
	 * do not see the changes of the running transaction.
	 */
	public void testCacheModeOfOtherThread() throws InterruptedException {
		StorageAccessManager accessManager = accessManager();
		accessManager.beginCacheMode();
		try {
			accessManager.putResult("key", "value");
			inParallel(() -> {
				assertFalse(accessManager.isInCacheMode());
				assertNull(accessManager.getResult("key"));
				accessManager.beginCacheMode();
				accessManager.putResult("key", "other");
				accessManager.endCacheMode();
			}).check();
			assertTrue(accessManager.isInCacheMode());
			assertEquals("value", accessManager.getResult("key"));

			// Nothing computed before is reused.
			accessManager.beginCacheMode();
			assertNull(accessManager.getResult("key"));
			accessManager.endCacheMode();
			assertNull(accessManager.getResult("key"));
			assertTrue(accessManager.isInCacheMode());
		} finally {
			accessManager.endCacheMode();
		}
		assertFalse(accessManager.isInCacheMode());
	}

	private static <T> T any(Random random, List<T> values) {
		return values.get(random.nextInt(values.size()));
	}

	private void rename(ZAreaInstance instance, String name) {
		try (Transaction tx = beginTX()) {
			instance.setName(name);
			tx.commit();
		}
	}

	private static BoundedRole role(String name) {
		return BoundedRole.getRoleByName("TestScriptPathElement." + name);
	}

	private static StorageAccessManager accessManager() {
		return (StorageAccessManager) AccessManager.getInstance();
	}

	private static ElementSecurityUpdateManager updateManager() {
		return accessManager().getSecurityUpdateManager();
	}

	private static RecordingLogHandler logHandler() {
		return (RecordingLogHandler) updateManager().getLogHandler();
	}

	/**
	 * Checks that the incrementally updated storage has the same content as after a complete rebuild.
	 */
	private static void assertStoredAsRebuilt() throws StorageException {
		SecurityStorage storage = accessManager().getSecurityStorage();
		Set<StorageEntry> updated = toSet(storage.getEntries(null, null, null));
		assertTrue("Storage was not rebuilt.", storage.reload());
		assertEquals(toSet(storage.getEntries(null, null, null)), updated);
	}

	/**
	 * Tests {@link PathByExpression} where the expression is a simple navigation step.
	 */
	public void testSimpleChain() {
		PathByExpression path = newPathByExpression("assembly -> $assembly"
			+ ".get(`TestScriptPathElement:Assembly#area`)"
			+ ".get(`TestScriptPathElement:ZAreaInstance#template`)"
			+ ".referers(`TestScriptPathElement:Assignment#area`)");
		Plant plant1;
		Plant plant2;
		Assignment assign1;
		Assignment assign2;
		Assembly assembly1;
		Assembly assembly2;
		Assembly assembly3;
		try (Transaction tx = beginTX()) {
			plant1 = createPlant("plant1");
			plant2 = createPlant("plant2");
			ZArea z1 = createZArea("z1");
			ZArea z2 = createZArea("z2");

			assign1 = createAssignment("assignment1", plant1, z1);
			assign2 = createAssignment("assignment2", plant2, z2);

			assembly1 = createAssembly("assembly1", createZAreaInstance(assign1.getArea()), plant1);
			assembly2 = createAssembly("assembly2", createZAreaInstance(assign2.getArea()), plant2);
			assembly3 = createAssembly("assembly3", createZAreaInstance(assign1.getArea()), plant2);
			
			assertPathBase(set(assembly1, assembly3),
				path, assign1, TestScriptPathElementFactory.getAreaAssignmentAttr());
			assertPathBase(set(assembly2),
				path, assign2, TestScriptPathElementFactory.getAreaAssignmentAttr());
			assertPathBase(set(assembly1),
				path, assembly1.getArea(), TestScriptPathElementFactory.getTemplateZAreaInstanceAttr());

			tx.commit();
		}
	}

	/**
	 * Tests {@link PathByExpression#getSources(TLObject)}: inverse navigation through a simple
	 * chain without filters.
	 */
	public void testGetSources() {
		PathByExpression path = newPathByExpression("assembly -> $assembly"
			+ ".get(`TestScriptPathElement:Assembly#area`)"
			+ ".get(`TestScriptPathElement:ZAreaInstance#template`)"
			+ ".referers(`TestScriptPathElement:Assignment#area`)");
		try (Transaction tx = beginTX()) {
			Plant plant1 = createPlant("plant1");
			ZArea z1 = createZArea("z1");
			ZArea z2 = createZArea("z2");
			// Each assembly needs its own ZAreaInstance: the configured role rule uses
			// .singleElement() on Assembly#area referers and would fail otherwise.
			ZAreaInstance zai1a = createZAreaInstance(z1);
			ZAreaInstance zai1b = createZAreaInstance(z1);
			ZAreaInstance zai2 = createZAreaInstance(z2);
			Assignment assign1 = createAssignment("assign1", plant1, z1);
			Assignment assign2 = createAssignment("assign2", plant1, z2);
			Assembly assembly1 = createAssembly("assembly1", zai1a, plant1);
			Assembly assembly2 = createAssembly("assembly2", zai2, plant1);
			Assembly assembly3 = createAssembly("assembly3", zai1b, plant1);

			assertSources(set(assembly1, assembly3), path, assign1);
			assertSources(set(assembly2), path, assign2);

			tx.commit();
		}
	}

	/**
	 * Tests {@link PathByExpression#getPathBase} for a filter predicate that accesses an attribute
	 * of the filter element directly ({@code AccessStep} in the predicate chain) and compares it to
	 * an outer expression ({@code OuterSideStep} in the predicate chain).
	 */
	public void testFilterWithPredicateChain() {
		PathByExpression path = newPathByExpression("assembly -> $assembly"
			+ ".get(`TestScriptPathElement:Assembly#area`)"
			+ ".get(`TestScriptPathElement:ZAreaInstance#template`)"
			+ ".referers(`TestScriptPathElement:Assignment#area`)"
			+ ".filter(assign -> $assign.get(`TestScriptPathElement:Assignment#plant`)"
			+ " == $assembly.get(`TestScriptPathElement:Assembly#plant`))");
		try (Transaction tx = beginTX()) {
			Plant plant1 = createPlant("plant1");
			Plant plant2 = createPlant("plant2");
			ZArea z1 = createZArea("z1");
			ZArea z2 = createZArea("z2");
			ZAreaInstance zai1 = createZAreaInstance(z1);
			ZAreaInstance zai2 = createZAreaInstance(z2);
			Assignment assign1 = createAssignment("assign1", plant1, z1);
			Assignment assign2 = createAssignment("assign2", plant2, z2);
			Assembly assembly1 = createAssembly("assembly1", zai1, plant1);
			Assembly assembly2 = createAssembly("assembly2", zai2, plant2);

			// ReferersStep: when Assignment#area changes -> assemblies with area.template = z1
			assertPathBase(set(assembly1), path, assign1,
				TestScriptPathElementFactory.getAreaAssignmentAttr());
			// AccessStep: when ZAreaInstance#template changes -> assembly1
			assertPathBase(set(assembly1), path, zai1,
				TestScriptPathElementFactory.getTemplateZAreaInstanceAttr());
			// AccessStep in predicate chain: when Assignment#plant changes on assign1 -> assembly1
			assertPathBase(set(assembly1), path, assign1,
				TestScriptPathElementFactory.getPlantAssignmentAttr());
			// LetBindingStep at chain position 0: when Assembly#plant changes on assembly1
			// -> assembly1 is the outer lambda parameter, returned directly as base object
			assertPathBase(set(assembly1), path, assembly1,
				TestScriptPathElementFactory.getPlantAssemblyAttr());

			tx.commit();
		}
	}

	/**
	 * Tests {@link PathByExpression#getSources} and {@link PathByExpression#getPathBase} for a
	 * union whose one branch is rooted in a singleton constant ({@code ROOT1}).
	 *
	 * <ul>
	 * <li>When a destination object is in the singleton's collection, every base assembly could
	 * contribute it via the constant branch, so {@link PathByExpression#getSources} must return
	 * {@link BaseObjects#all()}.</li>
	 * <li>When the destination is not in the singleton's collection, only assemblies whose plant
	 * equals the destination contribute via the parameter branch.</li>
	 * <li>{@link PathByExpression#getPathBase} for {@code Plants#plants} on {@code ROOT1} must
	 * return {@link BaseObjects#all()}: ROOT1 is the anchor for that step in the constant chain.
	 * The same change on a different {@code Plants} object must yield an empty set.</li>
	 * </ul>
	 */
	public void testUnionWithSingleton() {
		PathByExpression path = newPathByExpression("assembly -> "
			+ "$assembly.get(`TestScriptPathElement:Assembly#plant`)"
			+ ".union(`TestScriptPathElement#ROOT1`.get(`TestScriptPathElement:Plants#plants`))");
		try (Transaction tx = beginTX()) {
			Plant plantInRoot1 = addPlant(_root1, "plantInRoot1");
			Plant plantNotInRoot1 = createPlant("plantNotInRoot1");
			Assembly assemblyA = createAssembly("assemblyA", createZAreaInstance(createZArea("z1")), plantNotInRoot1);
			Assembly assemblyB = createAssembly("assemblyB", createZAreaInstance(createZArea("z2")), plantInRoot1);

			// plantInRoot1 is reachable from any assembly via the constant branch -> all()
			assertTrue(path.getSources(plantInRoot1).isAll());
			// plantNotInRoot1 is only reachable from assemblyA via the parameter branch
			assertSources(set(assemblyA), path, plantNotInRoot1);

			// Plants#plants on ROOT1 is the anchor of the constant chain -> all()
			assertPathBaseIsAll(path, _root1, TestScriptPathElementFactory.getPlantsPlantsAttr());
			// Plants#plants on ROOT2 is not the anchor of ROOT1's chain -> empty (irrelevant)
			assertEquals(set(), getPathBase(path, _root2, TestScriptPathElementFactory.getPlantsPlantsAttr()));
			// Assembly#plant on assemblyA: parameter-branch AccessStep -> assemblyA itself
			assertPathBase(set(assemblyA), path, assemblyA,
				TestScriptPathElementFactory.getPlantAssemblyAttr());

			tx.commit();
		}
	}

	/**
	 * Tests {@link PathByExpression#getSources} and {@link PathByExpression#getPathBase} for a
	 * union whose two extra branches are each rooted in a different singleton ({@code ROOT1} and
	 * {@code ROOT2}).
	 *
	 * <p>
	 * Both singletons are tracked independently: a change to {@code Plants#plants} on either one
	 * triggers a full recompute ({@link BaseObjects#all()}), while the same change on an unrelated
	 * {@code Plants} object is correctly identified as irrelevant (empty set).
	 * </p>
	 */
	public void testUnionTwoSingletons() {
		PathByExpression path = newPathByExpression("assembly -> "
			+ "$assembly.get(`TestScriptPathElement:Assembly#plant`)"
			+ ".union(`TestScriptPathElement#ROOT1`.get(`TestScriptPathElement:Plants#plants`))"
			+ ".union(`TestScriptPathElement#ROOT2`.get(`TestScriptPathElement:Plants#plants`))");
		try (Transaction tx = beginTX()) {
			Plant plantInRoot1 = addPlant(_root1, "plantInRoot1");
			Plant plantInRoot2 = addPlant(_root2, "plantInRoot2");
			Plant plantInNeither = createPlant("plantInNeither");
			Assembly assemblyA = createAssembly("assemblyA", createZAreaInstance(createZArea("z1")), plantInNeither);

			// Both constant branches -> all() for plants in either singleton
			assertTrue(path.getSources(plantInRoot1).isAll());
			assertTrue(path.getSources(plantInRoot2).isAll());
			// plantInNeither only reachable via parameter branch -> {assemblyA}
			assertSources(set(assemblyA), path, plantInNeither);

			// ROOT1 is the anchor for the ROOT1 constant branch -> all()
			assertPathBaseIsAll(path, _root1, TestScriptPathElementFactory.getPlantsPlantsAttr());
			// ROOT2 is the anchor for the ROOT2 constant branch -> all()
			assertPathBaseIsAll(path, _root2, TestScriptPathElementFactory.getPlantsPlantsAttr());
			// Assembly#plant on assemblyA: only affects the parameter branch -> {assemblyA}
			assertPathBase(set(assemblyA), path, assemblyA,
				TestScriptPathElementFactory.getPlantAssemblyAttr());

			tx.commit();
		}
	}

	/**
	 * Tests {@link PathByExpression} for a bare constant expression that is not wrapped in a lambda
	 * -- a singleton literal such as {@code `TestScriptPathElement#ROOT1`}.
	 *
	 * <p>
	 * The value is independent of the base object. Even without a lambda parameter the expression is
	 * decomposed into a constant chain, so {@link PathByExpression#getSources} is precise: every base
	 * object reaches the singleton ({@link BaseObjects#all()}), but no base object reaches any other
	 * destination (empty set) -- instead of the "recompute all" fallback a non-decomposable
	 * expression would use. This matches the precision of a dedicated singleton path element.
	 * </p>
	 */
	public void testConstantSingletonExpression() {
		PathByExpression path = newPathByExpression("`TestScriptPathElement#ROOT1`");
		try (Transaction tx = beginTX()) {
			Plant other = createPlant("other");

			// The constant value is returned regardless of the base object.
			assertEquals(set(_root1), toSet(path.getValues(other)));

			// Every base object reaches the singleton...
			assertTrue(path.getSources(_root1).isAll());
			// ...but no base object reaches any other destination (precise, not "recompute all").
			assertSources(set(), path, other);

			// A constant expression references no attributes.
			assertTrue(path.getRelevantParts().isEmpty());

			tx.commit();
		}
	}

	/**
	 * Tests {@link PathByExpression#getPathBase} for a let-binding expression. When an attribute
	 * referenced in the binding expression changes, {@code getPathBase} must still compute the
	 * correct base objects via the {@code LetBindingStep}.
	 */
	public void testLetBinding() {
		PathByExpression path = newPathByExpression("a -> {"
			+ " zai = $a.get(`TestScriptPathElement:Assembly#area`);"
			+ " $zai.get(`TestScriptPathElement:ZAreaInstance#template`)"
			+ ".referers(`TestScriptPathElement:Assignment#area`)"
			+ "}");
		try (Transaction tx = beginTX()) {
			Plant plant1 = createPlant("plant1");
			ZArea z1 = createZArea("z1");
			ZAreaInstance zai1 = createZAreaInstance(z1);
			Assignment assign1 = createAssignment("assign1", plant1, z1);
			Assembly assembly1 = createAssembly("assembly1", zai1, plant1);

			// LetBindingStep: Assembly#area is in the binding expression -> tracked separately
			assertPathBase(set(assembly1), path, assembly1,
				TestScriptPathElementFactory.getAreaAssemblyAttr());
			// ZAreaInstance#template: in the body, reached via the substituted variable
			assertPathBase(set(assembly1), path, zai1,
				TestScriptPathElementFactory.getTemplateZAreaInstanceAttr());
			// Assignment#area: at the end of the chain
			assertPathBase(set(assembly1), path, assign1,
				TestScriptPathElementFactory.getAreaAssignmentAttr());

			tx.commit();
		}
	}

	/**
	 * Tests {@link PathByExpression#getSources} and {@link PathByExpression#getPathBase} for a
	 * {@code map()} expression. The {@code ForeachStep} must support both full inverse navigation
	 * ({@code getSources}) and pivot computation ({@code getPathBase}).
	 */
	public void testForeach() {
		PathByExpression path = newPathByExpression("area -> $area"
			+ ".referers(`TestScriptPathElement:ZAreaInstance#template`)"
			+ ".map(zai -> $zai.referers(`TestScriptPathElement:Assembly#area`))");
		try (Transaction tx = beginTX()) {
			Plant plant1 = createPlant("plant1");
			ZArea z1 = createZArea("z1");
			ZArea z2 = createZArea("z2");
			ZAreaInstance zai1 = createZAreaInstance(z1);
			ZAreaInstance zai2 = createZAreaInstance(z2);
			Assembly assembly1 = createAssembly("assembly1", zai1, plant1);
			Assembly assembly2 = createAssembly("assembly2", zai2, plant1);

			// getSources: navigate backwards assembly -> zai -> area
			assertSources(set(z1), path, assembly1);
			assertSources(set(z2), path, assembly2);

			// ReferersStep in ForeachStep inner chain: Assembly#area changes on assembly1 -> z1
			assertPathBase(set(z1), path, assembly1,
				TestScriptPathElementFactory.getAreaAssemblyAttr());
			// ReferersStep in outer chain: ZAreaInstance#template changes on zai1 -> z1
			assertPathBase(set(z1), path, zai1,
				TestScriptPathElementFactory.getTemplateZAreaInstanceAttr());

			tx.commit();
		}
	}

	/**
	 * Tests {@link PathByExpression#getSources} and {@link PathByExpression#getPathBase} for a
	 * {@code union} expression. Both branches always contribute to inverse navigation.
	 */
	public void testUnion() {
		PathByExpression path = newPathByExpression("assembly -> $assembly"
			+ ".get(`TestScriptPathElement:Assembly#area`)"
			+ ".get(`TestScriptPathElement:ZAreaInstance#template`)"
			+ ".referers(`TestScriptPathElement:Assignment#area`)"
			+ ".union($assembly"
			+ ".get(`TestScriptPathElement:Assembly#plant`)"
			+ ".referers(`TestScriptPathElement:Assignment#plant`))");
		try (Transaction tx = beginTX()) {
			Plant plant1 = createPlant("plant1");
			Plant plant2 = createPlant("plant2");
			ZArea z1 = createZArea("z1");
			ZArea z2 = createZArea("z2");
			ZAreaInstance zai1 = createZAreaInstance(z1);
			Assembly assembly1 = createAssembly("assembly1", zai1, plant1);
			Assignment assign1 = createAssignment("assign1", plant1, z1);  // both branches
			Assignment assign2 = createAssignment("assign2", plant2, z1);  // area branch only
			Assignment assign3 = createAssignment("assign3", plant1, z2);  // plant branch only

			assertSources(set(assembly1), path, assign1);
			assertSources(set(assembly1), path, assign2);
			assertSources(set(assembly1), path, assign3);

			assertPathBase(set(assembly1), path, assign1,
				TestScriptPathElementFactory.getAreaAssignmentAttr());
			assertPathBase(set(assembly1), path, assign1,
				TestScriptPathElementFactory.getPlantAssignmentAttr());
			assertPathBase(set(assembly1), path, zai1,
				TestScriptPathElementFactory.getTemplateZAreaInstanceAttr());
			assertPathBase(set(assembly1), path, assembly1,
				TestScriptPathElementFactory.getAreaAssemblyAttr());
			assertPathBase(set(assembly1), path, assembly1,
				TestScriptPathElementFactory.getPlantAssemblyAttr());

			tx.commit();
		}
	}

	/**
	 * Tests {@link PathByExpression#getSources} and {@link PathByExpression#getPathBase} for an
	 * {@code if/else} expression whose condition reads a model attribute.
	 *
	 * <p>
	 * {@link PathByExpression#getSources} is an over-approximation: results are collected from both
	 * branches regardless of which branch the condition selects at runtime. When a condition
	 * attribute changes, the condition expression is navigated backwards to identify precisely which
	 * base objects may have switched branches.
	 * </p>
	 */
	public void testIfElse() {
		// condition uses Assembly#area -> condParts contains that attribute.
		PathByExpression path = newPathByExpression("assembly ->"
			+ " $assembly.get(`TestScriptPathElement:Assembly#area`) != null"
			+ " ? $assembly.get(`TestScriptPathElement:Assembly#area`)"
			+ "   .get(`TestScriptPathElement:ZAreaInstance#template`)"
			+ "   .referers(`TestScriptPathElement:Assignment#area`)"
			+ " : $assembly.get(`TestScriptPathElement:Assembly#plant`)"
			+ "   .referers(`TestScriptPathElement:Assignment#plant`)");
		try (Transaction tx = beginTX()) {
			Plant plant1 = createPlant("plant1");
			Plant plant2 = createPlant("plant2");
			ZArea z1 = createZArea("z1");
			ZArea z2 = createZArea("z2");
			ZAreaInstance zai1 = createZAreaInstance(z1);
			Assembly assembly1 = createAssembly("assembly1", zai1, plant1);
			Assignment assignIf = createAssignment("assignIf", plant2, z1);     // matches if-branch
			Assignment assignElse = createAssignment("assignElse", plant1, z2); // matches else-branch

			// Both lead back to assembly1; assignElse is an over-approximation.
			assertSources(set(assembly1), path, assignIf);
			assertSources(set(assembly1), path, assignElse);

			// Condition part: backward navigation through the condition chain identifies assembly1
			// as the only affected base object (Assembly#area is read directly from the base).
			assertPathBase(set(assembly1), path, assembly1,
				TestScriptPathElementFactory.getAreaAssemblyAttr());

			// Parts in the if-branch.
			assertPathBase(set(assembly1), path, assignIf,
				TestScriptPathElementFactory.getAreaAssignmentAttr());
			assertPathBase(set(assembly1), path, zai1,
				TestScriptPathElementFactory.getTemplateZAreaInstanceAttr());

			// Parts in the else-branch: over-approximation since the condition is not evaluated
			// at runtime (it may reference variables not available during backward navigation).
			assertPathBase(set(assembly1), path, assignElse,
				TestScriptPathElementFactory.getPlantAssignmentAttr());
			assertPathBase(set(assembly1), path, assembly1,
				TestScriptPathElementFactory.getPlantAssemblyAttr());

			tx.commit();
		}
	}

	/**
	 * Tests an {@code if/else} expression whose else-branch is {@code all(...).filter(...)} with a
	 * filter predicate that references the outer lambda parameter.
	 *
	 * <p>
	 * The else-branch is represented by an {@code AllStep} and is fully analyzable:
	 * </p>
	 * <ul>
	 * <li>{@link PathByExpression#getSources} still returns {@link BaseObjects#all()} because
	 * {@code AllStep.applyInverse} returns {@code null} for destinations compatible with the
	 * enumerated type ({@code Assignment}).</li>
	 * <li>For {@code Assembly#plant} (the outer-variable attribute captured in
	 * {@code outerLetBindings}), {@link PathByExpression#getPathBase} returns the precise base
	 * object rather than {@link BaseObjects#all()}.</li>
	 * <li>For {@code Assignment#plant} (an attribute of the enumerated instances inside the
	 * filter), backward navigation yields a non-empty set of affected instances but not the
	 * corresponding base objects, so {@link BaseObjects#all()} is returned conservatively.</li>
	 * </ul>
	 */
	public void testIfElseWithAllStepElseBranch() {
		PathByExpression path = newPathByExpression("assembly ->"
			+ " $assembly.get(`TestScriptPathElement:Assembly#area`) != null"
			+ " ? $assembly.get(`TestScriptPathElement:Assembly#area`)"
			+ "   .get(`TestScriptPathElement:ZAreaInstance#template`)"
			+ "   .referers(`TestScriptPathElement:Assignment#area`)"
			+ " : all(`TestScriptPathElement:Assignment`)"
			+ "   .filter(x -> $x.get(`TestScriptPathElement:Assignment#plant`)"
			+ "               == $assembly.get(`TestScriptPathElement:Assembly#plant`))");
		try (Transaction tx = beginTX()) {
			Plant plant1 = createPlant("plant1");
			ZArea z1 = createZArea("z1");
			ZAreaInstance zai1 = createZAreaInstance(z1);
			Assembly assembly1 = createAssembly("assembly1", zai1, plant1);
			Assignment assignIf = createAssignment("assignIf", plant1, z1);

			// getSources falls back because AllStep.applyInverse returns null for Assignment
			// destinations (compatible with the enumerated type).
			assertTrue(path.getSources(assignIf).isAll());

			// Condition part: backward navigation through condChain gives the exact base object.
			assertPathBase(set(assembly1), path, assembly1,
				TestScriptPathElementFactory.getAreaAssemblyAttr());

			// Parts only in the if-branch: precise backward navigation.
			assertPathBase(set(assembly1), path, assignIf,
				TestScriptPathElementFactory.getAreaAssignmentAttr());
			assertPathBase(set(assembly1), path, zai1,
				TestScriptPathElementFactory.getTemplateZAreaInstanceAttr());

			// Assembly#plant is the outer-variable attribute (captured in outerLetBindings):
			// AllStep computes the precise pivot -> {assembly1}.
			assertPathBase(set(assembly1), path, assembly1,
				TestScriptPathElementFactory.getPlantAssemblyAttr());

			// Assignment#plant is an attribute of enumerated instances inside the filter (steps).
			// AllStep knows that assignIf is an affected instance but cannot determine which
			// base assemblies correspond -> conservative BaseObjects.all().
			assertPathBaseIsAll(path, assignIf, TestScriptPathElementFactory.getPlantAssignmentAttr());

			tx.commit();
		}
	}

	/**
	 * Tests a script-step expression without a lambda argument. Such an expression ignores the base
	 * object and always returns the same set. {@link PathByExpression#getSources} and
	 * {@link PathByExpression#getPathBase} must always return {@link BaseObjects#all()} because
	 * there is no base-object dependency to invert.
	 */
	public void testNoArgument() {
		// Expression has no lambda: returns all assignments whose plant is non-null,
		// ignoring the base object entirely.
		PathByExpression path = newPathByExpression(
			"all(`TestScriptPathElement:Assignment`)"
				+ ".filter(a -> $a.get(`TestScriptPathElement:Assignment#plant`) != null)");
		Plant plant1;
		ZArea z1;
		ZAreaInstance zai1;
		Assembly assembly1;
		Assignment assign1;
		Assignment assign2;
		try (Transaction tx = beginTX()) {
			plant1 = createPlant("plant1");
			z1 = createZArea("z1");
			zai1 = createZAreaInstance(z1);
			assembly1 = createAssembly("assembly1", zai1, plant1);
			assign1 = createAssignment("assign1", plant1, z1);
			assign2 = createAssignment("assign2", plant1, z1);
			tx.commit();
		}
		// all() only sees committed objects, so we query after the commit above.
		try (Transaction tx = beginTX()) {
			// getValues ignores the base -- both assignments match the filter.
			Collection<? extends TLObject> values = path.getValues(assembly1);
			assertTrue("getValues must include assign1", values.contains(assign1));
			assertTrue("getValues must include assign2", values.contains(assign2));
			// Result is the same regardless of the base argument.
			assertEquals(toSet(values), toSet(path.getValues(assign1)));

			// getSources has no lambda to invert -- must fall back to BaseObjects.all().
			assertTrue(path.getSources(assign1).isAll());

			// getPathBase has no base dependency -- must fall back to BaseObjects.all().
			assertPathBaseIsAll(path, assign1, TestScriptPathElementFactory.getAreaAssignmentAttr());

			tx.rollback();
		}
	}

	/**
	 * Tests that {@link PathByExpression#getPathBase} handles attribute overrides correctly.
	 *
	 * <p>
	 * When an expression uses {@code Named:name} (the base definition) and the access manager
	 * calls {@code getPathBase} with {@code Plants:name} (an override of {@code Named:name}), the
	 * {@code usesPart} check must still match via
	 * {@link TLStructuredTypePart#getDefinition()} comparison.
	 * </p>
	 *
	 * <p>
	 * In the test model, {@code Plants} overrides {@code Named:name} with {@code Plants:name}
	 * ({@code override="true"}). Without the fix, {@code Named:name.equals(Plants:name)} is
	 * {@code false}, so no step would match and {@code getPathBase} would fall back to
	 * {@link BaseObjects#all()}. With the fix, both resolve to the same definition and the
	 * correct pivot is returned.
	 * </p>
	 */
	public void testPartOverride() {
		// Expression reads Named:name from the input -- creates AccessStep(Named:name) in chain.
		PathByExpression path = newPathByExpression(
			"x -> $x.get(`TestScriptPathElement:Named#name`)");
		try (Transaction tx = beginTX()) {
			Plants plantsObj = factory().createPlants();

			// Plants:name is an override of Named:name (override="true" in TestScriptPathElement.model.xml).
			// getPathBase is called with Plants:name (the concrete override), but the expression
			// chain stores Named:name (the base definition). matchesPart must return true so that
			// plantsObj is identified as the base object rather than falling back to BaseObjects.all().
			assertPathBase(set(plantsObj), path, plantsObj,
				TestScriptPathElementFactory.getNamePlantsAttr());

			tx.commit();
		}
	}

	/**
	 * Tests {@link PathByExpression#getSources} for an expression rooted in
	 * {@code all(module:Type)}.
	 *
	 * <p>
	 * An object of the enumerated type can in principle be produced by the expression for any base
	 * object, so {@link PathByExpression#getSources} must return {@link BaseObjects#all()}. An
	 * object of a different type can never appear in the result, so the method must return an empty
	 * set.
	 * </p>
	 */
	public void testAllStepGetSources() {
		// Produces all Assignments whose plant equals the base Assembly's plant.
		PathByExpression path = newPathByExpression(
			"base -> all(`TestScriptPathElement:Assignment`)"
				+ ".filter(a -> $a.get(`TestScriptPathElement:Assignment#plant`)"
				+ " == $base.get(`TestScriptPathElement:Assembly#plant`))");
		try (Transaction tx = beginTX()) {
			Plant plant1 = createPlant("plant1");
			ZArea z1 = createZArea("z1");
			Assignment assign1 = createAssignment("assign1", plant1, z1);

			// assign1 is an Assignment (the enumerated type): any base assembly could produce it
			// via the filter, so getSources must return BaseObjects.all().
			assertTrue(path.getSources(assign1).isAll());

			// plant1 is a Plant, not an Assignment; it can never appear in the result of
			// all(Assignment).filter(...), so getSources must return an empty set.
			assertSources(set(), path, plant1);

			tx.commit();
		}
	}

	/**
	 * Tests the expression evaluated for a path: the filters are compiled only in an expression with
	 * side effects, and the root of the expression is not replaced.
	 */
	public void testEvaluatedExpression() throws IOException {
		String samePlant = "all(`TestScriptPathElement:Assignment`)"
			+ ".filter(a -> $a.get(`TestScriptPathElement:Assignment#plant`)"
			+ " == $base.get(`TestScriptPathElement:Assembly#plant`))";
		String other = "all(`TestScriptPathElement:Assignment`).filter(a -> $a != $base and $a.size() == 1)";

		assertEvaluated("(base -> filter(query(TABLE), (a -> isEqual($a.plant, $base.plant))))",
			"base -> " + samePlant);
		assertEvaluated("(base -> {log(\"info\", \"info\", \"used\"); "
			+ "query(TABLE, filter: (a -> isEqual($a.plant, $base.plant)), "
			+ "unrestricted: query(TABLE, filter: (a -> isEqual($a.plant, $base.plant)))); })",
			"base -> { log('info', 'used'); " + samePlant + " }");

		assertEvaluated("(base -> filter(query(TABLE), (a -> and(not(isEqual($a, $base)), isEqual(size($a), 1.0)))))",
			"base -> " + other);
		assertEvaluated("(base -> {log(\"info\", \"info\", \"used\"); "
			+ "filter(query(TABLE), (a -> isEqual(size($a), 1.0))); })",
			"base -> { log('info', 'used'); " + other + " }");

		assertEvaluated("all(TestScriptPathElement:Assignment)", "all(`TestScriptPathElement:Assignment`)");
		assertEvaluated("union(query(TABLE), query(TABLE))",
			"union(all(`TestScriptPathElement:Assignment`), all(`TestScriptPathElement:Assignment`))");
	}

	private void assertEvaluated(String expected, String script) throws IOException {
		StringBuilder tooltip = new StringBuilder();
		newPathByExpression(script).appendForTooltip(tooltip);
		String table = "filter(all(GenericObject), in(reference(context(), GenericObject.tType:name), {ID(#)}))"
			+ " : TestScriptPathElement:Assignment";
		assertEquals(TagUtil.encodeXML("expr: " + expected),
			tooltip.toString().replaceAll("ID\\(\\d+\\)", "ID(#)").replace(TagUtil.encodeXML(table), "TABLE"));
	}

	/**
	 * Tests that a side effect in the filter of a path happens once per object.
	 */
	public void testSideEffectInFilter() {
		try (Transaction tx = beginTX()) {
			Plant plant = createPlant("plant");
			ZArea area = createZArea("z1");
			createAssignment("assign1", plant, area);
			createAssignment("assign2", plant, area);
			tx.commit();
		}
		assertLoggedOncePerObject("$a.get(`TestScriptPathElement:Assignment#plant`) != null");
		assertLoggedOncePerObject("$a.size() == 1");
	}

	private void assertLoggedOncePerObject(String condition) {
		String marker = "visited: ";
		PathByExpression path = newPathByExpression("all(`TestScriptPathElement:Assignment`).filter(a -> {"
			+ "log('" + marker + "' + $a.get(`TestScriptPathElement:Assignment#name`)); " + condition + " })");

		CollectingLogListener log = new CollectingLogListener(Set.of(Level.INFO), true);
		try {
			assertEquals(2, path.getValues(null).size());
		} finally {
			log.deactivate();
		}
		List<String> visited = log.getLogEntries().stream()
			.map(LogEntry::getMessage)
			.filter(message -> message.contains(marker))
			.map(message -> message.substring(message.indexOf(marker) + marker.length()))
			.sorted()
			.toList();
		assertEquals(List.of("assign1", "assign2"), visited);
	}

	/**
	 * Tests that the filters of a path see the uncommitted attribute values of the objects in an open
	 * transaction.
	 */
	public void testValuesOfUncommittedChange() {
		PathByExpression samePlant = newPathByExpression(
			"base -> all(`TestScriptPathElement:Assignment`)"
				+ ".filter(a -> $a.get(`TestScriptPathElement:Assignment#plant`)"
				+ " == $base.get(`TestScriptPathElement:Assembly#plant`))");
		PathByExpression sameName = newPathByExpression(
			"all(`TestScriptPathElement:Assignment`)"
				+ ".filter(a -> $a.get(`TestScriptPathElement:Assignment#name`) == 'moved')");
		PathByExpression allAssignments = newPathByExpression("all(`TestScriptPathElement:Assignment`)");

		Plant plant1;
		Plant plant2;
		ZArea area;
		Assignment assign1;
		Assignment assign2;
		Assembly assembly;
		try (Transaction tx = beginTX()) {
			plant1 = createPlant("plant1");
			plant2 = createPlant("plant2");
			area = createZArea("z1");
			assign1 = createAssignment("assign1", plant1, area);
			assign2 = createAssignment("assign2", plant2, area);
			assembly = createAssembly("assembly", createZAreaInstance(area), plant2);
			tx.commit();
		}
		assertValues(set(assign2), samePlant, assembly);
		assertValues(set(), sameName, assembly);
		assertValues(set(assign1, assign2), allAssignments, assembly);

		try (Transaction tx = beginTX()) {
			assign1.setPlant(plant2);
			assign1.setName("moved");
			assign2.setPlant(plant1);
			// The database does not know the created object yet.
			createAssignment("moved", plant2, area);

			assertValues(set(assign1), samePlant, assembly);
			assertValues(set(assign1), sameName, assembly);
			assertValues(set(assign1, assign2), allAssignments, assembly);

			assembly.setPlant(plant1);
			assertValues(set(assign2), samePlant, assembly);

			tx.commit();
		}
		assertValues(set(assign2), samePlant, assembly);
	}

	private static void assertValues(Set<? extends TLObject> expected, PathByExpression path, TLObject base) {
		assertEquals(expected, toSet(path.getValues(base)));
	}

	/**
	 * Tests {@link PathByExpression#getPathBase} for an expression rooted in
	 * {@code all(module:Type)}.
	 *
	 * <p>
	 * Two cases are distinguished:
	 * </p>
	 * <ul>
	 * <li><b>Base-object side</b> ({@code outerLetBindings}): when an attribute of the outer
	 * lambda parameter changes, backward navigation through the captured outer-variable chain
	 * yields the precise base object.</li>
	 * <li><b>Enumerated-instance side</b> ({@code steps}): when an attribute of an enumerated
	 * instance changes, the corresponding base objects cannot be determined without evaluating the
	 * full expression, so {@link BaseObjects#all()} is returned conservatively.</li>
	 * </ul>
	 */
	public void testAllStepGetPathBase() {
		// Produces all Assignments whose plant equals the base Assembly's plant.
		PathByExpression path = newPathByExpression(
			"base -> all(`TestScriptPathElement:Assignment`)"
				+ ".filter(a -> $a.get(`TestScriptPathElement:Assignment#plant`)"
				+ " == $base.get(`TestScriptPathElement:Assembly#plant`))");
		try (Transaction tx = beginTX()) {
			Plant plant1 = createPlant("plant1");
			ZArea z1 = createZArea("z1");
			ZAreaInstance zai1 = createZAreaInstance(z1);
			Assembly assembly1 = createAssembly("assembly1", zai1, plant1);
			Assignment assign1 = createAssignment("assign1", plant1, z1);

			// Base-object side: Assembly#plant is referenced via the outer variable (base).
			// outerLetBindings captures AccessStep(Assembly#plant) -> pivot = {assembly1}.
			assertPathBase(set(assembly1), path, assembly1,
				TestScriptPathElementFactory.getPlantAssemblyAttr());

			// Enumerated-instance side: Assignment#plant is inside the all()-steps.
			// assign1 is an affected enumerated Assignment, but the corresponding base
			// assemblies cannot be determined -> BaseObjects.all().
			assertPathBaseIsAll(path, assign1, TestScriptPathElementFactory.getPlantAssignmentAttr());

			tx.commit();
		}
	}

	/**
	 * Tests the empty-set optimisation in {@link PathByExpression#getPathBase} for the
	 * enumerated-instance side of an {@code all(module:Type)} step.
	 *
	 * <p>
	 * The filter predicate uses a {@code referers} step: when the changed attribute value is
	 * {@code null} (i.e. a reference is being removed), backward navigation through the
	 * {@code ReferersStep} yields an empty set of enumerated instances. Because no enumerated
	 * instance is affected, no base object needs re-evaluation and an empty set is returned
	 * instead of {@link BaseObjects#all()}.
	 * </p>
	 *
	 * <p>
	 * When the new attribute value is non-{@code null} (a reference is being set), backward
	 * navigation yields a non-empty set, and {@link BaseObjects#all()} is returned conservatively.
	 * </p>
	 */
	public void testAllStepGetPathBaseEnumeratedSideEmpty() {
		// Produces all ZAreaInstances that are pointed to by the base Assembly via Assembly#area.
		// The filter reads: "zai whose referers via Assembly#area include the base object".
		PathByExpression path = newPathByExpression(
			"base -> all(`TestScriptPathElement:ZAreaInstance`)"
				+ ".filter(zai -> $zai"
				+ ".referers(`TestScriptPathElement:Assembly#area`)"
				+ ".containsElement($base))");
		try (Transaction tx = beginTX()) {
			Plant plant1 = createPlant("plant1");
			ZArea z1 = createZArea("z1");
			ZAreaInstance zai1 = createZAreaInstance(z1);
			Assembly assembly1 = createAssembly("assembly1", zai1, plant1);

			// Assembly#area is the enumerated-instance side (inside the filter via ReferersStep).
			// partValue = null simulates removing the reference: ReferersStep.pivot returns empty
			// -> no ZAreaInstance is affected -> optimisation fires -> empty result.
			BaseObjects<? extends Collection<?>> baseForNull =
				path.getPathBase(assembly1, TestScriptPathElementFactory.getAreaAssemblyAttr(), () -> null);
			assertFalse("Expected a concrete set, not BaseObjects.all(), when partValue is null",
				baseForNull.isAll());
			assertEquals(set(), toSet(baseForNull.get()));

			// partValue = zai1 (non-null): ReferersStep.pivot returns {zai1} -> non-empty
			// -> some ZAreaInstance is affected -> conservative BaseObjects.all().
			assertPathBaseIsAll(path, assembly1, TestScriptPathElementFactory.getAreaAssemblyAttr());

			tx.commit();
		}
	}

	/**
	 * Tests that a script-step expression navigating through a derived (computed) attribute is
	 * rejected as a configuration error at construction time.
	 */
	public void testDerivedAttributeIsConfigurationError() {
		try {
			newPathByExpression(
				"assembly -> $assembly.get(`TestScriptPathElement:Assembly#derivedAssignments`)");
			fail("Expected ConfigurationError for derived attribute in script-step expression.");
		} catch (ConfigurationError ex) {
			/* The ConfigurationError from context.error() is wrapped by the reflective instantiation
			 * framework (DefaultConfigConstructorScheme), so the outer getMessage() does not carry
			 * the original text. Walk the cause chain to verify our error was reported. */
			Throwable cause = ex;
			boolean foundDerived = false;
			while (cause != null) {
				String msg = cause.getMessage();
				if (msg != null && msg.contains("derived")) {
					foundDerived = true;
					break;
				}
				cause = cause.getCause();
			}
			assertTrue("Error message chain should mention 'derived'", foundDerived);
		}
	}

	private void assertSources(Set<? extends TLObject> expected, PathByExpression path, TLObject destination) {
		BaseObjects<? extends Collection<? extends TLObject>> sources = path.getSources(destination);
		assertFalse(sources.isAll());
		assertEquals(expected, toSet(sources.get()));
	}

	private void assertPathBase(Set<? extends TLObject> expected, PathByExpression path, TLObject element,
			TLStructuredTypePart part) {
		Collection<? extends TLObject> base = getPathBase(path, element, part);
		assertEquals(expected, base);
	}

	private void assertPathBaseIsAll(PathByExpression path, TLObject element, TLStructuredTypePart part) {
		BaseObjects<? extends Collection<? extends TLObject>> base =
			path.getPathBase(element, part, () -> element.tValue(part));
		assertTrue("Expected BaseObjects.all() for part " + part.getName() + " but got a concrete set",
			base.isAll());
	}

	private Collection<? extends TLObject> getPathBase(PathByExpression path, TLObject element,
			TLStructuredTypePart part) {
		BaseObjects<? extends Collection<? extends TLObject>> base =
			path.getPathBase(element, part, () -> element.tValue(part));
		assertFalse(base.isAll());
		return toSet(base.get());
	}

	private boolean hasRole(Person person, BoundRole role, TLObject object) {
		return filterAllowed(person, role, list(object)).contains(object);
	}

	private <T extends TLObject> Set<T> filterAllowed(Person person, BoundRole role, Collection<T> objects) {
		return filterAllowed(person, list(role), objects);
	}

	@SuppressWarnings({ "unchecked", "rawtypes" })
	private <T extends TLObject> Set<T> filterAllowed(Person person, Collection<? extends BoundRole> roles,
			Collection<T> objects) {
		return toSet(AccessManager.getInstance().getAllowedBusinessObjects(person, roles, (Collection) objects));
	}

	private Plant createPlant(String name) {
		Plant plant = factory().createPlant();
		plant.setName(name);
		return plant;
	}

	private Plants createPlants(String name) {
		Plants plants = factory().createPlants();
		plants.setName(name);
		return plants;
	}

	private Plant addPlant(Plants plants, String name) {
		Plant newPlant = createPlant(name);
		plants.addPlant(newPlant);
		return newPlant;
	}

	private ZArea createZArea(String name) {
		ZArea area = factory().createZArea();
		area.setName(name);
		return area;
	}

	private Assembly createAssembly(String name, ZAreaInstance area, Plant plant) {
		Assembly assembly = factory().createAssembly();
		assembly.setName(name);
		assembly.setArea(area);
		assembly.setPlant(plant);
		return assembly;
	}

	private ZAreaInstance createZAreaInstance(ZArea template) {
		return createZAreaInstance(template.getName(), template);
	}

	private ZAreaInstance createZAreaInstance(String name, ZArea template) {
		ZAreaInstance zAreaInstance = factory().createZAreaInstance();
		zAreaInstance.setName(name);
		zAreaInstance.setTemplate(template);
		return zAreaInstance;
	}

	private Assignment createAssignment(String name, Plant plant, ZArea area) {
		Assignment assignment = factory().createAssignment();
		assignment.setName(name);
		assignment.setArea(area);
		assignment.setPlant(plant);
		return assignment;
	}

	private PathByExpression newPathByExpression(String exprString) {
		try {
			Expr expr = ExprFormat.INSTANCE.getValue(PathByExpression.Config.EXPRESSION, exprString);
			PathByExpression.Config conf =
				(Config) TypedConfiguration.createConfigItemForImplementationClass(PathByExpression.class);
			conf.setExpression(expr);
			return TypedConfigUtil.createInstance(conf);
		} catch (ConfigurationException ex) {
			throw new ConfigurationError(ex);
		}
	}

	/**
	 * Creates a cumulated test.
	 */
	public static Test suite() {
		return KBSetup.getKBTest(TestScriptPathElement.class,
			ServiceTestSetup.createStarterFactoryForModules(
				AccessManager.Module.INSTANCE,
				TLSecurityDeviceManager.Module.INSTANCE,
				PersonManager.Module.INSTANCE));
	}

}

