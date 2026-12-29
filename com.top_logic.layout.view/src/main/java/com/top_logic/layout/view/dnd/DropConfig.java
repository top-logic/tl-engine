/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.dnd;

import com.top_logic.layout.view.channel.Supplies;
import java.util.List;

import com.top_logic.basic.config.container.ConfigPart;
import com.top_logic.model.search.ui.ScriptContextVariables;
import com.top_logic.basic.config.CommaSeparatedStrings;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.DefaultContainer;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.TreeProperty;
import com.top_logic.layout.form.values.edit.AllInAppImplementations;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.ChannelRefFormat;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.DisabledIf;
import com.top_logic.layout.view.command.InputExecutabilityConfig;
import com.top_logic.layout.view.command.ViewAction;
import com.top_logic.layout.view.command.ViewExecutabilityRule;
import com.top_logic.model.search.expr.config.dom.Expr;

/**
 * Configuration of one {@code <drop>} of an element: what it accepts, when it applies, and what it
 * does.
 *
 * <p>
 * What a drop is made on - the element as a whole, a single item of it, a cell of a grid, or a
 * place in the order of its items - is decided by the element, and so are the objects the drop
 * refers to there: the item dropped onto as its target, the column and row values of the cell
 * dropped onto, the object the dropped objects are inserted under as their parent (in a tree), the
 * item the dropped objects are inserted before. A drop is restricted in three stages, each asked only after the previous one accepted:
 * the {@link #getExecutability() executability} rules decide for the element as a whole over the
 * value of the {@link #getInput() input} channel, and are followed live - while they refuse, the
 * drop is not offered at all; the {@link #getTargetExecutability() target executability} rules
 * decide over the item a drop is made on; the {@link #getRefuseIf() refusal function} decides over
 * the dragged objects and the target together. While the user drags, the first refusal is shown at
 * the target under the pointer, with its reason.
 * </p>
 *
 * <p>
 * The value of the {@link #getInput() input} channel is also a variable of the refusal function
 * and an argument of the {@link #getActions() actions}, under the name of the input, so they can
 * decide over the state of the view: which objects a diagram shows, say. A drop without input has
 * no such variable.
 * </p>
 *
 * @see DropBinding
 */
@TagName(DropConfig.TAG_NAME)
public interface DropConfig extends InputExecutabilityConfig, ConfigPart {

	/** The tag a {@link DropConfig} is written with in a list of drops. */
	String TAG_NAME = "drop";

	/** Configuration name for {@link #getAccept()}. */
	String ACCEPT = "accept";

	/** Configuration name for {@link #getTargetChannel()}. */
	String TARGET_CHANNEL = "target-channel";

	/** Configuration name for {@link #getParentChannel()}. */
	String PARENT_CHANNEL = "parent-channel";

	/** Configuration name for {@link #getBeforeChannel()}. */
	String BEFORE_CHANNEL = "before-channel";

	/** Configuration name for {@link #getColumnChannel()}. */
	String COLUMN_CHANNEL = "column-channel";

	/** Configuration name for {@link #getRowChannel()}. */
	String ROW_CHANNEL = "row-channel";

	/** Configuration name for {@link #getTargetExecutability()}. */
	String TARGET_EXECUTABILITY = "target-executability";

	/** Configuration name for {@link #getRefuseIf()}. */
	String REFUSE_IF = "refuse-if";

	/** Configuration name for {@link #getActions()}. */
	String ACTIONS = "actions";

	/** Configuration name for {@link #getAs()}. */
	String AS = "as";

	/** Configuration name for {@link #getPathsAs()}. */
	String PATHS_AS = "paths-as";

	/** Configuration name for {@link #getTargetAs()}. */
	String TARGET_AS = "target-as";

	/** Configuration name for {@link #getParentAs()}. */
	String PARENT_AS = "parent-as";

	/** Configuration name for {@link #getBeforeAs()}. */
	String BEFORE_AS = "before-as";

	/** Configuration name for {@link #getColumnAs()}. */
	String COLUMN_AS = "column-as";

