/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodHandles.Lookup;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.layout.view.channel.InputFunction;
import com.top_logic.layout.view.channel.InputScript;
import com.top_logic.layout.view.dnd.DropArguments;
import com.top_logic.layout.view.command.ActionScope;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.CommaSeparatedStrings;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.DefaultContainer;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.NonNullable;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.TreeProperty;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelInputs;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.ChannelRefFormat;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.layout.view.channel.ItemFunction;
import com.top_logic.layout.view.channel.Supplies;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.dnd.DeclaredDrop;
import com.top_logic.layout.view.form.FormModel;
import com.top_logic.layout.view.form.QueryRowSetBinding;
import com.top_logic.layout.view.form.RowCreation;
import com.top_logic.layout.view.form.RowEditPolicy;
import com.top_logic.layout.view.form.RowPlace;
import com.top_logic.layout.view.form.RowSetBinding;
import com.top_logic.layout.view.form.RowSetTableControl;
import com.top_logic.layout.view.model.DisplayedInputs;
import com.top_logic.layout.view.model.ObservedTypes;
import com.top_logic.layout.view.model.RowSourceObserver;
import com.top_logic.layout.view.model.TableSelectionBinding;
import com.top_logic.layout.view.security.ModelAccessPolicy;
import com.top_logic.layout.view.table.CellRejections;
import com.top_logic.layout.view.table.ColumnDeclarations;
import com.top_logic.layout.view.table.RowAsConfig;
import com.top_logic.layout.view.table.TableDropOperationConfig;
import com.top_logic.layout.view.table.RowClassConfig;
import com.top_logic.layout.view.table.RowFunction;
import com.top_logic.layout.view.table.RowKeyConfig;
import com.top_logic.layout.view.table.RowKeys;
import com.top_logic.layout.view.table.RowRoleConfig;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLTypePart;
import com.top_logic.model.annotate.ui.ValueColor;
import com.top_logic.model.form.TracingScope;
import com.top_logic.model.search.expr.SecurityFilterReport;
import com.top_logic.model.util.TLModelPartRef;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.table.GroupSpec;
import com.top_logic.table.impl.ListRowSource;

/**
 * Declarative {@link UIElement} that renders a model-defined table (the {@code 
 * <table>
 * } tag) through the green-field table model ({@link com.top_logic.table.TableView}) via a
 * {@link TableViewControl}.
 *
 * <p>
 * Input data comes from {@link ViewChannel}s, rows are computed by a TL-Script expression, and each
 * column is declared by an entry of the {@code <columns>} - over a model attribute of the rows,
 * over a value computed from them, or over an object they point to. Columns are sortable and
 * (per-column) filterable.
 * </p>
 *
 * <p>
 * The columns, the selection, the filter bar, the activation and the dragging of rows are those of
 * every {@link AbstractTableElement}; this element computes its rows as a flat list.
 * </p>
 */
@InApp
public class TableElement extends AbstractTableElement<TableElement.Config> {

	/**
	 * Configuration for {@link TableElement}.
	 */
	@TagName("table")
	public interface Config extends AbstractTableElement.Config, RowClassConfig, RowRoleConfig, RowKeyConfig {

		/** Access to the default methods of this interface for the configuration proxy. */
		Lookup LOOKUP = MethodHandles.lookup();

		@Override
		@ClassDefault(TableElement.class)
		Class<? extends UIElement> getImplementationClass();

		/** Configuration name for {@link #getRows()}. */
		String ROWS = "rows";

		/** Configuration name for {@link #getGroupBy()}. */
		String GROUP_BY = "group-by";

		/** Configuration name for {@link #getObservedTypes()}. */
		String OBSERVED_TYPES = "observed-types";

		/** Configuration name for {@link #getCreateType()}. */
		String CREATE_TYPE = "create-type";

		/** Configuration name for {@link #getCreateTypeExpr()}. */
		String CREATE_TYPE_EXPR = "create-type-expr";

		/** Configuration name for {@link #getCreateContainer()}. */
		String CREATE_CONTAINER = "create-container";

		/** Configuration name for {@link #getCreateReference()}. */
		String CREATE_REFERENCE = "create-reference";

