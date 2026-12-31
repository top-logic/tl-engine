/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import java.text.DateFormat;
import java.text.Format;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.FormattedDefault;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.config.constraint.annotation.Constraint;
import com.top_logic.basic.config.constraint.impl.Positive;
import com.top_logic.basic.format.NumberFormats;
import com.top_logic.basic.module.ConfiguredManagedClass;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.module.category.UICategory;
import com.top_logic.basic.time.Days;
import com.top_logic.basic.type.PrimitiveTypeUtil;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.list.FastListElementComparator;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.form.model.utility.MaskedValues;
import com.top_logic.layout.provider.CollectionLabelProvider;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.react.control.form.ReactDatePickerControl;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.select.ReactDropdownSelectControl;
import com.top_logic.layout.react.control.table.CellControlFactory;
import com.top_logic.layout.view.form.AttributeOptions;
import com.top_logic.layout.view.form.DatePickerControlProvider;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.PasswordInputControlProvider;
import com.top_logic.layout.view.form.TLInputControl;
import com.top_logic.layout.view.security.ModelAccessPolicy;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLEnumeration;
import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLPrimitive;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.access.StorageMapping;
import com.top_logic.model.annotate.AnnotationLookup;
import com.top_logic.model.annotate.DynamicVisibility;
import com.top_logic.model.annotate.ModeSelector;
import com.top_logic.model.annotate.ui.MultiLine;
import com.top_logic.model.form.definition.FormVisibility;
import com.top_logic.model.util.TLModelNamingConvention;
import com.top_logic.model.util.TLModelPartRef;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.table.CellContent;
import com.top_logic.table.Column;
import com.top_logic.table.ColumnFilter;
import com.top_logic.table.FilterInput;
import com.top_logic.table.FilterPushdown;
import com.top_logic.table.FilterState;
import com.top_logic.table.MatchCounts;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.table.Option;
import com.top_logic.table.Sort;
import com.top_logic.table.filter.BooleanColumnFilter;
import com.top_logic.table.filter.BoundCodec;
import com.top_logic.table.filter.ComparableColumnFilter;
import com.top_logic.table.filter.OptionsColumnFilter;
import com.top_logic.table.filter.TextColumnFilter;
import com.top_logic.table.impl.DefaultColumn;
import com.top_logic.util.TLCollator;

/**
 * Resolves the {@link ColumnProvider} for a kind of value, turning a datatype into a green-field
 * table {@link Column} (accessor + renderer + comparator + filter).
 *
 * <p>
 * A column is described by a {@link ColumnType} - the model type of its values, whether a cell
 * holds several of them, and where their display annotations come from - and a function reading the
 * cell value from a row. A model attribute is one such description, not the only one, so a column
 * over a computed value gets the same affordances as one over an attribute.
 * </p>
 *
 * <p>
 * Cells display their values through {@link FieldControlService}: a cell shows a value exactly as a
 * view-mode form field does (color swatch, icon, checkbox, selection labels), so forms and tables
 * share a single type-to-display mechanism.
 * </p>
 *
 * <p>
 * Comparator and filter are resolved per value type (mirrors {@link FieldControlService}):
 * </p>
 * <ol>
 * <li>A provider configured in this service for the {@link TLType} of the values
 * (app-extensible).</li>
 * <li>A built-in default derived from the type's structure, offering one or several kinds of
 * filter (see {@link Column#filters() the filters of a column}): enumeration (single- or
 * multi-valued) → its classifiers; {@code INT}/{@code FLOAT} → numeric range, values; {@code DATE} → date range, values (on day
 * basis for a date and a date with time of day); {@code BOOLEAN}/{@code TRISTATE} → boolean;
 * {@code STRING} → text, values; anything else (custom primitives, references, multi-valued or
 * unresolved descriptors) → values, a display-label text filter.</li>
 * </ol>
 *
 * <p>
 * Whether a list of values and a text filter make sense depends on the type of the values, not on
 * how many of them there are: content - a rich text, a script, a text of several lines, a file -
 * is filtered by its text and a list holding only "no value", and a value shown as a graphic - a
 * color, an icon - by the list of its values only, see {@link Config#getContentTypes() the content
 * types} and {@link Config#getGraphicTypes() the graphic types}.
 * </p>
 *
 * <p>
 * A value that is only the recipe of content computed for the object of the row - a macro producing
 * HTML - offers no filter, no sort, no grouping and no search text at all, see
 * {@link Config#getComputedContentTypes() the computed content types}.
 * </p>
 *
 * <p>
 * A list of values offers the values occurring in the rows, see
 * {@link OptionsColumnFilter#occurring(Function, BoundCodec, int) the occurring values filter}, at
 * most {@link Config#getMaxValueOptions()} of them at a time, narrowed down by a search text where
 * the column holds more. Its last option is always "no value", matching the empty cells, whether
 * or not a cell is currently empty - except for a two-valued boolean column, which has no empty
 * cells. A cell holding several values matches if one of them is selected.
 * </p>
 *
 * <p>
 * The built-in default is the only place a type is inspected, and it is fully overridable per type
 * through {@link Config#getProviders()} - so a new datatype plugs in a column affordance without
 * editing this layer.
 * </p>
 *
 * <p>
 * The same classification decides how wide a column starts out, one configured width per kind of
 * value: a truth value is narrow, a date with a time of day wide. A column configuring a width of
 * its own is shown in that width instead.
 * </p>
 */
@Label("Table columns")
@ServiceCategory.Of(UICategory.class)
public class ColumnProviderService extends ConfiguredManagedClass<ColumnProviderService.Config> {

	/** What separates the values a cell holding several of them shows. */
	static final String VALUE_SEPARATOR = ", ";

	/** What separates a number from the unit written after it. */
	static final String UNIT_SEPARATOR = " ";

	/**
	 * Configuration of the {@link ColumnProviderService}.
	 *
	 * <p>
	 * Besides the providers building the columns, the width a column is displayed in is configured
	 * here, one width per kind of value a column shows: a truth value needs far less room than a
	 * text, a date less than a date with a time of day. A column showing a value of that kind
	 * starts out this wide, unless it configures a width of its own.
	 * </p>
	 */
	public interface Config extends ConfiguredManagedClass.Config<ColumnProviderService> {

		/** Property name of {@link #getBooleanWidth()}. */
		String BOOLEAN_WIDTH = "boolean-width";

		/** Property name of {@link #getNumberWidth()}. */
		String NUMBER_WIDTH = "number-width";

		/** Property name of {@link #getDateWidth()}. */
		String DATE_WIDTH = "date-width";

		/** Property name of {@link #getTimeWidth()}. */
		String TIME_WIDTH = "time-width";

		/** Property name of {@link #getDateTimeWidth()}. */
		String DATE_TIME_WIDTH = "date-time-width";

		/** Property name of {@link #getEnumerationWidth()}. */
		String ENUMERATION_WIDTH = "enumeration-width";

		/** Property name of {@link #getStringWidth()}. */
		String STRING_WIDTH = "string-width";

		/** Property name of {@link #getLabelWidth()}. */
		String LABEL_WIDTH = "label-width";

		/** Property name of {@link #getMaxValueOptions()}. */
		String MAX_VALUE_OPTIONS = "max-value-options";

		/** Property name of {@link #getContentTypes()}. */
		String CONTENT_TYPES = "content-types";

		/** Property name of {@link #getGraphicTypes()}. */
		String GRAPHIC_TYPES = "graphic-types";

		/** Property name of {@link #getComputedContentTypes()}. */
		String COMPUTED_CONTENT_TYPES = "computed-content-types";

		/**
		 * Provider mappings keyed by model type reference.
		 */
		@Key(ProviderMapping.TYPE)
		Map<TLModelPartRef, ProviderMapping> getProviders();

		/**
		 * The width in pixels of a column showing a truth value, used when the column configures
		 * none.
		 *
		 * <p>
		 * A truth value is displayed as a check mark, so the header label decides how much room the
		 * column needs.
		 * </p>
		 */
		@Name(BOOLEAN_WIDTH)
		@IntDefault(80)
		@Constraint(Positive.class)
		int getBooleanWidth();

		/**
		 * The width in pixels of a column showing a number, used when the column configures none.
		 */
		@Name(NUMBER_WIDTH)
		@IntDefault(100)
		@Constraint(Positive.class)
		int getNumberWidth();

		/**
		 * The width in pixels of a column showing a date, used when the column configures none.
		 *
		 * @implNote The default shows the longest date of the medium format - {@code May 30, 2030} -
		 *           completely in the field a cell is edited in, beside the button opening the
		 *           calendar. The other two kinds of dates are measured the same way.
		 */
		@Name(DATE_WIDTH)
		@IntDefault(150)
		@Constraint(Positive.class)
		int getDateWidth();

		/**
		 * The width in pixels of a column showing a time of day, used when the column configures
		 * none.
		 */
		@Name(TIME_WIDTH)
		@IntDefault(140)
		@Constraint(Positive.class)
		int getTimeWidth();

