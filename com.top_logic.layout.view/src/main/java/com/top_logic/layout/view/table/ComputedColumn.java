/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import java.util.List;
import java.util.function.Function;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.NonNullable;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.view.channel.InputRef;
import com.top_logic.layout.view.channel.InputScript;
import com.top_logic.layout.view.channel.Inputs;
import com.top_logic.layout.view.channel.ItemFunction;
import com.top_logic.layout.view.channel.Supplies;
import com.top_logic.model.TLType;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.script.ScriptImplementation;
import com.top_logic.model.search.script.ScriptImplementationType;
import com.top_logic.model.util.TLModelPartRef;

/**
 * The {@code <computed-column>} of a table: one column showing a value computed from the row.
 *
 * <p>
 * The value expression is evaluated per row and yields what the cell holds. The declared type says
 * what kind of value that is, and with it how the column is displayed, sorted, filtered, searched
 * and how wide it starts out - so a computed column gets everything a column over a model attribute
 * gets. A column declaring no type shows its values by their display label.
 * </p>
 *
 * <p>
 * Such a column shows what the row does not hold: a total over the values of an attribute, a
 * difference between two dates, a value read through a chain of references.
 * </p>
 *
 * <p>
 * A column declaring an update expression is edited where the rows of the table are: what an edited
 * value means for the row is what that expression does with it, and which rows offer the edit is what
 * the predicate says. The control the value is entered with follows from the declared type, so a
 * column that is edited declares one. A value of a class or an enumeration is chosen from options:
 * the instances of the class respectively the classifiers of the enumeration, or what the options
 * expression computes for the row.
 * </p>
 */
@InApp
public class ComputedColumn extends AbstractColumnDeclaration {

	/** The tag a column over a computed value is declared with. */
	public static final String TAG_NAME = "computed-column";

	/**
	 * Configuration of a {@link ComputedColumn}.
	 */
	@TagName(TAG_NAME)
	public interface Config extends AbstractColumnDeclaration.Config<ComputedColumn>, Inputs, NamedConfigMandatory {

		/** Configuration name for {@link #getName()}. */
		String NAME = "name";

		/** Configuration name for {@link #getType()}. */
		String TYPE = "type";

		/** Configuration name for {@link #getMultiple()}. */
		String MULTIPLE = "multiple";

		/** Configuration name for {@link #getValue()}. */
		String VALUE = "value";

		/** Configuration name for {@link #getUpdate()}. */
		String UPDATE = "update";

		/** Configuration name for {@link #getOptions()}. */
		String OPTIONS = "options";

		@Override
		@ClassDefault(ComputedColumn.class)
		Class<? extends ComputedColumn> getImplementationClass();

		/**
		 * The name of the column, under which the user's arrangement of it is remembered.
		 *
		 * <p>
		 * It is the name the rest of the table refers to the column by - a grouping, a filter
		 * criterion - and no two columns of a table may share it.
		 * </p>
		 */
		@Override
		@Name(NAME)
		@Mandatory
		String getName();

		/**
		 * The type of the computed values, deciding how the column displays, sorts and filters
		 * them.
		 *
		 * <p>
		 * Unset, nothing is known about the values and the column shows them by their display
		 * label.
		 * </p>
		 *
		 * <p>
		 * The cell of a value that is not of this type is empty, unless the column has a
		 * {@link #getDisplay() display} of its own. A warning in the log names the column, the type
		 * and the class of the value.
		 * </p>
		 */
		@Name(TYPE)
		@Nullable
		TLModelPartRef getType();

		/**
		 * Whether a cell holds a collection of values of the declared type rather than a single
		 * one.
		 */
		@Name(MULTIPLE)
		boolean getMultiple();

		/**
		 * The expression computing the cell value of a row.
		 *
		 * <p>
		 * The expression sees the row as the variable {@value RowAsConfig#DEFAULT_ROW_AS}, or by the
		 * name the table gives it with {@value RowAsConfig#ROW_AS}, and the values of the
		 * {@link #getInputs() inputs} of the column as variables named after their channels or by
		 * their <code>as</code> names, so a column can show something that depends on what is
		 * displayed elsewhere.
		 * </p>
		 */
		@Name(VALUE)
		@Mandatory
		@NonNullable
		@Supplies(value = RowAsConfig.DEFAULT_ROW_AS, renamedBy = RowAsConfig.ROW_AS)
		PolymorphicConfiguration<? extends ItemFunction> getValue();

