/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.dnd;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;

import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.dnd.DragSourceControl;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.InputRef;
import com.top_logic.layout.view.command.InputExecutabilityConfig;
import com.top_logic.layout.view.command.LiveExecutability;
import com.top_logic.layout.view.command.ViewExecutabilityRule;
import com.top_logic.layout.view.command.ViewExecutabilityRules;

/**
 * Makes the items of a control draggable as a {@link DragConfig} declares.
 *
 * <p>
 * Rules for single items decide per item, with the item as the value they decide over beside the
 * {@link DragConfig#getInputs() inputs}; they are asked again when an input changes. The control-wide
 * {@link DragConfig#getExecutability() executability} is followed while the control is displayed,
 * and takes the drag away from all items while it refuses.
 * </p>
 */
public final class DragSourceBinding {

	/**
	 * The control whose items are dragged, as far as the binding switches dragging on and off.
	 */
	public interface Source {

		/**
		 * Whether the items are currently draggable.
		 *
		 * @see DragSourceControl#isDragEnabled()
		 */
		boolean isDragEnabled();

		/**
		 * Makes the items draggable as drags of the given kind.
		 *
		 * @param dragKind
		 *        The {@link DragSourceControl#dragKind() kind} of a drag, {@code null} for a drag
		 *        without a kind.
		 * @param draggable
		 *        Which items may be dragged, {@code null} for all of them.
		 */
		void setDragSource(String dragKind, Predicate<Object> draggable);

		/**
		 * Switches dragging on or off, keeping what {@link #setDragSource(String, Predicate)} set.
		 */
		void setDragEnabled(boolean enabled);

		/**
		 * Asks the predicate given to {@link #setDragSource(String, Predicate)} again for the
		 * displayed items, after its answer may have changed.
		 */
		void refreshDragSource();

	}

	private DragSourceBinding() {
		// Static utility.
	}

	/**
	 * Reports two values of the rules of the given drag that have the same name: two of its
	 * {@link DragConfig#getInputs() inputs}, or an input and the item, where there are rules for
	 * single items.
	 *
	 * @param context
	 *        Where the problems are reported.
	 * @param drag
	 *        The declared drag, {@code null} for none.
	 * @param itemExecutability
	 *        The name of the property of the drag holding the rules for a single item, see
	 *        {@link #install(ViewContext, ReactControl, Source, DragConfig, String, String)}.
	 */
	public static void check(InstantiationContext context, DragConfig drag, String itemExecutability) {
		if (drag == null) {
			return;
		}
		Set<String> seen = new HashSet<>();
		if (drag.valueSet(drag.descriptor().getProperty(itemExecutability))) {
			seen.add(InputExecutabilityConfig.itemArguments(drag, itemExecutability).getTrigger());
		}
		for (InputRef input : drag.getInputs()) {
			if (!seen.add(input.getName())) {
				context.error("A <drag> gives two of the values its rules decide over the name '" + input.getName()
					+ "' (at " + drag.location() + ").");
			}
		}
	}

	/**
	 * Makes the items of the given control draggable.
	 *
	 * @param context
	 *        The context the rules are built in.
	 * @param control
	 *        The control displaying the items; the control-wide rules are followed while it is
	 *        displayed.
	 * @param source
	 *        Switches dragging of the control's items on and off.
	 * @param drag
	 *        The declared drag, whose control-wide {@link DragConfig#getExecutability()
	 *        executability} is followed.
	 * @param dragKind
	 *        The {@link DragConfig#getKind() kind} of a drag, {@code null} or empty for a drag
	 *        without a kind.
	 * @param itemExecutability
	 *        The name of the property of the drag holding the rules that decide which single item
	 *        may be dragged. The property declares the name the rules see the item under, see
	 *        {@link ViewExecutabilityRules#scope(com.top_logic.basic.config.ConfigurationItem, String)}.
	 *        Empty rules let every item be dragged.
	 */
	public static void install(ViewContext context, ReactControl control, Source source, DragConfig drag,
			String dragKind, String itemExecutability) {
		LiveExecutability items = LiveExecutability.createForItems(drag, itemExecutability, context, source::refreshDragSource);
		Predicate<Object> draggable = items.getRule() == ViewExecutabilityRule.ALWAYS_EXECUTABLE ? null
			: item -> items.getState(item).isExecutable();
		source.setDragSource(dragKind == null || dragKind.isEmpty() ? null : dragKind, draggable);
		if (drag.getExecutability().isEmpty()) {
			if (draggable != null && !(drag.getInputs().isEmpty() && drag.getObservedTypes().isEmpty())) {
				items.followWhileDisplayed(context, control, source::refreshDragSource);
			}
			return;
		}

		LiveExecutability[] live = new LiveExecutability[1];
		Runnable update = () -> {
			boolean enabled = live[0].getState().isExecutable();
			if (enabled == source.isDragEnabled()) {
				source.refreshDragSource();
			} else {
				source.setDragEnabled(enabled);
			}
		};
		live[0] = LiveExecutability.create(drag, context, update);
		source.setDragEnabled(live[0].getState().isExecutable());
		live[0].followWhileDisplayed(context, control, update);
	}

}
