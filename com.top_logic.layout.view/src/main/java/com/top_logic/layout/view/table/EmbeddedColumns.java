/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Function;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.view.I18NConstants;
import com.top_logic.layout.view.channel.ChannelCondition;
import com.top_logic.layout.view.channel.ChannelInputs;
import com.top_logic.layout.view.channel.InputFunction;
import com.top_logic.layout.view.channel.InputRef;
import com.top_logic.layout.view.channel.InputScript;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.layout.view.channel.Inputs;
import com.top_logic.layout.view.channel.ItemFunction;
import com.top_logic.layout.view.channel.Supplies;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.security.ModelAccessPolicy;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.util.TLModelNamingConvention;
import com.top_logic.model.util.TLModelPartRef;
import com.top_logic.table.CellExistence;
import com.top_logic.table.SortColumn;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;

/**
 * The {@code <embedded-columns>} of a table: the columns of an object the row points to, shown as
 * columns of the row.
 *
 * <p>
 * A table of tickets shows the name and the mail address of the assignee without saying a second
 * time how a person is displayed: it embeds the columns of the assignee, and each of them reads its
 * value from the person the row points to. The embedded object is reached either by naming the
 * {@link Config#getReference() reference} leading to it - a whole path of references, where it is
 * further away - or by a {@link Config#getObject() function} computing it, for an object no single
 * reference leads to.
 * </p>
 *
 * <p>
 * What is embedded are column declarations of any kind, resolved against the type of the embedded
 * object exactly as the columns of a table over that object would be - including the columns the
 * embedded type offers in addition (its remaining attributes, and the type of the embedded object
 * where it can be of several), and another embedding one step further. An embedding declaring
 * nothing shows the main properties of the embedded type, so naming the reference is all it takes.
 * </p>
 *
 * <p>
 * The embedded columns are named and labelled after the path leading to them, so that the name of
 * the row and the name of the assignee stay apart in the header and in the column selection. Where
 * a row reaches several objects - over a reference holding more than one, or through a function
 * yielding a collection of them - a cell shows the value of each of them.
 * </p>
 */
@InApp
public class EmbeddedColumns implements ColumnDeclaration {

	/** The tag the columns of a referenced object are embedded with. */
	public static final String TAG_NAME = "embedded-columns";

	/** Separates the path of an embedding from the name of an embedded column. */
	private static final char NAME_SEPARATOR = '.';

