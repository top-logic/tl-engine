/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.dnd;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.react.control.dnd.DraggedObject;
import com.top_logic.layout.react.control.dnd.DropLocation;
import com.top_logic.layout.react.control.dnd.DropMode;
import com.top_logic.layout.view.I18NConstants;
import com.top_logic.layout.view.channel.ChannelWrites;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.ActionArguments;
import com.top_logic.layout.view.command.DisabledIf;
import com.top_logic.layout.view.command.ViewAction;
import com.top_logic.layout.view.command.ViewExecutabilityRule;
import com.top_logic.tool.execution.ExecutableState;

/**
 * What a declared drop consists of, no matter what is dropped: where it applies, what restricts it,
 * and the action chain applying it.
 *
 * @param <T>
 *        What is dropped: a list of dragged items, or a file.
 *
 * @see DropOperationConfig
 * @see DropBinding
 */
public interface DropOperation<T> {

	/**
	 * The index of the first {@link DropSignature#references() reference} among the {@link #names()
	 * names}, after the main argument and the paths.
	 */
	int FIRST_REFERENCE = 2;

	/**
	 * The mode of the drop - made on the control as a whole, onto a single item, or at a place in
	 * the order of the items - and the objects it refers to at its location.
	 */
	DropSignature signature();

	/**
	 * The channel each {@link DropSignature#references() reference} of the signature is written to
	 * before the actions run; a reference without an entry is written nowhere.
	 */
	Map<DropReference, ViewChannel> channels();

	/**
	 * The action chain applying the drop, run with the {@link DropArguments arguments} of the drop.
	 */
	List<ViewAction> actions();

	/**
	 * The control-wide state of the drop, asked anew on every use.
	 */
	Supplier<ExecutableState> executability();

	/**
	 * The rule deciding over the item a {@link DropMode#ONTO} drop is made on, the item being its
	 * input. It sees the {@link DropLocation#arguments() further values} of the location beside the
	 * item.
	 */
	ViewExecutabilityRule targetRule();

	/**
	 * Computes the reason a drop is refused from the {@link DropArguments arguments} of the drop, the
	 * ones its actions run with; the result is interpreted as by
	 * {@link DisabledIf#reasonState(Object)}. {@code null} for a drop refusing nothing.
	 */
	Function<ActionArguments, Object> refuseIf();

	/**
	 * The names of the {@link DropArguments arguments} of the drop, the main argument first.
	 */
	List<String> names();

	/**
	 * The current values of the {@link DropOperationConfig#getInputs() inputs} of the drop, in their
	 * order, asked anew on every use.
	 */
	Supplier<? extends List<?>> inputs();

	/**
	 * The value of the main argument for what is dropped.
	 */
	Object mainArgument(T dropped);

	/**
	 * The dropped items with their {@link DraggedObject#path() paths}, empty as long as what is
	 * dropped is unknown.
	 */
	List<DraggedObject> items(T dropped);

	/**
	 * The reason of a refusal that gives none of its own.
	 */
	default ResKey genericRefusal() {
		return I18NConstants.ERROR_DROP_REFUSED;
	}

	/**
	 * The mode of the drop's {@link #signature()}.
	 */
	default DropMode mode() {
		return signature().mode();
	}

	/**
	 * Whether the {@link #executability() control-wide state} currently lets the drop be
	 * offered.
	 */
	default boolean isEnabled() {
		return executability().get().isExecutable();
	}

	/**
	 * Why the {@link #targetRule() target rule} refuses a drop at the given location, {@code null}
	 * if it accepts the location or if the location is not that of a drop onto an item.
	 */
	default ResKey targetRefusal(DropLocation location) {
		if (!(location instanceof DropLocation.Onto onto)) {
			return null;
		}
		List<String> argumentNames = new ArrayList<>();
		List<Object> values = new ArrayList<>();
		location.arguments().forEach((name, value) -> {
			if (names().contains(name)) {
				argumentNames.add(name);
				values.add(value);
			}
		});
		int target = signature().references().indexOf(DropReference.TARGET);
		String targetName = target < 0 ? DropArguments.TARGET : names().get(FIRST_REFERENCE + target);
		argumentNames.add(targetName);
		values.add(onto.target());
		return reasonOf(targetRule().isExecutableFor(ActionArguments.of(argumentNames, values, targetName)));
	}

	/**
	 * Why the {@link #refuseIf() refusal function} refuses the given drop at the given location,
	 * {@code null} if it accepts it.
	 */
	default ResKey contentRefusal(DropLocation location, T dropped) {
		return refuseIf() == null ? null
			: reasonOf(DisabledIf.reasonState(refuseIf().apply(arguments(dropped, location))));
	}

	/**
	 * The arguments the refusal function and the action chain see for the given drop at the given
	 * location: those of {@link DropArguments#values(DropSignature, Object, List, DropLocation)},
	 * followed by the values of the {@link #inputs() inputs}. The remaining {@link #names() names} are
	 * those of the {@link DropLocation#arguments() further values} of the location, {@code null} where
	 * the location has none of the name.
	 */
	default ActionArguments arguments(T dropped, DropLocation location) {
		List<Object> values = DropArguments.values(signature(), mainArgument(dropped), items(dropped), location);
		values.addAll(inputs().get());
		for (String parameter : names().subList(values.size(), names().size())) {
			values.add(location.arguments().get(parameter));
		}
		return ActionArguments.of(names(), values, names().get(0));
	}

	/**
	 * Writes the objects the drop refers to at the given location to their channels, to all of them
	 * or to none.
	 *
	 * @see ChannelWrites#setAll(Map)
	 */
	default void publish(DropLocation location) {
		Map<ViewChannel, Object> values = new LinkedHashMap<>();
		for (DropReference reference : signature().references()) {
			ViewChannel channel = channels().get(reference);
			if (channel != null) {
				values.put(channel, reference.value().apply(location));
			}
		}
		ChannelWrites.setAll(values);
	}

	/**
	 * The reason a drop is refused by the given state, {@code null} if the state is executable.
	 *
	 * <p>
	 * A state disabled for a reason of its own gives that reason; a hidden state, or one disabled
	 * without a specific reason, gives the generic {@link #genericRefusal()}.
	 * </p>
	 */
	default ResKey reasonOf(ExecutableState state) {
		if (state.isExecutable()) {
			return null;
		}
		ResKey reason = state.getI18NReasonKey();
		if (!state.isDisabled() || reason == null || reason == ResKey.NONE
			|| reason == ExecutableState.NOT_EXEC_DISABLED_REASON) {
			return genericRefusal();
		}
		return reason;
	}

}
