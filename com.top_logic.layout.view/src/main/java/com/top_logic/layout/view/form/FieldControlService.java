/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.text.DateFormat;
import java.text.Format;
import java.util.ArrayList;
import java.util.Date;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Logger;
import com.top_logic.basic.col.Sink;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.format.configured.Formatter;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.basic.module.ConfiguredManagedClass;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.ServiceDependencies;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.module.category.UICategory;
import com.top_logic.basic.type.PrimitiveTypeUtil;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.config.annotation.TLOptions;
import com.top_logic.element.meta.OptionProvider;
import com.top_logic.element.meta.SimpleEditContext;
import com.top_logic.layout.DisplayDimension;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.form.model.SelectFieldModel;
import com.top_logic.layout.form.model.SimpleSelectFieldModel;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.form.FieldUnitDisplay;
import com.top_logic.layout.react.control.form.ReactDatePickerControl;
import com.top_logic.layout.react.control.select.SelectDisplay;
import com.top_logic.layout.react.field.FieldControlRegistry;
import com.top_logic.layout.react.field.FieldSpec;
import com.top_logic.layout.react.field.ReactFieldControlProvider;
import com.top_logic.layout.structure.OrientationAware.Orientation;
import com.top_logic.layout.view.form.AttributeSelectFieldModel.OptionSource;
import com.top_logic.layout.view.element.AttributeViewEditing;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.layout.view.table.ColumnType;
import com.top_logic.mig.html.HTMLFormatter;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLEnumeration;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLPrimitive;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.access.StorageMapping;
import com.top_logic.model.annotate.AnnotationLookup;
import com.top_logic.model.annotate.DisplayAnnotations;
import com.top_logic.model.annotate.TLAnnotation;
import com.top_logic.model.annotate.TLMaxUploadSize;
import com.top_logic.model.annotate.TLValueCount;
import com.top_logic.model.annotate.ui.BinaryDisplay;
import com.top_logic.model.annotate.ui.BinaryDisplay.BinaryPresentation;
import com.top_logic.model.annotate.ui.BooleanDisplay;
import com.top_logic.model.annotate.ui.BooleanPresentation;
import com.top_logic.model.annotate.ui.ClassificationDisplay;
import com.top_logic.model.annotate.ui.ClassificationDisplay.ClassificationPresentation;
import com.top_logic.model.annotate.ui.ReferenceDisplay;
import com.top_logic.model.annotate.ui.ReferencePresentation;
import com.top_logic.model.annotate.ui.MultiLine;
import com.top_logic.model.annotate.ui.TLAcceptedTypes;
import com.top_logic.model.annotate.ui.TLDimensions;
import com.top_logic.model.annotate.util.ValueCountConstraintCheck;
import com.top_logic.model.annotate.util.ValueNormalizer;
import com.top_logic.model.fallback.StorageWithFallback;
import com.top_logic.model.form.OverlayLookup;
import com.top_logic.model.form.TracingScope;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.search.expr.query.QueryExecutorCache;
import com.top_logic.model.TLType;
import com.top_logic.model.util.Pointer;
import com.top_logic.model.util.TLModelPartRef;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.Resources;
import com.top_logic.util.model.ModelService;

/**
 * Service that resolves the appropriate {@link ReactFieldControlProvider} for a model attribute.
 *
 * <p>
 * Resolution chain:
 * </p>
 * <ol>
 * <li>The control the display asks for.</li>
 * <li>{@link TLInputControl} annotation on the attribute - or on the declaration of a value no
 * attribute holds - or on its type (via
 * {@link com.top_logic.model.annotate.DefaultStrategy.Strategy#VALUE_TYPE}).</li>
 * <li>Global type-to-provider map configured in this service.</li>
 * <li>A binary value whose {@link BinaryDisplay} asks for an image drop field is edited as images
 * with a preview each, single- and multi-valued alike; a multi-valued binary value whose
 * {@link BinaryDisplay} asks for a list is edited as a list with one file field per value.</li>
 * <li>Built-in fallback based on {@link com.top_logic.model.TLPrimitive.Kind}: e.g. the files of a
 * multi-valued binary value as file chips. A value of a class or an enumeration has no fallback: it
 * is chosen from options by a select, and the parts of a composition are edited in the table of
 * the parts (see {@link com.top_logic.layout.view.element.AttributeTableElement}), never by a
 * text input.</li>
 * </ol>
 *
 * <p>
 * Only <em>which</em> provider edits a value is decided here. How many values the field holds is
 * realized by the {@link FieldControlRegistry}, whichever step of the chain found the provider: a
 * field holding several values whose provider edits one value at a time is displayed as a list of
 * element controls, one per value.
 * </p>
 *
 * <p>
 * The field model of an attribute follows the same order, see
 * {@link #createModel(TLObject, TLStructuredTypePart, FormControl, PolymorphicConfiguration) the
 * creation of a field model}: the
 * control the display asks for decides whether the attribute is edited by selecting from options
 * before the attribute's annotation, its type and its structure do.
 * </p>
 *
 * @implNote Every step ends in
 *           {@link FieldControlRegistry#createControl(ReactContext, FieldSpec, FieldModel, ReactFieldControlProvider)},
 *           never in {@link ReactFieldControlProvider#createControl(ReactContext, FieldSpec, FieldModel)}
 *           itself, which is what keeps type and multiplicity decided in one place.
 *           A binary value asking for an image drop field is edited by
 *           {@link FieldControlRegistry#IMAGE}, a binary value asking for a list by
 *           {@link FieldControlRegistry#BINARY}, the built-in fallback of a binary value is
 *           {@link FieldControlRegistry#FILE_CHIPS}.
 */
@Label("Form field controls")
@ServiceDependencies({
	ModelService.Module.class,
})
@ServiceCategory.Of(UICategory.class)
public class FieldControlService extends ConfiguredManagedClass<FieldControlService.Config> {

	/**
	 * Configuration options for {@link FieldControlService}.
	 */
	public interface Config extends ConfiguredManagedClass.Config<FieldControlService> {

		/** Property name of {@link #getValueTypeProviders()}. */
		String VALUE_TYPE_PROVIDERS = "value-type-providers";

		/**
		 * Global type-to-provider mappings keyed by model type reference.
		 */
		@Key(ProviderMapping.TYPE)
		Map<TLModelPartRef, ProviderMapping> getProviders();

		/**
		 * The controls editing values of a plain Java type.
		 *
		 * <p>
		 * A configuration property may hold a kind of value that no model type describes, a TL-Script
		 * expression for instance. Such a value is edited by the control named here, so declaring it
		 * once covers every configuration property holding that kind of value.
		 * </p>
		 */
		@Name(VALUE_TYPE_PROVIDERS)
		@EntryTag("provider")
		List<ValueTypeMapping> getValueTypeProviders();

	}

	/**
	 * A control editing the values of one Java type.
	 */
	public interface ValueTypeMapping extends ConfigurationItem {

		/** Property name of {@link #getValueType()}. */
		String VALUE_TYPE = "value-type";

		/**
		 * The type of the edited value.
		 */
		@Name(VALUE_TYPE)
		@Mandatory
		Class<?> getValueType();

		/**
		 * The control editing values of the type.
		 */
		@Mandatory
		PolymorphicConfiguration<? extends ReactFieldControlProvider> getImpl();

	}

	/**
	 * A single type-to-provider mapping entry.
	 */
	public interface ProviderMapping extends ConfigurationItem {

		/** Property name of {@link #getType()}. */
		String TYPE = "type";

		/**
		 * The model type this mapping applies to.
		 */
		@Name(TYPE)
		TLModelPartRef getType();

		/**
		 * The control provider to use for attributes of this type.
		 */
		@Mandatory
		PolymorphicConfiguration<? extends ReactFieldControlProvider> getImpl();

	}

	private final InstantiationContext _context;

	/** The controls configured for a model type, by the qualified name of that type. */
	private final Map<String, ReactFieldControlProvider> _providerByQualifiedType = new HashMap<>();

	private final ReactFieldControlProvider _selectProvider = new SelectControlProvider();

	/**
	 * Creates a {@link FieldControlService} from configuration.
	 */
	@CalledByReflection
	public FieldControlService(InstantiationContext context, Config config) {
		super(context, config);
		_context = context;
	}

	@Override
	protected void startUp() {
		super.startUp();

		for (ProviderMapping mapping : getConfig().getProviders().values()) {
			TLModelPartRef typeRef = mapping.getType();
			if (typeRef != null) {
				TLType type = typeRef.resolveType();
				if (type != null) {
					ReactFieldControlProvider provider = _context.getInstance(mapping.getImpl());
					_providerByQualifiedType.put(TLModelUtil.qualifiedName(type), provider);
					publish(type, provider);
				}
			}
		}

		for (ValueTypeMapping mapping : getConfig().getValueTypeProviders()) {
			FieldControlRegistry.getInstance()
				.register(mapping.getValueType(), _context.getInstance(mapping.getImpl()));
		}
	}

	/**
	 * Makes the control configured for a model type available for every value of that kind, so that a
	 * configuration property holding e.g. a color or an icon is edited like the matching attribute.
	 *
	 * <p>
	 * A control that edits a selection is not published: it requires the value to be held by a
	 * {@link SelectFieldModel}, which only the model side builds.
	 * </p>
	 *
	 * <p>
	 * Nor is a control published for a kind of value that further datatypes of the model hold as
	 * well: a plain text, or a compiled TL-Script that is a script in one datatype and a template in
	 * another. The control is configured for what the values of one datatype mean, and the kind of
	 * value alone does not tell which datatype a value belongs to.
	 * </p>
	 */
	private void publish(TLType type, ReactFieldControlProvider provider) {
		if (provider instanceof SelectControlProvider) {
			return;
		}
		Class<?> valueType = valueType(type);
		if (valueType != String.class && !isShared(type, valueType)) {
			FieldControlRegistry.getInstance().register(valueType, provider);
		}
	}

