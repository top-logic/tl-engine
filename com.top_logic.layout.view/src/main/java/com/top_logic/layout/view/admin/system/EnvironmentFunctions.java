/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.admin.system;

import java.lang.management.ManagementFactory;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Properties;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import javax.naming.Binding;
import javax.naming.Context;
import javax.naming.NamingEnumeration;
import javax.naming.NamingException;

import com.top_logic.basic.AliasDefinition;
import com.top_logic.basic.AliasManager;
import com.top_logic.basic.FileManager;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.core.workspace.Environment;
import com.top_logic.basic.util.ResKey;
import com.top_logic.model.search.expr.config.operations.FunctionOperations;
import com.top_logic.model.search.expr.config.operations.RequiresOperation;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.SideEffectFree;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.monitor.SystemEnvironmentBuilder;

/**
 * TL-Script functions listing the settings the application was started with in one table: the
 * configuration variables, the environment variables of the process, the JNDI values, the system
 * properties and the VM arguments, each as an {@link EnvironmentEntry} of its
 * {@link EnvironmentSection section}.
 *
 * <p>
 * {@link #entries()} reads all entries, the other functions describe one of them, e.g. the row of
 * a table. Every function describing an entry accepts no entry at all and answers with nothing.
 * The columns that only a configuration variable has are described by the functions of
 * {@link ConfigVariableFunctions} applied to the {@link #variable(EnvironmentEntry) variable} of an
 * entry.
 * </p>
 *
 * <p>
 * Values are revealed only where they are no secrets of the environment:
 * </p>
 * <ul>
 * <li>A value whose name is {@link SystemEnvironmentBuilder#protectedNames() protected} is hidden
 * in every section, see {@link ConfigVariableFunctions} for a configuration variable.</li>
 * <li>An environment variable or JNDI value is listed with its name in any case, but its value is
 * shown only, if a configuration variable reads it, i.e. its name is one of the
 * {@link AliasDefinition#getEnvironmentNames() environment names} of a configuration
 * variable.</li>
 * </ul>
 * <p>
 * A hidden value is displayed as the text
 * {@link com.top_logic.layout.form.I18NConstants#BLOCKED_VALUE_TEXT}.
 * </p>
 *
 * @implNote Every public static method here is a TL-Script function named by the
 *           {@link ScriptPrefix} of this class followed by the capitalized method name, so
 *           {@link #entries()} is called <code>environmentEntries</code>. The functions read the
 *           configuration of the installation, which requires the operation
 *           {@link FunctionOperations#ADMINISTRATION} in a script evaluated with the access rights
 *           of the current user.
 */
@ScriptPrefix(EnvironmentFunctions.PREFIX)
@RequiresOperation(FunctionOperations.ADMINISTRATION)
public class EnvironmentFunctions extends TLScriptFunctions {

	/** Prefix all function names of this class start with. */
	public static final String PREFIX = "environment";

	/**
	 * Name of the entry of the section {@link EnvironmentSection#SYSTEM_PROPERTY} listing the
	 * resource paths of the application.
	 *
	 * @see FileManager#getPaths()
	 */
	public static final String RESOURCE_PATH = "tl.resource.path";

	/** Prefix of a VM argument setting a system property. */
	public static final String SYSTEM_PROPERTY_ARGUMENT = "-D";

	/** Separator between the paths in the entry {@link #RESOURCE_PATH}. */
	private static final String PATH_SEPARATOR = ", ";

	/** Matches a VM argument setting a system property: <code>-Dkey=value</code>. */
	private static final Pattern SYSTEM_PROPERTY_ARGUMENT_PATTERN =
		Pattern.compile(Pattern.quote(SYSTEM_PROPERTY_ARGUMENT) + "([^=]+)=(.*)");

	/** Order of the entries: by section, then by name. */
	private static final Comparator<EnvironmentEntry> ORDER = Comparator
		.comparing(EnvironmentEntry::getSection)
		.thenComparing(EnvironmentEntry::getName, String.CASE_INSENSITIVE_ORDER)
		.thenComparing(EnvironmentEntry::getName);

	/**
	 * All settings the application was started with, ordered by their section and then by their
	 * name.
	 *
	 * @return A snapshot: the stored value of each configuration variable is the one found when it
	 *         was read.
	 *
	 * @see EnvironmentSection
	 */
	@Label("Configuration and environment")
	public static List<EnvironmentEntry> entries() {
		Map<String, String> systemProperties = new LinkedHashMap<>();
		Properties properties = System.getProperties();
		for (String name : properties.stringPropertyNames()) {
			systemProperties.put(name, properties.getProperty(name));
		}
		List<Path> paths = FileManager.getInstance().getPaths();
		if (!paths.isEmpty()) {
			systemProperties.put(RESOURCE_PATH,
				paths.stream().map(Path::toString).distinct().collect(Collectors.joining(PATH_SEPARATOR)));
		}

		return createEntries(AliasManager.getInstance().getDefinitions(), System.getenv(), jndiValues(),
			systemProperties, ManagementFactory.getRuntimeMXBean().getInputArguments(),
			SystemEnvironmentBuilder.protectedNames());
	}

