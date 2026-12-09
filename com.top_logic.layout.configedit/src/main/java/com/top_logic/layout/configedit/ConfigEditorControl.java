/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.configedit;

import java.lang.annotation.Annotation;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.PropertyKind;
import com.top_logic.basic.config.annotation.Hidden;
import com.top_logic.basic.config.annotation.ReadOnly;
import com.top_logic.basic.config.annotation.TreeProperty;
import com.top_logic.basic.config.order.DefaultOrderStrategy;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.form.model.FieldMode;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.form.model.FieldModelListener;
import com.top_logic.layout.form.values.DerivedProperty;
import com.top_logic.layout.form.values.ListenerBinding;
import com.top_logic.layout.form.values.Value;
import com.top_logic.layout.form.values.edit.Labels;
import com.top_logic.layout.form.values.edit.ScriptImplementationLabels;
import com.top_logic.layout.form.values.edit.annotation.Advanced;
import com.top_logic.layout.form.values.edit.annotation.DisplayMinimized;
import com.top_logic.layout.form.values.edit.annotation.DynamicMode;
import com.top_logic.layout.form.values.edit.annotation.EntriesAsSelection;
import com.top_logic.layout.form.values.edit.annotation.Inline;
import com.top_logic.layout.form.values.edit.annotation.PropertyGroup;
import com.top_logic.layout.form.values.edit.annotation.RenderWholeLine;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.layout.LabelPosition;
import com.top_logic.layout.react.control.layout.ReactFormFieldChromeControl;
import com.top_logic.layout.react.control.layout.ReactFormGroupControl.GroupBorder;
import com.top_logic.layout.react.control.layout.ReactFormGroupControl;
import com.top_logic.layout.react.control.layout.ReactFormLayoutControl;
import com.top_logic.util.Resources;

/**
 * A {@link ReactControl} that renders a form for all PLAIN, REF, ITEM, LIST, ARRAY, and MAP
 * properties of a {@link ConfigurationItem}, plus a COMPLEX property that is
 * {@link ConfigControlService#isEditedInField(ConfigurationItem, PropertyDescriptor) edited in a
 * field} (e.g. a {@link com.top_logic.basic.util.ResKey} property).
 *
 * <p>
 * Each PLAIN/REF property, and a COMPLEX property edited in a field, is wrapped in a
 * {@link ReactFormFieldChromeControl} with label, mandatory indicator, and help text. ITEM
 * properties are rendered as collapsible {@link ReactFormGroupControl} sections containing a
 * nested {@link ConfigEditorControl} - unless the configuration writes the item as text, a
 * TL-Script expression for instance, in which case that text is edited as a field. A polymorphic
 * ITEM property, also one implemented either in Java or in TL-Script, gets a
 * {@link PolymorphicItemControl}, see
 * {@link ConfigControlService#isEditedAsText(ConfigurationItem, PropertyDescriptor)}. LIST, ARRAY,
 * and MAP properties are rendered as collapsible sections containing nested editors for each
 * element - the same editor for all three, MAP differing only in the value's shape and in being
 * unordered. DERIVED and a COMPLEX property not edited in a field are skipped.
 * </p>
 *
 * <p>
 * A LIST, ARRAY or MAP property is not displayed while it is empty and no entry could be added to
 * it, since its entries are configurations of an implementation and no implementation can be
 * chosen, see {@link PolymorphicOptions.Choices#offersNoImplementation(PropertyDescriptor)}. A
 * button adding an entry would create an entry without implementation.
 * </p>
 *
 * <p>
 * An ITEM property annotated with {@link Inline} that holds an item is rendered without a group:
 * a nested {@link ConfigEditorControl} for the item is laid out {@link #setInline(boolean) inline},
 * so that the item's fields take their places in this form among the fields of this editor. It
 * offers no type selector and no button to remove the item. An {@link Inline} property without an
 * item is rendered as without the annotation, so that the item can be created.
 * </p>
 *
 * <p>
 * The group of a LIST, ARRAY or MAP property annotated with {@link DisplayMinimized} is closed when
 * the editor is built, also if the property holds entries. It opens when an entry is added.
 * </p>
 *
 * <p>
 * A structured property - an ITEM property not edited as text, or a LIST, ARRAY or MAP property -
 * that carries an annotation mapped in the {@link ConfigControlService} is displayed by the control
 * the mapped provider creates for it, see
 * {@link ConfigControlService#createStructureControl(ReactContext, ConfigStructure)}. The property
 * is displayed as described above if no provider creates a control.
 * </p>
 *
 * <p>
 * A LIST property annotated with {@link EntriesAsSelection} is displayed without entries: each
 * property of the entry type is one field in which the values of all entries are chosen, see
 * {@link ConfigEntrySelection}.
 * </p>
 *
 * <p>
 * The properties are displayed in the order of a {@link DisplayOrder} annotation of the item's
 * interface, the same as in other configuration forms. Without one, the properties of a super
 * interface come before the ones the interface declares itself.
 * </p>
 *
 * <p>
 * The properties annotated with {@link Advanced} are displayed together in one collapsible group
 * after all other properties, in their display order. The group is closed when the editor is
 * built, also if one of its properties holds a value. A mandatory property is displayed at its
 * normal place, also if it is annotated.
 * </p>
 *
 * <p>
 * The properties that carry the same annotation marked as {@link PropertyGroup} are displayed
 * together in one collapsible group at the place of the first of them, in their display order,
 * under the label and the help text of that annotation. The annotation says whether the group is
 * closed when the editor is built, see {@link PropertyGroup#closed()}.
 * </p>
 *
 * <p>
 * A property with a {@link DynamicMode dynamic mode} is hidden or stops accepting input while its
 * mode, computed from other properties of the item, says so.
 * </p>
 */