		/** Configuration name for {@link #getOnCreate()}. */
		String ON_CREATE = "on-create";

		/** Configuration name for {@link #getRowCount()}. */
		String ROW_COUNT = "row-count";

		/** Configuration name for {@link #getDrops()}. */
		String DROPS = "drops";

		/**
		 * Function computing the row objects (a {@link Collection}), typically a TL-Script expression.
		 *
		 * <p>
		 * The expression sees the values of the {@link #getInputs() inputs} as variables named after
		 * their channels, or by their {@code as} names, e.g. {@code inputs="selection as project"}
		 * with {@code rows="$project.get(`my.module:Project#tickets`)"}.
		 * </p>
		 */
		@Name(ROWS)
		@Mandatory
		@NonNullable
		PolymorphicConfiguration<? extends InputFunction> getRows();

		/**
		 * The names of the columns whose values the rows are initially grouped by, outermost group
		 * level first, e.g. {@code group-by="status, assignee"}.
		 *
		 * <p>
		 * The first column forms one collapsible header row per value, showing that value, how many
		 * rows it holds and what the other columns aggregate over them. Each further column nests a
		 * level of such headers into the groups of the level above, indented by its level; the rows
		 * follow the headers of the innermost level.
		 * </p>
		 *
		 * <p>
		 * The user regroups the table from a column header or from the column selection, and that
		 * choice is kept under the table's personalization key, so this is the grouping a table
		 * starts with until a personalization of its own exists. Empty (default) starts ungrouped.
		 * </p>
		 */
		@Name(GROUP_BY)
		@Format(CommaSeparatedStrings.class)
		List<String> getGroupBy();

		/**
		 * Types whose object changes (create / update / delete) trigger a re-evaluation of the
		 * {@link #getRows() rows}, so the table refreshes automatically. Empty (default) keeps the
		 * table static.
		 */
		@Name(OBSERVED_TYPES)
		@Format(TLModelPartRef.CommaSeparatedTLModelPartRefs.class)
		List<TLModelPartRef> getObservedTypes();

		/**
		 * The type of the rows created in edit mode.
		 *
		 * <p>
		 * A concrete type is instantiated directly. An abstract type stands for its concrete
		 * specializations: when the user may create several of them, adding a row opens a menu to
		 * choose the type from. Types the current user may not create are not offered.
		 * </p>
		 *
		 * <p>
		 * When unset, or when no type remains to be offered (an abstract type without concrete
		 * specialization), the table offers no row creation.
		 * </p>
		 *
		 * <p>
		 * Where the type is only known at runtime, {@link #getCreateTypeExpr()} computes it
		 * instead; a table declares at most one of the two.
		 * </p>
		 */
		@Name(CREATE_TYPE)
		TLModelPartRef getCreateType();

		/**
		 * TL-Script expression computing the {@link #getCreateType() create type} from the
		 * {@link #getInputs() inputs}: a model class, or nothing.
		 *
		 * <p>
		 * The computed type means exactly what the same type configured in
		 * {@link #getCreateType()} means: a concrete type is instantiated directly, an abstract one
		 * stands for its concrete specializations the user may create. A result of nothing offers
		 * no row creation, as an unset {@link #getCreateType()} does.
		 * </p>
		 *
		 * <p>
		 * The expression sees the values of the inputs as variables named after their channels, or
		 * by their {@code as} names, e.g. {@code inputs="selectedType as type"} with
		 * {@code create-type-expr="$type"}. It is evaluated once, when the table is built, like
		 * {@link #getTypesExpr()}: to follow a changing type, place the table in a
		 * {@code <switch rebuild="true">} over the input.
		 * </p>
		 *
		 * <p>
		 * A table declares at most one of {@link #getCreateType()} and this expression.
		 * </p>
		 */
		@Name(CREATE_TYPE_EXPR)
		PolymorphicConfiguration<? extends InputFunction> getCreateTypeExpr();

