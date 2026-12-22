/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import com.top_logic.model.search.script.ScriptEnvironment;
import com.top_logic.layout.view.channel.InputEnvironment;
import com.top_logic.layout.view.channel.InputValues;
import java.util.Comparator;
import java.util.List;
import java.util.Collection;
import java.util.function.Function;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Logger;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.InstanceFormat;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.config.annotation.defaults.NullDefault;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.element.meta.AttributeOperations;
import com.top_logic.element.meta.OptionProvider;
import com.top_logic.element.meta.kbbased.storage.StringSetStorage;
import com.top_logic.layout.LabelComparator;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.form.model.utility.MaskedValues;
import com.top_logic.layout.form.model.SelectFieldModel;
import com.top_logic.layout.form.values.edit.InAppImplementations;
import com.top_logic.layout.form.values.edit.annotation.AcceptableClassifiers;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.provider.CombinedResourceProvider;
import com.top_logic.layout.provider.CollectionLabelProvider;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.provider.MetaResourceProvider;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.select.OptionGroups;
import com.top_logic.layout.react.control.select.OptionOrder;
import com.top_logic.layout.react.control.select.ReactDropdownSelectControl;
import com.top_logic.layout.react.control.select.SelectDisplay;
import com.top_logic.layout.react.control.select.ValueOrder;
import com.top_logic.layout.react.field.FieldSpec;
import com.top_logic.layout.react.field.FieldControlRegistry;
import com.top_logic.layout.react.field.ReactFieldControlProvider;
import com.top_logic.layout.structure.OrientationAware.Orientation;
import com.top_logic.layout.view.I18NConstants;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelInputs;
import com.top_logic.layout.view.channel.InputRef;
import com.top_logic.layout.view.channel.InputScript;
import com.top_logic.layout.view.channel.NamedInputs;
import com.top_logic.layout.view.channel.Supplies;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.ui.ClassificationDisplay;
import com.top_logic.model.annotate.ui.ReferenceDisplay;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.providers.OptionsByExpression;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.error.TopLogicException;

/**
 * {@link ReactFieldControlProvider} for attributes that are edited by selecting from a set of
 * options.
 *
 * <p>
 * Wraps a {@link SelectFieldModel} (an {@link AttributeSelectFieldModel}) in a
 * {@link ReactDropdownSelectControl}, using {@link MetaResourceProvider} so that options and the
 * current selection are rendered with the label and the image their model registers, in both edit
 * and display mode.
 * </p>
 *
 * <p>
 * When configured for a special model datatype (e.g. {@code tl.util:Country}) via the
 * {@link FieldControlService} type map, an {@link #getConfiguredOptions() option provider} supplies
 * the selectable values. Without a configured option provider, options are derived from the
 * attribute itself (enumeration, reference, enum datatype, or a TL-Script options annotation).
 * </p>
 *
 * <p>
 * The options are offered in the shape the edited field asks for, which for a model attribute
 * follows its {@link ReferenceDisplay} or {@link ClassificationDisplay} annotation and is a list
 * that opens on demand where the attribute says nothing. The options come in the order their
 * source gives them: the classifiers of an enumeration and the result of an options expression
 * keeping its order as given, the instances of a class sorted by their labels. A
 * {@link Config#getDisplay() display}, an {@link Config#getOrientation() orientation}, an
 * {@link Config#getOrder() order} and {@link Config#getOptionLabels() labels of the options}
 * configured here override what the field says, so a single form field deviates from how the
 * attribute is displayed elsewhere.
 * </p>
 *
 * <p>
 * A list that opens on demand accepts free entry where the edited attribute is annotated with
 * {@link TLFreeEntry} or the field {@link Config#getFreeEntry() configures it}: the user picks an
 * option or types a text that becomes the value, or from which a script makes the value - a new
 * keyword named by the text, say.
 * </p>
 *
 * <p>
 * The options can be {@link Config#getGroupBy() shown in groups} under a common heading, in every
 * shape.
 * </p>
 *
 * @implNote What the field asks for is read from {@link FieldSpec#getSelectDisplay()},
 *           {@link FieldSpec#getSelectOrientation()}, {@link FieldSpec#getOptionOrder()} and
 *           {@link FieldSpec#getOptionLabels()}.
 */