public class ConfigEditorControl extends ReactFormLayoutControl {

	private final ConfigFieldIndex _index;

	/**
	 * Whether every field and collection action this editor builds accepts input.
	 *
	 * <p>
	 * {@code false} while a {@link ConfigFormControl}'s own edit mode is off:
	 * {@link ConfigFieldModel#setEditable(boolean)} is applied to every PLAIN/REF/COMPLEX field as
	 * it is built, and this value is passed straight into {@link ConfigListEditorControl} - which,
	 * for a LIST/ARRAY/MAP property, renders no add/remove/reorder button at all rather than a
	 * disabled one - and into {@link PolymorphicItemControl} (via
	 * {@link #createPolymorphicGroup(ReactContext, String, ConfigurationItem, PropertyDescriptor, boolean)})
	 * for a polymorphic ITEM property, whose own type selector is disabled the same way a plain
	 * field is rather than left out - the currently chosen type must stay legible even while it may
	 * not be changed. Propagated unchanged into every nested {@link ConfigEditorControl} (via
	 * {@link #createNestedEditor(ReactContext, ConfigurationItem)}) and into every nested editor a
	 * {@link ConfigListEditorControl} builds over its own entries, so a form built with
	 * {@code editable = false} stays non-editable at every nesting depth. Every constructor that
	 * predates this field defaults it to {@code true}, keeping the view designer's write-through
	 * behaviour unchanged.
	 * </p>
	 */
	private final boolean _editable;

	private final ConfigurationItem _formModel;

	/**
	 * The property whose value the edited item is, {@code null} if unknown.
	 */
	private final PropertyDescriptor _owner;

	/**
	 * How this editor displays properties of the edited item, beyond what the properties declare
	 * themselves - unlike a {@link ReadOnly} or {@link Hidden} property, which is displayed so
	 * wherever it is edited.
	 */
	private final Map<PropertyDescriptor, FieldDisplay> _displays;

	/**
	 * Creates a {@link ConfigEditorControl} for all visible properties.
	 *
	 * @param context
	 *        The React context.
	 * @param config
	 *        The configuration item to edit.
	 */
	public ConfigEditorControl(ReactContext context, ConfigurationItem config) {
		this(context, config, Collections.emptySet(), false);
	}

	/**
	 * Creates a {@link ConfigEditorControl}, hiding the given properties.
	 *
	 * @param context
	 *        The React context.
	 * @param config
	 *        The configuration item to edit.
	 * @param hiddenProperties
	 *        Properties to exclude from the form.
	 */
	public ConfigEditorControl(ReactContext context, ConfigurationItem config,
			Set<PropertyDescriptor> hiddenProperties) {
		this(context, config, hiddenProperties, false);
	}

	/**
	 * Creates a {@link ConfigEditorControl}, hiding the given properties and optionally skipping
	 * tree properties.
	 *
	 * @param context
	 *        The React context.
	 * @param config
	 *        The configuration item to edit.
	 * @param hiddenProperties
	 *        Properties to exclude from the form.
	 * @param skipTreeProperties
	 *        If {@code true}, properties annotated with {@link TreeProperty} are skipped. Use
	 *        {@code true} for top-level tree node configurations, {@code false} for nested/inline
	 *        sub-configurations.
	 */
	public ConfigEditorControl(ReactContext context, ConfigurationItem config,
			Set<PropertyDescriptor> hiddenProperties, boolean skipTreeProperties) {
		this(context, config, hiddenProperties, skipTreeProperties, null);
	}

	/**
	 * Creates a {@link ConfigEditorControl}, hiding the given properties, optionally skipping tree
	 * properties, and reporting every field it builds to the given {@link ConfigFieldIndex}.
	 *
	 * <p>
	 * Editable - see the six-argument constructor for a form that is not.
	 * </p>
	 *
	 * @param context
	 *        The React context.
	 * @param config
	 *        The configuration item to edit.
	 * @param hiddenProperties
	 *        Properties to exclude from the form.
	 * @param skipTreeProperties
	 *        If {@code true}, properties annotated with {@link TreeProperty} are skipped. Use
	 *        {@code true} for top-level tree node configurations, {@code false} for nested/inline
	 *        sub-configurations.
	 * @param index
	 *        The {@link ConfigFieldIndex} to report every built field to, or {@code null} if
	 *        nobody is collecting.
	 */
	public ConfigEditorControl(ReactContext context, ConfigurationItem config,
			Set<PropertyDescriptor> hiddenProperties, boolean skipTreeProperties, ConfigFieldIndex index) {
		this(context, config, hiddenProperties, skipTreeProperties, index, true);
	}

	/**
	 * Creates a {@link ConfigEditorControl}, hiding the given properties, optionally skipping tree
	 * properties, reporting every field it builds to the given {@link ConfigFieldIndex}, and
	 * deciding whether any of it may be changed.
	 *
	 * @param context
	 *        The React context.
	 * @param config
	 *        The configuration item to edit.
	 * @param hiddenProperties
	 *        Properties to exclude from the form.
	 * @param skipTreeProperties
	 *        If {@code true}, properties annotated with {@link TreeProperty} are skipped. Use
	 *        {@code true} for top-level tree node configurations, {@code false} for nested/inline
	 *        sub-configurations.
	 * @param index
	 *        The {@link ConfigFieldIndex} to report every built field to, or {@code null} if
	 *        nobody is collecting.
	 * @param editable
	 *        Whether the built fields and collection actions accept input - see {@link #_editable}.
	 */
	public ConfigEditorControl(ReactContext context, ConfigurationItem config,
			Set<PropertyDescriptor> hiddenProperties, boolean skipTreeProperties, ConfigFieldIndex index,
			boolean editable) {
		this(context, config, hiddenProperties, skipTreeProperties, index, editable, config);
	}

