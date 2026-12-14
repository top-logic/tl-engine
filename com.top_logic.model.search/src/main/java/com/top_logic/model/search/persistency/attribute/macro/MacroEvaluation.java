/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.persistency.attribute.macro;

import static com.top_logic.model.search.expr.query.QueryExecutor.*;

import java.io.IOException;
import java.io.UncheckedIOException;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.basic.DefaultDisplayContext;
import com.top_logic.layout.basic.DummyDisplayContext;
import com.top_logic.layout.form.model.utility.MaskedValues;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.search.persistency.attribute.tempate.TemplateStorageMapping;
import com.top_logic.util.model.ModelService;

/**
 * Evaluation of a rendering {@link SearchExpression} for an object, independent of the user
 * interface that shows the result.
 *
 * <p>
 * The value of a {@link MacroAttribute}, and the value of a template attribute (see
 * {@link TemplateStorageMapping}), is a function that takes the object the attribute belongs to
 * and produces HTML. The function either writes its output while it is evaluated, or returns an
 * {@link HTMLFragment} that writes it.
 * </p>
 */
public class MacroEvaluation {

	private MacroEvaluation() {
		// Only static members.
	}

	/**
	 * Evaluates the given function for the given object and writes the HTML it produces.
	 *
	 * <p>
	 * If the function reads a value the user must not read ({@link ReadDenied}), the
	 * {@link MaskedValues#placeholder()} is written as text.
	 * </p>
	 *
	 * @param context
	 *        The context to write in.
	 * @param out
	 *        The writer to write the HTML to.
	 * @param self
	 *        The object to evaluate the function for, the single argument of the function.
	 * @param fun
	 *        The function to evaluate.
	 */
	public static void write(DisplayContext context, TagWriter out, Object self, SearchExpression fun)
			throws IOException {
		QueryExecutor executor =
			interpret(PersistencyLayer.getKnowledgeBase(), ModelService.getApplicationModel(), fun);
		Object result;
		try {
			result = executor.executeWith(context, out, Args.some(self));
		} catch (ReadDenied ex) {
			out.writeText(MaskedValues.placeholder());
			return;
		}
		if (result instanceof HTMLFragment fragment) {
			// The function could not write directly, but returned a fragment. Write it now.
			fragment.write(context, out);
		}
	}

	/**
	 * The HTML source the given function produces for the given object.
	 *
	 * <p>
	 * The function is evaluated in the context of the running interaction, where there is one,
	 * and in a context of its own otherwise.
	 * </p>
	 *
	 * @param self
	 *        The object to evaluate the function for, the single argument of the function.
	 * @param fun
	 *        The function to evaluate, or {@code null}.
	 * @return The HTML source, the empty string for no function.
	 */
	public static String toHtml(Object self, SearchExpression fun) {
		if (fun == null) {
			return "";
		}
		TagWriter out = new TagWriter();
		try {
			write(displayContext(), out, self, fun);
		} catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
		return out.toString();
	}

	private static DisplayContext displayContext() {
		if (DefaultDisplayContext.hasDisplayContext()) {
			return DefaultDisplayContext.getDisplayContext();
		}
		return DummyDisplayContext.newInstance();
	}

}
