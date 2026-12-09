/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.security;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.agent.ServiceConfigFixture;
import com.top_logic.ai.core.security.ToolAccessPolicy.AgentRoleAccess;
import com.top_logic.ai.core.security.ToolAccessPolicy.BackgroundAllowlist;
import com.top_logic.ai.core.security.ToolAccessPolicy.Baseline;
import com.top_logic.ai.core.security.ToolAccessPolicy.Grant;
import com.top_logic.ai.core.security.ToolAccessPolicy.RoleAccess;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.ConfigurationOverlay;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.copy.ConfigCopier;
import com.top_logic.basic.config.order.DefaultOrderStrategy;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.mime.MimeTypesModule;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.configedit.ConfigControlService;
import com.top_logic.layout.configedit.ConfigEditorControl;
import com.top_logic.layout.configedit.ConfigPropertyOptions;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.form.values.edit.Labels;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.layout.ReactFormFieldChromeControl;
import com.top_logic.layout.react.control.layout.ReactFormGroupControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.util.autoconf.InAppServiceConfigStore;

/**
 * Tests the form of a {@link ToolAccessPolicy}: the lists of what is allowed and forbidden are
 * edited as selections, and what the form writes is a policy the service accepts and the store of
 * the service configuration keeps.
 */
public class TestToolAccessPolicyForm extends TestCase {

	/**
	 * A policy of a lower configuration layer. Its lists are written as an application writes them
	 * by hand: several entries for single tools, groups and tools in any order.
	 */
	private static final String BASE = ServiceConfigFixture.file(AiToolAccessService.class.getName(), """
					<instance class="com.top_logic.ai.core.security.AiToolAccessService">
						<baseline>
							<grant tools="app.first"/>
							<grant group="model.read"/>
							<grant tools="app.second, app.first"/>
							<grant group="data.read"/>
						</baseline>
						<tool-access>
							<role name="Clerk">
								<grants>
									<grant group="data.write"/>
									<grant tools="app.third"/>
								</grants>
								<denies>
									<deny group="script"/>
								</denies>
							</role>
						</tool-access>
						<background-allowlist>
							<grant group="data.read"/>
							<grant group="model.read"/>
						</background-allowlist>
						<agent-access>
							<role name="Clerk">
								<grants>
									<grant agents="first"/>
									<grant agents="second"/>
								</grants>
							</role>
						</agent-access>
					</instance>
		""");

	/**
	 * The form displays every property of the policy, the tool groups last. The order of the form
	 * names its properties, and a property that it does not name would not be displayed, without a
	 * message.
	 */
	public void testTheFormDisplaysEveryPropertyOfThePolicy() {
		ConfigurationDescriptor descriptor = TypedConfiguration.getConfigurationDescriptor(ToolAccessPolicy.class);
		List<PropertyDescriptor> displayed =
			new DefaultOrderStrategy.Collector(ConfigPropertyOptions.customizations(), descriptor).collect();

		for (PropertyDescriptor property : descriptor.getPropertiesOrdered()) {
			if (!property.isInherited()) {
				assertTrue("Not displayed: " + property.getPropertyName(), displayed.contains(property));
			}
		}
		assertEquals(ToolAccessPolicy.TOOL_GROUPS, displayed.get(displayed.size() - 1).getPropertyName());
	}

	/**
	 * A field displays what all entries of the list hold. A change writes entries that each name
	 * either one group or tools, which is what the service accepts at its start.
	 */
	public void testAChangedSelectionIsAPolicyTheServiceAccepts() throws ConfigurationException {
		ApplicationConfig.Config application = parse(BASE);
		ToolAccessPolicy policy = policy(application);
		Baseline baseline = policy.getBaseline();

		FieldModel groups = selection(baseline, Baseline.GRANTS, Grant.GROUP);
		FieldModel tools = selection(baseline, Baseline.GRANTS, Grant.TOOLS);
		assertEquals(List.of("model.read", "data.read"), groups.getValue());
		assertEquals(List.of("app.first", "app.second"), tools.getValue());

		groups.setValue(List.of("data.read", "workspace"));

		assertEquals(List.of(List.of("data.read"), List.of("workspace"), List.of("app.first", "app.second")),
			written(baseline.getGrants()));
		assertEquals(List.of(), AiToolAccessService.underspecifiedEntries(policy));
	}

	/**
	 * A list that the form rewrote is stored as the difference to the lower configuration layer and
	 * loaded again with the same content: the entries of the lower layer are replaced, not added
	 * to.
	 */
	public void testARewrittenListIsStoredAndLoadedWithTheSameContent() throws Exception {
		ApplicationConfig.Config base = parse(BASE);
		ApplicationConfig.Config edited = ConfigCopier.copy(base);
		ToolAccessPolicy policy = policy(edited);

		RoleAccess clerk = policy.getToolAccess().get("Clerk");
		selection(policy.getBaseline(), Baseline.GRANTS, Grant.TOOLS).setValue(List.of("app.second"));
		selection(clerk, RoleAccess.GRANTS, Grant.GROUP).setValue(List.of("data.write", "data.read"));
		selection(clerk, RoleAccess.DENIES, Grant.TOOLS).setValue(List.of("app.first"));
		selection(policy.getAgentAccess().getRoles().get("Clerk"), AgentRoleAccess.GRANTS, null)
			.setValue(List.of("second", "third"));

		ToolAccessPolicy loaded = policy(storeAndLoad(base, edited));

		BasicTestCase.assertEquals(policy, loaded);
		assertEquals(List.of(List.of("model.read"), List.of("data.read"), List.of("app.second")),
			written(loaded.getBaseline().getGrants()));
		assertEquals(List.of(List.of("data.write"), List.of("data.read"), List.of("app.third")),
			written(loaded.getToolAccess().get("Clerk").getGrants()));
		assertEquals(List.of(List.of("script"), List.of("app.first")),
			written(loaded.getToolAccess().get("Clerk").getDenies()));
		assertEquals(1, loaded.getAgentAccess().getRoles().get("Clerk").getGrants().size());
		assertEquals(List.of("second", "third"),
			loaded.getAgentAccess().getRoles().get("Clerk").getGrants().get(0).getAgents());
	}

