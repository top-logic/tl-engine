/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.mig.html.layout;

import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.defaults.FormattedDefault;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.tool.boundsec.CommandGroupReference;
import com.top_logic.tool.boundsec.CommandHandler;
import com.top_logic.tool.boundsec.CommandHandlerFactory;
import com.top_logic.tool.boundsec.OperationSecurityConfig;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;

/**
 * Test for {@link CommandGroupExtractor} with operations configured by
 * {@link OperationSecurityConfig}.
 */
@SuppressWarnings("javadoc")
public class TestCommandGroupExtractor extends BasicTestCase {

	/**
	 * Operation without default group.
	 */
	public interface Operation extends OperationSecurityConfig, NamedConfigMandatory {

		void setGroup(CommandGroupReference value);

		List<CommandHandler.Config> getFollowUpCommands();

		Operation getFollowUpOperation();

		void setFollowUpOperation(Operation value);

	}

	/**
	 * Operation with a default group.
	 */
	public interface WritingOperation extends Operation {

		@Override
		@FormattedDefault(SimpleBoundCommandGroup.WRITE_NAME)
		CommandGroupReference getGroup();

	}

	/**
	 * Operation inheriting the default group.
	 */
	public interface SpecialWritingOperation extends WritingOperation {
		// No additional properties.
	}

	/**
	 * Configuration part of a component that contains operations.
	 */
	public interface Part extends ConfigurationItem {

		@Key(NamedConfigMandatory.NAME_ATTRIBUTE)
		Map<String, Operation> getOperations();

	}

	/**
	 * Configuration of a component with operations.
	 */
	public interface ComponentConfig extends LayoutComponent.Config {

		List<Operation> getOperations();

		Part getPart();

		void setPart(Part value);

	}

	public void testNoOperation() {
		assertGroups(component());
	}

	public void testConfiguredGroup() {
		ComponentConfig component = component();
		component.getOperations().add(operation(Operation.class, SimpleBoundCommandGroup.DELETE));
		assertGroups(component, SimpleBoundCommandGroup.DELETE);
	}

	public void testDefaultGroup() {
		ComponentConfig component = component();
		component.getOperations().add(operation(WritingOperation.class, null));
		assertGroups(component, SimpleBoundCommandGroup.WRITE);
	}

	public void testInheritedDefaultGroup() {
		ComponentConfig component = component();
		component.getOperations().add(operation(SpecialWritingOperation.class, null));
		assertGroups(component, SimpleBoundCommandGroup.WRITE);
	}

	/**
	 * The default is not offered, if the operation uses another group.
	 */
	public void testOverriddenDefaultGroup() {
		ComponentConfig component = component();
		component.getOperations().add(operation(WritingOperation.class, SimpleBoundCommandGroup.DELETE));
		assertGroups(component, SimpleBoundCommandGroup.DELETE);
	}

	/**
	 * An operation with a group that does not exist offers nothing.
	 */
	public void testUnknownGroup() {
		ComponentConfig component = component();
		Operation unknown = operation(Operation.class, null);
		unknown.setGroup(new CommandGroupReference("TestCommandGroupExtractor.unknown"));
		component.getOperations().add(unknown);
		assertGroups(component);
	}

	public void testSeveralOperations() {
		ComponentConfig component = component();
		component.getOperations().add(operation(WritingOperation.class, null));
		component.getOperations().add(operation(WritingOperation.class, null));
		component.getOperations().add(operation(Operation.class, SimpleBoundCommandGroup.DELETE));
		assertGroups(component, SimpleBoundCommandGroup.WRITE, SimpleBoundCommandGroup.DELETE);
	}

	public void testOperationInSubConfiguration() {
		ComponentConfig component = component();
		Part part = TypedConfiguration.newConfigItem(Part.class);
		part.getOperations().put("op", operation(WritingOperation.class, null));
		component.setPart(part);
		assertGroups(component, SimpleBoundCommandGroup.WRITE);
	}

	/**
	 * Commands and operations within an operation are found.
	 */
	public void testOperationContents() {
		CommandHandler.Config command = TypedConfiguration.newConfigItem(CommandHandler.Config.class);
		command.update(command.descriptor().getProperty(CommandHandler.Config.GROUP_PROPERTY),
			reference(SimpleBoundCommandGroup.CREATE));

		Operation operation = operation(WritingOperation.class, null);
		operation.getFollowUpCommands().add(command);
		operation.setFollowUpOperation(operation(Operation.class, SimpleBoundCommandGroup.DELETE));

		ComponentConfig component = component();
		component.getOperations().add(operation);
		assertGroups(component, SimpleBoundCommandGroup.WRITE, SimpleBoundCommandGroup.CREATE,
			SimpleBoundCommandGroup.DELETE);
	}

	/**
	 * The operations of a child component belong to the child only.
	 */
	public void testOperationInChildComponent() {
		ComponentConfig child = component();
		child.getOperations().add(operation(WritingOperation.class, null));
		Layout.Config parent = TypedConfiguration.newConfigItem(Layout.Config.class);
		parent.getComponents().add(child);

		assertGroups(parent);
		assertGroups(child, SimpleBoundCommandGroup.WRITE);
	}

	/**
	 * Checks the extracted groups. {@link SimpleBoundCommandGroup#READ} is always contained.
	 */
	private static void assertGroups(LayoutComponent.Config component, BoundCommandGroup... expected) {
		Set<BoundCommandGroup> expectedGroups = set(expected);
		expectedGroups.add(SimpleBoundCommandGroup.READ);
		assertEquals(expectedGroups, new CommandGroupExtractor().visit(component).getResult());
	}

	private static ComponentConfig component() {
		return TypedConfiguration.newConfigItem(ComponentConfig.class);
	}

	private static <O extends Operation> O operation(Class<O> type, BoundCommandGroup group) {
		O result = TypedConfiguration.newConfigItem(type);
		result.setName("op");
		if (group != null) {
			result.setGroup(reference(group));
		}
		return result;
	}

	private static CommandGroupReference reference(BoundCommandGroup group) {
		return new CommandGroupReference(group.getID());
	}

	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(TestCommandGroupExtractor.class, CommandHandlerFactory.Module.INSTANCE));
	}

}
