/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.function.Supplier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

import com.top_logic.basic.col.Equality;
import com.top_logic.basic.col.Sink;
import com.top_logic.element.meta.AttributeOperations;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.element.meta.SimpleEditContext;
import com.top_logic.element.meta.kbbased.filtergen.Generator;
import com.top_logic.element.meta.kbbased.storage.mappings.JavaEnumMapping;
import com.top_logic.layout.LabelComparator;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.form.model.utility.ListOptionModel;
import com.top_logic.layout.form.model.utility.OptionModel;
import com.top_logic.layout.provider.MetaResourceProvider;
import com.top_logic.layout.react.control.select.OptionOrder;
import com.top_logic.layout.react.control.select.ValueOrder;
import com.top_logic.layout.react.field.FieldSpec;
import com.top_logic.layout.view.channel.DeletedObjects;
import com.top_logic.layout.view.channel.InputScript;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLEnumeration;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLPrimitive;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.access.StorageMapping;
import com.top_logic.model.form.OverlayLookup;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.trace.ScriptTracer;
import com.top_logic.model.search.providers.OptionsByExpression;
import com.top_logic.model.util.Pointer;

/**
 * Resolves the selectable options for a model attribute from the attribute itself (its type or
 * options annotation), or for a value from its type alone, for the React view form layer.
 *
 * <p>
 * Option resolution is decoupled from the legacy form framework
 * ({@code AttributeFormContext}/{@code AttributeUpdateContainer}/{@code TLFormObject}):
 * </p>
 * <ul>
 * <li>A TL-Script options annotation ({@link OptionsByExpression}) is evaluated <em>natively</em>
 * through a {@link ScriptTracer} against the current (possibly edited) object, reporting the
 * attributes it reads to a {@link Sink} so the caller can recompute options when a dependency
 * changes.</li>
 * <li>Other generators, enumerations, references and enum datatypes are resolved via the platform
 * model metadata.</li>
 * </ul>
 *
 * <p>
 * Options are offered to the current user, so objects the user may not discover are removed from
 * them, exactly as from the result of every <i>TL-Script</i> an application executes, see
 * {@link SearchExpression#filterSecurity(Object)}.
 * </p>
 *
 * <p>
 * Type-specific datatypes that need an external option source (e.g. {@code tl.util:Country}) are not
 * handled here; they are configured per type in {@link FieldControlService} with an
 * {@link com.top_logic.element.meta.OptionProvider}.
 * </p>
 *
 * @see AttributeSelectFieldModel
 */
public class AttributeOptions {

	/**
	 * {@link OverlayLookup} used in display mode, where no editing overlays exist.
	 */
	public static final OverlayLookup NO_OVERLAYS = new OverlayLookup() {
		@Override
		public TLObject getExistingOverlay(TLObject object) {
			return null;
		}

		@Override
		public Iterable<? extends TLObject> getOverlays() {
			return Collections.emptyList();
		}
	};

	/**
	 * Compiled options expressions, keyed by the attribute they belong to.
	 */
	private static final ConcurrentHashMap<TLStructuredTypePart, ScriptTracer> TRACERS =
		new ConcurrentHashMap<>();

	private AttributeOptions() {
		// Utility class.
	}

	/**
	 * Whether the given attribute is a select based on its model structure, i.e. an enumeration, a
	 * non-composition reference, an enum datatype, or an attribute with a configured options
	 * generator.
	 *
	 * <p>
	 * This does not cover type-specific datatypes configured in {@link FieldControlService}; that
	 * decision is made there.
	 * </p>
	 */
	public static boolean isStructuralSelect(TLStructuredTypePart part) {
		if (isComposition(part)) {
			// Compositions are edited through a (composition) table, not a select.
			return false;
		}
		if (AttributeOperations.getOptions(part) != null) {
			return true;
		}
		return isStructuralSelect(part.getType());
	}

	/**
	 * Whether values of the given type are chosen from a set of options: an enumeration, a class
	 * (its instances are referenced), or an enum datatype.
	 *
	 * @param type
	 *        The type of the values.
	 */
	public static boolean isStructuralSelect(TLType type) {
		if (type instanceof TLEnumeration || type instanceof TLClass) {
			return true;
		}
		if (type instanceof TLPrimitive primitive) {
			return isEnumDatatype(primitive);
		}
		return false;
	}