		/**
		 * The channel holding the object a new row is created in, together with
		 * {@link #getCreateReference()}.
		 *
		 * <p>
		 * The new row is inserted into the reference in the same transaction that stores it: when the
		 * row is saved, or with the form the table is edited in. Adding a row is offered only while
		 * the channel holds an object in which the user may create one. The object the channel holds
		 * when the row is added receives the row. A row with unsaved input blocks a change of the
		 * channel until the user has saved or discarded it.
		 * </p>
		 *
		 * <p>
		 * When unset, a new row is created without a container.
		 * </p>
		 */
		@Name(CREATE_CONTAINER)
		@Label("Container of new rows")
		@Format(ChannelRefFormat.class)
		ChannelRef getCreateContainer();

		/**
		 * The reference of the object in {@link #getCreateContainer()} that receives a new row, e.g.
		 * <code>my.module:Project#tickets</code>: typically the composition the {@link #getRows()
		 * rows} are taken from.
		 *
		 * <p>
		 * An ordered reference receives the row at its end. A reference holding a single value
		 * receives a row only while it is empty.
		 * </p>
		 */
		@Name(CREATE_REFERENCE)
		@Label("Reference for new rows")
		TLModelPartRef getCreateReference();

		/**
		 * TL-Script expression setting initial values of a new row, before the user sees it, e.g.
		 * <code>$row.set(`my.module:Ticket#number`, $project.get(`my.module:Project#tickets`).size() + 1)</code>.
		 *
		 * <p>
		 * The table creates the object of the row, the expression only fills it: it sees the new
		 * object, which is not stored yet, as the variable {@value RowAsConfig#DEFAULT_ROW_AS}, or by
		 * the name the table gives it with {@value RowAsConfig#ROW_AS}, and the values of the inputs
		 * as variables named after their channels, or by their <code>as</code> names. Other objects
		 * are read as they are edited. The result of the expression is not used.
		 * </p>
		 *
		 * <p>
		 * The values are no input of the user: a row that is discarded loses nothing. When the
		 * expression fails, the user is told, and no row is added. The expression runs for an added
		 * row only; a copied row keeps the values of the row it is copied from.
		 * </p>
		 */
		@Name(ON_CREATE)
		@Label("Initialization of new rows")
		@Supplies(value = RowAsConfig.DEFAULT_ROW_AS, renamedBy = RowAsConfig.ROW_AS)
		PolymorphicConfiguration<? extends ItemFunction> getOnCreate();

		/**
		 * Whether the table tells below its rows how many rows it has.
		 *
		 * <p>
		 * While a column filter, the search or a filter of the filter bar narrows the rows, the
		 * count tells how many of all rows are displayed. In a table selecting several rows, it
		 * tells how many are selected as well. A grouped table counts its rows, not its groups.
		 * </p>
		 */
		@Name(ROW_COUNT)
		@BooleanDefault(true)
		boolean getRowCount();

		/**
		 * What this table accepts a drop of, and what it does with the dropped objects.
		 *
		 * <p>
		 * A drop is applied by the first declared entry that accepts it, so a table can accept
		 * several kinds of object - and accept one of them on its rows and another as a whole.
		 * Beside a {@code <drop>} taking objects dragged out of another element, the entries may be
		 * a {@code <file-drop>} taking files dragged from outside the browser. Empty (default) leaves the table accepting no drop.
		 * </p>
		 */
		@Name(DROPS)
		@DefaultContainer
		@TreeProperty
		List<TableDropOperationConfig> getDrops();

		/**
		 * A {@link #getDrops() drop} runs its actions with the {@link DropArguments arguments} of
		 * its signature.
		 */
		@Override
		default ActionScope actionScope(ConfigurationItem part, ActionScope outer) {
			ActionScope drop = DropArguments.scopeOf(part, getDrops(), config -> config.getTarget().signature());
			if (drop != null) {
				return drop;
			}
			return AbstractTableElement.Config.super.actionScope(part, outer);
		}
	}

	/**
	 * The {@link Config#getGroupBy() configured} initial grouping, {@link GroupSpec#NONE} when the
	 * table starts ungrouped.
	 *
	 * <p>
	 * This is what the table's initial state carries, so a grouping the user chose - which is
	 * persisted under the table's identity - wins over it.
	 * </p>
	 */
	public GroupSpec initialGrouping() {
		return new GroupSpec(_config.getGroupBy());
	}

	private final Function<Object[], Object> _rowsExecutor;

