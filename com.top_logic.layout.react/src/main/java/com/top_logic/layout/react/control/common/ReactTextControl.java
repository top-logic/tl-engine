/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.common;

import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.TooltipContent;
import com.top_logic.layout.react.TooltipProvider;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.ReactValueColor;
import com.top_logic.layout.react.state.TextState;

/**
 * A simple read-only control that displays a text value as a {@code <span>}.
 *
 * <p>
 * Renders as a {@code TLText} React component. Text longer than the available width is wrapped
 * onto several lines, or truncated on a single one, as {@link #setOverflow(TextOverflow)} says.
 * </p>
 *
 * <p>
 * How the text is drawn is stated as roles rather than as font and color values: a
 * {@link #setVariant(TextVariant) typographic role}, a {@link #setTone(TextTone) color role} and
 * the {@link #setAppearance(TextAppearance) shape} it takes. Each role is written as a class on the
 * rendered element and filled from the design tokens of the active theme.
 * </p>
 *
 * <p>
 * The state is described by {@link TextState}.
 * </p>
 *
 * <p>
 * The caller is responsible for converting application objects to display strings, e.g. by using a
 * {@link com.top_logic.layout.LabelProvider}.
 * </p>
 */
public class ReactTextControl extends ReactControl implements TooltipProvider {

	private static final String REACT_MODULE = "TLText";

	/** Key expected by {@link #getTooltipContent(String)}. */
	private static final String TOOLTIP_KEY = "tooltip";

	private String _tooltipHtml;

	private String _tooltipCaption;

	private boolean _tooltipInteractive;

	/**
	 * Creates a {@link ReactTextControl} without an extra CSS class.
	 */
	public ReactTextControl(ReactContext context, String text) {
		this(context, text, null);
	}

	/**
	 * Creates a {@link ReactTextControl}.
	 *
	 * @param text
	 *        The text to display, or {@code null}.
	 * @param cssClass
	 *        Additional CSS class to append to the design system's classes of the text, or
	 *        {@code null}.
	 */
	public ReactTextControl(ReactContext context, String text, String cssClass) {
		super(context, null, REACT_MODULE);
		putState(TextState.TEXT__PROP, text != null ? text : "");
		setCssClass(cssClass);
	}

	/**
	 * The displayed text.
	 */
	public String getText() {
		return (String) getState(TextState.TEXT__PROP);
	}

	/**
	 * Updates the displayed text.
	 */
	public void setText(String text) {
		putState(TextState.TEXT__PROP, text != null ? text : "");
	}

	/**
	 * Updates the displayed text and the color it is displayed with, in one patch.
	 *
	 * @param text
	 *        The text to display, or {@code null}.
	 * @param colorRole
	 *        The external name of the {@link com.top_logic.model.annotate.ui.ValueColor color role},
	 *        or {@code null} for text without a color.
	 *
	 * @see ReactValueColor#roleOf(Object)
	 */
	public void setText(String text, String colorRole) {
		Object tx = beginUpdate();
		setText(text);
		setColorRole(colorRole);
		commitUpdate(tx);
	}

	/**
	 * Updates the color role the text is displayed with.
	 *
	 * <p>
	 * Text with a role is displayed as a pill of that role, text without one as plain text.
	 * </p>
	 *
	 * @param colorRole
	 *        The external name of the {@link com.top_logic.model.annotate.ui.ValueColor color role},
	 *        or {@code null} for text without a color.
	 *
	 * @see ReactValueColor#roleOf(Object)
	 */
	public void setColorRole(String colorRole) {
		putState(TextState.COLOR_ROLE__PROP, colorRole);
	}

	/**
	 * Sets how text longer than the available width is displayed.
	 *
	 * @param overflow
	 *        Whether the text wraps onto several lines or is truncated on a single one.
	 */
	public void setOverflow(TextOverflow overflow) {
		putState(TextState.OVERFLOW__PROP, overflow.getExternalName());
	}

	/**
	 * Sets the typographic role the text is displayed in.
	 *
	 * @param variant
	 *        What the text is for: running text, a heading, the name of a value, a remark.
	 */
	public void setVariant(TextVariant variant) {
		putState(TextState.VARIANT__PROP, variant.getExternalName());
	}

	/**
	 * Sets the color role the text is displayed in.
	 *
	 * @param tone
	 *        What the color of the text means: the color it is read in, a lesser weight, an
	 *        explanation, a placeholder, an outcome.
	 */
	public void setTone(TextTone tone) {
		putState(TextState.TONE__PROP, tone.getExternalName());
	}

	/**
	 * Names every invisible character of the text where it stands.
	 *
	 * @see TextState#MARK_INVISIBLE__PROP
	 */
	public void setMarkInvisible(boolean markInvisible) {
		putState(TextState.MARK_INVISIBLE__PROP, Boolean.valueOf(markInvisible));
	}

	/**
	 * Sets the shape the text is drawn in.
	 *
	 * @param appearance
	 *        Plain text, or a pill in the color of the value or of the {@link #setTone(TextTone)
	 *        tone}.
	 */
	public void setAppearance(TextAppearance appearance) {
		putState(TextState.APPEARANCE__PROP, appearance.getExternalName());
	}

	/**
	 * Sets the ARIA role of the rendered {@code <span>}.
	 *
	 * <p>
	 * For text that carries meaning beyond being read where it stands - {@code "alert"} for a
	 * message that appears without the reader having gone looking for it, say, the way the React
	 * form field and panel mark their own error areas.
	 * </p>
	 *
	 * @param role
	 *        The ARIA role, or {@code null} for none.
	 */
	public void setRole(String role) {
		putState(TextState.ROLE__PROP, role);
	}

	/**
	 * Sets a rich tooltip shown on hover.
	 *
	 * @param html
	 *        Sanitized tooltip HTML, or {@code null} to clear.
	 * @param caption
	 *        Optional caption, or {@code null}.
	 * @param interactive
	 *        When {@code true}, the popover remains open while the pointer hovers over it so the
	 *        user can select and copy content.
	 */
	public void setTooltip(String html, String caption, boolean interactive) {
		_tooltipHtml = (html == null || html.isEmpty()) ? null : html;
		_tooltipCaption = caption;
		_tooltipInteractive = interactive;
		putState(TextState.HAS_TOOLTIP__PROP, _tooltipHtml != null);
	}

	@Override
	public TooltipContent getTooltipContent(String key) {
		if (!TOOLTIP_KEY.equals(key) || _tooltipHtml == null) {
			return null;
		}
		return new TooltipContent(_tooltipHtml, _tooltipCaption, _tooltipInteractive);
	}

	/**
	 * Rendering-only state keys, omitted from the headless projection.
	 */
	@Override
	protected java.util.Set<String> scriptingPresentationKeys() {
		return presentationKeys(super.scriptingPresentationKeys(), TextState.OVERFLOW__PROP,
			TextState.VARIANT__PROP, TextState.TONE__PROP, TextState.APPEARANCE__PROP, TextState.COLOR_ROLE__PROP);
	}
}
