/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.misc.DescendingConfigurationItemVisitor;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.channel.InputRef;
import com.top_logic.layout.view.channel.InputScript;
import com.top_logic.layout.view.channel.Supplies;
import com.top_logic.layout.view.channel.WithParameters;
import com.top_logic.layout.view.security.AccessCheck;
import com.top_logic.layout.view.security.CommandAccess;

/**
 * Factory for the combined {@link ViewExecutabilityRule} of a {@link ViewCommand} from its
 * configured {@link ViewCommand.Config#getExecutability() rules}.
 *
 * <p>
 * Instantiates the configured rules, {@link ContextDependentRule#bind(ViewContext) binds} any that
 * depend on the build-time {@link ViewContext} (e.g. security rules resolving an enclosing scope),
 * and combines them. Shared by every element that hosts commands (panels, buttons, forms, app bar)
 * so that rule construction — and in particular context binding — is uniform.
 * </p>
 *
 * <p>
 * The rules are instantiated in the {@link ActionScope} of the arguments they decide over, so that a
 * {@link ScriptedRule script rule} sees them as variables: the {@link CommandArguments arguments} of
 * a command, or the single value an element supplies to the rules of one of its properties (see
 * {@link #scope(ConfigurationItem, String)}). The script editor finds the same scope through the
 * {@link ActionScopeDefinition}s of the configurations holding the rules.
 * </p>
 */
public class ViewExecutabilityRules {

	/**
	 * Builds the combined executability rule for the given configured rules.
	 *
	 * @param ruleConfigs
	 *        The configured rules (from {@link ExecutabilityConfig#getExecutability()}).
	 * @param context
	 *        The build-time context of the guarded command, passed to
	 *        {@link ContextDependentRule#bind(ViewContext)}.
	 * @param scope
	 *        The names of the arguments the rules decide over.
	 * @return The combined rule, or {@link ViewExecutabilityRule#ALWAYS_EXECUTABLE} when no rules are
	 *         configured.
	 * @throws ConfigurationError
	 *         If one of the rules cannot be instantiated, e.g. a script using a name that is not
	 *         defined in the given scope.
	 */
	public static ViewExecutabilityRule build(
			List<PolymorphicConfiguration<? extends ViewExecutabilityRule>> ruleConfigs, ViewContext context,
			ActionScope scope) {
		if (ruleConfigs.isEmpty()) {
			return ViewExecutabilityRule.ALWAYS_EXECUTABLE;
		}
		DefaultInstantiationContext problems = new DefaultInstantiationContext(ViewExecutabilityRules.class);
		InstantiationContext instantiation = scope.bind(problems);
		List<ViewExecutabilityRule> rules = new ArrayList<>();
		for (PolymorphicConfiguration<? extends ViewExecutabilityRule> ruleConfig : ruleConfigs) {
			ViewExecutabilityRule rule = instantiation.getInstance(ruleConfig);
			if (rule != null) {
				bind(rule, context);
				rules.add(rule);
			}
		}
		if (problems.hasErrors()) {
			// A rule left out would let the guarded operation through.
			throw new ConfigurationError("Invalid executability rules at " + ruleConfigs.get(0).location() + ".");
		}
		return CombinedViewExecutabilityRule.combine(rules);
	}

	/**
	 * Checks the rules in the given view.
	 *
	 * <p>
	 * A rule is only created when what it guards is displayed. A mistake in its configuration, e.g. a
	 * script using a name that is not defined in the {@link ActionScope} of the rule, would be found
	 * no earlier. Therefore, each rule is created once when the view is instantiated, in the scope the
	 * {@link ActionScopeDefinition}s around it define, whatever it guards: a command of any trigger, an
	 * element, the rows to drag or the {@link AccessCheck access} to an operation.
	 * </p>
	 *
	 * @param context
	 *        The context instantiating the view, where the problems are reported.
	 * @param view
	 *        The configuration of the view.
	 */
	public static void checkRules(InstantiationContext context, ViewElement.Config view) {
		new RuleChecker(context).check(view);
	}

