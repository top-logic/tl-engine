/*
 * SPDX-FileCopyrightText: 2020 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.ui;

import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;

import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.layout.form.CheckException;
import com.top_logic.layout.form.Constraint;
import com.top_logic.layout.form.FormField;
import com.top_logic.layout.form.constraints.AbstractConstraint;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.query.ModelReferences;
import com.top_logic.util.Resources;

/**
 * {@link Constraint} for {@link FormField}s containing {@link Expr TL-Script expressions} checking
 * that all model references contained in the script can be resolved and that the script uses no
 * variable it does not define.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public final class ModelReferenceChecker extends AbstractConstraint {

	/**
	 * Singleton {@link ModelReferenceChecker} instance.
	 */
	public static final ModelReferenceChecker INSTANCE = new ModelReferenceChecker(Collections::emptyList);

	private final Supplier<List<String>> _variables;

	/**
	 * Creates a {@link ModelReferenceChecker}.
	 *
	 * @param variables
	 *        The names of the variables a checked script may use without defining them, see
	 *        {@link ModelReferences#checkModelElements(Expr, List)}. They are requested on every check, since they
	 *        may depend on other values edited in the same form.
	 */
	public ModelReferenceChecker(Supplier<List<String>> variables) {
		_variables = variables;
	}

	@Override
	public boolean check(Object value) throws CheckException {
		if (value != null) {
			try {
				ModelReferences.checkModelElements((Expr) value, _variables.get());
			} catch (I18NRuntimeException ex) {
				throw new CheckException(Resources.getInstance().getString(ex.getErrorKey()));
			}
		}
		return true;
	}

}