@Label("Selection")
@InApp
public class SelectControlProvider implements ReactFieldControlProvider {

	/**
	 * Configuration for {@link SelectControlProvider}.
	 */
	public interface Config extends PolymorphicConfiguration<SelectControlProvider> {

		/** Configuration name for {@link #getOptionProvider()}. */
		String OPTION_PROVIDER = "option-provider";

		/** Configuration name for {@link #getDisplay()}. */
		String DISPLAY = "display";

		/** Configuration name for {@link #getOrientation()}. */
		String ORIENTATION = "orientation";

		/** Configuration name for {@link #getOrder()}. */
		String ORDER = "order";

		/** Configuration name for {@link #hasFilter()}. */
		String FILTER = "filter";

		/** Configuration name for {@link #getOptionLabels()}. */
		String OPTION_LABELS = "option-labels";

		/** Configuration name for {@link #getFreeEntry()}. */
		String FREE_ENTRY = "free-entry";

		/** Configuration name for {@link #getGroupBy()}. */
		String GROUP_BY = "group-by";

		@Override
		@ClassDefault(SelectControlProvider.class)
		Class<? extends SelectControlProvider> getImplementationClass();

		/**
		 * The option source for the selectable values.
		 *
		 * <p>
		 * If unset, options are derived from the attribute's type (enumeration, reference, enum
		 * datatype) or its TL-Script options annotation.
		 * </p>
		 */
		@Name(OPTION_PROVIDER)
		@InstanceFormat
		OptionProvider getOptionProvider();

		/**
		 * The shape the options are offered in, or nothing to offer them the way the edited
		 * attribute asks for.
		 *
		 * <p>
		 * A list that opens on demand takes the room of one field whatever the number of options
		 * and is searched by typing, which suits a list of any length. A cloud of toggles and a bar
		 * of segments show every option at all times, so the value and what else could be chosen
		 * are read without opening anything - at the price of the room all options take, which
		 * makes them a choice for a handful of options rather than for a long list. A group of
		 * radio buttons shows every option the way a form marks a choice, with a checkbox for each
		 * option where several values can be chosen. A button showing only an icon opens the same
		 * list as the one that opens on demand, but never shows the value: picking an option is the
		 * action the button stands for, which whoever reacts to the value carries out before setting
		 * the value back to empty.
		 * </p>
		 *
		 * <p>
		 * Stated here, the shape holds for this field alone; stated as the {@link ReferenceDisplay}
		 * or {@link ClassificationDisplay} annotation of an attribute, it holds wherever that
		 * attribute is shown. Where neither states a shape, the options are offered in a list that
		 * opens on demand.
		 * </p>
		 */
		@Name(DISPLAY)
		@Nullable
		@NullDefault
		SelectDisplay getDisplay();

		/**
		 * The direction a group of radio buttons lays its options out in, or nothing to lay them
		 * out the way the edited attribute asks for.
		 *
		 * <p>
		 * One below the other, the options are scanned like a list; side by side, a few short
		 * options take a single line. Where neither this setting nor the annotation of the
		 * attribute states a direction, the options are laid out one below the other. Where the
		 * options are {@link #getGroupBy() grouped}, the shapes {@link SelectDisplay#RADIO},
		 * {@link SelectDisplay#CHIPS} and {@link SelectDisplay#SEGMENTED} lay the blocks of the
		 * groups out in this direction. The list opening on demand ignores it.
		 * </p>
		 */
		@Name(ORIENTATION)
		@Nullable
		@NullDefault
		Orientation getOrientation();

