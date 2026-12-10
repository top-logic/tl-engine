/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.bpe.execution.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.ThreadContextSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.base.services.InitialRolesManager;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.TLID;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.module.ModuleSystem;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.bpe.bpml.BPMLDefinitions;
import com.top_logic.bpe.bpml.model.Collaboration;
import com.top_logic.bpe.bpml.model.Lane;
import com.top_logic.bpe.bpml.model.ManualTask;
import com.top_logic.bpe.bpml.model.Node;
import com.top_logic.bpe.bpml.model.Process;
import com.top_logic.bpe.bpml.model.StartEvent;
import com.top_logic.bpe.execution.engine.ExecutionEngine;
import com.top_logic.bpe.execution.engine.GuiEngine;
import com.top_logic.bpe.execution.engine.ProcessExecutions;
import com.top_logic.bpe.execution.engine.StepRoleRuleContributor;
import com.top_logic.bpe.execution.model.ProcessExecution;
import com.top_logic.bpe.execution.model.Token;
import com.top_logic.contact.business.PersonContact;
import com.top_logic.element.boundsec.manager.StorageAccessManager;
import com.top_logic.element.boundsec.manager.rule.RoleProvider;
import com.top_logic.knowledge.security.SecurityStorage.StorageEntry;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.impl.TransientModelFactory;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.persistency.attribute.expr.ExprStorageMapping;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.BoundObject;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.tool.boundsec.wrap.Group;
import com.top_logic.util.TLContextManager;

