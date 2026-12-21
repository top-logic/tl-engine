/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.graphic.flow.server.scripting;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import com.top_logic.basic.config.CommaSeparatedEnum;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.graphic.flow.data.ClickTarget;
import com.top_logic.graphic.flow.data.MouseButton;
import com.top_logic.graphic.flow.server.control.DiagramControl;
import com.top_logic.graphic.flow.server.ui.FlowChartComponent;
import com.top_logic.layout.scripting.action.ApplicationAction;
import com.top_logic.layout.scripting.action.ModelAction;
import com.top_logic.layout.scripting.recorder.ref.ModelName;
import com.top_logic.layout.scripting.recorder.ref.ModelResolver;
import com.top_logic.layout.scripting.runtime.ActionContext;
import com.top_logic.layout.scripting.runtime.action.AbstractApplicationActionOp;
import com.top_logic.layout.scripting.runtime.action.AbstractModelActionOp;
import com.top_logic.layout.scripting.runtime.action.ApplicationActionOp;
import com.top_logic.util.error.TopLogicException;

/**
 * {@link ApplicationActionOp} clicking a {@link ClickTarget} of the diagram displayed by a
 * {@link FlowChartComponent}.
 */
public class FlowChartClickActionOp extends AbstractModelActionOp<FlowChartClickActionOp.FlowChartClickAction> {

	/**
	 * {@link ApplicationAction} for the {@link FlowChartClickActionOp}.
	 */
	public interface FlowChartClickAction extends ModelAction {

		/** @see #getElement() */
		String ELEMENT = "element";

		/** @see #getButtons() */
		String BUTTONS = "buttons";

		@Override
		@ClassDefault(FlowChartClickActionOp.class)
		Class<? extends AbstractApplicationActionOp<?>> getImplementationClass();

		/**
		 * The component displaying the diagram.
		 */
		@Override
		ModelName getModelName();

		/**
		 * The clicked diagram element.
		 * 
		 * @see DiagramElementNaming
		 */
		@Name(ELEMENT)
		@Mandatory
		ModelName getElement();

		/** @see #getElement() */
		void setElement(ModelName value);

		/**
		 * The pressed mouse buttons.
		 */
		@Name(BUTTONS)
		@Format(MouseButtonsFormat.class)
		List<MouseButton> getButtons();

		/** @see #getButtons() */
		void setButtons(List<MouseButton> value);

		/**
		 * Builds a {@link FlowChartClickAction}.
		 * 
		 * @param component
		 *        The component displaying the diagram.
		 * @param target
		 *        The clicked diagram element.
		 * @param buttons
		 *        The pressed mouse buttons.
		 * @throws TopLogicException
		 *         If the click cannot be recorded in a way that can be replayed.
		 */
		static FlowChartClickAction create(FlowChartComponent component, ClickTarget target,
				Set<MouseButton> buttons) throws TopLogicException {
			FlowChartClickAction action = TypedConfiguration.newConfigItem(FlowChartClickAction.class);
			action.setModelName(ModelResolver.buildModelName(component));
			action.setElement(DiagramElementNaming.createElementName(component, target));
			action.setButtons(new ArrayList<>(toEnumSet(buttons)));
			return action;
		}

	}

	/**
	 * Comma-separated list of {@link MouseButton}s.
	 */
	public static class MouseButtonsFormat extends CommaSeparatedEnum<MouseButton> {

		/**
		 * Creates a {@link MouseButtonsFormat}.
		 */
		public MouseButtonsFormat() {
			super(MouseButton.class);
		}

	}

	/** {@link TypedConfiguration} constructor for {@link FlowChartClickActionOp}. */
	public FlowChartClickActionOp(InstantiationContext context, FlowChartClickAction config) {
		super(context, config);
	}

	@Override
	protected Object processInternal(ActionContext context, Object argument) throws Throwable {
		Object component = findModel(context);
		ClickTarget target = (ClickTarget) ModelResolver.locateModel(context, component, getConfig().getElement());
		DiagramControl.performClick(target, toEnumSet(getConfig().getButtons()));
		return argument;
	}

	/** The given buttons in a stable order. */
	private static Set<MouseButton> toEnumSet(Iterable<MouseButton> buttons) {
		Set<MouseButton> result = EnumSet.noneOf(MouseButton.class);
		buttons.forEach(result::add);
		return result;
	}

}
