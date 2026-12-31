/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.admin.system;

import java.util.Collection;
import java.util.List;
import java.util.Map.Entry;
import java.util.stream.Collectors;

import com.top_logic.basic.Reloadable;
import com.top_logic.basic.ReloadableManager;
import com.top_logic.basic.ReloadableManager.ReloadFailure;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.module.BasicRuntimeModule;
import com.top_logic.basic.module.ManagedClass;
import com.top_logic.basic.module.ManagedClass.ServiceConfiguration;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.layout.admin.component.TLServiceUtils;
import com.top_logic.layout.configedit.ConfigEditorControl;
import com.top_logic.layout.provider.label.I18NClassNameProvider;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.layout.view.command.ActionValues;
import com.top_logic.util.Resources;
import com.top_logic.util.TLCollator;

/**
 * The functions of the pages <code>admin/system/services/overview.view.xml</code>, which lists the
 * application services by their categories, and
 * <code>admin/system/services/service-detail.view.xml</code>, which shows and edits the
 * configuration of one of them.
 *
 * @implNote The properties of the pages reference the public methods (<code>class#method</code>).
 *           They do not check the rights of the current user: every view referencing them demands the
 *           operation <code>Administration</code> itself, by its <code>access-control</code>.
 *
 * @see ServiceFunctions
 */
public class ServicesPage {

	/** Name of the input holding the module of the displayed service, a {@link BasicRuntimeModule}. */
	public static final String MODULE = "module";

	/** Name of the argument holding the {@link ReloadOutcome} a command reports. */
	public static final String OUTCOME = "outcome";

	/** Separator between the {@link #labels(Collection) labels} of several {@link Reloadable}s. */
	private static final String LABEL_SEPARATOR = ", ";

	/**
	 * Compares two service categories given by their labels, in the order the categories declare.
	 *
	 * <p>
	 * Categories of the same position are ordered by their labels. A label that names no category is
	 * ordered like a category without a declared position.
	 * </p>
	 *
	 * @param inputs
	 *        The inputs of the page, which are not used.
	 * @param left
	 *        The label of the first category, see
	 *        {@link ServiceFunctions#category(BasicRuntimeModule)}.
	 * @param right
	 *        The label of the second category.
	 * @return A negative number, zero, or a positive number, if the first category comes before, at
	 *         the same position, or after the second.
	 */
	public static int categoryCompare(InputValues inputs, Object left, Object right) {
		int byOrder = Integer.compare(categoryOrder(left), categoryOrder(right));
		if (byOrder != 0) {
			return byOrder;
		}
		return TLCollator.current().compare(String.valueOf(left), String.valueOf(right));
	}

	/**
	 * The tooltip of a service category given by its label.
	 *
	 * @param inputs
	 *        The inputs of the page, which are not used.
	 * @param row
	 *        The row, which is not used: the header of a group shows the tooltip as well.
	 * @param value
	 *        The label of the category, see {@link ServiceFunctions#category(BasicRuntimeModule)}.
	 * @return The description of the category, <code>null</code> if the label names no category or
	 *         the category has no description.
	 */
	public static String categoryTooltip(InputValues inputs, Object row, Object value) {
		Class<? extends ServiceCategory> category = categoryOf(value);
		if (category == null) {
			return null;
		}
		return Resources.getInstance().getString(ServiceCategory.label(category).tooltipOptional());
	}

	/**
	 * The position of the category with the given label in the current language.
	 */
	private static int categoryOrder(Object label) {
		Class<? extends ServiceCategory> category = categoryOf(label);
		return category == null ? ServiceCategory.DEFAULT_ORDER : ServiceCategory.order(category);
	}

	/**
	 * The category with the given label in the current language, <code>null</code> if there is
	 * none.
	 */
	private static Class<? extends ServiceCategory> categoryOf(Object label) {
		if (label == null) {
			return null;
		}
		for (Class<?> type : TypeIndex.getInstance().getSpecializations(ServiceCategory.class, true, true, true)) {
			@SuppressWarnings("unchecked")
			Class<? extends ServiceCategory> category = (Class<? extends ServiceCategory>) type;
			if (label.equals(ServiceFunctions.categoryLabel(category))) {
				return category;
			}
		}
		return null;
	}

