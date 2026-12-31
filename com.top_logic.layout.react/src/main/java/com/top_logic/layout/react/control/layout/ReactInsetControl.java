/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.layout;

import com.top_logic.basic.config.ExternallyNamed;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;

/**
 * A {@link ReactControl} that wraps a single content control in a padded box via the
 * {@code TLInset} React component.
 *
 * <p>
 * In the spacing model, containers are flush and content owns its inset. This element provides an
 * explicit inset where a view places content (e.g. a stack of cards) that would otherwise glue to
 * the container border.
 * </p>
 *
 * <p>
 * The React component receives the following state:
 * </p>
 * <ul>
 * <li>{@code child} - the content child control descriptor</li>
 * <li>{@link #SIZE} - the {@link InsetSize#getExternalName() external name} of the
 * {@link InsetSize}</li>
 * </ul>
 */
public class ReactInsetControl extends ReactControl implements CollapsibleChild {

	private static final String REACT_MODULE = "TLInset";

	private static final String CHILD = "child";

	/** @see #setSize(InsetSize) */
	public static final String SIZE = "size";

	/**
	 * How far an inset keeps its content from the border of its container.
	 */
	public enum InsetSize implements ExternallyNamed {

		/** The distance of the place the inset stands in: wider on a page than in a panel. */
		DEFAULT("default"),

		/**
		 * A small distance above and below the content, e.g. for the entries of a list. At the
		 * sides, the content lines up with the title of a panel around it.
		 */
		COMPACT("compact");

		private final String _externalName;

		InsetSize(String externalName) {
			_externalName = externalName;
		}

		@Override
		public String getExternalName() {
			return _externalName;
		}
	}

	private final ReactControl _child;

	private final CollapseForwarder _collapse = new CollapseForwarder();

	/**
	 * Creates a new {@link ReactInsetControl}.
	 *
	 * @param context
	 *        The React context for ID allocation and SSE registration.
	 * @param child
	 *        The content control to inset.
	 */
	public ReactInsetControl(ReactContext context, ReactControl child) {
		super(context, null, REACT_MODULE);
		_child = child;
		setSize(InsetSize.DEFAULT);
		putState(CHILD, child);
	}

	/**
	 * Sets how far the content is kept from the border, {@link InsetSize#DEFAULT} unless set.
	 */
	public final void setSize(InsetSize size) {
		putState(SIZE, size.getExternalName());
	}

	/**
	 * Hands the given container on to the content: the inset takes no room in a collapsed
	 * place.
	 */
	@Override
	public void setCollapseContainer(CollapseContainer container) {
		_collapse.setCollapseContainer(container, _child);
	}

	/**
	 * Hands the information on to the content, the only one shown in the place of this control.
	 */
	@Override
	public void setShownAlone(boolean shownAlone) {
		_collapse.setShownAlone(shownAlone, _child);
	}

	/**
	 * Structural: this control is a padding/inset wrapper and is elided from the headless projection.
	 */
	@Override
	public boolean scriptingTransparent() {
		return true;
	}
}
