/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.field.FieldSpec;
import com.top_logic.layout.react.field.ReactFieldControlProvider;
import com.top_logic.layout.react.control.form.ReactPasswordInputControl;
import com.top_logic.model.annotate.TLTypeKind;
import com.top_logic.model.annotate.TargetType;

/**
 * {@link ReactFieldControlProvider} that renders a masked password input for string attributes.
 *
 * <p>
 * Selected for an attribute via a {@code <input-control><impl class="..."/></input-control>}
 * annotation. Reuses the generic {@link ReactPasswordInputControl}.
 * </p>
 *
 * <p>
 * The {@link #previewText(FieldSpec, Object) preview} of a password never reveals it: a password
 * that is set is stood for by {@link #MASK}, whatever it is.
 * </p>
 *
 * <p>
 * The input of a secret that must not end up in a recorded script takes its value from the browser
 * only, see {@link Config#getBrowserOnly()}.
 * </p>
 */
@Label("Password input")
@InApp
@TargetType(TLTypeKind.STRING)
public class PasswordInputControlProvider implements ReactFieldControlProvider {

	/**
	 * Configuration options for {@link PasswordInputControlProvider}.
	 */
	public interface Config extends PolymorphicConfiguration<PasswordInputControlProvider> {

		/** Configuration name for {@link #getBrowserOnly()}. */
		String BROWSER_ONLY = "browser-only";

		@Override
		@ClassDefault(PasswordInputControlProvider.class)
		Class<? extends PasswordInputControlProvider> getImplementationClass();

		/**
		 * Whether only the user can enter the value, in the browser.
		 *
		 * <p>
		 * By default, the script recorder records what is entered in plain text, so that a script
		 * logging in or creating an account has the password when it is replayed. An agent operating
		 * the page can enter a password, too.
		 * </p>
		 *
		 * <p>
		 * Activate this option for a secret that must not be kept in a script, e.g. the key of an
		 * external service. The recorded script then contains no step for the input. When it is
		 * replayed, the field keeps the value it has, and the secret must be entered by hand. An
		 * agent cannot enter a value.
		 * </p>
		 */
		@Name(BROWSER_ONLY)
		boolean getBrowserOnly();
	}

	/**
	 * Stands for a password that is set, whatever its value and length.
	 */
	public static final String MASK = "\u2022\u2022\u2022\u2022\u2022\u2022\u2022\u2022";

	private final boolean _browserOnly;

	/**
	 * Creates a {@link PasswordInputControlProvider} without options.
	 */
	public PasswordInputControlProvider() {
		this(false);
	}

	/**
	 * Creates a configured {@link PasswordInputControlProvider}.
	 */
	@CalledByReflection
	public PasswordInputControlProvider(InstantiationContext context, Config config) {
		this(config.getBrowserOnly());
	}

	/**
	 * Creates a {@link PasswordInputControlProvider}.
	 *
	 * @param browserOnly
	 *        See {@link Config#getBrowserOnly()}.
	 */
	protected PasswordInputControlProvider(boolean browserOnly) {
		_browserOnly = browserOnly;
	}

	@Override
	public ReactControl createControl(ReactContext context, FieldSpec field, FieldModel model) {
		return new ReactPasswordInputControl(context, model, _browserOnly);
	}

	@Override
	public String previewText(FieldSpec field, Object value) {
		return value == null || value.toString().isEmpty() ? "" : MASK;
	}
}
