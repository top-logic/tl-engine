/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.security;

import java.util.Collections;
import java.util.List;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.agent.TopLogicAgentDefinitions;
import com.top_logic.ai.core.security.RoleToolAccess.Decision;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;

/**
 * Tests what the delivered configuration grants all users of an application that configures nothing,
 * and how an application changes it.
 *
 * <p>
 * The delivered {@code <all-users>} is an entry like that of any other configuration file: what an
 * application writes adds to it, and only {@code config:override} or {@code config:operation="remove"}
 * takes something back.
 * </p>
 *
 * <p>
 * What this deliberately does <b>not</b> assert is that a default {@code data.read} discloses nothing.
 * The data tools render every {@code TLObject} through {@code ReadFilter}, but a cardinality a script
 * reduced to a number and a label reached through string coercion are outside any output-boundary
 * filter and bounded by the secured evaluation of the script instead; that is asserted where it
 * belongs, in {@code TestReadFilter} and {@code SecDemoReadFilterTest}.
 * </p>
 */
public class TestDefaultBaseline extends TestCase {

	private static final String POLICY = "policy";

	/** The delivered configuration, without starting the service that applies it. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.withThreadContext(new TestSuite(TestDefaultBaseline.class)));
	}

	/**
	 * The default is exactly the two read groups - a change here is a change of security posture.
	 *
	 * <p>
	 * {@code data.write}, {@code model.structure}, {@code agent.authoring}, {@code agent.meta} and
	 * {@code workspace} all change something, {@code egress} sends data outward, and {@code script}
	 * reaches every type and can persist a write.
	 * </p>
	 */
	public void testTheDefaultIsExactlyTwoReadGroups() throws Exception {
		assertAllUsers(delivered(), ToolGroups.MODEL_READ, ToolGroups.DATA_READ);
	}

	/** Nothing else is delivered that grants anything. */
	public void testNothingElseIsGranted() throws Exception {
		assertEquals(Set.of(), delivered().getToolAccess().keySet());
		assertNull(delivered().getBackgroundAllowlist());
	}

	/** An application that configures nothing can read the model and the data, and nothing else. */
	public void testUnconfiguredApplicationCanRead() throws Exception {
		RoleToolAccess access = access(delivered());

		assertGranted(access, "model-browser.listModules", ToolGroups.MODEL_READ);
		assertGranted(access, "instance-browser.listInstances", ToolGroups.DATA_READ);
		assertDenied(access, "instance-browser.createInstance", ToolGroups.DATA_WRITE);
		assertDenied(access, "script.changeData", ToolGroups.SCRIPT);
		assertDenied(access, "web.webFetch", ToolGroups.EGRESS);
		assertDenied(access, "model-editor.createClass", ToolGroups.MODEL_STRUCTURE);
		assertDenied(access, "nowhere.unclassified", null);
	}

	/** The grant is attributed to all users, so a report says where it comes from. */
	public void testTheGrantIsAttributedToAllUsers() throws Exception {
		ToolIdentity tool = identity("model-browser.listModules", ToolGroups.MODEL_READ);
		RoleToolAccess access = access(delivered());

		assertEquals("(baseline)", ((Decision.Granted) access.check(Set.of(), tool)).byRole());
		assertEquals(ToolAccessRule.baseline(ToolGroups.MODEL_READ, null),
			access.explain(Set.of(), tool).decidedBy());
	}

	/** It reaches a user who holds no role at all, also when the application grants something to roles. */
	public void testTheDefaultReachesAUserWithoutRoles() throws Exception {
		ToolAccessPolicy policy = onTop("""
			<tool-access><role name="Clerk"/></tool-access>
			""");

		assertGranted(access(policy), "instance-browser.listInstances", ToolGroups.DATA_READ);
	}

	/** What a further file grants all users adds to the default. */
	public void testAContributionKeepsTheDefault() throws Exception {
		ToolAccessPolicy policy = onTop("""
			<all-users>
				<groups><group name="workspace"/></groups>
				<tools><tool name="my.tool"/></tools>
			</all-users>
			""");

		assertEquals(List.of(ToolGroups.MODEL_READ, ToolGroups.DATA_READ, ToolGroups.WORKSPACE),
			access(policy).baselineGroups());
		assertEquals(List.of("my.tool"), TopLogicAgentDefinitions.toNames(policy.getAllUsers().getTools()));
	}

	/** An element that says nothing takes nothing back. */
	public void testAnEmptyElementKeepsTheDefault() throws Exception {
		assertAllUsers(onTop("<all-users/>"), ToolGroups.MODEL_READ, ToolGroups.DATA_READ);
	}

	/** Overriding the element with nothing grants nothing beyond the implicit capabilities. */
	public void testOverridingWithNothingGrantsNothing() throws Exception {
		ToolAccessPolicy policy = onTop("<all-users config:override=\"true\"/>");
		RoleToolAccess access = access(policy);

		assertAllUsers(policy);
		assertDenied(access, "model-browser.listModules", ToolGroups.MODEL_READ);
		assertDenied(access, "instance-browser.listInstances", ToolGroups.DATA_READ);
		assertGranted(access, "user-interaction.askUser", ToolGroups.INTERACTION);
		assertGranted(access, "self.listTools", ToolGroups.INTROSPECTION);
	}