	/**
	 * Appends the rule a command {@link ViewCommand#getIntrinsicRule() brings of its own} to the
	 * rules built for its use site.
	 *
	 * <p>
	 * The rules built for the use site decide first, so that a configured rule hiding the command
	 * (e.g. a {@link VisibleIf}) takes effect even where the command's own rule would only disable
	 * it. The command's own rule is bound to the same context as the configured ones, so both
	 * decide from the place the command is displayed in.
	 * </p>
	 *
	 * @param context
	 *        The build-time context of the guarded command, {@code null} for a command built
	 *        outside a view (its own rule is then left unbound).
	 * @param command
	 *        The command contributing a rule of its own.
	 * @param configured
	 *        The rule built from the command's configuration.
	 * @return The rule deciding over the command, both parts taken into account.
	 */
	public static ViewExecutabilityRule withIntrinsicRule(ViewContext context, ViewCommand command,
			ViewExecutabilityRule configured) {
		ViewExecutabilityRule intrinsic = command.getIntrinsicRule();
		if (intrinsic == ViewExecutabilityRule.ALWAYS_EXECUTABLE) {
			return configured;
		}
		if (context != null) {
			bind(intrinsic, context);
		}
		if (configured == ViewExecutabilityRule.ALWAYS_EXECUTABLE) {
			return intrinsic;
		}
		return CombinedViewExecutabilityRule.combine(List.of(configured, intrinsic));
	}

	/**
	 * Builds the combined rule of a command, deciding over its {@link CommandArguments arguments}.
	 *
	 * <p>
	 * The configured {@link ViewCommand.Config#getExecutability() rules} come first, followed by
	 * the {@link CommandAccess checks} of the {@link ViewCommand.Config#getAccess() access} the
	 * command declares. The first rule refusing the command decides, so a configured rule hiding
	 * the command (e.g. a {@link VisibleIf}) takes effect even where an access check would only
	 * disable it.
	 * </p>
	 *
	 * <p>
	 * The rules are instantiated in the {@link ViewCommand.Config#ruleScope(ActionScope) rule scope}
	 * of the command. Where its default argument is not the main argument of the command - the
	 * rules of an {@link UploadCommand} decide over the value of its trigger or its first input, not over the
	 * uploaded file - the rules see the arguments of the command with that default (see
	 * {@link DefaultArgumentRule}).
	 * </p>
	 *
	 * @param config
	 *        The configuration of the command.
	 * @param trigger
	 *        The name of the value the trigger of the command supplies, {@code null} for a trigger
	 *        supplying none.
	 * @param context
	 *        The build-time context of the command.
	 */
	public static ViewExecutabilityRule build(ViewCommand.Config config, String trigger, ViewContext context) {
		return build(config, ActionScope.ofTrigger(trigger), context);
	}

	/**
	 * Builds the combined rule of a command run by a trigger that may supply several values, see
	 * {@link #build(ViewCommand.Config, String, ViewContext)}.
	 *
	 * @param triggerScope
	 *        The scope the trigger supplies, see
	 *        {@link CommandArguments#of(ViewCommand.Config, ActionScope)}.
	 */
	public static ViewExecutabilityRule build(ViewCommand.Config config, ActionScope triggerScope,
			ViewContext context) {
		ActionScope scope = config.ruleScope(triggerScope);
		ViewExecutabilityRule access = CommandAccess.create(config, scope, context);
		ViewExecutabilityRule configured = build(config.getExecutability(), context, scope);
		ViewExecutabilityRule combined;
		if (access == ViewExecutabilityRule.ALWAYS_EXECUTABLE) {
			combined = configured;
		} else if (configured == ViewExecutabilityRule.ALWAYS_EXECUTABLE) {
			combined = access;
		} else {
			combined = CombinedViewExecutabilityRule.combine(List.of(configured, access));
		}
		String ruleDefault = scope.defaultName();
		if (ruleDefault == null || ruleDefault.equals(CommandArguments.of(config, triggerScope).mainName())) {
			return combined;
		}
		return DefaultArgumentRule.select(combined, ruleDefault);
	}

	/**
	 * Builds the combined rule of a rule property of an element, deciding over the value the
	 * element supplies.
	 *
	 * @param holder
	 *        The configuration holding the rules.
	 * @param property
	 *        The name of the rule property, a list of {@link ViewExecutabilityRule} configurations
	 *        annotated with {@link Supplies}.
	 * @param context
	 *        The build-time context of the element.
	 * @see #scope(ConfigurationItem, String)
	 */
	@SuppressWarnings("unchecked")
	public static ViewExecutabilityRule build(ConfigurationItem holder, String property, ViewContext context) {
		PropertyDescriptor descriptor = descriptor(holder, property);
		return build((List<PolymorphicConfiguration<? extends ViewExecutabilityRule>>) holder.value(descriptor),
			context, scope(holder, descriptor));
	}