	/**
	 * Whether a datatype of the model other than the given one holds values of the given kind, too.
	 */
	private static boolean isShared(TLType type, Class<?> valueType) {
		for (TLPrimitive other : TLModelUtil.getDataTypes(type.getModel())) {
			if (other != type && valueType(other) == valueType) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The {@link ReactFieldControlProvider} configured for the given type, or {@code null} if none is
	 * configured or the configured one does not {@link ReactFieldControlProvider#appliesTo(FieldSpec)
	 * apply} to the given field.
	 *
	 * @param field
	 *        The field holding values of the given type; its multiplicity and order decide whether
	 *        the configured provider applies.
	 */
	private ReactFieldControlProvider byType(TLType type, FieldSpec field) {
		ReactFieldControlProvider provider = _providerByQualifiedType.get(TLModelUtil.qualifiedName(type));
		return provider != null && provider.appliesTo(field) ? provider : null;
	}

	/**
	 * The shape of the values of the given attribute - their type, their multiplicity and their
	 * order -, enough to tell whether a provider {@link ReactFieldControlProvider#appliesTo(FieldSpec)
	 * applies} to a field of the attribute.
	 */
	private static FieldSpec shapeOf(TLStructuredTypePart part) {
		return FieldSpec.of(valueType(part.getType()), null)
			.setMultiple(part.isMultiple())
			.setOrdered(part.isOrdered());
	}

	/**
	 * Resolves and creates the appropriate input control for the given attribute.
	 *
	 * @param context
	 *        The React context for ID allocation and SSE registration.
	 * @param part
	 *        The model attribute.
	 * @param model
	 *        The field model providing value, editability, and change notifications.
	 * @return A React control for the field input widget.
	 */
	public ReactControl createFieldControl(ReactContext context, TLStructuredTypePart part, FieldModel model) {
		return createFieldControl(context, part, model, null);
	}

	/**
	 * Creates the input control for the given attribute, with the display deciding which control
	 * that is.
	 *
	 * <p>
	 * A display naming a control gets that control, whatever the model says: the attribute's own
	 * {@link TLInputControl} annotation, the rule that options are selected from a list, and the
	 * control configured for the attribute's type all step back. Where the display names none, the
	 * control is resolved as it is for every other field.
	 * </p>
	 *
	 * @param context
	 *        The React context for ID allocation and SSE registration.
	 * @param part
	 *        The model attribute.
	 * @param model
	 *        The field model providing value, editability, and change notifications.
	 * @param control
	 *        The control the display asks for, or {@code null} to let the model decide.
	 * @return A React control for the field input widget.
	 */
	public ReactControl createFieldControl(ReactContext context, TLStructuredTypePart part, FieldModel model,
			PolymorphicConfiguration<? extends ReactFieldControlProvider> control) {
		return createFieldControl(context, part, model, control, null);
	}

	/**
	 * Creates the input control for the given attribute like
	 * {@link #createFieldControl(ReactContext, TLStructuredTypePart, FieldModel, PolymorphicConfiguration)},
	 * showing the given text in the empty input.
	 *
	 * @param placeholder
	 *        The {@link FieldSpec#getPlaceholder() placeholder} of the input, or {@code null} for
	 *        none. A placeholder the description of the attribute already has takes precedence.
	 */
	public ReactControl createFieldControl(ReactContext context, TLStructuredTypePart part, FieldModel model,
			PolymorphicConfiguration<? extends ReactFieldControlProvider> control, String placeholder) {
		return createFieldControl(context, part, model, control, placeholder, null);
	}

	/**
	 * Creates the input control for the given attribute like
	 * {@link #createFieldControl(ReactContext, TLStructuredTypePart, FieldModel, PolymorphicConfiguration, String)},
	 * with a typing delay stated by the display.
	 *
	 * @param debounce
	 *        The {@link FieldSpec#getDebounce() typing delay} of the input in milliseconds, or
	 *        {@code null} for the default behavior of the input.
	 */
	public ReactControl createFieldControl(ReactContext context, TLStructuredTypePart part, FieldModel model,
			PolymorphicConfiguration<? extends ReactFieldControlProvider> control, String placeholder,
			Long debounce) {
		ReactFieldControlProvider fieldControl = instance(control);
		FieldSpec field = fieldSpec(part, part, part.isMultiple(), model, fieldControl);
		field.setDebounce(debounce);
		if (placeholder != null && field.getPlaceholder() == null) {
			field.setPlaceholder(placeholder);
		}
		return createFieldControl(context, part, field, model, fieldControl);
	}

	/**
	 * The control the given configuration describes, {@code null} for none.
	 */
	private ReactFieldControlProvider instance(PolymorphicConfiguration<? extends ReactFieldControlProvider> control) {
		return control == null ? null : _context.getInstance(control);
	}

	/**
	 * Creates the input control editing the given attribute in a table cell.
	 *
	 * <p>
	 * The control is resolved as for a form field, described by {@link #cellSpec(FieldSpec)}: a
	 * value chosen from options is offered in a list that opens on demand, whatever display the
	 * model annotations ask for, and a value whose control needs more room than a row offers is
	 * shown by a one-line preview with a button opening its editor in a dialog.
	 * </p>
	 *
	 * @param context
	 *        The React context for ID allocation and SSE registration.
	 * @param part
	 *        The model attribute.
	 * @param model
	 *        The field model providing value, editability, and change notifications.
	 * @return A React control for the cell input widget.
	 */
	public ReactControl createCellControl(ReactContext context, TLStructuredTypePart part, FieldModel model) {
		return createCellControl(context, part, model, null);
	}

	/**
	 * Creates the input control editing the given attribute in a table cell like
	 * {@link #createCellControl(ReactContext, TLStructuredTypePart, FieldModel)}, with the column
	 * deciding which control that is.
	 *
	 * @param control
	 *        The control the column asks for, see {@link #controlOf(AnnotationLookup)}, or
	 *        {@code null} to let the model decide.
	 */
	public ReactControl createCellControl(ReactContext context, TLStructuredTypePart part, FieldModel model,
			PolymorphicConfiguration<? extends ReactFieldControlProvider> control) {
		ReactFieldControlProvider cellControl = instance(control);
		// The description names the object of the row as owner: the dialog of a compact cell edits a
		// copy of the value, which knows nothing of the row.
		FieldSpec field = cellSpec(fieldSpec(part, part, part.isMultiple(), model, cellControl));
		return createFieldControl(context, part, field, model, cellControl);
	}

	/**
	 * The control the {@link TLInputControl} annotation among the given ones names, {@code null} for
	 * none.
	 *
	 * @param annotations
	 *        The annotations of a column or of a value, may be {@code null}.
	 */
	public static PolymorphicConfiguration<? extends ReactFieldControlProvider> controlOf(
			AnnotationLookup annotations) {
		TLInputControl annotation = annotations == null ? null : annotations.getAnnotation(TLInputControl.class);
		return annotation == null ? null : annotation.getImpl();
	}

	/**
	 * Adapts the given field description to a table cell.
	 *
	 * <p>
	 * A group of radio buttons takes the room of all its options and does not fit the row of a
	 * table, so a cell offers the options of a value chosen from options in a list that opens on
	 * demand, even where the model annotations ask for radio buttons. A display configured
	 * explicitly for the control still wins, as for every other field, and lays its options out in
	 * the direction the model annotations state: radio buttons side by side fit the row, radio
	 * buttons one below the other open in a dialog, see the next paragraph.
	 * </p>
	 *
	 * <p>
	 * A cell is {@link FieldSpec#isCompact() compact}: a value whose control needs more room than
	 * a row offers - a text of several lines, a code editor, several values each in a control of
	 * its own - is displayed by a one-line preview and a button opening the full control in a
	 * dialog.
	 * </p>
	 *
	 * @param field
	 *        The description of the edited value, see
	 *        {@link #fieldSpec(TLType, AnnotationLookup, String, boolean, FieldModel)}.
	 * @return The given description, adapted.
	 */
	public static FieldSpec cellSpec(FieldSpec field) {
		return field.setSelectDisplay(SelectDisplay.DROPDOWN).setCompact(true);
	}

	/**
	 * Creates the input control for the given attribute, described by the given specification.
	 *
	 * <p>
	 * How many values the field holds is part of that specification and need not be what the
	 * attribute says: a column may collect the values of a single-valued attribute over several
	 * objects and show all of them in one cell.
	 * </p>
	 *
	 * @param field
	 *        What is being edited, describing the given attribute.
	 */
	private ReactControl createFieldControl(ReactContext context, TLStructuredTypePart part, FieldSpec field,
			FieldModel model, ReactFieldControlProvider control) {
		// The attribute's annotations include the type-level default via the VALUE_TYPE strategy.
		ReactControl result = resolveControl(context, part.getType(), part, field, model, control);
		if (model instanceof AttributeSelectFieldModel select) {
			select.observeWhileDisplayed(result);
		}
		return result;
	}

	/**
	 * Resolves and creates the input control for a value of the given model type.
	 *
	 * <p>
	 * The entry point for a value that no attribute holds and that carries no annotations of its
	 * own. The attribute-based resolution and a value declared with annotations continue in
	 * {@link #createFieldControl(ReactContext, TLType, AnnotationLookup, FieldSpec, FieldModel, PolymorphicConfiguration)},
	 * which adds only the lookup of a control annotation, so all of them are edited by the same
	 * control.
	 * </p>
	 *
	 * @param context
	 *        The React context for ID allocation and SSE registration.
	 * @param type
	 *        The model type of the edited value.
	 * @param field
	 *        The description of what is edited, see
	 *        {@link #fieldSpec(TLType, AnnotationLookup, String, boolean, FieldModel)}.
	 * @param model
	 *        The field model providing value, editability, and change notifications. A
	 *        {@link SelectFieldModel} makes the value one chosen from its options.
	 * @return A React control for the field input widget.
	 */
	public ReactControl createFieldControl(ReactContext context, TLType type, FieldSpec field, FieldModel model) {
		return createFieldControl(context, type, field, model, null);
	}

	/**
	 * Creates the input control for a value of the given model type, with the display deciding
	 * which control that is.
	 *
	 * <p>
	 * A display naming a control gets that control, whatever the type says: the rule that options
	 * are selected from a list and the control configured for the type both step back. Where the
	 * display names none, the control is resolved from the type as it is for every other value.
	 * </p>
	 *
	 * @param context
	 *        The React context for ID allocation and SSE registration.
	 * @param type
	 *        The model type of the edited value.
	 * @param field
	 *        The description of what is edited, see
	 *        {@link #fieldSpec(TLType, AnnotationLookup, String, boolean, FieldModel)}.
	 * @param model
	 *        The field model providing value, editability, and change notifications. A
	 *        {@link SelectFieldModel} makes the value one chosen from its options.
	 * @param control
	 *        The control the display asks for, or {@code null} to let the type decide.
	 * @return A React control for the field input widget.
	 */
	public ReactControl createFieldControl(ReactContext context, TLType type, FieldSpec field, FieldModel model,
			PolymorphicConfiguration<? extends ReactFieldControlProvider> control) {
		return createFieldControl(context, type, null, field, model, control);
	}

	/**
	 * Creates the input control for a value of the given model type, described by the given
	 * annotations, with the display deciding which control that is.
	 *
	 * <p>
	 * A display naming a control gets that control. Where the display names none, a
	 * {@link TLInputControl} annotation found in the given annotations - or, where they have none,
	 * at the type - decides. Without either, the control is resolved from the type as it is for
	 * every other value.
	 * </p>
	 *
	 * @param context
	 *        The React context for ID allocation and SSE registration.
	 * @param type
	 *        The model type of the edited value.
	 * @param annotations
	 *        Where the {@link TLInputControl} annotation is read from: the attribute holding the
	 *        value, or the declaration of a value no attribute holds. {@code null} to consult no
	 *        annotation at all, not even the one of the type.
	 * @param field
	 *        The description of what is edited, see
	 *        {@link #fieldSpec(TLType, AnnotationLookup, String, boolean, FieldModel)}.
	 * @param model
	 *        The field model providing value, editability, and change notifications. A
	 *        {@link SelectFieldModel} makes the value one chosen from its options.
	 * @param control
	 *        The control the display asks for, or {@code null} to let the annotations and the type
	 *        decide.
	 * @return A React control for the field input widget.
	 */
	public ReactControl createFieldControl(ReactContext context, TLType type, AnnotationLookup annotations,
			FieldSpec field, FieldModel model, PolymorphicConfiguration<? extends ReactFieldControlProvider> control) {
		return resolveControl(context, type, annotations, field, model, instance(control));
	}

	/**
	 * Creates the input control for a value of the given model type, as
	 * {@link #createFieldControl(ReactContext, TLType, AnnotationLookup, FieldSpec, FieldModel, PolymorphicConfiguration)}
	 * describes it.
	 *
	 * @param control
	 *        The control the display asks for, or {@code null} to let the annotations and the type
	 *        decide.
	 */
	private ReactControl resolveControl(ReactContext context, TLType type, AnnotationLookup annotations,
			FieldSpec field, FieldModel model, ReactFieldControlProvider control) {
		return createControl(context, field, model, resolveProvider(type, annotations, field, model, control));
	}

	/**
	 * The provider creating the control of the given field, see
	 * {@link #resolveControl(ReactContext, TLType, AnnotationLookup, FieldSpec, FieldModel, ReactFieldControlProvider)}.
	 */
	private ReactFieldControlProvider resolveProvider(TLType type, AnnotationLookup annotations, FieldSpec field,
			FieldModel model, ReactFieldControlProvider control) {
		// 0. The control the display asks for.
		if (control != null) {
			return control;
		}

		// 1. The control annotated at the value, or at its type.
		TLInputControl annotation =
			annotations == null ? null : annotation(annotations, type, TLInputControl.class);
		if (annotation != null) {
			return _context.getInstance(annotation.getImpl());
		}

		// 2. Option-based values use a select control.
		if (model instanceof SelectFieldModel) {
			return _selectProvider;
		}

		// 3. Configured control by type.
		ReactFieldControlProvider mapped = byType(type, field);
		if (mapped != null) {
			return mapped;
		}

		// 4. Files displayed as the binary display asks: images as previews, a list of one file field
		// per value.
		if (isBinary(type)) {
			BinaryPresentation presentation = binaryPresentation(annotations, type);
			if (presentation == BinaryPresentation.IMAGE_UPLOAD) {
				return FieldControlRegistry.IMAGE;
			}
			if (field.isMultiple() && presentation == BinaryPresentation.LIST) {
				return FieldControlRegistry.BINARY;
			}
		}

		// 5. The control registered for the kind of value the type holds. The same registry
		// serves configuration properties, so both are edited alike.
		if (!(type instanceof TLPrimitive)) {
			throw new IllegalArgumentException("No input edits a value of type '" + TLModelUtil.qualifiedName(type)
				+ "' held by a plain field: an object is chosen from options (a select field), the parts of a"
				+ " composition are edited in the table of the parts.");
		}
		return FieldControlRegistry.getInstance().providerFor(field);
	}

	/**
	 * Whether values of the given type are files.
	 */
	private static boolean isBinary(TLType type) {
		return BinaryDataSource.class.isAssignableFrom(valueType(type));
	}

	/**
	 * How a binary value asks to be displayed, {@link BinaryPresentation#DATA_ITEM} when it says
	 * nothing.
	 *
	 * <p>
	 * An annotation at the attribute wins over the one of its type.
	 * </p>
	 */
	private static BinaryPresentation binaryPresentation(AnnotationLookup annotations, TLType type) {
		BinaryDisplay annotation = annotation(annotations, type, BinaryDisplay.class);
		if (annotation == null || annotation.getPresentation() == null) {
			return BinaryPresentation.DATA_ITEM;
		}
		return annotation.getPresentation();
	}

	/**
	 * The file types a binary value accepts, in the form of {@link TLAcceptedTypes}, or
	 * {@code null} where any file is accepted or the value holds no files.
	 *
	 * <p>
	 * An annotation at the attribute wins over the one of its type.
	 * </p>
	 *
	 * @param annotations
	 *        The attribute holding the value, may be {@code null}.
	 * @param type
	 *        The model type of the value.
	 */
	public static String acceptedTypes(AnnotationLookup annotations, TLType type) {
		if (!isBinary(type)) {
			return null;
		}
		TLAcceptedTypes annotation = annotation(annotations, type, TLAcceptedTypes.class);
		return annotation == null ? null : annotation.getValue();
	}

	/**
	 * The maximum size of one file a binary value is uploaded from, in the form of
	 * {@link TLMaxUploadSize}, or {@code 0} where the value sets no limit of its own or holds no
	 * files.
	 *
	 * <p>
	 * An annotation at the attribute wins over the one of its type.
	 * </p>
	 *
	 * @param annotations
	 *        The attribute holding the value, may be {@code null}.
	 * @param type
	 *        The model type of the value.
	 */
	public static long maxUploadSize(AnnotationLookup annotations, TLType type) {
		if (!isBinary(type)) {
			return 0;
		}
		TLMaxUploadSize annotation = annotation(annotations, type, TLMaxUploadSize.class);
		return annotation == null ? 0 : annotation.getValue();
	}

	/**
	 * The maximum number of values of a multi-valued field, in the form of
	 * {@link FieldSpec#getMaxCount()}, from its {@link TLValueCount} annotation.
	 *
	 * <p>
	 * The annotation belongs to the attribute holding the values, it is never taken from the type
	 * of a value.
	 * </p>
	 */
	private static int maxCount(AnnotationLookup annotations) {
		if (annotations == null) {
			return 0;
		}
		Integer max = ValueCountConstraintCheck.maxCount(annotations.getAnnotation(TLValueCount.class));
		return max == null ? 0 : max.intValue();
	}

	/**
	 * One size of the {@link TLDimensions} annotation of the value as CSS value, {@code null} where
	 * the value has no such annotation or the annotation leaves that size open.
	 */
	private static String dimension(AnnotationLookup annotations,
			Function<TLDimensions, DisplayDimension> size) {
		TLDimensions annotation = annotations == null ? null : annotations.getAnnotation(TLDimensions.class);
		if (annotation == null) {
			return null;
		}
		DisplayDimension value = size.apply(annotation);
		return value == null ? null : value.toString();
	}

	/**
	 * Creates the control the given provider builds for the given field.
	 *
	 * <p>
	 * Where a resolution step ends: the registry decides how the
	 * {@link FieldSpec#isMultiple() multiplicity} of the field is realized, so that a value list is
	 * built around a provider that edits one value at a time no matter which step found that
	 * provider.
	 * </p>
	 *
	 * @param context
	 *        The React context for ID allocation and SSE registration.
	 * @param field
	 *        What is being edited.
	 * @param model
	 *        The field model providing value, editability, and change notifications.
	 * @param provider
	 *        The resolved control provider.
	 */
	private static ReactControl createControl(ReactContext context, FieldSpec field, FieldModel model,
			ReactFieldControlProvider provider) {
		return FieldControlRegistry.getInstance().createControl(context, field, model, provider);
	}

	/**
	 * Describes a value of the given attribute for the control that edits it, holding as many
	 * values as stated.
	 *
	 * <p>
	 * The attribute decides whether the order of the values is part of the value: a field holding
	 * several values of an {@link TLStructuredTypePart#isOrdered() ordered} attribute is
	 * {@link FieldSpec#isOrdered() arranged} by the user, while a single value has no order to
	 * arrange.
	 * </p>
	 *
	 * @param multiple
	 *        Whether the described field holds a collection of the attribute's values rather than
	 *        a single one, see {@link ColumnType#collected()}.
	 */
	private FieldSpec fieldSpec(TLStructuredTypePart part, boolean multiple, FieldModel model) {
		return fieldSpec(part, part, multiple, model);
	}

	/**
	 * Describes a value of the given attribute for the control that edits it, holding as many
	 * values as stated and reading its display annotations from the given lookup.
	 *
	 * <p>
	 * The attribute decides everything but how many values there are and which display annotations
	 * apply: its type and its order shape the field, while the multiplicity is the one of the
	 * field, see {@link ColumnType#collected()}, and the display annotations are the given ones.
	 * </p>
	 *
	 * <p>
	 * The {@link FieldSpec#getOptionOrder() order of the options} is the one of their source, see
	 * {@link #optionOrder(TLStructuredTypePart, ReactFieldControlProvider)}.
	 * </p>
	 *
	 * @param annotations
	 *        Where the display annotations are read from: the attribute itself, or a column's
	 *        annotations layered over it, see {@link ColumnType#annotatedBy(AnnotationLookup)}.
	 * @param multiple
	 *        Whether the described field holds a collection of the attribute's values rather than
	 *        a single one.
	 */
	private FieldSpec fieldSpec(TLStructuredTypePart part, AnnotationLookup annotations, boolean multiple,
			FieldModel model) {
		return fieldSpec(part, annotations, multiple, model, null);
	}

	/**
	 * Describes a value of the given attribute like
	 * {@link #fieldSpec(TLStructuredTypePart, AnnotationLookup, boolean, FieldModel)}, for a field
	 * that names the control editing it.
	 *
	 * <p>
	 * A boolean attribute that can {@link StorageWithFallback#canInherit(TLStructuredType) inherit} a
	 * value is {@link FieldSpec#isTriState() tri-state}: its third state is "no explicit value", in which the
	 * fallback applies, see {@link FallbackPlaceholder}.
	 * </p>
	 *
	 * @param fieldControl
	 *        The control the field names, deciding the order of the options before the attribute
	 *        does, see {@link #optionOrder(TLStructuredTypePart, ReactFieldControlProvider)};
	 *        {@code null} for none.
	 */
	private FieldSpec fieldSpec(TLStructuredTypePart part, AnnotationLookup annotations, boolean multiple,
			FieldModel model, ReactFieldControlProvider fieldControl) {
		FieldSpec spec =
			fieldSpec(part.getType(), annotations, MetaLabelProvider.INSTANCE.getLabel(part), multiple, model);
		return spec
			.setTriState(spec.isTriState() || isInheritingBoolean(part, model))
			.setOrdered(multiple && part.isOrdered())
			.setOptionOrder(optionOrder(part, fieldControl))
			.setValueOrder(valueOrder(part, fieldControl))
			.setOptionLabels(optionLabels(part, fieldControl));
	}

	/**
	 * Describes a value for the control that edits it.
	 *
	 * @param type
	 *        The model type of the value, deciding which control edits it.
	 * @param annotations
	 *        Where the display annotations are read from: the attribute holding the value, or the
	 *        type itself where no attribute holds it. An annotation missing there is looked up at
	 *        the type.
	 * @param label
	 *        The label of the edited field, or {@code null} if it has none.
	 * @param multiple
	 *        Whether the value is a collection of values rather than a single one.
	 * @param model
	 *        The field model holding the value. The object it is {@link BoundFieldModel#getObject()
	 *        bound to} is the object a {@link TLUnit unit} function is computed for, and the
	 *        {@link FieldSpec#getOwner() owner} of the described value.
	 * @return The description to pass to {@link ReactFieldControlProvider#createControl}. Its values
	 *         are not {@link FieldSpec#isOrdered() ordered}: with no attribute holding them, the type
	 *         states no order the user could arrange; a caller whose values carry an order states it
	 *         instead. Its {@link FieldSpec#getOptionOrder() options
	 *         are ordered} as the options of the type are, see
	 *         {@link AttributeOptions#orderFor(TLType)}; a caller offering options of its own states
	 *         their order instead. The {@link FieldSpec#getValueOrder() order of the chosen values}
	 *         is the one of {@link AttributeOptions#valueOrderFor(TLType)}.
	 */
	public static FieldSpec fieldSpec(TLType type, AnnotationLookup annotations, String label, boolean multiple,
			FieldModel model) {
		Orientation radio = radioOrientation(annotations, type);
		return FieldSpec.of(valueType(type), label)
			.setMultiple(multiple)
			.setMandatory(model.isMandatory())
			.setEditable(model.isEditable())
			.setMultilineRows(multilineRows(annotations))
			.setPreformatted(isPreformatted(annotations))
			.setBooleanPresentation(booleanPresentation(annotations, type))
			.setTriState(isTriState(type))
			.setSelectDisplay(selectDisplay(annotations, type))
			.setSelectOrientation(radio == null ? Orientation.VERTICAL : radio)
			.setOptionOrder(AttributeOptions.orderFor(type))
			.setValueOrder(AttributeOptions.valueOrderFor(type))
			.setDateKind(DatePickerControlProvider.kind(annotations, type))
			.setDateFormat(dateFormat(annotations, type))
			.setNumberFormat(numberFormat(annotations, type))
			.setUnit(unit(annotations, type, ownerOf(model)))
			.setAcceptedTypes(acceptedTypes(annotations, type))
			.setMaxUploadSize(maxUploadSize(annotations, type))
			.setMaxCount(multiple ? maxCount(annotations) : 0)
			.setWidth(dimension(annotations, TLDimensions::getWidth))
			.setHeight(dimension(annotations, TLDimensions::getHeight))
			.setSendValueOnBlur(ValueNormalizer.isAnnotated(annotations))
			.setAnnotations(annotations)
			.setOwner(ownerOf(model));
	}

	/**
	 * The format a numeric attribute is displayed in and entered in, or {@code null} if the attribute
	 * holds no numbers.
	 *
	 * <p>
	 * The attribute's {@code format} annotation where it has one, the one of its type otherwise, and
	 * the user's default format for whole respectively fractional numbers where neither says anything.
	 * One format serves every place the value appears: the form field editing it, the table cell
	 * showing it, the text that cell is searched by, and the bounds of that column's filter.
	 * </p>
	 *
	 * <p>
	 * The annotated format need not write digits: a duration is a number of milliseconds written as
	 * {@code 1h 30min}, and the attribute is displayed, entered and filtered in that text.
	 * </p>
	 *
	 * @param part
	 *        The model attribute, or {@code null} for an unresolved one.
	 */
	public static Format numberFormat(TLStructuredTypePart part) {
		if (part == null) {
			return null;
		}
		return numberFormat(part, part.getType());
	}

	/**
	 * The format a numeric value is displayed in and entered in, or {@code null} if the type holds
	 * no numbers.
	 *
	 * <p>
	 * The {@code format} annotation of the value where it has one, the one of its type otherwise, and
	 * the user's default format for whole respectively fractional numbers where neither says anything.
	 * It is the format of <em>one</em> number, which is also what a field holding several of them
	 * writes each of its values in.
	 * </p>
	 *
	 * <p>
	 * A value whose format declaration cannot be resolved is displayed in the default format
	 * instead, so that a misconfigured attribute still shows its value.
	 * </p>
	 *
	 * @param annotations
	 *        Where the {@code format} annotation is read from.
	 * @param type
	 *        The model type of the value.
	 */
	public static Format numberFormat(AnnotationLookup annotations, TLType type) {
		Class<?> valueType = PrimitiveTypeUtil.asNonPrimitive(valueType(type));
		if (!Number.class.isAssignableFrom(valueType)) {
			return null;
		}
		boolean fractional = valueType == Double.class || valueType == Float.class
			|| (type instanceof TLPrimitive primitive && primitive.getKind() == TLPrimitive.Kind.FLOAT);
		try {
			Format format = DisplayAnnotations.toFormat(
				annotation(annotations, type, com.top_logic.model.annotate.ui.Format.class));
			if (format != null) {
				return format;
			}
		} catch (ConfigurationException ex) {
			Logger.error("Invalid format definition at '" + annotations + "'.", ex, FieldControlService.class);
		}
		return defaultNumberFormat(fractional);
	}

	/**
	 * The pattern of the {@code format} annotation a number or a date is displayed in: of the
	 * annotation of the value where it has one, of the one of its type otherwise.
	 *
	 * <p>
	 * It belongs to the format of {@link #numberFormat(AnnotationLookup, TLType)} and
	 * {@link #dateFormat(AnnotationLookup, TLType)}, for an output that applies the pattern itself, a
	 * spreadsheet for instance.
	 * </p>
	 *
	 * @param annotations
	 *        Where the {@code format} annotation is read from first.
	 * @param type
	 *        The model type of the value.
	 * @return {@code null} if no format is annotated, if it has no pattern - such as a duration -, or
	 *         if it is invalid.
	 */
	public static String formatPattern(AnnotationLookup annotations, TLType type) {
		try {
			return DisplayAnnotations.toFormatPattern(
				annotation(annotations, type, com.top_logic.model.annotate.ui.Format.class));
		} catch (ConfigurationException ex) {
			Logger.error("Invalid format definition at '" + annotations + "'.", ex, FieldControlService.class);
			return null;
		}
	}

	/**
	 * The unit a numeric value is measured in, as its {@link TLUnit} annotation computes it, or
	 * {@code null} for none.
	 *
	 * <p>
	 * The annotation at the attribute where it has one, the one at its type otherwise. A constant
	 * is the unit of every value. A function is called with the object owning the value; where
	 * there is no such object, it is not called and the value has no unit. The expression is
	 * evaluated without access checks, see {@link TLUnit#getValue()}.
	 * </p>
	 *
	 * @param annotations
	 *        Where the {@link TLUnit} annotation is read from first. May be {@code null}.
	 * @param type
	 *        The model type of the value, consulted when the attribute says nothing. May be
	 *        {@code null}.
	 * @param object
	 *        The object owning the value, or {@code null} for none.
	 * @return The text of the unit, see {@link #unitText(Object)}.
	 */
	public static String unit(AnnotationLookup annotations, TLType type, Object object) {
		TLUnit annotation = annotation(annotations, type, TLUnit.class);
		if (annotation == null || annotation.getValue() == null) {
			return null;
		}
		QueryExecutor executor = UNIT_EXECUTORS.get(annotation.getValue());
		// Without arguments, a function evaluates to itself, which is no unit; a constant evaluates
		// to its value, whether called with an argument or not.
		Object result = object == null ? executor.executeWith(Args.none()) : executor.execute(object);
		return unitText(result);
	}

	/**
	 * The unit of the given attribute for the given object, as a field of a form shows it, see
	 * {@link FieldUnitDisplay}.
	 *
	 * <p>
	 * The unit is computed in a {@link TracingScope} over the given overlays: a function reading
	 * an attribute of an object the form edits reads the value entered there, and each read is
	 * reported to the given trace, so the caller computes the unit again when one of these values
	 * changes.
	 * </p>
	 *
	 * @param part
	 *        The attribute the control edits.
	 * @param object
	 *        The object owning the value the control now shows: the form's overlay of it while the
	 *        form is edited.
	 * @param trace
	 *        Receives the attributes the computation of the unit reads.
	 * @param overlays
	 *        The overlays holding the values entered in the form.
	 * @return See {@link #unit(AnnotationLookup, TLType, Object)}.
	 */
	public static String traceUnit(TLStructuredTypePart part, Object object, Sink<Pointer> trace,
			OverlayLookup overlays) {
		try (TracingScope scope = TracingScope.open(trace, overlays)) {
			return unit(part, part.getType(), object);
		}
	}

	/**
	 * The text of a unit computed by a TL-Script expression, {@code null} for none.
	 *
	 * <p>
	 * An internationalized text is written in the language of the user, any other value as its
	 * text. Nothing, an empty text, and a function, which is no unit, give no unit.
	 * </p>
	 *
	 * @param value
	 *        The result of the expression computing the unit.
	 */
	public static String unitText(Object value) {
		if (value == null || value instanceof SearchExpression) {
			return null;
		}
		String text = value instanceof ResKey key ? Resources.getInstance().getString(key) : value.toString();
		return text.isEmpty() ? null : text;
	}

	/**
	 * The compiled {@link TLUnit#getValue() unit expressions}, evaluated without access checks.
	 */
	private static final QueryExecutorCache UNIT_EXECUTORS = new QueryExecutorCache(false);

	/**
	 * The object owning the value the given model holds, {@code null} for none.
	 */
	private static Object ownerOf(FieldModel model) {
		return model instanceof BoundFieldModel bound ? bound.getObject() : null;
	}

	/**
	 * The user's default format for whole respectively fractional numbers.
	 */
	private static Format defaultNumberFormat(boolean fractional) {
		Formatter formatter = HTMLFormatter.getInstance();
		return fractional ? formatter.getDoubleFormat() : formatter.getLongFormat();
	}

	/**
	 * The format a point in time held by the given attribute is displayed in, or {@code null} if
	 * the attribute holds no points in time.
	 *
	 * <p>
	 * The attribute's {@code format} annotation where it has one, the one of its type otherwise,
	 * and the user's default format for the
	 * {@link DatePickerControlProvider#kind(TLStructuredTypePart) kind} of value where neither says
	 * anything. One format serves every place the value appears: the form field showing it, the
	 * table cell, the text that cell is searched by, and the bounds of that column's filter.
	 * </p>
	 *
	 * @param part
	 *        The model attribute, or {@code null} for an unresolved one.
	 */
	public static DateFormat dateFormat(TLStructuredTypePart part) {
		if (part == null) {
			return null;
		}
		return dateFormat(part, part.getType());
	}

	/**
	 * The format a point in time is displayed in, or {@code null} if the type holds no points in
	 * time.
	 *
	 * <p>
	 * The format of <em>one</em> point in time, which is also what a field holding several of them
	 * writes each of its values in.
	 * </p>
	 *
	 * @param annotations
	 *        Where the {@code format} annotation is read from.
	 * @param type
	 *        The model type of the value.
	 */
	public static DateFormat dateFormat(AnnotationLookup annotations, TLType type) {
		if (!Date.class.isAssignableFrom(PrimitiveTypeUtil.asNonPrimitive(valueType(type)))) {
			return null;
		}
		return dateFormat(annotations, type, DatePickerControlProvider.kind(annotations, type));
	}

	/**
	 * The formats a point in time may be typed in, e.g. as the bound of a table filter, or
	 * {@code null} if the type holds no points in time.
	 *
	 * <p>
	 * The {@link #dateFormat(AnnotationLookup, TLType) display format} first, which also writes the
	 * value, then the default formats of the kind of value: a value is accepted the way it is shown
	 * and in the way a person is used to type it.
	 * </p>
	 *
	 * @see #dateFormat(AnnotationLookup, TLType)
	 */
	public static List<DateFormat> dateInputFormats(AnnotationLookup annotations, TLType type) {
		DateFormat displayFormat = dateFormat(annotations, type);
		if (displayFormat == null) {
			return null;
		}
		return DatePickerControlProvider.kind(annotations, type).inputFormats(displayFormat);
	}

	/**
	 * The annotated format of the given point in time, or the default format for its kind.
	 *
	 * <p>
	 * A value whose format declaration cannot be resolved, or resolves to a format that does not
	 * write dates, is displayed in the default format instead, so that a misconfigured attribute
	 * still shows its value.
	 * </p>
	 *
	 * <p>
	 * The kind of value decides the time zone of the format, see
	 * {@link com.top_logic.layout.react.control.form.ReactDatePickerControl.Kind#inTimeZone(DateFormat)}:
	 * a date without a time of day is the same day for every user, whatever the annotated format
	 * says.
	 * </p>
	 */
	private static DateFormat dateFormat(AnnotationLookup annotations, TLType type,
			ReactDatePickerControl.Kind kind) {
		com.top_logic.model.annotate.ui.Format annotation =
			annotation(annotations, type, com.top_logic.model.annotate.ui.Format.class);
		if (annotation == null) {
			return kind.displayFormat();
		}
		try {
			Format format = DisplayAnnotations.toFormat(annotation);
			if (format == null) {
				return kind.displayFormat();
			}
			if (format instanceof DateFormat dateFormat) {
				return kind.inTimeZone(dateFormat);
			}
			Logger.error("Format definition at '" + annotations + "' does not write dates: " + format,
				FieldControlService.class);
		} catch (ConfigurationException ex) {
			Logger.error("Invalid format definition at '" + annotations + "'.", ex, FieldControlService.class);
		}
		return kind.displayFormat();
	}

	/**
	 * The Java type of the values of the given model type, which decides the control editing them.
	 *
	 * <p>
	 * The value of a class, an association or an enumeration is a {@link TLObject}.
	 * </p>
	 */
	static Class<?> valueType(TLType type) {
		if (type instanceof TLPrimitive primitive) {
			StorageMapping<?> storage = primitive.getStorageMapping();
			if (storage != null) {
				return storage.getApplicationType();
			}
			switch (primitive.getKind()) {
				case BOOLEAN:
				case TRISTATE:
					return Boolean.class;
				case INT:
					return Long.class;
				case FLOAT:
					return Double.class;
				case DATE:
					return Date.class;
				default:
					return String.class;
			}
		}
		return TLObject.class;
	}

	/**
	 * How a boolean value asks to be displayed, {@link BooleanPresentation#CHECKBOX} when it says
	 * nothing.
	 *
	 * <p>
	 * An annotation at the attribute wins over the one of its type, which is what lets a single
	 * attribute deviate from how its type is displayed everywhere else.
	 * </p>
	 */
	private static BooleanPresentation booleanPresentation(AnnotationLookup annotations, TLType type) {
		BooleanDisplay annotation = annotation(annotations, type, BooleanDisplay.class);
		if (annotation == null || annotation.getPresentation() == null) {
			return BooleanPresentation.CHECKBOX;
		}
		return annotation.getPresentation();
	}

	/**
	 * The shape the values of the given attribute are chosen in, as its annotations ask for: see
	 * {@link #selectDisplay(AnnotationLookup, TLType)}.
	 */
	public static SelectDisplay selectDisplay(TLStructuredTypePart part) {
		return selectDisplay(part, part.getType());
	}

	/**
	 * The shape a value chosen from options is chosen in.
	 *
	 * <p>
	 * Radio buttons where the annotations ask for them, see
	 * {@link #radioOrientation(AnnotationLookup, TLType)}. A table where the
	 * {@link ReferenceDisplay} of an object reference asks for
	 * {@link ReferencePresentation#TABLE}: the field of the attribute is then the table of its
	 * values, see {@link SelectDisplay#TABLE}. A list that opens on demand otherwise.
	 * </p>
	 *
	 * @param annotations
	 *        Where the annotations are read from first: the attribute holding the value, or the
	 *        type itself where no attribute holds it. May be {@code null}.
	 * @param type
	 *        The model type of the value, consulted when the attribute says nothing.
	 */
	static SelectDisplay selectDisplay(AnnotationLookup annotations, TLType type) {
		if (radioOrientation(annotations, type) != null) {
			return SelectDisplay.RADIO;
		}
		if (!(type instanceof TLEnumeration)) {
			ReferenceDisplay annotation = annotation(annotations, type, ReferenceDisplay.class);
			if (annotation != null && annotation.getValue() == ReferencePresentation.TABLE) {
				return SelectDisplay.TABLE;
			}
		}
		return SelectDisplay.DROPDOWN;
	}

	/**
	 * The direction of the radio buttons the options of a value chosen from options are offered
	 * as, or {@code null} where the value asks for no radio buttons and its options are offered in
	 * a list that opens on demand.
	 *
	 * <p>
	 * Radio buttons are asked for by the {@link ClassificationDisplay} of a classifier or by the
	 * {@link ReferenceDisplay} of an object reference. Inline radio buttons are laid out side by
	 * side, all others one below the other. A checklist is the same group of buttons: a field
	 * taking several values offers a checkbox for each option.
	 * </p>
	 */
	private static Orientation radioOrientation(AnnotationLookup annotations, TLType type) {
		if (type instanceof TLEnumeration) {
			ClassificationDisplay annotation = annotation(annotations, type, ClassificationDisplay.class);
			ClassificationPresentation presentation = annotation == null ? null : annotation.getValue();
			if (presentation == ClassificationPresentation.RADIO_INLINE) {
				return Orientation.HORIZONTAL;
			}
			if (presentation == ClassificationPresentation.RADIO
				|| presentation == ClassificationPresentation.CHECKLIST) {
				return Orientation.VERTICAL;
			}
			return null;
		}
		ReferenceDisplay annotation = annotation(annotations, type, ReferenceDisplay.class);
		ReferencePresentation presentation = annotation == null ? null : annotation.getValue();
		if (presentation == ReferencePresentation.RADIO_INLINE) {
			return Orientation.HORIZONTAL;
		}
		if (presentation == ReferencePresentation.RADIO) {
			return Orientation.VERTICAL;
		}
		return null;
	}

	/**
	 * The annotation of the given type at a value: the one at its attribute where it has one, the
	 * one at its type otherwise.
	 *
	 * <p>
	 * An annotation at the attribute wins over the one of its type, which is what lets a single
	 * attribute deviate from how its type is displayed everywhere else.
	 * </p>
	 *
	 * @param annotations
	 *        Where the annotation is read from first: the attribute holding the value, or the type
	 *        itself where no attribute holds it. May be {@code null}.
	 * @param type
	 *        The model type of the value, consulted when the attribute says nothing. May be
	 *        {@code null}.
	 * @param annotationType
	 *        The requested annotation.
	 * @return The annotation, or {@code null} if neither the attribute nor the type carries one.
	 */
	static <T extends TLAnnotation> T annotation(AnnotationLookup annotations, TLType type, Class<T> annotationType) {
		T annotation = annotations == null ? null : annotations.getAnnotation(annotationType);
		if (annotation == null && type != null && type != annotations) {
			annotation = type.getAnnotation(annotationType);
		}
		return annotation;
	}

	/**
	 * Whether the given attribute is a {@link #isBoolean(TLType) boolean} that can
	 * {@link StorageWithFallback#canInherit(TLStructuredType) inherit} a value in the type of the object
	 * the given model is bound to.
	 *
	 * <p>
	 * Only a boolean attribute is asked for its storage.
	 * </p>
	 */
	private static boolean isInheritingBoolean(TLStructuredTypePart part, FieldModel model) {
		if (!isBoolean(part.getType())) {
			return false;
		}
		StorageWithFallback fallback = FallbackPlaceholder.storage(part);
		return fallback != null
			&& fallback.canInherit(ownerOf(model) instanceof TLObject object ? object.tType() : null);
	}

	/**
	 * Whether the given type is the two-valued boolean type.
	 */
	private static boolean isBoolean(TLType type) {
		return type instanceof TLPrimitive primitive && primitive.getKind() == TLPrimitive.Kind.BOOLEAN;
	}

	/**
	 * Whether a value of the given type keeps a state of its own for "no value".
	 */
	private static boolean isTriState(TLType type) {
		return type instanceof TLPrimitive primitive && primitive.getKind() == TLPrimitive.Kind.TRISTATE;
	}

	/**
	 * The number of text rows the value is displayed with, or {@code 0} for a single line.
	 */
	private static int multilineRows(AnnotationLookup annotations) {
		MultiLine annotation = annotations == null ? null : annotations.getAnnotation(MultiLine.class);
		return annotation != null && annotation.getValue() ? annotation.getRows() : 0;
	}

	/**
	 * Whether a multi-line text is shown as it is written, see {@link MultiLine#isPreformatted()}.
	 */
	private static boolean isPreformatted(AnnotationLookup annotations) {
		MultiLine annotation = annotations == null ? null : annotations.getAnnotation(MultiLine.class);
		return annotation != null && annotation.getValue() && annotation.isPreformatted();
	}

	/**
	 * Creates a read-only control displaying the given attribute value exactly as a view-mode form
	 * field shows it.
	 *
	 * <p>
	 * The control is resolved through the same chain as
	 * {@link #createFieldControl(ReactContext, TLStructuredTypePart, FieldModel)}, bound to a
	 * non-editable field model holding the given value. Attributes that are edited by selecting
	 * from options get an option-less select model, so their values render with the select
	 * control's read-only representation (labels and icons).
	 * </p>
	 *
	 * @param context
	 *        The React context for ID allocation and SSE registration.
	 * @param part
	 *        The model attribute the value belongs to.
	 * @param value
	 *        The attribute value to display, may be {@code null}. The
	 *        {@link ColumnProviderService#UNREADABLE} marker of a value the user may not read is
	 *        displayed by its placeholder, see {@link #unreadableControl(ReactContext, Object)}.
	 */
	public ReactControl createDisplayControl(ReactContext context, TLStructuredTypePart part, Object value) {
		if (ColumnProviderService.hasUnreadable(value)) {
			return unreadableControl(context, value);
		}
		AbstractFieldModel model = displayModel(part, part.isMultiple(), value, null);
		return createFieldControl(context, part, fieldSpec(part, part.isMultiple(), model), model, null);
	}

	/**
	 * Creates a read-only control displaying the given value in a table cell.
	 *
	 * <p>
	 * The value is shown as a view-mode form field shows it, described for a table cell by
	 * {@link #cellSpec(FieldSpec)}: a value whose display needs more room than a row offers is
	 * shown by a one-line preview with a button opening the full display in a dialog.
	 * </p>
	 *
	 * <p>
	 * The entry point for a value that no attribute holds: what the value is
	 * ({@link ColumnType#type()}, {@link ColumnType#multiple()}) and where its display annotations
	 * come from ({@link ColumnType#annotations()}) is all the display needs. Where an attribute
	 * <em>does</em> hold the value ({@link ColumnType#part()}), that attribute decides the display,
	 * so its options and its own control annotation keep shaping the cell - all but how many values
	 * the cell holds, which is the column's answer ({@link ColumnType#multiple()}): a column
	 * reaching a single-valued attribute over a multi-valued step shows all the values it
	 * collected. The display annotations are read from {@link ColumnType#annotations()} in either
	 * case, which are the attribute's own unless the column declares some over them.
	 * </p>
	 *
	 * <p>
	 * The parts of a composition are shown by their labels with a button opening a read-only table
	 * of the parts, see {@link CompositionEditing#createDisplayControl(ReactContext,
	 * TLStructuredTypePart, Object)}.
	 * </p>
	 *
	 * <p>
	 * The value of an attribute with a {@link TLAttributeView} is shown by a preview with a button
	 * opening the view of the attribute over the object owning the value, which displays it without
	 * editing it, see {@link AttributeViewEditing#createDisplayControl(ReactContext, TLStructuredTypePart,
	 * AnnotationLookup, boolean, TLAttributeView, TLObject, Object)}. The {@link TLAttributeView} is read from
	 * {@link ColumnType#annotations()}, so one the column declares takes precedence over the one of
	 * the attribute. Without an owner, the value is displayed as any other.
	 * </p>
	 *
	 * <p>
	 * A value of an unknown type is displayed by its label, the one thing every value has.
	 * </p>
	 *
	 * <p>
	 * The {@link ColumnProviderService#UNREADABLE} marker of a value the user may not read is
	 * displayed by its placeholder before anything of the type is considered, see
	 * {@link #unreadableControl(ReactContext, Object)}.
	 * </p>
	 *
	 * @param context
	 *        The React context for ID allocation and SSE registration.
	 * @param columnType
	 *        What the displayed value is, see {@link ColumnType}.
	 * @param value
	 *        The value to display, may be {@code null}.
	 * @see #createDisplayControl(ReactContext, ColumnType, Object, Object)
	 */
	public ReactControl createDisplayControl(ReactContext context, ColumnType columnType, Object value) {
		return createDisplayControl(context, columnType, null, value);
	}

	/**
	 * Creates a read-only control displaying the given value of the given object in a table cell.
	 *
	 * <p>
	 * As {@link #createDisplayControl(ReactContext, ColumnType, Object)}, with the unit a
	 * {@link TLUnit} function computes for the object owning the value written after a number, as
	 * a view-mode form field of that object writes it, see
	 * {@link #unit(AnnotationLookup, TLType, Object)}.
	 * </p>
	 *
	 * @param context
	 *        The React context for ID allocation and SSE registration.
	 * @param columnType
	 *        What the displayed value is, see {@link ColumnType}.
	 * @param owner
	 *        The object owning the value, see {@link ColumnType#ownerOf(Object)}; {@code null} for
	 *        none, which gives a constant unit only.
	 * @param value
	 *        The value to display, may be {@code null}.
	 */
	public ReactControl createDisplayControl(ReactContext context, ColumnType columnType, Object owner,
			Object value) {
		if (ColumnProviderService.hasUnreadable(value)) {
			return unreadableControl(context, value);
		}
		TLStructuredTypePart part = columnType.part();
		boolean multiple = columnType.multiple();
		if (part != null) {
			ReactFieldControlProvider control = instance(controlOf(columnType.annotations()));
			TLAttributeView attributeView = AttributeViewEditing.attributeView(columnType.annotations());
			if (owner instanceof TLObject object && attributeView != null) {
				// The view of the attribute displays the object holding the value, in a dialog.
				return AttributeViewEditing.createDisplayControl(context, part, columnType.annotations(), multiple,
					attributeView, object, value);
			}
			if (displaysPartsAsSelection(part, control)) {
				// The parts of a composition are viewed in a dialog, with their own attributes.
				return CompositionEditing.createDisplayControl(context, part, value);
			}
			AbstractFieldModel model = displayModel(part, multiple, value, control);
			FieldSpec field =
				ownedBy(cellSpec(fieldSpec(part, columnType.annotations(), multiple, model, control)), columnType, owner);
			return createFieldControl(context, part, field, model, control);
		}
		TLType type = columnType.type();
		if (type == null) {
			return new ReactTextControl(context, ColumnProviderService.label(value));
		}
		AbstractFieldModel model = displayModel(type, multiple, value);
		FieldSpec field =
			ownedBy(cellSpec(fieldSpec(type, columnType.annotations(), null, multiple, model)), columnType, owner);
		return createFieldControl(context, type, columnType.annotations(), field, model, null);
	}

	/**
	 * The single line of text a read-only table cell shows for the given value of the given
	 * attribute where its display has no room.
	 *
	 * <p>
	 * The preview the control displaying the value in a cell gives, see
	 * {@link #createDisplayControl(ReactContext, ColumnType, Object, Object)} and
	 * {@link FieldControlRegistry#previewText(FieldSpec, ReactFieldControlProvider, Object)}: a value
	 * whose display is computed for the object owning it - the HTML of a macro, for instance - is
	 * previewed by what it shows for the given owner, never by its label.
	 * </p>
	 *
	 * @param part
	 *        The attribute holding the value.
	 * @param annotations
	 *        Where the display annotations are read from: the attribute itself, or a column's
	 *        annotations layered over it.
	 * @param multiple
	 *        Whether the value is a collection of the attribute's values.
	 * @param owner
	 *        The object owning the value, {@code null} for none.
	 * @param value
	 *        The value to preview, may be {@code null}.
	 * @return The preview text, never {@code null}.
	 */
	public String previewText(TLStructuredTypePart part, AnnotationLookup annotations, boolean multiple,
			Object owner, Object value) {
		if (ColumnProviderService.hasUnreadable(value)) {
			return ColumnProviderService.label(value);
		}
		ReactFieldControlProvider control = instance(controlOf(annotations));
		AbstractFieldModel model = displayModel(part, multiple, value, control);
		FieldSpec field = ownedBy(cellSpec(fieldSpec(part, annotations, multiple, model, control)), annotations,
			part.getType(), owner);
		ReactFieldControlProvider provider = resolveProvider(part.getType(), part, field, model, control);
		return FieldControlRegistry.previewText(field, provider, value);
	}

	/**
	 * The given description of a displayed value, {@link FieldSpec#getOwner() owned by} the given
	 * object, with the unit computed for it.
	 *
	 * <p>
	 * A display model is bound to no object, so without an owner its description writes a constant
	 * unit only.
	 * </p>
	 */
	private static FieldSpec ownedBy(FieldSpec field, ColumnType columnType, Object owner) {
		return ownedBy(field, columnType.annotations(), columnType.type(), owner);
	}

	/**
	 * The given description of a displayed value of the given type, {@link FieldSpec#getOwner()
	 * owned by} the given object, with the unit computed for it.
	 *
	 * @see #ownedBy(FieldSpec, ColumnType, Object)
	 */
	private static FieldSpec ownedBy(FieldSpec field, AnnotationLookup annotations, TLType type, Object owner) {
		if (owner == null) {
			return field;
		}
		return field.setOwner(owner).setUnit(unit(annotations, type, owner));
	}

	/**
	 * The read-only control of a value holding the {@link ColumnProviderService#UNREADABLE} marker:
	 * the plain text of the placeholder, whatever the type of the value - an unreadable boolean is
	 * no unchecked checkbox, an unreadable reference no empty selection.
	 *
	 * @see ColumnProviderService#label(Object)
	 */
	private static ReactControl unreadableControl(ReactContext context, Object value) {
		return new ReactTextControl(context, ColumnProviderService.label(value));
	}

	/**
	 * The read-only field holding a displayed value of the given type that no attribute declares:
	 * an option-less select model where values of the type are chosen from options, so that
	 * objects and classifiers render with the select control's read-only representation (label and
	 * icon), and a plain field otherwise.
	 *
	 * @param multiple
	 *        Whether the field holds a collection of values rather than a single one.
	 */
	private AbstractFieldModel displayModel(TLType type, boolean multiple, Object value) {
		return displayModel(isSelectType(type, FieldSpec.of(valueType(type), null).setMultiple(multiple)), multiple,
			value);
	}

	/**
	 * The read-only field holding the displayed value of an attribute: an option-less select model
	 * where the attribute is edited by selecting from options, so that its values render with the
	 * select control's read-only representation, and a plain field otherwise.
	 *
	 * <p>
	 * The parts of a composition are displayed like the objects of any other reference, by their
	 * labels and icons, although a composition is not edited by selecting from options. A control
	 * annotated at the composition itself still decides its display.
	 * </p>
	 *
	 * @param multiple
	 *        Whether the field holds a collection of the attribute's values rather than a single
	 *        one.
	 * @param control
	 *        The control the display names, {@code null} for none.
	 */
	private AbstractFieldModel displayModel(TLStructuredTypePart part, boolean multiple, Object value,
			ReactFieldControlProvider control) {
		boolean select = selectOptionSource(part, control) != null || displaysPartsAsSelection(part, control);
		return displayModel(select, multiple, value);
	}

	/**
	 * Whether the given attribute is a composition whose parts are displayed as objects, by their
	 * labels and icons, rather than by a control annotated at the composition itself.
	 *
	 * @param control
	 *        The control the display names, {@code null} for none.
	 */
	private boolean displaysPartsAsSelection(TLStructuredTypePart part, ReactFieldControlProvider control) {
		return AttributeOptions.isComposition(part)
			&& control == null
			&& part.getAnnotation(TLInputControl.class) == null
			&& isSelectType(part.getType(), shapeOf(part));
	}

	/**
	 * Whether values of the given type are chosen from options: the control configured for the type
	 * is a select, or, where none is configured, the type's structure says so.
	 *
	 * @param field
	 *        The field holding values of the given type, see
	 *        {@link #byType(TLType, FieldSpec)}.
	 */
	private boolean isSelectType(TLType type, FieldSpec field) {
		ReactFieldControlProvider mapped = byType(type, field);
		return mapped != null ? mapped instanceof SelectControlProvider : AttributeOptions.isStructuralSelect(type);
	}

	/**
	 * The read-only field holding a displayed value.
	 *
	 * @param select
	 *        Whether the value is displayed as a selection of options.
	 * @param multiple
	 *        Whether the field holds a collection of values rather than a single one.
	 */
	private static AbstractFieldModel displayModel(boolean select, boolean multiple, Object value) {
		AbstractFieldModel model = select
			? new SimpleSelectFieldModel(selection(multiple, value), Collections.emptyList(), multiple)
			: new AbstractFieldModel(value);
		model.setEditable(false);
		return model;
	}

	/**
	 * Normalizes an attribute value to the selection representation expected by the select
	 * control: a {@link java.util.List} for a field holding several values, the raw value
	 * otherwise.
	 */
	private static Object selection(boolean multiple, Object value) {
		if (!multiple) {
			return value;
		}
		if (value instanceof Collection<?> collection) {
			return new ArrayList<>(collection);
		}
		return value == null ? Collections.emptyList() : Collections.singletonList(value);
	}

	/**
	 * Creates the {@link AttributeFieldModel} for the given attribute, edited by the control the
	 * attribute and its type imply.
	 *
	 * @param object
	 *        The object to read/write the attribute value from.
	 * @param part
	 *        The attribute to bind to.
	 * @param form
	 *        The enclosing form, {@code null} for an object edited without form.
	 *
	 * @see #createModel(TLObject, TLStructuredTypePart, FormControl, PolymorphicConfiguration)
	 */
	public AttributeFieldModel createModel(TLObject object, TLStructuredTypePart part, FormControl form) {
		return createModel(object, part, form, null);
	}

	/**
	 * Creates the {@link AttributeFieldModel} for the given attribute, edited by the given control
	 * where the field names one.
	 *
	 * <p>
	 * Returns an {@link AttributeSelectFieldModel} when the attribute is edited by selecting from a
	 * set of options, and a plain {@link AttributeFieldModel} otherwise. The first of these decides:
	 * </p>
	 * <ol>
	 * <li>the control the field names,</li>
	 * <li>the {@link TLInputControl} annotation of the attribute,</li>
	 * <li>the {@link TLFreeEntry} annotation of the attribute, which makes it a select,</li>
	 * <li>the control configured for the attribute's type,</li>
	 * <li>the structure of the attribute: an enumeration, a reference, an enum datatype, or a
	 * TL-Script options annotation.</li>
	 * </ol>
	 * <p>
	 * A {@link SelectControlProvider} in the first four steps makes the attribute a select, any
	 * other control a plain field, whatever the structure says. The options of a select are the
	 * ones of the provider's option source, of the attribute's options annotation, or of its
	 * structure; an attribute that offers none of these offers the values it holds where it takes
	 * free entry, and no options otherwise - a text selected by a control named for the field.
	 * </p>
	 *
	 * <p>
	 * The options of an attribute referring to a {@link TLClass} follow the instances of that class
	 * while the field is displayed: an instance created later is offered, a deleted one no longer
	 * is, see {@link AttributeSelectFieldModel#observeWhileDisplayed(ReactControl)}.
	 * </p>
	 *
	 * <p>
	 * A {@link TLStructuredTypePart#isDerived() derived} attribute is never edited, so it is offered
	 * no options: its select model only displays the value. Either model computes a derived value
	 * over the form's edits, see {@link AttributeFieldModel}.
	 * </p>
	 *
	 * @param object
	 *        The object to read/write the attribute value from.
	 * @param part
	 *        The attribute to bind to.
	 * @param form
	 *        The enclosing form, {@code null} for an object edited without form.
	 * @param control
	 *        The control the field names, the one passed to
	 *        {@link #createFieldControl(ReactContext, TLStructuredTypePart, FieldModel, PolymorphicConfiguration)}
	 *        for the same field; {@code null} to let the attribute decide.
	 */
	public AttributeFieldModel createModel(TLObject object, TLStructuredTypePart part, FormControl form,
			PolymorphicConfiguration<? extends ReactFieldControlProvider> control) {
		OptionSource optionSource = selectOptionSource(part, instance(control));
		if (optionSource != null) {
			if (part.isDerived()) {
				return new AttributeSelectFieldModel(object, part, form, NO_OPTIONS);
			}
			return new AttributeSelectFieldModel(object, part, form, optionSource, observedTypes(part));
		}
		return new AttributeFieldModel(object, part, form);
	}

	/**
	 * The types whose object changes compute the options of the given attribute again: the class
	 * the attribute refers to, none for a value of any other type.
	 */
	private static Set<TLStructuredType> observedTypes(TLStructuredTypePart part) {
		return part.getType() instanceof TLClass target ? Set.of(target) : Set.of();
	}

	/**
	 * The {@link OptionSource} of a field that offers nothing to choose from.
	 */
	private static final OptionSource NO_OPTIONS = (self, overlays, dependencies) -> Collections.emptyList();

	/**
	 * The {@link OptionSource} for the given attribute if it is edited as a select, or {@code null}
	 * if it uses a plain (non-select) control, decided in the order
	 * {@link #createModel(TLObject, TLStructuredTypePart, FormControl, PolymorphicConfiguration)}
	 * describes.
	 *
	 * @param fieldControl
	 *        The control the field names, {@code null} for none.
	 */
	private OptionSource selectOptionSource(TLStructuredTypePart part, ReactFieldControlProvider fieldControl) {
		// 1. Control of the field, 2. control annotation, 3. free entry, or 4. configured control by
		// type.
		ReactFieldControlProvider configured = configuredProvider(part, fieldControl);
		if (configured instanceof SelectControlProvider select) {
			return optionSourceFor(part, select);
		}
		if (configured != null) {
			// A configured non-select control (e.g. color, icon).
			return null;
		}

		// 5. Structural select (enumeration, reference, enum datatype, options generator).
		if (AttributeOptions.isStructuralSelect(part)) {
			return (self, overlays, dependencies) -> AttributeOptions.optionsFor(self, part, overlays, dependencies);
		}
		return null;
	}


	/**
	 * The {@link OptionSource} for an attribute edited by the given {@link SelectControlProvider}.
	 *
	 * <p>
	 * An {@link TLOptions options annotation of the attribute itself} (e.g. supported locales) takes
	 * precedence over the provider's configured option source; otherwise the configured option source
	 * is used, falling back to the attribute's structural options (including the options of the
	 * attribute's value type). An attribute without any of these offers no options. Either way, only
	 * options the current user may read are offered.
	 * </p>
	 */
	private OptionSource optionSourceFor(TLStructuredTypePart part, SelectControlProvider provider) {
		OptionProvider configured = configuredOptions(part, provider);
		if (configured != null) {
			return (self, overlays, dependencies) -> AttributeOptions.readable(
				AttributeOptions.toList(configured.getOptions(SimpleEditContext.createContext(self, part))));
		}
		if (!AttributeOptions.isStructuralSelect(part)) {
			return hasFreeEntry(part) ? currentValues(part) : NO_OPTIONS;
		}
		return (self, overlays, dependencies) -> AttributeOptions.optionsFor(self, part, overlays, dependencies);
	}

	/**
	 * Whether the given attribute is annotated with {@link TLFreeEntry}.
	 */
	private static boolean hasFreeEntry(TLStructuredTypePart part) {
		return part.getAnnotation(TLFreeEntry.class) != null;
	}

	/**
	 * The {@link OptionSource} offering the values the edited object holds in the given attribute,
	 * for an attribute taking free entry that has no options of its own.
	 */
	private static OptionSource currentValues(TLStructuredTypePart part) {
		return (self, overlays, dependencies) -> {
			Object value = self == null ? null : self.tValue(part);
			if (value == null) {
				return Collections.emptyList();
			}
			if (value instanceof Collection<?> values) {
				return new ArrayList<>(values);
			}
			return Collections.singletonList(value);
		};
	}

	/**
	 * The control configured for the given attribute: the one the field names, or, where it names
	 * none, the one the {@link TLInputControl} annotation of the attribute names, or, where it has
	 * none, a select for an attribute annotated with {@link TLFreeEntry}, or, for any other, the one
	 * configured for its type. {@code null} where none of them names a control.
	 *
	 * @param fieldControl
	 *        The control the field names, {@code null} for none.
	 */
	private ReactFieldControlProvider configuredProvider(TLStructuredTypePart part,
			ReactFieldControlProvider fieldControl) {
		if (fieldControl != null) {
			return fieldControl;
		}
		TLInputControl annotation = part.getAnnotation(TLInputControl.class);
		if (annotation != null) {
			return _context.getInstance(annotation.getImpl());
		}
		if (hasFreeEntry(part)) {
			return _selectProvider;
		}
		return byType(part.getType(), shapeOf(part));
	}

	/**
	 * The option source configured at the given {@link SelectControlProvider} that offers the
	 * options of the given attribute, or {@code null} where the attribute offers options of its own.
	 *
	 * <p>
	 * An {@link TLOptions options annotation of the attribute itself} takes precedence over the
	 * option source configured at the provider.
	 * </p>
	 */
	private static OptionProvider configuredOptions(TLStructuredTypePart part, SelectControlProvider provider) {
		OptionProvider options = provider.getConfiguredOptions();
		if (options != null && part.getAnnotationLocal(TLOptions.class) == null) {
			return options;
		}
		return null;
	}

	/**
	 * The order the options of the given attribute are offered in, decided by the source the
	 * options come from, as {@link #selectOptionSource(TLStructuredTypePart, ReactFieldControlProvider)}
	 * resolves it.
	 *
	 * <p>
	 * An option source configured for the control of the attribute states no order, so its options
	 * are offered in the {@link #sourceOrder(TLStructuredTypePart) order of their type}. The options
	 * of the attribute itself are ordered as
	 * {@link AttributeOptions#orderFor(TLStructuredTypePart)} says.
	 * </p>
	 *
	 * @param fieldControl
	 *        The control the field names, {@code null} for none.
	 * @return The order of the options, or {@code null} to offer them as given.
	 */
	private Comparator<?> optionOrder(TLStructuredTypePart part, ReactFieldControlProvider fieldControl) {
		if (configuredProvider(part, fieldControl) instanceof SelectControlProvider select
			&& configuredOptions(part, select) != null) {
			return sourceOrder(part);
		}
		return AttributeOptions.orderFor(part);
	}

	/**
	 * The order of the options of a source configured for the control of the given attribute, and of
	 * the values chosen from them: the one of the {@link AttributeOptions#valueOrderFor(TLType) type}.
	 * Values without an order of their own - countries, languages, time zones - are sorted by their
	 * labels.
	 */
	private static Comparator<?> sourceOrder(TLStructuredTypePart part) {
		Comparator<?> order = AttributeOptions.valueOrderFor(part.getType());
		return order != null ? order : AttributeOptions.byLabel();
	}

	/**
	 * The order the values of the given attribute are displayed in where the user does not arrange
	 * them.
	 *
	 * <p>
	 * The values chosen from an option source configured for the control of the attribute stand in
	 * the {@link #sourceOrder(TLStructuredTypePart) order of the options}. Where the attribute offers
	 * options of its own,
	 * {@link AttributeOptions#valueOrderFor(TLStructuredTypePart)} decides.
	 * </p>
	 *
	 * @param fieldControl
	 *        The control the field names, {@code null} for none.
	 * @return The order of the values, or {@code null} to display them as they are stored.
	 */
	private Comparator<?> valueOrder(TLStructuredTypePart part, ReactFieldControlProvider fieldControl) {
		if (configuredProvider(part, fieldControl) instanceof SelectControlProvider select
			&& configuredOptions(part, select) != null) {
			return sourceOrder(part);
		}
		return AttributeOptions.valueOrderFor(part);
	}

	/**
	 * The order a read-only cell of the described column displays its values in, see
	 * {@link #createDisplayControl(ReactContext, ColumnType, Object, Object)}.
	 *
	 * @param columnType
	 *        What the displayed values are, see {@link ColumnType}.
	 * @return The order of the values, or {@code null} to display them as they are stored.
	 */
	public static Comparator<?> valueOrder(ColumnType columnType) {
		if (!columnType.multiple()) {
			return null;
		}
		TLStructuredTypePart part = columnType.part();
		if (part == null) {
			return AttributeOptions.valueOrderFor(columnType.type());
		}
		if (part.isOrdered()) {
			return null;
		}
		PolymorphicConfiguration<? extends ReactFieldControlProvider> control = controlOf(columnType.annotations());
		if (control == null
			&& (part.getType() instanceof TLPrimitive || AttributeOptions.isComposition(part))) {
			// Without a control of their own, neither the values of a primitive type nor the parts of
			// a composition are arranged by the control configured for their type.
			return AttributeOptions.valueOrderFor(part);
		}
		FieldControlService service = getInstance();
		return service.controlOrder(part, service.instance(control));
	}

	/** The order the control displaying the given attribute in a cell shows its values in. */
	private Comparator<?> controlOrder(TLStructuredTypePart part, ReactFieldControlProvider control) {
		Comparator<?> order = valueOrder(part, control);
		if (configuredProvider(part, control) instanceof SelectControlProvider select) {
			return select.valueOrder(order, optionOrder(part, control), optionLabels(part, control));
		}
		return order;
	}

	/**
	 * The labels the options of the given attribute and its values are displayed with, decided by
	 * the source the options come from like their
	 * {@link #optionOrder(TLStructuredTypePart, ReactFieldControlProvider) order}.
	 *
	 * <p>
	 * The values of an option source configured for the control of the attribute are labeled by
	 * themselves. The options of the attribute itself are labeled as
	 * {@link AttributeOptions#labelsFor(TLStructuredTypePart)} says.
	 * </p>
	 *
	 * @param fieldControl
	 *        The control the field names, {@code null} for none.
	 * @return The labels of the options, or {@code null} to label them the way any object is
	 *         labeled.
	 */
	private LabelProvider optionLabels(TLStructuredTypePart part, ReactFieldControlProvider fieldControl) {
		if (configuredProvider(part, fieldControl) instanceof SelectControlProvider select
			&& configuredOptions(part, select) != null) {
			return null;
		}
		return AttributeOptions.labelsFor(part);
	}

	/**
	 * The {@link FieldControlService} singleton.
	 */
	public static FieldControlService getInstance() {
		return Module.INSTANCE.getImplementationInstance();
	}

	/**
	 * Singleton holder for the {@link FieldControlService}.
	 */
	public static final class Module extends TypedRuntimeModule<FieldControlService> {

		/**
		 * Singleton {@link FieldControlService.Module} instance.
		 */
		public static final Module INSTANCE = new Module();

		private Module() {
			// Singleton constructor.
		}

		@Override
		public Class<FieldControlService> getImplementation() {
			return FieldControlService.class;
		}

	}

}