	/**
	 * Creates the entries of all sections from the given settings.
	 *
	 * @param variables
	 *        The descriptions of the configuration variables.
	 * @param environment
	 *        The environment variables by their names.
	 * @param jndi
	 *        The JNDI values by their names below <code>tl/</code>.
	 * @param systemProperties
	 *        The system properties by their names.
	 * @param vmArguments
	 *        The arguments of the virtual machine.
	 * @param isProtected
	 *        Whether the value of a given name must not be displayed.
	 * @return The entries in the order of their sections and names.
	 */
	static List<EnvironmentEntry> createEntries(List<AliasDefinition> variables, Map<String, String> environment,
			Map<String, String> jndi, Map<String, String> systemProperties, List<String> vmArguments,
			Predicate<String> isProtected) {
		List<EnvironmentEntry> result = new ArrayList<>();

		Set<String> readNames = new HashSet<>();
		for (AliasDefinition variable : variables) {
			result.add(EnvironmentEntry.forVariable(variable));
			readNames.addAll(variable.getEnvironmentNames());
		}
		Predicate<String> hiddenUnlessRead = name -> !readNames.contains(name) || isProtected.test(name);
		addSettings(result, EnvironmentSection.ENVIRONMENT_VARIABLE, environment, hiddenUnlessRead);
		addSettings(result, EnvironmentSection.JNDI, jndi, hiddenUnlessRead);
		addSettings(result, EnvironmentSection.SYSTEM_PROPERTY, systemProperties, isProtected);

		for (String argument : vmArguments) {
			Matcher matcher = SYSTEM_PROPERTY_ARGUMENT_PATTERN.matcher(argument);
			if (matcher.matches()) {
				String key = matcher.group(1);
				result.add(EnvironmentEntry.forSetting(EnvironmentSection.VM_ARGUMENT, SYSTEM_PROPERTY_ARGUMENT + key,
					matcher.group(2), isProtected.test(key)));
			} else {
				result.add(EnvironmentEntry.forSetting(EnvironmentSection.VM_ARGUMENT, argument, null, false));
			}
		}

		result.sort(ORDER);
		return result;
	}

	private static void addSettings(List<EnvironmentEntry> result, EnvironmentSection section,
			Map<String, String> values, Predicate<String> hidden) {
		for (Entry<String, String> entry : values.entrySet()) {
			String name = entry.getKey();
			result.add(EnvironmentEntry.forSetting(section, name, entry.getValue(), hidden.test(name)));
		}
	}

	/**
	 * The JNDI values below <code>tl/</code> of the application context by their names, empty if
	 * the application has no such context.
	 *
	 * @see Environment#getTLEnvironment()
	 */
	private static Map<String, String> jndiValues() {
		Map<String, String> result = new LinkedHashMap<>();
		try {
			Context context = Environment.getTLEnvironment();
			if (context == null) {
				return result;
			}
			NamingEnumeration<Binding> bindings = context.listBindings("");
			try {
				while (bindings.hasMore()) {
					Binding binding = bindings.next();
					Object value = binding.getObject();
					result.put(binding.getName(), value == null ? null : value.toString());
				}
			} finally {
				bindings.close();
			}
		} catch (NamingException ex) {
			// No JNDI context available.
			return Collections.emptyMap();
		}
		return result;
	}

	/**
	 * The label of the section of the given entry.
	 *
	 * @param entry
	 *        The entry.
	 * @return The label of its {@link EnvironmentSection}, <code>null</code> without an entry.
	 *
	 * @see #sectionCompare(String, String)
	 */
	@Label("Section of an environment entry")
	@SideEffectFree
	public static String section(EnvironmentEntry entry) {
		return entry == null ? null : label(entry.getSection());
	}

	/**
	 * Compares two section labels by the order of their sections.
	 *
	 * @param left
	 *        The label of the first section, see {@link #section(EnvironmentEntry)}.
	 * @param right
	 *        The label of the second section.
	 * @return A negative number, zero, or a positive number, if the first section comes before, at
	 *         the same position as, or after the second. A label that names no section comes after
	 *         all sections.
	 */
	@Label("Compare environment sections")
	@SideEffectFree
	public static double sectionCompare(String left, String right) {
		return Integer.signum(Integer.compare(position(left), position(right)));
	}

	private static int position(String label) {
		for (EnvironmentSection section : EnvironmentSection.values()) {
			if (label(section).equals(label)) {
				return section.ordinal();
			}
		}
		return EnvironmentSection.values().length;
	}

	private static String label(EnvironmentSection section) {
		return Resources.getInstance().getString(ResKey.forEnum(section));
	}

