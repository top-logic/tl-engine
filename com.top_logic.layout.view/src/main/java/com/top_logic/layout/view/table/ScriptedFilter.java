/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import java.util.Comparator;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.NonNullable;
import com.top_logic.basic.config.container.ConfigPart;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.view.channel.ChannelInputs;
import com.top_logic.layout.view.channel.InputEnvironment;
import com.top_logic.layout.view.channel.InputRef;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.layout.view.channel.Inputs;
import com.top_logic.layout.view.channel.Supplies;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.script.ScriptEnvironment;
import com.top_logic.model.util.TLModelPartRef;
import com.top_logic.table.Column;
import com.top_logic.table.ColumnFilter;
import com.top_logic.table.FilterInput;
import com.top_logic.table.FilterState;
import com.top_logic.table.Sort;
import com.top_logic.table.impl.DefaultColumn;

/**
 * A fully model- and script-defined column filter: the filter UI is a form over a transient
 * instance of a configured parameter type, and the filter logic is a TL-Script expression deciding
 * per row whether the row matches.
 *
 * <p>
 * The expression sees the object holding the parameters the user entered, the cell value of the
 * column and the row. The values of the inputs of the filter are taken when the filter is applied.
 * </p>
 *
 * <p>
 * The filter integrates its own column and dialog by implementing {@link ColumnBinding}: the column
 * cell carries a {@link ScriptedCell} (value + row), so the filter sees both without knowing where
 * the value comes from, and the filter registers its own {@link ScriptedFilterUI} form.
 * </p>
 *
 * @implNote The {@link ScriptedFilterUI} form is registered in {@link #installUI}.
 */
public class ScriptedFilter implements ColumnFilter<ScriptedCell>, ColumnBinding {

	/**
	 * Configuration of a {@link ScriptedFilter}.
	 */
	public interface Config extends PolymorphicConfiguration<ScriptedFilter>, Inputs, ConfigPart {

		/** Name of the variable holding the object with the filter parameters in {@link #getMatch()}. */
		String PARAMS_VARIABLE = "params";

		/** Configuration name of {@link #getModel()}. */
		String MODEL = "model";

		/** Configuration name of {@link #getMatch()}. */
		String MATCH = "match";

		/** Configuration name of {@link #getLabel()}. */
		String LABEL = "label";

		/**
		 * The model type whose attributes are the filter parameters (rendered as the filter form).
		 */
		@Name(MODEL)
		@Mandatory
		TLModelPartRef getModel();

		/**
		 * The expression deciding whether a row matches the filter.
		 *
		 * <p>
		 * The expression sees the object holding the filter parameters - an instance of the
		 * {@link #getModel() model} type - as the variable {@value #PARAMS_VARIABLE}, the cell value
		 * of the column as {@value ValueAsConfig#DEFAULT_VALUE_AS} (or by the name the column gives
		 * it with {@value ValueAsConfig#VALUE_AS}), the row as {@value RowAsConfig#DEFAULT_ROW_AS}
		 * (or by the name the table gives it with {@value RowAsConfig#ROW_AS}), and the values of the
		 * {@link #getInputs() inputs} as variables named after their channels or by their
		 * <code>as</code> names. The row matches, if the expression yields <code>true</code>.
		 * </p>
		 */
		@Name(MATCH)
		@Mandatory
		@NonNullable
		@Supplies(PARAMS_VARIABLE)
		@Supplies(value = ValueAsConfig.DEFAULT_VALUE_AS, renamedBy = ValueAsConfig.VALUE_AS)
		@Supplies(value = RowAsConfig.DEFAULT_ROW_AS, renamedBy = RowAsConfig.ROW_AS)
		PolymorphicConfiguration<? extends Match> getMatch();

		/**
		 * The function deciding whether a row matches a {@link ScriptedFilter}.
		 *
		 * <p>
		 * Implemented by a TL-Script, the function is an expression using the filter parameters,
		 * the cell value, the row and the {@link #getInputs() inputs} as variables, see
		 * {@link InputEnvironment}.
		 * </p>
		 */
		@FunctionalInterface
		interface Match {

			/**
			 * Decides whether the given row matches.
			 *
			 * @param inputs
			 *        The current values of the inputs.
			 * @param params
			 *        The object holding the filter parameters.
			 * @param value
			 *        The cell value of the filtered column in the row.
			 * @param row
			 *        The object of the row.
			 * @return Whether the row matches: {@link Boolean#TRUE} for a matching row.
			 */
			Object matches(@ScriptEnvironment(InputEnvironment.class) InputValues inputs, Object params,
					Object value, Object row);

		}

		/**
		 * The dialog title / column-filter label.
		 */
		@Name(LABEL)
		ResKey getLabel();

	}

	private final Config.Match _match;

	private final TLStructuredType _filterType;

	private final List<InputRef> _inputs;

	private final ResKey _label;