	/**
	 * A selection that the user emptied is stored and loaded as an empty list. The section stays:
	 * what is allowed for all users is then nothing, which differs from a policy without the section.
	 */
	public void testAnEmptiedSelectionIsStoredAndLoadedAsAnEmptyList() throws Exception {
		ApplicationConfig.Config base = parse(BASE);
		ApplicationConfig.Config edited = ConfigCopier.copy(base);
		ToolAccessPolicy policy = policy(edited);

		selection(policy.getBaseline(), Baseline.GRANTS, Grant.GROUP).setValue(List.of());
		selection(policy.getBaseline(), Baseline.GRANTS, Grant.TOOLS).setValue(List.of());
		selection(policy.getBackgroundAllowlist(), BackgroundAllowlist.GRANTS, Grant.GROUP).setValue(List.of());
		selection(policy.getToolAccess().get("Clerk"), RoleAccess.DENIES, Grant.GROUP).setValue(List.of());

		ToolAccessPolicy loaded = policy(storeAndLoad(base, edited));

		BasicTestCase.assertEquals(policy, loaded);
		assertNotNull(loaded.getBaseline());
		assertEquals(List.of(), loaded.getBaseline().getGrants());
		assertNotNull(loaded.getBackgroundAllowlist());
		assertEquals(List.of(), loaded.getBackgroundAllowlist().getGrants());
		assertEquals(List.of(), loaded.getToolAccess().get("Clerk").getDenies());
	}

	/**
	 * The configuration in effect when the difference between the given configurations is stored
	 * and read onto the base configuration again.
	 */
	private ApplicationConfig.Config storeAndLoad(ApplicationConfig.Config base, ApplicationConfig.Config edited)
			throws Exception {
		File file = BasicTestCase.createNamedTestFile(getName() + InAppServiceConfigStore.FILE_SUFFIX);
		try {
			InAppServiceConfigStore.writeOverlay(file, ConfigurationOverlay.create(base, edited));
			return InAppServiceConfigStore.readOnto(base, file);
		} finally {
			file.delete();
		}
	}

	/**
	 * The selection of the values of the given entry property in the form of the given item.
	 *
	 * @param listProperty
	 *        The list that is edited as a selection.
	 * @param entryProperty
	 *        The property of the entries, {@code null} for an entry type with one property, whose
	 *        selection is the field of the list.
	 */
	private static FieldModel selection(ConfigurationItem item, String listProperty, String entryProperty) {
		ReactContext context =
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
		ConfigEditorControl form = new ConfigEditorControl(context, item);
		String listLabel = Labels.propertyLabel(item.descriptor().getProperty(listProperty), false);
		if (entryProperty == null) {
			return field(form.displayedChildren(), listLabel);
		}
		for (ReactControl display : form.displayedChildren()) {
			if (display instanceof ReactFormGroupControl group
				&& listLabel.equals(group.getHeader().scriptingScalarState().get("text"))) {
				ConfigurationDescriptor entryType = TypedConfiguration.getConfigurationDescriptor(Grant.class);
				return field(group.displayedChildren(),
					Labels.propertyLabel(entryType.getProperty(entryProperty), false));
			}
		}
		throw new AssertionError("No selection of " + listProperty + " in the form of " + item);
	}

	private static FieldModel field(List<ReactControl> displays, String label) {
		for (ReactControl display : displays) {
			if (display instanceof ReactFormFieldChromeControl chrome
				&& label.equals(chrome.scriptingScalarState().get("label"))) {
				return ((ReactFormFieldControl) chrome.getField()).getFieldModel();
			}
		}
		throw new AssertionError("No field " + label);
	}

	/** The given entries, each as the values of the one property in which it holds a value. */
	private static List<List<String>> written(List<Grant> entries) {
		List<List<String>> result = new ArrayList<>();
		for (Grant entry : entries) {
			boolean group = !entry.getGroup().isEmpty();
			assertTrue("An entry names either a group or tools.", group == entry.getTools().isEmpty());
			result.add(group ? List.of(entry.getGroup()) : entry.getTools());
		}
		return result;
	}

	private static ToolAccessPolicy policy(ApplicationConfig.Config application) {
		return (ToolAccessPolicy) application.getServices().get(AiToolAccessService.class).getInstance();
	}

	private static ApplicationConfig.Config parse(String xml) throws ConfigurationException {
		ConfigurationDescriptor descriptor =
			TypedConfiguration.getConfigurationDescriptor(ApplicationConfig.Config.class);
		ConfigurationReader reader = new ConfigurationReader(
			SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY,
			Collections.singletonMap(InAppServiceConfigStore.APPLICATION_TAG, descriptor));
		reader.setSources(Collections.singletonList(CharacterContents.newContent(xml)));
		return (ApplicationConfig.Config) reader.read();
	}

	/**
	 * The suite of this test, with the services a configuration form needs.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(
				ServiceTestSetup.withThreadContext(new TestSuite(TestToolAccessPolicyForm.class)),
				ResourcesModule.Module.INSTANCE, MimeTypesModule.Module.INSTANCE, ThemeFactory.Module.INSTANCE,
				ConfigControlService.Module.INSTANCE));
	}

}
