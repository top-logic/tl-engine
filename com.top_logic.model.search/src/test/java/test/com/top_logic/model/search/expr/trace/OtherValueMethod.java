/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.expr.trace;

import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.FunctionCall;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.operations.ArgumentDescriptor;
import com.top_logic.model.search.expr.config.operations.ScriptFunction;

/**
 * Test {@link ScriptFunction} reading an attribute of the object referenced by the
 * {@link AbstractScriptTracerTest#OTHER} reference of its first argument.
 *
 * <p>
 * The second argument is the name of the attribute to read. Each read is done through
 * {@link TLObject#tValue(TLStructuredTypePart)}.
 * </p>
 *
 * @see TestScriptTracerJavaFunctions
 */
public class OtherValueMethod extends ScriptFunction {

	/**
	 * The name of the function.
	 */
	public static final String NAME = "testOtherValueMethod";

	private static final ArgumentDescriptor DESCRIPTOR = ArgumentDescriptor.builder()
		.mandatory("self")
		.mandatory("attribute")
		.build();

	/**
	 * Creates an {@link OtherValueMethod}.
	 */
	public OtherValueMethod() {
		super(NAME);
	}

	@Override
	public ArgumentDescriptor descriptor() {
		return DESCRIPTOR;
	}

	@Override
	public boolean isSideEffectFree(SearchExpression[] arguments) {
		return true;
	}

	@Override
	public Object eval(FunctionCall call, Object[] arguments, EvalContext definitions) {
		TLObject self = SearchExpression.asTLObject(call, arguments[0]);
		if (self == null) {
			return null;
		}
		String attribute = SearchExpression.asString(arguments[1]);
		TLObject other = (TLObject) self.tValue(self.tType().getPartOrFail(AbstractScriptTracerTest.OTHER));
		if (other == null) {
			return null;
		}
		return other.tValue(other.tType().getPartOrFail(attribute));
	}

}