	/**
	 * The name of the given entry.
	 *
	 * @param entry
	 *        The entry.
	 * @return The name, for a configuration variable including the enclosing <code>%</code>
	 *         characters, <code>null</code> without an entry.
	 */
	@Label("Name of an environment entry")
	@SideEffectFree
	public static String name(EnvironmentEntry entry) {
		return entry == null ? null : entry.getName();
	}

	/**
	 * The value of the given entry, for a configuration variable with all references to other
	 * variables expanded.
	 *
	 * @param entry
	 *        The entry.
	 * @return The value, or the replacement text for a hidden value, <code>null</code> for an
	 *         entry without value and without an entry.
	 *
	 * @see ConfigVariableFunctions#value(AliasDefinition)
	 */
	@Label("Value of an environment entry")
	@SideEffectFree
	public static String value(EnvironmentEntry entry) {
		if (entry == null) {
			return null;
		}
		AliasDefinition variable = entry.getVariable();
		if (variable != null) {
			return ConfigVariableFunctions.value(variable);
		}
		if (entry.isHidden()) {
			return Resources.getInstance().getString(com.top_logic.layout.form.I18NConstants.BLOCKED_VALUE_TEXT);
		}
		return entry.getValue();
	}

	/**
	 * Where the value of the given configuration variable came from.
	 *
	 * @param entry
	 *        The entry.
	 * @return The source of the value of a configuration variable, <code>null</code> for an entry
	 *         of another section and without an entry.
	 *
	 * @see ConfigVariableFunctions#source(AliasDefinition)
	 */
	@Label("Source of an environment entry")
	@SideEffectFree
	public static String source(EnvironmentEntry entry) {
		return ConfigVariableFunctions.source(variable(entry));
	}

	/**
	 * The description of the configuration variable of the given entry.
	 *
	 * @param entry
	 *        The entry.
	 * @return The description, <code>null</code> for an entry of another section and without an
	 *         entry.
	 */
	@Label("Configuration variable of an environment entry")
	@SideEffectFree
	public static AliasDefinition variable(EnvironmentEntry entry) {
		return entry == null ? null : entry.getVariable();
	}

	/**
	 * Why no value can be stored for the given entry.
	 *
	 * @param entry
	 *        The entry.
	 * @return The reason, <code>null</code> if a value can be stored.
	 *
	 * @see ConfigVariableFunctions#storeProblem(AliasDefinition)
	 */
	@Label("Why an environment entry cannot be set")
	public static ResKey storeProblem(EnvironmentEntry entry) {
		ResKey problem = noVariableProblem(entry);
		return problem != null ? problem : ConfigVariableFunctions.storeProblem(entry.getVariable());
	}

	/**
	 * Why the value stored for the given entry cannot be removed.
	 *
	 * @param entry
	 *        The entry.
	 * @return The reason, <code>null</code> if the stored value can be removed.
	 *
	 * @see ConfigVariableFunctions#removeProblem(AliasDefinition)
	 */
	@Label("Why the stored value of an environment entry cannot be removed")
	public static ResKey removeProblem(EnvironmentEntry entry) {
		ResKey problem = noVariableProblem(entry);
		return problem != null ? problem : ConfigVariableFunctions.removeProblem(entry.getVariable());
	}

	/**
	 * Stores a value for the configuration variable of the given entry.
	 *
	 * @param entry
	 *        The entry of the variable.
	 * @param value
	 *        The value to store.
	 *
	 * @throws TopLogicException
	 *         If {@link #storeProblem(EnvironmentEntry)} finds a reason against storing a value.
	 *
	 * @see ConfigVariableFunctions#store(AliasDefinition, String)
	 */
	@Label("Set the configuration variable of an environment entry")
	public static void store(EnvironmentEntry entry, String value) {
		check(noVariableProblem(entry));
		ConfigVariableFunctions.store(entry.getVariable(), value);
	}

	/**
	 * Removes the value stored for the configuration variable of the given entry.
	 *
	 * @param entry
	 *        The entry of the variable.
	 *
	 * @throws TopLogicException
	 *         If {@link #removeProblem(EnvironmentEntry)} finds a reason against removing the
	 *         value.
	 *
	 * @see ConfigVariableFunctions#remove(AliasDefinition)
	 */
	@Label("Remove the stored value of the configuration variable of an environment entry")
	public static void remove(EnvironmentEntry entry) {
		check(noVariableProblem(entry));
		ConfigVariableFunctions.remove(entry.getVariable());
	}

	private static ResKey noVariableProblem(EnvironmentEntry entry) {
		if (entry == null) {
			return I18NConstants.ERROR_NO_CONFIG_VARIABLE;
		}
		if (entry.getVariable() == null) {
			return I18NConstants.ERROR_NO_CONFIG_VARIABLE_ENTRY__NAME_SECTION.fill(entry.getName(),
				ResKey.forEnum(entry.getSection()));
		}
		return null;
	}

	private static void check(ResKey problem) {
		if (problem != null) {
			throw new TopLogicException(problem);
		}
	}

}