	/**
	 * Configuration of an {@link EmbeddedColumns}.
	 */
	@TagName(TAG_NAME)
	public interface Config
			extends ColumnDeclaration.Config<EmbeddedColumns>, ColumnsConfig, Inputs, ExistsIfConfig {

		/** Configuration name for {@link #getReference()}. */
		String REFERENCE = "reference";

		/** Configuration name for {@link #getName()}. */
		String NAME = "name";

		/** Configuration name for {@link #getType()}. */
		String TYPE = "type";

		/** Configuration name for {@link #getObject()}. */
		String OBJECT = "object";

		/** Configuration name for {@link #getMultiple()}. */
		String MULTIPLE = "multiple";

		/** Configuration name for {@link #getLabel()}. */
		String LABEL = "label";

		@Override
		@ClassDefault(EmbeddedColumns.class)
		Class<? extends EmbeddedColumns> getImplementationClass();

		/**
		 * The reference leading from the row to the embedded object.
		 *
		 * <p>
		 * A path of reference names separated by dots reaches an object further away, each step
		 * resolved in the type the step before it leads to. A step holding several objects makes
		 * every embedded column show the value of each of them.
		 * </p>
		 *
		 * <p>
		 * Either the reference leading to the embedded object is named here, or the object is
		 * computed by a function and its type declared.
		 * </p>
		 */
		@Name(REFERENCE)
		@Nullable
		String getReference();

		/**
		 * The name the embedded columns are named after, or unset to name them after the reference
		 * leading to them.
		 *
		 * <p>
		 * It is what the names of the embedded columns start with, so that a column of the embedded
		 * object and one of the row itself stay apart. A computed embedding has no reference to
		 * take it from and declares it.
		 * </p>
		 */
		@Name(NAME)
		@Nullable
		String getName();

		/**
		 * The type of the computed object, deciding which columns it is embedded with.
		 *
		 * <p>
		 * Declared together with the function computing the object; an embedding naming a reference
		 * takes the type from that reference.
		 * </p>
		 */
		@Name(TYPE)
		@Nullable
		TLModelPartRef getType();

		/**
		 * The expression computing the embedded object of a row.
		 *
		 * <p>
		 * The expression sees the row as the variable {@value RowAsConfig#DEFAULT_ROW_AS}, or by the
		 * name the table gives it with {@value RowAsConfig#ROW_AS}, and the values of the
		 * {@link #getInputs() inputs} as variables named after their channels or by their
		 * <code>as</code> names. It yields the one object whose columns are embedded, of the
		 * declared type.
		 * </p>
		 */
		@Name(OBJECT)
		@Nullable
		@Supplies(value = RowAsConfig.DEFAULT_ROW_AS, renamedBy = RowAsConfig.ROW_AS)
		PolymorphicConfiguration<? extends ItemFunction> getObject();

		/**
		 * Whether the {@link #getObject()} function yields a collection of objects rather than a
		 * single one.
		 *
		 * <p>
		 * Every embedded column then shows the value of each of them, exactly as it does where a
		 * reference on the path holds several objects. An embedding naming a reference takes this
		 * from the path.
		 * </p>
		 */
		@Name(MULTIPLE)
		boolean getMultiple();

		/**
		 * What the header of every embedded column starts with, or unset to take it from the labels
		 * of the references leading to the embedded object.
		 *
		 * <p>
		 * The label of an embedded column is this prefix and the column's own label, so that the
		 * name of the row and the name of the assignee read differently. A computed embedding has
		 * no reference to take the prefix from and declares it.
		 * </p>
		 */
		@Name(LABEL)
		ResKey getLabel();

		/**
		 * The condition under which the embedded columns exist for the table: an expression
		 * yielding a boolean.
		 *
		 * <p>
		 * The condition applies to every embedded column, the ones the embedded type offers in
		 * addition included. An embedded declaration may state a condition of its own; its columns
		 * exist only where both hold. While a column does not exist, it is neither displayed nor
		 * offered in the column selection. The condition is followed: as soon as one of the
		 * channels it reads takes a new value, the columns appear or disappear, without the table
		 * being built again.
		 * </p>
		 *
		 * <p>
		 * The expression sees the values of the {@link #getInputs() inputs} of the embedding as
		 * variables named after their channels or by their <code>as</code> names. It sees no row.
		 * Nothing at all counts as <code>false</code>. Unset (the default), the embedded columns
		 * exist as far as their own declarations say.
		 * </p>
		 */
		@Override
		@Name(EXISTS_IF)
		PolymorphicConfiguration<? extends InputFunction> getExistsIf();

	}

	/**
	 * The object an {@link EmbeddedColumns} embeds the columns of, as far as it is known before the
	 * table has rows.
	 *
	 * @param type
	 *        The type of the embedded object, or {@code null} when it is unknown - the row type is
	 *        then unknown as well and nothing can be resolved about the embedded columns.
	 * @param navigation
	 *        Reads the embedded object from a row, yielding {@code null} where the row leads
	 *        nowhere and a collection where the path leads over a reference holding several
	 *        objects.
	 * @param multiple
	 *        Whether a row reaches several embedded objects, so that every embedded column shows a
	 *        collection of values.
	 * @param prefix
	 *        What the header of every embedded column starts with.
	 */
	private record Target(TLStructuredType type, Function<Object, Object> navigation, boolean multiple,
			ResKey prefix) {
		// Pure value type.
	}

	private final List<String> _path;

	private final String _name;

	private final TLModelPartRef _typeRef;

	private final ItemFunction _object;

	private final boolean _multiple;

	private final List<InputRef> _inputs;