		/**
		 * The order the options are offered in, or nothing to offer them in the order their source
		 * gives them.
		 *
		 * <p>
		 * Sorted by label, an option is found where its name puts it, which suits a long list of
		 * names without an order of their own. As given, options with an order of their own - the
		 * days of a week, the steps of a process, a list that starts with "none" - keep that order.
		 * </p>
		 *
		 * <p>
		 * Where nothing is stated, the source of the options decides: the classifiers of an
		 * enumeration and the result of an options expression that is not asked to sort
		 * alphabetically are offered as given, the instances of a class sorted by their labels.
		 * Stated here, the order holds for this field alone.
		 * </p>
		 *
		 * <p>
		 * The values chosen in a field whose values have no order are sorted by label as well where
		 * the options are asked to be. Otherwise, classifiers are shown in the order of their
		 * enumeration and objects sorted by their labels, whatever order the options are offered in.
		 * </p>
		 */
		@Name(ORDER)
		@Nullable
		@NullDefault
		OptionOrder getOrder();

		/**
		 * The labels the options and the values chosen from them are displayed with in this field,
		 * or nothing to display them with the labels their source states.
		 *
		 * <p>
		 * A view may name the options differently from the rest of the application - shorter
		 * labels where a form has little room, the words of the users a view is made for. Stated
		 * here, the labels hold for this field alone; the labels the source of the options states,
		 * an options annotation of the attribute with
		 * {@link OptionsByExpression.Config#getOptionLabels() labels of its own}, hold wherever else
		 * the attribute is shown, in a table column, say. The labels replace those of the source,
		 * also of an {@link #getOptionProvider() option source configured here}; the images stay
		 * those of the options. An order of the options by label sorts by the labels stated here.
		 * </p>
		 */
		@Name(OPTION_LABELS)
		@Options(fun = InAppImplementations.class)
		@AcceptableClassifiers("label-provider")
		PolymorphicConfiguration<? extends LabelProvider> getOptionLabels();

		/**
		 * Whether the list that opens on demand offers an input to filter its options by.
		 *
		 * <p>
		 * Without the input, the open list is operated by the keyboard alone: the arrow keys move
		 * through the options, and typing the beginning of a label jumps to the option it starts.
		 * That suits a short list whose labels the user knows. The shapes of the
		 * {@link #getDisplay() display} that show every option have nothing to filter and ignore
		 * it.
		 * </p>
		 */
		@Name(FILTER)
		@BooleanDefault(true)
		boolean hasFilter();

		/**
		 * Whether and how this field lets the user enter a text that is none of the options,
		 * deviating from what the {@link TLFreeEntry} annotation of the edited attribute says.
		 *
		 * <p>
		 * Without this setting, the field accepts free entry where the edited attribute is
		 * annotated with {@link TLFreeEntry}, making the value as the annotation says. The setting
		 * overrides what it states: it switches free entry on - also for a field that edits no
		 * attribute, or an attribute without the annotation - or {@link FreeEntryConfig#isEnabled()
		 * off}, and makes the value by its own {@link FreeEntryConfig#getCreate() script}; without
		 * a script of its own, the function of the annotation makes the value.
		 * </p>
		 *
		 * <p>
		 * Only a list that opens on demand, also from a button, has an input to type into; the
		 * shapes of the {@link #getDisplay() display} that show every option ignore it.
		 * </p>
		 */
		@Name(FREE_ENTRY)
		FreeEntryConfig getFreeEntry();

		/**
		 * The function dividing the options into groups shown under a common heading, or nothing
		 * to show the options without groups.
		 *
		 * <p>
		 * A long list of options is easier to scan where related options stand together under a
		 * heading - the classifiers of several enumerations under the name of their enumeration,
		 * the employees under the name of their department. The function computes for an option
		 * the value of its group, e.g. as TL-Script:
		 * </p>
		 *
		 * <pre>
		 * option -&gt; $option.get(`tl.model:TLClassifier#owner`)
		 * </pre>
		 *
		 * <p>
		 * Options with the same value form one group, headed by the label of the value: a
		 * translated text, the name of an enumeration, the label of an object. Options for which
		 * the function computes nothing form the last group, which has no heading. An option whose
		 * group the user may not read stands in the group without heading as well.
		 * </p>
		 *
		 * <p>
		 * Within a group, the options keep the {@link #getOrder() order} they are offered in. The
		 * groups are sorted by their headings where the options are sorted by their labels;
		 * otherwise, a group stands where its first option stands among the options. Where the
		 * options change - an options expression reading other values of the form, say -, the
		 * groups are computed anew with them.
		 * </p>
		 *
		 * <p>
		 * Every shape of the {@link #getDisplay() display} shows the groups. A field that only
		 * displays its value shows the values of each group after the heading of the group, also
		 * where it displays them as text, in the cell of a table, say. A shape showing every option
		 * in groups does not fit a single line and is opened in a dialog from a compact display.
		 * </p>
		 *
		 * @see SelectControlProvider#isLarge(FieldSpec)
		 */
		@Name(GROUP_BY)
		@Nullable
		PolymorphicConfiguration<? extends OptionGroup> getGroupBy();

