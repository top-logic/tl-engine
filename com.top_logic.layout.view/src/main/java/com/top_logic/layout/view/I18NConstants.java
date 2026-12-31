/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view;

import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;
import com.top_logic.basic.util.ResKey3;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants for the view system.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en Edit
	 */
	public static ResKey FORM_EDIT;

	/**
	 * @en Apply
	 */
	public static ResKey FORM_APPLY;

	/**
	 * @en Save
	 */
	public static ResKey FORM_SAVE;

	/**
	 * @en Cancel
	 */
	public static ResKey FORM_CANCEL;

	/**
	 * @en No object selected.
	 */
	public static ResKey FORM_NO_MODEL;

	/**
	 * @en The object is shown read-only.
	 */
	public static ResKey FORM_SHOWN_READ_ONLY;

	/**
	 * @en Currently not editable
	 * @tooltip You are already editing the object "{1}" ({0}) somewhere else, e.g. in another form,
	 *          table or window. Save or cancel the edit there first.
	 */
	public static ResKey2 ERROR_LOCK_CONFLICT_OWN__TYPE_OBJECT;

	/**
	 * @en Currently not editable
	 * @tooltip The object "{1}" ({0}) is currently being edited by another user, please try again
	 *          later.
	 */
	public static ResKey2 ERROR_LOCK_CONFLICT__TYPE_OBJECT;

	/**
	 * @en Currently not editable
	 * @tooltip The object "{1}" ({0}) is currently being edited by {2}, please try again later.
	 */
	public static ResKey3 ERROR_LOCK_CONFLICT__TYPE_OBJECT_OWNER;

	/**
	 * @en Your input was discarded because you are not allowed to save it.
	 */
	public static ResKey INPUT_DISCARDED;

	/**
	 * @en {0}, {1}: {2}
	 */
	public static ResKey3 INPUT_DISCARDED_VALUES__OBJECT_ATTRIBUTES_REASON;

	/**
	 * @en New object of type "{0}": {1}
	 */
	public static ResKey2 INPUT_DISCARDED_CREATION__TYPE_REASON;

	/**
	 * @en Deletion of "{0}": {1}
	 */
	public static ResKey2 INPUT_DISCARDED_DELETION__OBJECT_REASON;

	/**
	 * @en The value was not saved.
	 */
	public static ResKey CELL_VALUE_NOT_SAVED;

	/**
	 * @en The row was not added.
	 */
	public static ResKey ROW_NOT_ADDED;

	/**
	 * @en The unsaved input is lost, because the object was deleted.
	 */
	public static ResKey INPUT_LOST_OBJECT_DELETED;

	/**
	 * @en The unsaved input is lost, because the form or table this dialog was opened from is no longer being edited.
	 */
	public static ResKey INPUT_LOST_EDIT_ENDED;

	/**
	 * @en The object can no longer be edited here, because the form or table this dialog was opened from is no longer being edited.
	 */
	public static ResKey ERROR_OUTER_EDIT_ENDED;

	/**
	 * @en No configuration to edit.
	 */
	public static ResKey CONFIG_FORM_NO_MODEL;

	/**
	 * @en Detail
	 */
	public static ResKey ATTRIBUTE_TABLE_DETAIL;

	/**
	 * @en Delete
	 */
	public static ResKey ATTRIBUTE_TABLE_DELETE;

	/**
	 * @en Remove
	 * @tooltip Removes the object from the table. The object itself is kept.
	 */
	public static ResKey ATTRIBUTE_TABLE_UNLINK;

	/**
	 * @en The rows are sorted or grouped by a column. Remove the sort and the grouping to change their order.
	 */
	public static ResKey ERROR_ROW_ORDER_HIDDEN_BY_SORT;

	/**
	 * @en Add
	 */
	public static ResKey ATTRIBUTE_TABLE_ADD;

	/**
	 * @en Copy
	 * @tooltip Adds a copy of the row, with the values entered in it and copies of its parts.
	 */
	public static ResKey ATTRIBUTE_TABLE_COPY;

	/**
	 * @en The attribute "{0}" of the type "{1}" is no reference: its values cannot be the rows of a
	 *     table.
	 */
	public static ResKey2 ERROR_ROW_ATTRIBUTE_NO_REFERENCE__ATTRIBUTE_TYPE;

	/**
	 * @en The new row cannot be saved: "{0}" of "{1}" already has a value.
	 */
	public static ResKey2 ERROR_ROW_REFERENCE_HAS_VALUE__REFERENCE_CONTAINER;

	/**
	 * @en The row "{0}" cannot be saved with this form: it refers to "{1}", which is not stored yet.
	 */
	public static ResKey2 ERROR_ROW_REFERS_TO_NEW_OBJECT__ROW_OBJECT;

	/**
	 * @en Delete selected
	 */
	public static ResKey TABLE_REMOVE_SELECTED_ROWS;

	/**
	 * @en Remove selected
	 * @tooltip Removes the selected objects from the table. The objects themselves are kept.
	 */
	public static ResKey TABLE_UNLINK_SELECTED_ROWS;

	/**
	 * @en Transfer values
	 * @tooltip Shows a button in each editable cell that sets the value of the cell in the same
	 *          column of the selected rows. Several rows can be selected while the mode is on.
	 */
	public static ResKey TABLE_TRANSFER_VALUES;

	/**
	 * @en {0} cells set, {1} skipped.
	 */
	public static ResKey2 TABLE_VALUES_TRANSFERRED__SET_SKIPPED;

	/**
	 * @en Save row
	 * @tooltip Saves the changes of the edited row.
	 */
	public static ResKey TABLE_SAVE_ROW;

	/**
	 * @en Discard row
	 * @tooltip Discards the changes of the edited row.
	 */
	public static ResKey TABLE_DISCARD_ROW;

	/**
	 * @en The table has no rows.
	 */
	public static ResKey ERROR_TABLE_HAS_NO_ROWS;

	/**
	 * @en No row is being edited.
	 */
	public static ResKey ERROR_NO_ROW_EDITED;

	/**
	 * @en The row cannot be edited.
	 */
	public static ResKey ERROR_ROW_NOT_EDITABLE;

	/**
	 * @en Select exactly one row to add the new row below.
	 */
	public static ResKey ERROR_NO_PARENT_ROW_SELECTED;

	/**
	 * @en No row can be added here.
	 */
	public static ResKey ERROR_NO_ROW_CREATION;

	/**
	 * @en Delete {0}?
	 */
	public static ResKey1 TABLE_DELETE_ROW__ROW;

	/**
	 * @en Delete the new row?
	 */
	public static ResKey TABLE_DELETE_NEW_ROW;

	/**
	 * @en Delete the row without a name?
	 */
	public static ResKey TABLE_DELETE_UNNAMED_ROW;

	/**
	 * @en Delete the following rows: {0}?
	 */
	public static ResKey1 TABLE_DELETE_ROWS__ROWS;

	/**
	 * @en new row
	 *
	 * @see #TABLE_DELETE_ROWS__ROWS
	 */
	public static ResKey TABLE_NEW_ROW;

	/**
	 * @en row without a name
	 *
	 * @see #TABLE_DELETE_ROWS__ROWS
	 */
	public static ResKey TABLE_UNNAMED_ROW;

	/**
	 * @en Deleted {0} rows of a table.
	 */
	public static ResKey1 TABLE_ROWS_DELETED__ROWS;

	/**
	 * @en Export to Excel
	 * @tooltip Saves the displayed rows and columns of the table as Excel file.
	 */
	public static ResKey TABLE_EXPORT_EXCEL;

	/**
	 * @en {0} / {1}
	 */
	public static ResKey2 EMBEDDED_COLUMN_LABEL__PREFIX_COLUMN;

	/**
	 * @en Cannot save view "{0}": no writable IDE file found.
	 */
	public static ResKey1 ERROR_SAVE_VIEW_NO_IDE_FILE__PATH;

	/**
	 * @en Failed to save view "{0}".
	 */
	public static ResKey1 ERROR_SAVE_VIEW_FAILED__PATH;

	/**
	 * @en View "{0}" cannot be displayed.
	 */
	public static ResKey1 ERROR_DISPLAYING_VIEW__PATH;

	/**
	 * @en View "{0}" was not saved, because it could not be loaded again afterwards. Correct the
	 *     reported settings and save again. {1}
	 */
	public static ResKey2 ERROR_SAVE_VIEW_NOT_LOADABLE__PATH_DETAILS;

	/**
	 * @en This view could not be loaded.
	 */
	public static ResKey ERROR_VIEW_NOT_LOADED;

	/**
	 * @en The channel "{0}" is bound, but the view "{1}" declares no channel of that name. Declare
	 *     the channel in the view or remove the binding.
	 */
	public static ResKey2 ERROR_UNDECLARED_CHANNEL__CHANNEL_VIEW;

	/**
	 * @en This view could not be displayed.
	 */
	public static ResKey ERROR_VIEW_NOT_DISPLAYED;

	/**
	 * @en Occurred at {0}.
	 */
	public static ResKey1 ERROR_VIEW_NOT_DISPLAYED_TIME__TIME;

	/**
	 * @en Try again
	 * @tooltip Builds the view anew.
	 */
	public static ResKey VIEW_RETRY;

	/**
	 * @en Add element...
	 */
	public static ResKey DESIGNER_ADD_CHILD;

	/**
	 * @en View Designer
	 */
	public static ResKey DESIGNER_TITLE;

	/**
	 * @en View Designer: {0}
	 */
	public static ResKey1 DESIGNER_TITLE__VIEW;

	/**
	 * @en Remove
	 */
	public static ResKey DESIGNER_REMOVE;

	/**
	 * @en Move up
	 */
	public static ResKey DESIGNER_MOVE_UP;

	/**
	 * @en Move down
	 */
	public static ResKey DESIGNER_MOVE_DOWN;

	/**
	 * @en Add element
	 */
	public static ResKey DESIGNER_ADD_DIALOG_TITLE;

	/**
	 * @en Element type
	 */
	public static ResKey DESIGNER_ADD_DIALOG_TYPE;

	/**
	 * @en Opens the view "{0}" in the designer.
	 */
	public static ResKey1 DESIGNER_VIEW_LINK__PATH;

	/**
	 * @en Invalid view: {0}
	 */
	public static ResKey1 DESIGNER_INVALID_VIEW__PATH;

	/**
	 * @en The referenced view "{0}" cannot be loaded: {1}
	 */
	public static ResKey2 DESIGNER_INVALID_VIEW__PATH_DETAILS;

	/**
	 * @en The view "{0}" cannot be opened in the designer: {1}
	 */
	public static ResKey2 ERROR_OPEN_VIEW_FAILED__PATH_DETAILS;

	/**
	 * @en {1} of {0}
	 */
	public static ResKey2 DESIGNER_STORED_VIEW__OBJECT_ATTRIBUTE;

	/**
	 * @en The value of "{0}" is no view configuration.
	 */
	public static ResKey1 ERROR_NOT_A_STORED_VIEW__ATTRIBUTE;

	/**
	 * @en Saved the view "{0}" in the View Designer.
	 */
	public static ResKey1 DESIGNER_SAVED_STORED_VIEW__VIEW;

	/**
	 * @en The attribute "{0}" stores no view configuration.
	 */
	public static ResKey1 ERROR_NO_VIEW_ATTRIBUTE__ATTRIBUTE;

	/**
	 * @en The view of "{0}" cannot be edited: the value is no object.
	 */
	public static ResKey1 ERROR_NO_OBJECT_TO_DESIGN__ATTRIBUTE;

	/**
	 * @en Edit Layout
	 */
	public static ResKey DASHBOARD_EDIT;

	/**
	 * @en Done
	 */
	public static ResKey DASHBOARD_DONE;

	/**
	 * @en A value of type "{0}" cannot be displayed as HTML.
	 */
	public static ResKey1 ERROR_HTML_UNSUPPORTED_VALUE__TYPE;

	/**
	 * @en The document "{0}" is of content type "{1}" and therefore not HTML.
	 */
	public static ResKey2 ERROR_HTML_UNSUPPORTED_CONTENT_TYPE__NAME_TYPE;

	/**
	 * @en The document "{0}" cannot be read.
	 */
	public static ResKey1 ERROR_HTML_NOT_READABLE__NAME;

	/**
	 * @en The HTML content cannot be rendered.
	 */
	public static ResKey ERROR_HTML_NOT_RENDERABLE;

	/**
	 * @en This target does not accept the dragged objects.
	 */
	public static ResKey ERROR_DROP_REFUSED;

	/**
	 * @en This target does not accept the file.
	 */
	public static ResKey ERROR_FILE_REFUSED;

	/**
	 * @en The entry "{0}" contains a comma. The values of this field are stored separated by commas,
	 *     so a single value cannot contain one.
	 */
	public static ResKey1 ERROR_ENTRY_CONTAINS_SEPARATOR__TEXT;

	/**
	 * @en The text is no view configuration: {0}
	 */
	public static ResKey1 ERROR_NO_VIEW_DEFINITION__PROBLEM;

	/**
	 * @en Saved: {0}.
	 */
	public static ResKey1 DESIGNER_SAVED__VIEWS;

	/**
	 * @en There are no changes to save.
	 */
	public static ResKey DESIGNER_NOTHING_TO_SAVE;

	/**
	 * @en "{0}" is no color role. A script computing a color role yields one of the names {1}, or
	 *     nothing for no role.
	 */
	public static ResKey2 ERROR_UNKNOWN_COLOR_ROLE__VALUE_ROLES;

	/**
	 * @en The query parameter "{0}" is reserved for the name of the browser tab and cannot be bound
	 *     to a channel, at {1}.
	 */
	public static ResKey2 ERROR_RESERVED_QUERY_PARAM__NAME_LOCATION;

	/**
	 * @en A value input has no object the view of a "{0}" annotation could edit. Remove the
	 *     annotation from the input at {1}.
	 */
	public static ResKey2 ERROR_ATTRIBUTE_VIEW_ON_VALUE_INPUT__ANNOTATION_LOCATION;

	/**
	 * @en The fields cannot be displayed, because the expression computing their object yields a value
	 *     that is no single object.
	 */
	public static ResKey ERROR_OBJECT_FIELDS_NEED_SINGLE_OBJECT;

	/**
	 * @en {0}, {1}
	 */
	public static ResKey2 CELL_COMMAND_NAME__VALUE_COLUMN;

	static {
		initConstants(I18NConstants.class);
	}
}
