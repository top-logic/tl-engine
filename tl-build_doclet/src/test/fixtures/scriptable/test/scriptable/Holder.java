/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.scriptable;

import java.util.List;
import java.util.Map;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Binding;
import com.top_logic.basic.config.annotation.Derived;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.InstanceFormat;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.script.NoScriptImplementation;

/**
 * Configuration referencing implementable interfaces.
 */
public interface Holder extends ConfigurationItem {

	/**
	 * Directly bound interface.
	 */
	PolymorphicConfiguration<Provider> getProvider();

	/**
	 * Interface bound through a sub-interface of the polymorphic configuration, which a script
	 * configuration does not implement.
	 */
	CallbackConfig getCallback();

	/**
	 * Interface as list element type.
	 */
	List<PolymorphicConfiguration<? extends Listed>> getListed();

	/**
	 * Interface as map value type, a map has a key property.
	 */
	Map<String, PolymorphicConfiguration<Mapped>> getMapped();

	/**
	 * Interface with type parameters.
	 */
	PolymorphicConfiguration<Generic<String>> getGeneric();

	/**
	 * Interface from the class path without source.
	 */
	PolymorphicConfiguration<Runnable> getRunnable();

	/**
	 * Second reference to an exported interface.
	 */
	PolymorphicConfiguration<Provider> getOtherProvider();

	/**
	 * Interface as array element type.
	 */
	PolymorphicConfiguration<ArrayEntry>[] getArray();

	/**
	 * Interface as element type of a list with a format of its own.
	 */
	@Format(Object.class)
	List<PolymorphicConfiguration<FormattedListed>> getFormattedListed();

	/**
	 * Interface of an instance-valued property.
	 */
	@InstanceFormat
	Instance getInstance();

	/**
	 * Interface as element type of an instance-valued list.
	 */
	@InstanceFormat
	List<InstanceListed> getInstanceListed();

	/**
	 * Interface redeclaring a method of {@link Object}.
	 */
	PolymorphicConfiguration<WithObjectMethod> getWithObjectMethod();

	/**
	 * Interface as element type of a list with key property.
	 */
	@Key("name")
	List<PolymorphicConfiguration<Keyed>> getKeyed();

	/**
	 * Interface of a single valued property with a format of its own.
	 */
	@Format(Object.class)
	PolymorphicConfiguration<Formatted> getFormatted();

	/**
	 * Interface as element type of an instance-valued list with a format of its own.
	 */
	@Format(Object.class)
	@InstanceFormat
	List<FormattedInstance> getFormattedInstance();

	/**
	 * Interface of a property with a value binding.
	 */
	@Binding(Object.class)
	PolymorphicConfiguration<Bound> getBound();

	/**
	 * Interface annotated to accept no script.
	 */
	PolymorphicConfiguration<Excluded> getExcluded();

	/**
	 * Interface whose super interface is annotated to accept no script.
	 */
	PolymorphicConfiguration<ExcludedSub> getExcludedSub();

	/**
	 * Interface of a property annotated to accept no script.
	 */
	@NoScriptImplementation
	PolymorphicConfiguration<PropertyExcluded> getPropertyExcluded();

	/**
	 * Instance-valued property of an interface whose instances are created from a specific
	 * configuration type.
	 */
	@InstanceFormat
	ConfiguredThing getConfiguredThing();

	/**
	 * Interface-valued property that is neither a configuration nor instance-valued.
	 */
	Plain getPlain();

	/**
	 * Interface with methods that keep their Java implementation.
	 */
	PolymorphicConfiguration<MethodRule> getMethodRule();

	/**
	 * Interface with an overloaded abstract method.
	 */
	PolymorphicConfiguration<Overloaded> getOverloaded();

	/**
	 * Interface with a generic abstract method.
	 */
	PolymorphicConfiguration<GenericMethod> getGenericMethod();

	/**
	 * Interface of a derived property.
	 */
	@Derived("x")
	PolymorphicConfiguration<DerivedValue> getDerivedValue();

}
