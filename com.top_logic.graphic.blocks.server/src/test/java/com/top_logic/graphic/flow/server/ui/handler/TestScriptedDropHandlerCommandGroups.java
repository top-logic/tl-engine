/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.graphic.flow.server.ui.handler;

import java.util.HashSet;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.graphic.flow.server.ui.FlowChartComponent;
import com.top_logic.graphic.flow.server.ui.ScriptFlowChartBuilder;
import com.top_logic.mig.html.layout.CommandGroupExtractor;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.tool.boundsec.CommandGroupReference;
import com.top_logic.tool.boundsec.CommandHandlerFactory;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;

/**
 * Test that the {@link ScriptedDropHandler.Config#getGroup() command groups} of the drop handlers of
 * a flow chart are available in the role configuration of its view.
 *
 * @see CommandGroupExtractor
 */
@SuppressWarnings("javadoc")
public class TestScriptedDropHandlerCommandGroups extends BasicTestCase {

	/**
	 * A handler for clicks is not checked and therefore offers no command group.
	 */
	public void testWithoutDropHandler() {
		ScriptedClickHandler.Config<?> handler = TypedConfiguration.newConfigItem(ScriptedClickHandler.Config.class);
		handler.setName("click");
		assertAdditionalGroups(handler);
	}

	public void testDefaultGroup() {
		assertAdditionalGroups(drop("drop", null), SimpleBoundCommandGroup.WRITE);
	}

	public void testConfiguredGroup() {
		assertAdditionalGroups(drop("drop", SimpleBoundCommandGroup.DELETE), SimpleBoundCommandGroup.DELETE);
	}

	public void testSeveralHandlers() {
		Set<BoundCommandGroup> groups =
			groups(drop("drop1", null), drop("drop2", SimpleBoundCommandGroup.DELETE));
		groups.removeAll(groups());
		assertEquals(set(SimpleBoundCommandGroup.WRITE, SimpleBoundCommandGroup.DELETE), groups);
	}

	/**
	 * Checks that a flow chart with the given handler has exactly the given groups in addition to
	 * those of a flow chart without handlers.
	 */
	private static void assertAdditionalGroups(ScriptFlowChartBuilder.Config.HandlerDefinition<?> handler,
			BoundCommandGroup... expected) {
		Set<BoundCommandGroup> additional = groups(handler);
		additional.removeAll(groups());
		assertEquals(set(expected), additional);
	}

	private static Set<BoundCommandGroup> groups(ScriptFlowChartBuilder.Config.HandlerDefinition<?>... handlers) {
		ScriptFlowChartBuilder.Config<?> builder = TypedConfiguration.newConfigItem(ScriptFlowChartBuilder.Config.class);
		for (ScriptFlowChartBuilder.Config.HandlerDefinition<?> handler : handlers) {
			builder.getHandlers().put(handler.getName(), handler);
		}
		FlowChartComponent.Config component = TypedConfiguration.newConfigItem(FlowChartComponent.Config.class);
		component.setModelBuilder(builder);
		return new HashSet<>(new CommandGroupExtractor().visit(component).getResult());
	}

	private static ScriptedDropHandler.Config<?> drop(String name, BoundCommandGroup group) {
		ScriptedDropHandler.Config<?> result = TypedConfiguration.newConfigItem(ScriptedDropHandler.Config.class);
		result.setName(name);
		if (group != null) {
			result.update(result.descriptor().getProperty(ScriptedDropHandler.Config.GROUP),
				new CommandGroupReference(group.getID()));
		}
		return result;
	}

	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(ServiceTestSetup
			.createSetup(TestScriptedDropHandlerCommandGroups.class, CommandHandlerFactory.Module.INSTANCE));
	}

}