	private final ResKey _label;

	private final List<ColumnDeclaration> _columns;

	/** The compiled {@link Config#getExistsIf() existence condition}, {@code null} for none. */
	private final InputFunction _existsIf;

	/** The inputs whose values the {@link #_existsIf} sees, empty without one. */
	private final List<InputRef> _existsInputs;

	/**
	 * Creates an {@link EmbeddedColumns} from configuration.
	 */
	@CalledByReflection
	public EmbeddedColumns(InstantiationContext context, Config config) {
		String reference = config.getReference();
		_path = reference == null ? List.of() : List.of(reference.split("\\" + NAME_SEPARATOR));
		_typeRef = config.getType();
		_object = context.getInstance(config.getObject());
		_multiple = config.getMultiple();
		_inputs = config.getInputs();
		_label = config.getLabel();
		_columns = ColumnDeclarations.instantiate(context, config);
		_name = config.getName() != null ? config.getName() : reference;
		_existsIf = context.getInstance(config.getExistsIf());
		_existsInputs = _existsIf != null
			? InputScript.inputs(config, config.descriptor().getProperty(Config.EXISTS_IF)) : List.of();

		checkTarget(context, config, reference);
	}

	/**
	 * Reports an embedding that does not say which object it embeds the columns of: the reference
	 * leading to it, or a function computing it together with its type - one of the two, and a name
	 * and a label for the computed one, which has no reference to take them from.
	 */
	private void checkTarget(InstantiationContext context, Config config, String reference) {
		boolean computed = _typeRef != null || _object != null;
		if (reference != null) {
			if (computed) {
				context.error("Embedded columns are reached either through a reference or through a"
					+ " computed object, not both: '" + reference + "'.");
			}
			if (_multiple) {
				context.error("The path says how many objects it reaches, so '" + Config.MULTIPLE
					+ "' is declared only by a computed embedding: '" + reference + "'.");
			}
			return;
		}
		if (!computed) {
			context.error("Embedded columns must say which object they show: name the '"
				+ Config.REFERENCE + "' leading to it, or compute it with '" + Config.OBJECT
				+ "' and declare its '" + Config.TYPE + "'.");
			return;
		}
		if (_typeRef == null || _object == null) {
			context.error("A computed embedding needs both the function computing the object ('"
				+ Config.OBJECT + "') and its type ('" + Config.TYPE + "').");
		}
		if (config.getName() == null) {
			context.error("A computed embedding has no reference to name its columns after and needs a '"
				+ Config.NAME + "'.");
		}
		if (_label == null) {
			context.error("A computed embedding has no reference to label its columns after and needs a '"
				+ Config.LABEL + "'.");
		}
	}

