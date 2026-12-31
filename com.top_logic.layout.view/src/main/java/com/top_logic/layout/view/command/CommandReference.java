/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewUnitControl;

/**
 * A {@link ViewCommand} that offers a command of an enclosing element at a second place.
 *
 * <p>
 * The reference names a command that an element around it declares: a panel, a dialog, a section of
 * an accordion, the app bar. The nearest element declaring the name wins.
 * Commands an element contributes to its surroundings, like the edit commands of a form, cannot be
 * referenced.
 * </p>
 *
 * <pre>
 * &lt;button&gt;
 *     &lt;command-ref name="approve"/&gt;
 * &lt;/button&gt;
 * </pre>
 *
 * <p>
 * The second offer is the same command: it runs in the context of the original with the same inputs
 * and rules, and shows its label, its icon and its executability as they are at any time, whether the
 * original is displayed or not. A command that is only offered by references is declared with
 * {@link com.top_logic.layout.react.control.button.CommandPlacement#NONE}.
 * </p>
 *
 * <p>
 * At the reference, the {@link Config#getLabel() label}, the {@link Config#getImage() image}, the
 * {@link Config#getTooltip() tooltip}, the {@link Config#getDisplay() display mode}, the
 * {@link Config#getPlacement() placement} and the {@link Config#getClique() clique} can be set. A
 * value set there replaces the one of the original, also one the original computes. Setting any other
 * property is an error. The {@link Config#getKey() key} of the original triggers the original only, and
 * the {@link Config#getTone() tone} is the one of the original whatever clique the reference has.
 * </p>
 */
@InApp
public class CommandReference implements ViewCommand {

	/**
	 * Configuration for {@link CommandReference}.
	 */
	@TagName("command-ref")
	public interface Config extends ViewCommand.Config {

		@Override
		@ClassDefault(CommandReference.class)
		Class<? extends ViewCommand> getImplementationClass();

		/**
		 * The name of the command to offer, declared by an enclosing element.
		 */
		@Override
		@Name(NAME)
		@Mandatory
		String getName();
	}

	/**
	 * The properties that can be set at a reference, each with the property computing its value,
	 * which has no effect then.
	 */
	private static final Map<String, Optional<String>> OWN_PROPERTIES = ownProperties();

	/** The properties making up the reference itself. */
	private static final Set<String> REFERENCE_PROPERTIES =
		Set.of(PolymorphicConfiguration.IMPLEMENTATION_CLASS_NAME, ViewCommand.Config.NAME);

	private final Config _config;

	/**
	 * Creates a new {@link CommandReference} from configuration.
	 */
	@CalledByReflection
	public CommandReference(InstantiationContext context, Config config) {
		_config = config;
		for (PropertyDescriptor property : config.descriptor().getProperties()) {
			String name = property.getPropertyName();
			if (!OWN_PROPERTIES.containsKey(name) && !REFERENCE_PROPERTIES.contains(name)
				&& !property.isDerived() && !property.hasContainerAnnotation() && config.valueSet(property)) {
				context.error("The property '" + name + "' cannot be set at the reference to the command '"
					+ config.getName() + "' at " + config.location()
					+ ", it is the one of the referenced command. Can be set: " + OWN_PROPERTIES.keySet() + ".");
			}
		}
	}

	private static Map<String, Optional<String>> ownProperties() {
		Map<String, Optional<String>> result = new LinkedHashMap<>();
		result.put(ViewCommand.Config.LABEL, Optional.of(ViewCommand.Config.LABEL_EXPR));
		result.put(ViewCommand.Config.IMAGE, Optional.of(ViewCommand.Config.IMAGE_EXPR));
		result.put(ViewCommand.Config.TOOLTIP, Optional.of(ViewCommand.Config.TOOLTIP_EXPR));
		result.put(ViewCommand.Config.DISPLAY, Optional.empty());
		result.put(ViewCommand.Config.PLACEMENT, Optional.empty());
		result.put(ViewCommand.Config.CLIQUE, Optional.empty());
		return result;
	}

