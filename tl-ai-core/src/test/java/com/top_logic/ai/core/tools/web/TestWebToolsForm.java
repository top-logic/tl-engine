/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.web;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.agent.ServiceConfigFixture;
import com.top_logic.ai.core.tools.I18NConstants;
import com.top_logic.ai.core.tools.web.BrowsingPolicyConfig.OriginRule;
import com.top_logic.ai.core.tools.web.BrowsingPolicyConfig.Policy;
import com.top_logic.ai.core.tools.web.BrowsingPolicyConfig.RolePolicy;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.ConfigurationOverlay;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.order.DefaultOrderStrategy;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.mime.MimeTypesModule;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.configedit.ConfigControlService;
import com.top_logic.layout.configedit.ConfigEditorControl;
import com.top_logic.layout.configedit.ConfigFieldModel;
import com.top_logic.layout.configedit.ConfigPropertyOptions;
import com.top_logic.layout.configedit.ConfigSelectFieldModel;
import com.top_logic.layout.form.values.edit.Labels;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.layout.ReactFormFieldChromeControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.util.Resources;
import com.top_logic.util.autoconf.InAppServiceConfigStore;

/**
 * Tests the form of the {@link WebToolsService}: a field that names a rule set offers the rule sets
 * of the configuration under edit, the form displays every setting, and the form changes nothing in
 * what is stored.
 */
public class TestWebToolsForm extends TestCase {

	/** The service without settings of its own, as a lower configuration layer ships it. */
	private static final String BASE = ServiceConfigFixture.file(WebToolsService.class.getName(), """
					<instance class="com.top_logic.ai.core.tools.web.WebToolsService"/>
		""");

	/** A service with rule sets, as an application writes them by hand. */
	private static final String WITH_RULE_SETS = ServiceConfigFixture.file(WebToolsService.class.getName(), """
					<instance class="com.top_logic.ai.core.tools.web.WebToolsService">
						<browsing default="research">
							<policies>
								<policy name="open"/>
								<policy name="research" access="deny" downloads="deny">
									<origins>
										<origin host="docs.example.com" downloads="allow"/>
										<origin host="*.example.org"/>
										<origin host="files.example.org" access="deny"/>
									</origins>
								</policy>
							</policies>
							<roles>
								<role name="Clerk" policy="open"/>
							</roles>
						</browsing>
					</instance>
		""");

	/**
	 * A rule set that the user adds in the form is offered at once: for the users without a named
	 * role and for a role that is already in the form. A removed rule set is no longer offered.
	 */
	public void testAFieldOffersTheRuleSetsOfTheFormUnderEdit() throws ConfigurationException {
		WebToolsService.Config<?> service = service(parse(WITH_RULE_SETS));
		BrowsingPolicyConfig browsing = service.getBrowsing();
		ConfigSelectFieldModel withoutRole = ruleSetField(browsing, BrowsingPolicyConfig.DEFAULT, service);
		ConfigSelectFieldModel ofClerk = ruleSetField(browsing.getRoles().get("Clerk"), RolePolicy.POLICY, service);
		try {
			assertEquals(List.of("open", "research"), withoutRole.getOptions());
			assertEquals(List.of("open", "research"), ofClerk.getOptions());

			browsing.getPolicies().put("intranet", ruleSet("intranet"));

			assertEquals(List.of("open", "research", "intranet"), withoutRole.getOptions());
			assertEquals(List.of("open", "research", "intranet"), ofClerk.getOptions());

			browsing.getPolicies().remove("open");

			assertEquals(List.of("research", "intranet"), withoutRole.getOptions());
			assertEquals(List.of("research", "intranet"), ofClerk.getOptions());
		} finally {
			withoutRole.detach();
			ofClerk.detach();
		}
	}

	/**
	 * A new entry of a role is no part of the configuration until the user has confirmed its role.
	 * Its field offers the rule sets of the form nevertheless.
	 */
	public void testANewRoleIsOfferedTheRuleSetsOfTheForm() throws ConfigurationException {
		WebToolsService.Config<?> service = service(parse(WITH_RULE_SETS));
		RolePolicy pending = TypedConfiguration.newConfigItem(RolePolicy.class);

		ConfigSelectFieldModel field = ruleSetField(pending, RolePolicy.POLICY, service);
		try {
			assertEquals(List.of("open", "research"), field.getOptions());
		} finally {
			field.detach();
		}
	}

	/**
	 * A stored name that is no rule set of the form is displayed and stays in the configuration.
	 * The service does not start with such a name, so the form is the place to correct it, and it
	 * must not hide or drop the name.
	 */
	public void testAStoredNameThatIsNoRuleSetIsKept() throws ConfigurationException {
		WebToolsService.Config<?> service = service(parse(WITH_RULE_SETS));
		BrowsingPolicyConfig browsing = service.getBrowsing();
		RolePolicy clerk = browsing.getRoles().get("Clerk");
		ConfigSelectFieldModel withoutRole = ruleSetField(browsing, BrowsingPolicyConfig.DEFAULT, service);
		ConfigSelectFieldModel ofClerk = ruleSetField(clerk, RolePolicy.POLICY, service);
		try {
			browsing.getPolicies().remove("research");
			browsing.getPolicies().remove("open");

			assertEquals(List.of(), withoutRole.getOptions());
			assertEquals("research", withoutRole.getValue());
			assertEquals("research", browsing.getDefault());
			assertEquals("open", ofClerk.getValue());
			assertEquals("open", clerk.getPolicy());
		} finally {
			withoutRole.detach();
			ofClerk.detach();
		}
	}

