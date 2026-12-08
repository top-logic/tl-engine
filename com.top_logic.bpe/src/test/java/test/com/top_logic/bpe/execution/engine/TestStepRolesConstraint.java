/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.bpe.execution.engine;

import static test.com.top_logic.bpe.execution.engine.TestStepRoleRules.*;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collection;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;

import com.top_logic.basic.IdentifierUtil;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.util.ResKey;
import com.top_logic.bpe.bpml.BPMLDefinitions;
import com.top_logic.bpe.bpml.model.Collaboration;
import com.top_logic.bpe.bpml.model.Lane;
import com.top_logic.bpe.bpml.model.Node;
import com.top_logic.bpe.bpml.model.TlBpeBpmlFactory;
import com.top_logic.bpe.execution.engine.I18NConstants;
import com.top_logic.bpe.execution.engine.StepRoleRuleContributor;
import com.top_logic.bpe.execution.engine.StepRolesConstraint;
import com.top_logic.element.boundsec.manager.rule.config.RoleRuleConfig;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.TLConstraints;
import com.top_logic.model.annotate.util.ConstraintCheck;
import com.top_logic.model.annotate.util.ConstraintCheck.ConstraintType;
import com.top_logic.model.search.persistency.attribute.expr.ExprStorageMapping;

/**
 * Test that a workflow whose step has {@link com.top_logic.bpe.bpml.model.ManualTask#getActorRoles()
 * actor roles} its actors cannot hold is reported by {@link StepRolesConstraint} as a warning,
 * stored nevertheless and left without role rules.
 *
 * <p>
 * The workflow is the fixture of {@link TestStepRoleRules}; the tests add an actor function to the
 * lane <code>Reviewer</code> and roles to its task <code>Review</code>.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestStepRolesConstraint extends BasicTestCase {

	private static final String DERIVED_ACTOR_RULE = "e -> $e.get(`tl.bpe.execution:ProcessExecution#createdBy`)";

	private static final String STORED_ACTOR_RULE = "e -> $e.get(`" + MODULE + ":" + CASE + "#" + REVIEWER + "`)";

	private static final String REVIEW_ROLES = "<tl:actorRoles><role name=\"" + REVIEWER_ROLE + "\"/></tl:actorRoles>";

	private static int _count;

	public void testDerivedActorRuleWithRolesReported() {
		Collaboration workflow = importWorkflow(actorRule(DERIVED_ACTOR_RULE), REVIEW_ROLES);
		try {
			assertReported(I18NConstants.ERROR_STEP_ROLES_UNUSABLE_ACTOR_RULE__STEP_LANE_REASON.fill(null, null, null),
				workflow);
			assertNoRules(workflow);
		} finally {
			delete(workflow);
		}
	}

	public void testDerivedActorRuleWithoutRolesAccepted() {
		Collaboration workflow = importWorkflow(actorRule(DERIVED_ACTOR_RULE), "");
		try {
			assertNotReported(workflow);
		} finally {
			delete(workflow);
		}
	}

	public void testValidActorRuleWithRolesAccepted() {
		Collaboration workflow = importWorkflow(actorRule(STORED_ACTOR_RULE), REVIEW_ROLES);
		try {
			assertNotReported(workflow);
			inTx(() -> {
				BPMLDefinitions.release(workflow);
				return null;
			});
		} finally {
			delete(workflow);
		}
	}

	public void testLaneWithoutActorsReported() {
		Collaboration workflow = importWorkflow("", REVIEW_ROLES);
		try {
			assertReported(I18NConstants.ERROR_STEP_ROLES_WITHOUT_ACTORS__STEP_LANE.fill(null, null), workflow);
			assertNoRules(workflow);
		} finally {
			delete(workflow);
		}
	}

	/**
	 * A workflow with a problem can be stored and corrected afterwards: the check only warns.
	 */
	public void testProblemIsStoredAndCorrected() {
		Collaboration workflow = importWorkflow(actorRule(STORED_ACTOR_RULE), REVIEW_ROLES);
		try {
			Lane lane = lane(workflow, "Lane_Reviewer");
			inTx(() -> {
				lane.setActorRule(script(DERIVED_ACTOR_RULE));
				return null;
			});
			assertEquals(DERIVED_ACTOR_RULE, ExprStorageMapping.INSTANCE.getStorageObject(lane.getActorRule()));
			assertReported(I18NConstants.ERROR_STEP_ROLES_UNUSABLE_ACTOR_RULE__STEP_LANE_REASON.fill(null, null, null),
				workflow);

			inTx(() -> {
				lane.setActorRule(script(STORED_ACTOR_RULE));
				return null;
			});
			assertNotReported(workflow);
		} finally {
			delete(workflow);
		}
	}

	/**
	 * Asserts that the check at the actor function of the reviewer lane warns with the message of
	 * the given template (a key filled with arbitrary arguments).
	 */
	private static void assertReported(ResKey template, Collaboration workflow) {
		TLStructuredTypePart actorRule = TlBpeBpmlFactory.getActorRuleLaneSetAttr();
		ConstraintCheck check = constraint(actorRule);
		assertEquals(ConstraintType.WARNING, check.type());
		ResKey message = check.check(lane(workflow, "Lane_Reviewer"), actorRule);
		assertNotNull("Expected the message " + template.plain() + ".", message);
		assertEquals(template.plain(), message.plain());
	}

	private static void assertNotReported(Collaboration workflow) {
		TLStructuredTypePart actorRule = TlBpeBpmlFactory.getActorRuleLaneSetAttr();
		assertNull(constraint(actorRule).check(lane(workflow, "Lane_Reviewer"), actorRule));
	}

	/**
	 * Asserts that the steps of the given workflow contribute no role rule.
	 */
	private static void assertNoRules(Collaboration workflow) {
		Lane lane = lane(workflow, "Lane_Reviewer");
		Collection<? extends RoleRuleConfig> rules =
			new StepRoleRuleContributor(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, null)
				.getRoleRules();
		for (Node node : lane.getNodes()) {
			String prefix = StepRoleRuleContributor.RULE_ID_PREFIX + IdentifierUtil.toExternalForm(node.tIdLocal())
				+ ":";
			for (RoleRuleConfig rule : rules) {
				assertFalse("Unexpected rule " + rule.getId(), rule.getId().startsWith(prefix));
			}
		}
	}

	private static ConstraintCheck constraint(TLStructuredTypePart part) {
		TLConstraints annotation = part.getAnnotation(TLConstraints.class);
		assertNotNull(annotation);
		return SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY
			.getInstance(annotation.getConstraints().get(0));
	}

	private static String actorRule(String rule) {
		return "<tl:actorRule><![CDATA[" + rule + "]]></tl:actorRule>";
	}

	/**
	 * Imports the fixture with the given extensions of the lane <code>Reviewer</code> and the task
	 * <code>Review</code>.
	 */
	private static Collaboration importWorkflow(String laneExtensions, String reviewExtensions) {
		String source = fixture()
			.replace("<bpmn:definitions ",
				"<bpmn:definitions xmlns:tl=\"http://www.top-logic.com/ns/BPMN/extensions/7.0\" ")
			.replace("<bpmn:flowNodeRef>End</bpmn:flowNodeRef>",
				"<bpmn:flowNodeRef>End</bpmn:flowNodeRef><bpmn:extensionElements>" + laneExtensions
					+ "</bpmn:extensionElements>")
			.replace("<bpmn:outgoing>Flow_Review_End</bpmn:outgoing>",
				"<bpmn:outgoing>Flow_Review_End</bpmn:outgoing><bpmn:extensionElements>" + reviewExtensions
					+ "</bpmn:extensionElements>");
		int count = ++_count;
		return inTx(() -> {
			Collaboration result = BPMLDefinitions.importCollaboration(
				BinaryDataFactory.createBinaryData(source.getBytes(StandardCharsets.UTF_8), "text/xml",
					"workflow.bpmn.xml"));
			result.setName("Step roles constraint " + count);
			return result;
		});
	}

	private static String fixture() {
		try (InputStream in = TestStepRoleRules.class.getResourceAsStream(FIXTURE)) {
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		} catch (IOException ex) {
			throw new AssertionError(ex);
		}
	}

	private static void delete(Collaboration workflow) {
		inTx(() -> {
			workflow.tDelete();
			return null;
		});
	}

	public static Test suite() {
		return TestStepRoleRules.suite(TestStepRolesConstraint.class);
	}

}
