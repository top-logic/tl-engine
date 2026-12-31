/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.react.flow.operations;

import com.top_logic.react.flow.model.Drawable;
import com.top_logic.react.flow.svg.RenderContext;
import com.top_logic.react.flow.svg.SvgWriter;
import com.top_logic.react.flow.svg.event.MouseButton;
import com.top_logic.react.flow.svg.event.Registration;
import com.top_logic.react.flow.svg.event.SVGClickEvent;
import com.top_logic.react.flow.svg.event.SVGClickHandler;
import com.top_logic.react.flow.data.Box;
import com.top_logic.react.flow.data.ClickTarget;
import com.top_logic.react.flow.data.Diagram;
import com.top_logic.react.flow.data.Widget;

/**
 * Custom operations for {@link Diagram} elements.
 */
public interface DiagramOperations extends Drawable, SVGClickHandler {

	/**
	 * The {@link Diagram} data.
	 */
	Diagram self();

	/**
	 * Entry point for the diagram layout with unlimited space.
	 * 
	 * <p>
	 * This method computes the size and positions of all diagram elements. Every element takes
	 * its full natural size, as needed for an export of the complete diagram.
	 * </p>
	 *
	 * @see #layout(RenderContext, double, double)
	 */
	default void layout(RenderContext context) {
		layout(context, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY);
	}

	/**
	 * Entry point for the diagram layout in a viewport of the given size.
	 * 
	 * <p>
	 * This method computes the size and positions of all diagram elements. The given size is
	 * offered to the root element, containers pass the space remaining for each child down.
	 * Elements that can show their content in an internal viewport (e.g. a Gantt chart) limit
	 * their size to the offered space, all others take their natural size.
	 * </p>
	 *
	 * @param availableWidth
	 *        The width of the viewport at scale 1, or {@link Double#POSITIVE_INFINITY} for
	 *        unlimited width.
	 * @param availableHeight
	 *        The height of the viewport at scale 1, or {@link Double#POSITIVE_INFINITY} for
	 *        unlimited height.
	 */
	default void layout(RenderContext context, double availableWidth, double availableHeight) {
		Box root = self().getRoot();
		root.computeIntrinsicSize(context, 0, 0, availableWidth, availableHeight);
		root.distributeSize(context, 0, 0, root.getWidth(), root.getHeight());
	}

	@Override
	default void draw(SvgWriter out) {
		draw(out, null, null);
	}

	/**
	 * Draws this diagram as a standalone SVG document that carries the font defaults of the
	 * {@link RenderContext} it was {@link #layout(RenderContext) laid out} with.
	 *
	 * <p>
	 * A standalone document has no external stylesheet, so text without an explicit font would be
	 * rendered in the viewer's default font instead of the one the layout reserved space for. Use
	 * this method (not {@link #draw(SvgWriter)}) whenever the result is written to a file or
	 * shipped as an export.
	 * </p>
	 *
	 * <p>
	 * In the browser, the diagram is drawn the same way: there the context's font defaults are the
	 * font of the element the diagram is displayed in, stated on the root, so that text is drawn in
	 * the font it was measured with.
	 * </p>
	 *
	 * @param context
	 *        The context this diagram was laid out with, or {@code null} to omit the font defaults
	 *        (the surrounding document supplies them).
	 * @param extraStyles
	 *        Additional CSS rules to embed, or {@code null} for none.
	 */
	default void draw(SvgWriter out, RenderContext context, CharSequence extraStyles) {
		releaseClicks();

		out.beginSvg();
		out.writeCssClass(self().getCssClass());
		Box root = self().getRoot();
		out.dimensions(
			"100%",
			"100%",
			self().getViewBoxX(),
			self().getViewBoxY(),
			self().getViewBoxWidth(),
			self().getViewBoxHeight());
		if (context != null) {
			// The font the layout measured with, as presentation attributes on the root: text
			// inherits it, an explicit font on a text or from a stylesheet rule still overrides it,
			// and no selector support is required of the renderer.
			out.setTextStyle(context.getDefaultFontDeclaration(), context.getDefaultFontSizePx(), null);
		}
		if (extraStyles != null) {
			out.style(extraStyles);
		}
		Registration click = out.attachOnClick(this, self());
		Registration doubleClick = out.attachOnDoubleClick(this::onDoubleClick, self());
		self().setClickHandler(() -> {
			click.cancel();
			doubleClick.cancel();
		});
		out.write(root);
		out.endSvg();
	}

