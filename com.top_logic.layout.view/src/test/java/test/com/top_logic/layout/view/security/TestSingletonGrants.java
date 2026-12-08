/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.security;

import java.util.List;
import java.util.Locale;

import junit.framework.Test;

import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.boundsec.manager.coverage.SecurityCoverageAnalysis;
import com.top_logic.element.boundsec.manager.coverage.SecurityCoverageCheck;
import com.top_logic.element.boundsec.manager.coverage.TypeGrants;
import com.top_logic.element.boundsec.manager.coverage.TypeGrants.Cell;
import com.top_logic.element.boundsec.manager.coverage.TypeGrants.Row;
import com.top_logic.layout.view.admin.SecurityGrantFunctions;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.search.expr.config.operations.FunctionOperations;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.tool.boundsec.simple.CommandGroupRegistry;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.util.Resources;

/**
 * Test of the grants of the type of the security root as {@link SecurityGrantFunctions} present
 * them: the operations declared for the root singleton, the roles granted them, and the TL-Script
 * functions requiring them.
 */
@SuppressWarnings("javadoc")
public class TestSingletonGrants extends AbstractModelAccessTest {

	/** Role granted {@link FunctionOperations#EXTERNAL_COMMUNICATION} on the security root. */
	private static final String ROLE_COMMUNICATOR = MODULE + ".Finisher";

	/** Role without a grant on the security root. */
	private static final String ROLE_OTHER = MODULE + ".Viewer";

	/** A function requiring {@link FunctionOperations#ADMINISTRATION}, alone in its family. */
	private static final String ADMINISTRATION_FUNCTION = "TL-Script changeLog()";

	/** The family of the functions requiring {@link FunctionOperations#ADMINISTRATION} named <code>configVariable...</code>. */
	private static final String ADMINISTRATION_FAMILY = "TL-Script config… (";

	public void testSingletonOperationsAreColumns() {
		TypeGrants grants = rootGrants();

		assertTrue(grants.getSingletons().contains(root()));
		List<String> operations = grants.getOperations().stream().map(BoundCommandGroup::getID).toList();
		assertTrue(operations.toString(), operations.contains(FunctionOperations.ADMINISTRATION));
		assertTrue(operations.toString(), operations.contains(FunctionOperations.EXTERNAL_COMMUNICATION));
		assertTrue("The built-in operations come first: " + operations,
			operations.indexOf(SimpleBoundCommandGroup.READ.getID()) < operations
				.indexOf(FunctionOperations.ADMINISTRATION));
	}

	public void testSingletonRowsShowGrantsInEffect() throws Exception {
		TypeGrants grants = rootGrants();
		Row communicator = new Row(null, root(), role(ROLE_COMMUNICATOR));

		assertTrue("A role granted an operation on the singleton gets a row.",
			grants.getRows().contains(communicator));
		Cell granted = grants.getCell(communicator, operation(FunctionOperations.EXTERNAL_COMMUNICATION));
		assertTrue(granted.applies());
		assertTrue(granted.granted());
		assertFalse(grants.getCell(communicator, operation(FunctionOperations.ADMINISTRATION)).granted());
		assertFalse(grants.getCell(new Row(null, root(), role(ROLE_OTHER)),
			operation(FunctionOperations.EXTERNAL_COMMUNICATION)).granted());

		assertEquals(Boolean.TRUE, SecurityGrantFunctions.granted(grants, communicator,
			operation(FunctionOperations.EXTERNAL_COMMUNICATION)));
		assertSame(root(), SecurityGrantFunctions.part(grants, communicator));
	}

	public void testSingletonRowsAreReadOnly() throws Exception {
		TypeGrants grants = rootGrants();
		Row communicator = new Row(null, root(), role(ROLE_COMMUNICATOR));
		BoundCommandGroup communication = operation(FunctionOperations.EXTERNAL_COMMUNICATION);

		assertFalse(grants.isEditable(communicator, communication));
		assertFalse(SecurityGrantFunctions.editable(grants, communicator, communication));
		try {
			grants.setGranted(communicator, communication, false);
			fail("The grant on a singleton must not be changed.");
		} catch (IllegalArgumentException ex) {
			// Expected.
		}
		assertTrue(grants.getCell(communicator, communication).granted());
	}

	public void testSingletonOperationDoesNotApplyToTypeRow() throws Exception {
		TypeGrants grants = rootGrants();
		Row typeRow = new Row(null, role(ROLE_COMMUNICATOR));

		assertFalse("An operation declared for the singleton cannot be granted on the type.",
			grants.getCell(typeRow, operation(FunctionOperations.EXTERNAL_COMMUNICATION)).applies());
		assertNull(SecurityGrantFunctions.granted(grants, typeRow,
			operation(FunctionOperations.EXTERNAL_COMMUNICATION)));
	}

	public void testColumnTooltipListsFunctions() {
		TypeGrants grants = rootGrants();

		ResKey label = SecurityGrantFunctions.operationLabel(grants, operation(FunctionOperations.ADMINISTRATION));
		String tooltip = Resources.getInstance(Locale.ENGLISH).getString(label.tooltip());

		assertTrue(tooltip, tooltip.contains(ADMINISTRATION_FUNCTION));
		assertTrue("Functions sharing the first word of their name are told as a family: " + tooltip,
			tooltip.contains(ADMINISTRATION_FAMILY));
		assertTrue(tooltip, tooltip.contains("security root"));
	}

	public void testTypeWithoutSingletonRightsIsUnchanged() {
		TLClass project = (TLClass) TLModelUtil.findType(MODULE + ":" + PROJECT);
		TypeGrants grants = SecurityGrantFunctions.of(project);

		assertTrue(grants.getSingletons().isEmpty());
		assertTrue(grants.getRows().stream().allMatch(row -> row.singleton() == null));
		assertFalse(grants.getOperations().contains(operation(FunctionOperations.ADMINISTRATION)));
	}

	private static TypeGrants rootGrants() {
		return SecurityGrantFunctions.of((TLClass) root().tType());
	}

	private static TLObject root() {
		return SecurityCoverageAnalysis.getSecurityRoot();
	}

	private static BoundedRole role(String name) {
		BoundedRole role = BoundedRole.getRoleByName(name);
		assertNotNull(name, role);
		return role;
	}

	private static BoundCommandGroup operation(String id) {
		return CommandGroupRegistry.resolve(id);
	}

	/** Return the suite of tests to perform. */
	public static Test suite() {
		return suiteWith(TestSingletonGrants.class, TypeIndex.Module.INSTANCE, CommandCliqueService.Module.INSTANCE,
			SearchBuilder.Module.INSTANCE, SecurityCoverageCheck.Module.INSTANCE);
	}

}