		/**
		 * Computation of the group an option of a {@link SelectControlProvider} is shown in.
		 */
		@FunctionalInterface
		interface OptionGroup {

			/**
			 * The value of the group the given option is shown in.
			 *
			 * @param option
			 *        The option to group.
			 * @return The value of the group, shown by its label as heading of the group.
			 *         {@code null} for an option that belongs to no group.
			 */
			Object getGroup(Object option);

		}
	}

	/**
	 * Free entry of a single field, see {@link TLFreeEntry} for what free entry does.
	 *
	 * <p>
	 * The {@link #getCreate() script} making the value follows the conventions of a view: it sees
	 * the values of the {@link #getInputs() inputs} and the entered text as variables.
	 * </p>
	 */
	public interface FreeEntryConfig extends NamedInputs {

		/** Configuration name for {@link #isEnabled()}. */
		String ENABLED = "enabled";

		/** Configuration name for {@link #getCreate()}. */
		String CREATE = "create";

		/** Name of the variable holding the entered text in the {@link #getCreate()} script. */
		String TEXT_VARIABLE = "text";

		/** Name of the variable holding the edited object in the {@link #getCreate()} script. */
		String SELF_VARIABLE = "self";

		/**
		 * Whether the field accepts free entry.
		 *
		 * <p>
		 * Switched off, the field offers its options only, although the edited attribute is
		 * annotated with {@link TLFreeEntry}.
		 * </p>
		 */
		@Name(ENABLED)
		@BooleanDefault(true)
		boolean isEnabled();

		/**
		 * The value a text the user entered becomes.
		 *
		 * <p>
		 * A TL-Script expression using the values of the {@link #getInputs() inputs} and the
		 * variables {@code $text}, the entered text without leading and trailing white space, and
		 * {@code $self}, the edited object (nothing where the field edits no attribute of an
		 * object), without declaring them. Typically it creates a new object named by the text,
		 * which becomes the value of a reference:
		 * </p>
		 *
		 * <pre>
		 * new(`my:Keyword`, transient: true)..set(`my:Keyword#name`, $text)
		 * </pre>
		 *
		 * <p>
		 * The new object is created as transient object, as the editing of a form keeps everything
		 * the user changes: storing the form creates it, cancelling the form drops it. A text
		 * matching the label of an option, of a value of the field, or of a value created before,
		 * ignoring case, chooses that value without the script being evaluated. A result of nothing
		 * leaves the value of the field unchanged.
		 * </p>
		 *
		 * <p>
		 * Without a script, the {@link TLFreeEntry#getCreate() function of the annotation} of the
		 * edited attribute makes the value; without either, the text is read as a value of the
		 * field's type, which works for strings, numbers and points in time only. For a field of
		 * any other type, free entry is switched off and an error is logged.
		 * </p>
		 */
		@Name(CREATE)
		@Supplies(TEXT_VARIABLE)
		@Supplies(SELF_VARIABLE)
		PolymorphicConfiguration<? extends Creation> getCreate();

		/**
		 * The function making the value of a field from a text the user entered.
		 *
		 * <p>
		 * Implemented by a TL-Script, the function is an expression using the entered text, the
		 * edited object and the inputs as variables, see {@link InputEnvironment}.
		 * </p>
		 */
		@FunctionalInterface
		interface Creation {

