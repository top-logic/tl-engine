/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.agent.AgentService;
import com.top_logic.ai.core.provider.ConfiguredModelControlProvider.ModelChoice;
import com.top_logic.ai.core.provider.catalog.ModelCatalogEntry;
import com.top_logic.ai.core.provider.health.FailoverConfig;
import com.top_logic.ai.core.provider.openai.OpenAICompatibleProviderConfig;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.configedit.ConfigControlService;
import com.top_logic.layout.configedit.ConfigFieldModel;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.select.ReactDropdownSelectControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;

/**
 * Test of the models a configuration form offers for a property annotated with
 * {@link ConfiguredModel}, and of the control {@link ConfiguredModelControlProvider} creates.
 */
@SuppressWarnings("javadoc")
public class TestConfiguredModelControl extends TestCase {

	/** A model of one provider can be named without it, a model of two providers cannot. */
	public void testReferencesAbbreviateOnlyUnambiguousModels() throws ConfigurationException {
		LLMProviderService.Config<?> service = service(provider("first", "shared,own"), provider("second", "shared"));

		ConfiguredModels models = ConfiguredModels.of(service);

		assertEquals(List.of("own", "first/shared", "first/own", "second/shared"),
			ConfiguredModelControlProvider.texts(models, true));
		assertEquals(List.of("shared", "own"), ConfiguredModelControlProvider.texts(models, false));
	}

	/** A model entered for a provider in the form is offered without storing the form first. */
	public void testOptionsFollowTheProvidersUnderEdit() throws ConfigurationException {
		LLMProviderConfig.Config provider = provider("first", "one");
		LLMProviderService.Config<?> service = service(provider);
		FailoverConfig.Chain chain = TypedConfiguration.newConfigItem(FailoverConfig.Chain.class);
		ModelChoice choice = choice(field(chain, FailoverConfig.Chain.NAME_ATTRIBUTE, service));
		assertEquals(List.of("one"), choice.getOptions());

		provider.update(provider.descriptor().getProperty(LLMProviderConfig.Config.MODELS), List.of("one", "two"));

		assertEquals(List.of("one", "two"), choice.getOptions());
	}

	/** A fallback is offered references, since it may name the provider to switch to. */
	public void testFallbackIsOfferedReferences() throws ConfigurationException {
		LLMProviderService.Config<?> service = service(provider("first", "one"));
		FailoverConfig.Target target = TypedConfiguration.newConfigItem(FailoverConfig.Target.class);

		ModelChoice choice = choice(field(target, FailoverConfig.Target.MODEL, service));

		assertEquals(List.of("one", "first/one"), choice.getOptions());
	}

	/** A name no provider offers is displayed, and one that is entered is stored. */
	public void testNameThatIsNotOfferedIsKept() throws ConfigurationException {
		LLMProviderService.Config<?> service = service(provider("first", "one"));
		FailoverConfig.Target target = TypedConfiguration.newConfigItem(FailoverConfig.Target.class);
		ConfigFieldModel field = field(target, FailoverConfig.Target.MODEL, service);
		ModelChoice choice = choice(field);
		assertNull("A field without value has no chosen model.", choice.getValue());

		choice.setValue(List.of("other/unknown"));

		assertEquals(new ModelRef("other", "unknown"), target.getModel());
		assertEquals("other/unknown", choice(field).getValue());
	}

	/** The empty name of a new entry is no chosen model. */
	public void testEmptyNameIsNoChosenModel() throws ConfigurationException {
		FailoverConfig.Chain chain = TypedConfiguration.newConfigItem(FailoverConfig.Chain.class);

		assertNull(choice(field(chain, FailoverConfig.Chain.NAME_ATTRIBUTE, service())).getValue());
	}

	/** Without the mapping of the annotation, such a property is a plain text field. */
	public void testAnnotatedPropertiesGetAChoiceWithFreeEntry() throws ConfigurationException {
		ReactContext context =
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
		LLMProviderService.Config<?> service = service();
		assertChoice(context, field(TypedConfiguration.newConfigItem(FailoverConfig.Chain.class),
			FailoverConfig.Chain.NAME_ATTRIBUTE, service));
		assertChoice(context, field(TypedConfiguration.newConfigItem(FailoverConfig.Target.class),
			FailoverConfig.Target.MODEL, service));
		assertChoice(context, field(TypedConfiguration.newConfigItem(ModelCatalogEntry.OverrideConfig.class),
			ModelCatalogEntry.OverrideConfig.NAME_ATTRIBUTE, service));

		AgentService.Config<?> agents = TypedConfiguration.newConfigItem(AgentService.Config.class);
		assertChoice(context, field(agents, AgentService.Config.DEFAULT_MODEL, agents));
		assertChoice(context, field(TypedConfiguration.newConfigItem(AgentService.AgentOverride.class),
			AgentService.AgentOverride.MODEL, agents));
	}

	private static void assertChoice(ReactContext context, ConfigFieldModel field) {
		ReactControl control = ConfigControlService.getInstance().createControl(context, field);

		String property = field.getProperty().toString();
		assertTrue(property, control instanceof ReactDropdownSelectControl);
		assertTrue(property, ((ReactDropdownSelectControl) control).hasFreeEntry());
	}

	private static ModelChoice choice(ConfigFieldModel field) {
		return new ModelChoice(field, ConfiguredModelControlProvider.options(field), false);
	}

	private static ConfigFieldModel field(ConfigurationItem item, String property, ConfigurationItem formModel) {
		return ConfigControlService.getInstance().createModel(item, item.descriptor().getProperty(property),
			formModel);
	}

	private static LLMProviderService.Config<?> service(LLMProviderConfig.Config... providers) {
		@SuppressWarnings("unchecked")
		LLMProviderService.Config<?> result = TypedConfiguration.newConfigItem(LLMProviderService.Config.class);
		for (LLMProviderConfig.Config provider : providers) {
			result.getProviders().put(provider.getName(), provider);
		}
		return result;
	}

	private static LLMProviderConfig.Config provider(String name, String models) throws ConfigurationException {
		String type = OpenAICompatibleProviderConfig.class.getName();
		String xml = "<provider xmlns:config='http://www.top-logic.com/ns/config/6.0'"
			+ " config:interface='" + type + "$Config' class='" + type + "' name='" + name
			+ "' base-url='http://localhost' models='" + models + "'/>";
		return (LLMProviderConfig.Config) TypedConfiguration.parse(CharacterContents.newContent(xml));
	}

	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(
				ServiceTestSetup.withThreadContext(new TestSuite(TestConfiguredModelControl.class)),
				ResourcesModule.Module.INSTANCE, ThemeFactory.Module.INSTANCE, ConfigControlService.Module.INSTANCE));
	}

}
