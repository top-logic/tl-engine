/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.util.List;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.agent.AgentService;
import com.top_logic.ai.core.provider.ConfiguredModelControlProvider.FallbackModels;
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
import com.top_logic.layout.configedit.ConfigEditorControl;
import com.top_logic.layout.configedit.ConfigFieldModel;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.layout.ReactFormFieldChromeControl;
import com.top_logic.layout.react.control.select.ReactDropdownSelectControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.FieldState;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.util.Resources;

/**
 * Test of the models a configuration form offers for a property annotated with
 * {@link ConfiguredModel}, and of the control {@link ConfiguredModelControlProvider} creates.
 */
@SuppressWarnings("javadoc")
public class TestConfiguredModelControl extends TestCase {

	/** A model is offered once for each provider that exposes it, never as its name alone. */
	public void testReferencesNameTheProvider() throws ConfigurationException {
		LLMProviderService.Config<?> service = service(provider("first", "shared,own"), provider("second", "shared"));

		ConfiguredModels models = ConfiguredModels.of(service);

		assertEquals(List.of("first/shared", "first/own", "second/shared"),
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

		assertEquals(List.of("first/one"), choice.getOptions());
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

	/**
	 * The fallback models chosen in the form are stored as the list of fallback elements the
	 * configuration file holds, in the chosen order. A reference that is chosen twice is stored
	 * once.
	 */
	public void testChosenFallbacksAreStoredInOrder() throws ConfigurationException {
		FailoverConfig failover = failover("<fallback model='first/one'/>");
		FailoverConfig.Chain chain = failover.getChains().get("main");
		int[] changes = { 0 };
		FallbackModels field = new FallbackModels(chain,
			chain.descriptor().getProperty(FailoverConfig.Chain.FALLBACKS), () -> changes[0]++);
		assertEquals(List.of("first/one"), field.getValue());

		field.setValue(List.of("other/unknown", "first/one", "other/unknown", "two"));

		assertEquals(List.of("other/unknown", "first/one", "two"), field.getValue());
		assertEquals(1, changes[0]);
		FailoverConfig expected = failover(
			"<fallback model='other/unknown'/><fallback model='first/one'/><fallback model='two'/>");
		assertEquals(xml(expected), xml(failover));

		field.setValue(List.of("other/unknown", "first/one", "two"));
		assertEquals("The same models are no change.", 1, changes[0]);
	}

	/** The form displays the fallback models as one field, not as a list of entries. */
	public void testFallbacksAreOneChoice() throws ConfigurationException {
		ReactContext context =
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
		FailoverConfig.Chain chain = failover("<fallback model='first/one'/>").getChains().get("main");

		ConfigEditorControl editor = new ConfigEditorControl(context, chain,
			Set.of(chain.descriptor().getProperty(FailoverConfig.Chain.NAME_ATTRIBUTE)));

		List<ReactControl> fields = editor.displayedChildren();
		assertEquals(1, fields.size());
		assertTrue(fields.get(0) instanceof ReactFormFieldChromeControl);
		List<ReactControl> inputs = fields.get(0).displayedChildren();
		assertEquals(1, inputs.size());
		assertTrue(((ReactDropdownSelectControl) inputs.get(0)).hasFreeEntry());
	}

	private static FailoverConfig failover(String fallbacks) throws ConfigurationException {
		String xml = "<failover xmlns:config='http://www.top-logic.com/ns/config/6.0' config:interface='"
			+ FailoverConfig.class.getName() + "'><chains><model name='main'><fallbacks>" + fallbacks
			+ "</fallbacks></model></chains></failover>";
		return (FailoverConfig) TypedConfiguration.parse(CharacterContents.newContent(xml));
	}

	private static String xml(ConfigurationItem item) {
		return TypedConfiguration.toStringRaw("failover", item);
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

	/** A stored model name without provider is not offered any more, but stays the value. */
	public void testStoredNameWithoutProviderIsKept() throws ConfigurationException {
		AgentService.Config<?> agents = TypedConfiguration.newConfigItem(AgentService.Config.class);
		ModelRef stored = new ModelRef(null, "one");
		agents.update(agents.descriptor().getProperty(AgentService.Config.DEFAULT_MODEL), stored);

		ConfigFieldModel field = field(agents, AgentService.Config.DEFAULT_MODEL, agents);

		assertEquals(stored, field.getValue());
		assertEquals(stored, agents.getDefaultModel());
	}

	/** Only the empty field of the default model says which model a run uses then. */
	public void testOnlyTheEmptyDefaultModelSaysWhatIsUsed() throws ConfigurationException {
		ReactContext context =
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
		AgentService.Config<?> agents = TypedConfiguration.newConfigItem(AgentService.Config.class);

		ReactControl defaultModel = ConfigControlService.getInstance().createControl(context,
			field(agents, AgentService.Config.DEFAULT_MODEL, agents));
		ReactControl agentModel = ConfigControlService.getInstance().createControl(context,
			field(TypedConfiguration.newConfigItem(AgentService.AgentOverride.class),
				AgentService.AgentOverride.MODEL, agents));

		assertEquals(Resources.getInstance().getString(ConfiguredModelControlProvider.firstAvailable(null)),
			defaultModel.scriptingScalarState().get(FieldState.PLACEHOLDER__PROP));
		assertNull(agentModel.scriptingScalarState().get(FieldState.PLACEHOLDER__PROP));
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
