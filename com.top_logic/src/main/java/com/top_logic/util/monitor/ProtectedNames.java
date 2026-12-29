/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.monitor;

import java.util.List;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.annotation.DefaultContainer;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.format.RegExpValueProvider;

/**
 * Names of configuration variables, system properties and VM arguments whose values must not be
 * displayed.
 */
public class ProtectedNames {

	/**
	 * Configuration of the {@link ProtectedNames}.
	 * 
	 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
	 */
	public interface Config extends ConfigurationItem {

		/**
		 * List of {@link Pattern} that an alias key must match, if its value must not be displayed.
		 * 
		 * <p>
		 * Aliases may hold informations that must not be displayed here, e.g. passwords. If an
		 * alias matches one of the returned pattern, then not the actual value but a replacement is
		 * displayed instead.
		 * </p>
		 */
		@DefaultContainer
		@EntryTag("protected-alias")
		List<PatternConfig> getProtectedAliases();

	}

	/**
	 * Configuration of a {@link Pattern}.
	 * 
	 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
	 */
	public interface PatternConfig extends ConfigurationItem {

		/**
		 * {@link Pattern} that an alias key must match, if its value must not be displayed.
		 */
		@Format(RegExpValueProvider.class)
		@Mandatory
		Pattern getPattern();

	}

	/**
	 * Test whether the value of a configuration variable, system property or VM argument with a
	 * given name must not be displayed.
	 *
	 * <p>
	 * A name is protected, if one of the {@link Config#getProtectedAliases() protected
	 * patterns} is found in it.
	 * </p>
	 *
	 * @return A {@link Predicate} accepting the protected names, e.g. <code>%DB_PASSWORD%</code>.
	 */
	public static Predicate<String> protectedNames() {
		List<Pattern> patterns =
			ApplicationConfig.getInstance().getConfig(Config.class).getProtectedAliases()
				.stream()
				.map(PatternConfig::getPattern)
				.collect(Collectors.toList());
		return name -> patterns.stream().anyMatch(pattern -> pattern.matcher(name).find());
	}

}