	/** The compiled {@link Config#getCreateTypeExpr()}, {@code null} without one. */
	private final InputFunction _createTypeExpr;

	/** The resolved {@link Config#getCreateReference()}, {@code null} without one. */
	private final TLReference _createReference;

	/** The compiled {@link Config#getOnCreate()}, {@code null} without one. */
	private final ItemFunction _onCreate;

	/** The compiled {@link Config#getRowClass() row class function}. */
	private final RowFunction<String> _rowClass;

	/** The compiled {@link Config#getRowRole() row role function}. */
	private final RowFunction<ValueColor> _rowRole;

	/** The compiled {@link Config#getRowKey() row key function}. */
	private final RowFunction<Object> _rowKey;

	/** The declared {@link Config#getDrops() drops} with their actions, in declaration order. */
	private final List<DeclaredDrop> _drops;

	/**
	 * Creates a {@link TableElement} from configuration.
	 */
	@CalledByReflection
	public TableElement(InstantiationContext context, Config config) {
		super(context, config);
		_rowsExecutor = ChannelInputs.evaluator(config.getInputs(), context.getInstance(config.getRows()));
		_createTypeExpr = context.getInstance(config.getCreateTypeExpr());
		if (_createTypeExpr != null && config.getCreateType() != null) {
			context.error("A <table> states its create type either as a fixed type ('" + Config.CREATE_TYPE
				+ "') or by an expression ('" + Config.CREATE_TYPE_EXPR + "'), not both.");
		}
		_createReference = createReference(context, config);
		_onCreate = context.getInstance(config.getOnCreate());
		if (_onCreate != null && config.getCreateType() == null && config.getCreateTypeExpr() == null) {
			context.error("A <table> with '" + Config.ON_CREATE + "' creates rows only with a '" + Config.CREATE_TYPE
				+ "' or a '" + Config.CREATE_TYPE_EXPR + "'.");
		}
		_rowClass = RowFunction.rowClass(context, config);
		_rowRole = RowFunction.rowRole(context, config);
		_rowKey = RowFunction.rowKey(context, config);
		_drops = DeclaredDrop.compileAll(context, config.getDrops(), dropConfig -> dropConfig.getTarget().signature());
		checkRowEdit(context, _drops);
	}

	/**
	 * Resolves the {@link Config#getCreateReference()} and reports a configuration that cannot create
	 * rows in it.
	 */
	private static TLReference createReference(InstantiationContext context, Config config) {
		TLModelPartRef ref = config.getCreateReference();
		if ((ref == null) != (config.getCreateContainer() == null)) {
			context.error("A <table> creates its rows in a reference of an object only with both '"
				+ Config.CREATE_CONTAINER + "' and '" + Config.CREATE_REFERENCE + "'.");
			return null;
		}
		if (ref == null) {
			return null;
		}
		if (config.getCreateType() == null && config.getCreateTypeExpr() == null) {
			context.error("A <table> with '" + Config.CREATE_REFERENCE + "' creates rows only with a '"
				+ Config.CREATE_TYPE + "' or a '" + Config.CREATE_TYPE_EXPR + "'.");
			return null;
		}
		TLTypePart part;
		try {
			part = ref.resolvePart();
		} catch (RuntimeException ex) {
			context.error("The '" + Config.CREATE_REFERENCE + "' of a <table> does not exist: " + ref.qualifiedName(),
				ex);
			return null;
		}
		if (!(part instanceof TLReference reference)) {
			context.error("The '" + Config.CREATE_REFERENCE + "' of a <table> is no reference: " + ref.qualifiedName());
			return null;
		}
		if (reference.isDerived() || reference.isBackwards()) {
			context.error("The '" + Config.CREATE_REFERENCE
				+ "' of a <table> is computed and cannot receive a new row: " + ref.qualifiedName());
			return null;
		}
		if (config.getCreateType() != null) {
			TLClass createType;
			try {
				createType = config.getCreateType().resolveClass();
			} catch (ConfigurationException | RuntimeException ex) {
				context.error("The '" + Config.CREATE_TYPE + "' of a <table> cannot be resolved: "
					+ config.getCreateType().qualifiedName(), ex);
				return null;
			}
			if (!TLModelUtil.isCompatibleType(reference.getType(), createType)) {
				context.error("The '" + Config.CREATE_REFERENCE + "' of a <table> cannot hold an object of its '"
					+ Config.CREATE_TYPE + "' " + config.getCreateType().qualifiedName() + ": " + ref.qualifiedName());
				return null;
			}
		}
		return reference;
	}