	/**
	 * Computes the option list for the given attribute in the context of the given object.
	 *
	 * @param self
	 *        The object owning the attribute. Option expressions are evaluated against this object,
	 *        so they see the current (edited) values of other fields.
	 * @param part
	 *        The attribute whose options to compute.
	 * @param overlays
	 *        Lookup for resolving the editing overlays of other in-form objects referenced by an
	 *        option expression, or {@code null} for display mode.
	 * @param dependencies
	 *        Receives the attributes read while evaluating an option expression, so the caller can
	 *        recompute options when one of them changes.
	 * @return The available options the current user may discover.
	 */
	public static List<?> optionsFor(TLObject self, TLStructuredTypePart part, OverlayLookup overlays,
			Sink<Pointer> dependencies) {
		return readable(allOptionsFor(self, part, overlays, dependencies));
	}

	private static List<?> allOptionsFor(TLObject self, TLStructuredTypePart part, OverlayLookup overlays,
			Sink<Pointer> dependencies) {
		Generator generator = AttributeOperations.getOptions(part);
		if (generator instanceof OptionsByExpression) {
			Expr function = ((OptionsByExpression) generator).getConfig().getFunction();
			ScriptTracer tracer = TRACERS.computeIfAbsent(part, x -> ScriptTracer.compile(function));
			OverlayLookup lookup = overlays != null ? overlays : NO_OVERLAYS;
			// A denied read offers no options, see InputScript.valueOrNone(...).
			return numbersOfType(part.getType(),
				SearchExpression.asList(InputScript.valueOrNone(() -> tracer.execute(dependencies, lookup, self))));
		}
		if (generator != null) {
			// A non-expression generator (e.g. supported locales) - no form-state dependency.
			return toList(generator.generate(SimpleEditContext.createContext(self, part)));
		}
		TLType type = part.getType();
		if (type instanceof TLPrimitive && isEnumDatatype((TLPrimitive) type)) {
			return enumOptions((TLPrimitive) type);
		}
		// Enumeration (classifiers) or reference (all instances).
		return toList(AttributeOperations.allOptions(SimpleEditContext.createContext(self, part)));
	}

	/**
	 * The options a value of the given type is chosen from, or {@code null} where such a value is
	 * entered rather than selected.
	 *
	 * <p>
	 * The counterpart of {@link #optionsFor(TLObject, TLStructuredTypePart, OverlayLookup, Sink)}
	 * for a value that no attribute holds: the classifiers of an enumeration, the constants of an
	 * enum datatype, and the instances of a class the current user may discover. A primitive value - a
	 * text, a number, a point in time - is entered, so it has no options at all.
	 * </p>
	 *
	 * @param type
	 *        The model type of the value.
	 */
	public static List<?> optionsFor(TLType type) {
		if (type instanceof TLEnumeration enumeration) {
			return enumeration.getClassifiers();
		}
		if (type instanceof TLClass classType) {
			return readable(MetaElementUtil.getAllInstancesOf(classType, TLObject.class));
		}
		if (type instanceof TLPrimitive primitive && isEnumDatatype(primitive)) {
			return enumOptions(primitive);
		}
		return null;
	}

	/**
	 * The options a value of the given type is chosen from, computed by the given function or,
	 * where there is none, offered by the type itself.
	 *
	 * <p>
	 * The options the function computes are offered in its order, without the objects deleted in
	 * the meantime; a function reading a value the user must not read offers no options. Numbers are
	 * offered as {@link #numbersOfType(TLType, Collection) numbers of the type}. Without a
	 * function, the options are those of {@link #optionsFor(TLType)}.
	 * </p>
	 *
	 * @param type
	 *        The model type of the value.
	 * @param options
	 *        The function computing the options, {@code null} for the options of the type.
	 * @return The options, or {@code null} where a value of the type is entered rather than
	 *         chosen.
	 */
	public static List<?> optionsFor(TLType type, Supplier<Object> options) {
		if (options == null) {
			return optionsFor(type);
		}
		// A denied read offers no options, see InputScript.valueOrNone(...).
		return numbersOfType(type, SearchExpression.asList(
			DeletedObjects.withoutDeleted(SearchExpression.asList(InputScript.valueOrNone(options)))));
	}

