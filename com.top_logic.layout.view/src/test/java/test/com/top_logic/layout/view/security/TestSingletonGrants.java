/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.security;

import java.util.List;
import java.util.Locale;

import junit.framework.Test;

import com.top_logic.base.services.InitialRolesManager;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.SubSessionContext;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKeyUtil;
import com.top_logic.element.boundsec.manager.coverage.SecurityCoverageAnalysis;
import com.top_logic.element.boundsec.manager.coverage.SecurityCoverageCheck;
import com.top_logic.element.boundsec.manager.coverage.TypeGrants;
import com.top_logic.element.boundsec.manager.coverage.TypeGrants.Cell;
import com.top_logic.element.boundsec.manager.coverage.TypeGrants.Row;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.view.admin.SecurityGrantFunctions;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.annotate.security.RoleConfig;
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
 * them: the operations declared for the root singleton with their descriptions, and the roles
 * granted them with theirs.
 */
@SuppressWarnings("javadoc")
public class TestSingletonGrants extends AbstractModelAccessTest {

	/** Role granted {@link FunctionOperations#EXTERNAL_COMMUNICATION} on the security root. */
	private static final String ROLE_COMMUNICATOR = MODULE + ".Finisher";

	/** Role without a grant on the security root. */
	private static final String ROLE_OTHER = MODULE + ".Viewer";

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

