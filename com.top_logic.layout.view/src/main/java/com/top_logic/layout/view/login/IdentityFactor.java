/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.login;

import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.layout.react.ReactContext;

/**
 * A way for the user of a session to confirm, within that session, that they are the holder of its
 * account, offered by {@link VerifyIdentityAction} besides the password and the external sign-ins.
 *
 * <p>
 * The factors an application offers are listed in {@link IdentityFactorsConfig}. When the identity
 * is to be confirmed, every factor is asked whether it is {@link #isOffered(Person) offered} to the
 * session's account; each one that is gets a button in the dialog, labelled with its
 * {@link #getLabel() label} and {@link #getIcon() icon}. A click on it
 * {@link #confirm(ReactContext, Person, Runnable, Runnable) starts the confirmation}.
 * </p>
 *
 * <p>
 * A factor confirms nothing but the account it is handed: a proof given for any other account is a
 * proof not given.
 * </p>
 *
 * @see VerifyIdentityAction
 */
public interface IdentityFactor {

	/**
	 * Configuration of an {@link IdentityFactor}.
	 *
	 * <p>
	 * The {@link #getName() name} identifies the factor in the {@link IdentityFactorsConfig}, so
	 * that an application configuration can address it.
	 * </p>
	 */
	interface Config<I extends IdentityFactor> extends PolymorphicConfiguration<I>, NamedConfigMandatory {

		/** Configuration name for {@link #getLabel()}. */
		String LABEL = "label";

		/** Configuration name for {@link #getImage()}. */
		String IMAGE = "image";

		/**
		 * The label of the button confirming with this factor.
		 */
		@Name(LABEL)
		@Mandatory
		ResKey getLabel();

		/**
		 * The icon of the button confirming with this factor.
		 */
		@Name(IMAGE)
		@Nullable
		ThemeImage getImage();
	}

	/**
	 * The label of the button confirming with this factor.
	 */
	ResKey getLabel();

	/**
	 * The icon of the button confirming with this factor, <code>null</code> for none.
	 */
	ThemeImage getIcon();

	/**
	 * Whether the given account can confirm its identity with this factor now.
	 *
	 * <p>
	 * Asked without side effects each time the identity is to be confirmed.
	 * </p>
	 */
	boolean isOffered(Person account);

	/**
	 * Starts the confirmation of the given account with this factor.
	 *
	 * <p>
	 * Called only for an account this factor {@link #isOffered(Person) is offered} to, from the click
	 * on its button in the dialog asking for the confirmation, which stays open below whatever this
	 * opens. Exactly one of the two callbacks is run, at most once: {@code onConfirmed} only when
	 * the given account itself has proven that its holder is at the keyboard.
	 * </p>
	 *
	 * @param context
	 *        The context of the window the confirmation is asked for in.
	 * @param account
	 *        The account of the session, the only one whose proof counts.
	 * @param onConfirmed
	 *        Continues what waits for the confirmation.
	 * @param onCancel
	 *        Reports that the confirmation was not given, leaving the user in the dialog to choose
	 *        again.
	 */
	void confirm(ReactContext context, Person account, Runnable onConfirmed, Runnable onCancel);

}