	/**
	 * Creates a {@link ConfigEditorControl} that knows what is being edited as a whole.
	 *
	 * @param formModel
	 *        The root of the configuration under edit, handed down to every field and nested editor.
	 *        An option function or mapping of a property may need it, and it cannot be found by
	 *        walking up from the property's own item - see
	 *        {@link ConfigPropertyOptions#optionProvider(ConfigurationItem, PropertyDescriptor)}. The
	 *        outermost editor is the one that knows it; the constructors above take the item they
	 *        edit, which is right for exactly that case.
	 */
	public ConfigEditorControl(ReactContext context, ConfigurationItem config,
			Set<PropertyDescriptor> hiddenProperties, boolean skipTreeProperties, ConfigFieldIndex index,
			boolean editable, ConfigurationItem formModel) {
		this(context, config, hiddenProperties, Collections.emptyMap(), skipTreeProperties, index, editable,
			formModel);
	}

	/**
	 * Creates a {@link ConfigEditorControl} displaying properties as the user interface wants them.
	 *
	 * @param displays
	 *        How to display properties of the given item, see {@link #_displays}.
	 *
	 * @see #ConfigEditorControl(ReactContext, ConfigurationItem, Set, boolean, ConfigFieldIndex,
	 *      boolean, ConfigurationItem)
	 */
	public ConfigEditorControl(ReactContext context, ConfigurationItem config,
			Set<PropertyDescriptor> hiddenProperties, Map<PropertyDescriptor, FieldDisplay> displays,
			boolean skipTreeProperties, ConfigFieldIndex index, boolean editable, ConfigurationItem formModel) {
		this(context, config, hiddenProperties, displays, skipTreeProperties, index, editable, formModel, null);
	}

