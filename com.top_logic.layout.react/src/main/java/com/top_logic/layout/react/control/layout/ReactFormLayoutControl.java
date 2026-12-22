/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.layout;

import java.util.List;

import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactCompositeControl;
import com.top_logic.layout.react.control.ReactControl;

/**
 * A {@link ReactControl} that renders a responsive form grid via the {@code TLFormLayout} React
 * component.
 *
 * <p>
 * The layout uses CSS Grid with {@code auto-fit} to provide responsive columns up to
 * {@code maxColumns}. Label positioning can be fixed ("side", "top") or automatic ("auto"), where
 * the React component measures column width and switches between side-by-side and stacked labels.
 * </p>
 *
 * <p>
 * State:
 * </p>
 * <ul>
 * <li>{@link #MAX_COLUMNS} - maximum number of columns</li>
 * <li>{@link #LABEL_POSITION} - {@link LabelPosition#SIDE}, {@link LabelPosition#TOP}, or
 * {@link LabelPosition#AUTO}</li>
 * <li>{@link #READ_ONLY} - whether the form is read-only</li>
 * <li>{@link #INLINE} - whether the fields are laid out in the grid of the surrounding form</li>
 * <li>{@link #NO_MODEL_MESSAGE} - a message shown instead of the children, see
 * {@link #setNoModelMessage(String)}</li>
 * <li>{@code children} - child controls (TLFormGroup or TLFormField)</li>
 * </ul>
 */
public class ReactFormLayoutControl extends ReactCompositeControl {

	private static final String REACT_MODULE = "TLFormLayout";

	/** State key holding the maximum number of columns the fields are laid out in. */
	public static final String MAX_COLUMNS = "maxColumns";

	/**
	 * State key holding the {@link LabelPosition#getExternalName() name} of the
	 * {@link LabelPosition} the fields take.
	 */
	public static final String LABEL_POSITION = "labelPosition";

	/** State key telling whether the fields are displayed but cannot be changed. */
	public static final String READ_ONLY = "readOnly";

	/**
	 * State key telling whether the fields are laid out in the grid of the surrounding form, see
	 * {@link #setInline(boolean)}.
	 */
	public static final String INLINE = "inline";

	/**
	 * State key of the message shown instead of the children, see
	 * {@link #setNoModelMessage(String)}.
	 */
	public static final String NO_MODEL_MESSAGE = "noModelMessage";

	/**
	 * Creates a form layout with full configuration.
	 *
	 * @param maxColumns
	 *        Maximum number of columns (e.g. 3).
	 * @param labelPosition
	 *        {@link LabelPosition#SIDE}, {@link LabelPosition#TOP}, or {@link LabelPosition#AUTO}.
	 * @param readOnly
	 *        Whether the form is read-only.
	 * @param children
	 *        The child controls ({@code TLFormGroup} or {@code TLFormField}).
	 */
	public ReactFormLayoutControl(ReactContext context, int maxColumns, LabelPosition labelPosition, boolean readOnly,
			List<? extends ReactControl> children) {
		super(context, null, REACT_MODULE, children);
		putState(MAX_COLUMNS, Integer.valueOf(maxColumns));
		putState(LABEL_POSITION, labelPosition.getExternalName());
		putState(READ_ONLY, readOnly);
	}

	/**
	 * Creates a form layout over the given model, in the default layout of the client (3 columns,
	 * auto labels, editable) until it is changed by {@link #setLayout(int, LabelPosition)} and
	 * {@link #setReadOnly(boolean)}.
	 *
	 * @param model
	 *        The server-side model object of the form.
	 * @param children
	 *        The child controls.
	 */
	protected ReactFormLayoutControl(ReactContext context, Object model, List<? extends ReactControl> children) {
		super(context, model, REACT_MODULE, children);
	}

	/**
	 * Creates a form layout with default settings (3 columns, auto labels, editable).
	 *
	 * @param children
	 *        The child controls.
	 */
	public ReactFormLayoutControl(ReactContext context, List<? extends ReactControl> children) {
		this(context, 3, LabelPosition.AUTO, false, children);
	}

	/**
	 * Creates a form layout with default settings and no initial children.
	 *
	 * <p>
	 * Children can be added later via {@link #addChild(ReactControl)}.
	 * </p>
	 */
	public ReactFormLayoutControl(ReactContext context) {
		this(context, 3, LabelPosition.AUTO, false, List.of());
	}

	/**
	 * Lays the fields out in the given grid.
	 *
	 * @param maxColumns
	 *        The greatest number of columns the fields are distributed over. How many of them are
	 *        actually filled follows the available width.
	 * @param labelPosition
	 *        Where the fields render their labels relative to their inputs.
	 */
	public void setLayout(int maxColumns, LabelPosition labelPosition) {
		putState(MAX_COLUMNS, Integer.valueOf(maxColumns));
		putState(LABEL_POSITION, labelPosition.getExternalName());
	}

	/**
	 * Shows the given message instead of the children, e.g. while the form has no object to
	 * display.
	 *
	 * <p>
	 * The children are kept meanwhile and keep following their updates, so they are shown as they
	 * are as soon as the message is taken back.
	 * </p>
	 *
	 * @param message
	 *        The message, {@code null} to show the children.
	 */
	public void setNoModelMessage(String message) {
		putState(NO_MODEL_MESSAGE, message);
	}

	/**
	 * Replaces the child controls.
	 *
	 * <p>
	 * Disposing the replaced children stays the caller's responsibility, see
	 * {@link #replaceChildren(List)}.
	 * </p>
	 *
	 * @param children
	 *        The new child controls.
	 */
	public void setChildren(List<? extends ReactControl> children) {
		replaceChildren(children);
	}

	/**
	 * Updates the read-only state.
	 *
	 * @param readOnly
	 *        Whether the form is read-only.
	 */
	public void setReadOnly(boolean readOnly) {
		putState(READ_ONLY, readOnly);
	}

	/**
	 * Decides whether this layout lays out its fields in the grid of the surrounding form layout.
	 *
	 * <p>
	 * An inline layout has no grid of its own: its fields and groups are placed into the grid of
	 * the form layout around it, among the fields of that form, and take its label position. The
	 * fields of a part of a form that is managed as a whole - e.g. the properties of a nested
	 * configuration - can so be displayed as fields of the surrounding form. Outside a form
	 * layout, an inline layout behaves as a plain one.
	 * </p>
	 *
	 * @param inline
	 *        Whether the fields are laid out in the grid of the surrounding form.
	 */
	public void setInline(boolean inline) {
		putState(INLINE, inline);
	}

}
