/*
 * SPDX-FileCopyrightText: 2020 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.annotate.util;

import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.col.Sink;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.constraint.annotation.Constraint;
import com.top_logic.basic.config.script.ScriptConversion;
import com.top_logic.basic.config.script.ScriptHidden;
import com.top_logic.basic.config.script.ScriptWithoutSecurity;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.form.values.edit.InAppImplementations;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.TLConstraints;
import com.top_logic.model.form.OverlayLookup;
import com.top_logic.model.form.TracingScope;
import com.top_logic.model.util.Pointer;

/**
 * Constraint checking algorithm that can be {@link TLConstraints annotated} to an attribute of a
 * model element.
 * 
 * <p>
 * Only implementations annotated {@link InApp} are offered for selection in the model editor, so an
 * implementation serving as internal adapter for a model annotation of its own is not offered.
 * </p>
 * 
 * @see TLConstraints
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
@Options(fun = InAppImplementations.class)
public interface ConstraintCheck {

	/**
	 * Classification for a {@link Constraint} whether it should only display a warning or prevent
	 * saving.
	 */
	public enum ConstraintType {

		/**
		 * Type of {@link Constraint} that should be reported as failure and prevent storing the
		 * value.
		 */
		@Name("error")
		ERROR,
		/**
		 * Type of {@link Constraint} that should be reported as warning in the GUI and do not
		 * prevent storing the value.
		 */
		@Name("warning")
		WARNING
	}

	/**
	 * Performs a constraint check on the given {@link TLObject}.
	 * 
	 * <p>
	 * A potential failure is reported in the context of the attribute that was {@link TLConstraints
	 * annotated} with this check. A check is supposed to have a "main" value that is checked. Check
	 * failures are reported at the location, where this value is displayed, if the check is
	 * performed in a user interface.
	 * </p>
	 *
	 * @param object
	 *        The object to check for a certain consistency constraint.
	 * @param attribute
	 *        The main attribute whose value is checked. Failures are reported in the context of
	 *        this attribute. The check may involve other attributes of the same object or
	 *        associated objects, see
	 *        {@link #traceDependencies(TLObject, TLStructuredTypePart, Sink, OverlayLookup)}.
	 * 
	 * @return <code>null</code> for a successful check, or the reason why the check failed as
	 *         internationalizable message.
	 *
	 * @implNote A script implementing this method always runs without access checks: e.g. a value
	 *           that must be unique must be unique among all objects, not only among those the
	 *           current user may see. Its result is converted by {@link ToConstraintMessage}:
	 *           <code>null</code> or <code>true</code> is success, a {@link ResKey} or a text is the
	 *           reason of the failure. Objects in the arguments of the message that the user may
	 *           not discover are replaced by a placeholder.
	 */
	@ScriptWithoutSecurity
	@ScriptConversion(ToConstraintMessage.class)
	ResKey check(TLObject object, TLStructuredTypePart attribute);

	/**
	 * Analyzes which model values are accessed for evaluating this check.
	 * 
	 * <p>
	 * It is assumed that the check has to be re-evaluated, whenever one of those reported model
	 * values change. If this check is performed in a user interface, the check is re-evaluated,
	 * whenever the user changes form fields representing values this check depends on.
	 * </p>
	 * 
	 * @param object
	 *        The object that is checked.
	 * @param attribute
	 *        The main attribute whose value is checked. The main value
	 *        <code>object.attribute</code> is not required to be reported as dependency.
	 * @param trace
	 *        A {@link Sink} of {@link Pointer}s to the model whose values determine the check
	 *        result. The tracing reports all those {@link Pointer}s to the given {@link Sink}.
	 * @param overlays
	 *        The overlay lookup, or <code>null</code> if not available.
	 *
	 * @implNote By default, the check is evaluated in a {@link TracingScope}, which reports all
	 *           model values the evaluation reads, also those read by Java code.
	 */
	@ScriptHidden
	default void traceDependencies(TLObject object, TLStructuredTypePart attribute, Sink<Pointer> trace,
			OverlayLookup overlays) {
		try (TracingScope scope = TracingScope.open(trace, overlays)) {
			check(object, attribute);
		}
	}

	/**
	 * The type of constraint. Whether it should be reported as an error or as a warning. Errors
	 * prevent storing the value, warnings are only displayed in the GUI.
	 */
	default ConstraintType type() {
		return ConstraintType.ERROR;
	}
}
