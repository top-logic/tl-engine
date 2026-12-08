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

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;

import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.util.ResKey;
import com.top_logic.bpe.bpml.BPMLDefinitions;
import com.top_logic.bpe.bpml.model.Collaboration;
import com.top_logic.bpe.bpml.model.Lane;
import com.top_logic.bpe.bpml.model.TlBpeBpmlFactory;
import com.top_logic.bpe.execution.engine.I18NConstants;
import com.top_logic.bpe.execution.engine.StepRolesConstraint;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.TLConstraints;
import com.top_logic.model.annotate.util.ConstraintCheck;
import com.top_logic.model.search.persistency.attribute.expr.ExprStorageMapping;
import com.top_logic.util.error.TopLogicException;

/**
 * Test that a workflow whose step has {@link com.top_logic.bpe.bpml.model.ManualTask#getActorRoles()
 * actor roles} its actors cannot hold is refused by {@link StepRolesConstraint}, on import and on
 * edit.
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

	public void testDerivedActorRuleWithRolesRefusedOnImport() {
		assertRefused(I18NConstants.ERROR_STEP_ROLES_UNUSABLE_ACTOR_RULE__STEP_LANE_REASON.fill(null, null, null),
			() -> importWorkflow(actorRule(DERIVED_ACTOR_RULE), REVIEW_ROLES));
	}

	public void testDerivedActorRuleWithoutRolesAccepted() {
		delete(importWorkflow(actorRule(DERIVED_ACTOR_RULE), ""));
	}

	public void testValidActorRuleWithRolesAccepted() {
		Collaboration workflow = importWorkflow(actorRule(STORED_ACTOR_RULE), REVIEW_ROLES);
		try {
			inTx(() -> {
				BPMLDefinitions.release(workflow);
				return null;
			});
		} finally {
			delete(workflow);
		}
	}

	public void testLaneWithoutActorsRefused() {
		assertRefused(I18NConstants.ERROR_STEP_ROLES_WITHOUT_ACTORS__STEP_LANE.fill(null, null),
			() -> importWorkflow("", REVIEW_ROLES));
	}

	/**
	 * Changing the actor function of a lane to one the role rules cannot follow is refused, and
	 * the form of the workflow editor shows the message at the field.
	 */
	public void testEditingActorRuleRefused() {
		Collaboration workflow = importWorkflow(actorRule(STORED_ACTOR_RULE), REVIEW_ROLES);
		try {
			Lane lane = lane(workflow, "Lane_Reviewer");
			ResKey unusable = I18NConstants.ERROR_STEP_ROLES_UNUSABLE_ACTOR_RULE__STEP_LANE_REASON.fill(null, null, null);
			assertRefused(unusable, () -> inTx(() -> {
				lane.setActorRule(script(DERIVED_ACTOR_RULE));

				TLStructuredTypePart actorRule = TlBpeBpmlFactory.getActorRuleLaneSetAttr();
				ResKey message = constraint(actorRule).check(lane, actorRule);
				assertEquals(unusable.plain(), message.plain());
				return null;
			}));
			assertEquals(STORED_ACTOR_RULE, ExprStorageMapping.INSTANCE.getStorageObject(lane.getActorRule()));
		} finally {
			delete(workflow);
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

	/**
	 * Asserts that the given action fails with the message of the given template (a key filled
	 * with arbitrary arguments).
	 */
	private static void assertRefused(ResKey template, Runnable action) {
		try {
			action.run();
		} catch (RuntimeException ex) {
			for (Throwable current = ex; current != null; current = current.getCause()) {
				if (current instanceof TopLogicException denial && contains(denial.getErrorKey(), template)) {
					return;
				}
			}
			throw new AssertionError("Expected the message " + template.plain() + ", but got: " + ex, ex);
		}
		fail("Expected the workflow to be refused.");
	}

	/**
	 * Whether the given message is the message of the given template or names it as argument, as
	 * a commit refusal names the problem of a constraint.
	 */
	private static boolean contains(ResKey message, ResKey template) {
		if (message.plain().equals(template.plain())) {
			return true;
		}
		Object[] arguments = message.arguments();
		if (arguments != null) {
			for (Object argument : arguments) {
				if (argument instanceof ResKey key && contains(key, template)) {
					return true;
				}
			}
		}
		return false;
	}

	public static Test suite() {
		return TestStepRoleRules.suite(TestStepRolesConstraint.class);
	}

}
