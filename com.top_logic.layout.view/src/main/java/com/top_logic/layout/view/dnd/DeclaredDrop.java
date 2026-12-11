/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.dnd;

import com.top_logic.model.search.script.ImplicitVariables;
import com.top_logic.layout.view.command.ActionScope;
import com.top_logic.layout.view.command.ViewActions;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.dnd.AcceptedKinds;
import com.top_logic.layout.react.control.dnd.DropMode;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.DeletedObjects;
import com.top_logic.layout.view.channel.InputRef;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.LiveExecutability;
import com.top_logic.layout.view.command.ViewAction;
import com.top_logic.layout.view.command.ViewExecutabilityRules;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.tool.execution.ExecutableState;

/**
 * A {@link DropConfig} instantiated for the element declaring it: its action chain instantiated,
 * its refusal function compiled, and the {@link DropSignature} the element assigns it.
 *
 * <p>
 * An element compiles its drops once, when it is instantiated, and {@link #bind(ViewContext,
 * ReactControl, Runnable, List) binds} them to every control it creates.
 * </p>
 *
 * @param config
 *        What the drop accepts, when it applies and where it publishes the objects it refers to.
 * @param signature
 *        Whether the drop is made on the control as a whole, onto a single item of it or at a place
 *        in the order of its items, and which objects it refers to there.
 * @param actions
 *        The instantiated action chain applying the drop.
 * @param refuseIf
 *        The compiled {@link DropConfig#getRefuseIf()}, {@code null} without one.
 */