		/**
		 * The expression writing an edited cell value.
		 *
		 * <p>
		 * The expression sees the variables of the {@link #getValue() value}, and the entered value
		 * as the variable {@value ValueAsConfig#DEFAULT_VALUE_AS}, or by the name given with
		 * {@value ValueAsConfig#VALUE_AS}. What the update does with the value is up to it -
		 * assign an attribute, create an object, distribute it over several attributes.
		 * </p>
		 *
		 * <p>
		 * Unset, the column is displayed but not edited.
		 * </p>
		 */
		@Name(UPDATE)
		@Nullable
		@Supplies(value = RowAsConfig.DEFAULT_ROW_AS, renamedBy = RowAsConfig.ROW_AS)
		@Supplies(value = ValueAsConfig.DEFAULT_VALUE_AS, renamedBy = ValueAsConfig.VALUE_AS)
		PolymorphicConfiguration<? extends CellFunction> getUpdate();

		/**
		 * The values an edited cell value of a row is chosen from.
		 *
		 * <p>
		 * The expression sees the variables of the {@link #getValue() value} and computes the
		 * options for the row whose cell is edited, when the edit begins. The options are offered
		 * in the order the expression computes them; deleted objects are not offered.
		 * </p>
		 *
		 * <p>
		 * Unset, a value of a class is chosen from the instances of the class, a value of an
		 * enumeration from its classifiers. Options are declared only for a column with an
		 * {@link #getUpdate() update} whose {@link #getType() type} is a class or an enumeration.
		 * </p>
		 */
		@Name(OPTIONS)
		@Nullable
		@Supplies(value = RowAsConfig.DEFAULT_ROW_AS, renamedBy = RowAsConfig.ROW_AS)
		PolymorphicConfiguration<? extends ItemFunction> getOptions();

	}

	private final String _name;

	private final TLModelPartRef _typeRef;

	private final boolean _multiple;

	private final ColumnFunctions _functions;

	/**
	 * Creates a {@link ComputedColumn} from configuration.
	 */
	@CalledByReflection
	public ComputedColumn(InstantiationContext context, Config config) {
		super(context, config);
		_name = config.getName();
		_typeRef = config.getType();
		_multiple = config.getMultiple();
		_functions = ColumnFunctions.ofRow(context.getInstance(config.getValue()),
			context.getInstance(config.getUpdate()), null, context.getInstance(config.getOptions()),
			InputScript.inputs(config, config.descriptor().getProperty(Config.VALUE)));

		if (_functions.updates() && _typeRef == null) {
			context.error("An edited column must declare the type of its values, so that it is known"
				+ " which control enters them: column '" + _name + "'.");
		}
		ColumnFunctions.checkOptions(context, config, Config.UPDATE, Config.OPTIONS, _typeRef,
			"column '" + _name + "'");
	}

	/**
	 * The {@link ComputedColumn} showing the rows themselves, by their display labels.
	 *
	 * @param name
	 *        The name of the column.
	 * @param label
	 *        The header label of the column.
	 */
	public static ComputedColumn rows(String name, ResKey label) {
		Config config = TypedConfiguration.newConfigItem(Config.class);
		Expr.Var row = TypedConfiguration.newConfigItem(Expr.Var.class);
		row.setName(RowAsConfig.DEFAULT_ROW_AS);
		config.update(config.descriptor().getProperty(Config.NAME), name);
		PropertyDescriptor valueProperty = config.descriptor().getProperty(Config.VALUE);
		ScriptImplementation.Config<?> value;
		try {
			value = ScriptImplementationType.of(ItemFunction.class).newConfig();
		} catch (ConfigurationException ex) {
			throw new ConfigurationError(ex);
		}
		ScriptImplementationType valueType = ScriptImplementationType.forDescriptor(value.descriptor());
		value.update(valueType.getProperty(valueType.getFunctionalMethod()), row);
		config.update(valueProperty, value);
		config.update(config.descriptor().getProperty(AbstractColumnDeclaration.Config.LABEL), label);
		return new ComputedColumn(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);
	}

	@Override
	public List<String> declaredNames() {
		return List.of(_name);
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * The channels the functions of the column read, and the ones its filter reads.
	 * </p>
	 */
	@Override
	public List<InputRef> inputs() {
		return union(_functions.inputs(), super.inputs());
	}

	@Override
	public List<ColumnSetup> resolve(ColumnResolution scope) {
		ColumnFunctions.Resolved functions = _functions.resolve(scope);
		Function<Object, Object> value = functions.value();
		ColumnType type = columnType(scope);
		// The annotations of the declaration decide on the editor of a cell as well.
		CellEditing editing = functions.editing(type.annotatedBy(declaredAnnotations()), value);
		return List.of(setup(_name, ResKey.text(_name), type, value, editing, scope));
	}

	/**
	 * What the column's values are: the declared type, resolved in the model the table's rows live
	 * in, and nothing for a column declaring no type.
	 */
	private ColumnType columnType(ColumnResolution scope) {
		if (_typeRef == null) {
			return ColumnType.UNRESOLVED;
		}
		TLType type = _typeRef.resolveType(scope.model());
		return ColumnType.of(type, _multiple);
	}

}