		assertEquals(Boolean.TRUE, SecurityGrantFunctions.granted(inputs(grants), communicator,
			operation(FunctionOperations.EXTERNAL_COMMUNICATION)));
		assertNull("The user must not discover the security root.",
			SecurityGrantFunctions.part(inputs(grants), communicator));
		becomeUser(_root);
		assertSame(root(), SecurityGrantFunctions.part(inputs(grants), communicator));
	}

	public void testSingletonRowsAreReadOnly() throws Exception {
		TypeGrants grants = rootGrants();
		Row communicator = new Row(null, root(), role(ROLE_COMMUNICATOR));
		BoundCommandGroup communication = operation(FunctionOperations.EXTERNAL_COMMUNICATION);

		assertFalse(grants.isEditable(communicator, communication));
		assertFalse(SecurityGrantFunctions.editable(inputs(grants), communicator, communication));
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
		assertNull(SecurityGrantFunctions.granted(inputs(grants), typeRow,
			operation(FunctionOperations.EXTERNAL_COMMUNICATION)));
	}

	public void testColumnTooltipOfSingletonOperationIsItsDescription() {
		TypeGrants grants = rootGrants();

		for (String id : List.of(FunctionOperations.ADMINISTRATION, FunctionOperations.EXTERNAL_COMMUNICATION)) {
			BoundCommandGroup operation = operation(id);
			assertTrue(id, grants.isSingletonOperation(operation));
			ResKey label = SecurityGrantFunctions.operationLabel(inputs(grants), operation);
			for (Locale locale : List.of(Locale.ENGLISH, Locale.GERMAN)) {
				Resources resources = Resources.getInstance(locale);
				String description = resources.getString(
					com.top_logic.tool.boundsec.simple.I18NConstants.COMMAND_GROUP_NAMES.key(id).tooltip());
				assertFalse(id, description.isEmpty());
				assertEquals("The tooltip tells what the operation allows, nothing else.", description,
					resources.getString(label.tooltip()));
			}
		}
	}

	public void testColumnTooltipOfTypeOperationListsItsUses() {
		TypeGrants grants = rootGrants();
		BoundCommandGroup read = SimpleBoundCommandGroup.READ;

		assertFalse(grants.isSingletonOperation(read));
		Resources resources = Resources.getInstance(Locale.ENGLISH);
		String tooltip = resources.getString(SecurityGrantFunctions.operationLabel(inputs(grants), read).tooltip());
		String description = resources.getString(
			com.top_logic.tool.boundsec.simple.I18NConstants.COMMAND_GROUP_NAMES.key(read.getID()).tooltip());
		assertTrue(tooltip, tooltip.startsWith(description));
	}

	public void testRoleTooltipIsDescriptionOfRole() {
		TypeGrants grants = rootGrants();
		BoundedRole communicator = role(ROLE_COMMUNICATOR);
		String description = Resources.getInstance().getString(declaredDescription(ROLE_COMMUNICATOR));

		assertFalse(description.isEmpty());
		assertEquals(description, communicator.getDescription());
		assertEquals(description, roleTooltip(grants, new Row(null, root(), communicator)));
		assertEquals(description, roleTooltip(grants, new Row(null, communicator)));
		assertNull("A role without a description that can be held has no tooltip.",
			roleTooltip(grants, new Row(null, root(), role(ROLE_OTHER))));
	}

	public void testDeclaredRoleHasDeclaredDescriptionInEveryLanguage() {
		TypeGrants grants = rootGrants();
		BoundedRole communicator = role(ROLE_COMMUNICATOR);
		ResKey declared = declaredDescription(ROLE_COMMUNICATOR);
		SubSessionContext session = ThreadContextManager.getSubSession();
		for (Locale locale : List.of(Locale.ENGLISH, Locale.GERMAN)) {
			String text = ResKeyUtil.getTranslation(declared, locale);
			assertFalse(locale.toString(), StringServices.isEmpty(text));
			assertEquals("The role holds the text of its declaration.", text,
				ResKeyUtil.getTranslation(communicator.getDescriptionKey(), locale));
			assertEquals(text, session.withLocale(locale, communicator::getDescription));
			assertEquals("The tooltip is in the language of the user.", text, session.withLocale(locale,
				() -> roleTooltip(grants, new Row(null, root(), communicator))));
		}
		assertFalse(ResKeyUtil.getTranslation(declared, Locale.ENGLISH)
			.equals(ResKeyUtil.getTranslation(declared, Locale.GERMAN)));
	}

	public void testEnteredRoleDescriptionReplacesDeclaredOne() {
		BoundedRole communicator = role(ROLE_COMMUNICATOR);
		String english = "Entered by an administrator.";
		String german = "Von einem Administrator eingegeben.";
		SubSessionContext session = ThreadContextManager.getSubSession();

		Transaction tx = communicator.tKnowledgeBase().beginTransaction();
		try {
			communicator
				.setDescription(ResKey.builder().add(Locale.ENGLISH, english).add(Locale.GERMAN, german).build());
			assertEquals(english, session.withLocale(Locale.ENGLISH, communicator::getDescription));
			assertEquals(german, session.withLocale(Locale.GERMAN, communicator::getDescription));

			communicator.setDescription(null);
			assertNull(communicator.getDescriptionKey());
			assertEquals("", communicator.getDescription());
		} finally {
			tx.rollback();
		}
	}

	private static ResKey declaredDescription(String roleName) {
		for (RoleConfig declaration : InitialRolesManager.getInstance().getConfig().getRoles()) {
			if (roleName.equals(declaration.getName())) {
				return declaration.getDescription();
			}
		}
		throw new AssertionError("No declaration of the role '" + roleName + "'.");
	}

	/** Without a selected type, the page has no grants and reads none of them. */
	public void testNoSelectedType() {
		assertNull(grants(null));
		InputValues none = inputs(null);
		assertNull(SecurityGrantFunctions.info(none));
		assertFalse(SecurityGrantFunctions.hasOwn(none));
		assertEquals(List.of(), SecurityGrantFunctions.rows(none));
		assertEquals(List.of(), SecurityGrantFunctions.operations(none));
	}

	public void testTypeWithoutSingletonRightsIsUnchanged() {
		TLClass project = (TLClass) TLModelUtil.findType(MODULE + ":" + PROJECT);
		TypeGrants grants = grants(project);

		assertTrue(grants.getSingletons().isEmpty());
		assertTrue(grants.getRows().stream().allMatch(row -> row.singleton() == null));
		assertFalse(grants.getOperations().contains(operation(FunctionOperations.ADMINISTRATION)));
	}

	private static TypeGrants rootGrants() {
		return grants((TLClass) root().tType());
	}

	private static TypeGrants grants(TLClass type) {
		return SecurityGrantFunctions.of(InputValues.of(List.of(SecurityGrantFunctions.SELECTED_TYPE), type));
	}

	private static InputValues inputs(TypeGrants grants) {
		return InputValues.of(List.of(SecurityGrantFunctions.GRANTS), grants);
	}

	private static String roleTooltip(TypeGrants grants, Row row) {
		return SecurityGrantFunctions.roleTooltip(inputs(grants), row, row.role());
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