	/**
	 * Creates a {@link ConfigEditorControl} for an item that is the value of the given property.
	 *
	 * @param owner
	 *        The property whose value the edited item is, {@code null} if unknown. If the item is a
	 *        script implementation of this property, its scripts are labelled and documented as
	 *        described in {@link ScriptImplementationLabels}.
	 *
	 * @see #ConfigEditorControl(ReactContext, ConfigurationItem, Set, Map, boolean,
	 *      ConfigFieldIndex, boolean, ConfigurationItem)
	 */
	public ConfigEditorControl(ReactContext context, ConfigurationItem config,
			Set<PropertyDescriptor> hiddenProperties, Map<PropertyDescriptor, FieldDisplay> displays,
			boolean skipTreeProperties, ConfigFieldIndex index, boolean editable, ConfigurationItem formModel,
			PropertyDescriptor owner) {
		super(context);
		_owner = owner;
		_index = index;
		_editable = editable;
		_formModel = formModel;
		_displays = displays;

		List<Supplier<ReactControl>> rows = new ArrayList<>();
		Map<Class<? extends Annotation>, PropertySection> groups = new HashMap<>();
		PropertySection advanced =
			new PropertySection(Resources.getInstance().getString(I18NConstants.ADVANCED), null, true);
		for (PropertyDescriptor property : displayProperties(config)) {
			if (hiddenProperties.contains(property)) {
				continue;
			}
			FieldDisplay display = _displays.get(property);
			if (display != null && !display.isVisible()) {
				continue;
			}
			// A group in a mode that does not accept input offers nothing to add or remove.
			boolean groupEditable = _editable && (display == null || display.isAccepting());
			if (!isDisplayed(config, property)) {
				continue;
			}
			if (skipTreeProperties && isTreeProperty(property)) {
				continue;
			}
			// The displays of the properties of a group are collected and added as one group below.
			Consumer<ReactControl> place;
			Class<? extends Annotation> groupType = groupOf(property);
			if (isAdvanced(property, display)) {
				place = advanced::add;
			} else if (groupType != null) {
				PropertySection group = groups.computeIfAbsent(groupType, PropertySection::new);
				if (isMandatory(property, display) && ConfigValidation.isEmpty(config.value(property))) {
					// A value the user must enter would not be seen in a closed group.
					group.open();
				}
				place = control -> {
					if (group.isEmpty()) {
						// The group stands at the place of its first property.
						rows.add(() -> group.build(context));
					}
					group.add(control);
				};
			} else {
				place = control -> rows.add(() -> control);
			}

			if (isStructured(config, property)) {
				// A provider mapped to an annotation of the property may display it in its own way.
				ConfigStructure structure =
					structure(config, property, groupEditable && !property.isInstanceValued());
				ReactControl custom = ConfigControlService.getInstance().createStructureControl(context, structure);
				if (custom == null) {
					custom = ConfigEntrySelection.createControl(context, structure);
				}
				if (custom != null) {
					place.accept(custom);
					followMode(config, property, custom, null);
					disableIfDisabled(config, property, display);
					continue;
				}
			}

			// An item the configuration writes as text - a TL-Script expression, for instance - is
			// edited as that text below, instead of as a form over its syntax tree. An item whose
			// format cannot express the value it currently holds has no such text and gets the
			// structured editor, the same as an item without a format at all. So does an item
			// implemented either in Java or in TL-Script: its implementation is chosen in the type
			// selector, see ConfigControlService#isEditedAsText.
			if (property.kind() == PropertyKind.ITEM
				&& !ConfigControlService.isEditedAsText(config, property)) {
				ConfigurationItem nested = property.getConfigurationAccess().getConfig(config.value(property));
				if (nested != null && isInline(property)) {
					// The configuration of an instance that already exists cannot be changed.
					ConfigEditorControl inline = newEditor(context, nested, Collections.emptySet(), false,
						_index, groupEditable && !property.isInstanceValued(), _formModel, property);
					inline.setInline(true);
					place.accept(inline);
					followMode(config, property, inline, null);
					disableIfDisabled(config, property, display);
				} else if (PolymorphicConfiguration.class.isAssignableFrom(property.getType())) {
					String label = resolveLabel(property);
					PolymorphicItemControl polyGroup =
						createPolymorphicGroup(context, label, config, property, groupEditable);
					polyGroup.setHeader(createGroupHeader(context, property));
					place.accept(polyGroup);
					followMode(config, property, polyGroup, null);
					disableIfDisabled(config, property, display);
				} else {
					// A read-only form has nothing to show for an item without value; an editable
					// one offers to create it, since the item could not be entered otherwise. The
					// item is edited as a list of at most one entry, so that creating and removing
					// it looks the same as for an entry of a list.
					if (nested != null || groupEditable) {
						ConfigListEditorControl itemEditor = new ConfigListEditorControl(context,
							new ConfigItemValue(config, property), PolymorphicOptions.Choices.NONE, _index,
							groupEditable, _formModel);
						// No heading of its own: the entry of the item is headed by the property
						// already, see ConfigItemValue#entryTitle(ConfigurationItem). The group only
						// gives the editor the whole row.
						ReactFormGroupControl group = new ReactFormGroupControl(
							context, null, false, false, GroupBorder.NONE, true,
							List.of(), List.of(itemEditor));
						place.accept(group);
						followMode(config, property, group, null);
						disableIfDisabled(config, property, display);
					}
				}
				continue;
			}

			if (property.kind() == PropertyKind.LIST || property.kind() == PropertyKind.ARRAY
				|| property.kind() == PropertyKind.MAP) {
				PolymorphicOptions.Choices choices = PolymorphicOptions.compute(config, property);
				if (choices.offersNoImplementation(property) && ConfigValidation.isEmpty(config.value(property))) {
					// Nothing to display, and nothing that could be added.
					continue;
				}
				// The configurations of instances that already exist cannot be changed.
				ConfigListEditorControl listEditor = new ConfigListEditorControl(context,
					new ConfigCollectionValue(config, property), choices, _index,
					groupEditable && !property.isInstanceValued(), _formModel);
				ReactFormGroupControl listGroup = collectionGroup(context, listEditor,
					createGroupHeader(context, property), isDisplayedClosed(property));
				place.accept(listGroup);
				followMode(config, property, listGroup, null);
				disableIfDisabled(config, property, display);
				continue;
			}

			ConfigFieldModel model =
				ConfigControlService.getInstance().createModel(config, property, _formModel);
			// A read-only value is displayed, but cannot be changed.
			model.setEditable(_editable && !readOnly(property));
			if (display != null) {
				model.setDisabled(display.mode() == FieldMode.DISABLED);
				if (display.mandatory()) {
					model.setMandatory(true);
				}
			}
			index(config, property, model);
			addCleanupAction(model::detach);

			ReactControl input = ConfigControlService.getInstance().createControl(context, model);

			String scriptLabel = ScriptImplementationLabels.label(_owner, config, property);
			String label = scriptLabel != null ? scriptLabel : resolveLabel(property);
			String scriptTooltip = ScriptImplementationLabels.tooltip(_owner, config, property);
			String tooltip = scriptTooltip != null ? scriptTooltip : resolveTooltip(property);

			LabelPosition labelPosition = (property.getType() == boolean.class || property.getType() == Boolean.class)
				? LabelPosition.AFTER : null;

			ReactFormFieldChromeControl chrome = new ReactFormFieldChromeControl(
				context, label, model.isMandatory(), false, null, null, labelPosition,
				rendersWholeLine(model), true, input);
			if (tooltip != null && !tooltip.isEmpty()) {
				chrome.setTooltip(tooltip, label, true);
			}
			if (!(input instanceof ReactFormFieldControl)) {
				// A form field displays the error of its model itself; any other control - an editor
				// of its own, such as the TL-Script editor - leaves that to the chrome around it.
				showErrorInChrome(model, chrome);
			}
			place.accept(chrome);
			followMode(config, property, chrome, model);
		}
		for (Supplier<ReactControl> row : rows) {
			addChild(row.get());
		}
		if (!advanced.isEmpty()) {
			addChild(advanced.build(context));
		}
	}

	/**
	 * Properties of the edited item that are displayed together under a heading of their own: the
	 * properties of a {@link PropertyGroup}, or the {@link Advanced} ones.
	 */
	private static final class PropertySection {

		private final String _label;

		private final String _help;

		private final List<ReactControl> _displays = new ArrayList<>();

		private boolean _closed;

		/**
		 * Creates a {@link PropertySection}.
		 *
		 * @param label
		 *        The heading.
		 * @param help
		 *        The help text displayed with the heading, as HTML, or {@code null}.
		 * @param closed
		 *        Whether the group is closed when the form is opened, unless it is {@link #open()
		 *        opened} for one of its properties.
		 */
		PropertySection(String label, String help, boolean closed) {
			_label = label;
			_help = help;
			_closed = closed;
		}

		/**
		 * Creates the {@link PropertySection} of the properties that carry the given annotation,
		 * which is marked as {@link PropertyGroup}.
		 */
		PropertySection(Class<? extends Annotation> groupType) {
			this(Resources.getInstance().getString(ResKey.forClass(groupType)),
				Resources.getInstance().getString(ResKey.forClass(groupType).tooltip(), null),
				groupType.getAnnotation(PropertyGroup.class).closed());
		}

		boolean isEmpty() {
			return _displays.isEmpty();
		}

		void add(ReactControl display) {
			_displays.add(display);
		}

		/** Displays the group open, because the display of one of its properties must be seen. */
		void open() {
			_closed = false;
		}

