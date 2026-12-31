/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.admin;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.element.boundsec.manager.coverage.CoverageFinding;
import com.top_logic.element.boundsec.manager.coverage.TypeCoverage;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.model.TLClass;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.tool.boundsec.wrap.BoundedRole;

/**
 * Tests that the roles named by the views of the access control are ordered in the language of the
 * user.
 */
public class TestRoleOrder extends AbstractModelAccessTest {

	private static final List<String> NAMES = List.of("apfel", "Arzt", "Ärzte", "Zoo");

	private static final String TEXT = String.join(", ", NAMES);

	/** The roles named by the effective access and by the coverage table. */
	public void testRolesInLanguage() {
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			// Not committed, the roles exist for this test only.
			Set<BoundedRole> roles = new LinkedHashSet<>();
			for (String name : List.of("Zoo", "Ärzte", "apfel", "Arzt")) {
				roles.add(BoundedRole.createBoundedRole(name));
			}
			TLClass type = (TLClass) _project.tType();

			assertEquals(TEXT, EffectiveAccessFunctions.roles(roles));
			assertEquals(TEXT, SecurityCoverageTable.roleNames(
				CoverageFinding.deadGrant(type, SimpleBoundCommandGroup.WRITE, roles)));
			assertEquals(NAMES, SecurityCoverageTable.readRoles(
				new TypeCoverage(type, null, null, null, List.of(), roles, List.of(), List.of(), List.of()))
				.stream().map(BoundedRole::getName).toList());
		}
	}

	/** The test suite with the model and the access rights. */
	public static Test suite() {
		return suite(TestRoleOrder.class);
	}

}
