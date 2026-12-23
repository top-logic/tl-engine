/*
 * SPDX-FileCopyrightText: 2011 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.table;

import com.top_logic.basic.col.TypedAnnotatable;
import com.top_logic.basic.col.TypedAnnotatable.Property;
import com.top_logic.knowledge.wrap.person.PersonalConfiguration;

/**
 * Factory for personalization keys.
 * 
 * <p>
 * A model stores user-specific personalizations identified by a {@link ConfigKey} in the personal
 * configuration.
 * </p>
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public abstract class ConfigKey {

	private static final Property<Boolean> PREVENT_PERSONALIZATION_PROPERTY =
		TypedAnnotatable.property(Boolean.class, "preventPersonalization", Boolean.FALSE);

	/**
	 * Creates a {@link ConfigKey}.
	 * 
	 * <p>
	 * Note: Protected to allow instantiation during test.
	 * </p>
	 */
	protected ConfigKey() {
		// Can be created only through static factories.
	}

	/**
	 * A unique attribute name for {@link PersonalConfiguration#setValue(String, Object)} and
	 * {@link PersonalConfiguration#getValue(String)}.
	 */
	public abstract String get();

	/**
	 * No personalization possible.
	 */
	public static ConfigKey none() {
		return None.INSTANCE;
	}

	/**
	 * Returns a {@link ConfigKey} that provides the given <code>name</code>.
	 * 
	 * @param name
	 *        The value to return in {@link ConfigKey#get()}. May be <code>null</code>.
	 * @return A {@link ConfigKey} that provides the given <code>name</code>.
	 */
	public static ConfigKey named(String name) {
		if (name == null) {
			return none();
		}
		return new ConfigKey() {

			@Override
			public String get() {
				return name;
			}
		};
	}

	/**
	 * Creates a {@link ConfigKey} derived from a given one.
	 * 
	 * <p>
	 * The result {@link ConfigKey} returns the value of the original key followed by the given
	 * suffix.
	 * </p>
	 * 
	 * <p>
	 * If the original key returns <code>null</code>, also the returned key returns
	 * <code>null</code>.
	 * </p>
	 * 
	 * @param orig
	 *        The {@link ConfigKey} to derive key from.
	 * @param suffix
	 *        Suffix of returned {@link ConfigKey}.
	 */
	public static ConfigKey derived(final ConfigKey orig, final String suffix) {
		if (orig == none()) {
			return orig;
		}
		if (suffix.isEmpty()) {
			return orig;
		}
		return new ConfigKey() {

			@Override
			public String get() {
				String origGet = orig.get();
				if (origGet == null) {
					return null;
				}
				return origGet + suffix;
			}
		};
	}

	/**
	 * Disable personalization relative to the given model.
	 * 
	 * @param model
	 *        The model for which personalization should be disabled.
	 */
	public static void setPreventPersonalization(TypedAnnotatable model) {
		model.set(PREVENT_PERSONALIZATION_PROPERTY, true);
	}

	/**
	 * Whether personalization is {@link #setPreventPersonalization(TypedAnnotatable) disabled}
	 * relative to the given model.
	 */
	public static boolean preventPersonalization(TypedAnnotatable model) {
		return model.isSet(PREVENT_PERSONALIZATION_PROPERTY);
	}

	private static final class None extends ConfigKey {
		/**
		 * Singleton {@link ConfigKey.None} instance.
		 */
		public static final ConfigKey.None INSTANCE = new ConfigKey.None();

		private None() {
			// Singleton constructor.
		}

		@Override
		public String get() {
			return null;
		}
	}

}