	/**
	 * Dispatches a click to the elements at the clicked position.
	 *
	 * <p>
	 * A left click selects the innermost {@link SelectionUtil#isSelectable(Widget) selectable}
	 * element, and clears the selection where there is neither such an element nor a click target.
	 * Afterwards, the innermost {@link ClickTarget} reacting on the click is triggered, no matter
	 * which of the two contains the other one. A left click with the control or the shift key changes
	 * nothing but the selection.
	 * </p>
	 *
	 * <p>
	 * A click with another button only triggers the innermost click target reacting on that button.
	 * </p>
	 */
	@Override
	default void onClick(SVGClickEvent event) {
		ClickTarget target = clickTarget(event, false);
		if (event.getButton(MouseButton.LEFT)) {
			Widget selectable = null;
			for (Widget element : event.getElements()) {
				if (SelectionUtil.isSelectable(element)) {
					selectable = element;
					break;
				}
			}
			if (selectable != null || target == null) {
				SelectionUtil.click(self(), selectable, event.isCtrlKey(), event.isShiftKey());
			}
			event.stopPropagation();
		}
		trigger(target, event, false);
	}

	/**
	 * Triggers the innermost {@link ClickTarget} at the clicked position reacting on a double click.
	 *
	 * <p>
	 * The selection was changed by the clicks the double click consists of, see
	 * {@link #onClick(SVGClickEvent)}.
	 * </p>
	 */
	default void onDoubleClick(SVGClickEvent event) {
		ClickTarget target = clickTarget(event, true);
		trigger(target, event, true);
	}

	/**
	 * Stops this diagram from reacting on clicks until it is drawn again.
	 *
	 * <p>
	 * Must be called when another diagram is drawn into the same SVG element: the element stays, and
	 * with it the {@link SvgWriter#attachOnClick(SVGClickHandler, Object) registration} of this diagram.
	 * </p>
	 */
	default void releaseClicks() {
		Registration clickHandler = self().getClickHandler();
		if (clickHandler != null) {
			clickHandler.cancel();
			self().setClickHandler(null);
		}
	}

	/**
	 * Whether a click target among the given elements reacts on the given button, so that the browser
	 * must not react on it by itself.
	 *
	 * <p>
	 * The browser opens a context menu for the {@link com.top_logic.react.flow.data.MouseButton#RIGHT
	 * right} button and may start scrolling with the
	 * {@link com.top_logic.react.flow.data.MouseButton#MIDDLE middle} one before it reports the click.
	 * Elements reacting on a double click take the button as well, since the first of the two clicks
	 * must not open the menu.
	 * </p>
	 *
	 * @param elements
	 *        The elements at the position of the pointer, see {@link SVGClickEvent#getElements()}.
	 */
	static boolean isButtonTaken(Iterable<? extends Widget> elements,
			com.top_logic.react.flow.data.MouseButton button) {
		for (Widget element : elements) {
			if (element instanceof ClickTarget && ((ClickTarget) element).reactsOn(button)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The innermost element at the clicked position that reacts on the click, {@code null} if there is
	 * none.
	 */
	private static ClickTarget clickTarget(SVGClickEvent event, boolean doubleClick) {
		for (Widget element : event.getElements()) {
			if (element instanceof ClickTarget
				&& !((ClickTarget) element).acceptedButtons(event, doubleClick).isEmpty()) {
				return (ClickTarget) element;
			}
		}
		return null;
	}

	private void trigger(ClickTarget target, SVGClickEvent event, boolean doubleClick) {
		if (target == null) {
			return;
		}
		event.stopPropagation();
		event.preventDefault();
		boolean selectsOnly = event.getButton(MouseButton.LEFT) && (event.isCtrlKey() || event.isShiftKey());
		if (!selectsOnly) {
			self().getContext().processClick(target, target.acceptedButtons(event, doubleClick));
		}
	}

	/**
	 * Adds the given elements to the selection, as a selection rectangle drawn over them does.
	 *
	 * <p>
	 * The change is {@link Diagram#isIncrementalSelection() incremental}: the elements selected so
	 * far stay selected, and so do the selected objects the diagram does not display. Elements that
	 * cannot be selected are skipped. A diagram without {@link Diagram#isMultiSelect() multiple
	 * selection} is left unchanged.
	 * </p>
	 *
	 * @param elements
	 *        The elements to select.
	 */
	default void addToSelection(Iterable<? extends Widget> elements) {
		Diagram diagram = self();
		if (!diagram.isMultiSelect()) {
			return;
		}
		boolean incrementalSet = false;
		for (Widget element : elements) {
			if (!SelectionUtil.isSelectable(element) || SelectionUtil.isSelected(element)) {
				continue;
			}
			if (!incrementalSet) {
				// Must be set before the selection changes, see Diagram#isIncrementalSelection().
				diagram.setIncrementalSelection(true);
				incrementalSet = true;
			}
			diagram.getSelection().add(element);
			SelectionUtil.setSelected(element, true);
		}
	}
}