	/** Overriding the element with an own list grants exactly this list. */
	public void testOverridingWithAnOwnList() throws Exception {
		RoleToolAccess access = access(onTop("""
			<all-users config:override="true">
				<groups><group name="workspace"/></groups>
			</all-users>
			"""));

		assertGranted(access, "task.createTask", ToolGroups.WORKSPACE);
		assertDenied(access, "model-browser.listModules", ToolGroups.MODEL_READ);
		assertDenied(access, "instance-browser.listInstances", ToolGroups.DATA_READ);
	}

	/** An application takes back one of the two groups and keeps the other. */
	public void testRemovingOneGroup() throws Exception {
		assertAllUsers(onTop("""
			<all-users>
				<groups><group name="data.read" config:operation="remove"/></groups>
			</all-users>
			"""), ToolGroups.MODEL_READ);
	}

	/** A refusal of a role wins over the default. */
	public void testADenyWinsOverTheDefault() throws Exception {
		ToolAccessPolicy policy = onTop("""
			<tool-access>
				<role name="Clerk">
					<denies><groups><group name="data.read"/></groups></denies>
				</role>
			</tool-access>
			""");

		Decision decision = access(policy).check(Set.of("Clerk"),
			identity("instance-browser.listInstances", ToolGroups.DATA_READ));

		assertTrue(String.valueOf(decision), decision instanceof Decision.Denied);
	}

	/**
	 * The default does not reach a run that has nobody to approve anything: no background allowlist is
	 * delivered, and an absent one admits nothing beyond {@link RoleToolAccess#IMPLICIT_BASELINE}.
	 */
	public void testTheDefaultDoesNotReachAnUnattendedRun() throws Exception {
		RoleToolAccess access = access(delivered());

		assertFalse(access.allowedInBackground(identity("model-browser.listModules", ToolGroups.MODEL_READ)));
		assertFalse(access.allowedInBackground(identity("instance-browser.listInstances", ToolGroups.DATA_READ)));
		assertFalse(access.capabilityAllowedInBackground(ToolGroups.MODEL_READ));
		assertFalse(access.capabilityAllowedInBackground(ToolGroups.DATA_READ));
		assertTrue("Asking a question survives, as it always does.",
			access.allowedInBackground(identity("user-interaction.askUser", ToolGroups.INTERACTION)));
	}

	/** The capability check agrees with the tool check. */
	public void testTheCapabilityCheckAgreesWithTheToolCheck() throws Exception {
		RoleToolAccess access = access(delivered());

		assertTrue(access.checkCapability(Set.of(), ToolGroups.DATA_READ,
			"reading") instanceof Decision.Granted);
		assertTrue(access.checkCapability(Set.of(), ToolGroups.DATA_WRITE,
			"committing") instanceof Decision.Denied);
	}

	/** The delivered policy names no role, so it need not say what unattended runs may reach. */
	public void testTheDeliveredPolicyStarts() throws Exception {
		assertFalse(AiToolAccessService.needsBackgroundAllowlist(delivered()));
	}

	/** Without the delivered configuration, all users get nothing. */
	public void testWithoutConfigurationNothingIsGranted() {
		ToolAccessPolicy policy = TypedConfiguration.newConfigItem(ToolAccessPolicy.class);

		assertAllUsers(policy);
		assertDenied(access(policy), "model-browser.listModules", ToolGroups.MODEL_READ);
	}

	private static void assertAllUsers(ToolAccessPolicy policy, String... groups) {
		assertEquals(List.of(groups), TopLogicAgentDefinitions.toNames(policy.getAllUsers().getGroups()));
		assertEquals(List.of(), policy.getAllUsers().getTools());
	}

	private static void assertGranted(RoleToolAccess access, String qualifiedName, String group) {
		Decision decision = access.check(Set.of(), identity(qualifiedName, group));
		assertTrue(qualifiedName + ": " + decision, decision instanceof Decision.Granted);
	}

	private static void assertDenied(RoleToolAccess access, String qualifiedName, String group) {
		Decision decision = access.check(Set.of(), identity(qualifiedName, group));
		assertTrue(qualifiedName + ": " + decision, decision instanceof Decision.Denied);
	}

	private static ToolIdentity identity(String qualifiedName, String group) {
		String simpleName = qualifiedName.substring(qualifiedName.indexOf('.') + 1);
		return new ToolIdentity(simpleName, qualifiedName, group);
	}

	private static RoleToolAccess access(ToolAccessPolicy policy) {
		return new RoleToolAccess(policy, RoleToolAccess.DeclaredGroups.NONE);
	}

	/** The policy of an application that configured nothing. */
	private static ToolAccessPolicy delivered() throws ConfigurationException {
		return (ToolAccessPolicy) ApplicationConfig.getInstance().getServiceConfiguration(AiToolAccessService.class);
	}

	/** The policy of an application whose own configuration file has the given content. */
	private static ToolAccessPolicy onTop(String content) throws ConfigurationException {
		BufferingProtocol log = new BufferingProtocol();
		ToolAccessPolicy base = delivered();
		ToolAccessPolicy result = (ToolAccessPolicy) new ConfigurationReader(new DefaultInstantiationContext(log),
			Collections.singletonMap(POLICY, base.descriptor()))
				.setBaseConfig(base)
				.setSource(CharacterContents.newContent("<" + POLICY
					+ " xmlns:config=\"http://www.top-logic.com/ns/config/6.0\">" + content + "</" + POLICY + ">"))
				.read();
		assertEquals(List.of(), log.getErrors());
		return result;
	}

}
