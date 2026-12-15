/*
 * SPDX-FileCopyrightText: 2018 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.providers;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.col.Equality;
import com.top_logic.basic.col.Sink;
import com.top_logic.basic.config.ConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.basic.util.InAppClassifierConstants;
import com.top_logic.element.config.annotation.TLOptions;
import com.top_logic.element.meta.AttributeUpdate;
import com.top_logic.element.meta.AttributeUpdateContainer;
import com.top_logic.element.meta.form.EditContext;
import com.top_logic.element.meta.form.overlay.TLFormObject;
import com.top_logic.element.meta.kbbased.filtergen.Generator;
import com.top_logic.layout.LabelComparator;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.form.FormField;
import com.top_logic.layout.form.FormMember;
import com.top_logic.layout.form.ValueListener;
import com.top_logic.layout.form.model.utility.AbstractOptionModel;
import com.top_logic.layout.form.model.utility.ListOptionModel;
import com.top_logic.layout.form.model.utility.OptionModel;
import com.top_logic.layout.form.values.edit.InAppImplementations;
import com.top_logic.layout.form.values.edit.annotation.AcceptableClassifiers;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.model.ModelKind;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLPrimitive;
import com.top_logic.model.TLType;
import com.top_logic.model.access.StorageMapping;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.trace.ScriptTracer;
import com.top_logic.model.util.Pointer;

/**
 * {@link Generator} that can be configured dynamically using {@link Expr search expressions} for
 * finding the options.
 * 
 * @see TLOptions
 * @see Config#getFunction()
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
@InApp(classifiers = { InAppClassifierConstants.FORM_RELEVANT }, priority = 1000)
public class OptionsByExpression implements Generator, ConfiguredInstance<OptionsByExpression.Config<?>> {

	private final ScriptTracer _function;

	private final Config<?> _config;

	private final LabelProvider _optionLabels;

	/**
	 * Configuration options for {@link OptionsByExpression}.
	 */
	@DisplayOrder({
		Config.FUNCTION,
		Config.OPTION_LABELS,
		Config.ALPHABETICAL_ORDER
	})
	@TagName("options-by-expression")
	public interface Config<I extends OptionsByExpression> extends PolymorphicConfiguration<I> {

		/** Configuration name for {@link #getAlphabeticalOrder()}. */
		String ALPHABETICAL_ORDER = "alphabetic-order";

		/** Configuration name for {@link #getFunction()}. */
		String FUNCTION = "function";

		/** Configuration name for {@link #getOptionLabels()}. */
		String OPTION_LABELS = "option-labels";

		/**
		 * The function that is executed with the object containing the property for which options
		 * are to be computed as single argument.
		 */
		Expr getFunction();

		/**
		 * The labels the options and the values chosen from them are displayed with.
		 * 
		 * <p>
		 * Without labels of their own, the options are labeled the way any object is labeled: an
		 * object by its name, a text by the text itself. Options that are keys - a text naming an
		 * entry of a registry, a number standing for a level - are better read by what they stand
		 * for: a label provider computing the label from the key, typically one by TL-Script such
		 * as {@code key -> if($key == "git", "Git server", $key)}, displays the key by that label,
		 * while the value stays the key.
		 * </p>
		 * 
		 * <p>
		 * The labels are used wherever the attribute is displayed as a selection of options: in
		 * the list of options, for the selected value, and in the read-only display of the value.
		 * When the options are ordered {@link #getAlphabeticalOrder() alphabetically}, they are
		 * sorted by these labels.
		 * </p>
		 */
		@Name(OPTION_LABELS)
		@Options(fun = InAppImplementations.class)
		@AcceptableClassifiers("label-provider")
		PolymorphicConfiguration<? extends LabelProvider> getOptionLabels();

		/**
		 * Whether to present the options in alphabetical order of their labels.
		 * 
		 * <p>
		 * If not checked, options are displayed in the order created by {@link #getFunction()}.
		 * </p>
		 * 
		 * <p>
		 * Explicitly switched on, the alphabetical order also applies to the chosen values of an
		 * attribute holding several values without an order. Otherwise, the order of the options
		 * says nothing about the values: classifiers are displayed in the order of their
		 * enumeration, objects sorted by their labels.
		 * </p>
		 */
		@Name(ALPHABETICAL_ORDER)
		@BooleanDefault(true)
		boolean getAlphabeticalOrder();

	}

	/**
	 * Creates a {@link OptionsByExpression} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public OptionsByExpression(InstantiationContext context, Config<?> config) {
		_config = config;
		_function = ScriptTracer.compile(config.getFunction());
		PolymorphicConfiguration<? extends LabelProvider> optionLabels = config.getOptionLabels();
		_optionLabels = optionLabels == null ? null : context.getInstance(optionLabels);
	}

	@Override
	public OptionModel<?> generate(EditContext editContext) {
		return new ScriptObservingOptionList(ScriptObservingOptions.contextObject(editContext),
			editContext.getValueType(), ScriptObservingOptions.updateContainer(editContext));
	}

	@Override
	public Comparator<?> getOptionOrder() {
		if (getConfig().getAlphabeticalOrder()) {
			return LabelComparator
				.newCachingInstance(_optionLabels != null ? _optionLabels : MetaLabelProvider.INSTANCE);
		} else {
			return Equality.INSTANCE;
		}
	}

	/**
	 * The alphabetical order is stated where {@link Config#getAlphabeticalOrder()} is set
	 * explicitly, not where it applies by default.
	 */
	@Override
	public Comparator<?> getStatedOrder() {
		Config<?> config = getConfig();
		boolean stated = config.getAlphabeticalOrder()
			&& config.valueSet(config.descriptor().getProperty(Config.ALPHABETICAL_ORDER));
		return stated ? getOptionOrder() : null;
	}

	@Override
	public LabelProvider getOptionLabels() {
		return _optionLabels;
	}

	@Override
	public Config<?> getConfig() {
		return _config;
	}

	private class ScriptObservingOptionList extends ScriptObservingOptions implements ListOptionModel<Object> {
		private List<?> _list;

		private Function<Object, Object> _normalizer;

		private AttributeUpdateContainer _updateContainer;

		/**
		 * Creates a {@link ScriptObservingOptions}.
		 * 
		 * @param object
		 *        The base object that owns the attribute for which options are generated.
		 * @param valueType
		 *        The type of option values.
		 * @param updateContainer
		 *        The attribute update container.
		 */
		private ScriptObservingOptionList(TLObject object, TLType valueType, AttributeUpdateContainer updateContainer) {
			super(object);
			_updateContainer = updateContainer;

			if (valueType.getModelKind() == ModelKind.DATATYPE) {
				StorageMapping<?> storageMapping = ((TLPrimitive) valueType).getStorageMapping();

				// Normalize value in a way as it has been retrieved from the persistency layer.
				// Without this code, attributes of type tl.core:Integer that have been edited in
				// the UI return de-facto values of type java.lang.Long. This is a problem, because
				// select fields try to remove the current selection from options in the pop-up
				// dialog.
				_normalizer = x -> storageMapping.getBusinessObject(storageMapping.getStorageObject(x));
			}
		}

		@Override
		public List<?> getBaseModel() {
			if (_list == null) {
				_list = createOptions();
			}
			return _list;
		}
	
		/**
		 * The options computed by the function, none if it reads a value the user must not read.
		 */
		private List<?> createOptions() {
			List<?> list = SearchExpression.asList(
				ReadDenied.orElse(() -> _function.execute(this, _updateContainer, getObject()), null));
			if (_normalizer != null) {
				return list.stream().map(_normalizer).collect(Collectors.toList());
			}
			return list;
		}

		@Override
		protected void reset() {
			_list = null;
		}
	}

	/**
	 * Base class for {@link OptionModel}s that observe {@link TLObject}s for change.
	 */
	abstract static class ScriptObservingOptions extends AbstractOptionModel<Object>
			implements Sink<Pointer>, ValueListener {

		private final TLObject _object;

		private List<FormField> _observed = new ArrayList<>();

		/**
		 * Creates a {@link ScriptObservingOptions}.
		 * 
		 * @param object
		 *        The base object that owns the attribute for which options are generated.
		 */
		public ScriptObservingOptions(TLObject object) {
			_object = object;
		}

		/**
		 * The object passed to an option script as context for the given {@link EditContext}.
		 * 
		 * <p>
		 * This is the {@link EditContext#getOverlay() overlay} when the edit context has one,
		 * otherwise the edited {@link EditContext#getObject() object}, which is {@code null} in a
		 * create context.
		 * </p>
		 */
		static TLObject contextObject(EditContext editContext) {
			TLFormObject overlay = editContext.getOverlay();
			return overlay != null ? overlay : editContext.getObject();
		}

		/**
		 * The {@link AttributeUpdateContainer} that resolves overlays during option script
		 * evaluation for the given {@link EditContext}.
		 * 
		 * <p>
		 * This is the {@link TLFormObject#getScope() scope} of the
		 * {@link EditContext#getOverlay() overlay}, or {@code null} when the edit context has no
		 * overlay.
		 * </p>
		 */
		static AttributeUpdateContainer updateContainer(EditContext editContext) {
			TLFormObject overlay = editContext.getOverlay();
			return overlay != null ? overlay.getScope() : null;
		}

		/**
		 * The base object that is the context for generating options.
		 */
		public TLObject getObject() {
			return _object;
		}

		@Override
		public void add(Pointer value) {
			TLObject obj = value.object();
			if (obj instanceof TLFormObject) {
				TLFormObject formObj = (TLFormObject) obj;

				AttributeUpdate update = formObj.getUpdate(value.attribute());
				if (update != null) {
					FormMember member = update.getField();
					if (member instanceof FormField) {
						FormField field = (FormField) member;

						boolean observing = field.addValueListener(this);
						if (observing) {
							_observed.add(field);
						}
					}
				}
			}
		}

		@Override
		public void valueChanged(FormField field, Object oldValue, Object newValue) {
			// Invalidate.
			resetBaseModel();
			notifyChanged();
		}

		@Override
		public void resetBaseModel() {
			detach();
			reset();
		}

		/**
		 * Resets the generated options.
		 */
		protected abstract void reset();

		private void detach() {
			for (FormField observed : _observed) {
				observed.removeValueListener(this);
			}
			_observed.clear();
		}

	}

}
