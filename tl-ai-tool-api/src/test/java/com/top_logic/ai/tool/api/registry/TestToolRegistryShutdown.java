/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.tool.api.registry;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.tool.api.AnswerMarking;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.ToolMethod;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.credential.SecretStoreService;

/**
 * Tests that the {@link ToolRegistryService} closes its {@link ToolFactory factories} when it shuts
 * down, and that a {@link ReflectiveToolFactory} closes a tool object that is
 * {@link AutoCloseable}.
 */
public class TestToolRegistryShutdown extends TestCase {

	/** How often a {@link ClosingTool} was closed. */
	static final AtomicInteger CLOSED = new AtomicInteger();

	/** A tool that holds something to release. */
	public static class ClosingTool implements AutoCloseable {

		/** A tool method, so that the factory has a tool. */
		@ToolMethod(description = "Answers", mode = ToolMode.READ, marking = AnswerMarking.NONE)
		public String answer() {
			return "answer";
		}

		@Override
		public void close() {
			CLOSED.incrementAndGet();
		}
	}

	/** A tool that holds nothing. */
	public static class PlainTool {

		/** A tool method, so that the factory has a tool. */
		@ToolMethod(description = "Answers", mode = ToolMode.READ, marking = AnswerMarking.NONE)
		public String plain() {
			return "plain";
		}
	}

	/**
	 * The service needs the {@link SecretStoreService} it depends on.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(
				ServiceTestSetup.withThreadContext(new TestSuite(TestToolRegistryShutdown.class)),
				SecretStoreService.Module.INSTANCE));
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		CLOSED.set(0);
		UnclosableFactory.ATTEMPTS.set(0);
	}

	/**
	 * A factory closes its closeable tool object, once per call.
	 */
	public void testFactoryClosesCloseableTool() {
		ReflectiveToolFactory factory = new DefaultInstantiationContext(TestToolRegistryShutdown.class)
			.getInstance(factory(ClosingTool.class));
		assertEquals(1, factory.createTools().size());
		assertEquals(0, CLOSED.get());

		factory.close();

		assertEquals(1, CLOSED.get());
	}

	/**
	 * A factory of a tool object that is not closeable closes nothing.
	 */
	public void testFactoryOfPlainTool() {
		ReflectiveToolFactory factory = new DefaultInstantiationContext(TestToolRegistryShutdown.class)
			.getInstance(factory(PlainTool.class));
		assertEquals(1, factory.createTools().size());

		factory.close();

		assertEquals(0, CLOSED.get());
	}

	/** A tool with a configuration of its own. */
	public static class ConfiguredTool extends AbstractConfiguredInstance<ConfiguredTool.Config> {

		/** Configuration of {@link ConfiguredTool}. */
		public interface Config extends PolymorphicConfiguration<ConfiguredTool> {
			/** What the tool answers. */
			String getAnswer();

			/** @see #getAnswer() */
			void setAnswer(String value);
		}

		/** Creates a {@link ConfiguredTool}. */
		@CalledByReflection
		public ConfiguredTool(InstantiationContext context, Config config) {
			super(context, config);
		}

		/** A tool method, so that the factory has a tool. */
		@ToolMethod(description = "Answers", mode = ToolMode.READ, marking = AnswerMarking.NONE)
		public String configured() {
			return getConfig().getAnswer();
		}
	}

	/**
	 * A factory instantiates a tool object from its own configuration.
	 */
	public void testFactoryOfConfiguredTool() {
		ConfiguredTool.Config tool = TypedConfiguration.newConfigItem(ConfiguredTool.Config.class);
		tool.setImplementationClass(ConfiguredTool.class);
		tool.setAnswer("from the configuration");
		ReflectiveToolFactory.Config config = TypedConfiguration.newConfigItem(ReflectiveToolFactory.Config.class);
		config.update(config.descriptor().getProperty(ReflectiveToolFactory.Config.TOOL), tool);

		ReflectiveToolFactory factory =
			new DefaultInstantiationContext(TestToolRegistryShutdown.class).getInstance(config);

		assertEquals("from the configuration", factory.createTools().get(0).execute(Map.of(), null).text());
	}

