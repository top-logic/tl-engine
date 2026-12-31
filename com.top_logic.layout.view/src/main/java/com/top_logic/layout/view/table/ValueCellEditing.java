/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;

import com.top_logic.base.locking.handler.LockHandler;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.component.WithCommitMessage;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.CommandErrors;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.field.FieldSpec;
import com.top_logic.layout.view.channel.DeletedObjects;
import com.top_logic.layout.view.form.AttributeOptions;
import com.top_logic.layout.view.form.BoundFieldModel;
import com.top_logic.layout.view.form.EditLevel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.RowSetOwner;
import com.top_logic.layout.view.I18NConstants;
import com.top_logic.layout.view.ViewMessages;
import com.top_logic.layout.view.command.ViewCommitMessage;
import com.top_logic.layout.view.form.FunctionFieldModel;
import com.top_logic.layout.view.form.FunctionFieldModel.Rejection;
import com.top_logic.layout.view.form.FunctionSelectFieldModel;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLType;
import com.top_logic.util.error.ErrorReporting;
import com.top_logic.util.error.TopLogicException;

/**
 * {@link CellEditing} of a cell whose value is read from the row and written back to it by
 * functions.
 *
 * <p>
 * Nothing but the two functions ties such a cell to its row, so a column over a value no attribute
 * holds is edited like one over an attribute: what the cell shows is what the value function
 * yields, and an edit is what the update function does with it.
 * </p>
 *
 * <p>
 * The control the value is entered with follows from the type of the column's values, which
 * therefore has to be known: a column whose values are of an unknown type cannot be edited. A value
 * chosen from options - an object of a class, a classifier of an enumeration - is chosen from the
 * options computed for the row when its cell is edited.
 * </p>
 */
public class ValueCellEditing implements CellEditing {

	/**
	 * The options the value of a cell is chosen from.
	 *
	 * @param forRow
	 *        Computes the options of the cell of a row, when the cell goes into editing.
	 * @param asComputed
	 *        Whether the options are offered in the order they are computed in, rather than in the
	 *        order of the type of the values, see {@link AttributeOptions#orderFor(TLType)}.
	 */
	public record Options(Function<Object, List<?>> forRow, boolean asComputed) {
		// Pure data.
	}

	private final ColumnType _type;

	private final Function<Object, Object> _value;

	private final BiConsumer<Object, Object> _update;

	private final Predicate<Object> _canUpdate;

	private final Options _options;

	/**
	 * Creates a {@link ValueCellEditing} of a value that is entered rather than chosen from
	 * options.
	 *
	 * @see #ValueCellEditing(ColumnType, Function, BiConsumer, Predicate, Options)
	 */
	public ValueCellEditing(ColumnType type, Function<Object, Object> value, BiConsumer<Object, Object> update,
			Predicate<Object> canUpdate) {
		this(type, value, update, canUpdate, null);
	}

	/**
	 * Creates a {@link ValueCellEditing}.
	 *
	 * @param type
	 *        What the column's values are, deciding which control edits them. Must be
	 *        {@link ColumnType#resolved() resolved}.
	 * @param value
	 *        Reads the cell value from a row, as the column displays it.
	 * @param update
	 *        Writes an edited value, receiving the row and the new value.
	 * @param canUpdate
	 *        Which rows offer the edit.
	 * @param options
	 *        The options the value of a row is chosen from, {@code null} for a value that is
	 *        entered rather than chosen.
	 */
	public ValueCellEditing(ColumnType type, Function<Object, Object> value, BiConsumer<Object, Object> update,
			Predicate<Object> canUpdate, Options options) {
		_type = type;
		_value = value;
		_update = update;
		_canUpdate = canUpdate;
		_options = options;
	}

	/**
	 * How a cell written back by the given update is edited: not at all for a column writing
	 * nothing back, and not at all for one whose values are of an unknown type - which control
	 * enters a value follows from that type.
	 *
	 * <p>
	 * This is the one place deciding whether a column over a computed value offers an edit, so that
	 * a single column and a whole set of them answer it alike.
	 * </p>
	 *
	 * @param type
	 *        What the column's values are, deciding which control edits them.
	 * @param value
	 *        Reads the cell value from a row, as the column displays it.
	 * @param update
	 *        Writes an edited value, receiving the row and the new value, or {@code null} for a
	 *        column that is displayed but not edited.
	 * @param canUpdate
	 *        Which rows offer the edit, or {@code null} where every row of the column does.
	 * @param options
	 *        The options the value of a row is chosen from, {@code null} for a value that is
	 *        entered rather than chosen.
	 */
	public static CellEditing forUpdate(ColumnType type, Function<Object, Object> value,
			BiConsumer<Object, Object> update, Predicate<Object> canUpdate, Options options) {
		if (update == null || !type.resolved()) {
			return null;
		}
		return new ValueCellEditing(type, value, update, canUpdate == null ? row -> true : canUpdate, options);
	}

