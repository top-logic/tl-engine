/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.demo;

import static com.top_logic.ai.core.security.report.ToolAccessReportFunctions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import junit.framework.Test;

import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.core.security.RoleAccessPolicy.Dimension;
import com.top_logic.ai.core.agent.TopLogicSecurityContext;
import com.top_logic.ai.core.security.report.AccessNote;
import com.top_logic.ai.core.security.report.AccessSubject;
import com.top_logic.ai.core.security.report.AdminToolDescriptions;
import com.top_logic.ai.core.security.report.CapabilityRisk;
import com.top_logic.ai.core.security.report.EffectiveAccessReport;
import com.top_logic.ai.core.security.report.EffectiveAccessRow;
import com.top_logic.ai.core.security.report.EffectiveAccessRow.Capability;
import com.top_logic.ai.core.security.report.EffectiveAccessRow.RunSection;
import com.top_logic.ai.core.security.report.EffectiveAccessRow.ToolRow;
import com.top_logic.ai.core.security.report.I18NConstants;
import com.top_logic.ai.core.security.report.RunMode;
import com.top_logic.ai.core.security.report.ToolAccessPage;
import com.top_logic.ai.core.security.report.ToolAccessReportFunctions;
import com.top_logic.ai.core.security.report.ToolAccessState;
import com.top_logic.ai.core.security.report.ToolCatalogEntry;
import com.top_logic.ai.core.security.report.ToolReachability;
import com.top_logic.ai.mcp.server.upload.FileUploadTool;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.ai.tool.api.registry.ToolRegistryService;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.model.search.expr.config.operations.FunctionOperations;
import com.top_logic.util.Resources;
import com.top_logic.util.TLCollator;

/**
 * The reports on the tool access policy an administrator reads: the tool catalog and the effective rights
 * of the personas, as the {@link ToolAccessReportFunctions} hand them to a view.
 *
 * @see SecDemoEffectiveAccessTest
 */
public class SecDemoAccessReportTest extends SecDemoPersonaTest {

	private static final String PARTNER = "projectPartner";

	/**
	 * Every registered tool and every tool of an endpoint is listed, the ones nobody classified first
	 * and the others by their group.
	 */
	public void testCatalogOrder() {
		List<ToolCatalogEntry> rows = catalog();
		ToolRegistryService registry = ToolRegistryService.getInstance();
		assertEquals(registry.getTools().size() + registry.getEndpointTools().size(), rows.size());

		assertTrue("The unclassified tool needs an administrator, so it comes first.", toolUnclassified(rows.get(0)));
		String lastGroup = "";
		for (ToolCatalogEntry row : rows) {
			String group = row.group() == null ? "" : row.group();
			assertTrue(group + " after " + lastGroup, lastGroup.compareTo(group) <= 0);
			lastGroup = group;
		}
	}

	/**
	 * What the catalog says about a tool several roles reach, one nobody reaches, and one without a group.
	 */
	public void testCatalogRows() {
		ToolCatalogEntry read = entry(MODEL_READ_TOOL);
		assertEquals(Set.of(PARTNER, "ticketReader"), read.reachingRoles());
		assertEquals(PARTNER + ", ticketReader", toolReachableFor(read));
		assertTrue(toolGroup(read), toolGroup(read).contains(ToolGroups.MODEL_READ));
		assertEquals(string(I18NConstants.GROUP_SOURCE_DECLARED), toolGroupSource(read));
		assertFalse(toolDescription(read).isEmpty());
		assertNull("Reading the model is nothing special.", riskLabel(toolRisk(read)));
		assertFalse(toolUnclassified(read));

		ToolCatalogEntry configured = entry(CLASSIFIED_WRITE_SCRIPT_TOOL);
		assertEquals(ToolGroups.DATA_WRITE, configured.group());
		assertEquals(string(I18NConstants.GROUP_SOURCE_CONFIGURED), toolGroupSource(configured));

		ToolCatalogEntry authoring = entry(AGENT_AUTHORING_TOOL);
		assertEquals(ToolReachability.NOBODY, authoring.reachability());
		assertEquals(string(I18NConstants.REACHABLE_NOBODY), toolReachableFor(authoring));
		assertEquals(CapabilityRisk.PRIVILEGED, toolRisk(authoring));
		assertTrue(riskNeedsCare(toolRisk(authoring)));

		ToolCatalogEntry unclassified = entry(UNCLASSIFIED_SCRIPT_TOOL);
		assertTrue(toolUnclassified(unclassified));
		assertEquals(string(I18NConstants.GROUP_NONE), toolGroup(unclassified));
		assertEquals(string(I18NConstants.GROUP_SOURCE_NONE), toolGroupSource(unclassified));
		assertEquals(string(I18NConstants.REACHABLE_NOBODY), toolReachableFor(unclassified));
	}