	/**
	 * The empty field for the users without a named role says that all websites are allowed,
	 * instead of inviting to choose a value.
	 */
	public void testTheEmptyFieldWithoutANamedRoleSaysWhatApplies() throws ConfigurationException {
		WebToolsService.Config<?> service = service(parse(BASE));
		ReactContext context =
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
		ConfigEditorControl form = new ConfigEditorControl(context, service.getBrowsing());
		String label = Labels.propertyLabel(
			service.getBrowsing().descriptor().getProperty(BrowsingPolicyConfig.DEFAULT), false);

		ReactControl field = null;
		for (ReactControl display : form.displayedChildren()) {
			if (display instanceof ReactFormFieldChromeControl chrome
				&& label.equals(chrome.scriptingScalarState().get("label"))) {
				field = chrome.getField();
			}
		}

		assertNotNull("No field " + label, field);
		assertEquals(Resources.getInstance().getString(I18NConstants.ALL_WEBSITES_ALLOWED),
			field.scriptingScalarState().get("placeholder"));
	}

	/**
	 * The form displays every setting. The order of a form names its properties, and a property
	 * that it does not name would not be displayed, without a message.
	 */
	public void testTheFormDisplaysEverySetting() {
		assertDisplaysEveryProperty(WebToolsService.Config.class);
		assertDisplaysEveryProperty(BrowsingPolicyConfig.class);
		assertDisplaysEveryProperty(Policy.class);
		assertDisplaysEveryProperty(OriginRule.class);
		assertDisplaysEveryProperty(RolePolicy.class, RolePolicy.BROWSING);
		assertDisplaysEveryProperty(TavilySearchEngine.Config.class);
		assertDisplaysEveryProperty(BraveSearchEngine.Config.class);
	}

	private static void assertDisplaysEveryProperty(Class<? extends ConfigurationItem> type, String... hidden) {
		ConfigurationDescriptor descriptor = TypedConfiguration.getConfigurationDescriptor(type);
		List<PropertyDescriptor> displayed =
			new DefaultOrderStrategy.Collector(ConfigPropertyOptions.customizations(), descriptor).collect();

		for (PropertyDescriptor property : descriptor.getPropertiesOrdered()) {
			if (!property.isInherited() && !List.of(hidden).contains(property.getPropertyName())) {
				assertTrue("Not displayed: " + type.getSimpleName() + "." + property.getPropertyName(),
					displayed.contains(property));
			}
		}
	}

	/**
	 * A configuration with rule sets is stored and loaded with the same content, and the stored
	 * file names nothing but what an application writes by hand: the way from the entry of a role
	 * to the rule sets, which the form needs, is no part of it.
	 */
	public void testRuleSetsAreStoredAndLoadedUnchanged() throws Exception {
		ApplicationConfig.Config base = parse(BASE);
		ApplicationConfig.Config edited = parse(WITH_RULE_SETS);
		BrowsingPolicyConfig browsing = service(edited).getBrowsing();
		assertSame(browsing, browsing.getRoles().get("Clerk").getBrowsing());

		File file = BasicTestCase.createNamedTestFile(getName() + InAppServiceConfigStore.FILE_SUFFIX);
		try {
			InAppServiceConfigStore.writeOverlay(file, ConfigurationOverlay.create(base, edited));
			String stored = Files.readString(file.toPath(), StandardCharsets.UTF_8);
			ApplicationConfig.Config loaded = InAppServiceConfigStore.readOnto(base, file);

			BasicTestCase.assertEquals(service(edited), service(loaded));
			// The opening and the closing tag of the section, and no reference to it in a role.
			assertEquals(stored, 2, stored.split("browsing", -1).length - 1);
		} finally {
			file.delete();
		}
	}

	private static Policy ruleSet(String name) {
		Policy result = TypedConfiguration.newConfigItem(Policy.class);
		result.setName(name);
		return result;
	}

	/** The field of a property that names a rule set, in a form that edits the given service. */
	private static ConfigSelectFieldModel ruleSetField(ConfigurationItem item, String property,
			WebToolsService.Config<?> formModel) {
		ConfigFieldModel field = ConfigControlService.getInstance().createModel(item,
			item.descriptor().getProperty(property), formModel);
		return (ConfigSelectFieldModel) field;
	}

	private static WebToolsService.Config<?> service(ApplicationConfig.Config application) {
		return (WebToolsService.Config<?>) application.getServices().get(WebToolsService.class).getInstance();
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
				ServiceTestSetup.withThreadContext(new TestSuite(TestWebToolsForm.class)),
				ResourcesModule.Module.INSTANCE, MimeTypesModule.Module.INSTANCE, ThemeFactory.Module.INSTANCE,
				ConfigControlService.Module.INSTANCE));
	}

}