	@Override
	public List<String> declaredNames() {
		List<String> result = new ArrayList<>();
		for (String name : ColumnDeclarations.declaredNames(_columns)) {
			result.add(embeddedName(name));
		}
		return result;
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * The channels the computed object is read with, the ones the
	 * {@link Config#getExistsIf() existence condition} reads, and the ones the embedded
	 * declarations read.
	 * </p>
	 */
	@Override
	public List<InputRef> inputs() {
		List<InputRef> result = new ArrayList<>(_inputs);
		result.addAll(_existsInputs);
		result.addAll(ColumnDeclarations.inputs(_columns));
		return result;
	}

	@Override
	public List<SortColumn> defaultSort() {
		List<SortColumn> result = new ArrayList<>();
		for (ColumnDeclaration column : _columns) {
			for (SortColumn sort : column.defaultSort()) {
				result.add(new SortColumn(embeddedName(sort.column()), sort.ascending()));
			}
		}
		return result;
	}

	@Override
	public List<ColumnSetup> resolve(ColumnResolution scope) {
		Target target = target(scope);
		ColumnResolution embedded = new ColumnResolution(target.type(), scope.context());
		List<ColumnDeclaration> displayed =
			_columns.isEmpty() ? ColumnDeclarations.mainColumns(target.type()) : _columns;

		ChannelCondition exists = AbstractColumnDeclaration.exists(_existsIf, _existsInputs, scope);

		List<ColumnSetup> result = new ArrayList<>();
		for (ColumnSetup setup : ColumnDeclarations.resolve(displayed, embedded)) {
			result.add(embed(setup, target).existingIf(exists));
		}
		List<ColumnDeclaration> offered =
			ColumnDeclarations.offeredColumns(ColumnDeclarations.declaredNames(displayed), embedded.rowTypes());
		for (ColumnSetup setup : ColumnDeclarations.resolve(offered, embedded)) {
			result.add(embed(setup, target).existingIf(exists));
		}
		return result;
	}

	/**
	 * The column showing what the given column of the embedded object shows, as a column of the
	 * row: named and labelled after the path leading to the embedded object, reading its value
	 * through that path, and displayed but not edited - an embedded object is shown through the
	 * row, and what it holds is changed where that object itself is edited. It orders its values
	 * as the embedded column does, and does not sort where the embedded column does not; a column
	 * collecting the values of several objects orders those collections
	 * {@link ColumnSetup#elementwise(Comparator) element by element} by the same comparator. It
	 * exists where the embedded column does, has a cell for a row where the embedded column has one
	 * for the embedded object, and its heading is the {@link ColumnSetup#header()
	 * heading} of the embedded column. The command of its cells sees the embedded object as its row.
	 *
	 * @param setup
	 *        The column as the embedded object's own table would show it.
	 * @param target
	 *        The embedded object the column reads through.
	 */
	private ColumnSetup embed(ColumnSetup setup, Target target) {
		Function<Object, Object> navigation = target.navigation();
		Function<Object, Object> embedded = setup.value();
		Function<List<Object>, Object> aggregate = setup.aggregate();
		Comparator<Object> comparator = setup.comparator();

		return new ColumnSetup(
			embeddedName(setup.name()),
			I18NConstants.EMBEDDED_COLUMN_LABEL__PREFIX_COLUMN.fill(target.prefix(), setup.label()),
			target.multiple() ? setup.type().collected() : setup.type().reachedOver(navigation),
			row -> values(navigation.apply(row), embedded),
			setup.viewContext(),
			setup.binding(),
			setup.width(),
			null,
			aggregate == null ? null : rows -> aggregate.apply(objects(rows, navigation)),
			comparator != null && target.multiple() ? ColumnSetup.elementwise(comparator) : comparator,
			setup.hiddenByDefault(),
			setup.export(),
			embeddedCellFunction(setup.tooltip(), navigation),
			embeddedCellFunction(setup.cellClass(), navigation),
			embeddedCellFunction(setup.cellRole(), navigation),
			setup.display(),
			setup.sortable(),
			setup.align(),
			setup.exists(),
			embeddedExistence(setup.cellExists(), navigation),
			setup.header(),
			setup.released(),
			setup.emptyGroupLabel(),
			setup.mismatches(),
			setup.onActivate() == null ? null : setup.onActivate().embedded(navigation));
	}

	/**
	 * A function of a cell of an embedded column - its tooltip, its CSS class, its color role: the
	 * function of the embedded declaration, seeing the embedded object as its row; {@code null}
	 * where the embedded declaration has none.
	 */
	private static <T> BiFunction<Object, Object, T> embeddedCellFunction(
			BiFunction<Object, Object, T> function, Function<Object, Object> navigation) {
		if (function == null) {
			return null;
		}
		return (row, value) -> function.apply(row == null ? null : navigation.apply(row), value);
	}

	/**
	 * Whether an embedded column has a cell for a row: where the embedded declaration has one for
	 * the embedded object, or for at least one of several; {@code null} where it has one for every
	 * object. A row reaching no object, or one the user may not read, has a cell.
	 */
	private static CellExistence<Object> embeddedExistence(CellExistence<Object> existence,
			Function<Object, Object> navigation) {
		if (existence == null) {
			return null;
		}
		return row -> {
			Object target = navigation.apply(row);
			Collection<?> objects = target instanceof Collection<?> targets ? targets : Collections.singletonList(target);
			return objects.isEmpty() || objects.stream().anyMatch(
				object -> object == null || ColumnProviderService.isUnreadable(object) || existence.cellExists(object));
		};
	}

	/** The name of an embedded column, under the path leading to the object it shows. */
	private String embeddedName(String name) {
		return _name + NAME_SEPARATOR + name;
	}

	/**
	 * What the given embedded object holds for an embedded column: the value the column reads, the
	 * collection of those values where the row reaches several objects, and nothing where it
	 * reaches none.
	 *
	 * <p>
	 * Where the path passes a reference the user may not read, the
	 * {@link ColumnProviderService#UNREADABLE} marker stands for what lies behind it: the cell, or
	 * the element of a collected cell, shows the placeholder.
	 * </p>
	 *
	 * @param target
	 *        The embedded object of one row, a collection of them, or {@code null}.
	 * @param value
	 *        Reads the cell value from the embedded object.
	 */
	private static Object values(Object target, Function<Object, Object> value) {
		if (target == null || ColumnProviderService.isUnreadable(target)) {
			return target;
		}
		if (target instanceof Collection<?> targets) {
			List<Object> result = new ArrayList<>(targets.size());
			for (Object object : targets) {
				if (object == null) {
					continue;
				}
				collect(result, ColumnProviderService.isUnreadable(object) ? object : value.apply(object));
			}
			return result;
		}
		return value.apply(target);
	}

	/**
	 * The embedded objects of the given rows, which an embedded column aggregates over: what its
	 * own table would aggregate over, reached through the path.
	 *
	 * @param rows
	 *        The member rows of the group the column computes its cell for.
	 * @param navigation
	 *        Reads the embedded object from a row.
	 */
	private static List<Object> objects(List<Object> rows, Function<Object, Object> navigation) {
		List<Object> result = new ArrayList<>(rows.size());
		for (Object row : rows) {
			collect(result, navigation.apply(row));
		}
		// What lies behind a reference the user may not read takes no part in the aggregate.
		result.removeIf(ColumnProviderService::isUnreadable);
		return result;
	}

	/**
	 * The object an embedding shows the columns of, resolved against the rows of the table.
	 *
	 * @param scope
	 *        What the columns are resolved against.
	 */
	private Target target(ColumnResolution scope) {
		if (_path.isEmpty()) {
			return computedTarget(scope);
		}
		return navigatedTarget(scope);
	}

	/**
	 * The object the declared path of references leads to, and the navigation reading it from a
	 * row.
	 *
	 * <p>
	 * A step naming something the type at hand does not hold, or holds as something other than a
	 * reference, is reported: such a path would show empty cells and nothing would say why. The
	 * first step is taken at the first row type holding it, see
	 * {@link ColumnResolution#typeHolding(String)}, and labelled for all of them, see
	 * {@link ColumnDeclarations#attributeLabel(Collection, String)}.
	 * </p>
	 */
	private Target navigatedTarget(ColumnResolution scope) {
		TLStructuredType type = firstStepType(scope);
		Function<Object, Object> navigation = Function.identity();
		boolean multiple = false;
		ResKey prefix = null;
		for (String step : _path) {
			ResKey stepLabel = ResKey.text(step);
			if (type != null) {
				TLStructuredTypePart part = type.getPart(step);
				if (part == null) {
					throw new IllegalStateException("The embedded columns of '" + _name
						+ "' navigate over '" + step + "', which " + type + " does not hold.");
				}
				if (!(part instanceof TLReference reference)) {
					throw new IllegalStateException("The embedded columns of '" + _name
						+ "' navigate over '" + step + "', which is not a reference.");
				}
				TLType referenced = reference.getType();
				if (!(referenced instanceof TLStructuredType referencedType)) {
					throw new IllegalStateException("The embedded columns of '" + _name
						+ "' navigate over '" + step + "', which does not lead to an object.");
				}
				multiple |= reference.isMultiple();
				type = referencedType;
				stepLabel = prefix == null ? ColumnDeclarations.attributeLabel(scope.rowTypes(), step)
					: TLModelNamingConvention.getTypePartLabelKey(reference);
			}
			prefix = prefix == null ? stepLabel
				: I18NConstants.EMBEDDED_COLUMN_LABEL__PREFIX_COLUMN.fill(prefix, stepLabel);
			Function<Object, Object> before = navigation;
			String name = step;
			navigation = row -> step(before.apply(row), name);
		}
		return new Target(type, navigation, multiple, _label != null ? _label : prefix);
	}

	/**
	 * The type the first step of the declared path starts at: the first row type holding it, and
	 * the first row type when none does, so that the step is reported as not held.
	 */
	private TLStructuredType firstStepType(ColumnResolution scope) {
		TLStructuredType holding = scope.typeHolding(_path.get(0));
		return holding != null ? holding : scope.rowType();
	}

	/**
	 * The object the declared function computes, of the declared type.
	 *
	 * <p>
	 * Where the function reads a value the user must not read ({@link ReadDenied}), the target is
	 * the {@link ColumnProviderService#UNREADABLE} marker, so that the embedded cells show the
	 * placeholder, as behind a reference the user may not read.
	 * </p>
	 */
	private Target computedTarget(ColumnResolution scope) {
		TLType type = _typeRef == null ? null : _typeRef.resolveType(scope.model());
		if (type != null && !(type instanceof TLStructuredType)) {
			throw new IllegalStateException("The embedded columns of '" + _name + "' declare the type "
				+ type + ", which holds no columns.");
		}
		List<ViewChannel> inputs = ChannelInputs.resolve(scope.context(), _inputs);
		InputValues values = ChannelInputs.values(_inputs, inputs);
		ItemFunction object = _object;
		Function<Object, Object> navigation = object == null ? row -> null
			: row -> ReadDenied.orElse(() -> object.apply(values, row), ColumnProviderService.UNREADABLE);
		return new Target((TLStructuredType) type, navigation, _multiple, _label);
	}

	/**
	 * One step of the navigation: what the given object holds under the given reference.
	 *
	 * <p>
	 * A step over a collection of objects is taken for each of them, so that a path leading over a
	 * reference holding several objects yields all the objects it reaches.
	 * </p>
	 *
	 * <p>
	 * A reference the current user may not read on an object leads to the
	 * {@link ColumnProviderService#UNREADABLE} marker, which every further step keeps: the embedded
	 * cells show the placeholder instead of being empty, see
	 * {@link ColumnProviderService#attributeValue(Object, String)}.
	 * </p>
	 *
	 * @param object
	 *        What the steps before this one reached, possibly {@code null}.
	 * @param name
	 *        The name of the reference to follow.
	 */
	private static Object step(Object object, String name) {
		if (object == null || ColumnProviderService.isUnreadable(object)) {
			return object;
		}
		if (object instanceof Collection<?> objects) {
			List<Object> result = new ArrayList<>(objects.size());
			for (Object element : objects) {
				collect(result, step(element, name));
			}
			return result;
		}
		if (object instanceof TLObject model) {
			TLStructuredType type = model.tType();
			TLStructuredTypePart part = type == null ? null : type.getPart(name);
			if (part == null) {
				// Nothing to follow.
				return null;
			}
			if (!ModelAccessPolicy.onAttribute(SimpleBoundCommandGroup.READ, model, part).isExecutable()) {
				// A reference the user may not read on this object.
				return ColumnProviderService.UNREADABLE;
			}
			return model.tValue(part);
		}
		return null;
	}

	/**
	 * Adds the given value to the given list, a collection of values with each of its elements, so
	 * that a path over several multi-valued steps yields one flat collection.
	 */
	private static void collect(List<Object> result, Object value) {
		if (value == null) {
			return;
		}
		if (value instanceof Collection<?> values) {
			result.addAll(values);
		} else {
			result.add(value);
		}
	}

}