	/**
	 * The catalog explains the tool of the MCP endpoint, which no agent of the application has, so it is
	 * not among the rights of an agent.
	 */
	public void testToolOfAnEndpoint() {
		ToolCatalogEntry upload = entry(FileUploadTool.PREPARE_UPLOAD);
		assertEquals(ToolGroups.DATA_WRITE, upload.group());
		assertEquals(string(I18NConstants.GROUP_SOURCE_DECLARED), toolGroupSource(upload));
		assertEquals(Set.of(PARTNER), upload.reachingRoles());
		assertEquals(AdminToolDescriptions.description(FileUploadTool.PREPARE_UPLOAD), toolDescription(upload));

		Capability write = capability(report(ofAccount(ANNA), RunMode.INTERACTIVE), ToolGroups.DATA_WRITE);
		assertFalse(children(write).stream()
			.anyMatch(row -> FileUploadTool.PREPARE_UPLOAD.equals(rowLabel(row))));
	}

	/**
	 * An attended run of an account: the sections, then the capability groups with their tools, then the
	 * tools without a group.
	 */
	public void testAccountInteractive() {
		EffectiveAccessReport report = report(ofAccount(ANNA), RunMode.INTERACTIVE);
		Set<String> held = AiToolAccessService.heldRoleNames(account(ANNA));
		assertTrue(held.contains(PARTNER));
		assertEquals(held, report.roleNames());
		String names = held.stream().sorted(new TLCollator()).collect(Collectors.joining(", "));
		assertEquals(string(I18NConstants.HELD_ROLES__ROLES.fill(names)), heldRoles(report));

		List<EffectiveAccessRow> rows = rows(report);
		assertEquals(Dimension.AGENT, ((RunSection) rows.get(0)).dimension());
		assertEquals(Dimension.MODEL, ((RunSection) rows.get(1)).dimension());
		assertEquals(Dimension.MCP_SERVER, ((RunSection) rows.get(2)).dimension());
		for (EffectiveAccessRow section : rows.subList(0, 3)) {
			assertNull("A heading has no verdict of its own.", rowVerdict(section));
			assertNull(rowAllowed(section));
			assertEquals(children(section).size(), rowCount(section).intValue());
			assertEquals(((RunSection) section).allowedCount(),
				children(section).stream().filter(EffectiveAccessRow::allowed).count());
		}

		Capability write = capability(report, ToolGroups.DATA_WRITE);
		assertEquals(Boolean.TRUE, rowAllowed(write));
		assertEquals(string(I18NConstants.VERDICT_ALLOWED), rowVerdict(write));
		assertEquals(string(I18NConstants.RULE_ROLE_GRANT__ROLE.fill(PARTNER)), rowProvenance(write));
		assertEquals(children(write).size(), rowCount(write).intValue());
		assertTrue(children(write).stream().anyMatch(row -> CLASSIFIED_WRITE_SCRIPT_TOOL.equals(rowLabel(row))));

		Capability script = capability(report, ToolGroups.SCRIPT);
		assertTrue(riskNeedsCare(rowRisk(script)));
		assertTrue("The price of changing data with a script is no row of its own: " + rowProvenance(script),
			rowProvenance(script).endsWith(string(I18NConstants.SCRIPT_COMMIT_ALLOWED)));

		EffectiveAccessRow last = rows.get(rows.size() - 1);
		assertTrue(last instanceof ToolRow);
		assertEquals(UNCLASSIFIED_SCRIPT_TOOL, rowLabel(last));
		assertEquals(Boolean.FALSE, rowAllowed(last));
		assertEquals(string(I18NConstants.RULE_UNCLASSIFIED), rowProvenance(last));
		assertNull("A single tool has nothing to count.", rowCount(last));

		assertFalse("The background note belongs to the other mode.",
			messages(report).contains(I18NConstants.BACKGROUND_MODE_NOTE));
	}

