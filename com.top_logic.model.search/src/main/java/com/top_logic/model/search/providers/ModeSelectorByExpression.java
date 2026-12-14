/*
 * SPDX-FileCopyrightText: 2020 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.providers;


import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.col.Sink;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.model.TLModel;
import com.top_logic.model.form.OverlayLookup;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.ModeSelector;
import com.top_logic.model.annotate.ToFormVisibility;
import com.top_logic.model.form.definition.FormVisibility;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.search.expr.trace.ScriptTracer;
import com.top_logic.model.util.Pointer;
import com.top_logic.util.model.ModelService;

/**
 * {@link ModeSelector} that can be parameterized by TL-Script expressions.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 *
 * @deprecated Configure the mode selector with a TL-Script directly, e.g.
 *             <code>&lt;dynamic-visibility mode-selector="object -&gt; attribute -&gt; editMode -&gt; ..."/&gt;</code>,
 *             see {@link com.top_logic.model.search.script.ScriptImplementation}. The script
 *             receives the arguments of
 *             {@link ModeSelector#getMode(TLObject, TLStructuredTypePart, boolean)} in the order of
 *             the Java parameters: the object, the attribute and whether the form is in edit mode
 *             ({@link Config#getFunction()} receives the object and the edit mode). Its result is
 *             converted by {@link ToFormVisibility}.
 */
@Deprecated
public class ModeSelectorByExpression<C extends ModeSelectorByExpression.Config<?>>
		extends AbstractConfiguredInstance<C> implements ModeSelector {

	private final QueryExecutor _selector;

	private final ScriptTracer _selectorAnalyzer;

	/**
	 * Configuration options for {@link ModeSelectorByExpression}.
	 */
	@TagName("mode-by-expression")
	public interface Config<I extends ModeSelectorByExpression<?>> extends PolymorphicConfiguration<I> {

		/** Configuration name for {@link #getFunction()}. */
		String FUNCTION = "function";

		/**
		 * Function computing the form field mode for an attribute.
		 *
		 * <p>
		 * The function expects the object defining the displayed attribute as first argument and
		 * optionally takes whether the form is in edit mode as second argument:
		 * </p>
		 *
		 * <code>object -> editMode -> [one of <code>"editable"</code>, <code>"disabled"</code>,
		 * <code>"read-only"</code>, <code>"mandatory"</code>, <code>"hidden"</code> | for
		 * fieldsets: one of <code>"default"</code>, <code>"hidden"</code> | all other visibilities
		 * are interpreted as <code>"default"</code>.]</code>
		 *
		 * <p>
		 * The edit mode argument allows mode-dependent visibility, e.g. hiding an attribute
		 * without value in view mode while keeping it visible for editing:
		 * <code>object -> editMode -> $editMode || $object.get(`my:Type#attr`) != null</code>
		 * </p>
		 *
		 * @see FormVisibility
		 */
		@Name(FUNCTION)
		Expr getFunction();

	}

	/**
	 * Creates a {@link ModeSelectorByExpression} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public ModeSelectorByExpression(InstantiationContext context, C config) {
		super(context, config);

		_selector = QueryExecutor.compile(config.getFunction());
		_selectorAnalyzer = ScriptTracer.compile(model(), config.getFunction());
	}

	private static TLModel model() {
		return ModelService.getApplicationModel();
	}

	/**
	 * Evaluates the configured selector function.
	 *
	 * <p>
	 * If the function reads a value the user must not read ({@link ReadDenied}), the attribute is
	 * {@link FormVisibility#HIDDEN hidden}.
	 * </p>
	 */
	@Override
	public FormVisibility getMode(TLObject object, TLStructuredTypePart attribute, boolean editMode) {
		return ReadDenied.orElse(
			() -> ToFormVisibility.INSTANCE.fromScript(_selector.execute(object, Boolean.valueOf(editMode))),
			FormVisibility.HIDDEN);
	}

	/**
	 * Traces the reads of the configured selector function.
	 *
	 * <p>
	 * If the function reads a value the user must not read ({@link ReadDenied}), tracing stops
	 * there; the reads traced so far are kept. The denied read itself is not traced, since the
	 * access check precedes the value access. The mode is {@link FormVisibility#HIDDEN} in that
	 * case, see {@link #getMode(TLObject, TLStructuredTypePart, boolean)}.
	 * </p>
	 */
	@Override
	public void traceDependencies(TLObject object, TLStructuredTypePart attribute, boolean editMode,
			Sink<Pointer> trace, OverlayLookup overlays) {
		try {
			_selectorAnalyzer.execute(trace, overlays, object, Boolean.valueOf(editMode));
		} catch (ReadDenied ex) {
			// Stop tracing, the mode is hidden.
		}
	}

}