	@Override
	public IReactControl createControl(ViewContext context) {
		List<ViewChannel> inputChannels = ChannelInputs.resolve(context, _config.getInputs());
		InputRoles roles = inputRoles(context, inputChannels);
		DisplayedInputs displayedInputs = DisplayedInputs.of(inputChannels, roles.columnOnly());
		Object[] inputValues = ChannelInputs.arguments(inputChannels);
		RowsResult initialRows = executeRows(_rowsExecutor, inputValues);
		Collection<?> rows = initialRows.rows();
		RowTypes types = types(inputValues);

		if (_config.getRowEdit() != RowEditPolicy.NONE) {
			return createEditableControl(context, inputChannels, roles, inputValues, types, initialRows);
		}

		Function<Object, String> rowCssClass = _rowClass.bind(inputChannels);
		Function<Object, ValueColor> rowColor = _rowRole.bind(inputChannels);
		Function<Object, Object> rowKey = _rowKey.bind(inputChannels);
		ReadOnlyTable<ListRowSource<Object>, TableSelectionBinding> table = createTable(context,
			types, resolveRowTypes(types, rows), inputValues, columns -> new ListRowSource<>(new ArrayList<>(rows), columns), false,
			initialGrouping(), _drops, rowCssClass, rowColor, rowKey, ROW_SELECTION);
		TableViewControl<Object> control = table.control();
		applyRowDiagnostics(control, initialRows.securityReport());
		control.setRowCount(_config.getRowCount());

		contributeExportCommand(context, control, table::view,
			() -> ColumnDeclarations.exportRenderers(table.setups()), inputChannels);

		// Refresh the rows when observed objects change or an input channel changes.
		Function<Object[], Object> rowsExecutor = _rowsExecutor;
		ViewChannel selection =
			_config.getSelection() == null ? null : context.resolveChannel(_config.getSelection());
		Runnable refresh = () -> {
			refreshColumnsAndPresets(table, ChannelInputs.arguments(inputChannels));
			if (rowKey != null) {
				if (selection != null) {
					RowKeys.follow(selection, table.source().elements(), rowKey);
				} else {
					RowKeys.follow(control, table.source().elements(), rowKey);
				}
			}
			CellRejections rejections = table.rejections();
			rejections.retainRows(
				keys -> table.source().elements().stream().map(rejections::key).collect(Collectors.toSet()));
			control.refreshData();
			if (table.selectionBinding() != null) {
				table.selectionBinding().rowsRefreshed();
			}
		};
		// An input change leaving the rows as they are - a change of the table's own selection
		// above all - keeps the cells where no column reads that input, and only refreshes what is
		// computed from the inputs apart from the rows, and which columns exist.
		Runnable inputsChanged = () -> {
			repaintForInputs(control, refreshColumnsAndPresets(table, ChannelInputs.arguments(inputChannels)),
				rowCssClass != null || rowColor != null);
			if (restrictsSelection() && table.selectionBinding() != null) {
				table.selectionBinding().rowsRefreshed();
			}
		};
		RowSourceObserver<Object> observer = new RowSourceObserver<>(
			table.source(),
			args -> new ArrayList<>(refreshRows(rowsExecutor, args, control)),
			ObservedTypes.resolve(_config.getObservedTypes()),
			inputChannels,
			refresh)
				.withRowIndependentInputs(roles.rowIndependent())
				.withCellInputs(roles.columnOnly())
				.onInputsChanged(roles.cellIndependent(), inputsChanged)
				.withDisplayedInputs(displayedInputs);
		control.setRowCheck(observer::dropDeletedElements);
		// Observe the model only while the table is displayed: a table that is not attached - the
		// inactive child of a tab bar, a page nobody looks at - must not react to model changes.
		control.addAttachListener(() -> observer.attach(context.getModelScope()));
		control.addDetachListener(observer::detach);

		return control;
	}