		ReactFormGroupControl build(ReactContext context) {
			ReactFormGroupControl group = new ReactFormGroupControl(context, null, true, _closed,
				GroupBorder.SUBTLE, true, List.of(), _displays);
			ReactTextControl header = new ReactTextControl(context, _label);
			header.setTooltip(_help, _label, true);
			group.setHeader(header);
			return group;
		}
	}

	/**
	 * Whether the given property holds an item or a collection of items that the form displays as a
	 * group: an ITEM property not edited as text, or a LIST, ARRAY or MAP property.
	 */
	private static boolean isStructured(ConfigurationItem config, PropertyDescriptor property) {
		switch (property.kind()) {
			case ITEM:
				return !ConfigControlService.isEditedAsText(config, property);
			case LIST:
			case ARRAY:
			case MAP:
				return true;
			default:
				return false;
		}
	}

	/**
	 * The given structured property as a provider mapped to one of its annotations receives it.
	 *
	 * @param editable
	 *        Whether the display of the property accepts changes.
	 */
	private ConfigStructure structure(ConfigurationItem config, PropertyDescriptor property, boolean editable) {
		return new ConfigStructure(config, property, _formModel, _index, editable, resolveLabel(property),
			resolveTooltip(property), (nestedContext, item, hiddenProperties) -> newEditor(nestedContext, item,
				hiddenProperties, false, _index, editable, _formModel, property));
	}

	/**
	 * The group displaying a collection: the given heading with the button adding an entry, the
	 * entries of the given editor below.
	 *
	 * <p>
	 * The group takes the whole row of the form: a collection holds whole forms, one per entry, each
	 * with its own header and actions, and a third of the row is not a place to put a form. It also
	 * keeps a collection recognizable as one section instead of a column of the surrounding grid.
	 * The button adding an entry stands next to the name of the collection, so that it is clear
	 * which collection it adds to, see {@link ConfigListEditorControl#headerAddButton()}. The button
	 * stays visible while the group is closed, so the group opens when an entry is added.
	 * </p>
	 *
	 * @param closed
	 *        Whether the group is closed when the form is opened, see
	 *        {@link #isDisplayedClosed(PropertyDescriptor)}.
	 */
	static ReactFormGroupControl collectionGroup(ReactContext context, ConfigListEditorControl listEditor,
			ReactControl header, boolean closed) {
		ReactButtonControl addButton = listEditor.headerAddButton();
		ReactFormGroupControl listGroup = new ReactFormGroupControl(
			context, null, true, closed, GroupBorder.SUBTLE, true,
			addButton == null ? List.of() : List.of(addButton), List.of(listEditor));
		listGroup.setHeader(header);
		listEditor.beforeAdd(() -> {
			if (listGroup.isCollapsed()) {
				listGroup.toggleCollapsed();
			}
		});
		return listGroup;
	}

	/**
	 * Whether the group of the given collection property is closed when the form is opened: the
	 * property is annotated with {@link DisplayMinimized}.
	 */
	static boolean isDisplayedClosed(PropertyDescriptor property) {
		DisplayMinimized annotation = annotation(property, DisplayMinimized.class);
		return annotation != null && annotation.value();
	}

	/**
	 * Whether the given property is displayed in the group of the {@link Advanced} properties.
	 *
	 * <p>
	 * A property the user must give a value for is not: a missing value would not be seen in a
	 * closed group.
	 * </p>
	 */
	private static boolean isAdvanced(PropertyDescriptor property, FieldDisplay display) {
		if (annotation(property, Advanced.class) == null) {
			return false;
		}
		return !isMandatory(property, display);
	}

	private static boolean isMandatory(PropertyDescriptor property, FieldDisplay display) {
		return property.isMandatory() || (display != null && display.mandatory());
	}

	/**
	 * The annotation of the given property that is marked as {@link PropertyGroup}: the group the
	 * property is displayed in. {@code null}, if the property is in no group.
	 */
	private static Class<? extends Annotation> groupOf(PropertyDescriptor property) {
		for (Annotation annotation : property.getLocalAnnotations()) {
			if (annotation.annotationType().isAnnotationPresent(PropertyGroup.class)) {
				return annotation.annotationType();
			}
		}
		for (PropertyDescriptor superProperty : property.getSuperProperties()) {
			Class<? extends Annotation> inherited = groupOf(superProperty);
			if (inherited != null) {
				return inherited;
			}
		}
		return null;
	}

	/**
	 * Displays the error of the given field in the given chrome, for a field whose control does not
	 * display it itself.
	 */
	private void showErrorInChrome(ConfigFieldModel model, ReactFormFieldChromeControl chrome) {
		Runnable update = () -> chrome.setError(
			model.hasError() ? Resources.getInstance().getString(model.getError()) : null);
		update.run();
		FieldModelListener listener = new FieldModelListener() {
			@Override
			public void onValueChanged(FieldModel source, Object oldValue, Object newValue) {
				// The error is reported separately.
			}

			@Override
			public void onEditabilityChanged(FieldModel source, boolean editable) {
				// An error is only shown while the field is editable, see the model.
				update.run();
			}

			@Override
			public void onValidationChanged(FieldModel source) {
				update.run();
			}
		};
		model.addListener(listener);
		addCleanupAction(() -> model.removeListener(listener));
	}

	/**
	 * Resolves the label for the given property.
	 *
	 * @param property
	 *        The property descriptor.
	 * @return The label text.
	 */
	protected String resolveLabel(PropertyDescriptor property) {
		return Labels.propertyLabel(property, false);
	}

	/**
	 * Resolves the property's tooltip HTML, derived from the getter's {@code JavaDoc}. Returned
	 * verbatim (HTML), or {@code null} if no tooltip is defined.
	 *
	 * @param property
	 *        The property descriptor.
	 */
	protected String resolveTooltip(PropertyDescriptor property) {
		return Resources.getInstance().getString(property.labelKey(null).tooltip(), null);
	}

