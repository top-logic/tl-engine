/*
 * SPDX-FileCopyrightText: 2016 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.demo.layout.form.declarative.config;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Encrypted;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.basic.credential.SecretSource;
import com.top_logic.basic.credential.SecretSourceFormat;
import com.top_logic.layout.form.values.edit.annotation.PropertyEditor;
import com.top_logic.layout.form.values.edit.editor.TokenEditor;

/**
 * {@link TypeDemos} part for demonstrating special editors.
 */
@DisplayOrder({
	SpecialEditors.PASSWORD,
	SpecialEditors.TOKEN,
	SpecialEditors.TOKEN_MANDATORY,
})
public interface SpecialEditors extends ConfigurationItem {

	/** Configuration name for {@link #getPassword()}. */
	String PASSWORD = "password";

	/** Configuration name for {@link #getToken()}. */
	String TOKEN = "token";

	/** Configuration name for {@link #getTokenMandatory()}. */
	String TOKEN_MANDATORY = "token-mandatory";

	/**
	 * A mandatory token that is displayed only once in a dialog when generated.
	 *
	 * <p>
	 * The configuration holds only the name of the token. The generated token is written to the
	 * secret storage of the installation under that name.
	 * </p>
	 */
	@Mandatory
	@Format(SecretSourceFormat.class)
	@PropertyEditor(TokenEditor.class)
	@Name(TOKEN_MANDATORY)
	@Label("Token (mandatory)")
	PolymorphicConfiguration<? extends SecretSource> getTokenMandatory();

	/**
	 * An optional token that is displayed only once in a dialog when generated.
	 *
	 * <p>
	 * Similar to {@link #getTokenMandatory()}, but this property is optional.
	 * </p>
	 */
	@Format(SecretSourceFormat.class)
	@PropertyEditor(TokenEditor.class)
	@Name(TOKEN)
	PolymorphicConfiguration<? extends SecretSource> getToken();

	/**
	 * A password that is stored encrypted.
	 *
	 * <p>
	 * The {@link Encrypted} annotation ensures that the value is encrypted when persisted and
	 * displayed in the UI as a password field with masked characters.
	 * </p>
	 */
	@Encrypted
	@Name(PASSWORD)
	String getPassword();

}