			/**
			 * Makes the value the given text stands for.
			 *
			 * @param inputs
			 *        The current values of the inputs.
			 * @param text
			 *        The entered text, without leading and trailing white space.
			 * @param self
			 *        The edited object, {@code null} where the field edits no attribute of an
			 *        object.
			 * @return The value, {@code null} to leave the value of the field unchanged.
			 */
			Object create(@ScriptEnvironment(InputEnvironment.class) InputValues inputs, String text, Object self);

		}
	}

	/**
	 * Separates the groups of values in the {@link #previewText(FieldSpec, Object) preview} of a
	 * field whose options are grouped.
	 */
	public static final String GROUP_SEPARATOR = "; ";

	/**
	 * Separates the heading of a group from its values in the
	 * {@link #previewText(FieldSpec, Object) preview} of a field whose options are grouped.
	 */
	public static final String GROUP_HEADING_SEPARATOR = ": ";

	private final OptionProvider _optionProvider;

	private final SelectDisplay _display;

	private final Orientation _orientation;

	private final OptionOrder _order;

	/**
	 * The labels of the options in this field, {@code null} for the labels their source states.
	 *
	 * @see Config#getOptionLabels()
	 */
	private final LabelProvider _optionLabels;

	private final boolean _filter;

	/**
	 * Whether the field accepts free entry; {@code null} where the {@link TLFreeEntry} annotation
	 * of the edited attribute decides.
	 *
	 * @see Config#getFreeEntry()
	 */
	private final Boolean _freeEntry;

	/**
	 * The compiled {@link FreeEntryConfig#getCreate()} script, {@code null} for none.
	 */
	private final FreeEntryConfig.Creation _create;

	/**
	 * The inputs the {@link #_create} script sees ahead of the values it is supplied with.
	 */
	private final List<InputRef> _createInputs;

	/**
	 * The compiled {@link Config#getGroupBy()} function, {@code null} for none.
	 */
	private final Config.OptionGroup _groupBy;

	/**
	 * The group of an option by {@link #_groupBy}, {@code null} for an option whose group the
	 * current user may not read; {@code null} without {@link #_groupBy}.
	 */
	private final Function<Object, Object> _groupOf;

	/**
	 * Creates a {@link SelectControlProvider} without a configured option source (options are
	 * derived from the attribute), offering them in the shape and the order each field asks for.
	 */
	public SelectControlProvider() {
		_optionProvider = null;
		_display = null;
		_orientation = null;
		_order = null;
		_optionLabels = null;
		_filter = true;
		_freeEntry = null;
		_create = null;
		_createInputs = List.of();
		_groupBy = null;
		_groupOf = null;
	}

	/**
	 * Creates a configured {@link SelectControlProvider}.
	 */
	@CalledByReflection
	public SelectControlProvider(InstantiationContext context, Config config) {
		_optionProvider = config.getOptionProvider();
		_display = config.getDisplay();
		_orientation = config.getOrientation();
		_order = config.getOrder();
		PolymorphicConfiguration<? extends LabelProvider> optionLabels = config.getOptionLabels();
		_optionLabels = optionLabels == null ? null : context.getInstance(optionLabels);
		_filter = config.hasFilter();
		FreeEntryConfig freeEntry = config.getFreeEntry();
		if (freeEntry == null) {
			_freeEntry = null;
			_create = null;
			_createInputs = List.of();
		} else {
			_freeEntry = Boolean.valueOf(freeEntry.isEnabled());
			_create = freeEntry.isEnabled() ? context.getInstance(freeEntry.getCreate()) : null;
			_createInputs = _create == null ? List.of()
				: InputScript.inputs(freeEntry, freeEntry.descriptor().getProperty(FreeEntryConfig.CREATE));
		}
		Config.OptionGroup groupBy = context.getInstance(config.getGroupBy());
		_groupBy = groupBy;
		_groupOf = groupBy == null ? null : option -> ReadDenied.orElse(() -> groupBy.getGroup(option), null);
	}

	/**
	 * The configured option source, or {@code null} to derive options from the attribute.
	 */
	public OptionProvider getConfiguredOptions() {
		return _optionProvider;
	}

	/**
	 * The shape the options are offered in, or {@code null} to follow what each field says.
	 */
	public SelectDisplay getDisplay() {
		return _display;
	}