	/**
	 * Creates a header {@link ReactTextControl} for a property group (ITEM/LIST/ARRAY), carrying
	 * the property's label and, if available, its {@code JavaDoc} tooltip.
	 */
	protected ReactTextControl createGroupHeader(ReactContext context, PropertyDescriptor property) {
		String label = resolveLabel(property);
		ReactTextControl header = new ReactTextControl(context, label);
		String tooltip = resolveTooltip(property);
		if (tooltip != null && !tooltip.isEmpty()) {
			header.setTooltip(tooltip, label, true);
		}
		return header;
	}

	/**
	 * Creates a nested {@link ConfigEditorControl} for an ITEM property value.
	 *
	 * <p>
	 * Subclasses may override this to customize the nested editor (e.g. for testing).
	 * </p>
	 *
	 * <p>
	 * Propagates {@link #_editable} unchanged, so a form built read-only stays read-only at every
	 * nesting depth.
	 * </p>
	 *
	 * @param context
	 *        The React context.
	 * @param nested
	 *        The nested configuration item to edit.
	 * @return A new editor control for the nested item.
	 */
	protected ConfigEditorControl createNestedEditor(ReactContext context, ConfigurationItem nested) {
		return createNestedEditor(context, nested, null);
	}

	/**
	 * Creates a nested {@link ConfigEditorControl} for the value of the given ITEM property.
	 *
	 * @param owner
	 *        The property whose value the nested item is, {@code null} if unknown.
	 *
	 * @see #createNestedEditor(ReactContext, ConfigurationItem)
	 */
	protected ConfigEditorControl createNestedEditor(ReactContext context, ConfigurationItem nested,
			PropertyDescriptor owner) {
		return newEditor(context, nested, Collections.emptySet(), false, _index, _editable, _formModel, owner);
	}

	/**
	 * The seam a test double replaces to build a differently configured nested editor (e.g. one
	 * that bypasses {@link Labels}/{@link Resources} for testing) - constructs an editor, deciding
	 * nothing.
	 *
	 * <p>
	 * Kept separate from {@link #createNestedEditor(ReactContext, ConfigurationItem)} so that
	 * method's decision - which properties to hide, whether to skip tree properties, which
	 * {@link ConfigFieldIndex} to hand down, and whether the nested editor accepts input - is real
	 * production logic a test exercises too, rather than something a test double silently replaces
	 * along with the construction itself.
	 * </p>
	 *
	 * @param context
	 *        The React context.
	 * @param config
	 *        The configuration item to edit.
	 * @param hiddenProperties
	 *        Properties to exclude from the form.
	 * @param skipTreeProperties
	 *        If {@code true}, properties annotated with {@link TreeProperty} are skipped.
	 * @param index
	 *        The {@link ConfigFieldIndex} to report every built field to, or {@code null} if
	 *        nobody is collecting.
	 * @param editable
	 *        Whether the built editor's fields and collection actions accept input.
	 * @param owner
	 *        The property whose value the given item is, {@code null} if unknown.
	 * @return A new editor control.
	 */
	protected ConfigEditorControl newEditor(ReactContext context, ConfigurationItem config,
			Set<PropertyDescriptor> hiddenProperties, boolean skipTreeProperties, ConfigFieldIndex index,
			boolean editable, ConfigurationItem formModel, PropertyDescriptor owner) {
		return new ConfigEditorControl(context, config, hiddenProperties, Collections.emptyMap(),
			skipTreeProperties, index, editable, formModel, owner);
	}

	/**
	 * Creates the {@link PolymorphicItemControl} for a polymorphic ITEM property.
	 *
	 * <p>
	 * Subclasses may override this to customize the polymorphic editor (e.g. for testing).
	 * </p>
	 *
	 * @param context
	 *        The React context.
	 * @param label
	 *        The group label.
	 * @param parentConfig
	 *        The parent configuration item.
	 * @param property
	 *        The polymorphic ITEM property.
	 * @param editable
	 *        Whether the built control's type selector accepts a change.
	 * @return A new polymorphic item control.
	 */
	protected PolymorphicItemControl createPolymorphicGroup(ReactContext context, String label,
			ConfigurationItem parentConfig, PropertyDescriptor property, boolean editable) {
		return new PolymorphicItemControl(context, label, parentConfig, property,
			(nestedContext, nested) -> createNestedEditor(nestedContext, nested, property), editable, _index);
	}

