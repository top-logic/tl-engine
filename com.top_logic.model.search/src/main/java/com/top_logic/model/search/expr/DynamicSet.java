/*
 * SPDX-FileCopyrightText: 2021 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.search.expr.config.operations.ArgumentDescriptor;
import com.top_logic.model.search.expr.config.operations.ScriptFunction;
import com.top_logic.model.security.DiscoverRight;

/**
 * The function <code>set</code> updating an attribute of an object, where the {@link TLStructuredTypePart
 * attribute} is computed when the script runs.
 *
 * @see Update
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public final class DynamicSet extends ScriptFunction {

	/** Singleton {@link DynamicSet} instance. */
	public static final DynamicSet INSTANCE = new DynamicSet();

	private static final ArgumentDescriptor DESCRIPTOR = ArgumentDescriptor.builder()
		.mandatory("object")
		.mandatory("attribute")
		.mandatory("value")
		.build();

	private DynamicSet() {
		super("set");
	}

	@Override
	public ArgumentDescriptor descriptor() {
		return DESCRIPTOR;
	}

	@Override
	public SideEffect getSideEffect(SearchExpression[] arguments) {
		return SideEffect.DATABASE;
	}

	@Override
	public Object eval(FunctionCall call, Object[] arguments, EvalContext definitions) {
		TLObject obj = SearchExpression.asTLObjectNonNull(call, arguments[0]);
		TLStructuredTypePart part = SearchExpression.asTypePart(call.arguments().get(1), arguments[1]);
		Object value = arguments[2];

		if (call.usesSecurity()) {
			Update.checkWritePermission(obj, part);
			DiscoverRight.checkNewTargets(obj, part, value);
		}

		obj.tUpdate(part, value);
		return null;
	}

}
