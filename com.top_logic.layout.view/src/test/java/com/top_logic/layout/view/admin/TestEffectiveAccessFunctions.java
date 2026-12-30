/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.admin;

import java.util.List;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.element.boundsec.manager.explain.AccessExplanation;
import com.top_logic.element.boundsec.manager.explain.OperationDecision;
import com.top_logic.element.boundsec.manager.explain.RoleAssignment;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.annotate.ui.ValueColor;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.tool.boundsec.wrap.BoundedRole;

/**
 * Test of {@link EffectiveAccessFunctions}: what the tables of the page list for an account.
 */
@SuppressWarnings("javadoc")
public class TestEffectiveAccessFunctions extends AbstractModelAccessTest {

	@Override
	protected Person initialUser() {
		return _root;
	}

	/** With a selected class, only the roles held on its instances are listed. */
	public void testAssignmentsOfSelectedType() {
		List<RoleAssignment> all = assignments(_outsider, null);
		assertTrue(objects(all).toString(), objects(all).containsAll(List.of(_otherProject, _otherCategory)));

		List<RoleAssignment> onProjects = assignments(_outsider, type(PROJECT));
		assertTrue(objects(onProjects).contains(_otherProject));
		for (TLObject object : objects(onProjects)) {
			assertTrue(object.toString(), TLModelUtil.isCompatibleInstance(type(PROJECT), object));
		}
		assertTrue(onProjects.size() < all.size());
	}

	public void testNoAccount() {
		assertEquals(List.of(), assignments(null, type(PROJECT)));
	}

	/** An object the user must not discover is neither shown nor listed for its type. */
	public void testUndiscoverableObject() {
		RoleAssignment hidden =
			new RoleAssignment(BoundedRole.getRoleByName(ROLE_READER), _hiddenCategory, null, null, null);
		assertSame(_hiddenCategory, EffectiveAccessFunctions.object(InputValues.NONE, hidden));

		becomeUser(_responsible);
		assertNull(EffectiveAccessFunctions.object(InputValues.NONE, hidden));
		List<RoleAssignment> visible = assignments(_outsider, type(CATEGORY));
		assertFalse("The category of another account is not discoverable.",
			visible.stream().anyMatch(assignment -> assignment.object() == _otherCategory));
	}

	/** Only the row of an operation the account may not perform is marked. */
	public void testDecisionRole() {
		assertNull(EffectiveAccessFunctions.decisionRole(InputValues.NONE, decision(true)));
		assertEquals(ValueColor.ERROR.getExternalName(),
			EffectiveAccessFunctions.decisionRole(InputValues.NONE, decision(false)));
	}

	/** The explanation is computed for the account and the object together only. */
	public void testExplain() {
		AccessExplanation explanation = explain(_responsible, _project);
		assertNotNull(explanation);
		InputValues inputs = InputValues.of(List.of(EffectiveAccessFunctions.EXPLANATION), explanation);
		assertEquals(explanation.operations(), EffectiveAccessFunctions.operations(inputs));
		assertFalse(EffectiveAccessFunctions.roleRows(inputs).isEmpty());

		assertNull(explain(_responsible, null));
		assertNull(explain(null, _project));
		InputValues none = InputValues.of(List.of(EffectiveAccessFunctions.EXPLANATION), (Object) null);
		assertEquals(List.of(), EffectiveAccessFunctions.operations(none));
		assertEquals(List.of(), EffectiveAccessFunctions.roleRows(none));
	}

	private static AccessExplanation explain(Person account, TLObject object) {
		return EffectiveAccessFunctions.explain(InputValues
			.of(List.of(EffectiveAccessFunctions.ACCOUNT, EffectiveAccessFunctions.OBJECT), account, object));
	}

	private static List<RoleAssignment> assignments(Person account, TLClass type) {
		return EffectiveAccessFunctions.assignments(InputValues
			.of(List.of(EffectiveAccessFunctions.ACCOUNT, EffectiveAccessFunctions.SELECTED_TYPE), account, type));
	}

	private static List<TLObject> objects(List<RoleAssignment> assignments) {
		return assignments.stream().map(RoleAssignment::object).toList();
	}

	private static OperationDecision decision(boolean allowed) {
		return new OperationDecision(SimpleBoundCommandGroup.READ, SimpleBoundCommandGroup.READ, List.of(), allowed,
			Set.of(), Set.of(), Set.of(), false);
	}

	/** The suite of tests. */
	public static Test suite() {
		return suiteWith(TestEffectiveAccessFunctions.class, TypeIndex.Module.INSTANCE, SearchBuilder.Module.INSTANCE);
	}

}