		/**
		 * The width in pixels of a column showing a date with a time of day, used when the column
		 * configures none.
		 */
		@Name(DATE_TIME_WIDTH)
		@IntDefault(220)
		@Constraint(Positive.class)
		int getDateTimeWidth();

		/**
		 * The width in pixels of a column showing a classifier of an enumeration, used when the
		 * column configures none.
		 */
		@Name(ENUMERATION_WIDTH)
		@IntDefault(120)
		@Constraint(Positive.class)
		int getEnumerationWidth();

		/**
		 * The width in pixels of a column showing a text, used when the column configures none.
		 */
		@Name(STRING_WIDTH)
		@IntDefault(150)
		@Constraint(Positive.class)
		int getStringWidth();

		/**
		 * The width in pixels of a column showing its values by their display label, used when the
		 * column configures none.
		 *
		 * <p>
		 * The width of every column not covered by one of the other widths: a reference, a
		 * multi-valued attribute, a value of an application-defined datatype, and one whose type
		 * could not be resolved.
		 * </p>
		 */
		@Name(LABEL_WIDTH)
		@IntDefault(150)
		@Constraint(Positive.class)
		int getLabelWidth();

		/**
		 * The maximum number of values a list of values to choose from shows at a time.
		 *
		 * <p>
		 * The list of values of a column holding more distinct values offers a search field: it
		 * shows the values containing the search text, at most this many. A column of classifiers
		 * of an enumeration offers all classifiers, however many there are.
		 * </p>
		 */
		@Name(MAX_VALUE_OPTIONS)
		@IntDefault(15)
		@Constraint(Positive.class)
		int getMaxValueOptions();

		/**
		 * The types whose values are content - a rich text, a script, a structured document -
		 * rather than a choice.
		 *
		 * <p>
		 * Two such values are hardly ever equal, and a list of them shows whole documents, so a
		 * column over them offers no list of its values to choose from: it is filtered by the text
		 * it shows, and by a list holding only "no value" to find the empty cells. The same holds without being listed here for a text written on several lines (a
		 * type or an attribute annotated as multi-line) and for binary data.
		 * </p>
		 */
		@Name(CONTENT_TYPES)
		@com.top_logic.basic.config.annotation.Format(TLModelPartRef.CommaSeparatedTLModelPartRefs.class)
		@FormattedDefault("tl.model.wysiwyg:Html, tl.model.i18n:I18NHtml, tl.model.search:Expr, "
			+ "tl.model.search:Code, tl.model.search:Template, tl.util:JSON")
		List<TLModelPartRef> getContentTypes();

		/**
		 * The types whose values are shown as a graphic rather than as a text, e.g. a color swatch
		 * or an icon.
		 *
		 * <p>
		 * Their text is no more than a technical name the user never sees, so a column over them
		 * offers no text filter: it is filtered by the list of the values occurring in it, shown
		 * as the cells show them.
		 * </p>
		 */
		@Name(GRAPHIC_TYPES)
		@com.top_logic.basic.config.annotation.Format(TLModelPartRef.CommaSeparatedTLModelPartRefs.class)
		@FormattedDefault("tl.util:Color, tl.core:Icon")
		List<TLModelPartRef> getGraphicTypes();

		/**
		 * The types whose values are shown as content computed for the object of the row, e.g. the
		 * HTML a macro produces for its object.
		 *
		 * <p>
		 * The value itself is no more than the recipe of the content - the source of a script - and
		 * the content exists only once it is computed for the row. A column over such a type
		 * therefore offers no filter of its own, is not sortable, does not group the rows, and takes
		 * no part in the free-text search of its table: a search computes no content, the recipe is
		 * not what the user reads, and a group would collect the rows sharing a recipe under that
		 * recipe. A grouping naming such a column, also one stored with the user's settings, has
		 * no effect.
		 * </p>
		 *
		 * <p>
		 * What a column configures explicitly is applied all the same: a value filter or a
		 * scripted filter filters it, and a comparator of its own sorts it. Without one, the
		 * column stays unfiltered and unsortable; it is never searched nor grouped by. A
		 * {@link #getProviders() provider configured} for the type builds the column instead,
		 * deciding all of this itself.
		 * </p>
		 */
		@Name(COMPUTED_CONTENT_TYPES)
		@com.top_logic.basic.config.annotation.Format(TLModelPartRef.CommaSeparatedTLModelPartRefs.class)
		@FormattedDefault("tl.model.search:Macro, tl.model.search:Report")
		List<TLModelPartRef> getComputedContentTypes();

	}

