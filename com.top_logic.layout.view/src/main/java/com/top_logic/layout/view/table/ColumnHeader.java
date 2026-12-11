/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import java.util.function.Supplier;
import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.listener.Registration;
import com.top_logic.layout.view.channel.ChannelInputs;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.model.annotate.ui.ValueColor;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.table.Column;
import com.top_logic.table.impl.DelegatingColumn;

/**
 * What the heading of a column shows beyond its label: the color role it is tinted in and the CSS
 * class it carries, computed from the values of channels.
 *
 * <p>
 * Role and class are evaluated anew whenever the heading is displayed; the header keeps no value of
 * its own. It names the channels it reads, so that the table {@link #observe(List, Runnable)
 * follows} them and sends the headings again when one of them takes a new value, without the
 * column being built again.
 * </p>
 *
 * @see Column#headerRole()
 * @see Column#headerClass()
 */
public final class ColumnHeader {

	/**
	 * The heading without a color role and without a CSS class of its own.
	 */
	public static final ColumnHeader NONE = new ColumnHeader(null, null, List.of());

	/** The function computing the role, {@code null} for none. */
	private final Supplier<Object> _role;

	/** The function computing the class, {@code null} for none. */
	private final Supplier<Object> _cssClass;

	/** The channels whose values the functions read. */
	private final List<ViewChannel> _channels;

	private ColumnHeader(Supplier<Object> role, Supplier<Object> cssClass, List<ViewChannel> channels) {
		_role = role;
		_cssClass = cssClass;
		_channels = channels;
	}

	/**
	 * The heading whose role and class the given functions compute from the values of the given
	 * channels.
	 *
	 * @param role
	 *        The function computing the color role from the current values of the given channels,
	 *        see {@link AbstractColumnDeclaration#valueColor(Object)}; {@code null} for none.
	 * @param cssClass
	 *        The function computing the CSS class from the current values of the given channels,
	 *        see {@link AbstractColumnDeclaration#cssClass(Object)}; {@code null} for none.
	 * @param inputs
	 *        The channels whose current values the functions read.
	 * @return {@link #NONE} where neither function is given.
	 */
	public static ColumnHeader of(Supplier<Object> role, Supplier<Object> cssClass, List<ViewChannel> inputs) {
		if (role == null && cssClass == null) {
			return NONE;
		}
		return new ColumnHeader(role, cssClass, List.copyOf(inputs));
	}

	/**
	 * The color role of the heading for the current values of its {@link #channels()},
	 * {@code null} for none and where the script reads a value the user must not read
	 * ({@link ReadDenied}).
	 */
	public ValueColor role() {
		if (_role == null) {
			return null;
		}
		return ReadDenied.orElse(() -> AbstractColumnDeclaration.valueColor(_role.get()), null);
	}

	/**
	 * The CSS class of the heading for the current values of its {@link #channels()}, {@code null}
	 * for none and where the script reads a value the user must not read ({@link ReadDenied}).
	 */
	public String cssClass() {
		if (_cssClass == null) {
			return null;
		}
		return ReadDenied.orElse(() -> AbstractColumnDeclaration.cssClass(_cssClass.get()), null);
	}

	/**
	 * The channels whose values the {@link #role()} and the {@link #cssClass()} depend on.
	 */
	public List<ViewChannel> channels() {
		return _channels;
	}

	/**
	 * The given column with this heading: its {@link Column#headerRole()} is the {@link #role()},
	 * the one of the given column where this heading computes none, and its
	 * {@link Column#headerClass()} the class of the given column joined with the
	 * {@link #cssClass()}.
	 */
	<R, V> Column<R, V> decorate(Column<R, V> column) {
		if (this == NONE) {
			return column;
		}
		return new DelegatingColumn<>(column) {
			@Override
			public ValueColor headerRole() {
				ValueColor own = ColumnHeader.this.role();
				return own != null ? own : super.headerRole();
			}

			@Override
			public String headerClass() {
				String inner = super.headerClass();
				String own = ColumnHeader.this.cssClass();
				if (StringServices.isEmpty(own)) {
					return inner;
				}
				return StringServices.isEmpty(inner) ? own : inner + " " + own;
			}
		};
	}

	/**
	 * Follows the headings of the given columns: runs the given action whenever one of the channels
	 * they read takes a new value, once per change.
	 *
	 * @param setups
	 *        The columns of a table.
	 * @param onChange
	 *        What to run, e.g.
	 *        {@link com.top_logic.layout.react.control.table.TableViewControl#refreshColumnHeaders()}.
	 * @return The registration ending the observation, to be disposed with the table.
	 */
	public static Registration observe(List<ColumnSetup> setups, Runnable onChange) {
		List<ViewChannel> channels = new ArrayList<>();
		for (ColumnSetup setup : setups) {
			channels.addAll(setup.header().channels());
		}
		return ChannelInputs.observe(channels, onChange);
	}

}
