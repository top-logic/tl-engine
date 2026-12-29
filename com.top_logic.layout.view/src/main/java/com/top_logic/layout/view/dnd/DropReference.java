/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.dnd;

import java.util.List;
import java.util.function.Function;

import com.top_logic.layout.react.control.dnd.DropCell;
import com.top_logic.layout.react.control.dnd.DropLocation;
import com.top_logic.layout.view.channel.ChannelRef;

/**
 * One value a drop refers to at its {@link DropLocation}, such as the item dropped onto, the column
 * of the cell dropped onto, the item the dropped objects are inserted before, or a coordinate of
 * the point the drop is made at.
 *
 * <p>
 * The references of a drop are fixed by its {@link DropSignature}. Each reference is an argument of
 * the {@link DropOperationConfig#getRefuseIf() refusal function} and of the action chain of the drop, named
 * {@link #defaultName()} or by the name the drop gives it under {@link #nameProperty()},
 * see {@link DropArguments}. An object (rather than a coordinate of the point the drop is made at) is
 * written to the channel the drop declares for it under {@link #channelProperty()} before
 * the action chain runs.
 * </p>
 *
 * @param defaultName
 *        The name of the argument holding the reference when the drop gives it no other.
 * @param nameProperty
 *        The name of the {@link DropOperationConfig} property naming the argument.
 * @param name
 *        Reads the name declared under {@code nameProperty} from a drop configuration,
 *        {@code null} if none is declared.
 * @param channelProperty
 *        The name of the {@link DropOperationConfig} property declaring the channel this reference is
 *        written to, {@code null} for a coordinate, which is an argument only.
 * @param channel
 *        Reads the channel declared under {@code channelProperty} from a drop configuration,
 *        {@code null} if none is declared.
 * @param value
 *        The value referred to at a location, {@code null} where the location refers to none.
 */
public record DropReference(String defaultName, String nameProperty, Function<DropOperationConfig, String> name,
		String channelProperty, Function<DropOperationConfig, ChannelRef> channel, Function<DropLocation, Object> value) {

	/**
	 * The item a drop is made onto: the {@link DropLocation.Onto#target() target} of an
	 * {@link DropLocation.Onto} location, {@code null} at any other location.
	 */
	public static final DropReference TARGET = new DropReference(DropArguments.TARGET, DropOperationConfig.TARGET_AS,
		DropOperationConfig::getTargetAs, DropOperationConfig.TARGET_CHANNEL,
		DropOperationConfig::getTargetChannel,
		location -> location instanceof DropLocation.Onto onto ? onto.target() : null);

	/**
	 * The object the dropped objects are inserted under: the {@link DropLocation.Insert#parent()
	 * parent} of an {@link DropLocation.Insert} location, {@code null} at any other location.
	 */
	public static final DropReference PARENT = new DropReference(DropArguments.PARENT, DropOperationConfig.PARENT_AS,
		DropOperationConfig::getParentAs, DropOperationConfig.PARENT_CHANNEL,
		DropOperationConfig::getParentChannel,
		location -> location instanceof DropLocation.Insert insert ? insert.parent() : null);

	/**
	 * The item the dropped objects are inserted before: the {@link DropLocation.Insert#before()
	 * before} item of an {@link DropLocation.Insert} location, {@code null} for an insertion at the
	 * end and at any other location.
	 */
	public static final DropReference BEFORE = new DropReference(DropArguments.BEFORE, DropOperationConfig.BEFORE_AS,
		DropOperationConfig::getBeforeAs, DropOperationConfig.BEFORE_CHANNEL,
		DropOperationConfig::getBeforeChannel,
		location -> location instanceof DropLocation.Insert insert ? insert.before() : null);

	/**
	 * The column value of the cell of a grid a drop is made onto: the {@link DropCell#column() column}
	 * of the {@link DropCell} an {@link DropLocation.Onto} location targets, {@code null} at any
	 * other location.
	 */
	public static final DropReference COLUMN = new DropReference(DropArguments.COLUMN, DropOperationConfig.COLUMN_AS,
		DropOperationConfig::getColumnAs, DropOperationConfig.COLUMN_CHANNEL,
		DropOperationConfig::getColumnChannel,
		DropCell::columnAt);

	/**
	 * The row value of the cell of a grid a drop is made onto: the {@link DropCell#row() row} of the
	 * {@link DropCell} an {@link DropLocation.Onto} location targets, {@code null} in a grid without
	 * rows and at any other location.
	 */
	public static final DropReference ROW = new DropReference(DropArguments.ROW, DropOperationConfig.ROW_AS,
		DropOperationConfig::getRowAs, DropOperationConfig.ROW_CHANNEL,
		DropOperationConfig::getRowChannel,
		DropCell::rowAt);

	/**
	 * The horizontal coordinate of the {@link DropLocation#point() point} a drop is made at,
	 * {@code null} where the location has no point.
	 */
	public static final DropReference X = new DropReference(DropArguments.X, DropOperationConfig.X_AS,
		DropOperationConfig::getXAs, null, config -> null,
		location -> location.point() == null ? null : Double.valueOf(location.point().x()));

	/**
	 * The vertical coordinate of the {@link DropLocation#point() point} a drop is made at,
	 * {@code null} where the location has no point.
	 */
	public static final DropReference Y = new DropReference(DropArguments.Y, DropOperationConfig.Y_AS,
		DropOperationConfig::getYAs, null, config -> null,
		location -> location.point() == null ? null : Double.valueOf(location.point().y()));

	/**
	 * All references a {@link DropOperationConfig} can declare a channel or a name for.
	 *
	 * <p>
	 * A drop declaring the channel or the name of a reference its {@link DropSignature}
	 * does not have is a configuration error, see
	 * {@link DeclaredDrop#compile(com.top_logic.basic.config.InstantiationContext, DropOperationConfig, DropSignature)}.
	 * </p>
	 */
	public static final List<DropReference> ALL = List.of(TARGET, PARENT, BEFORE, COLUMN, ROW, X, Y);

}
