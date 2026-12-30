/*
 * SPDX-FileCopyrightText: 2017 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.layout.meta.expression;

import com.top_logic.basic.CollectionUtil;
import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.Logger;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.util.Utils;
import com.top_logic.event.infoservice.InfoService;
import com.top_logic.knowledge.wrap.Wrapper;
import com.top_logic.layout.form.FormField;
import com.top_logic.layout.form.ValueListener;
import com.top_logic.tool.boundsec.HandlerResult;

/**
 * {@link ValueListener} for the {@link ExpressionSelectorComponent}: When the selected expression
 * changes, the search/report is loaded and the fields for publishing it are updated.
 * 
 * @author <a href="mailto:jst@top-logic.com">Jan Stolzenburg</a>
 */
final class ExpressionSelectedListener<W extends Wrapper> implements ValueListener {

	private final ExpressionSelectorComponent<W> _component;

	ExpressionSelectedListener(ExpressionSelectorComponent<W> component) {
		_component = component;
	}

	@Override
	public void valueChanged(FormField field, Object oldValue, Object newValue) {
		Object singleSelection = CollectionUtil.getFirst(newValue);
		Class<W> wrapperClass = _component.getWrapperClass();
		if ((singleSelection != null) && !wrapperClass.isInstance(singleSelection)) {
			error("Field " + field.getLabel() + " contains object of wrong type. Expected type: "
					+ Utils.debug(wrapperClass) + ", actual object: " + singleSelection);
			return;
		}
		W expression = wrapperClass.cast(singleSelection);
		_component.updatePublishFields(expression);
		if (!_component.isActive()) {
			return;
		}
		HandlerResult result = _component.showExpression(expression);
		if (!result.isSuccess()) {
			result.logError();
			I18NRuntimeException problem = result.getException();
			InfoService.showWarning(problem.getErrorKey(), ExceptionUtil.reasonKey(problem.getCause()));
		}
	}

	private void error(String message) {
		Logger.error(message, ExpressionSelectedListener.class);
	}

}