	/**
	 * A single type-to-{@link ColumnProvider} mapping.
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
		 * The provider used for values of this type.
		 */
		@Mandatory
		PolymorphicConfiguration<? extends ColumnProvider> getImpl();

	}

	private final InstantiationContext _context;

	private Map<String, ColumnProvider> _providerByQualifiedType;

	private Set<String> _contentTypes;

	private Set<String> _graphicTypes;

	private Set<String> _computedContentTypes;

	/**
	 * Creates a {@link ColumnProviderService} from configuration.
	 */
	@CalledByReflection
	public ColumnProviderService(InstantiationContext context, Config config) {
		super(context, config);
		_context = context;
	}

	@Override
	protected void startUp() {
		super.startUp();
		_providerByQualifiedType = new HashMap<>();
		_contentTypes = qualifiedNames(getConfig().getContentTypes());
		_graphicTypes = qualifiedNames(getConfig().getGraphicTypes());
		_computedContentTypes = qualifiedNames(getConfig().getComputedContentTypes());
		for (ProviderMapping mapping : getConfig().getProviders().values()) {
			TLModelPartRef typeRef = mapping.getType();
			if (typeRef != null) {
				TLType type = typeRef.resolveType();
				if (type != null) {
					_providerByQualifiedType.put(TLModelUtil.qualifiedName(type), _context.getInstance(mapping.getImpl()));
				}
			}
		}
	}

	private static Set<String> qualifiedNames(List<TLModelPartRef> types) {
		Set<String> result = new HashSet<>();
		for (TLModelPartRef type : types) {
			result.add(type.qualifiedName());
		}
		return result;
	}

	/**
	 * Builds the column showing the described values, using a configured provider for their type if
	 * any, otherwise the built-in type-derived default.
	 *
	 * @param name
	 *        The column name, which for a column over a model attribute is the attribute name.
	 * @param type
	 *        What the column's values are, see {@link ColumnType}.
	 * @param label
	 *        The resolved column header label.
	 * @param value
	 *        Reads the cell value from a row.
	 */
	public Column<Object, ?> createColumn(String name, ResKey label, ColumnType type, Function<Object, Object> value) {
		return createColumn(name, label, type, value, displayText(type));
	}

	/**
	 * Builds the column showing the described values, as
	 * {@link #createColumn(String, ResKey, ColumnType, Function)} does, a {@link #isLabelColumn(ColumnType)
	 * label column} sorting and text-filtering its values by the given text.
	 *
	 * @param name
	 *        The column name, which for a column over a model attribute is the attribute name.
	 * @param type
	 *        What the column's values are, see {@link ColumnType}.
	 * @param label
	 *        The resolved column header label.
	 * @param value
	 *        Reads the cell value from a row.
	 * @param text
	 *        The text a value of a label column is sorted and filtered by, e.g. the label a display
	 *        of the column shows it with, see {@link ColumnSetup#text()}. It is given every cell
	 *        value, also {@code null} and the {@link #UNREADABLE} marker. A column whose values are
	 *        sorted and filtered by their type ignores it.
	 */
	public Column<Object, ?> createColumn(String name, ResKey label, ColumnType type, Function<Object, Object> value,
			Function<Object, String> text) {
		return createColumn(name, label, type, value, text, ValueMismatches.of(type));
	}

	/**
	 * Builds the column showing the described values, as
	 * {@link #createColumn(String, ResKey, ColumnType, Function, Function)} does, for a declaration.
	 *
	 * @param mismatches
	 *        Reports a value that does not fit the type of the column, see
	 *        {@link ColumnSetup#mismatches()}.
	 */
	public Column<Object, ?> createColumn(String name, ResKey label, ColumnType type, Function<Object, Object> value,
			Function<Object, String> text, ValueMismatches mismatches) {
		ColumnProvider mapped = mappedProvider(type);
		if (mapped != null) {
			// A provider of its own knows nothing of unreadable cells: it is given the readable
			// values only, and the unreadable cells are shown by the placeholder around it.
			Function<Object, Object> readable = row -> {
				Object cellValue = value.apply(row);
				return isUnreadable(cellValue) ? null : cellValue;
			};
			return new UnreadableAwareColumn<>(mapped.createColumn(name, label, type, readable), value);
		}
		if (isComputedContent(type)) {
			// The content exists only once computed for a row: nothing to filter, sort or search by.
			return new ComputedContentColumn<>(
				displayColumn(name, label, type, defaultWidth(type), value, mismatches).build());
		}
		return defaultColumn(name, label, type, value, text, mismatches);
	}

	/**
	 * Whether the cells of a column over the described values show content computed for the
	 * object of the row, see {@link Config#getComputedContentTypes()}.
	 *
	 * <p>
	 * Such a column offers no filter derived from its type, is not sortable, does not group the
	 * rows, and takes no part in the free-text search: it is a {@link ComputedContentColumn}.
	 * </p>
	 *
	 * @param type
	 *        What the column's values are, see {@link ColumnType}.
	 */
	public boolean isComputedContent(ColumnType type) {
		TLType valueType = type.type();
		return valueType != null && _computedContentTypes.contains(TLModelUtil.qualifiedName(valueType));
	}

	/**
	 * Whether a column over the described values is a label column: one that sorts and
	 * text-filters its values by the text they are shown as, since nothing more is known about
	 * them - objects, values of no known type, several values in one cell, and options labelled by
	 * labels of their own.
	 *
	 * <p>
	 * A column over values of a type this service has a {@link Config#getProviders() provider}
	 * for, and a column over typed values - numbers, points in time, truth values, texts,
	 * classifiers - is no label column: it sorts and filters its values by their type.
	 * </p>
	 *
	 * @param type
	 *        What the column's values are, see {@link ColumnType}.
	 */
	public boolean isLabelColumn(ColumnType type) {
		if (mappedProvider(type) != null) {
			return false;
		}
		return AttributeOptions.labelsFor(type.part()) != null || columnKind(type) == ColumnKind.LABEL;
	}

	/**
	 * The provider configured for the type of the described values, {@code null} for none.
	 */
	private ColumnProvider mappedProvider(ColumnType type) {
		TLType valueType = type.type();
		if (valueType == null) {
			return null;
		}
		return _providerByQualifiedType.get(TLModelUtil.qualifiedName(valueType));
	}

	/**
	 * Builds a column whose filter is an application-defined override matching against the cell's
	 * display text, used when a {@code <column>} configures its own filter. The cell display and
	 * the text-based sort are the same as in
	 * {@link #createColumn(String, ResKey, ColumnType, Function)}; only the filter differs.
	 */
	public Column<Object, ?> createColumn(String name, ResKey label, ColumnType type, Function<Object, Object> value,
			ColumnFilter<String> customFilter) {
		return createColumn(name, label, type, value, customFilter, displayText(type));
	}

	/**
	 * Builds a column whose filter is an application-defined override matching against the given
	 * text of a cell value, as {@link #createColumn(String, ResKey, ColumnType, Function, ColumnFilter)}
	 * does, sorting by that text.
	 *
	 * @param text
	 *        The text a value is sorted and filtered by, see {@link ColumnSetup#text()}. It is given
	 *        every cell value, also {@code null} and the {@link #UNREADABLE} marker.
	 */
	public Column<Object, ?> createColumn(String name, ResKey label, ColumnType type, Function<Object, Object> value,
			ColumnFilter<String> customFilter, Function<Object, String> text) {
		return createColumn(name, label, type, value, customFilter, text, ValueMismatches.of(type));
	}

	/**
	 * Builds a column with an application-defined filter, as
	 * {@link #createColumn(String, ResKey, ColumnType, Function, ColumnFilter, Function)} does, for a
	 * declaration.
	 *
	 * @param mismatches
	 *        Reports a value that the type of the column does not display, see
	 *        {@link ColumnSetup#mismatches()}.
	 */
	public Column<Object, ?> createColumn(String name, ResKey label, ColumnType type, Function<Object, Object> value,
			ColumnFilter<String> customFilter, Function<Object, String> text, ValueMismatches mismatches) {
		if (isComputedContent(type)) {
			// The configured filter applies, but there is no text to sort or search by.
			return new ComputedContentColumn<>(displayColumn(name, label, type, defaultWidth(type), value, mismatches)
				.filter(byText(customFilter, text))
				.build());
		}
		return valueColumn(name, label, type, defaultWidth(type), value, mismatches)
			.sort(cellSort(() -> Comparator.comparing(text, TLCollator.newCachingInstance())))
			.filter(byText(customFilter, text))
			.build();
	}

	/**
	 * Adapts a filter over the cell's display text to a column holding raw values: the predicate and
	 * facet keys see the text the cell shows, everything else delegates unchanged.
	 *
	 * <p>
	 * A declared criterion value is passed on untouched: which value shapes a filter accepts is
	 * part of its own contract, and a facet key or an option value is not a display text.
	 * </p>
	 *
	 * @param text
	 *        The text a value is shown as, see {@link #displayText(ColumnType)}.
	 */
	private static ColumnFilter<Object> byText(ColumnFilter<String> filter, Function<Object, String> text) {
		return new ColumnFilter<>() {
			@Override
			public FilterInput input() {
				return filter.input();
			}

			@Override
			public Predicate<Object> predicate(FilterState state) {
				Predicate<String> inner = filter.predicate(state);
				return value -> inner.test(text.apply(value));
			}

			@Override
			public Optional<FilterPushdown> pushdown(FilterState state) {
				return filter.pushdown(state);
			}

			@Override
			public boolean countsMatches() {
				return filter.countsMatches();
			}

			@Override
			public boolean offered(MatchCounts counts) {
				return filter.offered(counts);
			}

			@Override
			public String kind() {
				return filter.kind();
			}

			@Override
			public ResKey kindLabel() {
				return filter.kindLabel();
			}

			@Override
			public Object toJson(FilterState state) {
				return filter.toJson(state);
			}

			@Override
			public FilterState fromJson(Object json) {
				return filter.fromJson(json);
			}

			@Override
			public FilterState stateFor(Object value) {
				return filter.stateFor(value);
			}

			@Override
			public Collection<Object> facetKeys(Object value) {
				return filter.facetKeys(text.apply(value));
			}
		};
	}

	/**
	 * The built-in column whose filter and comparator are derived from the type of its values,
	 * shown in the width configured for that kind of value. A {@link #isLabelColumn(ColumnType)
	 * label column} sorts and text-filters by the given text of its values.
	 */
	private Column<Object, ?> defaultColumn(String name, ResKey label, ColumnType type,
			Function<Object, Object> value, Function<Object, String> text, ValueMismatches mismatches) {
		int width = defaultWidth(type);
		int maxValues = getConfig().getMaxValueOptions();
		LabelFilters labelFilters = labelFilters(type);
		if (AttributeOptions.labelsFor(type.part()) != null) {
			// Options displayed by labels of their own are sorted and searched by these labels,
			// not by the values the labels stand for.
			return labelColumn(name, label, type, width, value, text, maxValues, labelFilters, mismatches);
		}
		if (type.multiple() && type.type() instanceof TLEnumeration enumeration) {
			return multipleOptionsColumn(name, label, type, width, value, text, enumeration, mismatches);
		}
		switch (columnKind(type)) {
			case BOOLEAN:
				// A two-valued boolean has no empty cells, so the filter offers just the two value
				// options.
				return booleanColumn(name, label, type, width, value, false, mismatches);
			case TRISTATE:
				return booleanColumn(name, label, type, width, value, true, mismatches);
			case NUMBER: {
				// A bound is typed the way the column writes its values, so a German user enters a
				// decimal fraction with a comma.
				Format numberFormat = numberFormat(type);
				BoundCodec<Number> codec = BoundCodec.numbers(numberFormat);
				return typedColumn(name, label, type, width, value, mismatches, Number.class,
					() -> Comparator.comparingDouble(Number::doubleValue),
					List.of(
						comparableFilter(Comparator.comparingDouble(Number::doubleValue), codec),
						OptionsColumnFilter.<Number, Number> occurring(
							number -> number instanceof Number ? List.of(NumberFormats.normalize(numberFormat, number))
								: List.of(),
							codec, maxValues)));
			}
			case DATE: {
				// A bound is typed the way the column writes its values: in the annotated format
				// of the attribute, or the default one for the part of a point in time it holds.
				ReactDatePickerControl.Kind temporalKind = temporalKind(type);
				BoundCodec<Date> codec = BoundCodec.dates(dateInputFormats(type), temporalKind.parsePatterns());
				return typedColumn(name, label, type, width, value, mismatches, Date.class,
					() -> Comparator.<Date> naturalOrder(),
					List.of(
						comparableFilter(Comparator.<Date> naturalOrder(), codec),
						dateValuesFilter(temporalKind, dateFormat(type), codec, maxValues)));
			}
			case STRING: {
				List<ColumnFilter<String>> filters = new ArrayList<>(2);
				if (labelFilters.text()) {
					filters.add(stringFilter());
				}
				if (labelFilters.values()) {
					filters.add(OptionsColumnFilter.<String, String> occurring(
						string -> string instanceof String && !string.isEmpty() ? List.of(string) : List.of(),
						BoundCodec.text(Function.identity()), maxValues));
				}
				if (labelFilters.noValue()) {
					filters.add(noValueFilter(string -> string instanceof String shown ? shown : null));
				}
				return typedColumn(name, label, type, width, value, mismatches, String.class,
					TLCollator::newCachingInstance, filters);
			}
			case ENUMERATION:
				return optionsColumn(name, label, type, width, value, (TLEnumeration) type.type(), mismatches);
			default:
				return labelColumn(name, label, type, width, value, text, maxValues, labelFilters, mismatches);
		}
	}

	/**
	 * Which of the filters of a column over values known by their label or text the column offers:
	 * the list of the values occurring in it, the text filter, or both - or instead of the list of
	 * its values a list holding only "no value".
	 *
	 * @param values
	 *        Whether the column offers the list of its values.
	 * @param text
	 *        Whether the column offers the text filter.
	 * @param noValue
	 *        Whether the column offers a list holding only "no value", see
	 *        {@link ColumnProviderService#noValueFilter(Function)}.
	 */
	private record LabelFilters(boolean values, boolean text, boolean noValue) {
		// Pure value type.
	}

	/**
	 * The filters a column over values known by their label or text offers, by the type of its
	 * values.
	 *
	 * <p>
	 * A value that is content rather than a choice - a type listed in
	 * {@link Config#getContentTypes() the content types}, a text written on several lines, binary
	 * data - is filtered by text, and by a list holding only "no value". A value shown as a graphic - a type listed in
	 * {@link Config#getGraphicTypes() the graphic types} - is filtered by the list of its values
	 * only. Every other value offers both.
	 * </p>
	 *
	 * <p>
	 * A secret - a value entered in a password field - offers no filter at all: a list of values
	 * would name or at least compare the secrets, a text would let a user probe them.
	 * </p>
	 */
	private LabelFilters labelFilters(ColumnType type) {
		if (isSecret(type)) {
			return new LabelFilters(false, false, false);
		}
		TLType valueType = type.type();
		if (valueType == null) {
			return new LabelFilters(true, true, false);
		}
		String qualifiedName = TLModelUtil.qualifiedName(valueType);
		if (_graphicTypes.contains(qualifiedName)) {
			return new LabelFilters(true, false, false);
		}
		boolean content = _contentTypes.contains(qualifiedName) || isMultiLine(type)
			|| valueType instanceof TLPrimitive primitive && primitive.getKind() == TLPrimitive.Kind.BINARY;
		return new LabelFilters(!content, true, content);
	}

	/**
	 * Whether the described values are secrets: values entered in a password field, which a cell
	 * shows masked.
	 */
	static boolean isSecret(ColumnType type) {
		AnnotationLookup annotations = type.annotations();
		TLInputControl control = annotations == null ? null : annotations.getAnnotation(TLInputControl.class);
		if (control == null || control.getImpl() == null) {
			return false;
		}
		Class<?> impl = control.getImpl().getImplementationClass();
		return impl != null && PasswordInputControlProvider.class.isAssignableFrom(impl);
	}

	/**
	 * Whether the described values are texts written on several lines.
	 */
	private static boolean isMultiLine(ColumnType type) {
		AnnotationLookup annotations = type.annotations();
		MultiLine multiLine = annotations == null ? null : annotations.getAnnotation(MultiLine.class);
		return multiLine != null && multiLine.getValue();
	}

	/**
	 * The filter offering the points in time occurring in a column: the days they fall on, or the
	 * exact times of a column showing a time of day only.
	 *
	 * <p>
	 * The day of a value is the one read in the column, i.e. in the time zone of its format. It is
	 * written as a day of its own, midnight in the system time zone.
	 * </p>
	 *
	 * @param displayFormat
	 *        The format the column shows its values in.
	 */
	private static OptionsColumnFilter<Date> dateValuesFilter(ReactDatePickerControl.Kind temporalKind,
			DateFormat displayFormat, BoundCodec<Date> codec, int maxValues) {
		if (temporalKind == ReactDatePickerControl.Kind.TIME) {
			return OptionsColumnFilter.<Date, Date> occurring(
				date -> date instanceof Date ? List.of(new Date(date.getTime())) : List.of(), codec, maxValues);
		}
		// A day is written as a date, whatever part of a point in time the column shows.
		ReactDatePickerControl.Kind day = ReactDatePickerControl.Kind.DATE;
		BoundCodec<Date> dayCodec = temporalKind == day ? codec
			: BoundCodec.dates(List.of(day.displayFormat()), day.parsePatterns());
		return OptionsColumnFilter.<Date, Date> occurring(
			date -> date instanceof Date ? List.of(Days.toDay(date, displayFormat.getTimeZone())) : List.of(),
			dayCodec, maxValues);
	}

	/**
	 * The format one of the column's values is written in, or {@code null} if it holds no numbers.
	 */
	private static Format numberFormat(ColumnType type) {
		return FieldControlService.numberFormat(type.annotations(), type.type());
	}

	/**
	 * The format one of the column's points in time is written in, or {@code null} if it holds no
	 * points in time.
	 */
	private static DateFormat dateFormat(ColumnType type) {
		return FieldControlService.dateFormat(type.annotations(), type.type());
	}

	/**
	 * The formats a bound of the column's filter may be typed in, see
	 * {@link FieldControlService#dateInputFormats(AnnotationLookup, TLType)}.
	 */
	private static List<DateFormat> dateInputFormats(ColumnType type) {
		return FieldControlService.dateInputFormats(type.annotations(), type.type());
	}

	/**
	 * Which part of a point in time the column holds.
	 */
	private static ReactDatePickerControl.Kind temporalKind(ColumnType type) {
		return DatePickerControlProvider.kind(type.annotations(), type.type());
	}

	/**
	 * The kind of column a value is shown in, the one classification of its type: it decides both
	 * the column's filter and comparator and the width it is displayed in.
	 */
	private enum ColumnKind {

		/** A truth value that is either true or false. */
		BOOLEAN,

		/** A truth value that also has a no-value state. */
		TRISTATE,

		/** A whole or a fractional number. */
		NUMBER,

		/** A point in time: a date, a time of day, or a date with a time of day. */
		DATE,

		/** A text. */
		STRING,

		/** A classifier of an enumeration. */
		ENUMERATION,

		/** Everything shown by the display label of its values. */
		LABEL,

	}

	/**
	 * Whether the described values are numbers, whole or fractional, so that a column showing them
	 * aligns them at their end.
	 *
	 * @param columnType
	 *        What the column's values are, see {@link ColumnType}.
	 */
	static boolean isNumeric(ColumnType columnType) {
		return columnKind(columnType) == ColumnKind.NUMBER;
	}

	/**
	 * Which kind of column the described values are shown in.
	 *
	 * @param columnType
	 *        What the column's values are, see {@link ColumnType}.
	 */
	private static ColumnKind columnKind(ColumnType columnType) {
		if (columnType.multiple()) {
			return ColumnKind.LABEL;
		}
		TLType type = columnType.type();
		if (type instanceof TLEnumeration) {
			return ColumnKind.ENUMERATION;
		}
		if (type instanceof TLPrimitive primitive) {
			// The kind describes the storage format; the values seen here are application
			// values, whose type is defined by the storage mapping. A datatype whose mapping
			// translates to a different application type (e.g. I18NString: stored as string,
			// application value ResKey) gets the label-based fallback column instead. A mapping
			// may declare its application type as a primitive (e.g.
			// com.top_logic.element.meta.kbbased.storage.mappings.BooleanMapping: boolean), while
			// the values passing through a column are always boxed - so compare against the
			// wrapper type.
			Class<?> applicationType =
				PrimitiveTypeUtil.asNonPrimitive(primitive.getStorageMapping().getApplicationType());
			switch (primitive.getKind()) {
				case BOOLEAN:
					if (Boolean.class.isAssignableFrom(applicationType)) {
						return ColumnKind.BOOLEAN;
					}
					break;
				case TRISTATE:
					if (Boolean.class.isAssignableFrom(applicationType)) {
						return ColumnKind.TRISTATE;
					}
					break;
				case INT:
				case FLOAT:
					if (Number.class.isAssignableFrom(applicationType)) {
						return ColumnKind.NUMBER;
					}
					break;
				case DATE:
					if (Date.class.isAssignableFrom(applicationType)) {
						return ColumnKind.DATE;
					}
					break;
				case STRING:
					if (String.class.isAssignableFrom(applicationType)) {
						return ColumnKind.STRING;
					}
					break;
				default:
					break;
			}
		}
		return ColumnKind.LABEL;
	}

	/**
	 * The width in pixels a column over the described values is displayed in, as configured for the
	 * kind of column those values are shown in.
	 *
	 * <p>
	 * The width of a point in time depends on how much of it is shown: a time of day is narrower
	 * than a date, a date with a time of day wider than both.
	 * </p>
	 *
	 * <p>
	 * This is the one place a kind of value maps to a width, so a {@link ColumnBinding} building a
	 * column of its own asks here for the width that column would have been given.
	 * </p>
	 *
	 * @param type
	 *        What the column's values are, see {@link ColumnType}.
	 */
	public int defaultWidth(ColumnType type) {
		Config config = getConfig();
		switch (columnKind(type)) {
			case BOOLEAN:
			case TRISTATE:
				return config.getBooleanWidth();
			case NUMBER:
				return config.getNumberWidth();
			case DATE:
				switch (temporalKind(type)) {
					case TIME:
						return config.getTimeWidth();
					case DATE_TIME:
						return config.getDateTimeWidth();
					default:
						return config.getDateWidth();
				}
			case STRING:
				return config.getStringWidth();
			case ENUMERATION:
				return config.getEnumerationWidth();
			default:
				return config.getLabelWidth();
		}
	}

	/**
	 * A column over boolean values, filtered by the value options labelled exactly as the column
	 * renders them.
	 *
	 * @param nullable
	 *        Whether the values have a no-value state (a tri-state boolean).
	 */
	private static Column<Object, Object> booleanColumn(String name, ResKey label, ColumnType type, int width,
			Function<Object, Object> value, boolean nullable, ValueMismatches mismatches) {
		return typedColumn(name, label, type, width, value, mismatches, Boolean.class,
			() -> Comparator.<Boolean> naturalOrder(),
			booleanFilter(ResKey.text(label(Boolean.TRUE)), ResKey.text(label(Boolean.FALSE)), nullable));
	}

	/*
	 * The filters of the built-in columns. Each excludes the {@link #UNREADABLE} marker before its
	 * own criterion sees a value: an unreadable cell matches no criterion on a value and offers no
	 * facet, so a filter tells nothing about the value it stands for. They stay instances of the
	 * filter they extend, whose kind decides the editor a user enters the criterion in.
	 *
	 * Facets are counted by a filter reporting countsMatches() only. A filter over a fixed value
	 * type (Boolean, String) does not override facetKeys(): the bridge method of such an override
	 * would cast the marker to the value type.
	 */

	private static BooleanColumnFilter booleanFilter(ResKey trueLabel, ResKey falseLabel, boolean nullable) {
		return new BooleanColumnFilter(trueLabel, falseLabel, nullable) {
			@Override
			public Predicate<Boolean> predicate(FilterState state) {
				return excludingUnreadable(super.predicate(state));
			}

			@Override
			public FilterState stateFor(Object value) {
				return isUnreadable(value) ? null : super.stateFor(value);
			}
		};
	}

	private static <V> ComparableColumnFilter<V> comparableFilter(Comparator<? super V> comparator,
			BoundCodec<V> codec) {
		return new ComparableColumnFilter<>(comparator, codec) {
			@Override
			public Predicate<V> predicate(FilterState state) {
				return excludingUnreadable(super.predicate(state));
			}

			@Override
			public FilterState stateFor(Object value) {
				return isUnreadable(value) ? null : super.stateFor(value);
			}

			@Override
			public Collection<Object> facetKeys(V value) {
				return isUnreadable(value) ? List.of() : super.facetKeys(value);
			}
		};
	}

	private static TextColumnFilter<String> stringFilter() {
		return new TextColumnFilter<>(Function.identity()) {
			@Override
			public Predicate<String> predicate(FilterState state) {
				return excludingUnreadable(super.predicate(state));
			}

			@Override
			public FilterState stateFor(Object value) {
				return isUnreadable(value) ? null : super.stateFor(value);
			}
		};
	}

	/**
	 * The list of values of a column whose values are content rather than a choice: it offers no
	 * value of the column, only {@link Option#NO_VALUE "no value"}, matching the empty cells.
	 *
	 * <p>
	 * A cell is empty if it shows no text: besides a cell holding nothing, a document without
	 * visible text, e.g. a rich text whose markup encloses nothing but white space.
	 * </p>
	 *
	 * @param text
	 *        The text a cell value is shown as.
	 */
	private static <V> OptionsColumnFilter<V> noValueFilter(Function<Object, String> text) {
		return optionsFilter(List.of(), value -> {
			String shown = text.apply(value);
			return shown == null || shown.isBlank();
		});
	}

	private static <V> OptionsColumnFilter<V> optionsFilter(List<Option> options) {
		return optionsFilter(options, value -> false);
	}

	/**
	 * The {@link OptionsColumnFilter} over the given fixed options of a built-in column.
	 *
	 * @param noValue
	 *        Whether a cell value that is not {@link OptionsColumnFilter#isNoValue(Object) empty} as
	 *        such also stands for {@link Option#NO_VALUE no value}.
	 */
	private static <V> OptionsColumnFilter<V> optionsFilter(List<Option> options, Predicate<Object> noValue) {
		return new OptionsColumnFilter<>(options) {
			@Override
			public Collection<?> keys(V value) {
				if (!isUnreadable(value) && noValue.test(value)) {
					return List.of(Option.NO_VALUE);
				}
				return super.keys(value);
			}

			@Override
			public Predicate<V> predicate(FilterState state) {
				return excludingUnreadable(super.predicate(state));
			}

			@Override
			public FilterState stateFor(Object value) {
				return isUnreadable(value) ? null : super.stateFor(value);
			}

			@Override
			public Collection<Object> facetKeys(V value) {
				return isUnreadable(value) ? List.of() : super.facetKeys(value);
			}
		};
	}

	/**
	 * The given predicate over cell values, rejecting the {@link #UNREADABLE} marker before the
	 * predicate sees it.
	 */
	private static <V> Predicate<V> excludingUnreadable(Predicate<V> predicate) {
		return value -> !isUnreadable(value) && predicate.test(value);
	}

	/**
	 * A column reading a typed value, with a value comparator and a matching column filter. A value
	 * that is not an instance of the expected type (a data / model-kind mismatch) yields
	 * {@code null} rather than a {@link ClassCastException}, so one stray cell cannot break the
	 * whole table render, and is reported to the given {@link ValueMismatches}.
	 *
	 * <p>
	 * An {@link #UNREADABLE} cell keeps its marker, so that it is shown by the placeholder rather
	 * than as an empty value; the comparator never sees it, see {@link #cellSort(Supplier)},
	 * and the filter must exclude it before its own criterion, as the filters of the built-in
	 * columns do.
	 * </p>
	 *
	 * @param comparator
	 *        Creates the comparator of the values for a sort, see {@link #cellSort(Supplier)}.
	 */
	private static <V> Column<Object, Object> typedColumn(String name, ResKey label, ColumnType type, int width,
			Function<Object, Object> value, ValueMismatches mismatches, Class<V> valueType,
			Supplier<? extends Comparator<? super V>> comparator,
			ColumnFilter<V> filter) {
		return typedColumn(name, label, type, width, value, mismatches, valueType, comparator, List.of(filter));
	}

	/**
	 * A column reading a typed value, as {@link #typedColumn(String, ResKey, ColumnType, int,
	 * Function, ValueMismatches, Class, Supplier, ColumnFilter)} does, offering the given kinds of filter.
	 */
	private static <V> Column<Object, Object> typedColumn(String name, ResKey label, ColumnType type, int width,
			Function<Object, Object> value, ValueMismatches mismatches, Class<V> valueType,
			Supplier<? extends Comparator<? super V>> comparator,
			List<? extends ColumnFilter<? extends V>> filters) {
		@SuppressWarnings("unchecked")
		List<ColumnFilter<Object>> markerAware = (List<ColumnFilter<Object>>) (List<?>) filters;
		return valueColumn(name, label, type, width,
			row -> typedValue(name, type, value.apply(row), valueType, mismatches), mismatches)
			.sort(cellSort(comparator))
			.filters(markerAware)
			.build();
	}

	private static Object typedValue(String column, ColumnType type, Object value, Class<?> valueType,
			ValueMismatches mismatches) {
		if (isMismatch(valueType, value)) {
			mismatches.report(column, type, value);
			return null;
		}
		return isNoValue(value) ? null : value;
	}

	/**
	 * Whether a cell of a column of the given type is empty if its value is not of that type: the
	 * column holds a single truth value, number, point in time or text per cell.
	 *
	 * <p>
	 * A column over objects, classifiers or several values shows every value, and a column built by
	 * a {@link Config#getProviders() configured provider} decides itself what it shows.
	 * </p>
	 */
	boolean isTyped(ColumnType type) {
		return valueClass(type) != null;
	}

	/**
	 * Whether the given cell value does not fit the type of its column: a value of another class
	 * than the {@link #isTyped(ColumnType) type} demands.
	 *
	 * <p>
	 * {@link #isNoValue(Object) No value} fits every type, and so does the {@link #UNREADABLE}
	 * marker.
	 * </p>
	 */
	boolean isMismatch(ColumnType type, Object value) {
		Class<?> valueClass = valueClass(type);
		return valueClass != null && isMismatch(valueClass, value);
	}

	private static boolean isMismatch(Class<?> valueClass, Object value) {
		return !isNoValue(value) && !isUnreadable(value) && !valueClass.isInstance(value);
	}

	/**
	 * Reports each value it is given that is displayed by the given type, but is not of that type.
	 *
	 * <p>
	 * For a value that is displayed without having been read through a typed column: the value of a
	 * column with an application-defined filter, the aggregate of a group, the value of an edited
	 * cell. A text is displayed whatever its class is, so a value
	 * of a text type is not reported.
	 * </p>
	 *
	 * @param column
	 *        The name of the column displaying the values.
	 */
	static Consumer<Object> displayCheck(String column, ColumnType type, ValueMismatches mismatches) {
		Class<?> valueClass = getInstance().valueClass(type);
		if (valueClass == null || valueClass == String.class) {
			return value -> {
				// Every value is displayed.
			};
		}
		return value -> {
			if (isMismatch(valueClass, value)) {
				mismatches.report(column, type, value);
			}
		};
	}

	/**
	 * The class each of the values of a {@link #isTyped(ColumnType) typed} column is an instance of,
	 * {@code null} for any other column.
	 */
	private Class<?> valueClass(ColumnType type) {
		if (mappedProvider(type) != null || AttributeOptions.labelsFor(type.part()) != null) {
			return null;
		}
		switch (columnKind(type)) {
			case BOOLEAN:
			case TRISTATE:
				return Boolean.class;
			case NUMBER:
				return Number.class;
			case DATE:
				return Date.class;
			case STRING:
				return String.class;
			default:
				return null;
		}
	}

	/**
	 * Whether the given cell value shows nothing: no value at all, or an empty collection of a
	 * column over several values.
	 */
	public static boolean isNoValue(Object value) {
		return value == null || value instanceof Collection<?> collection && collection.isEmpty();
	}

	/**
	 * The sort capability of a column ordering its cell values by the given comparator, see
	 * {@link #cellSort(Supplier, Predicate)}.
	 */
	public static Sort<Object> cellSort(Supplier<? extends Comparator<?>> comparator) {
		return cellSort(comparator, value -> false);
	}

	/**
	 * The sort capability of a column ordering its cell values by the given comparator, with the
	 * cells holding no ordinary value {@link Sort#isTrailing(Object) trailing} in both directions:
	 * the {@link #UNREADABLE} marker and, after it, a cell {@link #isNoValue(Object) showing
	 * nothing}, see {@link #cellOrder(Comparator, Predicate)}.
	 *
	 * @param comparator
	 *        Creates the comparator of the column's values, which never receives a trailing value.
	 *        It is created per sort, so that a comparator depending on the user sorting the table
	 *        (e.g. comparing labels in the user's locale) follows that user.
	 * @param noValue
	 *        Whether a cell value that is not {@link #isNoValue(Object) empty} as such also stands
	 *        for no value of the column, e.g. a value of an unexpected type.
	 */
	public static Sort<Object> cellSort(Supplier<? extends Comparator<?>> comparator, Predicate<Object> noValue) {
		return new Sort<>() {
			@Override
			public Comparator<Object> comparator() {
				return cellOrder(comparator.get(), noValue);
			}

			@Override
			public boolean isTrailing(Object value) {
				return rank(value, noValue) != RANK_VALUE;
			}
		};
	}

	/**
	 * The given comparator of cell values, extended to the cells holding no ordinary value, see
	 * {@link #cellOrder(Comparator, Predicate)}.
	 */
	public static Comparator<Object> cellOrder(Comparator<?> comparator) {
		return cellOrder(comparator, value -> false);
	}

	/**
	 * The given comparator of cell values, extended to the cells holding no ordinary value: an
	 * {@link #UNREADABLE} cell sorts after every value, as a masked element sorts at a fixed
	 * position - its place must not depend on the value it stands for - and a cell
	 * {@link #isNoValue(Object) showing nothing} after that.
	 *
	 * <p>
	 * As the {@link Sort#comparator()} of a column, the result establishes the ascending order;
	 * the {@link #cellSort(Supplier, Predicate) sort} built from it marks the cells holding no
	 * ordinary value {@link Sort#isTrailing(Object) trailing}, so that they keep this place in a
	 * descending order as well.
	 * </p>
	 *
	 * @param comparator
	 *        The comparator of the column's values, which never receives the marker or a value
	 *        showing nothing.
	 * @param noValue
	 *        See {@link #cellSort(Supplier, Predicate)}.
	 */
	@SuppressWarnings("unchecked")
	private static Comparator<Object> cellOrder(Comparator<?> comparator, Predicate<Object> noValue) {
		Comparator<Object> values = (Comparator<Object>) comparator;
		return (left, right) -> {
			int leftRank = rank(left, noValue);
			int rightRank = rank(right, noValue);
			if (leftRank != RANK_VALUE || rightRank != RANK_VALUE) {
				return Integer.compare(leftRank, rightRank);
			}
			return values.compare(left, right);
		};
	}

	/** The {@link #rank(Object, Predicate) rank} of an ordinary value. */
	private static final int RANK_VALUE = 0;

	/** The {@link #rank(Object, Predicate) rank} of the {@link #UNREADABLE} marker. */
	private static final int RANK_UNREADABLE = 1;

	/** The {@link #rank(Object, Predicate) rank} of a cell showing nothing. */
	private static final int RANK_NO_VALUE = 2;

	/**
	 * The position of the given cell value in the order of the kinds of cell values, see
	 * {@link #cellOrder(Comparator, Predicate)}.
	 */
	private static int rank(Object value, Predicate<Object> noValue) {
		if (isUnreadable(value)) {
			return RANK_UNREADABLE;
		}
		if (isNoValue(value) || noValue.test(value)) {
			return RANK_NO_VALUE;
		}
		return RANK_VALUE;
	}

	/**
	 * A column over classifiers of an enumeration: an options filter offering the enumeration's
	 * classifiers in their declaration order, sorted in the enumeration's order - the declaration
	 * order of its classifiers, or their display labels for an enumeration that is not
	 * {@link TLEnumeration#isOrdered() ordered}.
	 *
	 * @implNote The comparator is created per sort, so that labels are compared in the locale of
	 *           the user sorting the table. A value that is no classifier sorts as an empty one, after
	 *           every classifier in both directions.
	 */
	private static Column<Object, Object> optionsColumn(String name, ResKey label, ColumnType type, int width,
			Function<Object, Object> value, TLEnumeration enumeration, ValueMismatches mismatches) {
		List<Option> options = classifierOptions(enumeration);
		return valueColumn(name, label, type, width, value, mismatches)
			.sort(cellSort(
				() -> Comparator.comparing((Object cellValue) -> (TLClassifier) cellValue,
					new FastListElementComparator(new TLCollator())),
				cellValue -> !(cellValue instanceof TLClassifier)))
			.filter(optionsFilter(options))
			.build();
	}

	/**
	 * The classifiers of the given enumeration as options, in their declaration order.
	 */
	private static List<Option> classifierOptions(TLEnumeration enumeration) {
		List<Option> options = new ArrayList<>();
		for (TLClassifier classifier : enumeration.getClassifiers()) {
			options.add(new Option(classifier, TLModelNamingConvention.getTypePartLabelKey(classifier)));
		}
		return options;
	}

	/**
	 * The fallback column: offers the values occurring in it and sorts and text-filters by the given
	 * text of the cell value, the text the cell shows, which for a cell holding several values is
	 * the text of all of them. Which of the two filters it offers is decided by the type of its
	 * values, see {@link #labelFilters(ColumnType)}.
	 */
	private static Column<Object, Object> labelColumn(String name, ResKey label, ColumnType type, int width,
			Function<Object, Object> value, Function<Object, String> text, int maxValues, LabelFilters offered,
			ValueMismatches mismatches) {
		// An unreadable cell is searched by the placeholder it shows, which reveals nothing.
		BiFunction<Object, Object, String> elementText = elementText(type);
		List<ColumnFilter<Object>> filters = new ArrayList<>(2);
		if (offered.values()) {
			filters.add(OptionsColumnFilter.<Object, Object> occurring(ColumnProviderService::elementKeys,
				new ObjectValueCodec(element -> elementText.apply(null, element), storageMapping(type)),
				maxValues, elementOrder(type, element -> elementText.apply(null, element))));
		}
		if (offered.text()) {
			filters.add(new TextColumnFilter<>(text));
		}
		if (offered.noValue()) {
			filters.add(noValueFilter(text));
		}
		return valueColumn(name, label, type, width, value, mismatches)
			.sort(cellSort(() -> Comparator.comparing(text, TLCollator.newCachingInstance())))
			.filters(filters)
			.build();
	}

	/**
	 * The order of single values of the described type in a list of values, {@code null} to list
	 * them in the order of the column, by their text.
	 *
	 * <p>
	 * A column holding several numbers or points in time in a cell sorts the cells by their text,
	 * but a list of its values orders them by size respectively in time.
	 * </p>
	 *
	 * @param text
	 *        The text a single value is listed with.
	 */
	private static Comparator<Object> elementOrder(ColumnType type, Function<Object, String> text) {
		if (type.type() == null) {
			return null;
		}
		switch (columnKind(ColumnType.of(type.type(), false))) {
			case NUMBER:
				return elementOrder(Number.class, Comparator.comparingDouble(Number::doubleValue), text);
			case DATE:
				return elementOrder(Date.class, Comparator.<Date> naturalOrder(), text);
			default:
				return null;
		}
	}

	/**
	 * The given order of the values of the given type, followed by all other values in the order of
	 * their text.
	 *
	 * @implNote The order is kept as long as the column, therefore texts are compared in the language
	 *           at the time of the comparison.
	 */
	private static <V> Comparator<Object> elementOrder(Class<V> valueType, Comparator<? super V> order,
			Function<Object, String> text) {
		return (left, right) -> {
			boolean leftTyped = valueType.isInstance(left);
			boolean rightTyped = valueType.isInstance(right);
			if (leftTyped && rightTyped) {
				return order.compare(valueType.cast(left), valueType.cast(right));
			}
			if (leftTyped || rightTyped) {
				return leftTyped ? -1 : 1;
			}
			return TLCollator.current().compare(text.apply(left), text.apply(right));
		};
	}

	/**
	 * The storage mapping of the datatype of the described values, {@code null} for values of no
	 * datatype.
	 */
	private static StorageMapping<?> storageMapping(ColumnType type) {
		return type.type() instanceof TLPrimitive primitive ? primitive.getStorageMapping() : null;
	}

	/**
	 * The values a cell of a label column stands for in a list of values: the elements of a cell
	 * holding several values, or the value itself.
	 *
	 * <p>
	 * A value the user may not read ({@link #UNREADABLE}) or an object the user may not discover
	 * ({@link ReactDropdownSelectControl#isMasked(Object) masked}) is shown by a placeholder, so it
	 * is no value to choose from.
	 * </p>
	 */
	private static Collection<Object> elementKeys(Object value) {
		Collection<?> elements = value instanceof Collection<?> collection ? collection : Collections.singletonList(value);
		List<Object> result = new ArrayList<>(elements.size());
		for (Object element : elements) {
			if (element != null && !isPlaceholder(element)) {
				result.add(element);
			}
		}
		return result;
	}

	/**
	 * A column over several classifiers of an enumeration per cell: sorted and searched by the text
	 * it shows, filtered by the classifiers of the enumeration, a cell matching if one of its
	 * classifiers is selected.
	 */
	private static Column<Object, Object> multipleOptionsColumn(String name, ResKey label, ColumnType type, int width,
			Function<Object, Object> value, Function<Object, String> text, TLEnumeration enumeration,
			ValueMismatches mismatches) {
		return valueColumn(name, label, type, width, value, mismatches)
			.sort(cellSort(() -> Comparator.comparing(text, TLCollator.newCachingInstance())))
			.filter(new OptionsColumnFilter<>(classifierOptions(enumeration), ColumnProviderService::elementKeys))
			.build();
	}

	/**
	 * A column over a value, displayed and searched consistently: the cell shows the
	 * {@link #displayContent(ColumnType, Object, Object) form display} of the value's type for the
	 * object owning the value, and the free-text search examines the text that display shows.
	 *
	 * <p>
	 * The two belong together: a form display is a control, which carries no text of its own, so a
	 * column built from it takes part in a search only through a text derived from the value. Every
	 * column this service builds with a search text goes through here, so that showing a value and
	 * finding it never come apart; only a column over {@link #isComputedContent(ColumnType)
	 * computed content} has no search text at all.
	 * </p>
	 *
	 * @param width
	 *        The width in pixels the column is displayed in.
	 * @param value
	 *        Reads the cell value from a row.
	 * @param mismatches
	 *        Reports a value the type of the column does not display.
	 * @return The builder, for the caller to add the column's sort and filter capabilities.
	 */
	private static <V> DefaultColumn.Builder<Object, V> valueColumn(String name, ResKey label, ColumnType type,
			int width, Function<Object, V> value, ValueMismatches mismatches) {
		return displayColumn(name, label, type, width, value, mismatches)
			.rowSearchText(cellText(type));
	}

	/**
	 * A column over a value whose cell shows the {@link #displayContent(ColumnType, Object, Object)
	 * form display} of the value's type for the object owning the value, with no text derived for
	 * the search.
	 *
	 * <p>
	 * The base of every column this service builds: a column the search examines adds its text,
	 * see {@link #valueColumn(String, ResKey, ColumnType, int, Function, ValueMismatches)}, a column over
	 * {@link #isComputedContent(ColumnType) computed content} takes no part in the search. An export
	 * writes the values of a cell holding several in the order the cell displays them in.
	 * </p>
	 */
	private static <V> DefaultColumn.Builder<Object, V> displayColumn(String name, ResKey label, ColumnType type,
			int width, Function<Object, V> value, ValueMismatches mismatches) {
		CellValueOrder order = new CellValueOrder(type, null);
		Consumer<Object> check = displayCheck(name, type, mismatches);
		return DefaultColumn.<Object, V> builder(name, value)
			.label(label)
			.width(width)
			.exportValue(order::arranged)
			.renderer(cellValue -> {
				check.accept(cellValue);
				return displayContent(type, cellValue);
			})
			.rowRenderer((row, cellValue) -> {
				check.accept(cellValue);
				return displayContent(type, type.ownerOf(row), cellValue);
			});
	}

	/**
	 * The text a cell of the described values shows, and is therefore sorted and filtered by, for a
	 * value no object owns.
	 *
	 * @see #cellText(ColumnType)
	 */
	static Function<Object, String> displayText(ColumnType type) {
		BiFunction<Object, Object, String> cellText = cellText(type);
		return value -> cellText.apply(null, value);
	}

	/**
	 * The text the cell of a row shows, computed from the row and the cell value, and therefore
	 * searched by.
	 *
	 * <p>
	 * A cell holding several values writes each of them as {@link #elementText(ColumnType) one
	 * value} is written and joins them with {@value #VALUE_SEPARATOR}, in the order the cell displays
	 * them in, see {@link CellValueOrder}. A {@code null} row has no object owning the values.
	 * </p>
	 */
	static BiFunction<Object, Object, String> cellText(ColumnType type) {
		BiFunction<Object, Object, String> elementText = elementText(type);
		if (!type.multiple()) {
			return (row, value) -> elementText.apply(type.ownerOf(row), value);
		}
		CellValueOrder order = new CellValueOrder(type, null);
		return (row, value) -> {
			Object owner = type.ownerOf(row);
			if (!(value instanceof Collection<?>)) {
				return elementText.apply(owner, value);
			}
			return new CollectionLabelProvider(element -> elementText.apply(owner, element), VALUE_SEPARATOR)
				.getLabel(order.arranged(value));
		};
	}

	/**
	 * The text one of the described values is written as, computed from the object owning the value
	 * (or {@code null} for none) and the value.
	 *
	 * <p>
	 * A number is written by its {@link FieldControlService#numberFormat(AnnotationLookup, TLType)
	 * number format}, followed by its {@link FieldControlService#unit(AnnotationLookup, TLType,
	 * Object) unit} for the object owning it, separated by the {@link #UNIT_SEPARATOR}, and a point
	 * in time by its {@link FieldControlService#dateFormat(AnnotationLookup, TLType) date format},
	 * the same ones
	 * the cell's display control writes them with - so a search matches against the text the user
	 * reads, be that the digits and separators of a locale, the words of a duration, or the time of
	 * day a date is shown with. Every other value is written by its display label.
	 * </p>
	 *
	 * <p>
	 * A {@link #isSecret(ColumnType) secret} is written masked, as its cell shows it.
	 * </p>
	 *
	 * <p>
	 * A value of an attribute whose options state labels of their own (see
	 * {@link AttributeOptions#labelsFor(TLStructuredTypePart)}) is written by that label, as the
	 * cell's display control shows it, whatever its type.
	 * </p>
	 */
	private static BiFunction<Object, Object, String> elementText(ColumnType type) {
		if (isSecret(type)) {
			// A secret is written as its cell shows it: masked, so that searching, sorting and
			// exporting the column reveal nothing of it.
			return (owner, value) -> isNoValue(value) || "".equals(value) ? "" : PasswordInputControlProvider.MASK;
		}
		LabelProvider optionLabels = AttributeOptions.labelsFor(type.part());
		if (optionLabels != null) {
			return (owner, value) -> value == null || isPlaceholder(value) ? label(value)
				: optionLabels.getLabel(value);
		}
		Format numberFormat = numberFormat(type);
		if (numberFormat != null) {
			return (owner, value) -> value instanceof Number ? numberText(type, numberFormat, owner, value)
				: label(value);
		}
		DateFormat dateFormat = dateFormat(type);
		if (dateFormat != null) {
			return (owner, value) -> value instanceof Date ? dateFormat.format(value) : label(value);
		}
		return (owner, value) -> label(value);
	}

	/**
	 * The text a number is written as: in the given format, followed by its unit for the given
	 * object owning it, where it has one.
	 */
	private static String numberText(ColumnType type, Format format, Object owner, Object value) {
		String text = format.format(value);
		String unit = FieldControlService.unit(type.annotations(), type.type(), owner);
		return unit == null ? text : text + UNIT_SEPARATOR + unit;
	}

	/**
	 * The cell content displaying a value: its view-mode form display described for a table cell
	 * (see {@link FieldControlService#createDisplayControl(ReactContext, ColumnType, Object)}), or
	 * the value's display label as plain text when nothing is known about its type.
	 *
	 * <p>
	 * An {@link #UNREADABLE} value - also as element of a collection of values - is shown as the
	 * plain text of its placeholder, whatever the type of the column, see {@link #label(Object)}.
	 * </p>
	 *
	 * @param type
	 *        What the column's values are, see {@link ColumnType}.
	 * @param value
	 *        The value to display, may be {@code null}.
	 */
	public static CellContent displayContent(ColumnType type, Object value) {
		return displayContent(type, null, value);
	}

	/**
	 * The cell content displaying a value of the given object, as
	 * {@link #displayContent(ColumnType, Object)} does, with the unit computed for that object, see
	 * {@link FieldControlService#createDisplayControl(ReactContext, ColumnType, Object, Object)}.
	 *
	 * @param type
	 *        What the column's values are, see {@link ColumnType}.
	 * @param owner
	 *        The object owning the value, see {@link ColumnType#ownerOf(Object)}; {@code null} for
	 *        none.
	 * @param value
	 *        The value to display, may be {@code null}.
	 */
	public static CellContent displayContent(ColumnType type, Object owner, Object value) {
		if (!type.resolved() || hasUnreadable(value)) {
			return CellContent.text(label(value));
		}
		return new CellContent.Raw((CellControlFactory) context -> FieldControlService.getInstance()
			.createDisplayControl(context, type, owner, value));
	}

	/**
	 * The value of a table cell whose attribute the current user may not read on its row.
	 *
	 * <p>
	 * Stands in for the attribute's value, which is never read: the cell shows the placeholder
	 * {@link com.top_logic.model.security.I18NConstants#MASKED_VALUE} instead of the empty value of
	 * the attribute, so that a value that may not be read is told apart from no value - an
	 * unchecked checkbox, an empty text. The cell is not edited, and sorting, filtering and
	 * exporting the column see only the placeholder, see {@link #attributeValue(Object, String)}.
	 * </p>
	 *
	 * @see #isUnreadable(Object)
	 */
	public static final Object UNREADABLE = new Object() {
		@Override
		public String toString() {
			return "<unreadable>";
		}
	};

	/**
	 * Whether the given cell value is the {@link #UNREADABLE} marker of a value the current user
	 * may not read.
	 */
	public static boolean isUnreadable(Object value) {
		return value == UNREADABLE;
	}

	/**
	 * Whether the given cell value is or contains the {@link #UNREADABLE} marker.
	 */
	public static boolean hasUnreadable(Object value) {
		return isUnreadable(value)
			|| value instanceof Collection<?> collection
				&& collection.stream().anyMatch(ColumnProviderService::isUnreadable);
	}

	/**
	 * The model value of an attribute, or {@code null} for a non-model row and for a row whose type
	 * holds no such attribute - a row of a table displaying rows of several types -, and for the row
	 * of a deleted object, which an edit session may still hold.
	 *
	 * <p>
	 * The value function of a column over a model attribute. A value the current user may not read
	 * on the row (see {@link ModelAccessPolicy#onAttribute(BoundCommandGroup, TLObject, TLStructuredTypePart)})
	 * is not read at all: the cell holds the {@link #UNREADABLE} marker, which every type of column
	 * displays by the placeholder {@link com.top_logic.model.security.I18NConstants#MASKED_VALUE} - so
	 * that a value the user may not read is told apart from no value. Such a cell is not edited,
	 * and sorting, filtering and exporting the column see only the placeholder.
	 * </p>
	 *
	 * <p>
	 * A value its {@link ModeSelector dynamic visibility} hides on the row, as a form field of the
	 * attribute is hidden, is not read either: the cell is empty, and sorting, filtering and
	 * exporting the column see no value. The mode is computed for an edited object while the row is
	 * edited (the row is an editing buffer, a {@link TLFormObjectBase}), and for a displayed one
	 * otherwise, see {@link #isHiddenByMode(TLObject, TLStructuredTypePart)}.
	 * </p>
	 */
	public static Object attributeValue(Object row, String attribute) {
		if (!(row instanceof TLObject object)) {
			return null;
		}
		if (!object.tValid()) {
			return null;
		}
		TLStructuredType type = object.tType();
		if (type == null) {
			return object.tValueByName(attribute);
		}
		TLStructuredTypePart part = type.getPart(attribute);
		if (part == null) {
			return null;
		}
		if (!ModelAccessPolicy.onAttribute(SimpleBoundCommandGroup.READ, object, part).isExecutable()) {
			return UNREADABLE;
		}
		if (isHiddenByMode(object, part)) {
			return null;
		}
		return object.tValue(part);
	}

	/**
	 * Whether the {@link ModeSelector dynamic visibility} of the given attribute hides its value on
	 * the given row, see {@link DynamicVisibility#isVisible(FormVisibility, TLObject, TLStructuredTypePart)}.
	 *
	 * <p>
	 * An attribute without dynamic visibility is shown as its column is declared: a column declared
	 * for an attribute is shown, whatever the static visibility of the attribute says.
	 * </p>
	 */
	private static boolean isHiddenByMode(TLObject row, TLStructuredTypePart part) {
		if (DynamicVisibility.modeSelector(part) == null) {
			return false;
		}
		FormVisibility mode = DynamicVisibility.mode(row, part, row instanceof TLFormObjectBase);
		return !DynamicVisibility.isVisible(mode, row, part);
	}

	/**
	 * The localized display label of a value (empty for {@code null}).
	 *
	 * <p>
	 * An object the current user may not discover is labelled by the placeholder of a
	 * {@link ReactDropdownSelectControl#isMasked(Object) masked} value, also as element of a
	 * collection: displaying, sorting, filtering and exporting a cell never see its label. The
	 * {@link #UNREADABLE} marker of a value the user may not read is labelled by the same
	 * placeholder.
	 * </p>
	 */
	public static String label(Object value) {
		if (value == null) {
			return "";
		}
		if (isPlaceholder(value)) {
			return MaskedValues.placeholder();
		}
		if (value instanceof Collection<?> collection
			&& collection.stream().anyMatch(ColumnProviderService::isPlaceholder)) {
			return new CollectionLabelProvider(ColumnProviderService::label, VALUE_SEPARATOR).getLabel(value);
		}
		return MetaLabelProvider.INSTANCE.getLabel(value);
	}

	/**
	 * The given cell value, with the placeholder text {@link #label(Object)} writes in place of each
	 * value the user may not see: the value itself, or the elements of a collection of values.
	 *
	 * <p>
	 * For a consumer that labels the values itself, an export for instance. Every other value is
	 * kept, so a collection without such elements is returned as it is.
	 * </p>
	 */
	static Object maskedValue(Object value) {
		if (isPlaceholder(value)) {
			return MaskedValues.placeholder();
		}
		if (value instanceof Collection<?> collection
			&& collection.stream().anyMatch(ColumnProviderService::isPlaceholder)) {
			List<Object> result = new ArrayList<>(collection.size());
			for (Object element : collection) {
				result.add(maskedValue(element));
			}
			return result;
		}
		return value;
	}

	/**
	 * Whether the given value is shown by the placeholder
	 * {@link com.top_logic.model.security.I18NConstants#MASKED_VALUE}: a value the user may not read
	 * ({@link #UNREADABLE}) or an object the user may not discover
	 * ({@link ReactDropdownSelectControl#isMasked(Object) masked}).
	 */
	public static boolean isPlaceholder(Object value) {
		return isUnreadable(value) || ReactDropdownSelectControl.isMasked(value);
	}

	/**
	 * The {@link ColumnProviderService} singleton.
	 */
	public static ColumnProviderService getInstance() {
		return Module.INSTANCE.getImplementationInstance();
	}

	/**
	 * Singleton holder for the {@link ColumnProviderService}.
	 */
	public static final class Module extends TypedRuntimeModule<ColumnProviderService> {

		/** Singleton {@link ColumnProviderService.Module} instance. */
		public static final Module INSTANCE = new Module();

		private Module() {
			// Singleton constructor.
		}

		@Override
		public Class<ColumnProviderService> getImplementation() {
			return ColumnProviderService.class;
		}

	}

}
