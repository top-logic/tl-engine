/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.providers;

import java.util.HashSet;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.layout.table.component.ComponentTableConfig;
import com.top_logic.layout.table.component.TableComponent;
import com.top_logic.layout.tree.component.TreeComponent;
import com.top_logic.mig.html.layout.CommandGroupExtractor;
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.tool.boundsec.CommandGroupReference;
import com.top_logic.tool.boundsec.CommandHandlerFactory;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;

/**
 * Test that the {@link DropSecurityConfig#getGroup() command groups} of the drops configured in a
 * table or tree are available in the role configuration of its view.
 *
 * @see CommandGroupExtractor
 */
@SuppressWarnings("javadoc")
public class TestDropCommandGroups extends BasicTestCase {

	/** Name of the property {@link TableComponent.Config#getTable()}. */
	private static final String TABLE_PROPERTY = "table";

	public void testTableDrop() throws ConfigurationException {
		assertTableDrop(TableDropTargetByExpression.class);
	}

	public void testGridDrop() throws ConfigurationException {
		assertTableDrop(GridDropTargetByExpression.class);
	}

	public void testTreeTableDrop() throws ConfigurationException {
		assertTableDrop(TreeTableDropTargetByExpression.class);
	}

	public void testOntoTreeDrop() throws ConfigurationException {
		assertTreeDrop(OntoTreeDropByExpression.class);
	}

	public void testOrderedTreeDrop() throws ConfigurationException {
		assertTreeDrop(OrderedTreeDropByExpression.class);
	}

	public void testSeveralDrops() throws ConfigurationException {
		assertAdditionalGroups(
			table(drop(TableDropTargetByExpression.class, null),
				drop(TableDropTargetByExpression.class, SimpleBoundCommandGroup.DELETE)),
			table(), SimpleBoundCommandGroup.WRITE, SimpleBoundCommandGroup.DELETE);
	}

	/**
	 * Since a drop is always checked, its command group cannot be cleared.
	 */
	public void testGroupIsRequired() throws ConfigurationException {
		DropTargetByExpressionConfig drop = drop(TableDropTargetByExpression.class, null);
		try {
			drop.update(drop.descriptor().getProperty(DropSecurityConfig.GROUP), null);
		} catch (IllegalArgumentException ex) {
			assertEquals(SimpleBoundCommandGroup.WRITE, drop.getGroup().resolve());
			return;
		}
		fail("Drop without command group accepted.");
	}

	private void assertTableDrop(Class<? extends TableDropTargetByExpression> dropClass)
			throws ConfigurationException {
		assertAdditionalGroups(table(drop(dropClass, null)), table(), SimpleBoundCommandGroup.WRITE);
		assertAdditionalGroups(table(drop(dropClass, SimpleBoundCommandGroup.DELETE)), table(),
			SimpleBoundCommandGroup.DELETE);
	}

	private void assertTreeDrop(Class<? extends TreeDropTargetByExpression> dropClass)
			throws ConfigurationException {
		assertAdditionalGroups(tree(drop(dropClass, null)), tree(), SimpleBoundCommandGroup.WRITE);
		assertAdditionalGroups(tree(drop(dropClass, SimpleBoundCommandGroup.DELETE)), tree(),
			SimpleBoundCommandGroup.DELETE);
	}

	/**
	 * Checks that the component with drops has exactly the given groups in addition to those of the
	 * same component without drops.
	 */
	private static void assertAdditionalGroups(LayoutComponent.Config withDrops, LayoutComponent.Config withoutDrops,
			BoundCommandGroup... expected) {
		Set<BoundCommandGroup> additional = new HashSet<>(groups(withDrops));
		additional.removeAll(groups(withoutDrops));
		assertEquals(set(expected), additional);
	}

	private static Set<BoundCommandGroup> groups(LayoutComponent.Config component) {
		return new CommandGroupExtractor().visit(component).getResult();
	}

	private static TableComponent.Config table(DropTargetByExpressionConfig... drops) {
		ComponentTableConfig table = TypedConfiguration.newConfigItem(ComponentTableConfig.class);
		for (DropTargetByExpressionConfig drop : drops) {
			table.getDropTargets().add((TableDropTargetByExpression.Config) drop);
		}
		TableComponent.Config result = TypedConfiguration.newConfigItem(TableComponent.Config.class);
		result.update(result.descriptor().getProperty(TABLE_PROPERTY), table);
		return result;
	}

	private static TreeComponent.Config tree(DropTargetByExpressionConfig... drops) {
		TreeComponent.Config result = TypedConfiguration.newConfigItem(TreeComponent.Config.class);
		for (DropTargetByExpressionConfig drop : drops) {
			result.getDropTargets().add((TreeDropTargetByExpression.Config) drop);
		}
		return result;
	}

	private static DropTargetByExpressionConfig drop(Class<?> dropClass, BoundCommandGroup group)
			throws ConfigurationException {
		DropTargetByExpressionConfig result =
			(DropTargetByExpressionConfig) TypedConfiguration.createConfigItemForImplementationClass(dropClass);
		if (group != null) {
			result.update(result.descriptor().getProperty(DropSecurityConfig.GROUP),
				new CommandGroupReference(group.getID()));
		}
		return result;
	}

	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(TestDropCommandGroups.class, CommandHandlerFactory.Module.INSTANCE));
	}

}