	/**
	 * The options the edited value of a row is chosen from, or {@code null} where a value of the
	 * given type is entered rather than chosen.
	 *
	 * <p>
	 * A value of a class or an enumeration is chosen from what the given expression computes for
	 * the row, in the order it computes them, or, without an expression, from the options of the
	 * type, in the order of the type, see
	 * {@link AttributeOptions#optionsFor(TLType, java.util.function.Supplier)}.
	 * </p>
	 *
	 * @param type
	 *        What the column's values are.
	 * @param options
	 *        The function computing the options for a row, {@code null} for the options of the
	 *        type.
	 */
	public static Options options(ColumnType type, Function<Object, Object> options) {
		if (!type.resolved() || !AttributeOptions.isStructuralSelect(type.type())) {
			return null;
		}
		TLType valueType = type.type();
		if (options == null) {
			return new Options(row -> AttributeOptions.optionsFor(valueType), false);
		}
		return new Options(row -> AttributeOptions.optionsFor(valueType, () -> options.apply(row)), true);
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * A cell whose value the user may not read, the {@link ColumnProviderService#UNREADABLE}
	 * marker, is not edited, like the cell of an attribute the user may not read.
	 * </p>
	 */
	@Override
	public boolean canEdit(Object row) {
		return !ColumnProviderService.hasUnreadable(value(row)) && _canUpdate.test(row);
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * The result is a {@link ValueCellEditing} as well, so that its cells are still edited in place
	 * where the table edits in place, see
	 * {@link ColumnSetup#buildInPlaceColumn(java.util.function.Consumer, LockHandler, WithCommitMessage, CellRejections, CellCommands)}.
	 * </p>
	 */
	@Override
	public ValueCellEditing restrictedTo(Predicate<Object> rows) {
		return new ValueCellEditing(_type, _value, _update, _canUpdate.and(rows), _options);
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * A value chosen from options is edited by a {@link FunctionSelectFieldModel} offering the
	 * options computed for the row now.
	 * </p>
	 */
	@Override
	public BoundFieldModel createModel(Object row, RowSetOwner owner, EditLevel level) {
		return newModel(row, _update, options(row));
	}

	/**
	 * Creates the field model of a cell edited in place, outside a form: each value the
	 * control sends is written at once, in a transaction of its own.
	 *
	 * <p>
	 * There is no buffer to apply on save, so the update function writes where the value lives
	 * when the user enters it. A failing write is rolled back. If it fails with a message for the
	 * user - a constraint of the model rejects the value, for instance -, the cell goes on showing
	 * the rejected value and has all messages of the failure as its error, see
	 * {@link FunctionFieldModel#setRejectionReason(Function)}. An
	 * {@link ErrorReporting#isInternalError(Throwable) internal error} is thrown, and the field
	 * holds the stored value.
	 * </p>
	 *
	 * <p>
	 * A persistent row object is locked while the value is written, and the lock is released right
	 * after. When someone else holds the lock - e.g. a form editing the object -, nothing is
	 * written: the cell shows the stored value again, and the user is told that the value was not
	 * saved and who holds the lock (see {@link ViewMessages#lockConflict}).
	 * </p>
	 *
	 * @param context
	 *        The context the cell is displayed in, which a refused write is reported to.
	 * @param row
	 *        The row whose cell is edited, for which {@link #canEdit(Object)} holds.
	 * @param lockHandler
	 *        Locks the row object while a value is written. It holds no lock between two writes,
	 *        so the cells of one table share it.
	 * @param commitMessage
	 *        The configuration of the message annotated to the change, filled with the label the row
	 *        has before the change. {@code null} for the default message naming the row.
	 * @param written
	 *        Called after a value was written, when the field shows it, e.g. to update the other
	 *        cells of the table; {@code null} for nothing.
	 */
	public FunctionFieldModel createInPlaceModel(ReactContext context, Object row, LockHandler lockHandler,
			WithCommitMessage commitMessage, Runnable written) {
		BiConsumer<Object, Object> update = _update;
		FunctionFieldModel result =
			newModel(row, (object, value) -> inTransaction(ViewCommitMessage.forEdit(commitMessage, object),
				() -> update.accept(object, value)), options(row));
		result.setWriteGuard((object, write) -> lockedWrite(context, object, lockHandler, write));
		result.setRejectionReason(ValueCellEditing::rejectionReason);
		result.setAfterSetValue(written);
		return result;
	}

	/**
	 * Brings the field model of a cell edited in place up to date with its row, so that the input
	 * displaying it stays: it shows the value stored now, unless it shows a rejected input, and a
	 * value is chosen from the options computed for the row now. Nothing is written.
	 *
	 * @param model
	 *        The model created by
	 *        {@link #createInPlaceModel(ReactContext, Object, LockHandler, WithCommitMessage, Runnable)} for the row, or
	 *        for another object that was the same row.
	 * @param row
	 *        The row as it is now.
	 * @return Whether the model shows the cell as it is now; <code>false</code> if the cell must be
	 *         built again, because its row does not offer the edit any more or because it shows a
	 *         rejected choice of an object deleted meanwhile.
	 */
	public boolean updateInPlaceModel(FunctionFieldModel model, Object row) {
		if (DeletedObjects.isDeleted(row) || !canEdit(row)) {
			return false;
		}
		Rejection rejection = model.getRejection();
		if (rejection != null && DeletedObjects.withoutDeleted(rejection.value()) != rejection.value()) {
			return false;
		}
		if (model instanceof FunctionSelectFieldModel select) {
			List<?> options = options(row);
			if (!Objects.equals(options, select.getOptions())) {
				select.setOptions(options);
			}
		}
		model.rebind(row);
		return true;
	}

	/**
	 * All messages of a failed write that tells the user why the value is rejected, {@code null} for
	 * an internal error.
	 */
	private static ResKey rejectionReason(RuntimeException failure) {
		if (ErrorReporting.isInternalError(failure)) {
			return null;
		}
		CommandErrors.log(failure, "Writing a table cell", ValueCellEditing.class);
		return CommandErrors.reason(failure);
	}

	/**
	 * Runs the given write of a value of the given row object while the object is locked.
	 *
	 * @return Whether the value was written; {@code false} when someone else holds the lock, which
	 *         is reported to the given context.
	 */
	private static boolean lockedWrite(ReactContext context, Object object, LockHandler lockHandler,
			Runnable write) {
		if (!(object instanceof TLObject persistent) || persistent.tTransient()) {
			// An object other sessions cannot see needs no lock.
			write.run();
			return true;
		}
		try {
			lockHandler.acquireLock(object);
		} catch (TopLogicException ex) {
			ViewMessages.lockConflict(context, I18NConstants.CELL_VALUE_NOT_SAVED, ex);
			return false;
		}
		try {
			write.run();
		} finally {
			lockHandler.releaseLock();
		}
		return true;
	}

	/**
	 * Creates the field model of a cell edited in place that its row does not offer the edit on:
	 * the cell shows its value with the control of the column, but disabled.
	 *
	 * <p>
	 * A matrix edited in place thereby looks the same in every cell - a check box -, while a cell
	 * whose value is fixed (derived from another one, say) is visibly and semantically not
	 * editable.
	 * </p>
	 *
	 * @param row
	 *        The row whose cell is displayed, for which {@link #canEdit(Object)} does not hold.
	 */
	public BoundFieldModel createReadOnlyModel(Object row) {
		// Nothing is chosen, so no options are offered besides the value shown.
		BoundFieldModel result = newModel(row, (object, value) -> {
			throw new IllegalStateException("The cell is not editable: " + object);
		}, _options == null ? null : Collections.emptyList());
		// Disabled rather than only read-only, so that the control looks and announces itself as
		// not editable.
		result.setEditable(false);
		result.setDisabled(true);
		return result;
	}

	/**
	 * The options the value of the given row is chosen from, {@code null} for a value that is
	 * entered.
	 */
	private List<?> options(Object row) {
		return _options == null ? null : _options.forRow().apply(row);
	}

	/**
	 * The field model of the cell of the given row, writing through the given function.
	 *
	 * @param options
	 *        The options the value is chosen from, {@code null} for a value that is entered.
	 */
	private FunctionFieldModel newModel(Object row, BiConsumer<Object, Object> write, List<?> options) {
		if (options == null) {
			return new FunctionFieldModel(row, _value, write);
		}
		return new FunctionSelectFieldModel(row, _value, write, options, _type.multiple());
	}

	/**
	 * The value the cell of the given row shows.
	 */
	public Object value(Object row) {
		return _value.apply(row);
	}

	private static void inTransaction(ResKey commitMessage, Runnable write) {
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction(commitMessage)) {
			write.run();
			tx.commit();
		}
	}

	@Override
	public ReactControl createControl(ReactContext context, Object row, BoundFieldModel model) {
		// The column header says what the cell holds, so the field itself carries no label.
		FieldSpec field = FieldControlService.cellSpec(
			FieldControlService.fieldSpec(_type.type(), _type.annotations(), null, _type.multiple(), model));
		if (_options != null && _options.asComputed()) {
			field.setOptionOrder(null);
		}
		return FieldControlService.getInstance().createFieldControl(context, _type.type(), _type.annotations(), field,
			model, null);
	}

}
