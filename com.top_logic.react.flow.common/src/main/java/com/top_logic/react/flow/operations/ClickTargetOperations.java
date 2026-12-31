/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.react.flow.operations;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.shared.string.StringServicesShared;
import com.top_logic.react.flow.callback.ClickHandler;
import com.top_logic.react.flow.svg.RenderContext;
import com.top_logic.react.flow.svg.SvgWriter;
import com.top_logic.react.flow.svg.event.SVGClickEvent;
import com.top_logic.react.flow.data.ClickTarget;
import com.top_logic.react.flow.data.MouseButton;

/**
 * Custom operations for {@link ClickTarget} diagram nodes.
 *
 * @see DiagramOperations#onClick(SVGClickEvent) The dispatch of a click to the click targets.
 */
public interface ClickTargetOperations extends DecorationOperations {

	/**
	 * CSS class for an element that {@link #reactsOn(MouseButton) reacts on} the
	 * {@link MouseButton#LEFT left} button.
	 *
	 * <p>
	 * The class gives the element the pointer cursor, which promises an effect of a left click.
	 * </p>
	 */
	public static final String TL_CLICK_TARGET = "tlClickTarget";

	/** The button an element reacts on that names no {@link ClickTarget#getButtons() buttons}. */
	public static final MouseButton DEFAULT_BUTTON = MouseButton.LEFT;

	@Override
	ClickTarget self();

	@Override
	default void distributeSize(RenderContext context, double offsetX, double offsetY, double width, double height) {
		// No visible content.
		self().getContent().distributeSize(context, offsetX, offsetY, width, height);
		self().setX(offsetX);
		self().setY(offsetY);
		self().setWidth(width);
		self().setHeight(height);
	}

	/**
	 * Whether a click on this element has an effect, as its {@link ClickTarget#getClickHandler()
	 * handler} says.
	 *
	 * <p>
	 * Only known on the server. The value the element transmits to the client as
	 * {@link ClickTarget#isActive()}.
	 * </p>
	 */
	default boolean isActiveByDefinition() {
		ClickHandler handler = self().getClickHandler();
		return handler != null && handler.isActive(self());
	}

	@Override
	default void draw(SvgWriter out) {
		out.beginGroup();
		out.attachModel(self());
		String cssClass = self().getCssClass();
		if (reactsOn(MouseButton.LEFT)) {
			cssClass = StringServicesShared.isEmpty(cssClass) ? TL_CLICK_TARGET : TL_CLICK_TARGET + " " + cssClass;
		}
		out.writeCssClass(cssClass);
		{
			DecorationOperations.super.draw(out);
		}
		out.endGroup();
	}

	/**
	 * The buttons of the given click this element reacts on.
	 *
	 * @param event
	 *        The click.
	 * @param doubleClick
	 *        Whether the event is a double click.
	 * @return The pressed ones of the {@link ClickTarget#getButtons() buttons}, empty if the element
	 *         does not react on the click.
	 */
	default List<MouseButton> acceptedButtons(SVGClickEvent event, boolean doubleClick) {
		List<MouseButton> result = new ArrayList<>();
		if (self().isDoubleClick() != doubleClick) {
			return result;
		}
		for (MouseButton button : MouseButton.values()) {
			if (event.getButton(svgButton(button)) && reactsOn(button)) {
				result.add(button);
			}
		}
		return result;
	}

	/**
	 * Whether this element currently reacts on a click or a double click with the given button.
	 */
	default boolean reactsOn(MouseButton button) {
		List<MouseButton> buttons = self().getButtons();
		return self().isActive() && (buttons.isEmpty() ? button == DEFAULT_BUTTON : buttons.contains(button));
	}

	/**
	 * The {@link SVGClickEvent#getButton(com.top_logic.react.flow.svg.event.MouseButton) button of an
	 * event} for the given button of the model.
	 */
	static com.top_logic.react.flow.svg.event.MouseButton svgButton(MouseButton button) {
		switch (button) {
			case LEFT:
				return com.top_logic.react.flow.svg.event.MouseButton.LEFT;
			case MIDDLE:
				return com.top_logic.react.flow.svg.event.MouseButton.MIDDLE;
			case RIGHT:
				return com.top_logic.react.flow.svg.event.MouseButton.RIGHT;
		}
		throw new IllegalArgumentException("No such button: " + button);
	}

}
