/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.Collection;
import java.util.List;

import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.model.ChannelObjects;
import com.top_logic.model.TLObject;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.table.Column;
import com.top_logic.table.Row;
import com.top_logic.table.RowSource;

/**
 * How a {@link RowSetTableControl} arranges its rows: where its {@link RowSource} takes them from,
 * how they follow the model outside an edit session, how its selection is bound, and how a row
 * relates to its {@link Row#key() key} in the table.
 *
 * <p>
 * The {@link RowSetTableControl} builds a table anew on every switch between view and edit mode.
 * For each build it {@link #release() releases} what it bound to the previous table,
 * {@link #createSource(List, RowSetEditSession, List) creates the source} of the new one,
 * {@link #bindSelection binds its selection} and - outside an edit session -
 * {@link #observe(Display) observes} the model for it. While the session runs, the rows are
 * frozen: they change only when the session replaces them, see {@link #setRows(List)}.
 * </p>
 */
public interface RowArrangement {

	/**
	 * What a {@link RowArrangement} tells the table displaying its rows.
	 */
	interface Display {

		/**
		 * The rows were computed anew and are in the source: the table builds its cells again and
		 * pushes its rows.
		 */
		void rowsReplaced();

		/**
		 * An input changed that leaves the rows and their cells as they are: what the table
		 * computes from the inputs apart from the rows is computed again.
		 */
		void inputsChanged();
	}

	/**
	 * Creates the source of a table built with the given columns, holding the given rows.
	 *
	 * @param rows
	 *        The row objects of the table: those of the running edit session, or those of the
	 *        binding outside one.
	 * @param session
	 *        The running edit session the rows are edited in, {@code null} outside one. An
	 *        arrangement computing its rows when it shows them lets the session
	 *        {@link RowSetEditSession#adoptRows(java.util.Collection) adopt} them.
	 * @param columns
	 *        The columns of the table.
	 */
	RowSource<TLObject> createSource(List<? extends TLObject> rows, RowSetEditSession session,
			List<Column<TLObject, ?>> columns);

	/**
	 * How the rows of the source {@link #createSource(List, RowSetEditSession, List) created} last
	 * are represented on the channels of the table: its
	 * {@link #bindSelection(TableViewControl, ViewChannel) selection} and its displayed rows.
	 *
	 * <p>
	 * Both the {@link Row#key() key} and the row object of a row can be
	 * {@link ChannelObjects#toChannel(Object) converted}.
	 * </p>
	 */
	ChannelObjects channelObjects();

	/**
	 * Binds the selection of the given table, built over the source
	 * {@link #createSource(List, RowSetEditSession, List) created} last, two-way to the given
	 * channel.
	 *
	 * <p>
	 * The channel holds the stored objects of the selected rows, also while a session edits them
	 * through buffers. A row added in the session is left out until it is saved, see
	 * {@link RowChannelObjects}.
	 * </p>
	 *
	 * @param table
	 *        The table whose selection is bound.
	 * @param channel
	 *        The selection channel, {@code null} for a table publishing no selection.
	 */
	void bindSelection(TableViewControl<TLObject> table, ViewChannel channel);

	/**
	 * Drops the {@link #bindSelection(TableViewControl, ViewChannel) selection binding}, leaving the
	 * selection of the table and the value of the channel as they are; the observation of the rows
	 * goes on.
	 *
	 * <p>
	 * The selection can be bound again by {@link #bindSelection(TableViewControl, ViewChannel)},
	 * which displays the value the channel holds then.
	 * </p>
	 */
	void unbindSelection();

	/**
	 * Begins to follow the model and the inputs with the rows of the source
	 * {@link #createSource(List, RowSetEditSession, List) created} last, telling the given display
	 * about every change.
	 *
	 * <p>
	 * Called outside an edit session only. The observation takes effect while the arrangement is
	 * {@link #attach(ModelScope) attached}.
	 * </p>
	 */
	void observe(Display display);

	/**
	 * Drops the rows of deleted objects while the arrangement {@link #observe(Display) observes} the
	 * model, and tells the display if there were any.
	 *
	 * <p>
	 * Called before the table draws its rows again for a reason the arrangement does not know, while
	 * the deletion may not have been reported yet.
	 * </p>
	 */
	void dropDeletedRows();

	/**
	 * Lets the rows of the source {@link #createSource(List, RowSetEditSession, List) created} last
	 * for a running edit session tell the given display when they change on their own.
	 *
	 * <p>
	 * Called while an edit session runs, instead of {@link #observe(Display)}. The rows of most
	 * arrangements change only when the session replaces them, see {@link #setRows(List)}; an
	 * arrangement computing its rows from the edited values - a tree computing its child lists over
	 * the buffers of the session - tells the display when they change.
	 * </p>
	 */
	default void followSession(Display display) {
		// The rows change through setRows() only.
	}