	/**
	 * The direction a group of radio buttons lays its options out in, or {@code null} to follow
	 * what each field says.
	 */
	public Orientation getOrientation() {
		return _orientation;
	}

	/**
	 * The order the options are offered in, or {@code null} to follow what each field says.
	 */
	public OptionOrder getOrder() {
		return _order;
	}

	/**
	 * The labels of the options in this field, or {@code null} to follow the labels each field
	 * states.
	 */
	public LabelProvider getOptionLabels() {
		return _optionLabels;
	}

	/**
	 * Whether the list that opens on demand offers an input to filter its options by.
	 */
	public boolean hasFilter() {
		return _filter;
	}

	/**
	 * Whether the options are shown in groups, see {@link Config#getGroupBy()}.
	 */
	public boolean hasGroups() {
		return _groupBy != null;
	}

	/**
	 * A selection is made on one control, however many options it accepts.
	 *
	 * <p>
	 * The selected values are the value of the {@link SelectFieldModel} the control is bound to, so
	 * a multi-valued field is picked from in one dropdown rather than through one dropdown per
	 * value.
	 * </p>
	 */
	@Override
	public boolean editsCollections() {
		return true;
	}

	@Override
	public ReactControl createControl(ReactContext context, FieldSpec field, FieldModel model) {
		SelectFieldModel selectModel = (SelectFieldModel) model;
		// A resource provider rather than a label provider: an option is presented by its label and
		// its image, and the image is what a plain label provider cannot answer - the control drops
		// it for want of one. The two registries of LabelProviderService fall back to each other,
		// so a type registered only for its label is labelled exactly as before. Labels configured
		// here, or else the ones the source of the options states, replace the labels, the images
		// stay the ones of the options.
		LabelProvider optionLabels = _optionLabels != null ? _optionLabels : field.getOptionLabels();
		LabelProvider labels = optionLabels == null ? MetaResourceProvider.INSTANCE
			: new CombinedResourceProvider(MetaResourceProvider.INSTANCE, optionLabels);
		Comparator<?> optionOrder =
			_order == null ? field.getOptionOrder() : AttributeOptions.comparator(_order);
		// An ordered attribute keeps the order the user gives its selection; an unordered one is
		// shown in the order of its values.
		Comparator<?> valueOrder =
			valueOrder(field.getValueOrder(), field.getOptionOrder(), field.getOptionLabels());
		if (optionLabels != null) {
			optionOrder = withLabels(optionOrder, optionLabels);
		}
		SelectDisplay display = _display == null ? field.getSelectDisplay() : _display;
		Orientation orientation = _orientation == null ? field.getSelectOrientation() : _orientation;
		ReactDropdownSelectControl control = new ReactDropdownSelectControl(context, selectModel, labels,
			optionOrder, valueOrder, field.isOrdered(), display, orientation);
		if (!_filter) {
			control.setFilter(false);
		}
		if (_groupOf != null) {
			control.setGroupBy(_groupOf);
		}
		if (display.opensList()) {
			Function<String, Object> textToValue = textToValue(context, field, model);
			if (textToValue != null) {
				control.setFreeEntry(textToValue);
			}
		}
		return control;
	}

	/**
	 * The order the control created here displays the chosen values in, where the user does not
	 * arrange them.
	 *
	 * <p>
	 * An order by label configured here applies to the values as well. The values are compared by
	 * the labels they are displayed with.
	 * </p>
	 *
	 * @param fieldValueOrder
	 *        The {@link FieldSpec#getValueOrder() order of the values} of the field.
	 * @param fieldOptionOrder
	 *        The {@link FieldSpec#getOptionOrder() order of the options} of the field.
	 * @param fieldLabels
	 *        The {@link FieldSpec#getOptionLabels() labels of the options} of the field.
	 * @return The order of the values, {@code null} to display them as they are stored.
	 */
	Comparator<?> valueOrder(Comparator<?> fieldValueOrder, Comparator<?> fieldOptionOrder,
			LabelProvider fieldLabels) {
		Comparator<?> result;
		if (_order == null) {
			result = fieldValueOrder != null ? fieldValueOrder : fieldOptionOrder;
		} else {
			Comparator<?> configured = AttributeOptions.comparator(_order);
			result = configured != null ? configured : new ValueOrder();
		}
		LabelProvider labels = _optionLabels != null ? _optionLabels : fieldLabels;
		return labels == null ? result : withLabels(result, labels);
	}