	/**
	 * The referenced command name.
	 */
	public String getReferenceName() {
		return _config.getName();
	}

	/**
	 * Creates the model offering the referenced command at the place of this reference.
	 *
	 * @param context
	 *        The context of the element hosting the reference, in whose {@link CommandScope} the
	 *        command is looked up.
	 * @param trigger
	 *        The scope the trigger at the place of the reference supplies, {@link ActionScope#NONE}
	 *        for a trigger supplying nothing. The value of the trigger is the main argument of the
	 *        command, under the name the command itself gives its main argument. Further values are
	 *        passed by name: each takes the place of the input or the parameter of the command with
	 *        the same name, for its rules and its actions. A further value named like the main
	 *        argument is the main argument instead of the value of the trigger.
	 */
	ViewCommandModel createModel(ViewContext context, ActionScope trigger) {
		ViewCommandModel original = resolve(context);
		ViewCommand.Config config = original.getConfig();
		ViewCommandModel result = ViewCommandModel.forCommand(original.getContext(), original.getCommand(),
			offered(original), scopeFor(config, trigger));
		result.initOriginal(original);
		ViewUnitControl.registerDependency(context, original.getContext());
		return result;
	}

	/**
	 * The scope the given trigger supplies to the command with the given configuration: the value of
	 * the trigger is renamed to the main argument of the command.
	 */
	private static ActionScope scopeFor(ViewCommand.Config config, ActionScope trigger) {
		List<String> names = new ArrayList<>(trigger.names());
		if (trigger.defaultName() == null) {
			return trigger;
		}
		names.remove(trigger.defaultName());
		String mainArgument = new CommandArguments(config.getInputs(), null).mainName();
		if (names.contains(mainArgument)) {
			// The value passed by name shadows the first input, which is the main argument.
			return ActionScope.of(names, null);
		}
		names.add(mainArgument);
		return ActionScope.of(names, mainArgument);
	}

	private ViewCommandModel resolve(ViewContext context) {
		String name = getReferenceName();
		CommandScope scope = context.getScope(CommandScope.class);
		if (scope != null && scope.resolveCommand(name) instanceof ViewCommandModel result) {
			return result;
		}
		Set<String> available = scope == null ? Set.of() : scope.commandNames();
		throw new ConfigurationError(available.isEmpty()
			? I18NConstants.ERROR_NO_COMMAND_TO_REFERENCE__NAME_LOCATION.fill(name, _config.location())
			: I18NConstants.ERROR_UNKNOWN_COMMAND_REF__NAME_LOCATION_AVAILABLE.fill(name, _config.location(),
				String.join(", ", available)));
	}

	/**
	 * The configuration of the given referenced command with the properties set at this reference.
	 */
	private ViewCommand.Config offered(ViewCommandModel original) {
		ViewCommand.Config result = TypedConfiguration.copy(original.getConfig());
		ConfigurationDescriptor descriptor = result.descriptor();
		result.reset(descriptor.getProperty(ViewCommand.Config.KEY));
		OWN_PROPERTIES.forEach((name, computing) -> {
			PropertyDescriptor own = _config.descriptor().getProperty(name);
			if (_config.valueSet(own)) {
				result.update(descriptor.getProperty(name), _config.value(own));
				computing.ifPresent(expression -> result.reset(descriptor.getProperty(expression)));
			}
		});
		// The clique says where the second offer stands, not how destructive the command is.
		result.update(descriptor.getProperty(ViewCommand.Config.TONE), original.getTone());
		return result;
	}

	/**
	 * {@inheritDoc}
	 *
	 * @implNote Not called: {@link ViewCommandModel#forCommand(ViewContext, ViewCommand, ViewCommand.Config, String)}
	 *           builds a model running the referenced command.
	 */
	@Override
	public void execute(ReactContext context, Object input) {
		throw new UnsupportedOperationException(
			"The reference to the command '" + getReferenceName() + "' at " + _config.location()
				+ " is not run through the model of the command.");
	}
}