	/**
	 * An unattended run is capped, and the row names the grant that the limit overrode.
	 */
	public void testAccountInBackgroundNamesTheOverriddenRule() {
		EffectiveAccessReport report = report(ofAccount(ANNA), RunMode.BACKGROUND);

		Capability write = capability(report, ToolGroups.DATA_WRITE);
		assertEquals(Boolean.FALSE, rowAllowed(write));
		String overridden = string(I18NConstants.CAPPED_ALTHOUGH_GRANTED__SUBJECT
			.fill(string(I18NConstants.SUBJECT_ROLE__ROLE.fill(PARTNER))));
		assertEquals(string(I18NConstants.RULE_BACKGROUND_CEILING) + ". " + overridden, rowProvenance(write));

		assertTrue(messages(report).contains(I18NConstants.BACKGROUND_MODE_NOTE));
	}

	/**
	 * A role without an account reaches what its entry of the policy grants.
	 */
	public void testRole() {
		AccessSubject reader = AccessSubject.ofRole("ticketReader");
		assertTrue(subjects().contains(reader));
		assertEquals(string(I18NConstants.SUBJECT_ROLE_OPTION__ROLE.fill("ticketReader")), subjectLabel(reader));

		EffectiveAccessReport report = report(reader, null);
		assertEquals(Set.of("ticketReader"), report.roleNames());
		assertEquals(Boolean.TRUE, rowAllowed(capability(report, ToolGroups.DATA_READ)));
		assertEquals(Boolean.FALSE, rowAllowed(capability(report, ToolGroups.DATA_WRITE)));
		assertFalse(notes(report).isEmpty());
		assertEquals(reader, AccessSubject.ofRole("ticketReader"));
	}

	/**
	 * The report on an administrator warns that it says nothing about the policy.
	 */
	public void testAdministratorIsMarked() {
		Person administrator = anyAdministrator();
		EffectiveAccessReport report = report(AccessSubject.ofAccount(administrator), RunMode.INTERACTIVE);

		AccessNote first = notes(report).get(0);
		assertTrue(noteWarning(first));
		assertEquals(string(I18NConstants.ADMIN_BANNER__ACCOUNT.fill(administrator.getName())), noteText(first));
		assertFalse("How to read the rows is no warning.", noteWarning(notes(report).get(1)));
		assertEquals(string(I18NConstants.ALLOWED_ALTHOUGH_POLICY__RULE.fill(string(I18NConstants.RULE_UNCLASSIFIED))),
			rowProvenance(rows(report).get(rows(report).size() - 1))
				.substring((string(I18NConstants.RULE_ADMIN_BYPASS) + ". ").length()));
	}

	/**
	 * An account nobody gave a role holds the capabilities every account holds, and no other.
	 */
	public void testAccountWithoutRoles() {
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		Transaction tx = kb.beginTransaction(ResKey.text("Account without roles"));
		try {
			Person account = Person.create(kb, "withoutRoles", null);
			EffectiveAccessReport report = report(AccessSubject.ofAccount(account), RunMode.INTERACTIVE);

			assertEquals(Set.of(), report.roleNames());
			assertEquals(string(I18NConstants.HELD_ROLES_NONE), heldRoles(report));
			for (EffectiveAccessRow row : rows(report)) {
				if (row instanceof Capability capability) {
					assertEquals(capability.group(), capability.risk() == CapabilityRisk.IMPLICIT, row.allowed());
				}
			}
		} finally {
			tx.rollback();
		}
	}