	/**
	 * The labels of the chosen values separated by commas, as the control created here displays
	 * them.
	 *
	 * <p>
	 * Where the options are {@link Config#getGroupBy() grouped}, the values are written group by
	 * group: the heading of a group, followed by {@link #GROUP_HEADING_SEPARATOR} and the values of
	 * the group separated by commas. The groups are separated by {@link #GROUP_SEPARATOR} and
	 * ordered like the groups of the options: by their headings where the options are sorted by
	 * their labels, otherwise by the first value of each group among the sorted values. The values
	 * belonging to no group come last, without heading.
	 * </p>
	 */
	/**
	 * A shape showing every option does not fit a single line where it lays its options out one
	 * below the other or in blocks of their {@link Config#getGroupBy() groups}: a group of radio
	 * buttons laid out vertically, or any shape showing every option with groups. In a compact
	 * display, such a field shows its {@link #previewText(FieldSpec, Object) preview} with a button
	 * opening the control in a dialog. A dropdown and the options of a shape laid out side by side
	 * without groups fit a single line.
	 */
	@Override
	public boolean isLarge(FieldSpec field) {
		SelectDisplay display = _display == null ? field.getSelectDisplay() : _display;
		if (display == null || !display.showsAllOptions()) {
			return false;
		}
		if (_groupBy != null) {
			return true;
		}
		Orientation orientation = _orientation == null ? field.getSelectOrientation() : _orientation;
		return display == SelectDisplay.RADIO && orientation != Orientation.HORIZONTAL;
	}

	@Override
	public String previewText(FieldSpec field, Object value) {
		if (value == null) {
			return "";
		}
		LabelProvider optionLabels = _optionLabels != null ? _optionLabels : field.getOptionLabels();
		LabelProvider labels =
			MaskedValues.labels(optionLabels == null ? MetaLabelProvider.INSTANCE : optionLabels);
		List<?> values;
		if (value instanceof Collection<?> collection) {
			Comparator<?> order = field.isOrdered() ? null
				: valueOrder(field.getValueOrder(), field.getOptionOrder(), field.getOptionLabels());
			values = ValueOrder.sorted(collection, order);
		} else if (_groupOf != null) {
			values = List.of(value);
		} else {
			return ReactFieldControlProvider.firstLine(labels.getLabel(value));
		}
		CollectionLabelProvider valueList = new CollectionLabelProvider(labels, FieldControlRegistry.PREVIEW_SEPARATOR);
		if (_groupOf == null) {
			return ReactFieldControlProvider.firstLine(valueList.getLabel(values));
		}
		Comparator<?> optionOrder = _order == null ? field.getOptionOrder() : AttributeOptions.comparator(_order);
		List<OptionGroups.Group> groups = OptionGroups.group(values, _groupOf, OptionGroups.headings(),
			OptionGroups.sortsByLabel(optionOrder));
		StringBuilder result = new StringBuilder();
		for (OptionGroups.Group group : groups) {
			if (result.length() > 0) {
				result.append(GROUP_SEPARATOR);
			}
			if (group.heading() != null) {
				result.append(group.heading()).append(GROUP_HEADING_SEPARATOR);
			}
			result.append(valueList.getLabel(group.options()));
		}
		return ReactFieldControlProvider.firstLine(result.toString());
	}

	/**
	 * The given order, comparing the given labels where it compares labels: values are sorted by the
	 * labels they are displayed with, whichever labels the order was made for.
	 */
	public static Comparator<?> withLabels(Comparator<?> order, LabelProvider labels) {
		if (order instanceof LabelComparator) {
			return LabelComparator.newCachingInstance(labels);
		}
		if (order instanceof ValueOrder) {
			return new ValueOrder(labels);
		}
		return order;
	}