	/**
	 * The given values, each number as the Java object a value of the given type is.
	 *
	 * <p>
	 * An expression computes a number as any Java type, usually as {@link Double}. A value is
	 * recognized among the options by being equal to one of them, which requires both to be numbers
	 * of the same Java type. A value that is no number, or no value of the type, is left as it is.
	 * </p>
	 *
	 * @param type
	 *        The model type of the values.
	 * @param values
	 *        The values, in the order to keep.
	 */
	public static List<Object> numbersOfType(TLType type, Collection<?> values) {
		List<Object> result = new ArrayList<>(values.size());
		for (Object value : values) {
			result.add(numberOfType(type, value));
		}
		return result;
	}

	private static Object numberOfType(TLType type, Object value) {
		if (value instanceof Number && type instanceof TLPrimitive primitive) {
			StorageMapping<?> mapping = primitive.getStorageMapping();
			if (mapping.isCompatible(value)) {
				return mapping.normalizeValue(value);
			}
		}
		return value;
	}

	/**
	 * The order the options of the given attribute are offered in, or {@code null} to offer them in
	 * the order {@link #optionsFor(TLObject, TLStructuredTypePart, OverlayLookup, Sink)} computes
	 * them.
	 *
	 * <p>
	 * The source of the options decides, as it decides the options themselves: an options
	 * annotation states its own order through {@link Generator#getOptionOrder()}, where
	 * {@link OptionsByExpression} keeps the order its expression computes only when it is asked to.
	 * The classifiers of an enumeration and the constants of an enum datatype have an order of their
	 * own and are offered in it. The instances of a class have none and are sorted by their labels, as
	 * are the classifiers of an enumeration that is not {@link TLEnumeration#isOrdered() ordered}.
	 * </p>
	 *
	 * <p>
	 * Classifiers and objects computed by an options annotation that sorts them without having been
	 * asked for an order, see {@link Generator#getStatedOrder()}, are offered in their
	 * {@link ValueOrder}: the options then stand in the same order as the
	 * {@link #valueOrderFor(TLStructuredTypePart) values} chosen from them.
	 * </p>
	 *
	 * @param part
	 *        The attribute whose options are offered.
	 */
	public static Comparator<?> orderFor(TLStructuredTypePart part) {
		Generator generator = AttributeOperations.getOptions(part);
		if (generator != null) {
			Comparator<?> order = generator.getOptionOrder();
			if (order == null || order == Equality.INSTANCE) {
				// The options are offered as computed.
				return null;
			}
			boolean stated = generator.getStatedOrder() != null;
			return !stated && isObjectType(part.getType()) ? new ValueOrder(labelsFor(part)) : order;
		}
		TLType type = part.getType();
		if (type instanceof TLEnumeration enumeration) {
			return classifierOrder(enumeration);
		}
		if (type instanceof TLPrimitive primitive && isEnumDatatype(primitive)) {
			return null;
		}
		return byLabel();
	}

	/**
	 * The order the classifiers of the given enumeration are offered in, {@code null} for the order
	 * the enumeration lists them in.
	 */
	private static Comparator<?> classifierOrder(TLEnumeration enumeration) {
		return enumeration.isOrdered() ? null : new ValueOrder();
	}

	/**
	 * The labels the options of the given attribute and its values are displayed with, or
	 * {@code null} to label them the way any object is labeled.
	 *
	 * <p>
	 * The source of the options decides, as it decides their order: an options annotation states
	 * labels of its own through {@link Generator#getOptionLabels()}, see
	 * {@link OptionsByExpression.Config#getOptionLabels()}. Options of any other source are
	 * labeled by themselves.
	 * </p>
	 *
	 * @param part
	 *        The attribute whose options are offered, {@code null} for none.
	 */
	public static LabelProvider labelsFor(TLStructuredTypePart part) {
		if (part == null) {
			return null;
		}
		Generator generator = AttributeOperations.getOptions(part);
		return generator == null ? null : generator.getOptionLabels();
	}

	/**
	 * The order the options of a value of the given type are offered in, or {@code null} to offer
	 * them in the order {@link #optionsFor(TLType)} computes them.
	 *
	 * <p>
	 * The counterpart of {@link #orderFor(TLStructuredTypePart)} for a value that no attribute
	 * holds: the classifiers of an enumeration and the constants of an enum datatype are offered in
	 * their own order, the instances of a class and the classifiers of an enumeration that is not
	 * {@link TLEnumeration#isOrdered() ordered} sorted by their labels.
	 * </p>
	 *
	 * @param type
	 *        The model type of the value.
	 */
	public static Comparator<?> orderFor(TLType type) {
		if (type instanceof TLClass) {
			return byLabel();
		}
		return type instanceof TLEnumeration enumeration ? classifierOrder(enumeration) : null;
	}