	/** Configuration name for {@link #getRowAs()}. */
	String ROW_AS = "row-as";

	/** Configuration name for {@link #getXAs()}. */
	String X_AS = "x-as";

	/** Configuration name for {@link #getYAs()}. */
	String Y_AS = "y-as";

	/** Name of the argument holding the dropped objects when no other {@link #getAs() name} is given. */
	String OBJECTS_ARGUMENT = "objects";

	/**
	 * The name of the argument holding the dropped objects, the main argument of the
	 * {@link #getActions() actions} and a variable of the {@link #getRefuseIf() refusal function}.
	 *
	 * <p>
	 * Without a name, the argument is called {@value #OBJECTS_ARGUMENT}.
	 * </p>
	 */
	@Name(AS)
	@Nullable
	String getAs();

	/**
	 * The name of the argument holding the paths of the dropped objects in the tree they are dragged
	 * from.
	 *
	 * <p>
	 * Without a name, the argument is called {@value DropArguments#PATHS}. It holds a list for each
	 * dropped object, in the same order as the objects: the objects from the topmost displayed node
	 * down to the dropped object, which tells the places of an object displayed at several places of
	 * the tree apart. A root that the tree hides is not part of a path. The path of an object dragged
	 * from an element that displays no tree, such as a table or a data grid, consists of that object
	 * only.
	 * </p>
	 */
	@Name(PATHS_AS)
	@Nullable
	String getPathsAs();

	/**
	 * The name of the argument holding the item the drop is made onto.
	 *
	 * <p>
	 * Without a name, the argument is called {@value DropArguments#TARGET}. Only a drop on the
	 * element as a whole or onto a single item has a target; naming it for any other drop is a
	 * configuration error.
	 * </p>
	 */
	@Name(TARGET_AS)
	@Nullable
	String getTargetAs();

	/**
	 * The name of the argument holding the object the dropped objects are inserted under.
	 *
	 * <p>
	 * Without a name, the argument is called {@value DropArguments#PARENT}. Only an insertion into a
	 * tree has a parent; naming it for any other drop is a configuration error.
	 * </p>
	 */
	@Name(PARENT_AS)
	@Nullable
	String getParentAs();

	/**
	 * The name of the argument holding the item the dropped objects are inserted before.
	 *
	 * <p>
	 * Without a name, the argument is called {@value DropArguments#BEFORE}. Only an insertion has
	 * such an item; naming it for any other drop is a configuration error.
	 * </p>
	 */
	@Name(BEFORE_AS)
	@Nullable
	String getBeforeAs();

	/**
	 * The name of the argument holding the column value of the cell the drop is made onto.
	 *
	 * <p>
	 * Without a name, the argument is called {@value DropArguments#COLUMN}. Only a drop onto a cell
	 * of a grid has a column value; naming it for any other drop is a configuration error.
	 * </p>
	 */
	@Name(COLUMN_AS)
	@Nullable
	String getColumnAs();

	/**
	 * The name of the argument holding the row value of the cell the drop is made onto.
	 *
	 * <p>
	 * Without a name, the argument is called {@value DropArguments#ROW}. Only a drop onto a cell of
	 * a grid has a row value, which is {@code null} in a grid without rows; naming it for any other
	 * drop is a configuration error.
	 * </p>
	 */
	@Name(ROW_AS)
	@Nullable
	String getRowAs();

	/**
	 * The name of the argument holding the horizontal coordinate of the point the drop is made at.
	 *
	 * <p>
	 * Without a name, the argument is called {@value DropArguments#X}. An element displaying its
	 * items on a surface - a diagram - reports the point in the coordinate system of the target:
	 * relative to the upper left corner of the item dropped onto, or to the origin of the surface
	 * for a drop on the element as a whole, in the units of the surface, independent of zoom and
	 * scrolling. An element without a surface - a table, a tree, a data grid - reports no point; the
	 * argument is {@code null} there. Only a drop on the element as a whole or onto a single item
	 * has a point; naming it for any other drop is a configuration error.
	 * </p>
	 */
	@Name(X_AS)
	@Nullable
	String getXAs();

