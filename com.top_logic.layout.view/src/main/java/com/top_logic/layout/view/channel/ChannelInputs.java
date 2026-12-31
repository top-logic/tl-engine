/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.channel;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

import com.top_logic.basic.listener.Registration;
import com.top_logic.layout.view.ViewContext;

/**
 * How the {@link Inputs} of a configuration reach the functions that read them.
 *
 * <p>
 * The declared references are resolved once against the session displaying the view, and the
 * resulting channels are read again on every application of a function, so that a function over an
 * input yields what that input holds now.
 * </p>
 */
public class ChannelInputs {

	/**
	 * This class describes how declared inputs are read; it has no state of its own.
	 */
	private ChannelInputs() {
		// Static utilities only.
	}

	/**
	 * The channels the given references name, in declaration order.
	 *
	 * @param context
	 *        The per-session context the references are resolved in.
	 * @param refs
	 *        The declared references, see {@link Inputs#getInputs()}.
	 */
	public static List<ViewChannel> resolve(ViewContext context, List<InputRef> refs) {
		List<ViewChannel> result = new ArrayList<>(refs.size());
		for (InputRef ref : refs) {
			result.add(context.resolveChannel(ref.getChannel()));
		}
		return result;
	}

	/**
	 * The values a script is evaluated with: the current values of the given channels, in
	 * declaration order, followed by the given values.
	 *
	 * <p>
	 * These are the values of a script compiled with the names of the inputs followed by names of
	 * its own as variables. A function over the inputs is called with
	 * {@link #values(List, List)} instead.
	 * </p>
	 *
	 * @param inputs
	 *        The channels whose values lead the list.
	 * @param trailing
	 *        The values behind the inputs, for a script with implicit variables the values of the
	 *        supplied variables in their declaration order.
	 */
	public static Object[] arguments(List<ViewChannel> inputs, Object... trailing) {
		Object[] arguments = new Object[inputs.size() + trailing.length];
		for (int n = 0; n < inputs.size(); n++) {
			arguments[n] = inputs.get(n).get();
		}
		System.arraycopy(trailing, 0, arguments, inputs.size(), trailing.length);
		return arguments;
	}

	/**
	 * The current values of the given inputs for reading the rows a display shows, each without the
	 * objects in it that are deleted.
	 *
	 * <p>
	 * A channel computed from the same objects as another one may announce its new value after it. A
	 * reader answering the change of the other one finds the deleted object still in this value.
	 * </p>
	 *
	 * @param inputs
	 *        The resolved input channels.
	 *
	 * @see DeletedObjects#withoutDeleted(Object)
	 */
	public static Object[] aliveArguments(List<ViewChannel> inputs) {
		Object[] arguments = arguments(inputs);
		for (int n = 0; n < arguments.length; n++) {
			arguments[n] = DeletedObjects.withoutDeleted(arguments[n]);
		}
		return arguments;
	}

	/**
	 * The values of the given inputs for a function: what the given channels hold at the time the
	 * function reads them.
	 *
	 * @param refs
	 *        The declared references, see {@link Inputs#getInputs()}, which name the values.
	 * @param channels
	 *        The channels the references name, see {@link #resolve(ViewContext, List)}.
	 */
	public static InputValues values(List<InputRef> refs, List<ViewChannel> channels) {
		return InputValues.reading(InputRef.names(refs), channels);
	}

	/**
	 * The given function as a function of the values of the given inputs.
	 *
	 * @param refs
	 *        The declared references, see {@link Inputs#getInputs()}, which name the values.
	 * @param function
	 *        The function to evaluate.
	 * @return A function taking the value of each input, in declaration order.
	 */
	public static Function<Object[], Object> evaluator(List<InputRef> refs, InputFunction function) {
		List<String> names = InputRef.names(refs);
		return values -> function.compute(InputValues.of(names, values));
	}

	/**
	 * Whether the value of the given channel is computed from the given source, directly or over
	 * further channels in between.
	 *
	 * @param channel
	 *        The channel to test.
	 * @param source
	 *        The channel searched among the {@link ViewChannel#getInputs() inputs}.
	 * @return {@code false} for the source itself, unless it is computed from its own value in a
	 *         cycle.
	 */
	public static boolean isComputedFrom(ViewChannel channel, ViewChannel source) {
		return allInputs(channel).contains(source);
	}

	/**
	 * All channels the value of the given channel is computed from, directly or over further channels in
	 * between.
	 *
	 * @param channel
	 *        The channel to test.
	 * @return The channels in the order they are found, empty for a channel that is not computed.
	 */
	public static Set<ViewChannel> allInputs(ViewChannel channel) {
		return inputs(channel, input -> false);
	}

	/**
	 * The channels the value of the given channel is computed from like {@link #allInputs(ViewChannel)},
	 * without those a channel accepted by the given condition is computed from.
	 *
	 * @param channel
	 *        The channel to test.
	 * @param last
	 *        Whether the inputs of the given channel are left out.
	 */
	public static Set<ViewChannel> inputs(ViewChannel channel, Predicate<ViewChannel> last) {
		// Channels may be computed from each other in a cycle.
		Set<ViewChannel> result = new LinkedHashSet<>();
		Deque<ViewChannel> pending = new ArrayDeque<>(channel.getInputs());
		while (!pending.isEmpty()) {
			ViewChannel input = pending.pop();
			if (result.add(input) && !last.test(input)) {
				pending.addAll(input.getInputs());
			}
		}
		return result;
	}

	/**
	 * The channels a value written to the given channel arrives in: the channel itself, followed by
	 * the {@link ViewChannel#getWriteTarget() channel it hands the value on to}, and so on.
	 *
	 * @param channel
	 *        The channel written to.
	 */
	public static Set<ViewChannel> writeTargets(ViewChannel channel) {
		// Ends also for channels handing on to each other in a cycle.
		Set<ViewChannel> result = Collections.newSetFromMap(new IdentityHashMap<>());
		for (ViewChannel target = channel; target != null && result.add(target);) {
			target = target.getWriteTarget();
		}
		return result;
	}

	/**
	 * Follows the given channels: runs the given action whenever one of them takes a new value,
	 * once per change, however often a channel occurs among them.
	 *
	 * @param channels
	 *        The channels to follow.
	 * @param onChange
	 *        What to run, typically evaluating anew what depends on the channels.
	 * @return The registration ending the observation. It has to be disposed by whoever follows
	 *         the channels, at the latest when it is disposed itself.
	 */
	public static Registration observe(Collection<ViewChannel> channels, Runnable onChange) {
		Set<ViewChannel> distinct = Collections.newSetFromMap(new IdentityHashMap<>());
		distinct.addAll(channels);
		if (distinct.isEmpty()) {
			return Registration.NONE;
		}
		ViewChannel.ChannelListener listener = (sender, oldValue, newValue) -> onChange.run();
		List<Registration> registrations = new ArrayList<>(distinct.size());
		for (ViewChannel channel : distinct) {
			registrations.add(channel.addListener(listener));
		}
		return Registration.onDispose(() -> {
			for (Registration registration : registrations) {
				registration.dispose();
			}
		});
	}

}
