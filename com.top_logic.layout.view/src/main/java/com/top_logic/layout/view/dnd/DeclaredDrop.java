/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.dnd;

import com.top_logic.model.search.script.ImplicitVariables;
import com.top_logic.layout.view.command.ActionArguments;
import com.top_logic.layout.view.command.ActionScope;
import com.top_logic.layout.view.command.ViewActions;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.dnd.AcceptedKinds;
import com.top_logic.layout.react.control.dnd.DropMode;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.LiveExecutability;
import com.top_logic.layout.view.command.ViewAction;
import com.top_logic.layout.view.command.ViewExecutabilityRule;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.tool.execution.ExecutableState;

/**
 * A {@link DropOperationConfig} instantiated for the element declaring it: its action chain instantiated,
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
 *        The compiled {@link DropOperationConfig#getRefuseIf()}, {@code null} without one.
 */
public record DeclaredDrop(DropOperationConfig config, DropSignature signature, List<ViewAction> actions,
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
	public static DeclaredDrop compile(InstantiationContext context, DropOperationConfig config,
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
	 * {@link #compile(InstantiationContext, DropOperationConfig, DropSignature) Compiles} the drops
	 * declared for an element, in declaration order.
	 *
	 * @param signature
	 *        The {@link DropSignature} the element applies a drop of the given configuration with.
	 */
	public static <D extends DropOperationConfig> List<DeclaredDrop> compileAll(InstantiationContext context,
			List<D> configs, Function<? super D, DropSignature> signature) {
		List<DeclaredDrop> result = new ArrayList<>(configs.size());
		for (D config : configs) {
			result.add(compile(context, config, signature.apply(config)));
		}
		return result;
	}

	/**
	 * Reports the options of the given drop its signature gives no meaning.
	 */
	private static void checkOptions(InstantiationContext context, DropOperationConfig config, DropSignature signature) {
		String mode = signature.mode().wireName();
		for (DropReference reference : DropReference.ALL) {
			if (reference.channel().apply(config) != null && !signature.references().contains(reference)) {
				context.error("A <" + DropArguments.tagName(config) + "> of mode '" + mode + "' declares '"
					+ reference.channelProperty() + "', but refers to no such object; it publishes "
					+ describeChannels(signature) + " (at " + config.location() + ").");
			}
		}
		if (!config.getTargetExecutability().isEmpty()
			&& (signature.mode() != DropMode.ONTO || !signature.references().contains(DropReference.TARGET))) {
			context.error("A <" + DropArguments.tagName(config) + "> of mode '" + mode + "' has no target item its '"
				+ DropOperationConfig.TARGET_EXECUTABILITY + "' could decide over; only a drop onto a single item declares one"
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
	 * The control-wide {@link DropOperationConfig#getExecutability() executability} of each drop is followed
	 * while the control is displayed, and a change of it runs the given refresh.
	 * </p>
	 *
	 * @param context
	 *        The context of the view the control is displayed in.
	 * @param control
	 *        The control accepting the drops.
	 * @param refresh
	 *        Announces the {@link DropBinding#acceptedKinds() accepted kinds}, the
	 *        {@link DropBinding#dropModes() modes} and the {@link DropBinding#fileDrops() file
	 *        drops} of the binding to the client again.
	 * @param drops
	 *        The compiled drops, in declaration order.
	 */
	public static DropBinding bind(ViewContext context, ReactControl control, Runnable refresh,
			List<DeclaredDrop> drops) {
		List<DropBinding.Drop> objectDrops = new ArrayList<>();
		List<DropBinding.FileDrop> fileDrops = new ArrayList<>();
		for (DeclaredDrop drop : drops) {
			if (drop.config() instanceof FileDropConfig config) {
				fileDrops.add(drop.resolveFileDrop(config, context, control, refresh));
			} else {
				objectDrops.add(drop.resolveDrop((DropConfig) drop.config(), context, control, refresh));
			}
		}
		return new DropBinding(context, objectDrops, fileDrops);
	}

	/**
	 * The kinds a drop of the given configuration accepts: those {@link DropConfig#getAccept()
	 * declared}, every drag where none is.
	 */
	private static AcceptedKinds acceptedKinds(DropConfig config) {
		List<String> accept = config.getAccept();
		return accept.isEmpty() ? AcceptedKinds.ANY : AcceptedKinds.of(accept);
	}

	private DropBinding.Drop resolveDrop(DropConfig dropConfig, ViewContext context, ReactControl control,
			Runnable refresh) {
		LiveExecutability targets = targetRules(context);
		return new DropBinding.Drop(acceptedKinds(dropConfig), signature, channels(context), actions,
			executability(context, control, refresh), targetRule(targets), refusal(), names(), targets::inputValues);
	}

	private DropBinding.FileDrop resolveFileDrop(FileDropConfig fileConfig, ViewContext context,
			ReactControl control, Runnable refresh) {
		LiveExecutability targets = targetRules(context);
		return new DropBinding.FileDrop(fileConfig.getAccept(), fileConfig.isMultiple(), signature,
			channels(context), actions, executability(context, control, refresh), targetRule(targets), refusal(),
			names(), targets::inputValues);
	}

	/**
	 * The channels declared for the references of this drop, resolved against the given view.
	 */
	private Map<DropReference, ViewChannel> channels(ViewContext context) {
		Map<DropReference, ViewChannel> channels = new HashMap<>();
		for (DropReference reference : signature.references()) {
			ChannelRef channelRef = reference.channel().apply(config);
			if (channelRef != null) {
				channels.put(reference, context.resolveChannel(channelRef));
			}
		}
		return channels;
	}

	/**
	 * The control-wide state of this drop, followed while the control is displayed.
	 */
	private Supplier<ExecutableState> executability(ViewContext context, ReactControl control, Runnable refresh) {
		if (config.getExecutability().isEmpty()) {
			return () -> ExecutableState.EXECUTABLE;
		}
		LiveExecutability live = LiveExecutability.create(config, context, refresh);
		live.followWhileDisplayed(context, control, refresh);
		return live::getState;
	}

	/**
	 * The rules deciding over the target item, which see the current values of the inputs beside it.
	 * They are asked for each place a drop is made at, so nothing follows them.
	 */
	private LiveExecutability targetRules(ViewContext context) {
		return LiveExecutability.createForItems(config, DropOperationConfig.TARGET_EXECUTABILITY, context, () -> {
			// Never attached, there is nothing to update.
		});
	}

	/**
	 * The given rules as rule over the target item and the {@link DropArguments#parameters(DropOperationConfig)
	 * further values} of the place, beside the inputs the rules read themselves.
	 */
	private static ViewExecutabilityRule targetRule(LiveExecutability targets) {
		return new ViewExecutabilityRule() {
			@Override
			public ExecutableState isExecutable(Object target) {
				return targets.getState(target);
			}

			@Override
			public ExecutableState isExecutableFor(ActionArguments arguments) {
				Map<String, Object> parameters = new HashMap<>();
				for (String name : arguments.names()) {
					if (!name.equals(arguments.defaultName())) {
						parameters.put(name, arguments.get(name));
					}
				}
				return targets.getState(arguments.value(), parameters);
			}
		};
	}

	/**
	 * The refusal function of this drop over its {@link DropArguments arguments}, {@code null} for a
	 * drop without one.
	 *
	 * <p>
	 * Where the refusal function reads a value the user must not read ({@link ReadDenied}), the
	 * drop is refused, explained by {@link ReadDenied#getErrorKey()}.
	 * </p>
	 */
	private Function<ActionArguments, Object> refusal() {
		QueryExecutor compiledRefuseIf = refuseIf;
		if (compiledRefuseIf == null) {
			return null;
		}
		List<String> names = names();
		return arguments -> compiledRefuseIf.executeWithOr(Args.some(arguments.values(names).toArray()),
			ReadDenied.INSTANCE.getErrorKey());
	}

}