	/**
	 * The name of the argument holding the vertical coordinate of the point the drop is made at.
	 *
	 * <p>
	 * Without a name, the argument is called {@value DropArguments#Y}. The coordinate grows
	 * downwards; otherwise it is reported as the horizontal one, see {@link #getXAs()}.
	 * </p>
	 */
	@Name(Y_AS)
	@Nullable
	String getYAs();

	/**
	 * The {@link DragConfig#getKind() kinds} of the drags this drop accepts.
	 *
	 * <p>
	 * Empty (default), the drop accepts every drag, of any kind or none. Otherwise it accepts
	 * exactly the drags of a listed kind; a drag without a kind is then refused. The client is told
	 * the accepted kinds, so a drag the drop cannot take is not offered to it in the first place.
	 * Which objects the drop takes beyond that - for instance only those of a certain model type -
	 * is decided by the {@link #getRefuseIf() refusal function}.
	 * </p>
	 */
	@Name(ACCEPT)
	@Format(CommaSeparatedStrings.class)
	List<String> getAccept();

	/**
	 * A {@link ViewChannel} the target item is written to before the {@link #getActions() actions}
	 * run.
	 *
	 * <p>
	 * The actions see the target as an argument (see {@link #getTargetAs()}); the channel is for
	 * what has to see it as the state of the view, such as a dialog bound to it. Unset (default)
	 * leaves the target unpublished. A drop on the element as a whole has no target
	 * item, and writes {@code null} where a channel is declared anyway. An insertion has no target
	 * item either, but the item it inserts before, see {@link #getBeforeChannel()}; declaring a
	 * target channel there is a configuration error.
	 * </p>
	 */
	@Name(TARGET_CHANNEL)
	@Format(ChannelRefFormat.class)
	@Nullable
	ChannelRef getTargetChannel();

	/**
	 * A {@link ViewChannel} the object the dropped objects are inserted under is written to before
	 * the {@link #getActions() actions} run.
	 *
	 * <p>
	 * The actions see the parent as an argument (see {@link #getParentAs()}); the channel publishes
	 * it as the state of the view.
	 * Only an insertion into a tree has such a parent: the object whose children the dropped
	 * objects become, which is the object the tree is built from for an insertion among the
	 * top-level nodes - or {@code null} where that object is displayed as a node itself. Declaring
	 * this channel for any other drop, including an insertion into a flat list, is a configuration
	 * error. Unset (default) leaves the parent unpublished.
	 * </p>
	 */
	@Name(PARENT_CHANNEL)
	@Format(ChannelRefFormat.class)
	@Nullable
	ChannelRef getParentChannel();

	/**
	 * A {@link ViewChannel} the item the dropped objects are inserted before is written to before
	 * the {@link #getActions() actions} run.
	 *
	 * <p>
	 * The actions see the item as an argument (see {@link #getBeforeAs()}); the channel publishes it
	 * as the state of the view.
	 * Only an insertion - a drop at a place in the order of the items - has such an item; it is
	 * {@code null} for an insertion at the end. Declaring this channel for any other drop is a
	 * configuration error. Unset (default) leaves the item unpublished.
	 * </p>
	 */
	@Name(BEFORE_CHANNEL)
	@Format(ChannelRefFormat.class)
	@Nullable
	ChannelRef getBeforeChannel();

	/**
	 * A {@link ViewChannel} the column value of the cell the drop is made onto is written to before
	 * the {@link #getActions() actions} run.
	 *
	 * <p>
	 * The actions see the column value as an argument (see {@link #getColumnAs()}); the channel
	 * publishes it as the state of the view. Only a drop onto a cell of a grid has a column value;
	 * declaring this channel for any other drop is a configuration error. Unset (default) leaves the
	 * column value unpublished.
	 * </p>
	 */
	@Name(COLUMN_CHANNEL)
	@Format(ChannelRefFormat.class)
	@Nullable
	ChannelRef getColumnChannel();