	/**
	 * Creates the editable variant: rows come from the same query (frozen while an edit session
	 * runs), cells become editable according to {@link Config#getRowEdit()}, and membership
	 * changes follow {@link Config#getCreateType()} / {@link Config#getOnRemove()}.
	 *
	 * @param roles
	 *        What a change of each of the input channels has to refresh.
	 * @param inputValues
	 *        The values of the input channels the table is built with.
	 * @param types
	 *        The types of the rows for this build of the table.
	 */
	private IReactControl createEditableControl(ViewContext context, List<ViewChannel> inputChannels,
			InputRoles roles, Object[] inputValues, RowTypes types, RowsResult initialRows) {
		FormModel formModel = rowEditForm(context);

		TLClass createType = createType(inputValues);
		ViewChannel container = _createReference == null ? null : context.resolveChannel(_config.getCreateContainer());
		List<TLStructuredType> rowTypes = resolveRowTypes(types, initialRows.rows());
		TLStructuredType rowType = rowTypes.isEmpty() ? null : rowTypes.get(0);
		Function<Object[], Object> rowsExecutor = _rowsExecutor;
		// The row function is handed to the binding before the control it reports its diagnostics to
		// exists, so the target is filled in below.
		ReactControl[] diagnosticsTarget = new ReactControl[1];
		QueryRowSetBinding binding = new QueryRowSetBinding(
			() -> tlObjectRows(refreshRows(rowsExecutor, ChannelInputs.aliveArguments(inputChannels), diagnosticsTarget[0])),
			createType != null ? createType : (rowType instanceof TLClass rowClass ? rowClass : null),
			createType == null ? List.of() : List.copyOf(ModelAccessPolicy.concreteTypes(createType)),
			_config.getOnRemove(),
			() -> rowPlace(container));

		RowSetTableControl control = createRowEditControl(context, formModel, binding, types, rowTypes,
			inputChannels, _rowClass.bind(inputChannels), _rowRole.bind(inputChannels), initialGrouping());
		diagnosticsTarget[0] = control;
		applyRowDiagnostics(control, initialRows.securityReport());
		control.setRowCount(_config.getRowCount());
		control.setRowRefresh(args -> refreshRows(rowsExecutor, args, control),
			ObservedTypes.resolve(_config.getObservedTypes()), inputChannels, roles.rowIndependent(),
			roles.cellIndependent(), roles.columnOnly());
		if (container != null) {
			control.setCreationInputs(List.of(container));
			if (control.getRowEdit() != null) {
				control.getRowEdit().addInput(container);
			}
		}
		if (_onCreate != null) {
			InputValues inputs = ChannelInputs.values(_config.getInputs(), inputChannels);
			control.setRowCreation(RowCreation.initializing((session, row) -> {
				try (TracingScope scope = TracingScope.open(null, session.overlays())) {
					_onCreate.apply(inputs, row);
				}
			}));
		}
		control.init();

		contributeRowCommands(context, formModel, binding, control, !binding.getCreateTypes().isEmpty());
		contributeExportCommand(context, control, () -> control.getTableControl().getView(),
			control::getExportRenderers, inputChannels);

		return control;
	}

	/**
	 * Where a row added now is created, see {@link RowSetBinding#getRowPlace(TLObject)}.
	 *
	 * @param containerChannel
	 *        The channel of {@link Config#getCreateContainer()}, {@code null} for a table creating its
	 *        rows without a container.
	 */
	private RowPlace rowPlace(ViewChannel containerChannel) {
		if (containerChannel == null) {
			return RowPlace.NONE;
		}
		if (!(containerChannel.get() instanceof TLObject value)) {
			return null;
		}
		TLObject container = TLFormObjectBase.editedObject(value);
		if (!container.tValid() || !TLModelUtil.isCompatibleInstance(_createReference.getOwner(), container)) {
			return null;
		}
		// The type of the container may override the reference.
		return container.tType().getPart(_createReference.getName()) instanceof TLReference reference
			? new RowPlace(container, reference)
			: null;
	}