	/**
	 * The registry closes every factory when it shuts down, not before.
	 */
	public void testRegistryShutdownClosesFactories() {
		@SuppressWarnings("unchecked")
		ToolRegistryService.Config<ToolRegistryService> config =
			(ToolRegistryService.Config<ToolRegistryService>) TypedConfiguration
				.newConfigItem(ToolRegistryService.Config.class);
		config.getToolFactories().put("closing", named("closing", ClosingTool.class));
		config.getToolFactories().put("plain", named("plain", PlainTool.class));
		config.getToolFactories().put("closing2", named("closing2", ClosingTool.class));

		ToolRegistryService service =
			new ToolRegistryService(new DefaultInstantiationContext(TestToolRegistryShutdown.class), config);
		service.startUp();
		try {
			assertEquals(3, service.getTools().size());
			assertEquals("A running registry keeps its tools open.", 0, CLOSED.get());
		} finally {
			service.shutDown();
		}

		assertEquals("Each closeable tool is closed once.", 2, CLOSED.get());
	}

	/**
	 * A factory that fails to close does not keep the registry from closing the factories after it.
	 */
	public void testFailingFactoryDoesNotKeepTheOthers() {
		@SuppressWarnings("unchecked")
		ToolRegistryService.Config<ToolRegistryService> config =
			(ToolRegistryService.Config<ToolRegistryService>) TypedConfiguration
				.newConfigItem(ToolRegistryService.Config.class);
		@SuppressWarnings("unchecked")
		PolymorphicConfiguration<UnclosableFactory> unclosable =
			TypedConfiguration.newConfigItem(PolymorphicConfiguration.class);
		unclosable.setImplementationClass(UnclosableFactory.class);
		ToolRegistryService.ToolFactoryConfig first =
			TypedConfiguration.newConfigItem(ToolRegistryService.ToolFactoryConfig.class);
		first.setName("first");
		first.setImplementation(unclosable);
		config.getToolFactories().put("first", first);
		config.getToolFactories().put("second", named("second", ClosingTool.class));

		ToolRegistryService service =
			new ToolRegistryService(new DefaultInstantiationContext(TestToolRegistryShutdown.class), config);
		service.startUp();
		assertEquals(0, UnclosableFactory.ATTEMPTS.get());

		service.shutDown();

		assertEquals("The failing factory was asked to close.", 1, UnclosableFactory.ATTEMPTS.get());
		assertEquals("The factory after it is closed.", 1, CLOSED.get());
	}

	/**
	 * A factory that cannot be created closes the tool object it has created.
	 */
	public void testFailedFactoryClosesItsTool() {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestToolRegistryShutdown.class);
		context.getInstance(factory(ToollessTool.class));

		assertTrue("A tool object without tools is refused.", context.hasErrors());
		assertEquals("The refused tool object is closed.", 1, CLOSED.get());
	}

	/** A closeable tool object whose tool method is refused when the tools are created. */
	public static class ToollessTool extends ClosingTool {

		/** Names a dry-run parameter that does not exist. */
		@ToolMethod(description = "Refused", mode = ToolMode.READ, marking = AnswerMarking.NONE, dryRun = "missing")
		public String refused() {
			return "refused";
		}
	}

	/** A tool factory that fails to close. */
	public static class UnclosableFactory implements ToolFactory {

		/** How often the factory was asked to close. */
		static final AtomicInteger ATTEMPTS = new AtomicInteger();

		@Override
		public List<Tool> createTools() {
			return List.of();
		}

		@Override
		public void close() {
			ATTEMPTS.incrementAndGet();
			throw new IllegalStateException("The factory does not close.");
		}
	}

	private static ToolRegistryService.ToolFactoryConfig named(String name, Class<?> toolClass) {
		ToolRegistryService.ToolFactoryConfig result =
			TypedConfiguration.newConfigItem(ToolRegistryService.ToolFactoryConfig.class);
		result.setName(name);
		result.setImplementation(factory(toolClass));
		return result;
	}

	private static ReflectiveToolFactory.Config factory(Class<?> toolClass) {
		ReflectiveToolFactory.Config result = TypedConfiguration.newConfigItem(ReflectiveToolFactory.Config.class);
		set(result, ReflectiveToolFactory.Config.TOOL_CLASS, toolClass);
		return result;
	}

	private static void set(ConfigurationItem config, String property, Object value) {
		config.update(config.descriptor().getProperty(property), value);
	}

}