	/**
	 * The accounts are offered before the roles, each in the order of their names.
	 */
	public void testSubjects() {
		List<AccessSubject> subjects = subjects();
		List<String> accounts = new ArrayList<>();
		List<String> roles = new ArrayList<>();
		for (AccessSubject subject : subjects) {
			if (subject.account() != null) {
				assertTrue("An account after a role: " + subjectLabel(subject), roles.isEmpty());
				accounts.add(subject.account().getName());
			} else {
				roles.add(subject.role());
			}
		}
		assertEquals(accounts.stream().sorted(String.CASE_INSENSITIVE_ORDER).toList(), accounts);
		assertTrue(accounts.containsAll(List.of(ANNA, BEN, CARA, DORA)));
		assertEquals(AiToolAccessService.policy().getToolAccess().keySet().stream().sorted().toList(), roles);
	}

	/** A view without a selection, or before its state is known, shows nothing. */
	public void testWithoutInput() {
		assertNull(report(null, RunMode.INTERACTIVE));
		assertEquals(List.of(), rows(null));
		assertEquals(List.of(), notes(null));
		assertNull(heldRoles(null));
		InputValues noState = InputValues.of(List.of(ToolAccessPage.STATE), (Object) null);
		assertFalse(ToolAccessPage.stopped(noState));
		assertFalse(ToolAccessPage.pending(noState));
		InputValues inputs = InputValues.of(List.of(ToolAccessPage.STATE), ToolAccessState.current());
		assertFalse(ToolAccessPage.stopped(inputs));
		assertFalse("Nobody changed the policy since the start of the service.", ToolAccessPage.pending(inputs));

		ToolAccessState stopped = new ToolAccessState(ToolAccessState.current().saved(), null);
		assertTrue(ToolAccessPage.stopped(InputValues.of(List.of(ToolAccessPage.STATE), stopped)));
	}

	/**
	 * Only an administrator may ask who may call which tool.
	 */
	public void testRefusedWithoutAdministration() {
		String catalogSize = ToolAccessReportFunctions.PREFIX + "Catalog().size()";
		String expected = String.valueOf(catalog().size());

		String refused = queryAs(ANNA, catalogSize);
		assertFalse("The catalog must not be told to anna: " + refused, refused.contains(expected));
		assertTrue("The missing right is the reason: " + refused,
			refused.contains(ToolAccessReportFunctions.PREFIX + "Catalog")
				&& refused.contains(FunctionOperations.ADMINISTRATION));

		Person administrator = anyAdministrator();
		actAs(administrator);
		String answer = query(TopLogicSecurityContext.forRun(administrator, false), catalogSize);
		assertTrue(answer, answer.contains(expected));
	}

	private AccessSubject ofAccount(String login) {
		return AccessSubject.ofAccount(account(login));
	}

	private static List<ResKey> messages(EffectiveAccessReport report) {
		return notes(report).stream().map(AccessNote::message).toList();
	}

	private static Capability capability(EffectiveAccessReport report, String group) {
		for (EffectiveAccessRow row : rows(report)) {
			if (row instanceof Capability capability && capability.group().equals(group)) {
				return capability;
			}
		}
		throw new AssertionError("No row for " + group);
	}

	private static ToolCatalogEntry entry(String qualifiedName) {
		for (ToolCatalogEntry row : catalog()) {
			if (toolName(row).equals(qualifiedName)) {
				return row;
			}
		}
		throw new AssertionError("Not in the catalog: " + qualifiedName);
	}

	private static String string(ResKey key) {
		return Resources.getInstance().getString(key);
	}

	/**
	 * Creates the test suite.
	 */
	public static Test suite() {
		return suite(SecDemoAccessReportTest.class);
	}

}