public record DeclaredDrop(DropConfig config, DropSignature signature, List<ViewAction> actions,
		QueryExecutor refuseIf) {

	/**
	 * The names of the {@link DropArguments arguments} of this drop.
	 */
	public List<String> names() {
		return DropArguments.names(config, signature);
	}

	/**
	 * Instantiates the action chain of the given drop and compiles its refusal function, so that
	 * applying the drop only has to run them.
	 *
	 * <p>
	 * The refusal function and the actions are compiled against the {@link DropArguments arguments}
	 * of the drop. Options the drop cannot use with the given signature are reported as
	 * configuration errors: a channel or a name for a {@link DropReference} the signature does not
	 * have, and target rules on a drop other than one onto a single item - such as a drop onto a cell
	 * of a grid, which has no target.
	 * </p>
	 *
	 * @param context
	 *        The context the actions are instantiated in, and where problems are reported.
	 * @param config
	 *        The declared drop.
	 * @param signature
	 *        What the element makes the drop on, and the objects the drop refers to there.
	 */
	public static DeclaredDrop compile(InstantiationContext context, DropConfig config,
			DropSignature signature) {
		checkOptions(context, config, signature);
		DropArguments.check(context, config, signature);
		ActionScope scope = DropArguments.scope(config, signature);
		List<ViewAction> actions = ViewActions.instantiate(context, config.getActions(), scope);
		Expr refuseIf = config.getRefuseIf();
		return new DeclaredDrop(config, signature, actions,
			ImplicitVariables.compileOptional(refuseIf, DropArguments.names(config, signature),
				com.top_logic.layout.view.channel.I18NConstants.HINT_DECLARE_INPUT));
	}

	/**
	 * Reports the options of the given drop its signature gives no meaning.
	 */
	private static void checkOptions(InstantiationContext context, DropConfig config, DropSignature signature) {
		String mode = signature.mode().wireName();
		for (DropReference reference : DropReference.ALL) {
			if (reference.channel().apply(config) != null && !signature.references().contains(reference)) {
				context.error("A <" + DropConfig.TAG_NAME + "> of mode '" + mode + "' declares '"
					+ reference.channelProperty() + "', but refers to no such object; it publishes "
					+ describeChannels(signature) + " (at " + config.location() + ").");
			}
		}
		if (!config.getTargetExecutability().isEmpty()
			&& (signature.mode() != DropMode.ONTO || !signature.references().contains(DropReference.TARGET))) {
			context.error("A <" + DropConfig.TAG_NAME + "> of mode '" + mode + "' has no target item its '"
				+ DropConfig.TARGET_EXECUTABILITY + "' could decide over; only a drop onto a single item declares one"
				+ " (at " + config.location() + ").");
		}
	}

	private static String describeChannels(DropSignature signature) {
		List<String> properties = signature.references().stream()
			.map(DropReference::channelProperty)
			.filter(property -> property != null)
			.toList();
		return properties.isEmpty() ? "nothing" : "only through " + String.join(", ", properties);
	}

	/**
	 * The {@link DropBinding} applying the given drops to the given control, resolved for the
	 * session of the given context: the channels of the references against the view, the rules
	 * against the context.
	 *
	 * <p>
	 * The control-wide {@link DropConfig#getExecutability() executability} of each drop is followed
	 * while the control is displayed, and a change of it runs the given refresh.
	 * </p>
	 *
	 * @param context
	 *        The context of the view the control is displayed in.
	 * @param control
	 *        The control accepting the drops.
	 * @param refresh
	 *        Announces the {@link DropBinding#acceptedKinds() accepted kinds} and the
	 *        {@link DropBinding#dropModes() modes} of the binding to the client again.
	 * @param drops
	 *        The compiled drops, in declaration order.
	 */
	public static DropBinding bind(ViewContext context, ReactControl control, Runnable refresh,
			List<DeclaredDrop> drops) {
		List<DropBinding.Drop> resolved = new ArrayList<>(drops.size());
		for (DeclaredDrop drop : drops) {
			resolved.add(drop.resolve(context, control, refresh));
		}
		return new DropBinding(context, resolved);
	}

	/**
	 * The kinds this drop accepts: those {@link DropConfig#getAccept() declared}, every drag where
	 * none is.
	 */
	public AcceptedKinds acceptedKinds() {
		List<String> accept = config.getAccept();
		return accept.isEmpty() ? AcceptedKinds.ANY : AcceptedKinds.of(accept);
	}

	/**
	 * This drop resolved for the session of the given context.
	 *
	 * <p>
	 * Where the refusal function reads a value the user must not read ({@link ReadDenied}), the
	 * drop is refused, explained by {@link ReadDenied#getErrorKey()}.
	 * </p>
	 *
	 * @see #bind(ViewContext, ReactControl, Runnable, List)
	 */
	private DropBinding.Drop resolve(ViewContext context, ReactControl control, Runnable refresh) {
		Map<DropReference, ViewChannel> channels = new HashMap<>();
		for (DropReference reference : signature.references()) {
			ChannelRef channelRef = reference.channel().apply(config);
			if (channelRef != null) {
				channels.put(reference, context.resolveChannel(channelRef));
			}
		}

		Supplier<ExecutableState> executability;
		if (config.getExecutability().isEmpty()) {
			executability = () -> ExecutableState.EXECUTABLE;
		} else {
			LiveExecutability live = LiveExecutability.create(config, context, refresh);
			live.followWhileDisplayed(context, control, refresh);
			executability = live::getState;
		}

		InputRef inputRef = config.getInput();
		Supplier<?> input;
		if (inputRef == null) {
			input = null;
		} else {
			ViewChannel inputChannel = context.resolveChannel(inputRef.getChannel());
			input = () -> DeletedObjects.withoutDeleted(inputChannel.get());
		}

		QueryExecutor compiledRefuseIf = refuseIf;
		return new DropBinding.Drop(acceptedKinds(), signature, channels,
			actions,
			executability,
			ViewExecutabilityRules.build(config, DropConfig.TARGET_EXECUTABILITY, context),
			compiledRefuseIf == null ? null
				: (objects, references) -> {
					return compiledRefuseIf.executeWithOr(Args.some(arguments(objects, references)),
							ReadDenied.INSTANCE.getErrorKey());
				},
			names(),
			input);
	}

	/**
	 * The values of the variables of the refusal function: the dropped objects, followed by the
	 * referenced ones and the value of the input, see
	 * {@link DropArguments#names(DropConfig, DropSignature)}.
	 */
	private static Object[] arguments(List<?> objects, List<?> references) {
		Object[] result = new Object[references.size() + 1];
		result[0] = objects;
		for (int n = 0; n < references.size(); n++) {
			result[n + 1] = references.get(n);
		}
		return result;
	}

}