/**
 * Test for the role rules of {@link StepRoleRuleContributor}: the actors of the active step of a
 * process execution hold the roles of the step on the execution.
 *
 * <p>
 * The fixture is a workflow with two lanes: the task <code>Write</code> in the lane
 * <code>Author</code>, whose actors are the members of a group, and the task <code>Review</code> in
 * the lane <code>Reviewer</code>, whose actor is computed by the actor function from the attribute
 * {@link #REVIEWER} of the process object. The actor function counts its evaluations per process
 * execution with {@link StepRoleTestFunctions}. The process object is of the type
 * <code>test.bpe.steproles:Case</code>, declared by the test configuration
 * <code>TestStepRoles-test.config.xml</code>.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestStepRoleRules extends BasicTestCase {

	static final String FIXTURE = "fixtures/step-roles.bpmn.xml";

	static final String MODULE = "test.bpe.steproles";

	static final String CASE = "Case";

	static final String REVIEWER = "reviewer";

	private static final String REVIEWER_CONTACT = "reviewerContact";

	static final String WRITER_ROLE = "testStepRoles.writer";

	static final String REVIEWER_ROLE = "testStepRoles.reviewer";

	private static final String APPROVER_ROLE = "testStepRoles.approver";

	private static final long TIMEOUT_SECONDS = 60;

	private static int _count;

	private Collaboration _workflow;

	private StartEvent _start;

	private ManualTask _write;

	private ManualTask _review;

	private Person _author;

	private Group _authors;

	private Person _reviewerA;

	private Person _reviewerB;

	private Person _other;

	private BoundedRole _writer;

	private BoundedRole _reviewer;

	private BoundedRole _approver;

	private final List<ProcessExecution> _executions = new ArrayList<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_count++;
		_author = createPerson("author");
		_reviewerA = createPerson("reviewerA");
		_reviewerB = createPerson("reviewerB");
		_other = createPerson("other");

		inTx(() -> {
			_writer = role(WRITER_ROLE);
			_reviewer = role(REVIEWER_ROLE);
			_approver = role(APPROVER_ROLE);
			return null;
		});

		BinaryData fixture = BinaryDataFactory.createBinaryData(TestStepRoleRules.class, FIXTURE);
		_workflow = inTx(() -> {
			Collaboration result = BPMLDefinitions.importCollaboration(fixture);
			result.setName("Step roles " + _count);

			_authors = Group.createGroup("testStepRoles.authors" + _count);
			_authors.addMember(_author);
			lane(result, "Lane_Author").addActorGroup(_authors);
			lane(result, "Lane_Reviewer").setActorRule(script("e -> $e.get(`" + reviewerPart() + "`)"
				+ ".filter(p -> testStepRolesCount($e))"));

			ManualTask write = (ManualTask) node(result, "Write");
			write.addActorRole(_writer);
			ManualTask review = (ManualTask) node(result, "Review");
			review.addActorRole(_reviewer);

			for (Process process : result.getProcesses()) {
				process.getParticipant().setModelType(caseType());
			}

			BPMLDefinitions.release(result);
			return result;
		});
		_start = (StartEvent) node(_workflow, "Start");
		_write = (ManualTask) node(_workflow, "Write");
		_review = (ManualTask) node(_workflow, "Review");

		refresh();
		StepRoleTestFunctions.reset();
	}

	@Override
	protected void tearDown() throws Exception {
		inTx(() -> {
			for (ProcessExecution execution : _executions) {
				execution.tDelete();
			}
			_workflow.tDelete();
			_authors.tDelete();
			return null;
		});
		_executions.clear();
		refresh();
		assertTrue("Rules of a deleted workflow remain.", stepRules().isEmpty());
		super.tearDown();
	}

	public void testActorOfActiveStepHoldsRole() {
		Token write = start(_reviewerA);
		ProcessExecution execution = write.getProcessExecution();

		assertTrue(hasRole(_author, execution, _writer));
		assertFalse(hasRole(_other, execution, _writer));
		assertFalse("Step not active.", hasRole(_reviewerA, execution, _reviewer));
		assertEntries(execution, Map.of(_writer, Set.of(_authors)));
	}

	public void testRolesFollowTheToken() {
		Token write = start(_reviewerA);
		ProcessExecution execution = write.getProcessExecution();

		Token review = finish(_author, write);
		assertEquals("Review", review.getNode().getName());

		assertFalse("Previous step is no longer active.", hasRole(_author, execution, _writer));
		assertTrue(hasRole(_reviewerA, execution, _reviewer));
		assertFalse(hasRole(_reviewerB, execution, _reviewer));
		assertFalse(hasRole(_author, execution, _reviewer));
		assertEntries(execution, Map.of(_reviewer, Set.of(_reviewerA.getRepresentativeGroup())));

		assertNull(finish(_reviewerA, review));
		assertFalse("Finished step.", hasRole(_reviewerA, execution, _reviewer));
		assertEntries(execution, Map.of());
	}

	public void testChangeOfActorRecomputesOnlyThatExecution() {
		ProcessExecution first = finish(_author, start(_reviewerA)).getProcessExecution();
		ProcessExecution second = finish(_author, start(_reviewerA)).getProcessExecution();
		assertTrue(hasRole(_reviewerA, first, _reviewer));
		assertTrue(hasRole(_reviewerA, second, _reviewer));

		StepRoleTestFunctions.reset();
		inTx(() -> {
			first.tUpdateByName(REVIEWER, _reviewerB);
			return null;
		});
		assertTrue("Changed execution not computed again.", StepRoleTestFunctions.counted(first) > 0);
		assertEquals("Unchanged execution computed again.", 0, StepRoleTestFunctions.counted(second));

		assertFalse(hasRole(_reviewerA, first, _reviewer));
		assertTrue(hasRole(_reviewerB, first, _reviewer));
		assertTrue(hasRole(_reviewerA, second, _reviewer));
		assertFalse(hasRole(_reviewerB, second, _reviewer));
	}

	public void testUnchangedWorkflowComputesNothing() {
		ProcessExecution execution = finish(_author, start(_reviewerA)).getProcessExecution();
		Map<String, Integer> numbers = stepRuleNumbers();
		assertEquals(2, numbers.size());

		StepRoleTestFunctions.reset();
		refresh();
		assertEquals("Unchanged rules computed again.", 0, StepRoleTestFunctions.counted(execution));
		assertEquals(numbers, stepRuleNumbers());

		// Changing an element that does not contribute to the rules keeps the rules, too.
		inTx(() -> {
			_review.setName("Review again");
			return null;
		});
		refresh();
		assertEquals(0, StepRoleTestFunctions.counted(execution));
		assertEquals(numbers, stepRuleNumbers());
	}

	public void testEditingStepRolesChangesRolesOfRunningExecutions() {
		ProcessExecution execution = finish(_author, start(_reviewerA)).getProcessExecution();
		Map<String, Integer> numbers = stepRuleNumbers();
		assertTrue(hasRole(_reviewerA, execution, _reviewer));
		assertFalse(hasRole(_reviewerA, execution, _approver));

		inTx(() -> {
			_review.addActorRole(_approver);
			return null;
		});
		// The commit of the change requests the reload of the rules.
		awaitTrue("Role added to the step not given.", () -> hasRole(_reviewerA, execution, _approver));
		assertTrue(hasRole(_reviewerA, execution, _reviewer));
		Map<String, Integer> extended = stepRuleNumbers();
		assertEquals(3, extended.size());
		assertTrue("Numbers of the unchanged rules changed.",
			extended.entrySet().containsAll(numbers.entrySet()));

		inTx(() -> {
			_review.removeActorRole(_reviewer);
			return null;
		});
		awaitTrue("Role removed from the step still given.", () -> !hasRole(_reviewerA, execution, _reviewer));
		assertTrue(hasRole(_reviewerA, execution, _approver));
		assertEntries(execution, Map.of(_approver, Set.of(_reviewerA.getRepresentativeGroup())));
	}

	public void testChangingActorGroupsOfLane() {
		ProcessExecution execution = start(_reviewerA).getProcessExecution();
		assertTrue(hasRole(_author, execution, _writer));

		Group others = inTx(() -> {
			Group result = Group.createGroup("testStepRoles.others" + _count);
			result.addMember(_other);
			Lane lane = _write.getLane();
			for (Group group : new ArrayList<>(lane.getActorGroups())) {
				lane.removeActorGroup(group);
			}
			lane.addActorGroup(result);
			return result;
		});
		try {
			awaitTrue("Actor of the changed group has no role.", () -> hasRole(_other, execution, _writer));
			assertFalse(hasRole(_author, execution, _writer));
		} finally {
			inTx(() -> {
				// The step gives roles, so its lane must keep actors.
				_write.getLane().addActorGroup(_authors);
				_write.getLane().removeActorGroup(others);
				others.tDelete();
				return null;
			});
		}
	}

	public void testExportAndImportOfStepRoles() {
		// The fixture has no diagram, the export writes none.
		assertTrue(StringServices.isEmpty(_workflow.getDiagram()));
		BinaryData exported = BPMLDefinitions.export(_workflow, true);
		Collaboration copy = inTx(() -> BPMLDefinitions.importCollaboration(exported));
		try {
			assertEquals(Set.of(_writer), ((ManualTask) node(copy, "Write")).getActorRoles());
			assertEquals(Set.of(_reviewer), ((ManualTask) node(copy, "Review")).getActorRoles());
		} finally {
			inTx(() -> {
				copy.tDelete();
				return null;
			});
		}
	}

	public void testContactIsNoActor() {
		PersonContact contact = PersonContact.getPersonContact(_reviewerA);
		assertNotNull(contact);
		inTx(() -> {
			_review.getLane().setActorRule(script("e -> $e.get(`" + MODULE + ":" + CASE + "#" + REVIEWER_CONTACT + "`)"));
			return null;
		});
		refresh();

		Token write = start(_reviewerA);
		ProcessExecution execution = write.getProcessExecution();
		inTx(() -> {
			execution.tUpdateByName(REVIEWER_CONTACT, contact);
			return null;
		});
		Token review = finish(_author, write);

		assertFalse("A contact makes nobody an actor.", GuiEngine.getInstance().isActor(_reviewerA, review));
		assertFalse("A contact gives no role.", hasRole(_reviewerA, execution, _reviewer));
	}

	private Token start(Person reviewer) {
		TLObject draft = TransientModelFactory.createTransientObject(caseType());
		draft.tUpdateByName(REVIEWER, reviewer);
		return as(_author, () -> {
			ProcessExecution execution = inTx(() -> ProcessExecutions.start(_start, draft, _author));
			_executions.add(execution);
			Token result = ProcessExecutions.startTask(execution);
			assertNotNull(result);
			return result;
		});
	}

	/**
	 * Finishes the given token as the given person.
	 *
	 * @return The open task of the execution afterwards, <code>null</code> if there is none.
	 */
	static Token finish(Person person, Token token) {
		ProcessExecution execution = token.getProcessExecution();
		as(person, () -> inTx(() -> ProcessExecutions.finish(token, null, null, person)));
		Set<? extends Token> open = execution.getUserRelevantTokens();
		assertTrue(open.size() <= 1);
		return open.isEmpty() ? null : open.iterator().next();
	}

	static boolean hasRole(Person person, ProcessExecution execution, BoundedRole role) {
		return accessManager().hasRole(person, (BoundObject) execution, Set.of(role));
	}

	/**
	 * Asserts the entries of the given execution in the security storage, by role the groups
	 * holding it, among the roles of the test.
	 */
	private void assertEntries(ProcessExecution execution, Map<BoundedRole, Set<Group>> expected) {
		Set<TLID> roles = Set.of(_writer.tIdLocal(), _reviewer.tIdLocal(), _approver.tIdLocal());
		Map<TLID, Set<TLID>> expectedEntries = new HashMap<>();
		for (Map.Entry<BoundedRole, Set<Group>> entry : expected.entrySet()) {
			Set<TLID> groups = new HashSet<>();
			for (Group group : entry.getValue()) {
				groups.add(group.tIdLocal());
			}
			expectedEntries.put(entry.getKey().tIdLocal(), groups);
		}
		Map<TLID, Set<TLID>> actual = new HashMap<>();
		inSystemContext(() -> {
			try {
				for (StorageEntry entry : accessManager().getSecurityStorage()
					.getEntries(null, List.of(((BoundObject) execution).getID()), null)) {
					if (roles.contains(entry.role())) {
						actual.computeIfAbsent(entry.role(), unused -> new HashSet<>()).add(entry.group());
					}
				}
			} catch (Exception ex) {
				throw new RuntimeException(ex);
			}
		});
		assertEquals(expectedEntries, actual);
	}

	/**
	 * The numbers of the rules of the {@link StepRoleRuleContributor} by rule identifier.
	 */
	private static Map<String, Integer> stepRuleNumbers() {
		Map<String, Integer> result = new HashMap<>();
		for (RoleProvider rule : stepRules()) {
			result.put(rule.getId(), accessManager().getPersitancyId(rule));
		}
		return result;
	}

	private static List<RoleProvider> stepRules() {
		List<RoleProvider> result = new ArrayList<>();
		Set<RoleProvider> seen = new HashSet<>();
		for (java.util.Collection<RoleProvider> rules : accessManager().getRules().values()) {
			for (RoleProvider rule : rules) {
				if (rule.getId().startsWith(StepRoleRuleContributor.RULE_ID_PREFIX) && seen.add(rule)) {
					result.add(rule);
				}
			}
		}
		return result;
	}

	static void refresh() {
		try {
			assertTrue(accessManager().refreshRoleRules().get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
		} catch (Exception ex) {
			throw new AssertionError(ex);
		}
	}

	/**
	 * Waits for a condition that becomes true when the access manager has loaded the rules in the
	 * background.
	 */
	private static void awaitTrue(String message, BooleanSupplier condition) {
		long deadline = System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(TIMEOUT_SECONDS);
		while (!condition.getAsBoolean()) {
			if (System.currentTimeMillis() > deadline) {
				fail(message);
			}
			try {
				Thread.sleep(50);
			} catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
				throw new AssertionError(ex);
			}
		}
	}

	/**
	 * The type of the process objects of the test workflows.
	 */
	static TLClass caseType() {
		return (TLClass) TLModelUtil.findType(MODULE + ":" + CASE);
	}

	private static String reviewerPart() {
		return MODULE + ":" + CASE + "#" + REVIEWER;
	}

	static SearchExpression script(String source) {
		return ExprStorageMapping.INSTANCE.getBusinessObject(source);
	}

	static BoundedRole role(String name) {
		BoundedRole result = BoundedRole.getRoleByName(name);
		if (result == null) {
			result = BoundedRole.createBoundedRole(name);
		}
		return result;
	}

	static Lane lane(Collaboration collaboration, String extId) {
		for (Process process : collaboration.getProcesses()) {
			for (Lane lane : process.getLanes()) {
				if (extId.equals(lane.getExtId())) {
					return lane;
				}
			}
		}
		throw new AssertionError("No lane '" + extId + "'.");
	}

	static Node node(Collaboration collaboration, String extId) {
		for (Process process : collaboration.getProcesses()) {
			for (Node node : process.getNodes()) {
				if (extId.equals(node.getExtId())) {
					return node;
				}
			}
		}
		throw new AssertionError("No node '" + extId + "'.");
	}

	static Person createPerson(String prefix) {
		String name = "testStepRoles." + prefix + _count;
		return inTx(() -> Person.create(PersistencyLayer.getKnowledgeBase(), name,
			PersonManager.getManager().getRoot().getAuthenticationDevice()));
	}

	static StorageAccessManager accessManager() {
		return (StorageAccessManager) AccessManager.getInstance();
	}

	private static void inSystemContext(Runnable job) {
		ThreadContext.inSystemContext(TestStepRoleRules.class, job::run);
	}

	static <T> T as(Person person, Supplier<T> operation) {
		return TLContextManager.inPersonContext(person, operation::get);
	}

	static <T> T inTx(Supplier<T> operation) {
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		try (Transaction tx = kb.beginTransaction()) {
			T result = operation.get();
			tx.commit();
			return result;
		}
	}

	public static Test suite() {
		return suite(TestStepRoleRules.class);
	}

	/**
	 * The setup of a test of the step roles: the services the engine, the role rules and the
	 * access checks need.
	 */
	static Test suite(Class<? extends TestCase> testClass) {
		Test test = new ThreadContextSetup(new TestSuite(testClass)) {
			@Override
			protected void doSetUp() throws Exception {
				// The rules of the access manager are loaded after all services have started.
				AccessManager.getInstance().reload();
			}

			@Override
			protected void doTearDown() throws Exception {
				// Nothing to do.
			}
		};
		return KBSetup.getSingleKBTest(ServiceTestSetup.createSetup(test,
			TypeIndex.Module.INSTANCE,
			PersonManager.Module.INSTANCE,
			InitialRolesManager.Module.INSTANCE,
			SecurityConfigurationService.Module.INSTANCE,
			ExecutionEngine.Module.INSTANCE,
			ModuleSystem.Module.INSTANCE));
	}

}