	/**
	 * The scope of the rules in a property of an element that supplies them a value of its own,
	 * e.g. the row of a table whose drag the rules allow.
	 *
	 * <p>
	 * The property declares the supplied value with {@link Supplies}: its default name, and the
	 * property of the element renaming it, looked up like for an {@link InputScript} (see
	 * {@link InputScript#suppliedName(ConfigurationItem, Supplies)}). The supplied value is the
	 * default argument. The rules of an {@link InputExecutabilityConfig} see its
	 * {@link InputExecutabilityConfig#getInputs() inputs} before it, those of an element attaching
	 * further values to its items the {@link WithParameters#getParameters() parameters} after it.
	 * </p>
	 *
	 * @param holder
	 *        The configuration holding the rules.
	 * @param property
	 *        The name of the rule property.
	 * @return The scope of the supplied value, {@link ActionScope#NONE} for a property declaring
	 *         none.
	 */
	public static ActionScope scope(ConfigurationItem holder, String property) {
		return scope(holder, descriptor(holder, property));
	}

	private static ActionScope scope(ConfigurationItem holder, PropertyDescriptor property) {
		List<Supplies> supplies = InputScript.supplies(property);
		if (supplies.isEmpty()) {
			return ActionScope.NONE;
		}
		List<String> names = new ArrayList<>();
		if (holder instanceof InputExecutabilityConfig config) {
			names.addAll(InputRef.names(config.getInputs()));
		}
		for (Supplies supplied : supplies) {
			names.add(InputScript.suppliedName(holder, supplied));
		}
		String supplied = names.get(names.size() - 1);
		names.addAll(parameters(holder));
		return ActionScope.of(names, supplied);
	}

	/** The names of the further values the rules of the given configuration see beside an item. */
	static List<String> parameters(ConfigurationItem holder) {
		return holder instanceof WithParameters parameterized ? parameterized.getParameters() : List.of();
	}

	/**
	 * The scope of the given rule configuration when it is one of the rules of a property of the
	 * given configuration declaring a supplied value, for
	 * {@link ActionScopeDefinition#actionScope(ConfigurationItem, ActionScope)}.
	 *
	 * @param holder
	 *        The configuration holding the rules.
	 * @param part
	 *        A configuration directly contained in the holder.
	 * @return The {@link #scope(ConfigurationItem, String) scope} of the property holding the part,
	 *         {@code null} if the part is in no property declaring a supplied value.
	 */
	public static ActionScope suppliedScope(ConfigurationItem holder, ConfigurationItem part) {
		for (PropertyDescriptor property : holder.descriptor().getProperties()) {
			if (InputScript.supplies(property).isEmpty()) {
				continue;
			}
			if (holder.value(property) instanceof List<?> rules && containsPart(rules, part)) {
				return scope(holder, property);
			}
		}
		return null;
	}

	private static boolean containsPart(List<?> list, ConfigurationItem part) {
		for (Object entry : list) {
			if (entry == part) {
				return true;
			}
		}
		return false;
	}

	private static PropertyDescriptor descriptor(ConfigurationItem holder, String property) {
		PropertyDescriptor descriptor = holder.descriptor().getProperty(property);
		if (descriptor == null) {
			throw new IllegalArgumentException(
				"No property '" + property + "' in '" + holder.getConfigurationInterface().getName() + "'.");
		}
		return descriptor;
	}

	private static void bind(ViewExecutabilityRule rule, ViewContext context) {
		if (rule instanceof ContextDependentRule contextDependent) {
			contextDependent.bind(context);
		}
	}

	/**
	 * Creates the rules of a configuration tree, each in the scope of its position.
	 */
	private static final class RuleChecker extends DescendingConfigurationItemVisitor {

		private final InstantiationContext _context;

		/** The configuration whose parts are visited, {@code null} at the root. */
		private ConfigurationItem _container;

		/** The scope at the position of the {@link #_container}. */
		private ActionScope _scope = ActionScope.NONE;

		RuleChecker(InstantiationContext context) {
			_context = context;
		}

		void check(ConfigurationItem root) {
			handleProperties(root);
		}

		@Override
		protected void handleProperties(ConfigurationItem config) {
			if (config == null) {
				return;
			}
			ConfigurationItem container = _container;
			ActionScope outer = _scope;
			ActionScope scope =
				container instanceof ActionScopeDefinition definition ? definition.actionScope(config, outer) : outer;
			if (config instanceof PolymorphicConfiguration<?> part && isRule(part)) {
				scope.bind(_context).getInstance(part);
				return;
			}
			_container = config;
			_scope = scope;
			super.handleProperties(config);
			_container = container;
			_scope = outer;
		}

		@Override
		protected void handlePlainProperty(ConfigurationItem config, PropertyDescriptor property) {
			// Holds no rules.
		}

		private static boolean isRule(PolymorphicConfiguration<?> config) {
			Class<?> implementation = config.getImplementationClass();
			return implementation != null && ViewExecutabilityRule.class.isAssignableFrom(implementation);
		}
	}
}