	/**
	 * Lets the rows of the source {@link #createSource(List, RowSetEditSession, List) created} last
	 * for a running edit session of a table that edits its rows itself (see {@link RowByRowEdit})
	 * tell the given display when the model or the inputs changed what they are computed from.
	 *
	 * <p>
	 * Called in addition to {@link #followSession(Display)}. Such a session runs for as long as the
	 * table is displayed, so its rows follow the model and the inputs like those of a table that is
	 * not edited: the display reads them anew in a new session, once no row holds unsaved changes.
	 * {@link Display#rowsReplaced()} tells that the rows computed now may differ from the edited
	 * ones; the rows of the source stay the edited ones. The observation takes effect while the
	 * arrangement is {@link #attach(ModelScope) attached}.
	 * </p>
	 */
	void followModel(Display display);

	/**
	 * The {@link Row#key() keys} of the rows to expand, from the top down, so that the row of the
	 * row with the given key is displayed.
	 *
	 * <p>
	 * Empty for rows that are no parts of other rows, as those of a flat table.
	 * </p>
	 */
	default Collection<?> ancestorKeys(Object rowKey) {
		return List.of();
	}

	/**
	 * Begins or resumes the {@link #observe(Display) observation} on the given scope.
	 */
	void attach(ModelScope scope);

	/**
	 * Begins or resumes the {@link #followModel(Display) observation} on the given scope for a table
	 * that has just been built from the rows as they are now.
	 *
	 * <p>
	 * The {@link Display} is not told about changes it may have missed before: it builds the table
	 * anew when the rows are {@link Display#rowsReplaced() replaced}, so it would be built over and
	 * over again.
	 * </p>
	 */
	default void attachRebuilt(ModelScope scope) {
		attach(scope);
	}

	/**
	 * Computes the {@link #observe(Display) observed} rows again and tells the display if they are
	 * others than those at hand: they may depend on objects the arrangement does not observe.
	 *
	 * <p>
	 * Without effect while the arrangement is not {@link #attach(ModelScope) attached}.
	 * </p>
	 */
	default void recheckRows() {
		// The rows change with the observed objects only.
	}

	/**
	 * Suspends the {@link #observe(Display) observation}: the rows stay as they are until the
	 * arrangement is {@link #attach(ModelScope) attached} again.
	 */
	void detach();

	/**
	 * Ends the {@link #observe(Display) observation} for the table built last and drops its
	 * {@link #bindSelection(TableViewControl, ViewChannel) selection binding}.
	 *
	 * <p>
	 * An arrangement keeping its rows across the builds - a tree whose expansion the next table
	 * takes over - may suspend its observation instead of dropping it, and catch up on what changed
	 * meanwhile when it {@link #observe(Display) observes} for a table again.
	 * </p>
	 */
	void release();

	/**
	 * Replaces the rows of the source {@link #createSource(List, RowSetEditSession, List) created}
	 * last while an edit session runs.
	 *
	 * @param rows
	 *        The row objects of the session.
	 */
	void setRows(List<? extends TLObject> rows);

	/**
	 * Lets the {@link #bindSelection(TableViewControl, ViewChannel) selection channel} follow after
	 * the table displays the rows {@link #setRows(List) set} last: when a selected row is gone, the
	 * channel names what is left of the selection.
	 *
	 * <p>
	 * An arrangement whose selection binding observes the rows itself has nothing to do.
	 * </p>
	 */
	default void rowsRefreshed() {
		// The selection binding observes the rows.
	}

	/**
	 * Lets the {@link #bindSelection(TableViewControl, ViewChannel) selection channel} follow after
	 * the table asked again which rows can be selected, see
	 * {@link TableViewControl#setSelectable(java.util.function.Predicate)}: the object of a row that
	 * cannot be selected any more leaves the channel.
	 */
	void selectabilityChanged();

	/**
	 * The {@link Row#key() keys} of the rows displaying the given row object: a tree may hold an
	 * object at several places.
	 */
	Collection<Object> keys(TLObject row);

	/**
	 * The {@link Row#key() key} of the row displaying a row object that was just added.
	 *
	 * @param row
	 *        The added row object.
	 * @param origin
	 *        The key of the row the user added it from: the selected row, or the copied one;
	 *        {@code null} for none. It decides between several rows displaying the added object.
	 */
	default Object addedKey(TLObject row, Object origin) {
		return keys(row).iterator().next();
	}

	/**
	 * The {@link Row#key() key} of the row standing for the given object in the source
	 * {@link #createSource(List, RowSetEditSession, List) created} last.
	 *
	 * <p>
	 * A table built anew finds the rows of the table before with it: a row keyed by its row object
	 * has another key when a session begins or ends, and a new row that was saved is the row of its
	 * stored object, see {@link RowSetEditSession#savedObject(TLObject)}.
	 * </p>
	 *
	 * @param object
	 *        A stored object, the new object of a row, a buffer of one of them, or the key of a row
	 *        in a source created before.
	 * @return The key; for an object without row, a value that is the key of no row.
	 */
	Object currentKey(Object object);

	/**
	 * The row object displayed in the row with the given {@link Row#key() key}, {@code null} where
	 * the key names no row object.
	 */
	TLObject row(Object key);

}