	/**
	 * An editable copy of the configuration of the displayed service.
	 *
	 * @param inputs
	 *        The inputs of the page, of which {@link #MODULE} is read.
	 * @return A copy of the configuration that becomes effective with the next start of the
	 *         service, <code>null</code> if the service has no configuration, and without a module.
	 *
	 * @see TLServiceUtils#getServiceConfiguration(BasicRuntimeModule)
	 */
	public static ServiceConfiguration<? extends ManagedClass> configuration(InputValues inputs) {
		return configuration(module(inputs));
	}

	/**
	 * The {@link #configuration(InputValues) configuration} after a command has changed what is
	 * stored of it.
	 *
	 * @param values
	 *        The inputs of the command, of which {@link #MODULE} is read.
	 * @return An editable copy of the configuration stored now, <code>null</code> if the service
	 *         has no configuration, and without a module.
	 */
	public static ServiceConfiguration<? extends ManagedClass> storedConfiguration(ActionValues values) {
		return configuration((BasicRuntimeModule<?>) values.get(MODULE));
	}

	private static ServiceConfiguration<? extends ManagedClass> configuration(BasicRuntimeModule<?> module) {
		return module == null ? null : TLServiceUtils.getServiceConfiguration(module);
	}

	/**
	 * Whether the configuration of the displayed service may be changed in the application.
	 *
	 * @param inputs
	 *        The inputs of the page, of which {@link #MODULE} is read.
	 * @return Whether the service {@link #hasSettings(InputValues) has settings} and its
	 *         implementation does not refuse a configuration changed in the application,
	 *         <code>false</code> without a module.
	 *
	 * @see TLServiceUtils#isInAppEditable(BasicRuntimeModule)
	 */
	public static boolean configurationEditable(InputValues inputs) {
		BasicRuntimeModule<?> module = module(inputs);
		return module != null && TLServiceUtils.isInAppEditable(module) && hasSettings(inputs);
	}

	/**
	 * Whether the displayed service has settings a configuration form displays.
	 *
	 * @param inputs
	 *        The inputs of the page, of which {@link #MODULE} is read.
	 * @return Whether the service has a configuration with a property a configuration form
	 *         displays, <code>false</code> without a module.
	 *
	 * @see ConfigEditorControl#hasDisplayedProperty(ConfigurationItem)
	 */
	public static boolean hasSettings(InputValues inputs) {
		ServiceConfiguration<?> config = configuration(module(inputs));
		return config != null && ConfigEditorControl.hasDisplayedProperty(config);
	}

	private static BasicRuntimeModule<?> module(InputValues inputs) {
		return (BasicRuntimeModule<?>) inputs.get(MODULE);
	}

	/**
	 * What the user is told about a reload.
	 *
	 * @param values
	 *        The arguments of the message, of which {@link #OUTCOME} is read: the result of
	 *        {@link ReloadableFunctions#reload(Collection)}.
	 * @return The {@link #labels(Collection) names} of the reloaded {@link Reloadable}s, followed
	 *         by one line for each {@link Reloadable} that could not be reloaded, naming it and
	 *         the reason. <code>null</code> without an outcome.
	 */
	public static String report(ActionValues values) {
		ReloadOutcome outcome = (ReloadOutcome) values.get(OUTCOME);
		if (outcome == null) {
			return null;
		}
		Resources resources = Resources.getInstance();
		StringBuilder report = new StringBuilder();
		if (!outcome.reloaded().isEmpty()) {
			report.append(resources.getString(I18NConstants.RELOAD_DONE__NAMES.fill(labels(outcome.reloaded()))));
		}
		if (outcome.failed()) {
			if (report.length() > 0) {
				report.append('\n');
			}
			report.append(resources.getString(I18NConstants.RELOAD_FAILED));
			for (Entry<String, ReloadFailure> failure : outcome.failures().entrySet()) {
				report.append('\n');
				report.append(resources.getString(I18NConstants.RELOAD_FAILURE__NAME_REASON
					.fill(labels(List.of(failure.getKey())), failure.getValue().reason())));
			}
		}
		return report.toString();
	}

	/**
	 * The names of the {@link Reloadable}s registered under the given keys, in the order of the
	 * keys: the label of the implementation followed by the key in parentheses, or the key alone
	 * where no {@link Reloadable} is registered under it.
	 */
	private static String labels(Collection<String> keys) {
		return keys.stream()
			.map(key -> {
				Reloadable reloadable = ReloadableManager.getInstance().get(key);
				return reloadable == null ? key
					: I18NClassNameProvider.INSTANCE.getLabel(reloadable.getClass()) + " (" + key + ")";
			})
			.collect(Collectors.joining(LABEL_SEPARATOR));
	}

}
