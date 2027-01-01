/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.bpe.execution.model.storage;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.bpe.execution.model.Token;
import com.top_logic.element.meta.kbbased.storage.AbstractDerivedStorage;
import com.top_logic.element.meta.kbbased.storage.TypedDerivedStorage;

/**
 * Computes {@link Token#DURATION_IN_MINUTES_ATTR}, how long a {@link Token} has been or was
 * active.
 */
public class TokenDurationStorage extends TypedDerivedStorage<Token> {

	/**
	 * Creates a {@link TokenDurationStorage} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public TokenDurationStorage(InstantiationContext context, AbstractDerivedStorage.Config<?> config) {
		super(context, config, Token.class);
	}

	@Override
	protected Object getValue(Token object) {
		return object.calculateDurationInMinutes();
	}

}