	/**
	 * Whether a {@link ConfigEditorControl} over the given item displays anything at all.
	 *
	 * <p>
	 * An item without a {@link #isDisplayed(ConfigurationItem, PropertyDescriptor) displayed}
	 * property is shown as an empty form, which has nothing to offer for editing either.
	 * </p>
	 *
	 * @param config
	 *        The item to display.
	 * @return Whether the item has a property the editor displays.
	 */
	public static boolean hasDisplayedProperty(ConfigurationItem config) {
		for (PropertyDescriptor property : displayProperties(config)) {
			if (isDisplayed(config, property)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Whether a {@link ConfigEditorControl} displays the given property of the given item, unless a
	 * form hides it in particular.
	 *
	 * <p>
	 * Not displayed are a {@link Hidden} property, a {@link PropertyKind#DERIVED derived} one and a
	 * {@link PropertyKind#COMPLEX complex} one not
	 * {@link ConfigControlService#isEditedInField(ConfigurationItem, PropertyDescriptor) edited in a
	 * field}.
	 * </p>
	 *
	 * @param config
	 *        The item holding the property.
	 * @param property
	 *        The property to display.
	 * @return Whether the editor has a field or a group for the property.
	 */
	public static boolean isDisplayed(ConfigurationItem config, PropertyDescriptor property) {
		return isSupportedKind(config, property) && !isHidden(property);
	}

	/**
	 * Whether the given property is rendered as a field in this form.
	 *
	 * <p>
	 * {@link PropertyKind#PLAIN}, {@link PropertyKind#REF}, {@link PropertyKind#ITEM},
	 * {@link PropertyKind#LIST}, {@link PropertyKind#ARRAY}, and {@link PropertyKind#MAP} are
	 * always supported - LIST, ARRAY, and MAP are the same sequence-of-elements editor, differing
	 * only in the value's shape and, for MAP, in being unordered. An ITEM is a nested form, except
	 * when the configuration writes it as text: such an item's value
	 * {@link ConfigControlService#hasTextForm(ConfigurationItem, PropertyDescriptor) has a text
	 * form} and is edited as that text, by the same service the other fields go through. A
	 * {@link PropertyKind#COMPLEX} property - e.g. a {@link com.top_logic.basic.util.ResKey}
	 * property, whose type carries both a {@code @Format} and a {@code ConfigurationValueBinding} -
	 * is supported only when it is
	 * {@link ConfigControlService#isEditedInField(ConfigurationItem, PropertyDescriptor) edited in
	 * a field}, by a control claiming its typed value or as the text of its value: exactly the
	 * subset
	 * {@link ConfigControlService#createModel(ConfigurationItem, PropertyDescriptor)} and
	 * {@link ConfigControlService#createControl(ReactContext, ConfigFieldModel)} accept.
	 * Admitting more here would hand them a property they reject with an
	 * {@link IllegalArgumentException}.
	 * </p>
	 *
	 * @param config
	 *        The configuration item holding the property - a format answers for the value the
	 *        property currently holds, so the item is part of the question.
	 */
	private static boolean isSupportedKind(ConfigurationItem config, PropertyDescriptor property) {
		PropertyKind kind = property.kind();
		return kind == PropertyKind.PLAIN || kind == PropertyKind.REF || kind == PropertyKind.ITEM
			|| kind == PropertyKind.LIST || kind == PropertyKind.ARRAY || kind == PropertyKind.MAP
			|| (kind == PropertyKind.COMPLEX && ConfigControlService.isEditedInField(config, property));
	}

	/**
	 * Lets the given display of a property follow the property's {@link DynamicMode dynamic mode},
	 * if it has one.
	 *
	 * <p>
	 * The mode is computed from other properties of the configuration, so it changes while the user
	 * edits those: an {@link FieldMode#INVISIBLE invisible} or {@link FieldMode#BLOCKED blocked}
	 * property is hidden, and the field of a property in a mode that does not accept input -
	 * {@link FieldMode#DISABLED disabled} or immutable - stops accepting it. A group of an ITEM or a
	 * collection property is only hidden: its nested editors decide their editability when they are
	 * built.
	 * </p>
	 *
	 * <p>
	 * The subscription lasts as long as this editor, like the field model it may switch.
	 * </p>
	 *
	 * @param config
	 *        The configuration item holding the property.
	 * @param display
	 *        The control displaying the property - its field chrome or its group.
	 * @param model
	 *        The field model of the property, or {@code null} for a group.
	 */
	private void followMode(ConfigurationItem config, PropertyDescriptor property, ReactControl display,
			ConfigFieldModel model) {
		DerivedProperty<FieldMode> provider = ConfigPropertyOptions.modeProvider(_formModel, property);
		if (provider == null) {
			return;
		}
		Value<FieldMode> mode = provider.getValue(config);
		applyMode(mode.get(), property, display, model);
		ListenerBinding binding = mode.addListener(sender -> applyMode(mode.get(), property, display, model));
		addCleanupAction(binding::close);
	}

	private void applyMode(FieldMode mode, PropertyDescriptor property, ReactControl display, ConfigFieldModel model) {
		boolean hidden = mode == FieldMode.INVISIBLE || mode == FieldMode.BLOCKED;
		if (display instanceof ReactFormFieldChromeControl chrome) {
			// A field hides itself through its own visibility, which is what the client reads.
			chrome.setVisible(!hidden);
		} else {
			display.setHidden(hidden);
		}
		if (model != null) {
			boolean accepting = mode == null || mode == FieldMode.ACTIVE;
			model.setEditable(_editable && !readOnly(property) && accepting);
		}
	}

	/**
	 * Reports a field to the {@link ConfigFieldIndex} this editor was given, if it was given one.
	 *
	 * <p>
	 * Nobody collects fields unless something is validating - the view designer and every nested
	 * editor built without one pass {@code null}. The check lives here, once, rather than at every
	 * place a field is built.
	 * </p>
	 *
	 * <p>
	 * The registration lasts exactly as long as the field does: it is taken back when this editor
	 * is disposed, on the same {@link #addCleanupAction(Runnable) cleanup} the field model's own
	 * {@link ConfigFieldModel#detach() detach} rides on. An editor is discarded and rebuilt for
	 * reasons the {@link ConfigFieldIndex}'s owner never hears about - a
	 * {@link ConfigListEditorControl} rebuilds on every add, remove and move - so a registration
	 * that outlived its field would leave the index answering for something no longer on screen.
	 * </p>
	 */
	private void index(ConfigurationItem item, PropertyDescriptor property, ConfigFieldModel model) {
		if (_index != null) {
			_index.register(item, property, model);
			addCleanupAction(() -> _index.unregister(item, property));
		}
	}

	/**
	 * Whether the field of the given model takes the whole row of the form instead of a column.
	 *
	 * <p>
	 * As in a form the {@link com.top_logic.layout.form.values.edit.EditorFactory} builds, the
	 * property, or else the type of its value, may be annotated with {@link RenderWholeLine} - a
	 * TL-Script expression, for instance, whose type declares that its text needs the width.
	 * Without such an annotation, the provider of the
	 * field's control decides, see {@link ConfigControlService#rendersWholeLine(ConfigFieldModel)}:
	 * a control editing a text that spans several lines takes the whole row.
	 * </p>
	 */
	private static boolean rendersWholeLine(ConfigFieldModel model) {
		PropertyDescriptor property = model.getProperty();
		RenderWholeLine annotation = annotation(property, RenderWholeLine.class);
		if (annotation == null) {
			ConfigurationDescriptor valueDescriptor = property.getValueDescriptor();
			if (valueDescriptor != null) {
				annotation =
					ConfigPropertyOptions.customizations().getAnnotation(valueDescriptor, RenderWholeLine.class);
			}
		}
		if (annotation != null) {
			return annotation.value();
		}
		return ConfigControlService.getInstance().rendersWholeLine(model);
	}

	/**
	 * Whether the item of the given ITEM property is displayed without a group, see
	 * {@link Inline}.
	 */
	private static boolean isInline(PropertyDescriptor property) {
		return annotation(property, Inline.class) != null;
	}

	private static boolean isHidden(PropertyDescriptor property) {
		Hidden annotation = annotation(property, Hidden.class);
		return annotation != null && annotation.value();
	}

	/**
	 * Whether the field of the given property displays its value without accepting a change: the
	 * property is {@link ReadOnly}, or {@link FieldMode#IMMUTABLE immutable} in this editor.
	 */
	private boolean readOnly(PropertyDescriptor property) {
		FieldDisplay display = _displays.get(property);
		return isReadOnly(property) || (display != null && display.mode() == FieldMode.IMMUTABLE);
	}

	/**
	 * Displays the fields inside the group of the given property as
	 * {@link FieldMode#DISABLED disabled}, if that is the property's display.
	 *
	 * <p>
	 * The group is built without accepting input already, so that it offers nothing to add or
	 * remove; its fields would show their values only. Disabling them shows them as inputs that
	 * cannot be used instead. They are found through the {@link ConfigFieldIndex} by the items
	 * the property holds: a group not accepting input is never rebuilt, so the fields found are
	 * the ones displayed. Without an index, the fields keep showing their values only.
	 * </p>
	 */
	private void disableIfDisabled(ConfigurationItem config, PropertyDescriptor property, FieldDisplay display) {
		if (display == null || display.mode() != FieldMode.DISABLED || _index == null) {
			return;
		}
		Set<ConfigurationItem> items = Collections.newSetFromMap(new IdentityHashMap<>());
		collectItems(config.value(property), items);
		for (ConfigurationItem item : items) {
			for (ConfigFieldModel field : _index.fieldsOf(item)) {
				field.setDisabled(true);
			}
		}
	}

	/**
	 * Puts the given field before the fields of the properties, so that it is laid out with them.
	 *
	 * <p>
	 * For a field this editor does not create itself: the type selector of an entry, which chooses
	 * the configuration interface of the item rather than a value of one of its properties.
	 * </p>
	 */
	public void addLeadingField(ReactControl field) {
		List<ReactControl> children = new ArrayList<>(getChildren());
		children.add(0, field);
		replaceChildren(children);
	}

	/**
	 * The properties of the given item in the order they are displayed.
	 *
	 * @see DisplayOrder
	 */
	static List<PropertyDescriptor> displayProperties(ConfigurationItem config) {
		return new DefaultOrderStrategy.Collector(ConfigPropertyOptions.customizations(), config.descriptor())
			.collect();
	}

	/**
	 * Adds the items the given property value holds, and all items nested in them, to the given
	 * set.
	 */
	private static void collectItems(Object value, Set<ConfigurationItem> items) {
		if (value instanceof ConfigurationItem item) {
			if (!items.add(item)) {
				return;
			}
			for (PropertyDescriptor nested : item.descriptor().getProperties()) {
				switch (nested.kind()) {
					case ITEM:
					case LIST:
					case ARRAY:
					case MAP:
						collectItems(item.value(nested), items);
						break;
					default:
						break;
				}
			}
		} else if (value instanceof Collection<?> collection) {
			for (Object entry : collection) {
				collectItems(entry, items);
			}
		} else if (value instanceof Map<?, ?> map) {
			collectItems(map.values(), items);
		} else if (value instanceof Object[] array) {
			collectItems(Arrays.asList(array), items);
		}
	}

	/**
	 * Whether the given property's value cannot be changed.
	 */
	private static boolean isReadOnly(PropertyDescriptor property) {
		return annotation(property, ReadOnly.class) != null;
	}

	/**
	 * The given annotation of the property, of the property it overrides, or of its value type.
	 *
	 * <p>
	 * Resolved through the {@link ConfigPropertyOptions#customizations() customizations of the
	 * application}, as the {@link com.top_logic.layout.form.values.edit.EditorFactory} does: an
	 * annotation given there for the property takes precedence over the one in code. A configuration overriding a property of its base
	 * configuration - narrowing the implementation class of a
	 * {@link com.top_logic.basic.config.PolymorphicConfiguration PolymorphicConfiguration}, for
	 * instance - repeats neither the documentation nor the annotations of the declaration it
	 * overrides, so an annotation is also looked up along that chain.
	 * </p>
	 */
	private static <T extends java.lang.annotation.Annotation> T annotation(PropertyDescriptor property,
			Class<T> annotationType) {
		return ConfigPropertyOptions.customizations().getAnnotation(property, annotationType);
	}

	/**
	 * Whether the given property holds the children of the item in the design tree, see
	 * {@link TreeProperty}.
	 */
	public static boolean isTreeProperty(PropertyDescriptor property) {
		TreeProperty annotation = annotation(property, TreeProperty.class);
		return annotation != null && annotation.value();
	}

}
