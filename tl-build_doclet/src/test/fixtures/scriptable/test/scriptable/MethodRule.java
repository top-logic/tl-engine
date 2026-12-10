/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.scriptable;

import com.top_logic.basic.config.script.ScriptHidden;

/**
 * Interface with methods that are implemented by a script and methods that keep their Java
 * implementation.
 */
public interface MethodRule {

	/**
	 * Operation of MethodRule.
	 *
	 * @param input
	 *        The input of MethodRule.
	 * @return The result of MethodRule.
	 */
	Object runMethodRule(Object input);

	/**
	 * Default method of MethodRule.
	 *
	 * @return The default value of MethodRule.
	 */
	default Object plainDefault() {
		return null;
	}

	/**
	 * Default method hidden from scripts.
	 *
	 * @return The hidden value.
	 */
	@ScriptHidden
	default Object hiddenDefault() {
		return null;
	}

	/**
	 * Generic default method.
	 *
	 * @param <T>
	 *        The type of the input.
	 * @param input
	 *        The input of the generic default method.
	 * @return The input.
	 */
	default <T> T genericDefault(T input) {
		return input;
	}

	/**
	 * Overloaded default method.
	 *
	 * @return The value without input.
	 */
	default Object overloadedDefault() {
		return null;
	}

	/**
	 * Overloaded default method with an input.
	 *
	 * @param input
	 *        The input of the overloaded default method.
	 * @return The value for the input.
	 */
	default Object overloadedDefault(Object input) {
		return input;
	}

}