	/**
	 * Creates a {@link ScriptedFilter} from configuration.
	 */
	@CalledByReflection
	public ScriptedFilter(InstantiationContext context, Config config) {
		_match = context.getInstance(config.getMatch());
		_filterType = (TLStructuredType) config.getModel().resolveType();
		_inputs = config.getInputs();
		_label = config.getLabel();
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * The configured inputs the match function is evaluated with.
	 * </p>
	 */
	@Override
	public List<InputRef> inputs() {
		return _inputs;
	}

	/**
	 * The filter-parameter type whose transient instance backs the filter form.
	 */
	public TLStructuredType filterType() {
		return _filterType;
	}

	/**
	 * The dialog / filter label, or {@code null}.
	 */
	public ResKey label() {
		return _label;
	}

	@Override
	public Column<Object, ?> createColumn(ColumnSetup setup) {
		Function<Object, Object> value = setup.value();
		ColumnType type = setup.type();
		ColumnProviderService service = ColumnProviderService.getInstance();
		CellValueOrder order = new CellValueOrder(type, null);
		Consumer<Object> check = ColumnProviderService.displayCheck(setup.name(), type, setup.mismatches());
		DefaultColumn.Builder<Object, ScriptedCell> builder = DefaultColumn.<Object, ScriptedCell> builder(setup.name(),
			row -> new ScriptedCell(value.apply(row), row))
			.label(setup.label())
			.width(service.defaultWidth(type))
			// The value is displayed as in a column without a scripted filter.
			.renderer(cell -> {
				check.accept(cell.value());
				return ColumnProviderService.displayContent(type, type.ownerOf(cell.row()), cell.value());
			})
			// The cell pairs the value with its row for the filter; an export writes the value.
			.exportValue(cell -> order.arranged(cell.value()))
			.filter(this);
		if (service.isComputedContent(type)) {
			// Content computed per row offers nothing to sort or search by.
			return new ComputedContentColumn<>(builder.build());
		}
		BiFunction<Object, Object, String> cellText = ColumnProviderService.cellText(type);
		// Without a comparator, the value is sorted as the column without a scripted filter sorts
		// it: a label column by its text, a column of typed values by their type. That column
		// reads the value from the cell.
		Column<Object, ?> derived = service.createColumn(setup.name(), setup.label(),
			type, cell -> ((ScriptedCell) cell).value(), setup.text(), setup.mismatches());
		return builder
			// The value is searched as in a column without a scripted filter.
			.searchText(cell -> cellText.apply(cell.row(), cell.value()))
			.sort(sortBy(derived))
			.build();
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * The value a {@link ScriptedCell} carries: a display shows the value, not its pairing with
	 * the row.
	 * </p>
	 */
	@Override
	public Object cellValue(Object columnValue) {
		return columnValue instanceof ScriptedCell cell ? cell.value() : columnValue;
	}

	/**
	 * The sort capability of a column of {@link ScriptedCell}s, ordering them as the sort of the
	 * given column orders the values that column reads from them, {@code null} where that column
	 * does not sort.
	 */
	private static <V> Sort<ScriptedCell> sortBy(Column<Object, V> column) {
		Sort<V> sort = column.sort().orElse(null);
		if (sort == null) {
			return null;
		}
		return new Sort<>() {
			@Override
			public Comparator<ScriptedCell> comparator() {
				return Comparator.comparing(column::value, sort.comparator());
			}

			@Override
			public boolean isTrailing(ScriptedCell cell) {
				return sort.isTrailing(column.value(cell));
			}
		};
	}

	@Override
	public Sort<ScriptedCell> sort(Comparator<Object> cellOrder) {
		return sortByValue(() -> cellOrder);
	}

	/**
	 * The sort capability of a column of {@link ScriptedCell}s, ordering them by the value they
	 * carry as the {@link ColumnProviderService#cellSort(Supplier) sort of the cell values} does:
	 * a cell carrying no value, an empty one or the {@link ColumnProviderService#UNREADABLE}
	 * marker is {@link Sort#isTrailing(Object) trailing}.
	 *
	 * @param valueOrder
	 *        Creates the ascending order of the cell values.
	 */
	private static Sort<ScriptedCell> sortByValue(Supplier<? extends Comparator<?>> valueOrder) {
		Sort<Object> values = ColumnProviderService.cellSort(valueOrder);
		return new Sort<>() {
			@Override
			public Comparator<ScriptedCell> comparator() {
				return Comparator.comparing(ScriptedCell::value, values.comparator());
			}

			@Override
			public boolean isTrailing(ScriptedCell cell) {
				Object value = cell.value();
				return value == null || values.isTrailing(value);
			}
		};
	}

	@Override
	public void installUI(ColumnSetup setup, TableViewControl<?> control) {
		List<ViewChannel> inputChannels = ChannelInputs.resolve(setup.viewContext(), _inputs);
		control.setFilterUI(setup.name(), new ScriptedFilterUI(this, inputChannels));
	}

	@Override
	public FilterInput input() {
		return new FilterInput.Form();
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * A cell the user may not read matches no criterion, and neither does a cell on which the
	 * match script reads a value the user must not read ({@link ReadDenied}).
	 * </p>
	 */
	@Override
	public Predicate<ScriptedCell> predicate(FilterState state) {
		ScriptedFilterState scripted = (ScriptedFilterState) state;
		InputValues inputValues = InputValues.of(InputRef.names(_inputs), scripted.inputs());
		Object params = scripted.params();
		Config.Match match = _match;
		// A cell the user may not read is not given to the filter script: it matches no criterion.
		return cell -> {
			if (ColumnProviderService.isUnreadable(cell.value())) {
				return false;
			}
			return ReadDenied.orElse(
				() -> Boolean.TRUE.equals(match.matches(inputValues, params, cell.value(), cell.row())),
				false);
		};
	}

}