	/**
	 * The type of the rows created in edit mode for a build of this table: the configured
	 * {@link Config#getCreateType() create type}, or the result of {@link Config#getCreateTypeExpr()}
	 * for the given input values.
	 *
	 * @param inputValues
	 *        The values of the {@link Config#getInputs() input channels}, in declaration order;
	 *        not consulted by a table with a fixed create type.
	 * @return The create type, {@code null} for a table offering no row creation - also where
	 *         {@link Config#getCreateTypeExpr()} reads a value the user must not read.
	 * @throws IllegalStateException
	 *         If {@link Config#getCreateTypeExpr()} computes something else than a model class, or one
	 *         the {@link Config#getCreateReference()} cannot hold.
	 */
	public TLClass createType(Object[] inputValues) {
		if (_createTypeExpr != null) {
			// A denied read offers no row creation (null), never another type, see
			// InputScript.valueOrNone(...).
			Object result = InputScript.valueOrNone(_createTypeExpr, inputValues(inputValues));
			if (result == null) {
				return null;
			}
			if (result instanceof TLClass type) {
				if (_createReference != null && !TLModelUtil.isCompatibleType(_createReference.getType(), type)) {
					throw new IllegalStateException("The '" + Config.CREATE_REFERENCE
						+ "' of a <table> cannot hold an object of the type computed by its '"
						+ Config.CREATE_TYPE_EXPR + "': " + type);
				}
				return type;
			}
			throw new IllegalStateException("The '" + Config.CREATE_TYPE_EXPR
				+ "' of a <table> must compute a model class, got: " + result);
		}
		TLModelPartRef ref = _config.getCreateType();
		if (ref == null) {
			return null;
		}
		try {
			return ref.resolveClass();
		} catch (ConfigurationException ex) {
			throw new RuntimeException("Failed to resolve create type: " + ref.qualifiedName(), ex);
		}
	}

	/**
	 * The {@link TLObject} rows of a query result; non-model entries are skipped.
	 */
	private static List<TLObject> tlObjectRows(Collection<?> rows) {
		List<TLObject> result = new ArrayList<>(rows.size());
		for (Object row : rows) {
			if (row instanceof TLObject object) {
				result.add(object);
			}
		}
		return result;
	}

	/**
	 * The outcome of a rows query: the rows it delivers, and what the security filter removed from
	 * them.
	 *
	 * @param rows
	 *        The rows to display.
	 * @param securityReport
	 *        The objects the current user must not read, which the query result therefore does not
	 *        contain.
	 */
	private record RowsResult(Collection<?> rows, SecurityFilterReport securityReport) {
		// Pure data.
	}

	/**
	 * Executes the rows query, observing what the current user's read rights removed from its
	 * result.
	 *
	 * @param rowsExecutor
	 *        The compiled rows expression.
	 * @param channelValues
	 *        The values of the input channels, passed as the expression arguments.
	 *
	 * @see #applyRowDiagnostics(ReactControl, SecurityFilterReport)
	 */
	private static RowsResult executeRows(Function<Object[], Object> rowsExecutor, Object[] channelValues) {
		SecurityFilterReport securityReport = new SecurityFilterReport();
		// A denied read shows no rows, see InputScript.valueOrNone(...).
		Object result = SecurityFilterReport.collect(securityReport,
			() -> InputScript.valueOrNone(() -> rowsExecutor.apply(channelValues)));
		return new RowsResult(toRows(result), securityReport);
	}

	/**
	 * Executes the rows query and reports its {@link SecurityFilterReport} to the given control.
	 *
	 * @param control
	 *        The control displaying the rows, {@code null} while it is not built yet.
	 *
	 * @see #executeRows(Function, Object[])
	 */
	private static Collection<?> refreshRows(Function<Object[], Object> rowsExecutor, Object[] channelValues,
			ReactControl control) {
		RowsResult result = executeRows(rowsExecutor, channelValues);
		if (control != null) {
			applyRowDiagnostics(control, result.securityReport());
		}
		return result.rows();
	}

	private static Collection<?> toRows(Object result) {
		if (result instanceof Collection<?> collection) {
			return collection;
		}
		return result == null ? Collections.emptyList() : Collections.singletonList(result);
	}

}
