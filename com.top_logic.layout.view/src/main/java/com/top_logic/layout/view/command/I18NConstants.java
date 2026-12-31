/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;
import com.top_logic.basic.util.ResKey3;
import com.top_logic.basic.util.ResKey5;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants for this package.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en Confirmation
	 */
	public static ResKey CONFIRM_TITLE;

	/**
	 * @en Information
	 */
	public static ResKey NOTIFY_TITLE_INFO;

	/**
	 * @en Warning
	 */
	public static ResKey NOTIFY_TITLE_WARNING;

	/**
	 * @en Error
	 */
	public static ResKey NOTIFY_TITLE_ERROR;

	/**
	 * @en Language
	 */
	public static ResKey LANGUAGE_GROUP;

	/**
	 * @en Theme
	 */
	public static ResKey THEME_GROUP;

	/**
	 * @en Density
	 */
	public static ResKey DENSITY_GROUP;

	/**
	 * @en Normal
	 */
	public static ResKey DENSITY_NORMAL;

	/**
	 * @en Compact
	 */
	public static ResKey DENSITY_COMPACT;

	/**
	 * @en Tables
	 */
	public static ResKey TABLES_GROUP;

	/**
	 * @en Striped rows
	 */
	public static ResKey TABLE_STRIPED_ROWS;

	/**
	 * @en Column lines
	 */
	public static ResKey TABLE_COLUMN_LINES;

	/**
	 * @en Changed language of "{0}".
	 */
	public static ResKey1 CHANGED_LANGUAGE__USER;

	/**
	 * @en Reset personal configuration of "{0}".
	 */
	public static ResKey1 RESET_PERSONAL_CONFIGURATION__USER;

	/**
	 * @en Start on this page
	 */
	public static ResKey START_ON_THIS_PAGE;

	/**
	 * @en This page is now the one you start on.
	 */
	public static ResKey START_PAGE_REMEMBERED;

	/**
	 * @en You no longer start on a particular page.
	 */
	public static ResKey START_PAGE_FORGOTTEN;

	/**
	 * @en This page has no address of its own, so it cannot be the one you start on.
	 */
	public static ResKey START_PAGE_NOT_ADDRESSABLE;

	/**
	 * @en Action ''{0}'' may not suspend inside a transaction. Place the guard (e.g. a confirmation)
	 *     before the surrounding &lt;with-transaction&gt;.
	 */
	public static ResKey1 ERROR_SUSPEND_NOT_ALLOWED_IN_TRANSACTION__ACTION;

	/**
	 * @en The command ''{0}'' referenced at {1} is not declared by any enclosing element. Declared
	 *     there: {2}.
	 */
	public static ResKey3 ERROR_UNKNOWN_COMMAND_REF__NAME_LOCATION_AVAILABLE;

	/**
	 * @en The command ''{0}'' referenced at {1} is not declared: no enclosing element declares a
	 *     command with a name.
	 */
	public static ResKey2 ERROR_NO_COMMAND_TO_REFERENCE__NAME_LOCATION;

	/**
	 * @en System
	 */
	public static ResKey THEME_FOLLOW_SYSTEM;

	/**
	 * @en Follows the operating system · {0}
	 */
	public static ResKey1 THEME_FOLLOW_SYSTEM_DESCRIPTION__THEME;

	/**
	 * @en No command configured for this button.
	 */
	public static ResKey ERROR_NO_COMMAND_CONFIGURED;

	/**
	 * @en Please fix the validation errors before saving.
	 */
	public static ResKey ERROR_FORM_HAS_VALIDATION_ERRORS;

	/**
	 * @en Please fix the validation errors before confirming.
	 */
	public static ResKey ERROR_EDIT_HAS_VALIDATION_ERRORS;

	/**
	 * @en Please fix the errors of the row first.
	 */
	public static ResKey ERROR_ROW_HAS_VALIDATION_ERRORS;

	/**
	 * @en {0}: {1}
	 */
	public static ResKey2 ERROR_FORM_FIELD__LABEL_MESSAGE;

	/**
	 * @en {0}, {1}: {2}
	 */
	public static ResKey3 ERROR_FORM_CELL__ROW_COLUMN_MESSAGE;

	/**
	 * @en Row {0}
	 */
	public static ResKey1 FORM_ROW__POSITION;

	/**
	 * @en ... and {0} more.
	 */
	public static ResKey1 ERROR_FORM_MORE_ERRORS__COUNT;

	/**
	 * @en The form still has unsaved changes.
	 */
	public static ResKey ERROR_FORM_HAS_UNSAVED_CHANGES;

	/**
	 * @en The form cannot be edited.
	 */
	public static ResKey ERROR_FORM_NOT_EDITABLE;

	/**
	 * @en A command of this dialog is still running.
	 */
	public static ResKey ERROR_DIALOG_COMMAND_RUNNING;

	/**
	 * @en There is no file to download.
	 */
	public static ResKey ERROR_NOTHING_TO_DOWNLOAD;

	/**
	 * @en "{0}" is no file and cannot be downloaded.
	 */
	public static ResKey1 ERROR_NOT_A_FILE__VALUE;

	/**
	 * @en The resource "{0}" was saved in the development checkout.
	 */
	public static ResKey1 WRITE_RESOURCE_DONE__PATH;

	/**
	 * @en The resource "{0}" was not saved: There is no content to save.
	 */
	public static ResKey1 ERROR_WRITE_RESOURCE_NO_CONTENT__PATH;

	/**
	 * @en The resource "{0}" was not saved: "{1}" is no binary value.
	 */
	public static ResKey2 ERROR_WRITE_RESOURCE_NOT_BINARY__PATH_VALUE;

	/**
	 * @en The resource "{0}" was not saved: Its path is not below a folder that is released for writing in
	 *     the configuration of the application.
	 */
	public static ResKey1 ERROR_WRITE_RESOURCE_NOT_RELEASED__PATH;

	/**
	 * @en The resource "{0}" was not saved: The application does not run in a development checkout.
	 */
	public static ResKey1 ERROR_WRITE_RESOURCE_DEPLOYED__PATH;

	/**
	 * @en The resource "{0}" was not saved: The development checkout contains no such file.
	 */
	public static ResKey1 ERROR_WRITE_RESOURCE_NO_FILE__PATH;

	/**
	 * @en Saving the resource "{0}" in the development checkout failed.
	 */
	public static ResKey1 ERROR_WRITE_RESOURCE_FAILED__PATH;

	/**
	 * @en The arguments for "{0}" must be a map from the names of parameters to values, but are: {1}
	 *
	 * @see ElementArguments
	 */
	public static ResKey2 ERROR_ARGUMENTS_NOT_A_MAP__HANDLERS_VALUE;

	/**
	 * @en The argument "{0}" is no parameter of "{1}". Declared parameters: {2}. Declare the missing
	 *     name with the attribute "parameters".
	 *
	 * @see ElementArguments
	 */
	public static ResKey3 ERROR_UNKNOWN_ARGUMENT__NAME_HANDLERS_PARAMETERS;

	/**
	 * @en The click handler "{0}" at {3} declares the parameter "{1}", but the command "{2}" it runs has
	 *     neither an input nor a parameter of that name. The command has: {4}
	 *
	 * @see DeclaredClickHandler#createModel(com.top_logic.layout.view.ViewContext)
	 */
	public static ResKey5 ERROR_PARAMETER_UNKNOWN_TO_COMMAND__HANDLER_PARAMETER_COMMAND_LOCATION_ACCEPTED;

	/**
	 * @en Conflicting changes
	 */
	public static ResKey REVERT_CONFLICTS_TITLE;

	/**
	 * @en "{0}" has been reverted despite conflicting changes:
	 */
	public static ResKey1 REVERTED_DESPITE_CONFLICTS__REV;

	/**
	 * @en The files were not uploaded, because the page they were chosen on is no longer displayed.
	 *
	 * @see ViewUploadCommandModel
	 */
	public static ResKey ERROR_UPLOAD_NOT_DISPLAYED;

	/**
	 * @en The object has been deleted in the meantime.
	 *
	 * @see ActionArguments#executability()
	 */
	public static ResKey ERROR_OBJECT_DELETED_MEANWHILE;

	/**
	 * @en This window takes the new settings once the running operation has ended and its message is closed.
	 *
	 * @see ApplyRegionalSettingsAction
	 */
	public static ResKey NOTICE_SETTINGS_APPLIED_AFTER_JOB;

	/**
	 * @en Duration of commands
	 */
	public static ResKey COMMANDS;

	/**
	 * @en Running commands
	 */
	public static ResKey COMMANDS_RUNNING;

	static {
		initConstants(I18NConstants.class);
	}
}