	/**
	 * The order the values of the given attribute are displayed in where the attribute holds several
	 * and is not {@link TLStructuredTypePart#isOrdered() ordered}, or {@code null} to display them as
	 * they are stored.
	 *
	 * <p>
	 * An order the options annotation explicitly states, see {@link Generator#getStatedOrder()}, also
	 * applies to the values. Otherwise the values themselves decide, see {@link #valueOrderFor(TLType)},
	 * which is the order the options are offered in as well, unless the options annotation asks to
	 * keep the order it computes. Nothing is computed for the order, in particular not the options.
	 * </p>
	 *
	 * @param part
	 *        The attribute whose values are displayed.
	 *
	 * @see #orderFor(TLStructuredTypePart)
	 */
	public static Comparator<?> valueOrderFor(TLStructuredTypePart part) {
		Generator generator = AttributeOperations.getOptions(part);
		if (generator != null) {
			Comparator<?> statedOrder = generator.getStatedOrder();
			if (statedOrder != null) {
				return statedOrder;
			}
		}
		if (isObjectType(part.getType())) {
			return new ValueOrder(labelsFor(part));
		}
		// Other values of a primitive type are sorted only as the options they are chosen from.
		Comparator<?> optionOrder = generator == null ? null : orderFor(part);
		return optionOrder != null ? optionOrder : valueOrderFor(part.getType());
	}

	/**
	 * The order several values of the given type are displayed in where their order has no meaning,
	 * or {@code null} to display them as given.
	 *
	 * <p>
	 * Classifiers, objects and the constants of an enum datatype are displayed in their
	 * {@link ValueOrder}: the classifiers and constants in the order of their enumeration, the objects
	 * sorted by their labels. Any other value of a primitive type has no such order.
	 * </p>
	 *
	 * @param type
	 *        The model type of the values.
	 */
	public static Comparator<?> valueOrderFor(TLType type) {
		boolean arranged = isObjectType(type)
			|| type instanceof TLPrimitive primitive && isEnumDatatype(primitive);
		return arranged ? new ValueOrder() : null;
	}

	/**
	 * Whether the values of the given type are objects: classifiers or instances of a class.
	 */
	private static boolean isObjectType(TLType type) {
		return type instanceof TLEnumeration || type instanceof TLClass;
	}

	/**
	 * The order sorting options by the labels they are displayed with.
	 */
	public static Comparator<?> byLabel() {
		return LabelComparator.newCachingInstance(MetaResourceProvider.INSTANCE);
	}

	/**
	 * The order the given {@link OptionOrder} stands for, in the form
	 * {@link FieldSpec#setOptionOrder(Comparator)} takes it: {@link #byLabel()} for
	 * {@link OptionOrder#BY_LABEL}, {@code null} for {@link OptionOrder#AS_GIVEN}.
	 *
	 * @param order
	 *        The configured order.
	 */
	public static Comparator<?> comparator(OptionOrder order) {
		switch (order) {
			case BY_LABEL:
				return byLabel();
			case AS_GIVEN:
				return null;
		}
		throw new IllegalArgumentException("No such option order: " + order);
	}

	/**
	 * The given options without the objects the current user may not discover.
	 *
	 * @see SearchExpression#filterSecurity(Object)
	 */
	public static List<?> readable(List<?> options) {
		return SearchExpression.asList(SearchExpression.filterSecurity(options));
	}

	/**
	 * Whether the given attribute is a reference holding its values as parts of the referencing
	 * object.
	 */
	public static boolean isComposition(TLStructuredTypePart part) {
		return part instanceof TLReference && ((TLReference) part).isComposite();
	}

	private static boolean isEnumDatatype(TLPrimitive primitive) {
		return primitive.getStorageMapping() instanceof JavaEnumMapping;
	}

	private static List<?> enumOptions(TLPrimitive primitive) {
		JavaEnumMapping<?, ?> mapping = (JavaEnumMapping<?, ?>) primitive.getStorageMapping();
		return Arrays.asList(mapping.getConfig().getEnum().getEnumConstants());
	}

	/**
	 * Flattens an {@link OptionModel} into a list.
	 */
	public static List<?> toList(OptionModel<?> model) {
		if (model instanceof ListOptionModel) {
			return new ArrayList<>(((ListOptionModel<?>) model).getBaseModel());
		}
		List<Object> result = new ArrayList<>();
		for (Object option : model) {
			result.add(option);
		}
		return result;
	}

}