	/**
	 * The function making the value of the given field from a text the user entered, or
	 * {@code null} where the field accepts no free entry.
	 *
	 * <p>
	 * The {@link Config#getFreeEntry() setting of the field} overrides what it states, the
	 * {@link TLFreeEntry} annotation of the edited attribute decides the rest: free entry is on
	 * where the field switches it on, or where the field says nothing and the attribute is
	 * annotated. The value is made by the script of the field, or else by the function of the
	 * annotation, or else by reading the text as a value of the field's type.
	 * </p>
	 */
	private Function<String, Object> textToValue(ReactContext context, FieldSpec field, FieldModel model) {
		TLStructuredTypePart part = model instanceof AttributeFieldModel attribute ? attribute.getPart() : null;
		TLFreeEntry annotation = part == null ? null : part.getAnnotation(TLFreeEntry.class);
		boolean enabled = _freeEntry != null ? _freeEntry.booleanValue() : annotation != null;
		if (!enabled) {
			return null;
		}
		Function<String, Object> conversion;
		if (_create != null) {
			conversion = createScript(context, model);
		} else if (annotation != null && annotation.getCreate() != null) {
			conversion = createFunction(annotation, model);
		} else {
			conversion = TextConversion.conversion(part, field);
		}
		if (conversion == null) {
			Logger.error("The field '" + fieldName(part, field) + "' cannot accept free entry: its values cannot be"
				+ " read from a text, and no '" + FreeEntryConfig.CREATE + "' script makes a value from an entered text.",
				SelectControlProvider.class);
			return null;
		}
		if (part != null && part.isMultiple()
			&& AttributeOperations.getStorageImplementation(part) instanceof StringSetStorage) {
			return text -> checkNoSeparator(conversion.apply(text));
		}
		return conversion;
	}

	/**
	 * The {@link #_create} script as function of the entered text, evaluated for the object the
	 * given model edits at the time of the entry.
	 */
	private Function<String, Object> createScript(ReactContext context, FieldModel model) {
		List<ViewChannel> inputs;
		if (_createInputs.isEmpty()) {
			inputs = List.of();
		} else if (context instanceof ViewContext viewContext) {
			inputs = ChannelInputs.resolve(viewContext, _createInputs);
		} else {
			throw new IllegalStateException("A select whose '" + FreeEntryConfig.CREATE
				+ "' script reads the values of channels must be created in a view, but is created in: " + context);
		}
		InputValues values = ChannelInputs.values(_createInputs, inputs);
		return text -> _create.create(values, text, editedObject(model));
	}

	/**
	 * The {@link TLFreeEntry#getCreate() function of the annotation} as function of the entered
	 * text, evaluated for the object the given model edits at the time of the entry.
	 *
	 * <p>
	 * The function is instantiated when a text is entered for the first time: most fields are
	 * edited without one.
	 * </p>
	 */
	private static Function<String, Object> createFunction(TLFreeEntry annotation, FieldModel model) {
		return new Function<>() {
			private TLFreeEntry.ValueCreator _creator;

			@Override
			public Object apply(String text) {
				if (_creator == null) {
					_creator = TypedConfigUtil.createInstance(annotation.getCreate());
				}
				return _creator.createValue(text, editedObject(model));
			}
		};
	}

	/**
	 * The object the given model edits an attribute of, {@code null} for none.
	 */
	private static TLObject editedObject(FieldModel model) {
		return model instanceof AttributeFieldModel attribute ? attribute.getObject() : null;
	}

	/**
	 * Refuses a text value containing the separator of the values of an attribute that stores them
	 * as one text, see {@link StringSetStorage}.
	 */
	private static Object checkNoSeparator(Object value) {
		if (value instanceof String text && text.indexOf(StringSetStorage.VALUE_SEPARATOR) >= 0) {
			throw new TopLogicException(I18NConstants.ERROR_ENTRY_CONTAINS_SEPARATOR__TEXT.fill(text));
		}
		return value;
	}

	private static String fieldName(TLStructuredTypePart part, FieldSpec field) {
		return part != null ? TLModelUtil.qualifiedName(part) : field.getLabel();
	}

}