	/**
	 * A {@link ViewChannel} the row value of the cell the drop is made onto is written to before the
	 * {@link #getActions() actions} run.
	 *
	 * <p>
	 * The actions see the row value as an argument (see {@link #getRowAs()}); the channel publishes
	 * it as the state of the view. Only a drop onto a cell of a grid has a row value, which is
	 * {@code null} in a grid without rows; declaring this channel for any other drop is a
	 * configuration error. Unset (default) leaves the row value unpublished.
	 * </p>
	 */
	@Name(ROW_CHANNEL)
	@Format(ChannelRefFormat.class)
	@Nullable
	ChannelRef getRowChannel();

	/**
	 * Rules deciding on which items the drop may be made, each target item being the input they
	 * decide over.
	 *
	 * <p>
	 * A script rule sees the target item as the variable {@value DropArguments#TARGET}, or by the
	 * name given with {@link #getTargetAs()}. Only a drop onto a single item has a target to decide
	 * over; declaring rules here for any other drop, including a drop onto a cell of a grid, is a
	 * configuration error. Empty (default) accepts every item.
	 * </p>
	 */
	@Name(TARGET_EXECUTABILITY)
	@Supplies(value = DropArguments.TARGET, renamedBy = TARGET_AS)
	@EntryTag(RULE)
	List<PolymorphicConfiguration<? extends ViewExecutabilityRule>> getTargetExecutability();

	/**
	 * TL-Script computing why a drop must not be made, from the dragged objects and the objects the
	 * drop refers to at its place.
	 *
	 * <p>
	 * Uses the arguments of the drop as variables, without declaring them: the list of dragged
	 * objects ({@value #OBJECTS_ARGUMENT}, see {@link #getAs()}), their paths in the tree they are
	 * dragged from ({@value DropArguments#PATHS}, see {@link #getPathsAs()}) and the objects the
	 * drop refers to, which depend on what the drop is made on. A drop on the element as a whole
	 * or onto a single item has the target ({@value DropArguments#TARGET}, see
	 * {@link #getTargetAs()}), which is the item dropped onto, or {@code null} for a drop on the
	 * element as a whole; an insertion into a list has the item the objects are inserted before
	 * ({@value DropArguments#BEFORE}, see {@link #getBeforeAs()}), which is {@code null} for an
	 * insertion at the end; an insertion into a tree has in addition the object the objects are
	 * inserted under ({@value DropArguments#PARENT}, see {@link #getParentAs()}). A drop onto a
	 * cell of a grid has instead of a target the column value ({@value DropArguments#COLUMN}, see
	 * {@link #getColumnAs()}) and the row value ({@value DropArguments#ROW}, see
	 * {@link #getRowAs()}) of the cell. A drop on the element as a whole, onto a single item or
	 * onto a cell has in addition the coordinates of the point it is made at
	 * ({@value DropArguments#X} and {@value DropArguments#Y}, see {@link #getXAs()} and
	 * {@link #getYAs()}), which are {@code null} where the element reports no point. A drop with
	 * an {@link #getInput() input} has in addition the value of the input channel, under the name
	 * of the input.
	 * </p>
	 *
	 * <p>
	 * No value or <code>false</code> accepts the drop, <code>true</code> refuses it with a generic
	 * reason, a resource key or a text refuses it with that reason - the same interpretation as
	 * the {@link DisabledIf.Config disabled-if} rule. Unset (default) refuses nothing.
	 * </p>
	 */
	@Name(REFUSE_IF)
	@ScriptContextVariables(DropArguments.Variables.class)
	Expr getRefuseIf();

	/**
	 * The chain of actions applying the drop.
	 *
	 * <p>
	 * The actions run with the arguments of the drop: the dropped objects as main argument (see
	 * {@link #getAs()}), their paths (see {@link #getPathsAs()}) and the objects the drop refers to at
	 * its place, together with the value of the {@link #getInput() input}, see {@link #getRefuseIf()}.
	 * </p>
	 */
	@Name(ACTIONS)
	@DefaultContainer
	@Options(fun = AllInAppImplementations.class)
	@TreeProperty
	List<PolymorphicConfiguration<? extends ViewAction>> getActions();

}
