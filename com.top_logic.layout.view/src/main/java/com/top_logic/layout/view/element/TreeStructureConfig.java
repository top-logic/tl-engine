/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.util.Collection;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.NonNullable;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.config.constraint.annotation.Constraint;
import com.top_logic.basic.config.constraint.impl.NonNegative;
import com.top_logic.layout.view.channel.InputFunction;
import com.top_logic.layout.view.channel.Inputs;
import com.top_logic.layout.view.channel.ItemFunction;
import com.top_logic.layout.view.channel.Supplies;

/**
 * Configuration of an element displaying a tree of objects: the object the tree is built from and
 * the TL-Script functions computing the children of an object and what holds an object.
 *
 * <p>
 * The functions see the values of the element's {@link Inputs#getInputs() inputs} as variables
 * named after their channels, or by their <code>as</code> names; the functions evaluated for a node
 * see the node as the variable {@value NodeAsConfig#DEFAULT_NODE_AS}, or by the name given with
 * {@value NodeAsConfig#NODE_AS}.
 * </p>
 *
 * @see TreeFunctions
 */
public interface TreeStructureConfig extends ConfigurationItem, NodeAsConfig {

	/** Configuration name for {@link #getRoot()}. */
	String ROOT = "root";

	/** Configuration name for {@link #getChildren()}. */
	String CHILDREN = "children";

	/** Configuration name for {@link #getParents()}. */
	String PARENTS = "parents";

	/** Configuration name for {@link #getCanExpandAll()}. */
	String CAN_EXPAND_ALL = "canExpandAll";

	/** Configuration name for {@link #getInitialExpansionDepth()}. */
	String INITIAL_EXPANSION_DEPTH = "initial-expansion-depth";

	/** Default value of {@link #getInitialExpansionDepth()}: the top-level nodes are open. */
	int DEFAULT_INITIAL_EXPANSION_DEPTH = 1;

	/**
	 * TL-Script expression computing the object the tree is built from.
	 *
	 * <p>
	 * The expression sees the values of the inputs as variables named after their channels, or by
	 * their <code>as</code> names, and returns a single object. The object itself is not displayed,
	 * its children are the top-level nodes.
	 * </p>
	 */
	@Name(ROOT)
	@Mandatory
	@NonNullable
	PolymorphicConfiguration<? extends InputFunction> getRoot();

	/**
	 * TL-Script expression computing the children of a node.
	 *
	 * <p>
	 * The expression sees the values of the inputs as variables named after their channels, or by
	 * their <code>as</code> names, and the business object of the node as the variable
	 * {@value NodeAsConfig#DEFAULT_NODE_AS}, or by the name given with
	 * {@value NodeAsConfig#NODE_AS}. It returns a {@link Collection} of child business objects:
	 * </p>
	 *
	 * <pre>
	 * $node.get(`my:Folder#children`)
	 * </pre>
	 */
	@Name(CHILDREN)
	@Mandatory
	@NonNullable
	@Supplies(value = NodeAsConfig.DEFAULT_NODE_AS, renamedBy = NodeAsConfig.NODE_AS)
	PolymorphicConfiguration<? extends ItemFunction> getChildren();

	/**
	 * Optional TL-Script expression computing what holds an object in the tree.
	 *
	 * <p>
	 * The expression sees the values of the inputs as variables named after their channels, or by
	 * their <code>as</code> names, and the object as the variable
	 * {@value NodeAsConfig#DEFAULT_NODE_AS}, or by the name given with
	 * {@value NodeAsConfig#NODE_AS}. It returns the object whose child list holds it, or
	 * the collection of all these objects where an object is displayed at several places - nothing
	 * for the object the tree is built from, and for an object belonging to no tree at all.
	 * </p>
	 *
	 * <p>
	 * It is how the node of an object written to the selection channel is found: the tree walks
	 * from the object up to the one it is built from and descends along that chain, computing only
	 * the child lists on the way. Of several objects holding it, the first one leading to a place in
	 * the tree is taken. Without it the node is searched for, which computes the child list
	 * of every node passed on the way - affordable for a tree of small extent, not for a large or an
	 * unbounded one.
	 * </p>
	 */
	@Name(PARENTS)
	@Supplies(value = NodeAsConfig.DEFAULT_NODE_AS, renamedBy = NodeAsConfig.NODE_AS)
	PolymorphicConfiguration<? extends ItemFunction> getParents();

	/**
	 * Whether the tree supports expand-all.
	 */
	@Name(CAN_EXPAND_ALL)
	@BooleanDefault(true)
	boolean getCanExpandAll();

	/**
	 * How many levels of the tree are open when it is displayed.
	 *
	 * <p>
	 * {@code 0} shows the top-level nodes closed, {@code 1} (the default) opens them, so that their
	 * children are displayed, {@code 2} opens these children as well, and so on. The children of
	 * the nodes opened this way are computed when the tree is built.
	 * </p>
	 *
	 * <p>
	 * The depth applies when the tree is built, and when it is built anew from another root object:
	 * the tree then starts afresh, whatever the user opened or closed in the tree before. A tree
	 * built anew from the same root object keeps the nodes the user opened or closed as they were,
	 * and opens only the nodes of objects it had no node for down to the depth.
	 * </p>
	 */
	@Name(INITIAL_EXPANSION_DEPTH)
	@IntDefault(DEFAULT_INITIAL_EXPANSION_DEPTH)
	@Constraint(NonNegative.class)
	int getInitialExpansionDepth();

}
